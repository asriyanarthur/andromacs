# T-086: Мост Kotlin↔Rust: UniFFI-интерфейс, JNI, адаптер, откат

- **ID:** T-086
- **Статус:** `done`
- **Milestone:** M15
- **Связь со спецификацией:** S-015 (§12 этап 5, FR-6, AC-2, AC-7), ADR-0016 (§4)

## Контекст

«UniFFI — интерфейс, JNI — транспорт» (ADR-0016 §4): один вызов JNI возвращает
bincode-блоб `FlatDocument`, Kotlin собирает `OrgDocument`; UniFFI-биндинги
(JNA) на Android не используются. Этап завершён: Rust-движок выбирается
автоматически, при незагрузившейся библиотеке — Kotlin-парсер (NFR-14).

## Описание работы

1. `api.rs` — UniFFI records/exports: переносимое описание интерфейса ядра.
2. `jni.rs` — JNI-мост для `com.example.andromacs.core.parser.NativeOrgParser`
   (`nativeParse`, `nativeParseFile`, `nativeVersion`); паники пойманы (NFR-14).
3. `flat.rs` — bincode wire-формат (fixed-width LE); `tests/flat_wire.rs` —
   пиннинг формата + round-trip + кэш.
4. Kotlin (`:core:parser`): `NativeOrgParser` (библиотека опциональна, явный
   путь через system property `andromacs.native.lib`), `FlatDocumentCodec`
   (декодер bincode без зависимостей), `OrgParserEngine` (интерфейс +
   `KotlinOrgParserEngine` + `RustOrgParserEngine` + flat→`OrgDocument`),
   `OrgDocumentReader.engine` (volatile; `preferredEngine()` = Rust, когда
   библиотека загрузилась).

## Acceptance criteria

- AC-2: `RustParserParityTest` — Rust-модель == Kotlin-модель на всех
  фикстурах (поле в поле).
- AC-7 (механизм): без нативной библиотеки работает Kotlin-движок.
- FR-6: разбор вне UI-потока, интерфейс `OrgDocumentReader` не менялся.

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены STATE/BACKLOG/этот файл/CHANGELOG; коммиты — Conventional Commits.

## Необходимые тесты

- JVM (`:core:parser`): `RustParserParityTest` (4: фикстуры, файл, версия,
  Kotlin-фолбэк) + `FlatDocumentCodec`; весь suite модуля (200 тестов).

## Риски

- Падение нативного кода валит процесс → митигация: catch_unwind в `jni.rs` +
  откат на Kotlin-движок (NFR-14).
- Дрейф wire-формата → митигация: формат запинен тестом `flat_wire.rs`.

## Зависимости

- От: T-082, T-083; на: T-087, T-088.

## Оценка сложности

L (3+ дней)

## Затронутые файлы

- `rust/org-parser/src/{api.rs,jni.rs,flat.rs}`, `rust/org-parser/tests/flat_wire.rs`
- `core/parser/src/main/java/.../{NativeOrgParser,FlatDocumentCodec,OrgParserEngine,OrgDocumentReader}.kt`
- `core/parser/src/test/java/.../RustParserParityTest.kt`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-11 | Создано |
