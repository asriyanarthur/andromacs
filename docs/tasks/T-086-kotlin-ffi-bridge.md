# T-086: Мост Kotlin↔Rust: UniFFI-интерфейс, JNI, адаптер, откат

- **ID:** T-086
- **Статус:** `done`
- **Milestone:** M15
- **Связь со спецификацией:** S-015 (§12 этап 5, FR-6, AC-2, AC-7), ADR-0016 (§4)

## Контекст

«UniFFI — интерфейс, JNI — транспорт» (ADR-0016 §4): один вызов JNI возвращает
bincode-блоб `FlatDocument`, Kotlin собирает `OrgDocument`. Этап завершён:
Rust-движок выбирается автоматически, откат — Kotlin-парсер (NFR-14).

## Описание работы

1. `api.rs` — UniFFI records/exports (описание интерфейса ядра); `jni.rs` —
   JNI-мост для `NativeOrgParser` (`nativeParse`, `nativeParseFile`,
   `nativeVersion`), паники пойманы (NFR-14).
2. `flat.rs` — bincode wire-формат (fixed-width LE); `tests/flat_wire.rs` —
   пиннинг формата + round-trip + кэш.
3. Kotlin (`:core:parser`): `NativeOrgParser` (опциональная библиотека, путь —
   system property `andromacs.native.lib`), `FlatDocumentCodec` (bincode-декодер
   без зависимостей), `OrgParserEngine` (`Kotlin`/`RustOrgParserEngine` +
   flat→`OrgDocument`), `OrgDocumentReader.engine` (volatile;
   `preferredEngine()` = Rust при загрузке).

## Acceptance criteria

- AC-2: `RustParserParityTest` — Rust-модель == Kotlin-модель на всех фикстурах.
- AC-7/FR-6: без библиотеки работает Kotlin-движок; разбор вне UI-потока.

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены STATE/BACKLOG/этот файл/CHANGELOG; коммиты — Conventional Commits.

## Необходимые тесты

- JVM (`:core:parser`): `RustParserParityTest` (фикстуры/файл/версия/фолбэк) +
  `FlatDocumentCodec`; suite модуля — 200 тестов.

## Риски

- Падение нативного кода валит процесс → catch_unwind + откат на Kotlin
  (NFR-14); дрейф wire-формата → пиннинг тестом `flat_wire.rs`.

## Зависимости

- От: T-082, T-083; на: T-087, T-088.

## Оценка сложности

L (3+ дней)

## Затронутые файлы

- `rust/org-parser/src/{api,jni,flat}.rs`, `rust/org-parser/tests/flat_wire.rs`
- `core/parser/.../{NativeOrgParser,FlatDocumentCodec,OrgParserEngine,OrgDocumentReader}.kt`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-11 | Создано |
