package com.example.andromacs

import com.example.andromacs.core.parser.NativeOrgParser
import com.example.andromacs.core.parser.OrgDocument
import com.example.andromacs.core.parser.OrgParseConfig
import com.example.andromacs.core.parser.RustOrgParserEngine
import org.junit.Assume.assumeTrue

/**
 * Разбор документа для JVM-тестов `:app` через Rust-ядро (ADR-0017).
 *
 * Kotlin-парсера больше нет; host-библиотеку собирает
 * `:core:parser:prepareRustParserHost`. Если её нет, тест пропускается с
 * понятной причиной, а не падает.
 */
object TestDocuments {

    fun parse(lines: List<String>, path: String = ""): OrgDocument {
        assumeTrue(
            "the Rust core is not built — run ./scripts/build-rust.sh --host-only " +
                "(reason: ${NativeOrgParser.loadFailure ?: "the library file was not found"})",
            NativeOrgParser.isAvailable,
        )
        return RustOrgParserEngine.parseText(
            text = lines.joinToString("\n"),
            path = path,
            config = OrgParseConfig.DEFAULT,
        )
    }
}
