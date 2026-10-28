# T-017: Трекинг состояния файлов (manifest + revisions)

- **ID:** T-017
- **Статус:** todo
- **Milestone:** M2
- **Связь со спецификацией:** S-003

## Контекст

Нужно хранить fingerprint/revision/syncedAt для каждого файла зеркала.

## Описание работы

1. `FileStateStore`: JSON-manifest `mirror/<rootId>/state.json` (или DataStore — решение в рамках задачи, обосновать).
2. Модель `TrackedFile(relativePath, fingerprint, revision, syncedAtEpochMillis)` (расширение `:core:io`).
3. API: `load()`, `upsert(entries)`, `remove(relativePath)`, атомарная запись.
4. Совместимость: manifest можно удалить — состояние пересчитается из SAF/зеркала.

## Acceptance criteria

- AC-1: manifest переживает перезапуск; повреждённый manifest → пересчёт, не крах.
- AC-2: unit-тесты load/upsert/remove/повреждённый файл.
- AC-3: `revision` монотонно растёт при наших записях.

## Definition of done

Стандарт.

## Необходимые тесты

- unit: FileStateStore (tmp-каталог, все операции + corruption case).

## Риски

- Гонки записи manifest → запись под mutex, атомарный temp+rename.

## Зависимости

От: T-016. На: T-018, T-019.

## Оценка сложности

M

## Затронутые файлы

- `core/io/src/main/...` (TrackedFile), `app/src/main/java/.../core/mirror/`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-28 | Создано (bootstrap-декомпозиция M2) |
