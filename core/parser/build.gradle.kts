import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(17))
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    testImplementation(libs.kotlin.test.junit)
}

// ---------------------------------------------------------------------------
// Host Rust core for the JVM tests (ADR-0016, ADR-0017)
//
// The JVM tests load `liborg_parser.dylib` / `.so` built by cargo for the host
// platform. The task builds it on demand so the tests never run "empty" when
// the library happens to be stale or missing. `cargo` lives in `~/.cargo/bin`
// and the Gradle daemon does not inherit an interactive shell's PATH, so the
// known locations are checked explicitly. When cargo is not installed (or the
// build fails) the task is skipped / ignored and the parser tests skip
// themselves through `assumeTrue` with a clear message.
// ---------------------------------------------------------------------------
val isMac = System.getProperty("os.name").startsWith("Mac")
val hostLibraryName = if (isMac) "liborg_parser.dylib" else "liborg_parser.so"

val cargoExecutable: String? = sequenceOf(
    System.getenv("CARGO")?.let(::file),
    File(System.getProperty("user.home"), ".cargo/bin/cargo"),
    File("/opt/homebrew/bin/cargo"),
    File("/usr/local/bin/cargo"),
).filterNotNull().firstOrNull { it.canExecute() }?.absolutePath

val prepareRustParserHost = tasks.register<Exec>("prepareRustParserHost") {
    group = "build"
    description = "Builds the host Rust parser core for the JVM tests (ADR-0016)"
    onlyIf { cargoExecutable != null }
    workingDir = rootProject.file("rust")
    commandLine(cargoExecutable ?: "cargo", "build", "--release")
    // A missing/broken toolchain must not fail the build: the affected tests
    // skip themselves (`assumeTrue`) with a pointer to scripts/build-rust.sh.
    isIgnoreExitValue = true
    inputs.file(rootProject.layout.projectDirectory.file("rust/Cargo.toml"))
    inputs.file(rootProject.layout.projectDirectory.file("rust/org-parser/Cargo.toml"))
    inputs.file(rootProject.layout.projectDirectory.file("rust/org-parser/build.rs"))
    inputs.dir(rootProject.layout.projectDirectory.file("rust/org-parser/src"))
    inputs.dir(rootProject.layout.projectDirectory.file("rust/org-parser/vendor"))
    outputs.file(rootProject.layout.projectDirectory.file("rust/target/release/$hostLibraryName"))
}

tasks.withType<Test>().configureEach {
    dependsOn(prepareRustParserHost)
    // JVM tests read golden fixtures straight from the repo (no copies, ADR-0009).
    systemProperty("andromacs.fixtures.dir", rootProject.file("test-fixtures/org").absolutePath)
    // The Rust parser core (ADR-0016/ADR-0017): the JVM tests load the host
    // library built by cargo (see prepareRustParserHost above). The property is
    // set even when the file is missing: loading then fails gracefully and the
    // tests skip themselves with a clear message.
    systemProperty(
        "andromacs.native.lib",
        rootProject.file("rust/target/release/$hostLibraryName").absolutePath,
    )
    // Perf probe (T-078): the real .org file for the before/after measurement.
    // The fixture is personal data and is not committed; the probe skips itself
    // when the file is missing.
    systemProperty(
        "andromacs.perf.fixtures.dir",
        rootProject.file("test-fixtures/perf").absolutePath,
    )
    // Golden outline snapshots live as test resources; the helper reads/writes the
    // source tree directly so `-DupdateSnapshots=true` updates committed files.
    systemProperty("andromacs.snapshots.dir", file("src/test/resources/snapshots").absolutePath)
    systemProperty(
        "updateSnapshots",
        System.getProperty("updateSnapshots") ?: System.getenv("UPDATE_SNAPSHOTS") ?: "false",
    )

    testLogging {
        events("passed", "failed", "skipped")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
