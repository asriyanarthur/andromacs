# T-020: Фоновая синхронизация зеркала (WorkManager)

- **ID:** T-020
- **Статус:** todo
- **Milestone:** M2
- **Связь со спецификацией:** S-003

## Контекст

Скан/синхронизацию нужно выполнять и в фоне (US-03).

## Описание работы

1. `MirrorSyncWorker` (CoroutineWorker): переиспользует `MirrorSyncEngine`.
2. Расписание: периодическое (минимальный интервал WorkManager — 15 мин; фактический — настраиваемый, дефолт 6 ч) + unique work.
3. Результат: успех / retry (BACKOFF) при IO-ошибках; отмена при недоступной папке.
4. Уведомление/статус: прогресс в SharedFlow для UI (опционально — notification, без лишних разрешений).

## Acceptance criteria

- AC-1: Worker выполняет sync без UI; повторный запуск не дублируется (unique work).
- AC-2: Отмена/недоступная папка → RETRY/отмена без краша.
- AC-3: unit-тесты worker-логики (fake engine).

## Definition of done

Стандарт.

## Необходимые тесты

- unit: worker с fake sync engine (TestListenableWorkerBuilder).

## Риски

- Фоновые ограничения Android → WorkManager как единственный путь (не AlarmManager/сервисы).

## Зависимости

От: T-018. На: M3+.

## Оценка сложности

M

## Затронутые файлы

- `app/src/main/java/.../core/mirror/`, `app/src/main/AndroidManifest.xml` (WorkManager init)

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-28 | Создано (bootstrap-декомпозиция M2) |
