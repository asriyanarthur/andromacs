# S-006: Local org index (Room cache) and search (M5)

- **ID:** S-006
- **Статус:** implemented (M5: T-033…T-036 done; Android/Room/UI не проверены — нет SDK)
- **Связанные ADR:** 0004, 0008 (KSP 2.3.12 + room-compiler 2.8.5 включены в M5)
- **Milestone:** M5

## 1. Проблема

Поиск по всем файлам и agenda требуют индекса; без него — линейный скан, неприемлемый по скорости.

## 2. Цель

Room-кэш заголовков с частичной переиндексацией и поиск по заголовкам/тексту.

## 3. Не-цель

- Хранение «истины» в Room (ADR-0004); полный FTS-движок вне SQLite; поиск по семантике (за Emacs-движком, M8+).

## 4. Пользовательские сценарии

- US-13: поиск → список совпадений → переход к заголовку.
- US-19: БД пересоздаётся из файлов.

## 5. Функциональные требования

- FR-1: Таблицы: `org_files`, `headlines` (схема — [docs/06-data-model.md](../06-data-model.md)).
  T-033: Room 2.8.5 + KSP 2.3.12 в `:app/core/database`; `org_files` + `headlines`;
  `agenda_entries` осознанно отложена до M6 (в `headlines` есть raw `plannedDate`).
- FR-2: Индексация из зеркала, воркером; частичная: upsert только изменённых файлов (по fingerprint).
  T-034: `OrgIndexer` (SKIP без чтения, re-check fingerprint, per-file errors/cancel),
  `IndexWorker` + unique work, enqueue после sync/save, `IndexStatus`.
- FR-3: Удаление строк файла при его изменении/удалении (по `filePath`).
  T-033: `IndexDao.replaceFile` — `@Transaction` (upsert file + delete old rows + insert);
  `deleteFile`/`clear` также транзакционные. T-034 удаляет stale-пути после прохода.
- FR-4: Поиск: по заголовкам (LIKE/индекс), по телу — FTS5 (OQ-004) или скан зеркала как fallback.
  T-033: `searchByTitle` (LIKE, NOCASE), `getByTodo`, `getPlanned` — заготовки.
  T-035: **OQ-004 решён** — M5 ищет только заголовки (LIKE + `OrgSearch` ranking,
  Unicode-fallback); тело/FTS5 отложены. Результат помечается `indexStale` при
  расхождении fingerprint.
- FR-5: Результаты поиска → открыть файл на позиции (`startLine`).
  T-035: `SearchResult` + `OutlineScreen(initialStartLine)` со скроллом к заголовку;
  T-036: `SearchScreen` + `openAtLine`/Back в поиск.
- FR-6: Инвалидация кэша при несовпадении fingerprint.
  T-035/T-036: `indexStale` + баннер «Индекс устарел» / «Переиндексировать».

## 6. Нефункциональные требования

- Индексация 1000 файлов — фоном, с прогрессом; не блокирует открытие файлов (чтение — из зеркала).
- Поиск по 10k заголовков ≤ 100 мс (JVM/Robolectric-проверка).

## 7. UX/UI требования

- Экран поиска: строка ввода, результаты с файлом/заголовком/контекстом.
- Статус индексации в настройках.

## 8. Edge cases

- Файл изменён во время индексации → re-check fingerprint перед записью кэша.
- Дубликаты заголовков — ок (ключ по позиции).
- БД из прошлой версии → migration или пересоздание (кэш! → допустимо пересоздавать).

## 9. Security / Privacy

- Индекс в приватной БД; не содержит ничего сверх содержимого файлов.

## 10. Performance

- См. бюджеты docs/11; транзакции батчами.

## 11. Изменения в архитектуре

- `app/core/database`: Room-entities/DAO/database; без отдельного Android-модуля, чтобы
  не добавлять ещё один Gradle-контур (маппинг Org→rows — в `:core:parser`).
- `core.parser`: `OrgIndexMapper`/`TagJsonCodec` — чистые JVM-rows для тестов без SDK.
- KSP + room-compiler (ADR-0008 обновлён).

## 12. План реализации

T-033 (Room-схема/DAO) ✅ → T-034 (инкрементальный индексатор) ✅ → T-035 (поиск) ✅ →
T-036 (экран поиска/статус) ✅. ADR-0008 обновлён (KSP 2.3.12 / Room 2.8.5); Android-часть
M5 не проверена без SDK.

## 13. Критерии приёмки

- AC-1: После индексации поиск находит **заголовки** (M5; тело отложено); позиции корректны.
- AC-2: Повторная индексация не трогает неизменённые файлы.
- AC-3: Удаление БД → пересоздание из зеркала без потерь.
- AC-4: DAO-тесты (Robolectric) зелёные.

## 14. Тест-кейсы

- TC-1 (Robolectric): upsert/delete по файлу; LIKE-запросы поиска заголовков.
- TC-2 (unit): маппинг OrgDocument → кэш-строки.
- TC-3 (unit): инвалидация по fingerprint.

## 15. Зависимости

- От: S-004 (парсер), S-005 (обновление после сохранения). На: S-007 (agenda использует индекс).

## 16. Open Questions

- OQ-004 (FTS vs скан).
