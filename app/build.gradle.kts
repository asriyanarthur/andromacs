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

// ---------------------------------------------------------------------------
// Build identity (T-106)
//
// The user must be able to tell *which* build is installed on the device.
// `versionName`/`versionCode` alone do not say that (they only change at
// release time), so the short git commit of the source tree is baked into
// BuildConfig as well.
//
// The commit is read at configuration time and never fails the build: outside
// a git checkout (source archive, CI without the repo) it is "unknown".
// A modified working tree is marked "+dirty" — the APK then does not match
// any commit and the user must be able to see that.
// ---------------------------------------------------------------------------
val gitCommit: String = runCatching {
    fun git(vararg args: String): String {
        val process = ProcessBuilder(listOf("git") + args)
            .directory(rootProject.projectDir)
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.bufferedReader().readText().trim()
        process.waitFor()
        return if (process.exitValue() != 0) "" else output
    }

    val head = git("rev-parse", "--short", "HEAD")
    if (head.isEmpty()) {
        "unknown"
    } else {
        val dirty = git("status", "--porcelain").isNotEmpty()
        if (dirty) "$head+dirty" else head
    }
}.getOrDefault("unknown")

/** Escapes a value for embedding into a Java string literal (BuildConfig). */
fun String.escapeForJava(): String = replace("\\", "\\\\").replace("\"", "\\\"")
// arm64-v8a only (T-099): modern phones and the project emulator
// (andromacs_test) are arm64; x86_64 is no longer supported.
val emacsDistAbis = listOf("arm64-v8a")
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
// the Org document model and is the **only** parser (ADR-0017; the Kotlin
// parser was removed in T-098). The library is built by scripts/build-rust.sh
// with cargo + the NDK; nothing third-party is downloaded — the grammar is
// vendored in rust/org-parser.
//
// `-PskipRustParser=true` builds the app without it; the app then reports the
// parser as unavailable instead of crashing (NFR-14). Useful when neither cargo
// nor the NDK is available.
// ---------------------------------------------------------------------------
// arm64-v8a only (T-099), same as the Emacs distribution.
val rustParserAbis = listOf("arm64-v8a")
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

        // Short git commit of the source tree (T-106): tells the user which
        // build is installed — "unknown" outside a git checkout.
        buildConfigField("String", "GIT_COMMIT", "\"${gitCommit.escapeForJava()}\"")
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
    // the Lisp tree is shared.  Only arm64-v8a is built (T-099): modern phones
    // and the project emulator are arm64; x86_64 is no longer supported.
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
            // The Rust parser core is the only engine (ADR-0017): unit tests
            // load the host library built by :core:parser's prepareRustParserHost.
            // When the library is missing the affected tests skip themselves.
            val hostLibrary = if (System.getProperty("os.name").startsWith("Mac")) {
                "liborg_parser.dylib"
            } else {
                "liborg_parser.so"
            }
            it.systemProperty(
                "andromacs.native.lib",
                rootProject.file("rust/target/release/$hostLibrary").absolutePath,
            )
            it.dependsOn(":core:parser:prepareRustParserHost")
        }
    }

    lint {
        // Lint runs as part of scripts/check.sh; keep default strictness for now.
    }
}

// ---------------------------------------------------------------------------
// Fixed APK file name (T-125)
//
// One name for the whole project: the build output, the deploy folder and the
// E2E runner all use `andromacs-app-<variant>-arm64-v8a.apk`.  Before, the
// build produced `app-arm64-v8a-debug.apk` while the deploy folder used
// `andromacs-app-debug-arm64-v8a.apk` (and the deployer agent a third
// variant) — three names for one artifact.
//
// The project builds exactly one ABI (arm64-v8a, T-099), so every variant has
// exactly one output and the name is unambiguous.
//
// The public AGP API has no setter for the file name, so the implementation
// class is used (the only way to rename the artifact).
// ---------------------------------------------------------------------------
androidComponents {
    onVariants { variant ->
        variant.outputs.forEach { output ->
            (output as com.android.build.api.variant.impl.VariantOutputImpl)
                .outputFileName
                .set("andromacs-app-${variant.name}-arm64-v8a.apk")
        }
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
    implementation(project(":core:keys"))
    // Diagnostics core (S-013/ADR-0013): event log + performance counters.
    implementation(project(":core:logging"))
    // Local git history of the org mirror (S-035/ADR-0022, T-193).
    implementation(project(":core:git"))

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
    // T-343 (P-007 B4): пилот Compose-тестов на Robolectric (RNG) — семантические
    // тесты экранов без реального устройства. Инструменты те же, что в androidTest.
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.compose.ui.test.manifest)
    testImplementation(libs.androidx.test.core.ktx)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.androidx.test.espresso.core)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.core.ktx)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)

    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
