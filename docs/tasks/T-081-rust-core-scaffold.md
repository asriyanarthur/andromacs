# T-081: Каркас Rust-ядра: workspace, вендоринг, сборка, упаковка в APK

- **ID:** T-081
- **Статус:** `done`
- **Milestone:** M15
- **Связь со спецификацией:** S-015 (§12 этап 0, FR-2), ADR-0016 (§1)

## Контекст

Cargo-workspace `rust/` с крейтом `org-parser`, не зависящим от Android/Kotlin
(по духу ADR-0009); грамматика `tree-sitter-org` вендорится — сборка без сети
(ADR-0016 §1). Этап завершён: крейт собирается и упаковывается в APK.

## Описание работы

1. **Workspace:** `rust/Cargo.toml` + крейт `rust/org-parser` (lib-имя
   `org_parser` → `liborg_parser.so`/`liborg_parser.dylib`).
2. **Вендоринг:** `vendor/tree-sitter-org/` — milisims/tree-sitter-org 1.3.3
   (MIT); parser регенерирован tree-sitter CLI 0.25.10, компиляция `build.rs`+`cc`.
3. **Сборка:** `scripts/build-rust.sh` — host (JVM-тесты) +
   `aarch64-linux-android`/`x86_64-linux-android` через NDK 27.2; ~530 КБ/ABI.
4. **Gradle:** `prepareRustParser` (`preBuild`) → `liborg_parser.so` в
   `jniLibs` APK; `-PskipRustParser=true` — сборка без Rust (NFR-14).

## Acceptance criteria

- Этап 0 (S-015 §12) выполнен (AC-11 — сборка не сломана, в т.ч. с
  `-PskipRustParser=true`); FR-2 — грамматика вендорена, сборка без сети.

## Definition of done

- AC выполнены; cargo-тесты (host) зелёные; сборка не сломана.
- Обновлены STATE/BACKLOG/этот файл/CHANGELOG; коммиты — Conventional Commits.

## Необходимые тесты

- cargo (host): `cargo test` в `rust/`; Gradle `assembleDebug` с библиотекой и
  с `-PskipRustParser=true`.

## Риски

- Вторая сборочная цепочка (rustup + NDK), дрейф вендоренной грамматики →
  митигация: один скрипт, пиннинг NDK 27.2 и версии 1.3.3, opt-out флаг.

## Зависимости

- От: S-015, ADR-0016; на: T-082…T-089.

## Оценка сложности

M (1–2 дня)

## Затронутые файлы

- `rust/**` (workspace, `build.rs`, vendor), `scripts/build-rust.sh`, `app/build.gradle.kts`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-11 | Создано |
