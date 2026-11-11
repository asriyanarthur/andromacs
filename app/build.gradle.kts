import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// ---------------------------------------------------------------------------
// Bundled Emacs distribution (ADR-0012, S-010)
//
// The APK ships `libemacs.so` (a Termux/bionic ELF executed from
// nativeLibraryDir) plus the libraries it links against, and the Emacs Lisp
// tree as one zip asset.  Nothing third-party is committed: the pinned
// manifest (app/emacs-dist/packages.tsv) is downloaded, sha256-verified and
// staged into build/emacs-dist by scripts/emacs-dist.py.  The engine stays
// optional (ADR-0005) and the app has no network access at runtime
// (ADR-0010): downloads happen only here, at build time.
//
// `-PskipEmacsDist=true` builds the app without the bundled engine (the
// bundled mode then reports itself unavailable); useful for offline builds and
// for CI that only runs JVM tests.
// ---------------------------------------------------------------------------
val emacsDistVersion = libs.versions.emacsDist.get()
val emacsDistAbis = listOf("arm64-v8a", "x86_64")
val emacsDistSkipped = providers.gradleProperty("skipEmacsDist").orNull == "true"
val emacsDistDir = layout.buildDirectory.dir("emacs-dist")

val prepareEmacsDist = tasks.register<Exec>("prepareEmacsDist") {
    group = "build"
    description = "Download, verify and stage the pinned Emacs distribution (ADR-0012)"
    workingDir = rootProject.projectDir
    val arguments = mutableListOf(
        "python3",
        "scripts/emacs-dist.py",
        "--out",
        emacsDistDir.get().asFile.absolutePath,
        "--abi",
        emacsDistAbis.joinToString(","),
    )
    if (providers.gradleProperty("emacsDistOffline").orNull == "true") {
        arguments += "--offline"
    }
    commandLine(arguments)
    inputs.file(rootProject.layout.projectDirectory.file("scripts/emacs-dist.py"))
    inputs.file(project.layout.projectDirectory.file("emacs-dist/packages.tsv"))
    inputs.file(project.layout.projectDirectory.file("src/main/assets/emacs/andromacs-bridge.el"))
    outputs.dir(emacsDistDir)
}

// ---------------------------------------------------------------------------
// Rust parser core (ADR-0016, S-015)
//
// The APK ships `liborg_parser.so` for every ABI: the Rust core that builds
// the Org document model (the Kotlin parser stays as the fallback, NFR-14).
// The library is built by scripts/build-rust.sh with cargo + the NDK; nothing
// third-party is downloaded — the grammar is vendored in rust/org-parser.
//
// `-PskipRustParser=true` builds the app without it (the app then runs on the
// Kotlin parser); useful when neither cargo nor the NDK is available.
// ---------------------------------------------------------------------------
val rustParserAbis = listOf("arm64-v8a", "x86_64")
val rustParserSkipped = providers.gradleProperty("skipRustParser").orNull == "true"
val rustParserDir = layout.buildDirectory.dir("rust-parser")

val prepareRustParser = tasks.register<Exec>("prepareRustParser") {
    group = "build"
    description = "Builds the Rust parser core for the APK ABIs (ADR-0016)"
    workingDir = rootProject.projectDir
    commandLine(
        listOf(
            "scripts/build-rust.sh",
            "--out",
            rustParserDir.get().asFile.absolutePath,
            "--abi",
            rustParserAbis.joinToString(","),
            "--skip-tests",
        ),
    )
    inputs.file(rootProject.layout.projectDirectory.file("scripts/build-rust.sh"))
    inputs.file(rootProject.layout.projectDirectory.file("rust/Cargo.toml"))
    inputs.file(rootProject.layout.projectDirectory.file("rust/org-parser/Cargo.toml"))
    inputs.file(rootProject.layout.projectDirectory.file("rust/org-parser/build.rs"))
    inputs.dir(rootProject.layout.projectDirectory.file("rust/org-parser/src"))
    inputs.dir(rootProject.layout.projectDirectory.file("rust/org-parser/vendor"))
    outputs.dir(rustParserDir)
}

android {
    namespace = "com.example.andromacs"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.example.andromacs"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Pinned distribution version and whether this build carries it; the
        // runtime uses them for the extracted-data stamp and the settings UI.
        buildConfigField("String", "EMACS_DIST_VERSION", "\"$emacsDistVersion\"")
        buildConfigField("boolean", "EMACS_DIST_BUNDLED", "${!emacsDistSkipped}")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    // One APK per ABI: Emacs plus its libraries is ~14 MB per architecture and
    // the Lisp tree is shared.  arm64-v8a is mandatory (devices/emulator);
    // x86_64 keeps the emulator/CI story working without an arm64 host.
    splits {
        abi {
            isEnable = true
            reset()
            include(*emacsDistAbis.toTypedArray())
            isUniversalApk = false
        }
    }

    packaging {
        // The sidecar is exec'd from nativeLibraryDir, so the libraries must be
        // extracted from the APK at install time (`android:extractNativeLibs`).
        jniLibs {
            useLegacyPackaging = true
        }
    }

    androidResources {
        // The Lisp tree is already deflated; do not compress it twice.
        noCompress.add("zip")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    sourceSets {
        getByName("main") {
            if (!emacsDistSkipped) {
                jniLibs.srcDir(emacsDistDir.map { it.dir("jniLibs") })
                assets.srcDir(emacsDistDir.map { it.dir("assets") })
            }
            if (!rustParserSkipped) {
                jniLibs.srcDir(rustParserDir)
            }
        }
    }

    testOptions {
        unitTests {
            // Robolectric needs Android resources.
            isIncludeAndroidResources = true
        }
        unitTests.all {
            // Perf probe (T-077): real-world .org file for the performance
            // measurements. The fixture is personal data and is not committed.
            it.systemProperty(
                "andromacs.perf.fixtures.dir",
                rootProject.file("test-fixtures/perf").absolutePath,
            )
        }
    }

    lint {
        // Lint runs as part of scripts/check.sh; keep default strictness for now.
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

if (!emacsDistSkipped) {
    tasks.named("preBuild") {
        dependsOn(prepareEmacsDist)
    }
}

if (!rustParserSkipped) {
    tasks.named("preBuild") {
        dependsOn(prepareRustParser)
    }
}

dependencies {
    implementation(project(":core:io"))
    implementation(project(":core:parser"))
    implementation(project(":core:editor"))
    implementation(project(":core:emacs"))
    // Diagnostics core (S-013/ADR-0013): event log + performance counters.
    implementation(project(":core:logging"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)

    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.datastore.preferences)

    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.core.ktx)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)

    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
