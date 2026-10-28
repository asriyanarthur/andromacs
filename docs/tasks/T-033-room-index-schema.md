# T-033: Room-схема индекса и DAO (M5)

- **ID:** T-033
- **Статус:** todo
- **Milestone:** M5
- **Связь со спецификацией:** S-006

## Контекст

Поиск и agenda требуют кэша заголовков. Room — **производный** слой: источник правды —
файлы/зеркало (ADR-0004). Задача создаёт схему и доступ к данным, без индексатора и UI.

## Описание работы

1. Модуль `:core:database` (Android library) с Room + KSP; обновить ADR-0008/Version
   Catalog при включении зависимостей.
2. Entities по [docs/06-data-model.md](../06-data-model.md):
   `org_files` (path, fingerprint/sha, size, mtime, indexedAt, revision?) и
   `headlines` (filePath, startLine, level, title, todoKeyword, priority, tags, planning);
   FTS-таблица/виртуальная таблица — только если T-035 выберет FTS.
3. DAO: upsert файла + replace headlines в одной транзакции; delete by path;
   выборка по fingerprint; запросы поиска — заготовки.
4. Маппинг `OrgDocument`/`Headline` → cache rows — чистая функция в JVM-модуле
   (или `:core:database` с Robolectric).
5. Автоматическое пересоздание БД при несовместимой схеме (кэш допустимо терять);
   миграции — только если появятся пользовательские данные.

## Acceptance criteria

- AC-1: Схема покрывает поля, нужные поиску/agenda; ключ заголовка — file+startLine.
- AC-2: Upsert/delete файла атомарны; повторный upsert не плодит дубликаты.
- AC-3: DAO-тесты (Robolectric) и тест маппинга зелёные.
- AC-4: Удаление БД не влияет на файлы; БД пересоздаётся пустой.

## Definition of done

- Стандарт; docs/06 обновлён фактической схемой; ADR-0008 — если добавлены Room/KSP.
- JVM/Robolectric-тесты; `:app`-часть может быть unverified без SDK.

## Необходимые тесты

- Robolectric: insert/replace/delete, транзакция, выборка по fingerprint.
- unit: маппинг документа с planning/tags/properties.

## Риски

- Room + KSP увеличивают сборку; Robolectric без SDK недоступен в текущей среде.
- Не хранить «истину» в БД; любая строка должна проверяться по fingerprint.

## Зависимости

От: S-004 (модель парсера), T-029 (инвалидация после save). На: T-034, T-035.

## Оценка сложности

M

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M5 по S-006) |
