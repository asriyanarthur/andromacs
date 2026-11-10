# 14. Roadmap

Полное описание майлстоунов. Статусы: ✅ done, 🔨 in progress, ⏳ planned.
Текущий статус всегда в [docs/STATE.md](STATE.md).

---

## M0. Repository bootstrap — ✅

- **Цель:** воспроизводимый старт: репозиторий, документация, сборка, тесты.
- **Ценность:** все будущие агенты работают в одном процессе (SDD).
- **Спеки:** S-001. **Задачи:** T-001…T-010.
- **Критерии:** git init; docs/ADR/specs/tasks; Gradle Kotlin DSL + Version Catalog + wrapper; Compose-скелет «SDD bootstrap successful»; JVM-тесты проходят без Android SDK; `scripts/check.sh` честно сообщает статус; STATE.md актуален.
- **Риски:** среда без Android SDK (снижен: чистый JVM-модуль `:core:io`).

## M1. SAF folder access — ✅ (с оговоркой: сборка/устройство не проверены — нет SDK)

- **Цель:** пользователь выбирает папку, приложение её помнит и показывает `.org`-файлы.
- **Ценность:** первый реальный пользовательский сценарий (US-01, US-02).
- **Спеки:** S-002. **Задачи:** T-011…T-015.
- **Критерии:** pick folder → persistable permission → скан → список файлов; повторный запуск не спрашивает; отзыв разрешения обрабатывается.
- **Риски:** различия SAF-провайдеров; рекурсивный обход на больших деревьях.

## M2. File mirror and file state tracking — ✅ (с оговоркой: Android-сборка, WorkManager и устройство не проверены — нет SDK)

- **Цель:** приватное зеркало + достоверная детекция изменений.
- **Ценность:** скорость открытия; фундамент для Emacs и конфликтов (US-03, US-04, US-19).
- **Спеки:** S-003. **Задачи:** T-016…T-020.
- **Критерии:**
  - hash/size/mtime — ✅ `FileFingerprint` + manifest `state.tsv` (JVM-тесты);
  - копируются только изменённые — ✅ metadata fast path + hash-сверка (JVM-тесты);
  - внешние изменения обнаруживаются — ✅ `MirrorSyncResult.externalChanges` + UI-секция
    (JVM; UI не запускался);
  - зеркало пересоздаётся — ✅ `clearAll` + полная пересборка при следующем sync (JVM);
  - фоновая синхронизация — ✅ реализована (T-020), на устройстве **не проверена**.
- **Риски:** неточный mtime у провайдеров (хэш — истина); большие файлы (потоковый хэш);
  WorkManager/Doze-поведение не проверено на устройстве.

## M3. Outline viewer — ✅ (с оговоркой: `:app`/UI на устройстве не проверены — нет SDK)

- **Цель:** навигация по заголовкам: уровни, TODO, теги, folding (US-05…US-08).
- **Ценность:** ядро UX Org-клиента.
- **Спеки:** S-004. **Задачи:** T-021…T-026.
- **Критерии:**
  - парсер v1 — ✅ T-021/T-022 (заголовки, планирование, свойства, блоки, модель);
  - golden-тесты — ✅ T-023 (7 снапшотов + инварианты `large.org`, edge/структурные);
  - читатель и инкрементальный reparse — ✅ T-024;
  - outline-экран — ✅ T-025 (дерево, TODO/теги/планирование/свойства, переход
    Files→Outline); JVM-логика — 100 тестов, `:app` не собирался;
  - folding — ✅ T-026 (`FoldingState`, toggle/collapseAll/expandAll, меню); JVM 106 тестов;
  - 10k заголовков — плавность на устройстве **не проверена** (ключи LazyColumn готовы).
- **Риски:** `:app`/UI не проверены без SDK; reparse опирается на level-1 секции;
  полная ленивость outline-модели не делалась; folding-состояние в памяти (OQ-006).

## M4. Basic editing and save — ✅ (T-027…T-032 done; Android/SAF/UI не проверены — нет SDK)

- **Цель:** редактирование с честным сохранением и конфликт-детекцией (US-09…US-12).
- **Спеки:** S-005. **Задачи:** T-027 (буфер/загрузка), T-028 (экран редактора),
  T-029 (save pipeline), T-030 (конфликт-диалог), T-031 (undo/redo), T-032 (capture-lite).
- **Критерии:** save через SAF; ревизии; диалог конфликта (Моя/Внешняя/Копия); undo/redo
  (если возможно, иначе явное ограничение); capture-lite.
  - буфер/загрузка — ✅ T-027 (`:core:editor`, byte-exact BOM/переносы, dirty; JVM);
  - экран редактора — ✅ T-028 (Editor/VM, dirty/exit-guard, Outline→Editor);
  - save pipeline — ✅ T-029 (pure conflict/revision pipeline + SAF adapter; Save активен);
  - конфликт-диалог — ✅ T-030 (USE_MINE с recovery внешней версии, KEEP_THEIRS,
    SAVE_COPY с `-N`, FILE_MISSING → копия);
  - undo/redo — ✅ T-031 (snapshot 100/16 MiB, save-rebase, UI-кнопки; selection не
    восстанавливается);
  - capture-lite — ✅ T-032 (`inbox.org`, timestamp-заголовок, create/append через
    pipeline, conflict-retry через USE_MINE);
- **Риски:** неатомарные SAF-провайдеры (fallback-бэкап); потеря правок; OQ-007
  (BOM/переносы); Android/SAF не проверены без SDK; `.conflict-backups` не чистится
  автоматически; undo-история in-memory; capture-путь фиксирован.

## M5. Local index and search — ✅ (T-033…T-036 done; Android/Room/UI не проверены — нет SDK)

- **Цель:** Room-кэш заголовков + поиск (US-13).
- **Спеки:** S-006 (implemented).
- **Критерии:** переиндексация фоново; поиск по заголовкам/тексту; БД пересоздаётся.
  - Room-схема/DAO — ✅ T-033 (KSP 2.3.12 + Room 2.8.5; JVM-маппинг; Room не компилировался
    без SDK);
  - инкрементальный индексатор — ✅ T-034 (`OrgIndexer`, unique worker, status; JVM-тесты,
    WorkManager/Room не проверены);
  - поиск — ✅ T-035 (заголовки/LIKE, ranking, stale; OQ-004: body/FTS5 отложены);
  - UI поиска/статус — ✅ T-036 (`SearchScreen`, `openAtLine`, reindex; UI unverified).
- **Риски:** гонки индекс/файл (всегда keyed по fingerprint); KSP/Room/WorkManager/Compose
  не проверены на SDK; смена папки не очищает индекс (rootId не хранится); body-search
  отложен; agenda-даты нормализуются в M6.

## M6. Simple agenda without Emacs — ✅ (T-037…T-040 done; Android/Compose/Room не проверены — нет SDK)

- **Цель:** «Сегодня»/«Неделя» нативно (US-14, US-15).
- **Спеки:** S-007 (implemented). **Задачи:** T-037 (нормализация дат/OQ-002) ✅,
  T-038 (выборка/группировка) ✅, T-039 (ViewModel + экран) ✅, T-040 (навигация/refresh/M6) ✅.
- **Критерии:** TODO/SCHEDULED/DEADLINE-выборка; переход к заголовку; обновление после sync.
- **Риски:** форматы дат (v1 — распространённые, OQ-002); разделение scheduled/deadline
  в кэше; ручной back stack; Android-часть не проверена. T-037: LocalDate/таймзона
  передаётся из UI, device не проверялся. T-038/T-039: Room/UI unverified; CANCELLED
  считается активным; режимы Today/Week зафиксированы. T-040: автообновление зависит от
  WorkManager/status; device не проверялся.

## M7. Emacs bridge contract — ✅ (T-041…T-044 done; Android/UI/реальный транспорт не проверены — нет SDK)

- **Цель:** интерфейс + протокол + фейк + тесты, без реального бинарника.
- **Спеки:** S-008 (implemented). **Задачи:** T-041 (`:core:emacs` модели/NDJSON/path/
  payload) ✅, T-042 (`EmacsEngine` + Noop/Fake) ✅, T-043 (клиент: таймауты/очередь/
  availability) ✅, T-044 (wiring/статус/закрытие M7) ✅.
- **Критерии:** NDJSON serialization, ошибки, таймауты, fake engine; приложение работает без движка.
- **Риски:** разрастание контракта; реальный канал — M8; клиент проверен только с
  in-memory транспортом; Android/Compose wiring unverified.

## M8. Optional Emacs sidecar integration — ✅ (завершён с оговоркой)

- **Цель:** реальный запуск внешнего процесса (если возможно), за feature flag.
- **Спеки:** S-008 (implemented). **Задачи:** T-045 (stdio/argv) ✅, T-046
  (флаг/фабрика/launcher) ✅, T-047 (настройки/статус) ✅, T-048 (`agenda/build` +
  fallback) ✅, T-049 (ревизии зеркала, уведомления движку, закрытие) ✅.
- **Критерии:** движок включается настройкой ✅; недоступность не влияет на базовый UX ✅;
  agenda/настройки/транспорт/argv/ревизии проверены JVM ✅.
- **Оговорка:** реальный Android-процесс (`ProcessBuilder`/`LocalSocket`), Compose-экраны
  и настоящий Emacs-sidecar **не проверялись** — нет SDK/эмулятора (OQ-001).
  Уведомление движку асинхронное; удаления файлов протокол v1 не передаёт.

## M9. Advanced Org features — ✅ (завершён с оговоркой: Android/UI не проверены)

- **Цель:** refile, properties editor, clocking, links, capture-шаблоны, фильтры agenda.
- **Спека:** [S-009](specs/S-009-advanced-org-features.md) (implemented).
- **Задачи:** T-050 refile ✅, T-051 properties ✅, T-052 clocking ✅, T-053 links ✅,
  T-054 capture-шаблоны ✅, T-055 фильтры agenda/query ✅, T-056 интеграция/закрытие ✅.
- **Критерии:** каждая FR — с JVM-тестами чистого слоя ✅; движок опционален, fallback ✅;
  без новых разрешений (ADR-0010) ✅.
- **Оговорка:** `:app`/Compose/SAF/WorkManager/реальный Emacs не компилировались и не
  проверялись — нет Android SDK/эмулятора.
- **Риски:** семантика Org-паритета (golden-тесты есть, живой Emacs не сверялся);
  `id:`-ссылки и DEADLINE/SCHEDULED-разделение отложены.

---

## M12. Narrowing и фокус на поддереве — ✅ (завершён с оговоркой: instrumented-тесты UI не запускались)

- **Спека:** [S-012](specs/S-012-narrowing-and-subtree-focus.md) (implemented).
- **Задачи:** T-069 чистая модель narrowing/фокуса ✅, T-070 ViewModel + UI ✅,
  T-071 регресс/документация/закрытие ✅.
- **Критерии:** фильтр по TODO/тегу/приоритету/тексту (AND между группами, OR внутри) ✅;
  фокус на поддереве + авто-фокус при открытии по заголовку ✅; сужение до folding,
  ключи строк стабильны ✅; состояние в памяти (OQ-017) ✅.
- **Оговорка:** instrumented-тесты UI (диалог сужения, баннер, контекстное меню) не
  запускались; покрыто unit-тестами ViewModel и lint'ом.

---

## M13. Диагностика: журнал событий и счётчики производительности — ✅

- **Спека:** [S-013](specs/S-013-event-log-and-performance-counters.md) (implemented).
  **ADR:** [0013](adr/0013-event-log-and-performance-counters.md).
- **Задачи:** T-072 чистое ядро `:core:logging` ✅, T-073 Android-обвязка (Logcat + файл +
  экран «Диагностика») ✅, T-074 инструментация приложения ✅, T-075 регресс/документация ✅,
  T-076 E2E на эмуляторе (Maestro) ✅.
- **Критерии:** журнал событий (`nav.*`/`ui.*`/`lifecycle.*`/`error.*`) ✅; счётчики
  производительности по 14 операциям (`perf.*`) с агрегатами ✅; Logcat + ротируемый файл ✅;
  экран «Настройки → Диагностика» с копированием отчёта ✅; без новых зависимостей и без
  выхода в сеть ✅.
- **Оговорка:** instrumented-тесты UI не запускались; поведение покрыто unit-тестами,
  lint'ом и E2E-флоу Maestro на эмуляторе arm64 (API 35) — 4/4 PASS.

---

## Итоговый статус роадмапа

| Milestone | Статус | JVM-проверка | Android/device |
|---|---|---|---|
| M0 Bootstrap | ✅ | — | не проверялся |
| M1 SAF folder | ✅ | — | не проверялся |
| M2 Mirror | ✅ | ✅ | не проверялся |
| M3 Outline/parser | ✅ | ✅ | не проверялся |
| M4 Editing/save | ✅ | ✅ | не проверялся |
| M5 Index/search | ✅ | ✅ | нужен SDK (Room/UI) |
| M6 Agenda | ✅ | ✅ | нужен SDK (Room/UI) |
| M7 Emacs contract | ✅ | ✅ | не проверялся |
| M8 Emacs sidecar | ✅ | ✅ | не проверялся (процесс/Emacs) |
| M9 Advanced Org | ✅ | ✅ | нужен SDK (Compose/SAF) |
| M10 Bundled Emacs (S-010) | ✅ | ✅ | x86_64-запуск не проверен; юр. разбор GPLv3 до релиза |
| M11 Engine semantic methods (S-011) | ✅ | ✅ | instrumented-тесты UI-диалога не запускались; Фаза 4 — только spike |
| M12 Narrowing и фокус (S-012) | ✅ | ✅ | instrumented-тесты UI не запускались |
| M13 Диагностика (S-013) | ✅ | ✅ | E2E Maestro на эмуляторе arm64 (API 35) — 4/4 PASS |

**Итог:** M0–M13 реализованы и закрыты; тесты — **996**, 0 failures (включая
`:app` Robolectric), `scripts/check.sh` — SUCCESS на машине с Android SDK;
E2E (Maestro, 4 флоу) — PASS на эмуляторе arm64. Встроенный Emacs 31.1 проверен на
эмуляторе arm64 (hello/status/agenda/build/file-index/outline-query, fallback).
x86_64-бинарник собран, но на устройстве не запускался; write-path через движок
(capture/refile) — только spike (T-067).

---

## Правило перехода между майлстоунами

Следующий майлстоун начинается только когда: предыдущий по критериям завершён, STATE/BACKLOG обновлены, спецификации следующего — в статусе `accepted`.
