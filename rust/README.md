# Rust-ядро разбора Org (ADR-0016)

Cargo-workspace с ядром разбора Org-документов. Подробности — в
[ADR-0016](../docs/adr/0016-rust-parser-core.md) и спеке
[S-015](../docs/specs/S-015-rust-parser-core.md).

## Состав (`org-parser`)

| Модуль | Роль |
|---|---|
| `model.rs` | модель документа — двойник `OrgDocument`/`Headline` из `:core:parser` |
| `scanner.rs` | построчные правила v1 — **источник истины для семантики** (порт Kotlin-парсера) |
| `syntax.rs` | CST `tree-sitter-org` (вендорная грамматика): структура, база инкрементальности |
| `mapping.rs` | сверка дерева и сканера; расхождения → `Diagnostic` (никогда не падает) |
| `flat.rs` | плоский wire-формат (bincode, fixed-width LE) между Rust и Kotlin |
| `cache.rs` | кэш разбора: версия формата + хэш содержимого |
| `api.rs` | UniFFI-описание интерфейса (переносимые биндинги) |
| `jni.rs` | JNI-мост — транспорт на Android и в JVM-тестах |

## Сборка

```bash
./scripts/build-rust.sh              # host + Android (нужен NDK)
./scripts/build-rust.sh --host-only  # только host (JVM-тесты)
cargo test                           # тесты, включая golden-паритет с Kotlin
```

Требования: Rust (rustup, stable) и для Android-сборки — NDK
(`sdkmanager --install "ndk;27.2.12479018"`). Без NDK приложение собирается без
`liborg_parser.so` и работает на Kotlin-парсере (`-PskipRustParser=true`).

## Вендорная грамматика

`org-parser/vendor/tree-sitter-org/` — грамматика
[milisims/tree-sitter-org](https://github.com/milisims/tree-sitter-org) 1.3.3
(MIT, см. `LICENSE`), перегенерированная tree-sitter CLI 0.25.10
(`tree-sitter generate` в каталоге вендора). Исходник `grammar.js` и
`scanner.cc` не менялись. Регенерация (только при смене грамматики):

```bash
cd org-parser/vendor/tree-sitter-org && tree-sitter generate
```

Грамматика собрана `build.rs` через `cc` (C + C++-сканер) и вендорится, чтобы
сборка не зависела от сети (ADR-0010 — тот же принцип, что у emacs-dist).
