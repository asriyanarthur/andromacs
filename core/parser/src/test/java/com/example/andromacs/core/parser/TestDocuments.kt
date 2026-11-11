package com.example.andromacs.core.parser

import java.nio.file.Files
import org.junit.Assume.assumeTrue

/**
 * Общий разбор документа для тестов через Rust-ядро (ADR-0017).
 *
 * Kotlin-парсера больше нет: единственный источник модели — `liborg_parser`.
 * Если host-библиотека не собрана (нет cargo или он не запускался), тест не
 * падает, а **пропускается** с понятной причиной: `scripts/check.sh` собирает
 * её заранее, а на машине без Rust-тулчейна тесты парсера честно пропускаются.
 *
 * Библиотеку собирает Gradle-задача `:core:parser:prepareRustParserHost`
 * (`cargo build --release`), либо вручную `./scripts/build-rust.sh --host-only`.
 */
object TestDocuments {

    /** Причина пропуска теста, когда Rust-ядро недоступно. */
    private fun requireRustCore() {
        val reason = NativeOrgParser.loadFailure ?: "the library file was not found"
        assumeTrue(
            "the Rust core is not built — run ./scripts/build-rust.sh --host-only " +
                "(cargo build --release); reason: $reason",
            NativeOrgParser.isAvailable,
        )
    }

    /** Разбирает [lines] через Rust-ядро; пропускает тест без нативной библиотеки. */
    fun parse(lines: List<String>, path: String = ""): OrgDocument {
        requireRustCore()
        return RustOrgParserEngine.parseText(
            text = TextLines.join(lines),
            path = path,
            config = OrgParseConfig.DEFAULT,
        )
    }

    /** Разбирает фикстуру `test-fixtures/org/<name>` через Rust-ядро. */
    fun parseFixture(name: String): OrgDocument =
        parse(Files.readAllLines(FixturePaths.org(name)), path = name)
}
