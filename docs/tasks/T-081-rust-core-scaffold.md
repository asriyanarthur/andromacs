# T-081: Каркас Rust-ядра: workspace, вендоринг, сборка, упаковка в APK

- **ID:** T-081
- **Статус:** `done`
- **Milestone:** M15
- **Связь со спецификацией:** S-015 (§12 этап 0, FR-2), ADR-0016 (§1)

## Контекст

Cargo-workspace `rust/` с крейтом `org-parser`, не зависящим от Android/Kotlin
(по духу ADR-0009). Грамматика `tree-sitter-org` вендорится — сборка не ходит
в сеть (ADR-0016 §1). Этап завершён: крейт собирается и упаковывается в APK.

## Описание работы

1. **Workspace:** `rust/Cargo.toml` + крейт `rust/org-parser` (lib-имя
   `org_parser` → `liborg_parser.so`/`liborg_parser.dylib`).
2. **Вендоринг:** `vendor/tree-sitter-org/` — upstream milisims/tree-sitter-org
   1.3.3 (MIT); parser регенерирован tree-sitter CLI 0.25.10, компиляция через
   `build.rs` + `cc`.
3. **Сборка:** `scripts/build-rust.sh` — host (JVM-тесты) +
   `aarch64-linux-android` и `x86_64-linux-android` через NDK 27.2; ~530 КБ
   на ABI.
4. **Gradle:** задача `prepareRustParser` (`preBuild`) кладёт
   `liborg_parser.so` в `jniLibs` APK; `-PskipRustParser=true` — сборка без
   Rust, приложение остаётся на Kotlin-парсере (NFR-14).

## Acceptance criteria

- Этап 0 (S-015 §12): workspace, вендоринг, host/Android-сборка, упаковка.
- FR-2: грамматика вендорена, сборка не требует сети.
- AC-11 (часть): сборка не сломана, в т.ч. с `-PskipRustParser=true`.

## Definition of done

- AC выполнены; cargo-тесты (host) зелёные; сборка не сломана.
- Обновлены STATE/BACKLOG/этот файл/CHANGELOG; коммиты — Conventional Commits.

## Необходимые тесты

- cargo (host): `cargo test` в `rust/`; Gradle `assembleDebug` с библиотекой и
  с `-PskipRustParser=true`.

## Риски

- Вторая сборочная цепочка (rustup + NDK) — цена поддержки → митигация: один
  скрипт, пиннинг NDK 27.2, opt-out флаг Gradle.
- Дрейф вендоренной грамматики от upstream → митигация: версия 1.3.3
  зафиксирована, обновление — отдельным коммитом.

## Зависимости

- От: S-015, ADR-0016; на: T-082…T-089.

## Оценка сложности

M (1–2 дня)

## Затронутые файлы

- `rust/Cargo.toml`, `rust/org-parser/{Cargo.toml,build.rs,vendor/tree-sitter-org/**}`
- `scripts/build-rust.sh`, `app/build.gradle.kts` (`prepareRustParser`, jniLibs)

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-11 | Создано |
