# BACKLOG — АРХИВ: закрытые milestone M0…M44 и исторические разделы

> Это архив (создан 2026-11-16, T-216). Активные задачи — [docs/BACKLOG.md](../BACKLOG.md).
> Ниже — дословное содержимое docs/BACKLOG.md до разделения (кроме шапки).

Детали задач: [docs/tasks/](../tasks/).

## M0 — Repository bootstrap

| Задача | Название | Спека | Статус |
|---|---|---|---|
| T-001 | Инициализация репозитория (git, .gitignore, LICENSE, README, CHANGELOG) | S-001 | done |
| T-002 | Каркас SDD-документации (docs 00–15, STATE, BACKLOG, OPEN-QUESTIONS, DECISIONS) | S-001 | done |
| T-003 | Базовый набор ADR (0001–0010) | S-001 | done |
| T-004 | Шаблоны и начальные спецификации (TEMPLATE, S-001…S-008) | S-001 | done |
| T-004b | Спека S-009 (M9) и декомпозиция T-050…T-056 | S-009 | done |
| T-005 | Gradle-каркас: Kotlin DSL, Version Catalog, wrapper | S-001 | done |
| T-006 | Модуль `:app`: Compose bootstrap-экран | S-001 | done |
| T-007 | Модуль `:core:io` (чистый JVM): fingerprint + change detection + тесты | S-001, S-003 | done |
| T-008 | Корпус тестовых фикстур `test-fixtures/org/` | S-001, S-004 | done |
| T-009 | Скрипты `check.sh` / `maybe-run-tests.sh` | S-001 | done |
| T-010 | Верификационный проход M0 (прогон проверок, актуализация STATE/BACKLOG) | S-001 | done |

## M1 — SAF folder access (спека S-002) — ✅ завершён

| Задача | Название | Статус |
|---|---|---|
| T-011 | Выбор папки: `ACTION_OPEN_DOCUMENT_TREE`, обработка результата | done |
| T-012 | Persistable-разрешение + хранение выбора в DataStore | done |
| T-013 | Рекурсивный скан `.org`-файлов через SAF | done |
| T-014 | Экран списка файлов (Compose) | done |
| T-015 | Обработка недоступной/отозванной папки | done |

> M1 закрыт с оговоркой: Android-сборка и поведение на устройстве не проверены — в окружении
> нет SDK/эмулятора.
> T-012 хранит `folder_uri`, `folder_root_id`, `last_scan_at`; T-013 пишет `last_scan_at` после скана.
> Скан: чистый `FolderTreeScanner` в `:core:io` (+23 JVM-теста), Android-обход через `DocumentsContract`
> (ADR-0011), warnings по недоступным вложенным папкам.
> T-014: список `LazyColumn` с ключом `relativePath`, сортировка mtime desc (`OrgFileSorting`, +6 тестов),
> прогресс скана, пустое состояние, toast-заглушка открытия.
> T-015: `FolderUnavailable` + причины, `FolderAccessErrors` в `:core:io` (+7 тестов), проверка
> на старте/refresh/скане/onResume, OQ-011 закрыт (выбор не стирается).
> OQ-012 закрыт ADR-0011: обход SAF — через `DocumentsContract`, без `androidx.documentfile`.

## M2 — File mirror and file state tracking (спека S-003) — ✅ завершён (с оговоркой)

| Задача | Название | Статус |
|---|---|---|
| T-016 | Скелет менеджера зеркала (структура каталогов) | done |
| T-017 | Трекинг состояния файлов (fingerprint, manifest) | done |
| T-018 | Детекция изменений: added/modified/deleted/внешний конфликт | done |
| T-019 | Политика конфликтов и UI-диалог | done |
| T-020 | Фоновая синхронизация зеркала (WorkManager) | done |

> T-016: `MirrorStore` и `rootIdToDirName` реализованы в `:core:io` (+23 JVM-теста),
> Android-обвязка `AndroidMirrorStore` не собиралась (нет SDK). Имя каталога зеркала —
> `<ASCII-префикс>-<SHA-256>`, raw root id остаётся в DataStore.
> T-017: потоковые SHA-256/copy (8 КиБ), `FileFingerprint.of(path)` потоковый,
> `TrackedFile`/`FileState`, manifest `state.tsv` (line-format v1) в корне зеркала,
> монотонные ревизии, corrupt→empty, `clearAll` удаляет state. +26 JVM-тестов.
> T-018: `MirrorSyncEngine` (metadata fast path, staged-копии + hash во время копирования,
> ADDED/MODIFIED/UNCHANGED/DELETED, external changes, warnings, отмена, прогресс);
> DELETED убирается из manifest, файл зеркала остаётся (T-019). +20 JVM-тестов (130 всего).
> T-019: DELETED-«льгота» (файл зеркала остаётся один полный sync, затем удаляется как
> сирота), orphan cleanup только при полном скане (`scanComplete`), `MirrorStatus` +
> раскрывающаяся секция внешних изменений в списке, sync после каждого скана,
> `conflictCopyName` для M4. +21 JVM-тест (151 всего).
> T-020: `MirrorSyncWorker` (CoroutineWorker; disabled/no-folder → success, revoked/missing →
> failure без retry, provider/IO → retry, отмена пробрасывается), `MirrorSyncScheduler`
> (unique periodic 6 ч + unique manual, EXPONENTIAL 30 с, отмена при отключении/потере папки),
> `mirror_enabled` (DataStore, default true) + `Switch`, общий `MirrorStatusStore`,
> application-level `AppContainer`, mutex в `SafMirrorSyncEngine`. Чистая политика
> `MirrorSyncDecisionPolicy` (+9 JVM-тестов, 160 всего).
> M2 закрыт с оговоркой: Android-обвязка, WorkManager и UI не собирались и не запускались
> (нет SDK); JVM-логика зелёная.

## M3 — Outline viewer (спека S-004) — ✅ завершён (с оговоркой)

| Задача | Название | Статус |
|---|---|---|
| T-021 | Парсер v1: заголовки, TODO, приоритет, теги (чистый JVM) | done |
| T-022 | Парсер v1: планирование, свойства, drawers, src-блоки | done |
| T-023 | Golden-тесты парсера на фикстурах | done |
| T-024 | Outline-модель и читатель документов (зеркало → модель) | done |
| T-025 | Outline-экран: дерево, уровни, бейджи TODO/тегов | done |
| T-026 | Folding: состояние и взаимодействие | done |

> T-021: новый чистый JVM-модуль `:core:parser` (Kotlin 17, без новых зависимостей):
> `OrgLineType`/`OrgLineClassifier`, `HeadlineParser.parseHeadline` с `HeadlineSpec` и
> `TextRange`-позициями, `OrgParseConfig` (TODO/DONE/NEXT/WAITING) и чтение `#+TODO:`.
> Приоритет поддержан и после TODO, и последним токеном title (совместимость с фикстурами);
> теги — Unicode-буквы/цифры + `_@#%`; пустые `::` невалидны. 24 JVM-теста: таблица из 50
> кейсов, classifier, директивы, fuzz-lite (2 000 строк), smoke на 11 фикстурах.
> `scripts/check.sh` гоняет оба JVM-модуля (`:core:io:test :core:parser:test`).

> T-022: `PlanningParser`/`PropertyParser`/`DrawerParser`/`SrcBlockParser`; модели
> `OrgDocument`/`Headline`/`Planning`/`Block`; `OrgParser` (потоковый, дерево, эксклюзивный
> `endLine`, планирование/свойства к ближайшему заголовку, непрозрачные drawers/src,
> незакрытые блоки до EOF); `reparse` был correctness-first (T-024 заменил инкрементальным).
> 60 JVM-тестов
> (10 классов), включая точные позиции `nested.org`, блоки `links-and-blocks.org`,
> `properties.org`, `planning.org`, reparse на всех 11 фикстурах.

> T-023: golden-снапшоты `core/parser/src/test/resources/snapshots/*.snap` — нормализованный
> JSON outline (7 фикстур; `large.org` — инварианты формы), edge-тесты empty/no-final-newline/
> crlf, структурные инварианты диапазонов/блоков на всех 11 фикстурах, update mode
> (`-DupdateSnapshots=true`). 71 JVM-тест (15 классов; +11).

> T-024: `OrgDocumentReader` (Path/InputStream/BufferedReader), `OrgDocumentSource` +
> `PathOrgDocumentSource`/`LinesOrgDocumentSource` (ленивые диапазоны, переоткрытие файла),
> настоящий инкрементальный `reparse` (окно level-1 секции, сдвиг суффикса/блоков,
> безопасные fallback). 92 JVM-теста (17 классов; +21), включая 612 случайных правок и
> perf-смоук на large.org (≈16 прочитанных строк вместо 3 403).

> T-025: навигация Files→Outline вручную (`rememberSaveable` + back), без Compose Navigation;
> `OutlineViewModel`/`MirrorOutlineDocumentRepository` (mirror→parser, Loading/Loaded/Error,
> retry), Material3-экран (TODO-бейджи, приоритет, теги, планирование, свойства, базовый
> folding), чистая логика `OutlineTree`/`TodoBadges` в `:core:parser` (+8 JVM-тестов,
> всего 100). App/instrumented тесты написаны, но не запускались (нет SDK).
> T-026: `FoldingKey(startLine, level)`/`FoldingState` (toggle/collapseAll/expandAll/
> visible, независимые вложенные toggle), folding в `OutlineViewModel`, меню
> «Свернуть/Развернуть все»; +6 JVM-тестов (всего 106). M3 закрыт с оговоркой:
> `:app`/Compose/UI не собирались и не запускались (нет SDK); JVM-парсер/reader/folding
> проверены.

## M4 — Basic editing and save (спека S-005) — завершён (Android-часть не проверена: нет SDK)

| Задача | Название | Статус |
|---|---|---|
| T-027 | Редактор: модель буфера и загрузка (JVM) | done |
| T-028 | Экран редактора и переход из outline | done |
| T-029 | Save pipeline: зеркало → SAF, ревизии | done |
| T-030 | Конфликт-диалог: Моя / Внешняя / Копия | done |
| T-031 | Undo/redo в редакторе | done |
| T-032 | Capture-lite: быстрая заметка в inbox | done |

> T-027: чистый JVM-модуль `:core:editor`, `EditorBuffer` (immutable; BOM/по-строчные
> LF/CRLF/финальный newline, byte-exact round-trip всех 11 фикстур, edit API,
> content-based dirty). 20 JVM-тестов. `check.sh`/`maybe-run-tests.sh` гоняют
> `:core:io:test :core:parser:test :core:editor:test`. M4-задачи T-027…T-032 — done.

> T-028: `EditorViewModel` (Loading/Loaded/Error, content-dirty, exit-guard), `EditorScreen`
> (BasicTextField, dirty-маркер, disabled Save, discard-диалог), переход Outline→Editor;
> `EditorBuffer.editableText/withEditableText` (+5 JVM-тестов, всего 25). App/instrumented
> тесты написаны, не запускались (нет SDK); save — T-029.

> T-029: pure `SavePipeline` в `:core:io` (manifest+fingerprint, conflict/no-write,
> recovery-копия в зеркало, SAF atomic/fallback, upsert revision); `SafExternalFile` +
> `SafSavePipeline` с общим `mirrorMutex`; Editor Save-кнопка/состояния/баннер.
> +14 JVM-тестов (io 174); Android/SAF не проверены (нет SDK); диалог конфликта — T-030.

> T-030: `ConflictResolution`/`ConflictOutcome` + `SavePipeline.resolve/saveCopy`;
> USE_MINE сначала кладёт внешнюю версию в `.conflict-backups/` зеркала (исключена из
> orphan cleanup), KEEP_THEIRS перечитывает внешние байты → зеркало/manifest и чистый
> буфер, SAVE_COPY создаёт sibling `<name>.conflict-<UTC>[-N].org` без перезаписи;
> FILE_MISSING → явное «Сохранить копию». Editor-диалог трёх кнопок и баннеры.
> +16 JVM-тестов (io 191); Android/UI не проверены (нет SDK); undo/capture — T-031/T-032.

> T-031: `EditHistory` — snapshot undo/redo (100 шагов / 16 MiB), save-rebase dirty,
> reset при load/KEEP_THEIRS; кнопки `↶/↷` в TopAppBar. +9 JVM-тестов (editor 41);
> app-тесты написаны, не запускались; cursor/selection не восстанавливаются.

> T-032: `CaptureFormat` (timestamp-заголовок, BOM/CRLF/Unicode) + `CapturePipeline` +
> `SavePipeline.create`; FAB/`CaptureScreen`/VM, `inbox.org` в корне, refresh и баннер.
> При конфликте — перечитывание последней версии + USE_MINE recovery. +16 JVM-тестов
> (io 200/editor 41); Android/SAF не проверены. M4 закрыт с оговоркой.

## M5 — Local index and search (спека S-006) — завершён (Android часть не проверена: нет SDK)

| Задача | Название | Статус |
|---|---|---|
| T-033 | Room-схема индекса и DAO | done |
| T-034 | Инкрементальный индексатор из зеркала | done |
| T-035 | Поиск по индексу и переход к позиции | done |
| T-036 | Экран поиска и статус индекса | done |

> T-033: KSP 2.3.12 + room-compiler 2.8.5 (ADR-0008); Room `org_files`/`headlines`,
> индексы `(filePath,startLine)`, todo, plannedDate; `IndexDao` с транзакционным
> `replaceFile`; JVM-маппинг в `:core:parser` (+8 тестов, parser 114); Robolectric
> `IndexDaoTest` 6 написан, не запускался; Room/KSP не компилировались (нет SDK).
> `agenda_entries` и нормализация дат — M6.

> T-034: `OrgIndexer` — skip неизменённых без чтения, new/modified → parse+replace,
> re-check fingerprint перед записью, удаление stale, per-file errors и отмена;
> `IndexWorker`/unique work/`IndexStatus`; enqueue после sync и save. +8 JVM-тестов
> (parser 122); Room/WorkManager не проверены (нет SDK).

> T-035: OQ-004 решён — M5 ищет только заголовки (LIKE + `OrgSearch` ranking), тело/FTS5
> отложены. `SearchQuery`/`SearchResult`/`OrgSearch` (exact→prefix→substring, фильтры,
> limit, Unicode), `RoomSearchRepository` + `indexStale`, `SearchViewModel` (debounce);
> `OutlineScreen(initialStartLine)` scroll. +9 JVM-тестов (parser 131); Room/UI не
> проверены.

> T-036: `SearchScreen`/`SearchRoute` — поле ввода, результаты с TODO/подсветкой/позицией,
> empty/loading/error, stale + reindex, `IndexStatus`; entry в Files, `openAtLine` навигация
> и Back в поиск. `SearchHighlighter` +4 JVM-теста (parser 135); UI/Room не проверены.
> M5 закрыт с оговоркой.

## M6 — Simple agenda without Emacs (спека S-007) — завершён (Android-часть не проверена: нет SDK)

| Задача | Название | Статус |
|---|---|---|
| T-037 | Нормализация дат agenda (OQ-002) | done |
| T-038 | Выборка и группировка agenda | done |
| T-039 | AgendaViewModel и экран «Сегодня/Неделя» | done |
| T-040 | Навигация, обновление и закрытие M6 | done |

> T-037: `AgendaDateParser` — ISO/`<...>`/`[...]`, weekday/time/repeater игнорируются,
> invalid → null; DEADLINE > SCHEDULED, CLOSED исключён; `AgendaEntry`/`AgendaEntryMapper`
> с overdue/today/week и инъекцией today. +9 JVM-тестов (parser 144); OQ-002 закрыт.

> T-038: `AgendaSelector`/`AgendaGroups` — TODO != DONE (CANCELLED включён), группы
> Overdue/Today/ThisWeek/NoDate, weekEnd exclusive, стабильная сортировка;
> `RoomAgendaRepository` + `getAgendaCandidates`. +9 JVM-тестов (parser 153); Room не
> проверен. T-039/T-040 done.

> T-039: `AgendaView` (Today = Overdue+Today; Week = Overdue+Today+ThisWeek+NoDate),
> `AgendaViewModel` (mode/refresh/error), `AgendaScreen` (FilterChip, секции/counts,
> строки, empty/error), entry «Agenda» в Files, `openAtLine`-навигация. +4 JVM-теста
> (parser 157); UI/Room не проверены. T-040 done.

> T-040: debounce 350 мс refresh по IndexStatus/MirrorStatus, save/capture через
> IndexWorker; back stack Files→Agenda→Outline→Editor проверен ревью; VM-тест debounce.
> M6 закрыт с оговоркой.

## M7 — Emacs bridge contract (спека S-008) — завершён (Android/UI/реальный транспорт не проверены — нет SDK)

| Задача | Название | Статус |
|---|---|---|
| T-041 | `:core:emacs`: модели протокола/NDJSON/path/payload | done |
| T-042 | `EmacsEngine` + Noop/Fake | done |
| T-043 | Клиент: таймауты/очередь/availability | done |
| T-044 | Интеграция Noop/Fake и закрытие M7 | done |

> T-041: новый JVM-модуль `:core:emacs`; ручной JSON/NDJSON, typed calls/results 11
> методов, ошибки `-32700…-32004`, `MirrorPath`, payload 64 KiB/16 KiB. +13 JVM-тестов;
> check.sh включает `:core:emacs:test`. T-042 done.


> T-042: `EmacsEngine`/`EngineAvailability`/`EngineResult`, default timeout 10 s;
> `NoopEmacsEngine` (UNAVAILABLE/-32004) и `FakeEmacsEngine` (FIFO success/error/
> timeout/unavailable, delay, shutdown). Добавлен `kotlinx-coroutines-core` в JVM-модуль.
> +6 JVM-тестов (emacs 19); клиент/транспорт — T-043.

> T-043: `EmacsTransport`/`LineTransport`, `EmacsEngineClient` — очередь 8/busy,
> timeout, id matching, availability/recovery, backoff только idempotent, cancel и
> shutdown; typed result decoders. +11 JVM-тестов (emacs 30); реальный транспорт — M8.

> T-044: `AppContainer.emacsEngine = NoopEmacsEngine`, строка availability в Files,
> seam/точки M8; M7 закрыт с оговоркой (Android/реальный транспорт не проверены).

## M8 — Optional Emacs sidecar integration — завершён (с оговоркой: Android/Emacs не проверены)

| Задача | Название | Статус |
|---|---|---|
| T-045 | Реальный транспорт stdio/Unix socket | done |
| T-046 | Feature flag `emacs_engine_enabled` | done |
| T-047 | Экран настроек Emacs-движка | done |
| T-048 | `agenda/build` через движок | done |
| T-049 | Ревизии зеркала и закрытие M8 | done |

> T-045: `StdioEmacsTransport` (NDJSON framing/EOF/close/cancelActive) и `ProcessSpec`
> (argv без shell, env/path whitelist). Unix socket отложен.
> T-046: DataStore-флаг `emacs_engine_enabled` (default false) + `emacs_engine_command`,
> `EmacsEngineFactory`/`EmacsEngineProvider` (Noop ↔ Client), `JvmProcessLauncher`
> (argv без shell, env whitelist). +12 JVM-тестов (emacs 53) на реальных
> `echo`/`cat`/`env`; Android launcher/settings UI не проверялись (нет SDK).
> T-047: `EmacsCommandValidator` (абсолютный путь, без shell/`~`/пробелов/NUL),
> `feature.settings` (switch, поле пути, статус/версии, retry/shutdown), вход из Files.
> +9 JVM-тестов (emacs 62); Compose/навигация не компилировались (нет SDK).
> T-048: `agenda/build` через движок с native fallback (1 с), маппинг через общий
> `AgendaSelector`, метка источника в UI. +12 JVM-тестов (emacs 74); `:app` не проверен.
> T-049: `MirrorToEngineSync` (manifest → `file/index`/`file/changed`, без содержимого),
> freshness-гейт agenda, хуки sync/save, `hello`+reconcile при включении/рестарте;
> +10 JVM-тестов (emacs 84). M8 закрыт с оговоркой (нет SDK/реального Emacs).

## M9 — Advanced Org features (S-009 implemented) — завершён (с оговоркой: Android/UI не проверены)

| Задача | Название | Статус |
|---|---|---|
| T-050 | Refile заголовка между файлами | done |
| T-051 | Редактор свойств (PROPERTIES) | done |
| T-052 | Clocking | done |
| T-053 | Org-ссылки и переходы | done |
| T-054 | Шаблоны capture | done |
| T-055 | Фильтры agenda и произвольный запрос | done |
| T-056 | Интеграция, QA и закрытие M9 | done |

> Спека: [S-009](../specs/S-009-advanced-org-features.md) (accepted) — сначала спека,
> затем задачи (SDD). Открытые вопросы: OQ-013/OQ-014.
> T-050: `RefileEngine` (сдвиг уровней/same-file/CRLF/BOM/пустые строки),
> `SavePipeline.preflight` + `RefileCommit` (preflight обоих файлов, rollback),
> `MirrorRefileRepository`, `feature.refile`, долгий тап в outline. +17 JVM-тестов
> (editor 51, io 207); Compose/SAF не проверялись. Движковый `refile/run` отложен.
> T-051: `PropertiesEditor` (read/set/remove/clear, порядок planning→drawer, CRLF/BOM,
> валидация, удаление drawer'а вместе с последним свойством), `feature.properties`,
> вход «Свойства…». +16 JVM-тестов (editor 67); Compose/SAF не проверялись.
> T-052: `ClockEngine` (CLOCK-строки/:LOGBOOK:, один активный clock, `--HH:MM` и
> полночь, totals), `MirrorClockRepository`, меню «Начать/Остановить отсчёт» и строка
> «Время: …» в outline. +14 JVM-тестов (editor 81); UI/SAF не проверялись.
> T-053: `OrgLinkParser`/`OrgLink` (парсер), `LinkResolver` (безопасные пути, `::NN`,
> `::*Heading`, external/id), кликабельные ссылки в заголовках, переход/скролл/диалог
> копирования. +21 JVM-тест (parser 167, io 218); `:app` не проверен.
> T-054: `CaptureTemplate`/рендеринг/валидация/JSON-кодек, DataStore CRUD, чипы и менеджер
> шаблонов, `SafSavePipeline.captureTemplate` (custom требует существующий файл).
> +12 JVM-тестов (editor 92, io 219); UI/SAF не проверялись; движковый capture не используется.
> T-055: `AgendaFilter`/теги в entry/`TagJsonCodec`, `loadQuery`, query-режим с
> сообщениями, чипы/поле query. +11 JVM-тестов (parser 176, emacs 86); `:app` не проверен.
> T-056: регресс 573 JVM-тестов (0 failures), аудит навигации/DI/док, BackHandler на
> второстепенных экранах, S-009 → implemented, M9/проект закрыты. `:app`/androidTest
> **не компилировались** — нужен SDK; M10 не декомпозирован (проект закрыт).

## M10 — Bundled Emacs engine (S-010, ADR-0012 accepted)

| Задача | Название | Статус |
|---|---|---|
| T-057 | ADR-0012 accepted, спека S-010, декомпозиция | done |
| T-058 | Сборка: пиннинг Termux-пакетов, jniLibs/assets, ABI-split, GPL-пакет | done |
| T-059 | Рантайм: распаковка данных, встроенный `libemacs.so`, настройки | done |
| T-060 | Мост `andromacs-bridge.el` (NDJSON/JSON-RPC: hello/status) | done |
| T-061 | E2E на эмуляторе arm64, размеры, закрытие M10 | done |

> Спека: [S-010](../specs/S-010-bundled-emacs-engine.md); решение —
> [ADR-0012](../adr/0012-bundle-emacs-binary.md) (accepted). Источник бинарника —
> Termux `emacs` 31.1-3 (aarch64/x86_64), пиннинг и sha256 —
> [app/emacs-dist/packages.tsv](../../app/emacs-dist/packages.tsv), провенанс и
> GPLv3-обязательства — [app/emacs-dist/MANIFEST.md](../../app/emacs-dist/MANIFEST.md).
> Флаг `emacs_engine_enabled` по-прежнему `false` по умолчанию (ADR-0005).
> T-058: `scripts/emacs-dist.py` (скачивание + sha256 + ELF `DT_NEEDED`-замыкание
> + `DT_RUNPATH=$ORIGIN` + имена `lib*.so` + zip lisp), `app/emacs-dist/*`
> (manifest/лицензия), Gradle `prepareEmacsDist`, ABI-splits, `useLegacyPackaging`.
> T-059: `BundledEmacs`/`BundledEmacsInstaller`, `EmacsEngineConfig.bundled`,
> ветка встроенного запуска в фабрике, `EMACSLOADPATH`/`EMACSDATA` в whitelist,
> настройки (режим/статус). +10 JVM-тестов.
> T-060: `andromacs-bridge.el` — hello/status/cancel/shutdown, `-32601`/`-32700`.
> T-061: E2E на эмуляторе arm64 — `emacs engine ready: GNU Emacs 31.1 /
> andromacs-bridge 1 (protocol 1)`; процесс `libemacs.so` под uid приложения;
> APK 14.3 → 44.0 MB (arm64); 885 тестов, `check.sh` SUCCESS.
> Найденные на устройстве дефекты: `Redirect.DISCARD` (нет в Android) и двойной
> LF в клиенте — исправлены. Непроверено: x86_64-запуск, юридический разбор GPLv3.

## M11 — Семантические методы движка (S-011, accepted)

| Задача | Название | Статус |
|---|---|---|
| T-062 | `agenda/build` в мосте + self-test + E2E на эмуляторе | done |
| T-063 | OQ-016: таймаут 3 s, лимиты, `truncated` | done |
| T-064 | `file/index` + `file/changed` (org-element-индекс) | done |
| T-065 | `outline/query` в мосте + клиентское декодирование | done |
| T-066 | Интеграция `outline/query` в UI (меню outline) | done |
| T-067 | Spike: `capture/run`/`refile/run` — только анализ рисков | done |
| T-068 | Закрытие M11 (регресс, STATE/BACKLOG/CHANGELOG) | done |

> Спека: [S-011](../specs/S-011-engine-semantic-methods.md). Мост реализует
> `agenda/build`, `file/index`, `file/changed`, `outline/query`; query — org
> MATCH. OQ-016 закрыт: таймаут 3 s, лимит 2000 entries/60 KB, `truncated`.
> E2E: «Agenda: Emacs» + записи движка; `file/index=3`, `file/changed=1`;
> outline-запрос `LEVEL=2`; fallback «нативная · Emacs не ответил» после kill.
> Self-test моста: 36 проверок против реального бинарника.
> Фаза 4 (write-path) — только spike T-067; рекомендация M12 — «движок
> считает, приложение пишет».
> Тесты: **896** (io 219, parser 176, editor 92, emacs 99, app 310), 0 failures;
> `scripts/check.sh` — SUCCESS. APK: 43.97 → 44.00 MB (arm64), 44.22 → 44.25 MB
> (x86_64) — прирост только за счёт моста и кода (+30 KB).

## M12 — Narrowing и фокус на поддереве (S-012) — завершён (с оговоркой: instrumented-тесты UI не запускались)

| Задача | Название | Статус |
|---|---|---|
| T-069 | Чистая модель narrowing/фокуса в `:core:parser` | done |
| T-070 | ViewModel + UI: «Сузить…», баннер, фокус на поддереве | done |
| T-071 | Регресс, документация, закрытие M12 | done |

> Спека: [S-012](../specs/S-012-narrowing-and-subtree-focus.md) (accepted → implemented).
> T-069: `OutlineFilter`/`OutlineNarrowing` + чистая `narrow(roots)` (фокус → поддерево,
> фильтр → совпавшие + предки, как `org-sparse-tree`); +20 JVM-тестов (parser 176 → 196).
> T-070: `OutlineViewModel.narrowing` (`setFilter`/`focusTo`/`toggleFocus`/
> `focusToStartLine`/`clearNarrowing`), авто-фокус по `initialStartLine` (открытие по
> заголовку из agenda/поиска/ссылки → видны текущая заметка и потомки, как в Orgzly);
> UI: «Сузить…» (чипы TODO/тегов из документа, приоритет A/B/C, текст), баннер с
> «Показать весь файл», «Фокус на поддереве» в контекстном меню, «Ничего не найдено»;
> сужение до folding, ключи строк `startLine`; +9 unit-тестов `:app`.
> T-071: регресс `./scripts/check.sh` — SUCCESS (Android SDK 36 на машине), тесты **934**
> (io 219, parser 196, editor 92, emacs 99, app 328), 0 failures; lint и assembleDebug —
> SUCCESS; OQ-017 закрыт дефолтом «в памяти».

## M13 — Диагностика: журнал событий и счётчики производительности (S-013, ADR-0013)

| Задача | Название | Статус |
|---|---|---|
| T-072 | Чистое ядро `:core:logging` (LogRecord/EventLog/счётчики/форматтер) | done |
| T-073 | Android-обвязка: Logcat + файл + экран «Диагностика» | done |
| T-074 | Инструментация приложения: переходы, кнопки, тайминги | done |
| T-075 | Регресс, документация, закрытие M13 | done |
| T-076 | E2E на эмуляторе через Maestro (4 флоу + раннер) | done |
| T-077 | Проба производительности на реальном `.org`-файле | done |

> Спека: [S-013](../specs/S-013-event-log-and-performance-counters.md) (accepted → implemented).
> ADR: [0013](../adr/0013-event-log-and-performance-counters.md).
> T-072: новый чистый JVM-модуль `:core:logging` — `LogRecord` (событие/тайминг/счётчик),
> `LogSink`, `PerformanceCounters` (count/total/min/max/average), `EventLog` (фасад:
> события, `measure`/`measureSuspend`, кольцо последних 500 записей), `LogFormatter`;
> +26 JVM-тестов (io 219, parser 196, editor 92, emacs 99, **logging 26**).
> T-073: `AppLog` (process-wide реестр), `LogcatSink` (теги `AndromacsEvent`/`AndromacsPerf`/
> `AndromacsCount`, warning ≥ 500 мс), `FileLogSink` (`diagnostics.log` во внешней папке
> приложения, ротация 512 КБ, запись в фоне), `DiagnosticsViewModel` + `DiagnosticsScreen`
> («Настройки → Диагностика»: агрегаты по суммарному времени, последние записи,
> «Скопировать отчёт», «Очистить»); +13 unit-тестов `:app`.
> T-074: инструментация — `nav.*` (по одному переходу на смену экрана), `ui.*` (кнопки всех
> экранов), `perf.*` (14 операций: scan/sync/mirror/index/outline/editor/capture/refile/
> properties/search/agenda), `lifecycle.*`, `error.*`; +5 unit-тестов `:app`.
> T-075: регресс `./scripts/check.sh` — SUCCESS (Android SDK 36 на машине), тесты **996**
> (io 219, parser 196, editor 92, emacs 99, logging 26, app 364 = 182 × 2 варианта сборки),
> 0 failures; lint и assembleDebug — SUCCESS. Документы: `docs/11-performance.md`
> (раздел «Диагностика»), `docs/05-architecture.md` (модуль `:core:logging`), DECISIONS,
> STATE/BACKLOG/CHANGELOG.
> Оговорка: instrumented-тесты UI не запускались (нужен эмулятор); журнал и экран
> проверены unit-тестами и lint'ом.
> T-076: E2E на эмуляторе через **Maestro** (как в соседнем проекте zaluka) — ассерты по
> accessibility-дереву, без распознавания скриншотов: `.maestro/00_setup_folder.yaml`
> (выбор папки через системный SAF-пикер), `10_diagnostics.yaml` (экран «Диагностика»:
> `perf.*`/`nav.*`/`ui.*`, копирование отчёта, очистка), `20_navigation.yaml`
> (`nav.search`/`nav.agenda`/`nav.settings`), `30_outline.yaml` (открытие файла, заголовки,
> `perf.outline.load`); раннер `.maestro/run.sh` (сборка → эмулятор → фикстуры → APK →
> `pm clear` → флоу → артефакты → остановка эмулятора). Все 4 флоу — **PASS** на
> эмуляторе arm64-v8a (API 35).
> T-077: проба производительности на **реальном** файле пользователя (`home.org`:
> 412 KiB, 10 831 строка, 1 005 заголовков, уровни 1–7): JVM-проба `HomeOrgPerfTest`
> (11 операций, разбор 12–31 мс) + дробление `perf.outline.load` на
> `perf.outline.read` (9–13 мс) и `perf.outline.parse` (495–1 957 мс на эмуляторе) +
> тайминги folding/сужения (0–3 мс) + E2E-флоу `40_perf_home_org.yaml`. Вывод: узкое
> место — разбор на медленном ART, а не диск и не представление дерева; бюджет
> «1 МБ → outline ≤ 300 мс» на эмуляторе не выполняется. Файл персональный — в git не
> попадает, пробы сами пропускаются без него.

## M14 — Производительность: «не тормозить» (S-014, ADR-0015)

| Задача | Название | Статус |
|---|---|---|
| T-078 | Быстрый путь разбора (диспетчер по первому символу строки) | done |
| T-079 | Прогрев парсера в фоне при старте приложения | done |
| T-080 | Замеры, регресс и закрытие | done |

> Спека: [S-014](../specs/S-014-fast-outline-open.md) (`accepted` → `implemented`).
> ADR: [0015](../adr/0015-fast-org-parse.md) (в объёме — быстрый путь + прогрев;
> кэш разбора и прогрессивный разбор отложены с критериями пересмотра).
> T-078: в `:core:parser` добавлен диспетчер `FastPath` — строка классифицируется по
> первому непробельному символу, и зовётся только парсер, который может сработать
> (`*` → заголовок, `#+` → src, `:` → drawer, `SCHEDULED:`/`DEADLINE:`/`CLOSED:` →
> planning; иначе — ни одного вызова парсера). Сравнение planning-ключей
> **регистронезависимое** (`scheduled:` — валидная planning-строка). Тот же отбор
> применён к `isClose` в режимах SRC/DRAWER/PROPERTIES. **Инвариант «быстрый путь ==
> полный путь»** (`FastPathEquivalenceTest`): документ разбирается дважды — быстрым
> путём и «полным» (как до T-078) — и результаты должны совпасть; проверено на 11
> фикстурах, 2 000 fuzz-документах и реальном `home.org` (10 831 строка). Снапшоты
> разбора не изменились. Замеры «до/после» на **одном AVD** (arm64-v8a, API 35; «до» —
> APK из коммита до T-078): разбор `home.org` **67 → 27 мс** тёплый и 100 → 55 мс
> холодный (×2); `perf.outline.parse` первого открытия 123–129 → **69–70 мс**;
> `perf.outline.load` 124–132 → **71–78 мс**. E2E: 5/5 PASS на обоих APK.
> T-079: `ParserWarmUp` (`:core:parser`) разбирает маленький **синтетический**
> документ (заголовки, planning, `:PROPERTIES:`, src-блок) и ничего не возвращает;
> `ParserWarmUpRunner` (`:app`) запускает его на `applicationScope` — вне main thread и
> вне пути UI, до первого открытия файла, без пользовательских данных; длительность
> пишется в журнал диагностики как `perf.parser.warmup` (13–20 мс, видна на экране
> «Диагностика»). Журнал приложения передаётся в раннер явно, чтобы фоновая задача
> не писала в тот журнал, который окажется установленным к моменту её завершения.
> **Оговорка T-080:** числа T-077 (холодный разбор 1 897–1 957 мс) на том же AVD
> сегодня не воспроизводятся (100 мс) — T-077 мерил первый разбор в процессе сразу
> после старта приложения; прогоны разных дней нельзя сравнивать, корректно только
> «до/после» на одном AVD. NFR-15 (повторное открытие ≤ 100 мс) на эмуляторе не
> выполнен (130–180 мс) — это аргумент в пользу отложенного кэша разбора (OQ-020),
> но решение требует замеров на реальном устройстве (OQ-018).

## M15 — Rust-ядро разбора Org (спека S-015) — этапы 0–7 завершены, T-089 (устройство/E2E/закрытие) в работе

| Задача | Название | Спека | Статус |
|---|---|---|---|
| T-081 | Каркас Rust-ядра: workspace, вендоринг, сборка, Gradle-упаковка | S-015 | done |
| T-082 | Минимальный разбор: заголовки/уровни/TODO, golden-паритет (AC-1) | S-015 | done |
| T-083 | Свойства и теги: паритет | S-015 | done |
| T-084 | Таблицы и вложенные списки из CST | S-015 | done |
| T-085 | Полный синтаксис: блоки кода, ссылки, экспортные ключевые слова | S-015 | done |
| T-086 | Мост Kotlin↔Rust: UniFFI + JNI, адаптер, откат (AC-2) | S-015 | done |
| T-087 | Инкрементальный разбор + bincode-кэш | S-015 | done |
| T-088 | Замена роли Emacs-sidecar: agenda/index/update, конфликты | S-015 | done |
| T-089 | Замеры, E2E, закрытие M15 | S-015 | in-progress |

> Спека: [S-015](../specs/S-015-rust-parser-core.md) (accepted), решение —
> [ADR-0016](../adr/0016-rust-parser-core.md). Этапы 0–2 и 5 реализованы: крейт
> `rust/org-parser` (сканер v1 + tree-sitter-org вендором + JNI-мост +
> bincode-формат), 7 golden-снапшотов воспроизведены **побайтово**, паритет
> Rust == Kotlin на всех 11 фикстурах (`RustParserParityTest`), suite
> `:core:parser` — 200 тестов зелёные; Rust-движок выбирается автоматически,
> Kotlin-парсер — запасной путь (NFR-14). T-084/T-085 отложены до роста
> syntax-слоя (v1-семантика закрыта сканером); T-087 — кэш готов в ядре
> (`cache.rs`), ожидает подключения в приложении.

## M16 — Rust — единственный парсер; Emacs — «хвост» Org-семантики (ADR-0017, S-016) — T-098/T-099 сделаны, «хвост» не начат

| Задача | Название | Спека | Статус |
|---|---|---|---|
| T-090 | Правило выбора движка: обязательное поле в шаблоне задачи + docs/15 | S-016 | todo |
| T-091 | Agenda по произвольному org-query через sidecar (`EmacsOrgQuerySource`, диалог) | S-016 | todo |
| T-092 | Расширение `outline/query`: match-выражения, фильтры по планированию | S-016 | todo |
| T-093 | Протокол записи для движка: `revision`/`hash`, CAS, журнал `.engine-writes/`, recovery, конфликты | S-016 | todo |
| T-094 | `capture/run` через движок: предпросмотр + запись через save-pipeline | S-016 | todo |
| T-095 | `refile/run` через движок: двухфайловый commit с rollback | S-016 | todo |
| T-096 | `export/run`: html/txt через зеркало → SAF | S-016 | todo |
| T-097 | E2E на эмуляторе arm64 (Maestro) + замеры; обновление STATE/BACKLOG/CHANGELOG | S-016 | todo |
| T-098 | Удаление Kotlin-парсера (`:core:parser`): Rust — единственный источник модели | ADR-0017 | done |
| T-099 | Сборка только под arm64-v8a (x86_64 убираем) | ADR-0017 §2 (OQ-028), ADR-0012 | done |

> **Решения (2026-11-11):** [ADR-0017](../adr/0017-rust-only-parser-emacs-for-the-tail.md)
> (accepted) — Rust-ядро единственный парсер, Emacs остаётся в APK для сценариев
> вне модели, правило выбора движка обязательно. Спека
> [S-016](../specs/S-016-emacs-sidecar-for-unsupported-org-semantics.md) —
> **propose (`draft`)**, ждёт решения пользователя.
> **Порядок:** T-090 → T-091/T-092 (read-only) → T-093 (протокол записи) →
> T-094…T-096 (write-path) → T-097. T-098 (удаление Kotlin-парсера) — **done**:
> Rust-ядро единственный движок, деградация «нет `.so`» даёт понятное сообщение
> (`parser_unavailable`) вместо падения. T-099 (arm64-only) — **done**: x86_64
> убран из сборки, OQ-028 закрыт.

## M17 — Narrowing в режиме редактирования (S-017) — **реализован**

| Задача | Название | Спека | Статус |
|---|---|---|---|
| T-100 | `OutlineFocus` — устойчивый якорь фокуса в `:core:parser` | S-017 | done |
| T-101 | `NarrowingSession` — состояние сужения в сессии | S-017 | done |
| T-102 | `EditorWindow`/`replaceWindow` — правка диапазона в `:core:editor` | S-017 | done |
| T-103 | Сужённый режим редактора: VM, экран, баннер | S-017 | done |
| T-104 | Регресс, E2E и закрытие M17 | S-017 | done |
| T-105 | SAF-запись: переименование не должно оставлять дубликат файла | S-017, S-005 | done |

> **Принято и реализовано (2026-11-11).** Спека:
> [S-017](../specs/S-017-narrowing-in-editor.md) (`implemented`) — «narrow работает и
> в режиме редактирования»: сжатый сценарий «сузил → нажал „Редактировать“ →
> правлю только поддерево, остальной файл сохраняется байт-в-байт». Ключевые
> решения пользователя: (1) в редакторе сужается именно **поддерево** (как
> `org-narrow-to-subtree`), кнопка «Показать весь файл» возвращает обзор;
> (2) переносится **только фокус**, фильтр (TODO/тег/приоритет/текст) остаётся
> понятием дерева; (3) сужение **живёт в сессии** — переживает переходы
> outline↔editor и перезагрузку документа, сбрасывается по «Показать весь
> файл» или если фокус больше не находится.
>
> T-100: `OutlineFocus(title, level, startLine)` — якорь фокуса вместо
> `focusStartLine`; `resolveFocus` пере-разрешает якорь (amend S-012 FR-6).
> T-101: `NarrowingSession` — общепроцессное per-path состояние; `load()`
> пере-разрешает якорь вместо сброса (amend S-012 FR-10).
> T-102: `EditorWindow`/`replaceWindow` — запись только в диапазон, байты вне
> диапазона не меняются (побайтовые тесты на 4 фикстурах).
> T-103: сужённый редактор — баннер «Сужено: <заголовок>» + «Показать весь
> файл»; undo/redo/dirty/save — по всему файлу.
> T-104: регресс `scripts/check.sh` — SUCCESS (1070 JVM-тестов, 0 failures, lint
> 0 errors); E2E Maestro — новый флоу `50_narrow_edit.yaml` (narrow → edit →
> save) PASS на эмуляторе arm64 + проверка содержимого файла через adb.
> T-105 (побочная находка E2E): SAF-запись на DocumentsUI не заменяла документ
> при rename, а создавала «demo (1).org», а UI показывал «Сохранено» — правка
> терялась. Теперь имя после rename проверяется, при несовпадении — прямая
> перезапись исходного файла с честным «Сохранено (провайдер без атомарной
> замены)».
>
> Без новых модулей/зависимостей и без ADR (ADR-0017 §4: Rust/нативно, Emacs
> не участвует). OQ-030/OQ-031 решены.

## M18 — Видимость версии сборки

| Задача | Название | Статус |
|---|---|---|
| T-106 | Версия приложения в UI: «Настройки → О приложении» + «Диагностика» | done |

> **T-106 (2026-11-11).** Приложение больше не «молчит» о своей версии:
> `versionName`/`versionCode` (`0.1.0 (1)`) не менялись с M0, поэтому добавлен
> идентификатор сборки — короткий git-коммит, запечённый в `BuildConfig`
> (`GIT_COMMIT`; `+dirty` при изменённом рабочем дереве, `unknown` вне git).
> Показывается в «Настройках» (секция «О приложении») и в «Диагностике», а
> также входит в копируемый отчёт — теперь баг можно привязать к коммиту.
> Модель — `AppVersion` (plain Kotlin), +10 JVM-тестов, instrumented-тест
> экрана настроек, E2E-флоу `60_app_version.yaml` — PASS на эмуляторе arm64.
> Без новых модулей/зависимостей и без ADR.

## M21 — Кнопка «Назад» отменяет сужение в outline

| Задача | Название | Статус |
|---|---|---|
| T-111 | Системный «Назад» снимает сужение и остаётся в файле | done |

> **T-111 (2026-11-12).** После сужения по тапу кнопка «Назад» (стандартная
> андроидовская) **отменяет сужение**, а не выходит из файла (M21,
> [S-019](../specs/S-019-narrowing-on-tap.md) FR-7).
>
> - **Зачем.** «Назад» сразу закрывал файл, а сужение оставалось в
>   `NarrowingSession` — при следующем открытии того же файла дерево снова было
>   суженным, и объяснить это было нечем.
> - **Что изменилось.** `OutlineViewModel.cancelNarrowing()` снимает сужение
>   файла (фокус **и** фильтр — как «Показать весь файл») и возвращает `true`,
>   если сужение было. `BackHandler` в `OutlineRoute`: пока сужение активно —
>   снимает его и **остаётся в файле**; иначе — выход из файла, как раньше.
>   Кнопка «‹» в шапке экрана не менялась (всегда выходит из файла). Новое
>   событие журнала `ui.outline.narrow_cancel`.
> - **Что не менялось.** Модель и семантика сужения (S-012 FR-1…FR-5), перенос
>   фокуса в редактор (S-017), Emacs не участвует (ADR-0017 §4).
> - **Тесты.** +4 JVM-теста (`OutlineViewModelTest.cancelNarrowing…` и
>   одноразовый авто-фокус), instrumented-тест экрана outline (системный «Назад»
>   снимает сужение и не вызывает `onBack») — **PASS** на эмуляторе arm64, новый
>   E2E-флоу `.maestro/36_outline_back_cancels_narrowing.yaml` — PASS; регресс
>   00/10/20/30/30a/35/50/60 — PASS (10/10).
> - Без новых модулей/зависимостей и без ADR.

## M20 — Narrowing по тапу в outline

| Задача | Название | Статус |
|---|---|---|
| T-109 | Тап по строке сужает дерево до задачи и её потомков | done |

> **T-109 (2026-11-12).** Одиночный тап по строке outline **сужает дерево** до
> этого заголовка и всех его потомков (M20,
> [S-019](../specs/S-019-narrowing-on-tap.md)).
>
> - **Зачем.** Добраться до фокуса на поддереве можно было только долгим тапом
>   → меню → «Фокус на поддереве» — три действия ради одного намерения. Одиночный
>   тап при этом был занят сворачиванием ветки.
> - **Что изменилось.** Тап по строке → `toggleFocus` (сужение; повторный тап по
>   тому же заголовку — назад). Сворачивание переехало на **шеврон** (`▸`/`▾`) и
>   на пункт контекстного меню «Свернуть поддерево»/«Развернуть поддерево» —
>   шеврон на экране мелкий, folding должен оставаться доступным. Тап по шеврону
>   **не** сужает дерево (вложенный clickable перехватывает жест).
> - **Что не менялось.** Модель и семантика сужения (S-012 FR-1…FR-5), перенос
>   фокуса в редактор (S-017), контекстное меню строки, Emacs не участвует
>   (ADR-0017 §4).
> - **Тесты.** +3 JVM-теста (`OutlineViewModelTest`), instrumented-тест экрана
>   outline (тап по строке / тап по шеврону), новый E2E-флоу
>   `.maestro/35_outline_narrow_tap.yaml` — PASS на эмуляторе arm64; регресс
>   00/10/20/30/30a/50/60 — PASS. `scripts/check.sh` — SUCCESS (1100 JVM-тестов,
>   0 failures).
> - Без новых модулей/зависимостей и без ADR.

## M19 — Содержимое заметки рядом с заголовком

| Задача | Название | Статус |
|---|---|---|
| T-107 | Тело заголовка в модели (Rust-ядро) и в outline | done |
| T-108 | Регресс, замеры и закрытие M19 | done |

> **T-107 (2026-11-12).** Содержимое заметки видно **под заголовком** прямо в
> outline — без открытия файла и без режима редактирования (M19,
> [S-018](../specs/S-018-body-alongside-headline.md)).
>
> - **Где считается тело.** Rust-ядро (ADR-0017 — единственный источник модели
>   OrgDocument): обычные текстовые строки приписываются ближайшему открытому
>   заголовку, до первого подзаголовка. Планинг, `:PROPERTIES:`, прочие
>   drawer'ы, `#+BEGIN_SRC…#+END_SRC`, комментарии (`#…`) и ключевые строки
>   (`#+…`) в тело **не входят**; текст подзаголовка — подзаголовку.
> - **Формат.** Поле `body` добавлено в плоский блоб заголовка (последним полем);
>   версия кэша разбора 1 → 2 (старые записи пересоздаются — кэш производный,
>   ADR-0004); golden-снапшоты Rust и Kotlin обновлены и остались **побайтово
>   равны** (оракул миграции не ослаблен); инкрементальный разбор (`reparse`)
>   по-прежнему равен полному, включая тело.
> - **UI.** Текст — отдельным блоком под метаданными (стиль `bodyMedium`,
>   `onSurfaceVariant`); превью 3 строки с многоточием, длинный текст
>   раскрывается на месте («Показать целиком» / «Свернуть»). Пустое тело не
>   занимает места.
> - **Замеры.** Полный разбор `home.org` (402 KiB, 10 831 строка): 12 мс → 13 мс
>   (шум); бюджеты NFR-10/NFR-14 не нарушены. Модули и зависимости не
>   менялись; Emacs не участвует (ADR-0017 §4).
>
> Открытые вопросы: OQ-032 (тело в agenda/поиске — нужен индекс тела),
> OQ-033 (усечение тела в модели).
>
> **T-108 (2026-11-12).** Регресс и закрытие M19: `./scripts/check.sh` —
> SUCCESS (1096 JVM-тестов, 0 failures; Rust — 19 cargo-тестов); замеры на
> `home.org`: полный разбор 12 мс → 13 мс (шум), инкрементальный — 18 мс
> (бюджеты NFR-10/NFR-14 целы); E2E на эмуляторе arm64 — новый флоу
> `.maestro/30a_outline_body.yaml` PASS, полный прогон — **8/8 PASS**.
> Прогон вскрыл **предсуществующую хрупкость** флоу `20_navigation`: ассерты
> проверяли события, лежащие ровно за нижним краем списка, а высота блока
> «Производительность» зависит от длины чисел замеров («148 мс» — две строки,
> «73 мс» — одна). Проверено на APK без M19 — падение то же, причина не в
> M19. Флоу исправлен через `scrollUntilVisible`.

## Дальше (контур, без детальных задач)

- M6 (S-007): agenda T-037…T-040 (завершён с оговоркой).
- M7 (S-008): Emacs-контракт T-041…T-044 (завершён с оговоркой).
- M8: sidecar T-045…T-049 — завершён с оговоркой (Android/Emacs не проверены).
- M9: T-050…T-056 done — **M0–M9 завершены** (JVM зелёный; Android-часть ждёт SDK).
- M10: не декомпозирован; возможные направления — в OPEN-QUESTIONS и этом разделе.
- M10: контур после M9 (см. roadmap).
- **M10 (2026-10-29):** встроенный бинарник Emacs в APK —
  [ADR-0012](../adr/0012-bundle-emacs-binary.md) accepted, спека S-010,
  задачи T-057…T-061 (см. раздел M10 выше).
- **M11 (2026-10-29):** семантические методы движка — [S-011](../specs/S-011-engine-semantic-methods.md)
  accepted/implemented, задачи T-062…T-068 (см. раздел M11 выше). Write-path
  (`capture/run`/`refile/run`) — только spike T-067.
- **M12 (2026-11-10):** narrowing и фокус на поддереве — [S-012](../specs/S-012-narrowing-and-subtree-focus.md)
  accepted/implemented, задачи T-069…T-071 (см. раздел M12 выше).
- **M13 (2026-11-10):** диагностика — [S-013](../specs/S-013-event-log-and-performance-counters.md)
  accepted/implemented, [ADR-0013](../adr/0013-event-log-and-performance-counters.md),
  задачи T-072…T-077 (см. раздел M13 выше).
- **M14 (2026-11-11):** производительность «не тормозить» — цель №1 продукта
  ([ADR-0014](../adr/0014-performance-as-a-product-goal.md), NFR-08…NFR-13).
  **Спека:** [S-014](../specs/S-014-fast-outline-open.md) (**accepted** → **implemented**),
  решение — [ADR-0015](../adr/0015-fast-org-parse.md). Ускорение разбора Org-документа:
  **в объёме** A (быстрый путь: отбраковка по первому символу строки, regex только
  там, где возможен) + F (прогрев парсера в фоне при старте); **отложено** B (кэш
  разбора) и D (прогрессивный разбор) — с критериями пересмотра; **отклонено** C
  (outline из Room) и E (предразбор в фоне). Причина найдена и **измерена**: ≈ 4
  регулярки на каждую строку (≈ 40 000 regex-вызовов на файл в 10 831 строку) —
  75–80% времени разбора на ART (проба headroom: 153–157 мс из 166–228 мс; с быстрым
  путём — 30–39 мс, ×3–5).
  **T-078** (быстрый путь) и **T-079** (прогрев) — сделаны; T-080 (замеры и закрытие) —
  в работе. Подробности — в разделе M14 выше.

## M22 — Панель выбора файла (Orgzly-подобная) и поиск по regex (S-020) — ✅ реализован (T-112…T-115, 2026-11-12)

| Задача | Название | Спека | Статус |
|---|---|---|---|
| T-112 | Чистые функции: `FileListFilter` (`:core:io`), `ContentSearch`/`RegexMatcher` + подсветка и заголовок-владелец строки (`:core:parser`), JVM-тесты | S-020 | done |
| T-113 | Поиск по тексту файлов: потоковое чтение зеркала + `MirrorContentSearch` (`:core:io`) + репозиторий (`:app`), режим/область в `SearchViewModel`, экран: переключатели, ошибка regex, лимиты, `perf.search.scan` | S-020 | done |
| T-114 | Панель выбора файла: `DrawerHost` + `FileDrawerContent`, список из `FolderSetupViewModel`, фильтр, «Обновить список», пункты «Поиск»/«Agenda»/«Настройки», широкий экран, приоритет «Назад» | S-020 | done |
| T-115 | Кнопка «Поиск» в панели и в шапке outline, переходы, amend S-006 FR-4 и S-019 FR-7, E2E Maestro, регресс, замеры, обновление STATE/BACKLOG/CHANGELOG/docs | S-020 | done |
| T-116 | Maestro E2E без рутинных PNG: удаление 27 `takeScreenshot`, снимки только при ошибке, полный регресс | S-013 | done |

> **Реализовано (2026-11-12, T-112…T-115).** Спека:
> [S-020](../specs/S-020-file-drawer-and-regex-search.md) (`implemented`) — две связанные вещи:
>
> 1. **Выдвижнаяся панель слева со списком `.org`-файлов** — как в Orgzly.
>    Доступна с экранов outline / agenda / поиск; открывается «☰» в шапке или
>    свайпом с левого края; выбор файла — **один тап** (сейчас — «Назад» →
>    список → тап); текущий файл выделен; есть фильтр по имени/пути и
>    «Обновить список»; на широком экране (≥ 840 dp) — постоянная панель.
> 2. **Кнопка «Поиск»** — в панели и в шапке outline (сейчас поиск доступен
>    только с экрана файлов) **и два синтаксиса/корпуса поиска**:
>    - синтаксис: «Текст» (как сейчас) | «Регулярное выражение»
>      (`java.util.regex`);
>    - корпус: «Заголовки» (индекс Room, как сейчас) | «Текст файлов»
>      (построчный проход по зеркалу — все файлы или текущий), с фрагментом
>      строки и переходом к заголовку-владельцу найденной строки.
>
> **Решения пользователя (подтверждены при принятии):** режим/область по
> умолчанию — «Текст»/«Заголовки» (поведение M5 не ломается); regex-синтаксис —
> Java, не Emacs-регексп; панель в редакторе **не** открывается (риск потери
> несохранённых правок); поиск по телу — сканом зеркала, не индексом FTS5.
>
> Требует **amend** S-006 FR-4 (поиск расширен режимами и корпусами) и
> S-019 FR-7 (первый шаг «Назад» — закрыть панель) — amend применены вместе с
> принятием спеки. **Не требует** новых модулей, зависимостей и ADR: Material3
> (`ModalNavigationDrawer`, `PermanentNavigationDrawer`) уже подключён, Emacs не
> участвует (ADR-0017 §4).
>
> Открытые вопросы OQ-034…OQ-038 **решены** (2026-11-12, S-020 §18):
> Java-regex, панель в редакторе не открывается, скан зеркала вместо FTS5,
> ограничение длины запроса 256 + отмена, постоянная панель с 840 dp.
>
> Проверено на устройстве (T-115): E2E-флоу `37_drawer_search.yaml` +
> регресс — **12/12 PASS** на эмуляторе arm64; замеры `perf.search.scan` — в
> [docs/11-performance.md](../11-performance.md).
>
> **T-116 (2026-11-13, сопровождение тестов):** удалены 27 рутинных PNG из
> Maestro-флоу; полный прогон — **11/11 PASS**, в успешном OUT_DIR **0 PNG**;
> при ошибке снимок упавшего шага и финальный экран сохраняются.

## M23 — Настраиваемые ключевые слова TODO/DONE (S-021) — ✅ реализован (T-117…T-120, 2026-11-13)

| Задача | Название | Спека | Статус |
|---|---|---|---|
| T-117 | Модель `TodoKeywordSet` + Emacs-формат (`TodoKeywordSpec`), применение в `AgendaSelector`/`AgendaFilters`/`TodoBadges` (`:core:parser`) | S-021 | done |
| T-118 | `#+TODO:` файла как набор ключевых слов (`OrgTodoKeywords`), применение в `OrgDocumentReader`, ключ кэша разбора с набором | S-021 | done |
| T-119 | Настройка «Настройки → Ключевые слова TODO»: DataStore (`todo_keywords`), UI, валидация, сброс (`:app`) | S-021 | done |
| T-120 | Проводка: разбор (outline), индекс Room, отбор строк повестки, сброс индекса при смене набора, бейджи в outline | S-021 | done |
| T-121 | Регресс, E2E-флоу `65_todo_keywords.yaml`, документы, закрытие M23 | S-021 | done |

> **Реализовано (2026-11-13, T-117…T-120).** Спека:
> [S-021](../specs/S-021-todo-keywords-config.md) (`implemented`).
>
> **Запрос пользователя:** «CANCEL — как ещё один DONE» + «настройка, какие есть
> TODO и какие DONE, как в Emacs org-mode».
>
> - **Формат настройки — Emacs** (`org-todo-keywords`):
>   `TODO NEXT WAITING | DONE CANCELLED CANCEL`; `|` отделяет завершённые;
>   fast-access суффиксы (`TODO(t)`) отбрасываются.
> - **По умолчанию завершённые — `DONE`, `CANCELLED` и `CANCEL`:** отменённая задача
>   больше не попадает в повестку и рисуется бейджем «DONE» в outline.
> - **Приоритет:** `#+TODO:` в самом файле → настройка пользователя →
>   встроенный набор.
> - **Где применяется:** разбор документа (outline), индекс Room, отбор строк
>   повестки, бейджи outline, фильтры повестки.
> - **Инвалидация кэшей:** ключ кэша разбора включает набор; смена набора
>   сбрасывает индекс Room (производные данные, ADR-0004) и ставит
>   переиндексацию в очередь.
> - **Проверено:** `scripts/check.sh` — SUCCESS (1211 тест, 0 failures; Rust
>   19/19; lint 0 errors; `assembleDebug` OK); полный Maestro на эмуляторе
>   arm64 — **12/12 PASS** (включая новый флоу `65_todo_keywords.yaml`).
> - **Ограничения:** «завершённость» в повестке — по **глобальной** настройке
>   (OQ-039); импорта workflow из файла в настройку нет (OQ-040).

## M24 — Повестка — домашний экран; файлы — из панели (S-022) — ✅ реализован (T-122…T-124, 2026-11-13)

| Задача | Название | Спека | Статус |
|---|---|---|---|
| T-122 | Спека S-022 + чистое правило домашнего экрана (`StartDestination`) + JVM-тесты | S-022 | done |
| T-123 | UI: домашний экран в `MainActivity`, пункт «Папка» в панели, «Назад» по контексту, instrumented-тесты | S-022 | done |
| T-124 | E2E (Maestro): флоу под новый домашний экран + новый `70_agenda_home.yaml`; регресс; документы | S-022 | done |

> **Запрос пользователя (2026-11-13):** «сделай чтобы первый экран был agenda.
> а выбор конкретных файлов был доступен через свайп влево (как сейчас)».
> Решения пользователя: первый экран — повестка; список `.org`-файлов — в
> панели слева (свайп по экрану / «☰»); экран «Файлы .org» остаётся и
> доступен из панели (пункт «Папка»).
>
> - **Правило домашнего экрана — чистая функция** (`StartDestination.home`):
>   `Loaded`/`Loading` → повестка; `NoFolder`/`FolderUnavailable`/`Error` →
>   экран «Файлы .org»; пересканирование после проблемы с папкой удерживает
>   экран файлов. JVM-тесты (9) — T-122.
> - **«Назад» по контексту** (T-123): домашняя повестка → выход из приложения
>   (кнопки «Назад» в шапке нет); повестка с экрана файлов → экран файлов;
>   повестка при открытом файле → outline; поиск → экран-источник (в том числе
>   экран файлов).
> - **Приоритет «Назад» у панели — явно** (`LocalDrawerOpen`): пойман
>   регрессом (E2E-флоу 37): с домашним экраном-повесткой «Назад» при
>   открытой панели закрывал файл вместо панели.
> - **Панель:** новый пункт «Папка» (`drawer-folder`) — экран «Файлы .org»;
>   журнал: `ui.drawer.folder/search/agenda/settings`.
> - **Проверено:** `scripts/check.sh` — SUCCESS (1229 тестов, 0 failures; Rust
>   — 19/19; lint — 0 errors; `assembleDebug` OK); полный Maestro на эмуляторе
>   arm64 — **13/13 PASS** (включая новый флоу `70_agenda_home.yaml`).
> - **Оговорка:** свайп, начинающийся у самого левого края (≈5% ширины), на
>   устройствах с жестовой навигацией перехватывает системный жест «Назад»
>   (ограничение платформы); «☰» работает всегда.

## M25 — Сворачиваемые разделы повестки (S-023) — ✅ реализован (T-126…T-127, 2026-11-13)

| Задача | Название | Спека | Статус |
|---|---|---|---|
| T-126 | Модель (`AgendaUiState.collapsedSections`) + сворачиваемый заголовок раздела + тесты | S-023 | done |
| T-127 | E2E: фикстура с просроченными задачами + флоу `75_agenda_fold.yaml`; регресс; документы | S-023 | done |

> **Запрос пользователя (2026-11-13):** «сделай в агенда foldable даты, чтобы
> просроченные можно было свернуть».
>
> - **Тап по заголовку раздела** (шеврон «▸»/«▾») сворачивает/разворачивает
>   раздел; в свёрнутом разделе остаётся заголовок с **полным** счётчиком,
>   строки скрыты.
> - **Состояние — в `AgendaViewModel`:** переживает обновление данных, смену
>   режима и переходы между экранами; между запусками приложения не
>   сохраняется (OQ-043).
> - **Журнал:** `ui.agenda.toggle_section` (атрибут `section`).
> - **Проверено:** `scripts/check.sh` — SUCCESS (1231 тестов, 0 failures; Rust
>   — 19/19; lint — 0 errors; `assembleDebug` OK); полный Maestro на эмуляторе
>   arm64 — **14/14 PASS** (включая новый флоу `75_agenda_fold.yaml` и новую
>   фикстуру `agenda.org`; артефакты: `.maestro/out/20261113-123820`).

## M26 — Повестка видит правку файла вне приложения (amend S-007 FR-5) — ✅ реализован (T-128, 2026-11-13)

| Задача | Название | Спека | Статус |
|---|---|---|---|
| T-128 | Фоновая сверка папки при выходе приложения на передний план → индекс → повестка; тесты; документы | S-007 (FR-5), amend S-003 FR-9 | done |

> **Запрос пользователя (2026-11-13):** «после редактирования scheduled в файле на
> завтрашний день, agenda не обновилась (показывался что задача в прошлом)».
>
> - **Диагностика (эмулятор arm64):** правка `SCHEDULED` **в приложении** работает
>   (зеркало → манифест → индекс Room → повестка). Правка **вне приложения**
>   (настольный Org, синхронизация с ПК) не была видна: зеркало и индекс хранили
>   прежние даты, а сверка запускалась только при старте процесса, по «Обновить
>   список» и раз в 6 ч. Цепочка «правка → индекс → повестка» корректна — не
>   хватало момента запуска.
> - **Исправление:** `FolderSetupViewModel.syncInBackground()` — фоновая сверка
>   папки (скан SAF + sync зеркала + переиндексация) при выходе приложения на
>   передний план (`MainActivity.onStart`); экран файлов не мигает
>   «Сканирование…», список обновляется на месте; пауза 30 с.
> - **Тесты:** `FolderSetupViewModelTest` (+3), `SafOrgIndexerTest` (новый, 2).
> - **Проверено на устройстве:** правка файла вне приложения стала видна после
>   возврата в приложение — «Просрочено (18)» → «Просрочено (16)».

## M27 — Повестка обновляется после правки задачи внутри приложения (amend S-007 FR-5) — ✅ реализован (T-129, 2026-11-13)

| Задача | Название | Спека | Статус |
|---|---|---|---|
| T-129 | Прямая пересборка индекса после сохранения + подписка повестки в activity-scoped ViewModel; тесты; документы | S-007 (FR-5), amend S-005 FR-2 | done |

> **Запрос пользователя (2026-11-13):** «проверь почему не обновляется agenda
> после редактирования записи… открываю одну задачу из прошлого, меняю ей дату
> на сегодня и возвращаюсь в экран агенды, ожидаю что запись появится в списке
> на сегодня, но этого не происходит». Уточнения: правка — в редакторе (строка
> `SCHEDULED:`), «Сохранить» нажато («Сохранено»), запись не появилась совсем.
>
> - **Диагностика:** цепочка данных исправна — новый тест `AgendaEditChainTest`
>   (Robolectric, реальная обвязка) показывает: сохранение → манифест →
>   `SafOrgIndexer` → `RoomAgendaRepository` доезжает до повестки. Подозревались
>   два других звена: **момент пересборки индекса** (только через WorkManager — с
>   задержкой и с риском отмены) и **доставка события обновления** (подписка
>   жила в экране и терялась, пока повестка закрыта).
> - **Исправление:** `AppContainer.indexInvalidated()` — прямой проход индекса в
>   фоне сразу после сохранения (плюс прежний путь через WorkManager);
>   `AgendaViewModel` — подписка на статус индекса/зеркала переехала из экрана
>   во ViewModel (activity-scoped, переживает смену экрана).
> - **Тесты:** `AgendaViewModelTest` (+2), `AgendaEditChainTest` (новый, 2),
>   E2E-флоу `80_agenda_edit_refresh.yaml` (новый) на эмуляторе arm64 (API 35):
>   правка `SCHEDULED` → «Сохранить» → назад в повестку → строка задачи с новой
>   датой.
> - **Честно:** на текущем коде (T-128) сценарий проходит и без исправления —
>   на эмуляторе баг не воспроизводится. Исправление закрывает оставшиеся
>   хрупкости (зависимость от WorkManager; потеря события при закрытом экране).
>   Для окончательного диагноза по устройству пользователя нужен отчёт
>   «Диагностика» (метка сборки + журнал событий).
> - **Продолжение разбора (T-130):** на устройстве повестка **обновляется
>   корректно** — по журналу после сохранения идут `perf.index.pass` (×2) и
>   `perf.agenda.query` (×2), в индексе Room `plannedDate = <2026-11-13 Fri>`,
>   в списке — «Сегодня (1) → Задача из прошлого · 2026-11-13 · edit-flow.org».
>   Причина «не видно совсем» — **порядок разделов**: «Сегодня» стоит после
>   «Просроченного», а просроченных 27+ → строка уезжает за экран.

## M28 — «Просрочено» в повестке свёрнуто по умолчанию (amend S-023 FR-A7) — ✅ реализован (T-130, 2026-11-13)

| Задача | Название | Спека | Статус |
|---|---|---|---|
| T-130 | Раздел «Просрочено» свёрнут при запуске приложения; тесты; документы | S-023 (FR-A7) | done |

> - **Решение пользователя:** порядок разделов **не трогать** («Просрочено»,
>   «Сегодня», «На этой неделе», «Без даты» — S-007 FR-3), но «Просрочено»
>   сворачивать по умолчанию при запуске — тогда «Сегодня» видно сразу.
> - **Правка:** `AgendaViewModel` — начальное состояние `collapsedSections`
>   содержит `OVERDUE`; тап пользователя перекрывает дефолт до перезапуска
>   приложения (S-023 FR-A5/FR-A7).
> - **Тесты:** `AgendaViewModelTest` (+1, переписан тест сворачивания); E2E на
>   эмуляторе arm64: `75_agenda_fold.yaml` (дефолт + сворачивание),
>   `80_agenda_edit_refresh.yaml` (правка даты видна в «Сегодня» без длинной
>   прокрутки), `10_diagnostics.yaml` (прокрутка вверх к кнопке отчёта).

## M29 — Улучшения повестки и редактора (S-024) — ✅ реализован (T-131…T-140, 2026-11-14)

| Задача | Название | Спека | Статус |
|---|---|---|---|
| T-131 | Диагностика обновления повестки и статистика индекса | — (продолжение M27) | done |
| T-132 | Удаление чипов тегов с экрана повестки | S-024 | done |
| T-133 | Режим повестки «Без даты» | S-024 | done |
| T-134 | Жесты строки повестки (долгий тап — narrowing, тап — меню) | S-024 | done |
| T-135 | Экран справки повестки (синтаксис org-запросов) | S-024 | done |
| T-136 | Редактор: выбор даты | S-024 | done |
| T-137 | Редактор: панель модификаторов клавиатуры (Esc/Ctrl/Alt/Shift/Tab) | S-024 | done |
| T-138 | E2E-регресс S-024 | S-024 | done |
| T-139 | Ревизия keybar: двухслойная панель со стрелками | S-024 (рев.) | done |
| T-140 | 2-я ревизия keybar: стрелки всегда видны, кластер в два ряда | S-024 (рев. 2) | done |

> Раздел синхронизирован 2026-11-14 (отставал от CHANGELOG/спеки). Детали —
> [S-024](../specs/S-024-agenda-and-editor-improvements.md) (`implemented`) и
> [CHANGELOG](../../CHANGELOG.md). E2E — 15/15 PASS на эмуляторе arm64.

## M30 — Инструменты качества: CI-хук + instrumented-тесты — ✅ реализован (T-141…T-142, 2026-11-14)

| Задача | Название | Спека | Статус |
|---|---|---|---|
| T-141 | Минимальный CI: pre-push хук + workflow-файл | — | done |
| T-142 | Починить хронические падения instrumented-тестов (расширена до всего connected-сьюта) | — | done |

> План архитектурного оздоровления (ревью 2026-11-14, директива пользователя
> «остальные рекомендации делай по процессу»).
> **T-141:** `.githooks/pre-push` (гоняет `scripts/check.sh`, обход
> `--no-verify`), `scripts/install-hooks.sh`, `.github/workflows/check.yml`
> (инертен до remote).
> **T-142 (три раунда):** connected-сьют — **97 тестов, 0 failures** (1 skipped
> — легитимный assume). Продуктовый баг: `clockTotal` не рендерился с T-052 —
> индикатор «Время: …» возвращён в строку outline. Тест-сторона: merged-дерево
> (`useUnmergedTree`), фолд скролла (`performScrollTo`), точные матчеры
> (`substring = true`), дизамбигуация «inbox.org». Проверено tester'ом на
> эмуляторе arm64 (API 35): 16/16 + 6/6 целевые классы, E2E 15/15 подтвердил
> отсутствие регрессий от новой строки.

## M31 — Унификация фоновых проходов пересборки индекса (S-025) — ✅ реализован (T-143…T-144, 2026-11-14)

| Задача | Название | Спека | Статус |
|---|---|---|---|
| T-143 | `StatusStore<T>` + `IndexCoordinator` — единый путь пересборки | S-025 | done |
| T-144 | Регресс, E2E, документы, закрытие M31 | S-025 | done |

> [S-025](../specs/S-025-unified-index-pipeline.md) (`implemented`): устранена
> раздвоенность путей индексации (WorkManager + прямая корутина T-129) — класс
> багов M27. `StatusStore<T>` — одна реализация статус-хранилища;
> `IndexCoordinator` — единственная точка прохода (инвалидация из
> save/capture/sync/keywords/worker, коалисинг до одного отложенного прохода,
> общий `mirrorMutex`, `IndexStatus` и `perf.index.pass` только оттуда).
> **Проверено:** `scripts/check.sh` — SUCCESS (JVM 1300 тестов, 0 failures;
> Rust 19/19; lint 0 errors; `assembleDebug` OK); E2E на эмуляторе arm64 —
> **15/15 PASS без правок флоу** (артефакты `.maestro/out/20261114-143528`);
> в журнале флоу 80 после `ui.editor.save` — ровно один `perf.index.pass`
> (files=5 indexed=1 skipped=4), `perf.index.pass` ×2 → ×1 на устройстве.
> **Честно:** connected-сьют — 5 хронических падений (Settings ×2, FolderSetup
> ×1, `OutlineScreenTest` ×2) на merged-дереве; к S-025 не относятся, чинятся в
> M30/T-142 (раунд 2). Подробности — [CHANGELOG](../../CHANGELOG.md).

## M32 — Typed-стек навигации (S-026, ADR-0019) — ✅ реализован (T-145…T-147, 2026-11-14)

| Задача | Название | Спека | Статус |
|---|---|---|---|
| T-145 | Модель `Screen`/`NavState`/`BackRouting` + JVM-тесты матрицы | S-026 | done |
| T-146 | Миграция `MainActivity` и экранов на стек | S-026 | done |
| T-147 | Регресс, E2E 15/15 без правок флоу, документы, закрытие M32 | S-026 | done |

> [S-026](../specs/S-026-typed-navigation-stack.md) (`implemented`),
> [ADR-0019](../adr/0019-typed-navigation-stack.md): единый диспетчер «Назад»
> вместо ~20 флагов и распределённых BackHandler — класс багов M24 закрывается
> структурно; без новых зависимостей.
> **T-145:** `Screen` (12 целей), `NavState` (push/pop/replace + `Saver`),
> `BackRouting` — 31 JVM-тест матрицы S-026 §8; `NavTransitions.openAgenda`
> (+8 тестов, push вместо `replaceAll`).
> **T-146:** `MainActivity` **572 → 84** строки (только роутинг), граф экранов —
> `ui/AppRoot.kt`, единственный `NavigationBackHandler` + `ScreenBackGuard`;
> удалены `LocalDrawerOpen`, распределённые `BackHandler` и `DrawerBackPolicy`;
> ключи ViewModel и события `nav.*`/`ui.*.back` сохранены.
> **T-147 (гейт):** `scripts/check.sh` — SUCCESS (JVM **1370**, 0 failures,
> 0 skipped; Rust 19/19; lint 0 errors; `assembleDebug` OK); connected-сьют —
> 97 тестов, 0 failures, 1 skipped (штатный assume; `OutlineScreenTest` 16/16);
> E2E на эмуляторе arm64 — **15/15 PASS без правок `.maestro/*.yaml`**
> (артефакты `.maestro/out/20261114-160301`) — поведение не изменилось.
> **Отклонение (честно):** редкий edge «папка вылечилась, пока открыта повестка
> с экрана файлов» — «Назад» ведёт на повестку-корень вместо «Файлы»; матрицей
> §8 и E2E-флоу не покрыт.

## M33 — ContentObserver на папке пользователя (S-027) — ✅ реализован (T-148…T-149, 2026-11-14)

| Задача | Название | Спека | Статус |
|---|---|---|---|
| T-148 | `FolderObserver` + проводка в lifecycle + тесты | S-027 | done |
| T-149 | Проверка на эмуляторе, OQ-003/OQ-044, закрытие M33 | S-027 | done |

> [S-027](../specs/S-027-saf-content-observer.md) (`implemented`): `FolderObserver`
> — `ContentObserver` на tree URI в `onStart`/unregister в `onStop`, debounce
> 2 с, журнал `mirror.observer.registered/.unregistered/.changed`, деградация
> при `SecurityException`; 12 JVM-тестов. Поллинг сохранён целиком —
> наблюдатель только ускоритель.
> **Проверено (T-149, эмулятор arm64 API 35, externalstorage):** провайдер
> **не уведомляет** — за 15 с ноль событий после внешней правки через adb;
> правка видна только через onStart-сверку T-128 (overdue 19→18, this_week
> 4→5); собственная запись приложения тоже без `.changed`; искусственная
> нотификация на API 35 невозможна. Флоу 85 не добавлялся.
> **Честно (OQ-044):** на эмуляторе observer — **no-op**, live-цепочка
> observer→sync не проверена (ограничение инструментов/API 35), upstream
> покрыт 12 тестами, downstream sync→index→agenda — на устройстве. OQ-003
> закрыт (поллинг + observer-ускоритель); OQ-044 открыт с критерием «проверка
> на устройстве пользователя — `mirror.observer.changed` в отчёте
> „Диагностики“». Регресс: `scripts/check.sh` SUCCESS (JVM **1397**), E2E
> 15/15 PASS без правок флоу.

## M34 — Аудит редактора на больших файлах — ✅ аудит завершён (T-150, 2026-11-14)

| Задача | Название | Спека | Статус |
|---|---|---|---|
| T-150 | Замеры + анализ редактора на 400 КиБ (без изменения поведения) | — | done |
| T-151 | P0-фиксы редактора: autofill-краш на 400 КиБ, двойной учёт `EditHistory` | — | in-progress |

> Источник — ревью 2026-11-14, п.7: `BasicTextField(String)` на весь файл,
> undo-снапшоты до 16 МиБ, keybar S-024 без замеров.
> **T-150 (этап 1):** статический анализ (≈6 операций O(файла) и 4–6 полных
> копий на keystroke), JVM-проба `EditorLargeFileProbeTest` + фикстура
> `large-400k.org` (399 КиБ в git); найден дефект учёта
> `EditHistory.totalBytes` (undo на 400 КиБ → 1 шаг после ~40 правок).
> **T-150 (этап 2, эмулятор):** `perf.outline.load` 579–758 мс (parse 566) vs
> 192 мс; открытие — Skipped ≈ 9.2–9.6 с; набор 20 символов — ANR + `FATAL
> TransactionTooLargeException` 409 388 байт (Autofill semantics), SIG 9;
> PSS 149 vs 93 МиБ (~90× файла). Нарушены NFR-10 (оговорка ADR-0014),
> «main thread ≤ 16 мс» и «память ≤ 3×»; боль — синхронная раскладка/
> отрисовка всего документа, не загрузка/разбор.
> **Дальше:** T-151 — минимальные P0-фиксы (**реализованы** 2026-11-14:
> autofill исключён на корне окна — `TransactionTooLargeException` устранён;
> `EditHistory.totalBytes` считает снапшот один раз — undo не схлопывается;
> верификация на эмуляторе — в T-153). Решение пользователя по объёму S-028
> (2026-11-14): **минимальный объём P1** — см. M35.

## M35 — Редактор на больших файлах: P1-фиксы (S-028) — ✅ реализован (T-151…T-154, 2026-11-14)

| Задача | Название | Спека | Статус |
|---|---|---|---|
| T-151 | P0: autofill-краш на 400 КиБ + двойной учёт `EditHistory.totalBytes` | — (багфикс) | done (частично: undo ✅; autofill — 2 раунда FAIL, AC-1 передан T-154/S-029) |
| T-152 | P1: dirty из одного места, кэш `editableText`, ≤2 O(файла)/≤4 МиБ на keystroke | S-028 | done |
| T-153 | Гейт: check.sh + connected + E2E 15/15 + замеры | S-028 | done (числа собраны; AC-5 S-028 — FAIL по крашу, передан S-029) |
| T-154 | Guard: диалог подтверждения при редактировании файлов > 150 КиБ (после T-164 — только для строки > 96 КиБ) | — (защита ввода) | done (верифицирован на эмуляторе) |

> [S-028](../specs/S-028-editor-large-file-p1.md) (`implemented` с ревизией):
> P1-цели достигнуты — мусор на keystroke **19.4 → 2.21 МиБ** (home.org),
> ~6 → 2 прохода O(файла), editor.load 20–22 → 16 мс, Java heap −3 МиБ; гейт:
> JVM **1414**/0, connected **97/0**, Maestro **15/15 без правок флоу**.
> **Краш autofill точечно не лечится** (раунды 1–2 T-151: decorView-флаг и
> `disableAutofillServices` Compose-путь не блокируют; FATAL 409 388 Б
> воспроизведён) ⇒ решение пользователя: guard (T-154) + фаза 2 — оконный
> редактор (S-029, M36). ANR раскладки (~1.4 с/символ на эмуляторе) — тоже
> фаза 2.

## M36 — Оконный редактор: фаза 2 (S-029) — ✅ реализован (T-155…T-164, 2026-11-14)

| Задача | Название | Спека | Статус |
|---|---|---|---|
| T-155 | Спайк: матрица 4 подходов, байткод-факт autofill, черновик ADR-0020, декомпозиция | S-029 | done |
| T-156 | Оконные примитивы `EditorBuffer`: O(window) чтение + preserve-endings правка | S-029 | done |
| T-157 | Чистый контроллер окна `EditWindowController` (JVM) | S-029 | done |
| T-158 | UI: `BasicTextField` в окне, скролл, offset-перевод T-136/keybar/DatePicker | S-029 | done |
| T-159 | VM/навигация: оконная правка, narrowing, undo, `Screen.Editor.initialStartLine` | S-029 | done |
| T-160 | Метрика `perf.editor.window`, фикс дубля `large_file_warning`, предикат guard'а | S-029 | done |
| T-161 | Финальный гейт: E2E-флоу 90 «набор в large-400k.org», замеры, снятие guard'а, закрытие | S-029 | done (16/16 PASS, check-90 10/10, JVM 1521, connected 99/0) |
| T-162 | Фикс раунда 1: десинк координат `fieldValue`↔окно (scroll-петля удалена) | S-029 | done |
| T-163 | Починка E2E-артефактов: флоу 40 под guard, флоу 90 без `hideKeyboard`-ловушки | S-029 | done |
| T-164 | Guard-switch («строка > 96 КиБ») + финальные правки флоу 40/90 | S-029 | done (проверен вручную) |

> [S-029](../specs/S-029-windowed-editor.md) (`implemented`) +
> [ADR-0020](../adr/0020-windowed-editor.md) (`accepted` 2026-11-14): поле держит
> окно строк (для документов > 150 КиБ) → autofill-посылка ~15 КиБ вместо
> 409 388 Б и раскладка пропорциональны окну; буфер — источник истины
> (preserve-endings правка); файлы ≤ 150 КиБ — прежний путь. Спайк T-155
> доказал байткодом Compose 1.10.2: посылка autofill = весь текст поля,
> `TextFieldState` ленивости не даёт, внешних Apache-2.0-альтернатив нет.
> **Итог гейта (HEAD 05457ea):** `scripts/check.sh` — SUCCESS, JVM **1521**/0
> (app 361×2, editor 213, io 243, parser 218, emacs 99, logging 26); Rust
> 19/0; lint 0 errors; `assembleDebug` OK; connected **99/0** (1 штатный skip);
> Maestro **16/16 PASS** (включая `90_editor_large_typing`; артефакты
> `.maestro/out/20261114-222449`). **Побайтовость:** `check-90.sh` **10/10** —
> размер 409237+21=409258 Б, маркер ровно 1 (offset 19), префикс/хвост
> байт-в-байт, crash-буфер чист, `lastanr` без app, процесс жив,
> `perf.editor.window` + `ui.editor.save` в журнале. **Замеры:** открытие —
> Skipped 554–577 → 8 (≈0.45–0.5 с до видимого текста); набор 20 симв. —
> ANR+FATAL → ≈11 с без ANR (≈0.55 с/симв, латентность IME); окно 5 событий
> (`lines=400`, `bytes≈14921`, `shifts=0`) вместо 2196 телепортов раунда 1;
> `perf.editor.save` 1308 → 760 мс; PSS 149–159 → 125 МиБ, Java 32–35 → 30.8.
> **Guard-switch:** `large-edit.org` открывается сразу (0
> `large_file_warning`); синтетический `longline.org` (строка 100 000 Б) —
> диалог «Очень длинная строка», «Отмена» → outline, файл не изменён.
> **Ограничения (честно):** chunked-scroll polish — чистый скролл упирается в
> границу окна (навигация тапом/кареткой работает), контур M37+;
> composing-guard финально проверяется на устройстве пользователя (Gboard,
> русская раскладка); одна строка > 96 КиБ — guard-диалог (окно по строкам не
> ограничивает binder); эмулятор не эталон (ADR-0014) — итоговые числа OQ-018.

### Дальше (контур, без декомпозиции — M37+)

- Чанк-скролл окна вслед за вьюпортом (UX-polish оконного режима): после фикса
  T-162 окно двигает только каретка — чистый скролл упирается в границу окна
  (≥400 строк запаса; навигация тапом работает). Возврат scroll→window
  репортов без feedback-loop — отдельная задача после зелёного T-161.

- Разделение `AppContainer` (528 строк, ~45 lazy) по доменам + общая утилита
  VM-фабрик вместо 12 копий — после M31/M32.
- Расследование `perf.outline.load`: debug-замеры T-150 (579–758 мс, home.org)
  против итогов M14 (71–78 мс) — деградация возникла МЕЖДУ M14 и M34 и не
  связана с M37–M39 (подтверждено T-175 раунд 1); нужен A/B-замер на APK до
  M34 и профилирование (контур после M39).
- Декомпозиция god-composables (`OutlineScreen` 1521, `EditorScreen` 804,
  `FolderSetupScreen` 758) — после M32.
- Docs-гигиена: STATE → «текущее состояние» + архив-хроника; README/roadmap —
  синхронизация (зона primary).
- S-016 write-path (Emacs capture/refile/export) — ждёт решения пользователя
  (ADR-0018: спека остаётся `draft`).

## M37 — Унификация тапов: короткий — меню, долгий — narrowing (S-032) — ✅ реализован (T-165…T-166, 2026-11-15)

| Задача | Название | Спека | Статус |
|---|---|---|---|
| T-165 | Жесты+навигация: `Screen.Outline.initialFocus`, swap outline, focus из agenda | S-032 | done |
| T-166 | Maestro-флоу 35/36/50/80 под новые жесты | S-032 | done |

> Решение пользователя (2026-11-14): долгий тап — narrowing, короткий — меню,
> единообразно в outline и agenda. Amend S-019 FR-1…FR-3, завершение S-024
> FR-C4 («Открыть» — без сужения, «Открыть с фокусом»/долгий тап — с сужением;
> внутри-спечный OQ-044 S-024 закрывается).

## M38 — Org-лица: подсветка синтаксиса в редакторе и просмотре (S-030) — ✅ реализован (T-167…T-170, T-179, 2026-11-15)

| Задача | Название | Спека | Статус |
|---|---|---|---|
| T-167 | `OrgFaceScanner` — чистый сканер лиц (`:core:parser`) + fuzz-тесты | S-030 | done |
| T-168 | Палитра `OrgFaces` (light/dark) + `LocalOrgFaces` (`:app/ui/theme`) | S-030 | done |
| T-169 | Outline: чипы → Emacs-текст, лица заголовков/body/planning | S-030 | done |
| T-170 | Редактор: `VisualTransformation` подсветки окна (identity-оффсеты) | S-030 | done |

> Решение пользователя: вариант E1 (Kotlin-сканер + VisualTransformation;
> Rust tree-sitter E2 — отложен, критерий пересмотра в S-030 §16). Чипы
> TODO/тегов заменяются Emacs-текстом. Палитра — приближение дефолтов Emacs
> (таблица S-030 §5.5). Оконная механика редактора (ADR-0020) не затрагивается:
> контроль — E2E 90 побайтово.

## M39 — Agenda как в Emacs (S-031) — ✅ реализован (T-171…T-174, T-177, 2026-11-15)

| Задача | Название | Спека | Статус |
|---|---|---|---|
| T-171 | `:core:parser`: `plannedKind`/`dateKind`, `AgendaDays` (группы/заголовки/суффиксы) | S-031 | todo |
| T-172 | Room v2: колонка `plannedKind`, проброс `dateKind`, автопересборка | S-031 | done |
| T-173 | UI повестки: дневные заголовки, Emacs-строка (category/keyword/суффикс/теги), лица | S-031 | done |
| T-174 | Maestro-флоу повестки (70/75/80) под новый формат строки | S-031 | done |
| T-177 | Agenda-строка: сегмент приоритета `[#A]` (добор FR-C2 после T-173) | S-031 | done |

> Решение пользователя: «полный Emacs-формат» — дневные заголовки
> «воскресенье, 15 ноября 2026 W47» внутри секций (секции/свёртка S-022/S-023
> сохраняются), строка `category: TODO title Sched. Nx: <…> :tags:`
> monospace-лицами. Теги возвращаются текстом (амend S-024 FR-A — чипы не
> возвращаются). Time-grid — вне объёма (OQ-S031-1).

## M37–M39 — общий гейт и деплой

| Задача | Название | Спека | Статус |
|---|---|---|---|
| T-175 | Регресс раунд 1: check.sh SUCCESS, миграция v1→v2 OK, Maestro 15/16, check-90 10/10, скриншоты light/dark | S-030/S-031/S-032 | done (раунд 1) |
| T-178 | Фикс флоу 80 (лишний back после S-032) + устойчивость 00 (SAF-пикер) + seed-гигиена run.sh | S-032 | done |
| T-179 | Подсветка редактора: расчёт спанов async+debounce вне keystroke-пути (NFR-1 рев.) | S-030 | done |
| T-180 | Регресс-гейт раунд 2: 16/16 + check-90 10/10 + NFR-1 (рев.) выполнен | S-030/S-031/S-032 | done |
| T-176 | Сборка debug-APK и деплой в папку тестирования | — | done |

## M40 — Задача в outline как в редакторе + org-таблицы (S-033) — ✅ реализован (T-181…T-187, 2026-11-15)

| Задача | Название | Спека | Статус |
|---|---|---|---|
| T-181 | `OrgTable` — чистый движок org-таблиц (`:core:editor`): обнаружение, выравнивание, next-cell, move-column | S-033 | done |
| T-182 | Грань `OrgFace.TABLE`: сканер + палитра light/dark | S-033 | done |
| T-183 | Редактор: Tab = align+next-cell, Alt+←/→ = move-column (VM против полного буфера, undo, журнал) + Maestro 92 | S-033 | done |
| T-184 | Outline: строка задачи сырым org-текстом (моноширинно, лица scanBlock, ссылки), тело без обрезки | S-033 | done |
| T-185 | Регресс-гейт M40: check.sh, Maestro 17/17 + check-90, скриншоты, perf | S-033 | done (3 раунда; раунд 3: 17/17 + 10/10) |
| T-186 | Фиксы Maestro-флоу раунда 1: 35/36/50 (raw-строки, regex), 92 (DOTALL+точка тапа), run.sh (logcat -G 16M для check-90) | S-033 | done |
| T-187 | check-90: снапшот журнала сразу после флоу 90 (run.sh) + чтение снапшота в check-90.sh §5 | S-033 | done |

> Решения пользователя (2026-11-15): просмотр задачи — «полностью как
> редактор» (сырой org-текст, моноширинно, без обрезки тела); Tab в таблице —
> «как в Emacs» (org-table-align + переход в следующую ячейку); Alt+←/→ —
> перемещение столбца, только через KeyBar (аппаратурная клавиатура не
> добавляется). Формулы/коки/M-S-операции — не-цели (S-033 §3).

## M41 — Встроенный моноширинный шрифт (S-034, ADR-0021) — ✅ реализован (T-188/T-189, 2026-11-15)

| Задача | Название | Спека | Статус |
|---|---|---|---|
| T-188 | JetBrains Mono (4 TTF, OFL) в ресурсах + `AppMono` + замена `FontFamily.Monospace` (6 точек) | S-034 | done |
| T-189 | Дым на эмуляторе (00/30a/50/90/92 + check-90 10/10, скриншоты таблиц) + деплой владельцу | S-034 | done (AC-4 подтверждён владельцем 2026-11-15) |
| T-190 | Ревизия: замена встроенного шрифта JetBrains Mono → Roboto Mono (Apache-2.0, ADR-0021 ред.) | S-034 ред. | done |
| T-191 | Дым ревизии (00/30a/50/90/92 + check-90, кириллица/bold на скриншотах) + деплой | S-034 ред. | done (дым 5/5 + 10/10) |

> Инцидент (2026-11-15, устройство владельца, сборка ce90178): посимвольно
> ровная org-таблица рисуется неровно и в редакторе, и в outline — системный
> `FontFamily.Monospace` устройства не моноширинный (OEM-шрифтовая тема).
> Решение пользователя: весь документ — встроенным шрифтом. Выбран JetBrains
> Mono (OFL-1.1, 4 начертания — единый advance, bold/italic-спаны лиц не
> фолбэчат на систему).

## M42 — Git-история org-файлов: автокоммит + экран «Версии файла» (S-035, ADR-0022) — ✅ реализован и подтверждён владельцем (T-192…T-196, 2026-11-15; AC-8 подтверждён 2026-11-16)

| Задача | Название | Спека | Статус |
|---|---|---|---|
| T-192 | `:core:git` — JGit-модуль: `GitHistory`/`JGitHistory` (open/commitAll/history/content/reset), info/exclude только `*.org`, JVM-тесты | S-035 FR-A | done (12 тестов, check.sh SUCCESS) |
| T-193 | Проводка в `:app`: `GitVersioning`, автокоммит при сохранении (дебаунс 30 с + флаш onStop) и после синка, настройка `git_history_enabled` + тумблер, журнал/perf | S-035 FR-B…FR-D, FR-H, FR-I | done (12 тестов, check.sh SUCCESS) |
| T-194 | Экран «История версий»: `Screen.FileVersions`, пункт меню outline, список/просмотр/восстановление/сброс истории | S-035 FR-E…FR-H | done (19 тестов, check.sh SUCCESS) |
| T-195 | E2E `95_file_versions` + полный регресс Maestro, дым JGit на эмуляторе, замер APK, закрытие milestone | S-035 AC-2…AC-6 | done (95 PASS; регресс 19/19 в прогоне M43; деплой выполнен в составе M43 — `a0a490b`; AC-8 подтверждён владельцем 2026-11-16) |
| T-196 | Регресс E2E после M42: scroll drawer в 8 флоу (фикстура versions.org), геометрия «Настроек» в 60/65 | S-035 (гейт) | done (18/18 PASS, `.maestro/out/20261115-175359`) |

> Follow-up (не блокирует M42): включить `testTagsAsResourceId` для
> Maestro-ассертов по testTag (сейчас флоу 95 ассертит по видимым текстам).

> Запрос владельца (2026-11-15): org-папка синхронизируется syncthing; на
> Маке локальный git-слой уже настроен (автокоммит, `.git` вне синка);
> нужен такой же слой на телефоне изнутри приложения — «по расписанию или
> при сохранении» + возможность восстановить старую версию. Решения
> владельца: JGit; оба триггера; экран версий сразу. Ключевое ограничение:
> SAF-дерево для git недоступно → репозиторий живёт на приватном зеркале,
> gitdir отдельно (`filesDir/git/<rootDir>`) — пересборка зеркала историю
> не стирает; история per-device, без сети (ADR-0022).

## M43 — Outline без шеврона: выделение ↑/↓ и свёртка по Tab как в Emacs (S-036) — ✅ реализован и подтверждён владельцем (T-197…T-201, 2026-11-15; AC-8 подтверждён 2026-11-16 по составу после отката M44)

| Задача | Название | Спека | Статус |
|---|---|---|---|
| T-197 | `:core:parser` — чистая модель выделения `OutlineSelection` (move/resolveVisible/initial) + `FoldingState.allParentsCollapsed`, JVM-тесты | S-036 FR-B3/B5, FR-C3 | done (parser 304/0, +17 тестов) |
| T-198 | `OutlineViewModel` — `rows`/`selection` StateFlow, `moveSelection`, `cycleFoldingSelected`, `cycleGlobalFolding`, журнал `ui.outline.key`, тесты | S-036 FR-B1/B2/B7, FR-C1…C3, FR-F | done (+11 тестов VM) |
| T-199 | UI — убрать шеврон (18 dp), «…» у свёрнутых (`rawRow`), подсветка выбранной строки, панель `outline-keybar` (↑/↓/Tab), аппаратные клавиши (`onPreviewKeyEvent`+фокус), инструментальные тесты, флоу 38 | S-036 FR-A, FR-B4/B6, FR-C4/C5, FR-D, FR-E | done (495/0 debug, lint OK, +6 FaceText) |
| T-200 | Гейты M43 — JVM/lint, instrumented, Maestro 19/19, check-90, perf, деплой debug-APK | S-036 AC-6…AC-8 | done (JVM 1921/0, Maestro 19/19, check-90 10/10, perf.load 34–72 мс; деплой a0a490b; AC-8 подтверждён владельцем 2026-11-16) |
| T-201 | Фикс устаревшего instrumented-теста `tappingRow_narrowsToThatHeadline` (короткий тап ≠ narrowing с S-032) — всплыл на гейте T-200 | S-036 (гейт), S-032 | done (OutlineScreenTest 19/19 на эмуляторе) |

> Запрос владельца (2026-11-15): в режиме просмотра 18 dp каждой строки
> уходят под стрелочку свёртки — убрать; управление как в Emacs: `Tab`
> (`org-cycle`) сворачивает поддерево под «курсором». Решения владельца:
> Tab — аппаратная клавиатура + экранная кнопка; цель — выбранная строка
> (↑/↓ перемещают, Shift+Tab — глобальный цикл); свёртка пальцем — только
> меню строки; индикатор свёрнутого — «…» в конце заголовка.

## M44 — Outline: откат выделения/панели, TODO/DONE-цикл, inplace-поиск (S-037) — ✅ реализован (T-202…T-207, 2026-11-15)

| Задача | Название | Спека | Статус |
|---|---|---|---|
| T-202 | Откат слоя выделения M43: удалить OutlineKeyBar/selection/аппаратные Tab↑↓/подсветку, `OutlineSelection`+`allParentsCollapsed`; строки без шеврона и «…» сохранить; флоу 38 удалить, 35 — свёртка через меню | S-037 FR-R | done (grep чист, parser 299/0, app 486/0) |
| T-203 | Ядро: `TodoKeywordSet.nextOf` (цикл org-todo), `TodoKeywordEdit` (:core:editor), `TextFind` (подстрочный поиск) + JVM-тесты | S-037 FR-T2/T3, FR-S2 | done (+23 теста: TextFind 7, nextOf 5, TodoKeywordEdit 11) |
| T-204 | TODO/DONE в app: `MirrorTodoCycleRepository` (save-pipeline), VM `cycleTodoKeyword`/`todoFailure`, пункт меню «Переключить TODO/DONE», баннер ошибок, флоу 39 | S-037 FR-T1/T4…T6 | done (+4 VM, +6 repo, 496/0) |
| T-205 | Inplace-поиск: панель «Найти» из ⋮, подсветка совпадений в видимых строках (rawRow), ‹ ›/счётчик/скролл, флоу 38 | S-037 FR-S1…S6 | done (+5 FaceText, +4 instrumented, 501/0) |
| T-206 | Гейты M44 — JVM/lint, instrumented, Maestro 20/20, check-90, perf, деплой | S-037 AC-5…AC-7 | done (JVM 1939/0 check.sh SUCCESS; connected 107/0; Maestro 20/20 после T-207, OUT `.maestro/out/20261115-222647`; check-90 10/10; perf.load 73–123 мс гейт / 5–14 мс повтор того же кода — средевой разброс, база M40 выполнена; деплой fe03c38; AC-7 ожидается) |
| T-207 | Фикс флоу 40_perf_home_org — `scrollUntilVisible` к home.org (флоу 39 пересортировал drawer по mtime) | S-037 (гейт) | done (sanity 00/35/39/40 4/4, полный 20/20) |

> Отзыв владельца (2026-11-15, после установки сборки M43 `a0a490b`):
> «работает, но не нравится» — выделение строки и нижняя панель ↑/↓/Tab —
> шум (убрать весь слой вместе с аппаратными клавишами); свёртку оставить
> в меню строки (один toggle-пункт); добавить в меню строки операцию
> TODO/DONE (цикл по ключевикам как `org-todo`) и inplace-поиск по
> открытому/narrowing-разделу (панель + подсветка, как Ctrl+F).

## M45 — Командная панель M-x: fuzzy-палитра org-команд, org-schedule/deadline, поиск вниз (S-038) — ✅ реализован и подтверждён владельцем (T-208…T-214, 2026-11-16; AC-8 подтверждён 2026-11-16)

| Задача | Название | Спека | Статус |
|---|---|---|---|
| T-208 | Ядро: `FuzzyMatch` (:core:parser), `PlanningEdit` (:core:editor, set/remove SCHEDULED/DEADLINE) + JVM-тесты | S-038 FR-M3, FR-P1 | done (parser 314/0, editor 273/0; +30 тестов) |
| T-209 | M-x: полоса внизу, палитра ModalBottomSheet (14 команд v1 + fuzzy по id/алиасам), pending-режим «тапни строку» (цель — фокус narrowing иначе тап), панель «Найти» переезжает вниз, журнал ui.mx.*, флоу 39a | S-038 FR-M, FR-T, FR-F | done (app 515/0; фикс ревью: Back сбрасывает pending; порядок шагов 39a) |
| T-210 | org-schedule/org-deadline: `MirrorPlanningRepository` (save-pipeline), VM `setPlanning`/`planningFailure`, DatePickerDialog + «Убрать дату», команды в реестре (итог 16), флоу 39b | S-038 FR-P2…P4 | done (app 525/0, +6 repo, +4 VM) |
| T-211 | Гейты M45 — JVM/lint, instrumented, Maestro 22/22, check-90, perf, деплой | S-038 AC-6…AC-8 | done (JVM 2017/0; Maestro 22/22, OUT `.maestro/out/20261116-001544`; check-90 10/10; perf.load 5 мс тёплый; connected закрыт после T-213/T-214; деплой 2e5d338; AC-8 подтверждён владельцем 2026-11-16) |
| T-212 | Фикс флоу 39a/39b — тапы по «Задача два» без ключевика (флоу 39 оставляет WAITING) | S-038 (гейт) | done (пойман на ревью primary до прогона) |
| T-213 | Фикс connected-падений гейта: fuzzy-фильтр «todo» в 3 M-x тестах (org-todo — 8-й, не компонуется в LazyColumn 360dp) + performClick в search-тесте | S-038 (гейт) | done (3 теста M-x зелёные; search-фикс не помог → T-214) |
| T-214 | Фикс `typing_sendsQuery` — хойст состояния поля (константный SearchUiState отбрасывал ввод на Compose BOM 2026.01) | S-038 (гейт) | done (SearchScreenTest 8/8 на эмуляторе; первый прогон по новому «быстрому контуру» AGENTS.md п.8 — один круг вместо трёх) |

> Запрос владельца (2026-11-15): «inplace поиск перенеси вниз экрана.
> Добавь внизу всегда доступную командную панель M-x. Добавь туда основные
> команды для работы с orgmode, например org-schedule. Сделай чтобы по этим
> командам работал fuzzy-search. Попробуем опыт использования emacs перенести
> таким образом». Решения владельца: 16 команд v1 (полный набор); цель
> строчных команд — фокус narrowing, иначе режим «тапни строку»; палитра —
> BottomSheet + fuzzy.

## Итог

Все задачи **T-001…T-187 — done** (M40 «outline как редактор + org-таблицы»
завершён 2026-11-15: S-033; M37–M39 «Emacs-облик» — 2026-11-15:
унификация жестов S-032, org-лица и подсветка S-030, agenda в формате
Emacs S-031; программа M30–M36 — 2026-11-14). Тесты:
**1813 JVM** (app 447 × 2 варианта, parser 287, editor 247, io 243, emacs 99,
logging 26), 0 failures; Rust — 19 ok; `scripts/check.sh` — SUCCESS на машине
с Android SDK. Connected-сьют на эмуляторе — **99/0** (база M36; в M37–M40
не перезапускался).
E2E на эмуляторе (Maestro) — **17/17 PASS** (полный прогон 2026-11-15,
артефакты `.maestro/out/20261115-124457`), включая новый
`92_table_edit.yaml` (Tab-выравнивание таблицы + Alt-перемещение столбца) и
`90_editor_large_typing.yaml` с побайтовыми пост-проверками `check-90.sh`
(10/10: файл 399 КиБ после набора в оконном редакторе **с подсветкой лиц**
отличается от исходного только маркером; журнал — снапшот `flow90.logcat`
сразу после флоу 90, T-187);
**Деплой M45:** `andromacs-app-debug-arm64-v8a.apk` (v0.1.0, 47 981 762 Б,
коммит `2e5d338`, sha256 `b488b6cd…`) — в папке тестирования
«/Users/asriyanarthur/all/projects/2021-01-01 progs/»;
**Деплой M44:** `andromacs-app-debug-arm64-v8a.apk` (v0.1.0, 47 970 195 Б,
коммит `fe03c38`, sha256 `17a74d1b…`) — в папке тестирования
«/Users/asriyanarthur/all/projects/2021-01-01 progs/»;
**Деплой M43:** `andromacs-app-debug-arm64-v8a.apk` (v0.1.0, 47 968 043 Б,
коммит `a0a490b`, sha256 `9f30afb9…`) — в папке тестирования
«/Users/asriyanarthur/all/projects/2021-01-01 progs/»; состав полный
(libemacs.so, emacs-31.1-3-data.zip 23 МБ, 26 dex) — размер меньше записей
M41 (68,4 МБ) не из-за M43 (diff milestone — только kt/xml/yaml/md; M42 не
деплоился, последняя запись размера — M41-эпоха), подтверждён Maestro 19/19;
**Деплой M41 (ревизия Roboto Mono):** `andromacs-app-debug-arm64-v8a.apk`
(v0.1.0, 68 416 261 Б, коммит `265dc6a`, sha256 `5a651abe…`) — в папке
тестирования «/Users/asriyanarthur/all/projects/2021-01-01 progs/»;
**Деплой M41:** `andromacs-app-debug-arm64-v8a.apk` (v0.1.0, 68 416 273 Б,
коммит `26ff1cb`, sha256 `20c87b82…`, встроенный JetBrains Mono) — в папке
тестирования «/Users/asriyanarthur/all/projects/2021-01-01 progs/»;
**Деплой M40:** `andromacs-app-debug-arm64-v8a.apk` (v0.1.0, 68 415 949 Б,
коммит `ce90178`, sha256 `441207d7…25e095d5`) — в папке тестирования
«/Users/asriyanarthur/all/projects/2021-01-01 progs/»;
**Деплой (T-176, база M37–M39):** `andromacs-app-debug-arm64-v8a.apk`
(v0.1.0, 68 415 949 Б, коммит `8645848`, sha256 `bf1cae1f…341dddde`) — в
папке тестирования «/Users/asriyanarthur/all/projects/2021-01-01 progs/»;
встроенный Emacs 31.1 (`libemacs.so`) проверен на эмуляторе arm64, семантические
методы (`agenda/build`, `file/index`, `file/changed`, `outline/query`) работают
через реальный sidecar (движок org-запросов, ADR-0018; выключен по умолчанию).
Открытые оговорки: **замеры на реальном устройстве** (эмулятор — не эталон
скорости, ADR-0014; OQ-018 — включая финальные числа оконного редактора и
composing-guard); юридический разбор GPLv3 — отложен до планов публичного
релиза (поправка ADR-0018); chunked-scroll polish оконного режима — контур
M37+ (чеклист в [STATE](../STATE.md)); ограничения org-таблиц v1 —
`\|` в ячейках и display-width CJK (OQ-S033-1).

## Правила ведения

- Новая задача → файл по [docs/tasks/TEMPLATE.md](../tasks/TEMPLATE.md) + строка в этом документе.
- Смена статуса → обновить здесь, в файле задачи и в STATE.md (в одном коммите).
- Задача без спецификации не планируется (SDD).

## Сопровождение процесса (2026-11-16, по итогам ревью флоу разработки) — ✅ закрыто

| Задача | Название | Статус |
|---|---|---|
| T-215 | Per-flow reseed фикстур в `.maestro/run.sh` — изоляция флоу от мутаций предыдущих (корень классов T-207/T-212) | done (22/22 PASS OUT `.maestro/out/20261116-012522`; дефект оркестрации `name`-утечка → фикс `345b94f` → перепрогон `--only 00,50,90` 3/3, check-90 10/10, OUT `.maestro/out/20261116-015501`) |
| T-216 | Гигиена документов и процесса: архив STATE/BACKLOG (docs/history/), синхронизация docs/15 ↔ AGENTS.md, реестр testing-flaky.md, TEMPLATE-S, правило лимита AC-долга | done (STATE 2561→115 строк, BACKLOG 1370→~45; коммиты `27255f8`, `9eaf6bb`) |

## M46 — Полноэкранная agenda (S-039) — ✅ закрыт 2026-11-17 (AC-8 «принимаю»)

| Задача | Название | Статус |
|---|---|---|
| T-218 | Время в модели agenda: парсер HH:MM/диапазонов, `AgendaEntry.startTime/endTime`, `AgendaTimeOrder.orderDay` (`:core:parser`; Room/Rust не тронуты) | done (parser 329/0; Круги: 1; executor flash; коммит `d9ccb96`) |
| T-219 | Полноэкранная agenda: правая панель (`RightDrawerHost`/`AgendaFilterPanel`), шапка/modeline, колонка времени, `BackOutcome.CloseFilterPanel` | done (Круги: 3 — к2 insets `8b489e3`, к3 dark-фон `eefd9d2`; executor-pro qwen4-max-preview; коммит `7617a11`) |
| T-220 | Maestro: флоу 85 (панель/время), `__TODAY__`/`__TODAY_DOW__` staging в run.sh, sweep `Agenda`→`Agenda: .*` в 18 флоу | done (smoke 7/7; Круги: 2 — к1 блокер insets; executor flash; коммит `0d883de`) |
| T-221 | Гейт M46: полный регресс + деплой | done (к2: check.sh 1512/0, connected 132/0+1skip, Maestro 23/23, check-90 10/10, AC-7 ✓, light/dark ✓; к1 блокер dark; tester) |
| T-222 | Dogfood: dark-текст (Surface/LocalContentColor) + свайп справа налево открывает панель | done (unit 530/0, connected 41/41; Круги: 1; executor-pro; коммит `2014d8d`) |
| T-223 | Dogfood: свайп слева направо открывает левый drawer; «Назад из поиска» — не воспроизведено (org-запрос панели → T-224) | done (connected 43/43; Круги: 1; executor-pro; коммит `955a800`) |
| T-224 | «Запуск» org-запроса закрывает панель (FR-C3 правка) + «Назад» = undo запроса/фильтра (FR-C7, agendaGuard) | done (unit 537/0, connected 46/46; Круги: 1; executor-pro; коммит `098a9ce`) |

> Деплой: `098a9ce` (47 984 690 Б, sha256 `3216d628…`). Процессное решение
> по итогам M46: **быстрый режим разработки — default** (docs/15 § «Режимы
> разработки», AGENTS.md п.13); регресс — по запросу владельца пакетом.
