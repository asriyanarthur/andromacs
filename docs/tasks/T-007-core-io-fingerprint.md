# T-007: Модуль :core:io — fingerprint и детекция изменений

- **ID:** T-007
- **Статус:** done
- **Milestone:** M0
- **Связь со спецификацией:** S-001, S-003 (фундамент)

## Контекст

Логика file state tracking должна тестироваться на JVM без Android SDK (ADR-0009).

## Описание работы

1. Модуль `:core:io` (Kotlin JVM, toolchain 17).
2. `FileFingerprint(sha256Hex, sizeBytes, lastModifiedEpochMillis)` + `of(bytes)`/`of(path)`, `sameContent`.
3. `ChangeType` + `FileChange` + `FileChangeDetector.detect(previous, current)`.
4. `needsCopy(old, new)` — копировать только при изменении содержимого.
5. Тесты: hash changed / mtime-only / size changed / added / deleted / unchanged / external conflict / empty file hash / unicode / CRLF-vs-LF / фикстуры через `andromacs.fixtures.dir`.

## Acceptance criteria

- AC-1: Все тесты зелёные на JVM без SDK.
- AC-2: Хэш пустого содержимого == `e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855`.
- AC-3: mtime-only изменение классифицируется UNCHANGED.
- AC-4: Тесты читают фикстуры из `test-fixtures/org/` (без копий).

## Definition of done

Стандарт.

## Необходимые тесты

- unit: `FileFingerprintTest`, `FileChangeDetectorTest`, `FixtureFileTest` (≈12 кейсов).

## Риски

- Перегрузка модуля Android-зависимостями → запрет (ADR-0009).

## Зависимости

От: T-005, T-008. На: M2 (S-003), M3 (парсер-модуль по образцу).

## Оценка сложности

M

## Затронутые файлы

- `core/io/build.gradle.kts`, `core/io/src/main/**`, `core/io/src/test/**`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-28 | Создано и выполнено в рамках bootstrap |
