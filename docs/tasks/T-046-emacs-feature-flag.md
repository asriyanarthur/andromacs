# T-046: Feature flag `emacs_engine_enabled` (M8)

- **ID:** T-046
- **Статус:** todo
- **Milestone:** M8
- **Связь со спецификацией:** S-008

## Контекст

Движок должен быть выключен по умолчанию (ADR-0005). Нужен DataStore-флаг и фабрика
`EmacsEngine`: Noop при выключенном, реальный клиент при включённом.

## Описание работы

1. DataStore Preferences: `emacs_engine_enabled` (default `false`) в
   `FolderSettingsRepository`/`FolderSettings`.
2. `EmacsEngineFactory`/`AppContainer`: при `false` → `NoopEmacsEngine`; при `true` →
   `EmacsEngineClient` + транспорт (T-045), с безопасным fallback Noop при ошибке.
3. Не блокировать базовые сценарии при включении/отключении; при выключении —
   `shutdown`/close без падения.
4. Тесты: чтение/запись флага, фабрика, no-op fallback, отключение во время работы.

## Acceptance criteria

- AC-1: Default выключен; Noop не делает I/O.
- AC-2: Включение создаёт клиент, выключение возвращает Noop.
- AC-3: Ошибка запуска движка → Noop/уведомление, не краш.
- AC-4: Флаг не влияет на SF/SAF/редактор/agenda fallback.

## Definition of done

- Стандарт; S-008/09/STATE/BACKLOG/CHANGELOG; JVM-тесты; Android unverified.

## Необходимые тесты

- unit: DataStore flag (fake), factory decisions, shutdown.
- instrumented (заготовка): toggle.

## Риски

- DataStore на Android; JVM fake.
- Изменение флага во время активного запроса — cancel/close.

## Зависимости

От: T-045. На: T-047.

## Оценка сложности

M

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M8 по S-008) |
