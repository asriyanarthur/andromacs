# Changelog

Все заметные изменения проекта фиксируются здесь в формате [Keep a Changelog](https://keepachangelog.com/ru/1.1.0/).
Версионирование пока ведётся по майлстоунам (M0–M11), см. [docs/14-roadmap.md](docs/14-roadmap.md).

## [Unreleased]

### Changed

- **Org-запрос закрывает панель фильтров, «Назад» отменяет фильтр повестки
  (S-039 FR-C3/FR-C7, T-224, dogfood владельца):** запуск org-запроса из
  правой панели теперь закрывает панель — результат виден сразу; проблема
  запроса (ENGINE_REQUIRED/UNAVAILABLE/STALE/FAILED) показывается в строке
  состояния error-сегментом (testTag `agenda-query-problem-line`, строки
  `agenda_query_*`), так как панель после запуска закрыта. TODO-чипы и сброс
  панель по-прежнему не закрывают. Системная «Назад» на повестке с активным
  запросом/фильтром — undo (сначала запрос, следующим «Назад» — TODO-фильтр,
  чистая повестка — выход, S-022): паттерн `ScreenBackGuard` —
  `BackSignals.agendaFilterUndoActive`, ветка `Screen.Agenda` в
  `BackRouting.route` (приоритет: панель → drawer → undo → контекст → pop →
  выход), `agendaGuard` в `AppRoot` → `AgendaRoute(backGuard)`.
  `AgendaViewModel`/Room/Rust не тронуты. Тесты: BackRoutingTest +7
  (undo-матрица, 32), AgendaScreenTest 46/46 (закрытие панели по запросу,
  modeline проблемы, undo-цепочка через диспетчер); unit 537/0. Комментарий
  Maestro-флоу 85 обновлён (ассерты не менялись).

### Fixed

- **Левый файловый drawer снова открывается свайпом слева направо (S-020
  FR-A1, T-223, догфид владельца):** горизонтальный детектор T-222 на
  корневом Box повестки консюмил left-to-right свайп раньше
  anchoredDraggable `ModalNavigationDrawer`, и ветки «открыть левый drawer»
  не было. В `onDragEnd` добавлена ветка: сдвиг > +порог (≈56.dp) и панель
  фильтров закрыта → явный `onOpenDrawer?.invoke()` (на широких экранах
  `onOpenDrawer = null` — no-op). Приоритет: панель открыта + вправо →
  закрыть панель; панель закрыта + вправо → левый drawer; панель закрыта +
  влево → правая панель (как в T-222). Instrumented `AgendaScreenTest`
  +2 теста (свайп вправо вызывает `onOpenDrawer`; с открытой панелью —
  закрывает её, не drawer), 43/43. «Назад» из поиска: репро-матрица a–d на
  эмуляторе (сборка 2014d8d) выход из приложения НЕ воспроизвела — журналы
  `nav.*`/`ui.*.back` в задаче T-223; фикс не делался (контракт: только по
  найденному root-cause).

### Removed

- **Слой выделения outline откатён — без подсветки, панели и аппаратных Tab/↑/↓
  (S-037 FR-R1…R6, T-202):** убраны `OutlineKeyBar` (нижняя панель ↑/↓/Tab),
  подсветка выбранной строки (`isSelected`/`surfaceVariant`), скролл к
  выделению, `onPreviewKeyEvent` с `FocusRequester`/`focusable` на контейнере,
  параметры `selection`/`onMoveSelection`/`onCycleSelected`/`onCycleGlobal`/
  `onKeybarMove`/`onKeybarCycle` у `OutlineScreen`, строки ресурсов
  `outline_key_up/_down/_tab` и событие журнала `ui.outline.key`. Из
  `OutlineViewModel` удалены `selection`, `moveSelection`,
  `cycleFoldingSelected`, `cycleGlobalFolding`; из `:core:parser` —
  `OutlineSelection` (+тесты) и `FoldingState.allParentsCollapsed` (+2 теста).
  Maestro-флоу `38_outline_tab_fold.yaml` удалён, шаг свёртки в
  `35_outline_narrow_tap.yaml` переведён на меню строки (тап по «Задача два» →
  «Свернуть поддерево»). **Сохранены:** строки без шеврона, «…» у свёрнутых
  заголовков, `rows: StateFlow` в VM с метриками `perf.outline.*`, toggle-пункт
  «Свернуть/Развернуть поддерево» в меню строки и «Свернуть/Развернуть все» в ⋮.

### Added

- **Maestro E2E под новую повестку: динамические даты фикстур и флоу
  «время дня + панель фильтров» (S-039 AC-6, T-220):** `.maestro/run.sh` —
  `stage_fixtures()` копирует `fixtures/*.org` в staging-каталог прогона и
  подставляет `__TODAY__` → `YYYY-MM-DD`, `__TODAY_DOW__` → англ.
  3-буквенный день (`LC_ALL=C`), работает в full и per-flow reseed;
  `fixtures/agenda.org` — три задачи «на сегодня» (9:00, диапазон
  10:30-11:30, untimed); новый `85_agenda_time_panel.yaml` (видимость
  timed/untimed-строк и колонки времени, панель «/»: «Неделя»/«Без даты»/
  back-закрытие); `80` вместо удалённого чипа «Сегодня» ассертит строку
  сегодняшней задачи. Во всех флоу `visible: "Agenda"` → `visible:
  "Agenda: .*"` (23 вхождения, 18 флоу): T-219 убрал TopAppBar-заголовок, а
  Maestro сравнивает regex целиком. Smoke `--only 00,20,60,70,75,80,85` —
  **7/7 PASS**; полный сьют — гейт T-221.
- **Полноэкранная agenda: правая панель фильтров, шапка/modeline, колонка
  времени (S-039 FR-B/FR-C/FR-D, T-219):** главный экран повестки — без
  TopAppBar/чипов/поля запроса: тонкая monospace-шапка (заголовок режима:
  дата TODAY, «Неделя W##», «Список»; кнопки «/» панель фильтров с
  маркером активности, «?», «☰», «Назад» `agenda-back`) → список на всё
  пространство → нижняя modeline-строка (monospace `bodySmall`, рендерится
  всегда, включая loading/empty: источник `agenda-source`, усечение,
  индексация, активный запрос, счётчик «filters: N»). Фильтры переехали в
  правую выдвижную панель (`AgendaFilterPanel` + кастомный `RightDrawerHost`:
  overlay, ширина min(320 dp, экран−48 dp), slide 250 мс, scrim тап-закрытие;
  swipe от правого края нет — OQ-S039-1): режимы (выбор закрывает панель),
  org-запрос, TODO-чипы; все testTags сохранены, чипы тегов не возвращены.
  Состояние открытости hoisted в `AppRoot` (`rememberSaveable`); «Назад»
  закрывает сначала панель (`BackOutcome.CloseFilterPanel` перед
  `CloseDrawer`, матрица BackRoutingTest +5), два drawer не открыты
  одновременно. Колонка времени в дневных группах TODAY/THIS_WEEK
  (`AgendaTimeOrder.orderDay` из T-218): timed по времени с колонкой
  `H:MM`/`H:MM-H:MM` (monospace, вправо, ширина по макс. формату группы),
  untimed под ними с пустой колонкой; OVERDUE/NO_DATE — без колонки; жесты
  S-032 и мемоизация строк сохранены. Тесты: app unit 530/0, connected
  `AgendaScreenTest` 37/37. ViewModel/Room/Rust не тронуты (время — из raw
  индекса, без пересборки).
- **org-schedule/org-deadline через M-x (S-038 FR-P2…P4/FR-M3/FR-M5, T-210):**
  новый пакет `feature/planning` — `PlanningRepository` +
  `MirrorPlanningRepository` (`PlanningFailure` NOT_FOUND/FILE_MISSING/
  MIRROR_STALE/CONFLICT/SAVE_ERROR/LOAD_FAILED, `PlanningOutcome.Saved(date?)`/
  `Failed`; паттерн `MirrorTodoCycleRepository`: settings→mirror→freshness→
  parse→`PlanningEdit.set/remove`→один save, `null` — удаление; wiring в
  `AppContainer` и `OutlineRoute`/`AppRoot`). VM: `planningFailure: StateFlow`
  + `setPlanning(headline, type, date?)` (сброс ошибки, `ui.outline.planning`
  с type/line/date|removed, `load()` на успехе). `OutlineScreen`: ветки
  диспетчера M-x `org-schedule`/`org-deadline` (цель — фокус narrowing или
  «тапните строку») открывают `DatePickerDialog` (`outline-planning-dialog`,
  начальная дата — существующая дата этого типа через `AgendaDateParser`,
  иначе сегодня; заголовки `outline_schedule_title`/`outline_deadline_title`;
  OK/Отмена + «Убрать дату» `outline-planning-remove` при наличии даты).
  Баннер `outline-planning-error` (reuse `clock_error_*` +
  `planning_error_not_found`). Реестр M-x — 16 команд (`org-schedule`
  «запланировать,расписание», `org-deadline` «срок,дедлайн», по id внутри
  группы). Тесты: `MirrorPlanningRepositoryTest` 6, `OutlineViewModelTest` +4,
  `MxCommandsTest` (16, «sched»/«срок»), instrumented `OutlineScreenTest` +2
  (компиляция), Maestro `.maestro/39b_mx_schedule.yaml` (прогон — T-211).
- **Командная панель M-x в outline (S-038 FR-M1…M5/FR-T/FR-F1, T-209):**
  новый пакет `feature/mx` — `MxCommand`(id, kind HEADING/FILE, описание,
  алиасы), реестр `MxCommands.ALL` из 14 команд v1 (org-schedule/org-deadline
  придут в T-210; `HEADING`/`FILE` — обычные списки), `MxCommands.filter`
  (fuzzy по id+алиасам через `FuzzyMatch`), полоса `MxBar` (48 dp,
  `surfaceVariant`, «M-x» + «команды org-mode», теги `outline-mx-bar`/
  `outline-mx-open`) и палитра `MxPaletteSheet` (`ModalBottomSheet`, поле
  `outline-mx-input` с автофокусом, список id+описание с тегами
  `outline-mx-item-<id>`, «Нет такой команды» — `outline-mx-empty`).
  Диспетчер в `OutlineScreen`: файловые команды выполняются сразу
  (`ui.mx.command`, target=`file`), строчные — на переразрешённый фокус
  narrowing (`target=narrow-focus`) либо через режим «тапните строку»
  (`OutlineViewModel.pendingCommandId`/`setPendingCommand`, баннер
  `outline-mx-target-banner` + «Отмена» `outline-mx-target-cancel`, короткий
  тап по строке выполняет команду, `target=row`); системная «Назад» снимает
  pending раньше narrowing. Панель «Найти» переехала ПОД список (над полосой
  M-x, поведение/теги S-037 без изменений). Навигация `org-agenda-list`/
  `org-capture` — через новые опциональные `onOpenAgenda`/`onOpenCapture`
  роута (`null` — команда скрыта). Журнал `ui.mx.open/command/cancel`, запрос
  не логируется. Тесты: `MxCommandsTest` 10, `OutlinePendingCommandTest` 4,
  instrumented `OutlineScreenTest` +7 (только компиляция), Maestro
  `.maestro/39a_mx_palette.yaml` (прогон — T-211).
- **Ядро M-x: fuzzy-поиск и planning-правки (S-038 FR-M3/FR-P1, T-208):**
  чистый `FuzzyMatch` в `:core:parser` — `score(text, query): Int?`
  (регистронезависимая подпоследовательность, Locale.ROOT; бонусы за префикс,
  начало слова и подряд идущие совпадения, штраф за длину, пустой запрос → 0)
  и `rank(candidates, query, textOf)` (лучший скор по id/алиасам, стабильный
  порядок равных, пустой запрос — входной порядок); чистый `PlanningEdit` в
  `:core:editor` — `set`/`remove` `SCHEDULED:`/`DEADLINE:` по заголовку
  (planning-строка сразу после заголовка, замена даты с сохранением времени,
  дописывание второго типа в ту же строку, вставка/удаление строки, `CLOSED`
  не трогается, остальной файл байт-в-байт); JVM-тесты `FuzzyMatchTest` 15 +
  `PlanningEditTest` 15.
- **Inplace-поиск в outline (S-037 FR-S1…FR-S6, T-205):** пункт «Найти»
  (`outline_find`) в ⋮-меню (testTag `outline-find-open`, как «Сузить…»);
  панель над списком (`outline-find-bar`): моноширинное поле
  `outline-find-input` (hint «Искать в открытом файле», imeAction Next),
  счётчик «n/m» (`outline-find-count`, «0/0» без совпадений), кнопки ‹ › ✕
  (`outline-find-prev/next/close`). Совпадения — подстрочные,
  регистронезависимые (`TextFind.matches`), только по ВИДИМЫМ строкам
  (narrowing/свёртка соблюдаются), пересчитываются в
  `remember(rows, rawText, query)`; текущее совпадение сбрасывается на первое
  при смене списка, ‹ › циклически листают и докручивают список к строке.
  Подсветка — `OutlineFaceText.rawRow` (`highlights`/`currentHighlight`;
  `primaryContainer`/`tertiaryContainer`), слой поверх граней с учётом сдвига
  офсетов «…», ссылки остаются кликабельными. Журнал
  `ui.outline.find_open/find_next/find_prev/find_close` (в `find_next`/
  `find_prev` — только `matches`, текст запроса не пишется). JVM-тесты
  `OutlineFaceTextTest` +5 (TC-5); instrumented `OutlineScreenTest` +4
  (компиляция); Maestro `38_outline_find.yaml` (новый).
- **TODO/DONE-цикл в outline (S-037 FR-T1/FR-T4…T6, T-204):** пункт меню
  строки «Переключить TODO/DONE» (`outline_todo_cycle`, testTag
  `outline-todo-cycle-<line>`, после пункта свёртки, на всех строках) —
  `TodoCycleRepository`/`MirrorTodoCycleRepository` (`feature/todo`, паттерн
  clock-in: settings → зеркало + freshness → `TodoKeywordEdit` →
  `SafSavePipeline.save`, набор ключевиков — `keywords: () -> TodoKeywordSet`
  из `todoKeywordsCache`), VM `cycleTodoKeyword`/`todoFailure` и журнал
  `ui.outline.todo_cycle` (`line`, `from`, `to`), баннер `outline-todo-error`
  (новая строка только `todo_error_not_found`, остальные тексты —
  `clock_error_*`), reload outline после успеха (грань S-030 — существующая).
  JVM-тесты: +10 (VM 4, `MirrorTodoCycleRepositoryTest` 6); instrumented
  `OutlineScreenTest` +2 (компиляция); Maestro `39_outline_todo_cycle.yaml`.

- **Ядро S-037 (T-203):** `TodoKeywordSet.nextOf` — цикл ключевиков
  `org-todo` по настроенному набору (S-021): текущий → следующий, последний →
  удаление, неизвестный/отсутствующий → первый active; `TodoKeywordEdit`
  (`:core:editor`) — чистая правка строки заголовка «звёзды → ключевик →
  priority → заголовок» (замена/вставка/удаление, остальной файл байт-в-байт);
  `TextFind` (`:core:parser`) — непересекающиеся регистронезависимые
  вхождения подстроки для inplace-поиска. JVM-тесты: +23 (parser
  TextFindTest 7, TodoKeywordSetTest +5; editor TodoKeywordEditTest 11).

- **Outline без шеврона: подсветка, «…», панель ↑/↓/Tab и аппаратные клавиши
  (S-036 FR-A, FR-B4/B6, FR-C4/C5, FR-D, FR-E, T-199):** строки outline больше
  не отдают 18 dp колонке шеврона — сырой org-текст начинается с отступа
  уровня и занимает всю ширину (пункт меню «Свернуть/Развернуть поддерево»
  остаётся touch-путём). Свёрнутое поддерево помечается «…» в конце
  заголовочной строки (`OutlineFaceText.rawRow(collapsedEllipsis, ellipsisStyle)`,
  офсеты кликабельных ссылок и граней сдвигаются). Выбранная строка
  подсвечивается `surfaceVariant`, список докручивается к ней при ↑/↓ и Tab.
  Новая панель `OutlineKeyBar` (56 dp, `AppMono`, кнопки `↑ ↓ Tab`,
  contentDescription «Строка выше»/«Строка ниже»/«Свернуть/развернуть
  поддерево») видна на загруженном непустом outline; аппаратные Tab,
  Shift+Tab, ↑ и ↓ перехватываются `onPreviewKeyEvent` (фокус удерживает
  контейнер outline и возвращается после меню/диалогов). Журнал различает
  источник: `ui.outline.key` с `source=hardware|keybar`. JVM-тесты: +6 кейсов
  «…» в `OutlineFaceTextTest`; instrumented `OutlineScreenTest` обновлён
  (TC-7/TC-8), новый Maestro-флоу `38_outline_tab_fold.yaml`.

- **OutlineViewModel: строки, выделение и Tab-циклы свёртки (S-036
  FR-B1/B2/B5/B7, FR-C1…C3, FR-F1/F2, T-198):** VM владеет `rows`
  (`StateFlow<List<OutlineEntry>>` — combine state/narrowing/folding, метрики
  `perf.outline.narrow`/`perf.outline.flatten` сохранены) и `selection`
  (`StateFlow<Int?>`: `initialStartLine` при загрузке/reload, ближайший видимый
  предок при скрытии строки, `null` при пустом списке). Новые методы
  `moveSelection(delta, source)` (границы не циклюются),
  `cycleFoldingSelected(source)` (Tab: свёртка выбранного поддерева, на строке
  без детей — no-op с `outcome=no_children`) и `cycleGlobalFolding(source)`
  (Shift+Tab: collapseAll↔expandAll). Каждое нажатие пишет `ui.outline.key`
  (`key`, `source`, `line`/`outcome`); существующие `ui.outline.fold`/
  `collapse_all`/`expand_all` не изменены. UI (T-199) перейдёт на `vm.rows`.
  JVM-тесты: +11 кейсов в `OutlineViewModelTest`.

- **Чистая модель выделения строк outline (S-036 FR-B3/B5/FR-C3, T-197):**
  новый объект `:core:parser` `OutlineSelection` — `move` (перемещение по
  видимым строкам с остановкой на границах, пустой список → `null`),
  `resolveVisible` (скрытая свёрткой строка → ближайший видимый предок, иначе
  первая видимая) и `initial` (точный `initialStartLine` → первое `>=` →
  первая строка). В `FoldingState` добавлен `allParentsCollapsed(document)` для
  глобального цикла `Shift+Tab` (FR-C3). JVM-тесты: `OutlineSelectionTest` (15)
  и +2 кейса в `FoldingStateTest`.

- **E2E-флоу «История версий»: правка → коммит → просмотр → восстановление**
  (S-035 AC-4/TC-5, T-195): новый флоу `.maestro/95_file_versions.yaml` и
  фикстура `.maestro/fixtures/versions.org` с уникальными маркерами
  `VERSIONS-BASELINE-MARKER`/`VERSIONS-EDITED-MARKER`. Флоу самодостаточен
  (блок выбора папки как в `00_setup_folder`, поэтому работает и с
  `run.sh --only 95`), открывает файл через экран «Файлы», правит его в
  редакторе, сохраняет и коммитит правку **синком зеркала** («Файлы» →
  «Обновить» → `onSynced` → `commitAll("sync")`) — без ожидания 30-секундного
  save-дебаунса (он покрыт JVM-тестами `:app`); затем «⋮» → «История версий»
  (список из двух версий, строка `dd.MM.yyyy HH:mm · #hash`), тап по исходной
  версии (маркер BASELINE виден, EDITED нет), «Восстановить эту версию» →
  подтверждение → автоматический возврат в outline, где текст снова исходный.

- **Экран «История версий» файла: список, просмотр и восстановление**
  (S-035 FR-E/FR-F/FR-G/FR-H, ADR-0019, T-194): в меню «⋮» outline появился
  пункт «История версий» (testTag `outline-versions`, событие
  `ui.versions.open`), видимый только когда история доступна (папка + зеркало +
  `git_history_enabled`; новый лёгкий `GitVersioning.status()` без JGit).
  Новые роуты `Screen.FileVersions(path)` и `Screen.VersionView(path, hash)`
  (типизированный стек, `ScreenCodec` + round-trip, drawer не показывается):
  список версий (дата `dd.MM.yyyy HH:mm` · `#shortHash` + сообщение, новые
  первыми, лимит 100; состояние Loading/Empty/Disabled/Unavailable/Error с
  текстами и действиями) и read-only просмотр текста версии моноширинно
  (`AppMono`, testTag `version-view`). Восстановление (`version-restore` →
  диалог `version-restore-confirm`) идёт по FR-G: флаш `pre-restore` → байты
  версии → запись через существующий `SafSavePipeline` (конфликт-детекция
  сохраняется) → коммит `restore: <path> @ <short>`; успех возвращает в
  outline, который перечитывает файл (общий счётчик `outlineRefresh`), а
  сказанное «снаружи» изменение даёт честное сообщение без записи
  (`ui.versions.restore_conflict`). Corrupt → Error + «Сбросить историю»
  (`resetHistory`, `ui.versions.reset`). Строки — в `strings.xml` (ru);
  16 новых JVM-тестов `FileVersionsViewModelTest` (фейки `VersionHistory` /
  `EditorSaveRepository`) + 3 теста `ScreenCodec` в `NavStateTest`.

- **Автокоммит git-истории при сохранении и после синка + тумблер «История
  версий»** (S-035 FR-B/FR-C/FR-D/FR-H/FR-I, ADR-0022, T-193): `:app` зависит
  от `:core:git`; новый сервис `GitVersioning` (`app/.../core/git/`) держит
  собственный `gitMutex` (никогда не внутри `mirrorMutex`) и один JGit-репозиторий
  на текущий root (`filesDir/git/<rootDir>` при worktree
  `filesDir/mirror/<rootDir>`, тот же `rootIdToDirName`, что у зеркала).
  Сохранения (`save/saveCopy/resolve/capture/captureTemplate/refile` через
  `onMirrorChanged`) копятся и схлопываются в один коммит после 30 с тишины
  (`save: <≤3 путей, далее … +N>`), `MainActivity.onStop` флашит отложенный
  коммит немедленно, а завершение синка зеркала (хук `onSynced`
  `SafMirrorSyncEngine` — уже существовал, вызывается вне `mirrorMutex`)
  отменяет дебаунс и коммитит `sync`. Любая ошибка JGit/настроек уходит в
  журнал `git.error{operation, reason}` и не влияет на save/sync; перф —
  `perf.git.commit{trigger=save|sync|flush|reset}`, а для будущего экрана
  версий готовы `history`/`content` (`perf.git.history`/`perf.git.content`),
  `commitNowSync` и `resetHistory` (T-194). Настройка `git_history_enabled`
  (DataStore, дефолт `true`) + переключатель «История версий» в Настройках
  (testTag `git-history-enabled`); выключение останавливает коммиты без
  перезапуска (настройки перечитываются перед каждой операцией). 12 новых
  JVM-тестов (`GitVersioningTest` на настоящем JGit с тест-планировщиком
  дебаунса, кейсы тумблера в `SettingsViewModelTest`, ключ в
  `DataStoreFolderSettingsRepositoryTest`).

- **Модуль `:core:git` — git-история org-файлов (JGit)** (S-035 FR-A,
  ADR-0022, T-192): новый чистый JVM-модуль с обёрткой `GitHistory` /
  `JGitHistory` (`open`/`commitAll`/`history`/`content`/`reset`; результаты
  sealed — `Committed`/`NothingToCommit`/`Corrupt`/`Failed`/`Missing`,
  исключения наружу не бросаются). Gitdir живёт отдельно от worktree
  (`filesDir/git/<rootDir>` vs `filesDir/mirror/<rootDir>`), поэтому пересборка
  зеркала и orphan-cleanup историю не стирают. Отслеживаются только `*.org`:
  `<gitDir>/info/exclude` (`*`, `!*/`, `!*.org`) плюс фильтр индекса —
  `state.tsv`, `.conflict-backups/`, `*.tmp-*` и прочее не попадают в коммиты;
  пустые коммиты не создаются (в т.ч. для первого коммита на unborn-ветке —
  `DiffCommand` там бросает `NoHeadException`, поэтому дельта считается через
  `status()`). Зависимости: JGit 6.10.1 + `slf4j-nop` 1.7.36 (в каталоге
  версий). 12 JVM-тестов на настоящем JGit во временных каталогах (TC-1),
  включая `Corrupt`-путь и восстановление через `reset()`. Проводка в
  приложение — T-193.

- **Грань `TABLE`: строки org-таблиц подсвечиваются как в Emacs** (S-033
  FR-C, T-182): строка, начинающаяся с `|` (после отступа), получает один
  span `org-table`-цвета на всю строку в редакторе и в outline (light
  `#0000CD`, dark `#87CEFA`); inline-разметка внутри ячеек не сканируется,
  внутри `#+BEGIN_…`-блоков и drawer'ов приоритет у прежних состояний
  (BLOCK_BODY/DRAWER).

- **Tab и Alt+←/→ в редакторе выполняют операции над org-таблицами** (S-033
  FR-B, T-183): `Tab` в KeyBar на строке таблицы выравнивает таблицу по всему
  буферу (включая строки за границей окна и вне сужения) и переводит курсор в
  следующую ячейку; вне таблицы — прежняя вставка табуляции. Залипший `Alt` +
  `←`/`→` меняет столбец под курсором местами с соседом во всех строках и
  перевыравнивает таблицу; на крайних столбцах — no-op, который всё равно
  потребляет клавишу (курсор не уезжает). Важная семантика: «клавиша
  потреблена» определяется наличием таблицы, а буфер/история/`saveState`
  трогаются только при реальном изменении строк — повторный `Tab` в уже
  выровненной таблице двигает курсор, не создавая записи истории (одна запись
  на правку, undo возвращает и содержимое, и курсор). Журнал
  `ui.editor.table.align` / `ui.editor.table.move_column` (`result=ok|noop`,
  `columns`, `lines`, для перемещения — `delta=left|right`). Новый
  Maestro-флоу `.maestro/92_table_edit.yaml` + seed `tables.org`.

- **Строка outline — сырой org-текст, как в редакторе** (S-033 FR-D, T-184):
  вместо структурированных частей (заголовок пропорциональным шрифтом, чип
  приоритета, теги, сводка планирования, превью тела с обрезкой, секция
  свойств) строка рисует срез файла `[startLine, ownEnd)` — заголовок,
  `SCHEDULED:`/`DEADLINE:`, drawer'ы, тело и таблицы — одним моноширинным
  `Text` с лицами `OrgFaceScanner.scanBlock` и палитрой `LocalOrgFaces`;
  ссылки в срезе кликабельны (прежний диалог `resolveLink`, S-018). Срез
  заканчивается перед первым дочерним заголовком. `rawText` (те же UTF-8
  байты зеркала, BOM срезан) протянут репозиторий → VM → экран. Шеврон,
  отступ, жесты S-032 и clock-итог сохранены; `outline-body-<startLine>`
  остался на новом `Text`. Сбой сканера/среза — простой текст и событие
  журнала (`ui.faces.scanner_error`, `error.outline.raw_slice`).

- **Движок org-таблиц `OrgTable` в `:core:editor`** (S-033 FR-A, T-181):
  чистый JVM без Android-зависимостей — обнаружение таблицы/строки таблицы,
  определение `#+BEGIN_…`-блока, выравнивание столбцов (`alignAt`) с
  регенерацией сепараторов, перевод курсора в следующую ячейку и перемещение
  столбца (`moveColumnAt(±1)`); рваные строки нормализуются к максимальному
  числу колонок, отступ строк сохраняется, операции идемпотентны и никогда не
  бросают исключений. 34 unit-теста (TC-1…TC-5 и edge cases S-033 §8).
  Интеграция в редактор — T-183.

- **Унифицированные жесты задач: короткий тап — меню, долгий — сужение**
  (S-032, T-165/T-166/T-178): одно движение в outline и повестке. Outline:
  тап по строке открывает меню (фокус/свёртка/clock-in/перенос/свойства),
  долгий тап сужает дерево до задачи (повторный — снимает; заменяет S-019).
  Повестка: «Открыть» — файл **без** сужения со скроллом к задаче
  (завершение S-024 FR-C4), «Открыть с фокусом» и долгий тап — с сужением;
  открытие из повестки перезаписывает старый фокус файла. Флаг переживает
  смерть процесса (кодек навигации).

- **Подсветка синтаксиса Org в редакторе и просмотре** (S-030,
  T-167…T-170, T-179): лица как в Emacs — заголовки цветами уровней
  (org-level-1..8), `TODO` красный жирный / `DONE` зелёный, заголовок
  done-задачи оливковый, `:теги:` жирным, даты подчёркнуты,
  `SCHEDULED:`/`DEADLINE:`/`CLOSED:` розово-коричневые, emphasis
  `*bold* /italic/ _under_ +strike+ ~code~ =verb=`, src-блоки на сером фоне,
  drawer/properties, комментарии и `#+meta`. В редакторе перерисовывается
  только цвет: текст, курсор и оконные координаты не меняются (побайтовость
  набора подтверждена `check-90.sh` 10/10), расчёт лиц — вне keystroke-пути
  (debounce 40 мс + фоновый поток, как font-lock; JVM-профиль скана 0.72 мс
  на окно 400 строк). В outline Material-чипы заменены Emacs-текстом.
  Палитра — приближение дефолтов Emacs -Q, светлая и тёмная.

- **Повестка в формате Emacs org-agenda** (S-031, T-171…T-174, T-177):
  дневные заголовки внутри секций («Воскресенье, 15 ноября 2026 W46»,
  ISO-неделя, локаль устройства), однострочная monospace-строка
  `category: TODO [#A] Заголовок  Sched. Nx: <2020-01-01 Wed>  :tags:`
  лицами палитры; просрочка — `Sched. Nx:` (пурпурный, scheduled) / `-Nd.:`
  (красный, deadline) вместо прежней второй строки «дата · путь». Индекс
  хранит вид даты (scheduled/deadline): Room v2, кэш пересобирается после
  обновления автоматически (проверено на эмуляторе: пасс 2.8 с / 6693 строки,
  без ручных действий).

- **Оконный редактор для больших файлов** (S-029, ADR-0020, T-155…T-164):
  файлы > 150 КиБ редактируются **окном** (~400 строк в текстовом поле) вместо
  всего документа — краш autofill/binder (`TransactionTooLargeException` на
  посылке 409 388 Б) и ANR набора (~1.4 с/символ) устранены. Правка идёт через
  preserve-endings API: байты вне окна не меняются, сохранение — **побайтово**
  (проверка флоу 90/`check-90.sh` 10/10 + ручная реконструкция). Метрика
  `perf.editor.window` (строки/байты окна/сдвиги) в «Диагностике». Замеры на
  эмуляторе: открытие — Skipped 554–577 → 8 кадров (≈0.45–0.5 с до видимого
  текста), набор 20 симв. без ANR/краша, PSS 149–159 → **125 МиБ** (−24…−34),
  `perf.editor.save` 1308 → 760 мс. Оговорка ADR-0014: эмулятор не эталон —
  итоговые числа на устройстве (OQ-018); чистый скролл упирается в границу
  окна (chunked-scroll polish — M37+).

- **Предупреждение при редактировании файлов с очень длинной строкой**
  (T-154, редакция T-164): диалог перед редактором показывается только для
  файлов, где **одна строка > 96 КиБ** («Очень длинная строка» с оценкой
  размера; «Всё равно редактировать» / «Отмена») — именно такая строка не
  ограничивается окном по строкам и может переполнить binder-посылку autofill.
  Большие файлы с обычными строками (> 150 КиБ) теперь открываются **сразу в
  оконном режиме**, без диалога. Текстовое поле не создаётся до согласия;
  подтверждение переживает поворот экрана; события — в журнале
  `ui.editor.large_file_*` (с атрибутом `maxLineBytes`).

- **Мгновенная детекция внешних правок (ContentObserver)** (T-148/T-149,
  S-027): `FolderObserver` ставит `ContentObserver` на tree URI папки в
  `onStart` и снимает в `onStop`; серия уведомлений пакетируется debounce 2 с в
  одну фоновую сверку существующим путём (sync → индекс → повестка), журнал —
  `mirror.observer.registered/.unregistered/.changed`, `SecurityException` при
  регистрации деградирует в warning без наблюдателя. Это **ускоритель** для
  провайдеров, которые рассылают уведомления; поллинг-пути (onStart-сверка,
  6 ч WorkManager, ручное «Обновить») не изменились. **Честно:** на эмуляторе
  (externalstorage, API 35) провайдер молчит — не уведомляет ни о внешней
  правке, ни о собственной записи приложения, — поэтому там наблюдатель
  **no-op** (live-цепочку observer→sync воспроизвести нельзя — ограничение
  API 35; OQ-044).

- **Сумма clock-интервалов в строке outline** (T-142): под планингом строки
  появилась сумма закрытых `CLOCK:`-интервалов поддерева («Время: 1h 30m»,
  ресурс `outline_clock_total`, только ненулевые суммы). Значение
  прокидывалось в `OutlineRow` с T-052, но не отрисовывалось — индикатор
  фактически появился впервые; чинивший это instrumented-тест падал с рождения
  (2026-10-29).

- **Стрелки на клавиатурной панели видны всегда** (T-140, S-024 FR-E9 2-я
  редакция): двухслойная панель отменена — слои и кнопка переключения удалены.
  Панель высотой 64 dp показывает сразу всё: слева `Esc`/`Ctrl`/`Alt`/`Shift`,
  затем `Tab`, у правого края — кластер стрелок в два ряда («перевёрнутая T»:
  `↑` по центру сверху, под ним `← ↓ →`). Стрелки двигают курсор как раньше.
  Поведение модификаторов не изменилось; панель помещается в экран шириной
  360 dp. Событие журнала `ui.editor.keybar.layer` отменено, остаётся
  `ui.editor.keybar.arrow`.

- **Двухслойная клавиатурная панель со стрелками** (T-139, S-024 FR-E9…FR-E12):
  панель над системной клавиатурой стала двухслойной, как extra-keys в Termux.
  Слой модификаторов прежний (`Esc`, `Ctrl`, `Alt`, `Shift`, `Tab`); крайняя
  левая кнопка `←→` переключает на слой стрелок `← ↑ ↓ →` (обратно — кнопка
  `Ctrl`). Стрелки двигают курсор без изменения текста: `←`/`→` — на символ
  (выделение схлопывается к началу/концу), `↑`/`↓` — на визуальную строку с
  сохранением горизонтальной позиции; на краях документа — no-op. Залипшие
  модификаторы при смене слоя не сбрасываются. Текст редактора теперь
  прокручивается (`verticalScroll`, курсор доскролливается штатно). События
  журнала `ui.editor.keybar.layer` (`layer=modifiers|arrows`) и
  `ui.editor.keybar.arrow` (`key=left|up|down|right`).

- **Клавиатурная панель модификаторов в редакторе** (T-137, S-024 FR-E):
  над системной клавиатурой появляется компактная панель `Esc`, `Ctrl`, `Alt`,
  `Shift`, `Tab`. `Ctrl`/`Alt`/`Shift` — залипающие, активный подсвечен primary;
  `Esc` снимает все модификаторы, `Tab` вставляет табуляцию в позицию курсора.
  При активном `Shift` вертикальный свайп по редактору сдвигает timestamp под
  курсором (Emacs-стиль): год/месяц/день/час/минута, вверх `+1`, вниз `−1`,
  день недели пересчитывается, время-диапазон и repeater сохраняются. Панель
  видна только при открытой программной клавиатуре; журнал
  `ui.editor.keybar.modifier` (`key`, `state`).

- **DatePicker для `SCHEDULED:`/`DEADLINE:` в редакторе** (T-136, S-024 FR-D):
  тап по planning-строке открывает Material 3 календарь с датой из timestamp;
  выбор даты переписывает `<YYYY-MM-DD Day>` в тексте, сохраняя время, диапазон
  времени и repeater. Нестандартный/пустой timestamp открывается на «сегодня» и
  заменяется целиком. Изменение — обычная правка (undo, грязный флаг), индекс
  перестраивается штатно при сохранении. Событие журнала
  `ui.editor.date_picker` (`planning_type`, `old_date`, `new_date`).
  `CLOSED` и другие planning-поля не затрагиваются.

- **Кнопка «?» и экран справки по синтаксису org-запросов** (T-135, S-024 FR-F):
  в шапке повестки рядом с «☰» появилась кнопка «?», открывающая read-only
  экран с описанием синтаксиса org-query (фильтры по ключевым словам, тегам,
  датам и примеры). Экран не обращается к движку — только статический текст.

- **Контекстное меню и долгий тап на строке повестки** (T-134, S-024 FR-C):
  одиночный тап по строке открывает меню «Открыть», «Открыть с фокусом»,
  «Перенести…», «Свойства». Долгий тап сразу открывает файл на нужной строке.
  «Перенести…» и «Свойства» переиспользуют существующие экраны refile/properties.

### Fixed

- **Чёрный текст повестки в dark-теме + свайп открытия панели фильтров**
  (S-039 FR-C4/§7, T-222, догфид владельца): после удаления Scaffold (T-219)
  корневой Box закрашивал фон, но не предоставлял `LocalContentColor` — Text
  без явного color (заголовок шапки, title строк, колонка времени) рендерился
  чёрным на тёмном. Контент обёрнут в `Surface(color = background)` →
  `LocalContentColor = onBackground` (семантика Scaffold); Box остался ради
  overlay панели. Добавлен свайп по содержимому: справа налево открывает
  панель фильтров, слева направо закрывает (порог ≈56.dp,
  `detectHorizontalDragGestures` на корневом Box с ключом `filterPanelOpen`);
  вертикальный скролл списка, тапы/long-press строк и кнопка «/» не затронуты.
  Instrumented `AgendaScreenTest` +4 теста (свайпы, тап после свайпов,
  вертикальный скролл, dark-рендер): 41/41; unit 530/0; visual sanity
  light/dark на эмуляторе — текст читается в обеих темах.

- **Устаревший instrumented-тест narrowing в outline** (T-201, гейт T-200,
  S-032 FR-C1): `OutlineScreenTest::tappingRow_narrowsToThatHeadline` ждал
  сужения от **короткого** тапа (S-019) — после S-032 короткий тап открывает
  меню строки, а narrowing делает долгий. Тест переименован в
  `longTappingRow_narrowsToThatHeadline` и жмёт
  `performTouchInput { longClick() }` по `outline-row-0` (паттерн
  `AgendaScreenTest`); продуктовый код не менялся.

- **Неровные org-таблицы на устройствах с подменённым системным
  моноширинным шрифтом** (S-034, ADR-0021, T-188): все моноширинные
  поверхности (редактор, сырая строка outline, повестка и справка, подписи
  KeyBar) переведены с системного `Monospace` на встроенный **JetBrains Mono**
  (Regular/Bold/Italic/BoldItalic, OFL-1.1, текст лицензии —
  `third_party/JetBrainsMono-OFL.txt`). Выравнивание таблиц и колоночного
  текста больше не зависит от OEM-подмены моноширинного семейства; метрики
  поверхностей (размер, lineHeight, letterSpacing) не менялись.

- **Глубина undo в редакторе** (T-151): `EditHistory` учитывала каждый
  снапшот дважды — на больших файлах (~400 КиБ) стек отмены схлопывался до
  одного шага после ~40 правок. Теперь снапшоты считаются один раз (лимиты
  100 шагов / 16 МиБ работают как задумано).

- **В повестке «Сегодня» видно задачу, которую только что перенесли на
  сегодня** (T-130, amend S-023 FR-A7): раздел «Сегодня» стоит в списке
  **после** всего раздела «Просрочено», поэтому задача с сегодняшней датой
  оказывалась под длинным списком просроченных (у пользователя — 27+) и
  выглядела «не появившейся совсем». Теперь «Просрочено» **свёрнуто по
  умолчанию**: заголовок со счётчиком виден, «Сегодня» — сразу под ним, а
  один тап по заголовку разворачивает просроченные (выбор пользователя
  перекрывает дефолт до перезапуска приложения). Порядок разделов не изменился
  (S-007 FR-3).

- **Повестка обновляется после правки задачи внутри приложения** (T-129, amend
  S-007 FR-5): правка `SCHEDULED` в редакторе сохранялась («Сохранено»), но
  задача оставалась в «Просрочено» — в повестке новая дата не появлялась.
  Цепочка данных исправна (сохранение → манифест → индекс Room → повестка),
  а хрупкими были два других звена:
  - **пересборка индекса** теперь запускается сразу после сохранения
    (фоновый проход в приложении) и не только через WorkManager — раньше
    проход стартовал с задержкой, а при замене уже идущей работы мог быть
    отменён и не начаться; путь через WorkManager сохранён (переживание смерти
    процесса, периодическая синхронизация);
  - **подписка на обновление** переехала из экрана повестки в её ViewModel
    (activity-scoped): событие «проход индекса завершён» больше не теряется,
    пока повестка закрыта, — состояние готово к моменту открытия экрана.
  Сценарий пользователя зафиксирован E2E-флоу `80_agenda_edit_refresh.yaml`
  (правка `SCHEDULED` → «Сохранить» → назад → строка задачи с новой датой).

- **Повестка больше не показывает устаревшую дату после правки файла вне
  приложения** (T-128, amend S-007 FR-5 / S-003 FR-9): правка `SCHEDULED`
  (или любого другого содержимого `.org`-файла), сделанная в настольном Org,
  другом редакторе или через синхронизацию с ПК, оставалась невидимой — задача
  продолжала числиться «в прошлом», пока не сработает периодический scan
  (раз в 6 ч) или ручное «Обновить список». Теперь при выходе приложения на
  передний план папка сверяется в фоне: зеркало обновляется, индекс Room
  перестраивается, повестка перерисовывается сама. Экран файлов при этом не
  уходит в «Сканирование…», список файлов обновляется на месте; пауза между
  сверками — 30 с, чтобы смена приложения и поворот экрана не сканировали
  папку заново. Правка файла **внутри** приложения работала и раньше — не
  менялась.

### Changed

- **E2E: reseed фикстур перед каждым флоу** (T-215): `.maestro/run.sh` —
  сидинг вынесен в `seed_device() full|reseed`; `reseed` (фикстуры + перф,
  БЕЗ `large-edit.org` — его MARKER нужен пост-проверкам `check-90.sh` после
  сьюта) вызывается перед каждым флоу, кроме первого, + `sleep 2` на
  sync-гонку. Флоу стали независимы от порядка: снят класс падений
  T-207/T-212 (demo.org после 39/39b/50, tables.org после 92, edit-flow.org
  после 80). Новый флаг `--no-per-flow-reseed` (`PER_FLOW_RESEED=0`) —
  прежнее поведение. `pm clear` остаётся однократным. Верификация: полный
  прогон 22/22 PASS (OUT `.maestro/out/20261116-012522`); дефект оркестрации
  (нелокальный `name` в `seed_device` затирал имя флоу → check-90/XML/
  MARKER-проверка 50 не срабатывали) исправлен `345b94f`, перепрогон
  `--only 00,50,90` — 3/3 PASS, check-90 10/10 (OUT `.maestro/out/20261116-015501`).

- **Гигиена процесса** (T-216, по итогам ревью флоу разработки 2026-11-16):
  `docs/STATE.md` и `docs/BACKLOG.md` разделены на живые документы (текущее
  состояние ≈1 экран; активные задачи) и дословные архивы
  `docs/history/STATE-archive.md` / `docs/history/BACKLOG-archive.md`;
  `docs/15-agent-workflow.md` получил проектную копию правил делегирования
  (primary/executor/tester/deployer, правила 1–11) и раздел «Инфраструктура
  проверок»; новое правило — **лимит долга подтверждения**: не более двух
  milestone с «AC ожидается» одновременно (на 2026-11-16 долг M42–M45 —
  превышение, ждём dogfood владельца); создан реестр environmental-падений
  `docs/testing-flaky.md` (12 случаев с обходами); добавлена укороченная
  форма S-задач `docs/tasks/TEMPLATE-S.md`.

- **Встроенный моноширинный шрифт — Roboto Mono вместо JetBrains Mono**
  (T-190, S-034 ред. 2026-11-15, ADR-0021 ревизия; предпочтение владельца):
  четыре статических TTF `app/src/main/res/font/roboto_mono_*.ttf`
  (Regular/Bold/Italic/BoldItalic), лицензия Apache-2.0
  (`third_party/RobotoMono-LICENSE.txt`). Файлы JetBrains Mono и OFL-текст
  удалены; `AppMono` и 6 точек применения не менялись — метрики и палитра
  прежние, выравнивание таблиц гарантировано на любом устройстве.

- **Редактор: подсветка org-лиц считается вне keystroke-пути** (T-179, S-030
  FR-C2 рев., NFR-1 рев.): синхронный `remember(text) { scanBlock(…) }` (13–25 мс
  на нажатие на debug-эмуляторе, окно 401 строка) заменён конвейером
  debounce 40 мс → `Dispatchers.Default` → публикация последних готовых спанов.
  Поле продолжает красить предыдущий список (identity-оффсеты, клиппинг по
  длине текста — запаздывает только цвет), при сдвиге окна (T-162) спаны
  сбрасываются; `perf.editor.highlight` теперь меряет фоновый пересчёт
  (атрибуты `lines`/`spans`/`debounce_ms`, троттлинг 1/20). JVM-профиль
  `scanBlock` (окно 400 строк, 754 спана): среднее **0.72 мс** (0.55–1.10 мс,
  10 прогонов) — запас к бюджету 30 мс; эмуляторные числа — E2E T-180.

- **Редактор: дешевле каждый символ** (T-152, S-028): текст поля и
  dirty-статус кэшируются на экземпляр буфера, dirty считается в одном месте,
  тап модификатора на клавиатурной панели (S-024) больше не пересобирает текст
  документа. Мусор на keystroke для файла ~400 КиБ: 19.4 → 2.2 МиБ (JVM-проба),
  ~6 → 2 прохода O(файла); открытие demo-файла 20–22 → 16 мс (эмулятор).
  Большие файлы (> 150 КиБ) — см. guard выше и S-029.

- **Навигация приложения — единый типизированный стек** (T-145…T-147, S-026,
  ADR-0019): вместо ~20 экранных `rememberSaveable`-флагов и распределённых
  `BackHandler` — стек целей `Screen`/`NavState` (`push`/`pop`/`replace`,
  переживает поворот и смерть процесса) и **один** диспетчер «Назад»
  (`BackRouting`: drawer → контекст экрана → pop → выход). `MainActivity`
  сократился с 572 до 84 строк (только роутинг), граф экранов — `ui/AppRoot.kt`.
  Пользовательское поведение не изменилось — E2E **15/15 PASS без правок
  `.maestro/*.yaml`**; класс багов порядка «Назад» (M24) закрыт структурно,
  а не костылём `LocalDrawerOpen`. Ключи ViewModel и события `nav.*`/`ui.*.back`
  сохранены. Новая зависимость (Compose Navigation) не добавлялась.

- **Connected-сьют без хронических падений** (T-142): полный
  `:app:connectedDebugAndroidTest` на эмуляторе arm64 — 97 тестов, 0 failures
  (1 skipped — штатный assume `RustParserInstrumentedTest`). Починено 6
  падавших instrumented-тестов (`OutlineScreenTest` ×3, `SettingsScreenTest`
  ×2, `FolderSetupScreenTest` ×1): unmerged-дерево для тегов внутри
  кликабельных строк, `performScrollTo()` для блоков ниже фолда,
  `substring = true` для составного текста, дизамбигуация узлов.

- **Локальный CI-гейт перед push** (T-141): `.githooks/pre-push` прогоняет
  `scripts/check.sh` и блокирует push при падении (обход —
  `git push --no-verify`); активация — `scripts/install-hooks.sh`; добавлен
  `.github/workflows/check.yml` (тот же гейт; инертен до появления remote).

- **Пересборка индекса — один путь исполнения** (T-143, S-025): проход индекса
  теперь идёт только через `IndexCoordinator` — инвалидация из сохранения
  (save/capture), завершённого sync, смены TODO-ключевых слов и WorkManager;
  серия запросов во время прохода схлопывается в один отложенный проход, сам
  проход — под общим `mirrorMutex`, а статус и `perf.index.pass` публикуются
  только координатором (тело прохода — `SafOrgIndexer`). На одно сохранение
  приходится **ровно один** `perf.index.pass` вместо двух; поведение для
  пользователя прежнее — повестка обновляется сразу после сохранения. Статус-
  хранилища зеркала и индекса сведены к одному шаблону `StatusStore<T>` с
  неизменным публичным API.

- **Maestro E2E без рутинных скриншотов** (T-116): удалены 27 `takeScreenshot`
  из всех 11 Maestro-флоу. PASS/FAIL по-прежнему определяется accessibility-ассертами;
  успешный прогон не создаёт PNG, а при падении сохраняются автоматический снимок
  упавшего шага и общий финальный экран. Это сокращает время/расход диска и
  предотвращает лишнее потребление visual-токенов агентом.

### Tests

- `AgendaViewModelTest` (`:app`, JVM) — «Просрочено» свёрнуто в начале сессии
  (T-130); тап по заголовку разворачивает раздел, свёрнутое состояние переживает
  обновление данных.
- `AgendaViewModelTest` (`:app`, JVM) — завершённый проход индекса обновляет
  повестку, даже когда экран закрыт (событие не теряется); начальное значение
  статуса не вызывает лишней загрузки при старте.
- `AgendaEditChainTest` (`:app`, Robolectric, новый) — цепочка «правка в
  приложении → манифест → индекс → повестка» на реальной обвязке: сохранение
  через `SavePipeline` уводит задачу из «Просрочено» в «Сегодня».
- `FolderSetupViewModelTest` (`:app`, JVM) — фоновая сверка при выходе на
  передний план: сканирование папки, sync зеркала, постановка
  переиндексации, обновление списка файлов без «Сканирование…»; пауза между
  сверками; отсутствие папки.
- `SafOrgIndexerTest` (`:app`, Robolectric, новый) — цепочка «правка файла →
  индекс → повестка»: задача с новой датой уходит из «просрочено» и
  появляется в «неделе» (синтетический файл и реальный файл пользователя —
  тест сам себя пропускает, если файла нет).
- `scripts/check.sh` — **SUCCESS**: 1249 тестов, 0 failures;
  Rust — 19/19; lint — 0 errors; `assembleDebug` — OK.
- Полный Maestro E2E на эмуляторе arm64 — **11/11 PASS**; в успешном OUT_DIR
  нет PNG, включая `last_screen.png`.

## [M25] Сворачиваемые разделы повестки (S-023) — реализован

### Added

- **Разделы (даты) повестки можно сворачивать** (T-126, T-127, S-023): тап по
  заголовку раздела («Просрочено», «Сегодня», «На этой неделе», «Без даты»)
  сворачивает или разворачивает его; в свёрнутом разделе остаётся заголовок с
  **полным** счётчиком, строки скрыты. Уставшее «Просрочено» больше не
  выталкивает «Сегодня» за экран.
- Шеврон в заголовке раздела («▸» — свёрнуто, «▾» — развёрнуто) с подписью для
  скринридера («Свернуть раздел» / «Развернуть раздел»).
- Состояние сворачивания живёт в `AgendaViewModel`: переживает обновление
  данных, смену режима и переходы между экранами; между запусками приложения
  не сохраняется (OQ-043).

### Changed

- Журнал: добавлено событие `ui.agenda.toggle_section` (атрибут `section`).

### Tests

- `AgendaViewModelTest` (`:app`, JVM) — переключение раздела, независимость
  разделов, сохранение свёрнутого состояния при обновлении данных.
- instrumented `AgendaScreenTest` — тап по заголовку сообщает раздел; в
  свёрнутом разделе строк нет, а заголовок и остальные разделы на месте.
- E2E: новая фикстура `agenda.org` (задачи с прошлыми датами) и новый флоу
  `75_agenda_fold.yaml` (сворачивание/разворачивание «Просроченного»).
  Полный Maestro на эмуляторе arm64 — **14/14 PASS**; `scripts/check.sh` —
  SUCCESS (1231 тестов, 0 failures; Rust — 19/19; lint — 0 errors).

## [M24] Повестка — домашний экран; выбор файла — из панели (S-022) — реализован

### Changed

- **Первый экран приложения — повестка** (T-122, T-123, S-022): приложение
  открывается сразу на списке дел («Сегодня» / «Неделя»), а не на служебном
  экране «Файлы .org». Правило «какой экран домашний» вынесено в чистую
  функцию `StartDestination.home` (`Loaded`/`Loading` → повестка;
  `NoFolder`/`FolderUnavailable`/`Error` → экран «Файлы .org») и покрыто
  JVM-тестами.
- **Выбор конкретного `.org`-файла — из панели слева** (свайп с левого края
  или «☰»), как и раньше: список файлов в панели, тап по файлу открывает его
  в outline без выхода из текущего экрана.
- **Экран «Файлы .org» остаётся** (папка, статус синхронизации, быстрая
  заметка, «Настройки») и доступен из панели — новый пункт **«Папка»**
  (`drawer-folder`). Показывается сам, только если с папкой не всё в порядке
  (её не выбрали или она недоступна).
- **«Назад» — по контексту** (S-022 FR-B): из домашней повестки — выход из
  приложения (кнопки «Назад» в шапке повестки больше нет); из повестки,
  открытой с экрана файлов, — на экран файлов; из повестки при открытом
  файле — в outline; из поиска — на экран, откуда поиск открыт (в том числе
  на экран файлов). «Назад» из открытого файла возвращает на домашний экран.
- **Приоритет «Назад» у панели задан явно** (`LocalDrawerOpen`): пока панель
  открыта, экраны (outline, agenda, поиск) не обрабатывают «Назад» — «Назад»
  закрывает панель, и только потом снимает сужение или выходит из файла.
  Раньше порядок зависел от порядка регистрации обработчиков Compose, а он
  меняется при смене экрана: с домашним экраном-повесткой «Назад» при
  открытой панели закрывал файл вместо панели.
- **Журнал событий:** добавлены `ui.drawer.folder`, `ui.drawer.search`,
  `ui.drawer.agenda`, `ui.drawer.settings` (ADR-0013).

### Changed

- **Одно фиксированное имя APK** (T-125): сборка сама отдаёт
  `andromacs-app-debug-arm64-v8a.apk` (`app/build.gradle.kts`,
  `androidComponents.onVariants`) — раньше сборка давала
  `app-arm64-v8a-debug.apk`, а папка деплоя — ещё третье имя. Теперь
  сборка, деплой и E2E-раннер используют одно и то же имя.

### Tests

- `StartDestinationTest` (`:app`, JVM) — 9 тестов: домашний экран по
  состоянию папки (включая удержание экрана файлов при пересканировании) и
  цель «Назад» из повестки.
- instrumented: `AgendaScreenTest` — у домашней повестки нет кнопки «Назад»,
  у вложенной — есть и вызывается; `FileDrawerTest` обновлён под новый пункт
  панели.
- `scripts/check.sh` — **SUCCESS**: 1229 тестов, 0 failures; Rust — 19/19;
  lint — 0 errors; `assembleDebug` — OK.
- E2E: все 12 Maestro-флоу переписаны под новый домашний экран; новый флоу
  `70_agenda_home.yaml` (запуск → повестка; свайп по экрану → панель со
  списком файлов; тап по файлу → outline; «Назад» → повестка; пункт «Agenda»
  в панели открывает повестку). Полный прогон на эмуляторе arm64 —
  **13/13 PASS**.

## [M23] Настраиваемые ключевые слова TODO/DONE в формате Emacs (S-021) — реализован

### Added

- **Модель ключевых слов** (T-117, S-021 FR-1/FR-2/FR-3, `:core:parser`):
  - `TodoKeywordSet` — упорядоченные списки **активных** и **завершённых**
    слов (валидация: без пустых, без пробелов внутри, без повторов);
  - `TodoKeywordSpec.parse/format/fromTextOrDefault` — Emacs-формат
    `TODO NEXT WAITING | DONE CANCELLED CANCEL` (`|` — разделитель, fast-access
    суффиксы `TODO(t)` отбрасываются) с понятными причинами ошибки: пусто,
    нет активных слов, повтор, слишком длинная строка;
  - `TodoKeywordError`, `TodoKeywordParseResult`.
- **`#+TODO:` в самом файле** (T-118, S-021 FR-4): `#+TODO:`/`#+SEQ_TODO:`/
  `#+TYP_TODO:` задают набор ключевых слов **этого файла** и **важнее**
  пользовательской настройки (без `|` все слова активны);
  `OrgTodoKeywords.keywordSetFromLine/effectiveSet`.
- **Настройка в приложении** (T-119, S-021 FR-8): «Настройки → Ключевые слова
  TODO» — поле ввода в формате Emacs (пустое поле = встроенный набор; под
  полем показывается действующий набор), причина ошибки под полем, «Сохранить
  ключевые слова» / «Сбросить»; хранение — DataStore (`todo_keywords`).

### Changed

- **`CANCELLED` и `CANCEL` — как ещё одни `DONE`** (T-117/T-120, S-021 FR-5/FR-7):
  отменённая задача **не попадает в повестку** (раньше — попадала), а в outline
  получает бейдж «DONE» (серый), как и `DONE`; встроенный набор —
  активные `TODO NEXT WAITING`, завершённые `DONE CANCELLED CANCEL`.
- **Повестка** (T-120): SQL-запрос кандидатов больше не фильтрует `DONE` —
  фильтрует чистая логика `AgendaSelector`, которая знает текущий набор;
  чипы фильтра прячут завершённые слова.
- **Ключ кэша разбора** (T-118, S-021 FR-10): включает набор ключевых слов —
  смена набора даёт промах кэша, а не устаревший документ.
- **Индекс Room** (T-120): смена набора сбрасывает индекс (производные данные,
  ADR-0004) и ставит переиндексацию в очередь.

### Tests

- `scripts/check.sh` — **SUCCESS**: 1211 тест, 0 failures; Rust — 19/19;
  lint — 0 errors; `assembleDebug` — OK.
- Новые тесты: `TodoKeywordSetTest`, `AgendaSelectionTest`, `AgendaFilterTest`,
  `TodoBadgesTest`, `OrgTodoKeywordsTest` (`:core:parser`),
  `SettingsViewModelTest`, `DataStoreFolderSettingsRepositoryTest`,
  `RoomAgendaRepositoryTest` (`:app`).
- E2E-флоу `.maestro/65_todo_keywords.yaml` добавлен; полный Maestro на
  эмуляторе arm64 — **12/12 PASS** (артефакты: `.maestro/out/20261113-081516`).

## [M22] Панель выбора файла (Orgzly-подобная) и поиск по regex (S-020) — реализован

### Added

- **Чистая логика поиска и фильтра** (T-112, S-020 FR-A9/FR-B2…FR-B6):
  - `:core:parser` — `SearchMode` (`TEXT` | `REGEX`) и поле `SearchQuery.mode`
    (по умолчанию `TEXT` — поведение M5 не меняется); `ContentSearch.match()`
    с ошибкой regex как значением (`ContentMatch.InvalidRegex`), подсветка
    совпадений в обоих режимах (`SearchHighlighter`), `HeadlineOwner.ownerOf()`
    — самый глубокий заголовок, чей `[startLine, endLine)` содержит строку;
  - `:core:io` — `FileListFilter.filter()`: фильтр по имени или
    относительному пути, без учёта регистра, с сохранением порядка.
- JVM-тесты: `ContentSearchTest`, `HeadlineOwnerTest`, `FileListFilterTest`.
- **Поиск по тексту файлов и режимы/области** (T-113, S-020 FR-B2…FR-B10):
  - `:core:io` — потоковое чтение зеркала (`MirrorStore.openReader()` /
    `readLines()`, UTF-8, BOM пропускается), `MirrorContentSearch` с лимитами
    ≤ 500 файлов / ≤ 200 совпадений, отменой на границе файлов, счётчиком
    пропущенных файлов и заголовком-владельцем строки (`HeadlineOwner`,
    `RustParseCache`);
  - `:app` — `ContentSearchRepository` (проход по зеркалу) и регистрация в
    `AppContainer`; корпус «Заголовки» по-прежнему идёт через
    `RoomSearchRepository` без изменений (US-13 не сломан);
  - экран поиска — переключатели режима («Текст» | «Регулярное выражение») и
    области («Заголовки» | «Все файлы» | «Текущий файл»), понятная ошибка
    регулярного выражения рядом с полем ввода, «Ищем…», счётчик совпадений,
    «Показаны первые N», переход к заголовку-владельцу найденной строки;
  - новый счётчик `perf.search.scan` (поиск по индексу по-прежнему
    `perf.search.query`).
- JVM-тесты: `MirrorContentSearchTest` (`:core:io`), расширенный
  `SearchViewModelTest` (`:app`), instrumented `SearchScreenTest` — новые кейсы.
- **Выдвижнаяся панель выбора `.org`-файла** (T-114, S-020 FR-A1…FR-A9):
  - `:app` — `DrawerHost` (`ui/navigation`): `ModalNavigationDrawer` на узком
    экране, `PermanentNavigationDrawer` на ≥ 840 dp; общий `DrawerState` для
    outline/agenda/поиска; системная «Назад» при открытой панели закрывает её
    первой (панель → сужение → выход из файла, FR-A5);
  - `:app` — `FileDrawerContent` (`feature/files`): заголовок папки и число
    файлов, фильтр `FileListFilter`, `LazyColumn` с ключом `relativePath` и
    сортировкой `OrgFileSorting`, выделение текущего файла, «Обновить список»,
    пункты «Поиск»/«Agenda»/«Настройки», состояния без папки/недоступной папки;
  - кнопка «☰» (testTag `drawer-open`, подпись «Выбор файла») в шапке outline,
    agenda и поиска; на экране файлов и в редакторе панели нет; тап по файлу
    переключает `openedFilePath` и закрывает панель;
  - события журнала `ui.drawer.open`, `ui.drawer.close`, `ui.drawer.file_open`
    (ADR-0013 — без содержимого файлов).
- JVM-тест `DrawerBackPolicyTest` (`:app`), instrumented `FileDrawerTest`
  (открытие панели, переход по файлу, выделение текущего, фильтр, широкий экран).
- **Кнопка «Поиск» и закрытие M22** (T-115, S-020 FR-B1/FR-B5):
  - `:app` — кнопка «Поиск» (`⌕`, подпись «Поиск», testTag `outline-search`) в
    шапке outline рядом с «☰»; «Назад» из поиска возвращает на экран-источник
    (открытый файл / agenda / список файлов);
  - исправлено: `OutlineViewModel` переиспользовался по ключу без
    `initialStartLine`, из-за чего переход «поиск → файл» не применял фокус на
    заголовке-владельце строки, если файл уже был открыт;
  - длина поискового запроса ограничена 256 символами (S-020 §8, OQ-037);
  - `:core:parser` — `ContentMatcher`: regex компилируется один раз на проход
    вместо каждой строки; `MirrorContentSearch` использует его. Проход по
    корпусу на эмуляторе arm64 ускорился примерно вдвое
    (`perf.search.scan` 3 314–5 027 → 2 383 мс на 412 KiB), поведение не
    изменилось.
- JVM-тесты: `ContentSearchTest` (+2 кейса матчера), `SearchViewModelTest`
  (+1 ограничение длины), instrumented `OutlineScreenTest`
  (кнопка «Поиск» в шапке); E2E-флоу `.maestro/37_drawer_search.yaml` и
  фикстура `second.org`.
- **M22 реализован:** S-020 → `implemented`; OQ-034…OQ-038 решены (S-020 §18);
  E2E на эмуляторе arm64 — 12/12 PASS; `scripts/check.sh` — SUCCESS.

### Decision

- **Что делаем** — две связанные вещи:
  1. **Выдвижнаяся панель слева со списком `.org`-файлов** — как в Orgzly:
     доступна с экранов outline / agenda / поиск, открывается кнопкой «☰» в
     шапке или свайпом с левого края; выбор файла — **один тап** (сейчас нужно
     «Назад» → список файлов → тап); текущий файл выделен; есть фильтр по
     имени/пути и пункт «Обновить список»; на широком экране (≥ 840 dp) панель
     постоянная.
  2. **Кнопка «Поиск»** — в панели и в шапке outline (сейчас поиск доступен
     только с экрана файлов) **и два синтаксиса/корпуса поиска**:
     - синтаксис: «Текст» (как сейчас) | «Регулярное выражение»
       (`java.util.regex`, с понятной ошибкой на неверном выражении);
     - корпус: «Заголовки» (индекс Room — текущее поведение M5) | «Текст
       файлов» (построчный проход по зеркалу: все файлы или текущий), с
       фрагментом строки и переходом к заголовку-владельцу найденной строки.
- **Спека S-020 принята** (2026-11-12, пользователь) — реализация: T-112…T-115.
- **Решения пользователя:** режим и область по умолчанию — «Текст»/«Заголовки»
  (поведение M5 не ломается); regex-синтаксис — Java, не Emacs-регексп; панель
  в редакторе **не** открывается (риск потери несохранённых правок); поиск по
  телу — построчным сканом зеркала, не индексом FTS5 в Room.
- **Amend применены:** S-006 FR-4 (поиск расширен режимами и корпусами) и
  S-019 FR-7 (первый шаг системной «Назад» в outline — закрыть панель выбора
  файла; полный порядок: панель → снятие сужения → выход из файла).
- **Не требует** новых модулей, зависимостей и ADR: Material3
  (`ModalNavigationDrawer`, `PermanentNavigationDrawer`) уже подключён; Emacs не
  участвует (ADR-0017 §4 — поиск нативный).
- План: T-112 (чистые функции) → T-113 (поиск по тексту файлов) → T-114
  (панель) → T-115 (кнопка «Поиск», amend, E2E, регресс, закрытие).

### Documentation

- **S-020** (`accepted`) — панель выбора файла + поиск по regex; созданы
  задачи T-112…T-115; обновлены `docs/STATE.md`, `docs/BACKLOG.md`,
  `docs/OPEN-QUESTIONS.md` (OQ-034…OQ-038), `docs/03-user-stories.md`
  (US-37…US-39), `docs/10-ui-flows.md`, `docs/specs/S-006` (amend FR-4),
  `docs/specs/S-019` (amend FR-7).

## [M21] Кнопка «Назад» отменяет сужение в outline (T-111) — сделано

### Added

- **Системная кнопка «Назад» в outline сначала отменяет сужение** (T-111,
  S-019 FR-7) — раньше «Назад» сразу закрывал файл, а сужение оставалось в
  сессии и снова появлялось при следующем открытии того же файла:
  - пока сужение активно (фокус по тапу на задаче **или** фильтр из меню),
    «Назад» снимает его целиком — фокус **и** фильтр, как «Показать весь файл» —
    и **остаётся в файле**;
  - следующий «Назад» выходит из файла, как раньше;
  - кнопка «‹» в шапке экрана не менялась: она, как и раньше, всегда выходит из
    файла;
  - правило едино для любого сужения, включая авто-фокус при открытии файла из
    agenda или по ссылке (S-012 FR-9).
- Модель и семантика сужения не менялись (S-012 FR-1…FR-5): состояние по-прежнему
  живёт в `NarrowingSession`, чистая функция `narrow()` — та же.

### Changed

- Журнал событий: новое событие `ui.outline.narrow_cancel` (атрибут `file`) —
  отмена сужения системной кнопкой «Назад».

### Проверено

- `:app`: unit-тесты `OutlineViewModelTest` (4 новых теста на
  `cancelNarrowing` и одноразовый авто-фокус) — зелёные; `lint` — 0 errors;
  `scripts/check.sh` — SUCCESS.
- Instrumented на эмуляторе arm64: `OutlineScreenTest` — новый тест
  `systemBack_cancelsTheNarrowingAndOnlyThenLeavesTheFile` — **PASS** (12/15 по
  классу; три предсуществующих падения — `tappingParent_foldsItsSubtree`
  (устарел после T-109), `clockTotal_isShownInTheRow`,
  `aLongBody_canBeExpandedInPlace` — падают и без этого изменения).
- E2E на эмуляторе arm64: новый флоу `.maestro/36_outline_back_cancels_narrowing.yaml`
  — PASS; регресс 00/10/20/30/30a/35/50/60 — PASS (10/10).

## [M20] Narrowing по тапу в outline (T-109) — сделано

### Added

- **Одиночный тап по задаче сужает дерево до неё и всех под ней** (T-109,
  S-019) — раньше фокус на поддереве был доступен только долгим тапом →
  контекстное меню → «Фокус на поддереве», а одиночный тап по строке сворачивал
  ветку:
  - тап по строке outline **сужает дерево** до этого заголовка и всех его
    потомков — видно задачу и её подзадачи, остальное скрыто;
  - **повторный тап по той же задаче** снимает фокус и возвращает всё дерево
    (тот же выход «одним тапом», что обещал US-12 в S-012);
  - **сворачивание/разворачивание** поддерева переехало на **шеврон** (`▸`/`▾`)
    и на пункт контекстного меню «Свернуть поддерево»/«Развернуть поддерево» —
    шеврон на экране мелкий, поэтому folding остаётся доступным и без точного
    попадания; тап по шеврону **не** сужает дерево;
  - долгий тап и контекстное меню строки сохранены целиком («Фокус на
    поддереве»/«Снять фокус», «Перенести…», «Свойства…», «Начать отсчёт»);
  - фокус по-прежнему переживает переход в редактор и возврат (M17, S-017) —
    «Редактировать» открывает редактор сужённым на то же поддерево.
- Модель и семантика сужения не менялись (S-012 FR-1…FR-5): изменён только
  способ добраться до фокуса.

### Fixed

- Событие журнала `ui.outline.focus` теперь пишется на любое изменение фокуса
  (тап по строке **и** пункт меню) — раньше только на пункт меню.

### Проверено

- `:app`: 454 JVM-теста, 0 failures; `lint` — 0 errors; `scripts/check.sh` —
  SUCCESS (1100 JVM-тестов суммарно, 0 failures).
- E2E на эмуляторе arm64: новый флоу `.maestro/35_outline_narrow_tap.yaml` —
  PASS (тап сужает; повторный тап раскрывает; тап по шеврону сворачивает
  поддерево и не сужает); регресс 00/10/20/30/30a/50/60 — PASS.

## [M19] Содержимое заметки рядом с заголовком (T-107, T-108) — сделано

### Added

- **Содержимое заметки видно прямо в outline, без редактора** (T-107,
  S-018) — раньше текст заметки был доступен только в режиме правки, то есть
  чтобы **прочитать** заметку, приходилось входить в сценарий записи и получать
  предложение «Сохранить»:
  - **`Headline.body`** — собственный текст заголовка (собственный текст
    заголовка в Org-смысле: строки после заголовка до первого подзаголовка).
    Планинг, `:PROPERTIES:`, прочие drawer'ы, `#+BEGIN_SRC…#+END_SRC`,
    комментарии (`#…`) и ключевые строки (`#+…`) в тело **не входят**; текст
    подзаголовка принадлежит подзаголовку;
  - **Тело считает Rust-ядро** (ADR-0017 — единственный источник модели
    `OrgDocument`): поле добавлено в плоский блоб заголовка последним полем,
    версия кэша разбора увеличена (1 → 2 — старые записи кэша просто
    пересоздаются, кэш производный, ADR-0004);
  - **Golden-снапшоты** (Rust и Kotlin) обновлены и остались **побайтово
    равны** — оракул миграции не ослаблен; инвариант `reparse == parse`
    (S-015 FR-4) сохранён, включая тело;
  - **UI:** текст заметки — отдельный блок под метаданными заголовка (стиль
    `bodyMedium`, `onSurfaceVariant`), превью 3 строки с многоточием; длинный
    текст раскрывается **на месте** («Показать целиком» / «Свернуть») — тоже
    без перехода в редактор. Пустое тело не занимает места.
- Тесты: `HeadlineBodyTest` (6 JVM — контракт модели на стороне приложения),
  4 unit-теста в Rust-ядре (принадлежность тела, исключение метаданных,
  позиция поля в формате), instrumented-тесты outline (показ и раскрытие).
  Полный разбор `home.org` (402 KiB, 10 831 строка) — 12 мс → 13 мс (шум),
  бюджеты NFR-10/NFR-14 не нарушены. Без новых модулей/зависимостей; Emacs
  не участвует (ADR-0017 §4).

### Fixed

- **E2E-флоу «Переходы» больше не зависит от вёрстки экрана** (T-108): события
  `ui.files.search` / `ui.files.agenda` лежали ровно за нижним краем списка
  «Последние события», а высота блока «Производительность» (и число видимых
  строк) зависит от **длины чисел замеров** — «148 мс» занимает две строки,
  «73 мс» одну. Из-за этого флоу падал то на одной машине, то на другой.
  Теперь события прокручиваются до нужной строки (`scrollUntilVisible`), как уже
  сделано во флоу проверки версии приложения. Проблема предсуществующая:
  воспроизводится и на сборке без изменений M19.

## [M18] Видимость версии сборки (T-106) — сделано

### Added

- **`:app`: версия и идентификатор сборки в UI** (T-106) — приложение
  наконец показывает, какая сборка стоит на устройстве:
  - `BuildConfig.GIT_COMMIT` — короткий git-коммит исходного дерева,
    запечённый в APK при сборке (`app/build.gradle.kts`); изменённое рабочее
    дерево помечается `+dirty`, вне git-чекаута — `unknown`, **сборка при
    этом не падает**;
  - `AppVersion` (`:app`, plain Kotlin без Android-зависимостей) — версия,
    номер сборки, тип сборки и коммит + пользовательские подписи
    («0.1.0 (1)», «f45587a», «f45587a (незакоммиченные изменения)»,
    «отладочная»/«выпускная»);
  - экран «Настройки» — новая секция «О приложении» внизу: «Версия: 0.1.0 (1)»
    и «Сборка: f45587a, отладочная»;
  - экран «Диагностика» — строка «Приложение: 0.1.0 (1), сборка …», и
    **копируемый отчёт** начинается со строк «Версия: …, сборка: …» — отчёт
    разработчику теперь можно привязать к коммиту.
- Тесты: `AppVersionTest` (8 JVM-тестов: форматирование, «грязное» дерево,
  неизвестный коммит), `DiagnosticsViewModelTest` (+2), instrumented
  `SettingsScreenTest.appVersion_isShown`, E2E-флоу
  `.maestro/60_app_version.yaml` — PASS на эмуляторе arm64.

## [M17] Narrowing в режиме редактирования (S-017) — реализовано

### Fixed

- **`:app`/`:core:io`: T-105 — SAF-запись не оставляет дубликат файла** (S-005
  FR-13/FR-14, S-017 AC-5/AC-10). `SafExternalFile.write()` больше не верит
  `renameDocument` на слово: после переименования имя документа проверяется
  через cursor по детям родителя (`decideAtomicReplace` в `:core:io`:
  `REPLACED` только при точном совпадении имени). Если провайдер (DocumentsUI)
  создал `demo (1).org` вместо замены, дубликат удаляется (исходный документ
  никогда не удаляется), правка пишется напрямую в оригинал, а UI получает
  `usedFallback = true` → «Сохранено (провайдер без атомарной замены)».
  +6 JVM-тестов `AtomicReplaceDecisionTest` (io 225).
- **`:app`/`:core:editor`: T-103 — окно сужения и правка** (S-017 FR-4/FR-5,
  FR-8). Добавление строки внутри сужённого диапазона больше не обрезает ввод:
  `EditorBuffer.replaceWindowEdit` возвращает новое окно вместе с буфером, и
  `EditorViewModel` обновляет его после каждой правки (`replaceWindow` остался
  тонкой обёрткой). Окно из сессии проверяется по содержимому (первая строка —
  заголовок с `focus.title`); устаревший диапазон даёт весь файл с пояснением.
  Undo/redo хранит окно вместе со снимком, поэтому отмена возвращает корректный
  диапазон.

### Added

- **`:app`: сужённый режим редактора** (T-103, S-017 FR-3…FR-8/FR-11) —
  `EditorViewModel` берёт диапазон из общепроцессного `NarrowingSession`
  (инклюзивный `focusRange` → полуинтервал `EditorWindow`), показывает в поле
  только поддерево (`windowText`) и пишет правки через `replaceWindow`, поэтому
  байты вне диапазона не меняются. Undo/redo, dirty и `save()` по-прежнему
  работают по **всему файлу**. Баннер «Сужено: <заголовок>» + «Показать весь
  файл» (сбрасывает фокус, фильтр не трогает — OQ-031); вне границ буфера
  редактор открывается на весь файл с пояснением; внешняя перезагрузка
  (KEEP_THEIRS) снимает окно. Событие `ui.editor.narrow_widen`.
- **`:core:editor`: `EditorWindow` + `replaceWindow`/`windowText`** (T-102,
  S-017 FR-4/FR-5) — правка диапазона строк: текст диапазона в редакторном виде
  и запись обратно с сохранением **всех байтов вне диапазона** (BOM, переводы
  строк нетронутых строк, финальный перевод). Внутри диапазона переводы строк
  приводятся к стилю документа. Покрыто побайтовыми JVM-тестами на фикстурах
  `crlf.org`, `no-final-newline.org`, `unicode.org`, `large.org`.
- **`:app`: `NarrowingSession`** (T-101, S-017 FR-1) — общепроцессное per-path
  хранилище состояния сужения (`FileNarrowing`: фильтр + якорь фокуса +
  разрешённый диапазон строк) в `AppContainer`, `StateFlow`-наблюдаемость,
  операции `setFilter`/`setFocus`/`clearFocus`/`clear`. Только в памяти
  процесса (OQ-017), один экземпляр на процесс.

### Proposed

- **Спека S-017** (`implemented`) — «narrow работает и в режиме редактирования»:
  после сужения в outline кнопка «Редактировать» открывает редактор **сужённым
  на поддерево** (как `org-narrow-to-subtree` в Emacs): правится только поддерево,
  остальной файл сохраняется байт-в-байт; баннер «Сужено: <заголовок>» и действие
  «Показать весь файл» возвращают обзор.
- Решения пользователя: (1) в редакторе сужается именно поддерево;
  (2) переносится **только фокус** — фильтр (TODO/тег/приоритет/текст) остаётся
  понятием дерева; (3) сужение **живёт в сессии** — переживает переходы
  outline↔editor и повторную загрузку документа, сбрасывается по «Показать весь
  файл» или если сфокусированный заголовок больше не находится.
- Требует amend S-012 (FR-6 — якорь фокуса вместо `focusStartLine`; FR-10 —
  пере-разрешение якоря вместо сброса при перезагрузке) и **не** требует новых
  модулей, зависимостей или ADR: правило выбора движка по ADR-0017 §4 —
  Rust/нативно, Emacs не участвует.
- Задачи: T-100…T-105 (BACKLOG). Открытые вопросы решены: OQ-030 (свой UI
  сужения в редакторе — не в v1), OQ-031 (фильтр при widen — не трогать).

### Changed

- **T-100 (`:core:parser`):** фокус outline теперь устойчивый якорь
  `OutlineFocus(title, level, startLine)` вместо `focusStartLine: Int?`;
  `resolveFocus(roots, focus)` пере-разрешает его по дереву (точная строка →
  ближайший заголовок с тем же заголовком/уровнем → сброс), `OutlineNarrowing.narrow()`
  сам разрешает якорь. Поведение outline для пользователя не изменилось (паритет
  S-012); `:app` (`OutlineViewModel`, `OutlineScreen`) переведён на новый API.
- Тесты: `OutlineNarrowingTest` — кейсы разрешения якоря и паритета `narrow()`;
  `OutlineViewModelTest` — новый API.
- **T-101 (`:app`):** `OutlineViewModel` читает сужение из `NarrowingSession` и
  пишет в неё; `load()` больше **не обнуляет** сужение, а пере-разрешает якорь
  (`resolveFocus`) и обновляет диапазон, неразрешимый якорь сбрасывает фокус
  (фильтр сохраняется) с пояснением «фокус не найден» в outline. Авто-фокус из
  `initialStartLine` применяется, если фокус для файла ещё не задан. Сужение
  переживает переходы экранов (в т.ч. после refile/properties) и пересоздание
  ViewModel; «Показать весь файл» по-прежнему сбрасывает и фильтр, и фокус.
- Тесты: `NarrowingSessionTest` (per-path изоляция, set/clear/clearFocus),
  `OutlineViewModelTest` — переживание перезагрузки/пересоздания VM,
  пере-разрешение якоря, потеря фокуса, widen сохраняет фильтр.

### Documentation

- **S-017** (`implemented`) — narrowing в режиме редактирования; файлы задач
  T-100…T-105; обновлены `docs/STATE.md`, `docs/BACKLOG.md`,
  `docs/OPEN-QUESTIONS.md` (OQ-030/OQ-031 решены), `docs/06-data-model.md`,
  `docs/10-ui-flows.md`, `docs/14-roadmap.md`,
  `docs/specs/S-012-narrowing-and-subtree-focus.md` (раздел «Amendments» —
  FR-6/FR-8/FR-10 применены).

### Verification

- `./scripts/check.sh` — **SUCCESS**: 1070 JVM-тестов (io 225, parser 170,
  editor 120, emacs 99, logging 26, app 215 × 2 варианта сборки), 0 failures;
  Rust — 14 cargo-тестов; lint — 0 errors; `assembleDebug` — OK.
- **E2E на эмуляторе arm64 (API 35), новый флоу `50_narrow_edit.yaml`
  (narrow → edit → save):** PASS. Раннер дополнительно проверяет через adb,
  что правка попала в **исходный** `demo.org`, а дубликата `demo (1).org` нет.

## [M16] Удалён Kotlin-парсер: Rust-ядро — единственный источник модели (T-098) — сделано

### Removed

- `:core:parser`: `OrgParser`, `HeadlineParser`, `HeadlineSpec`, `PlanningParser`,
  `PropertyParser`, `BlockParsers` (`DrawerParser`/`SrcBlockParser`),
  `OrgLineClassifier`, `OrgLineType`, `FastPath` и их тесты. Отката на
  Kotlin больше нет (ADR-0017).
- `:app`: `FastPathHeadroomTest` и `FastPathHeadroomInstrumentedTest` (быстрый
  путь Kotlin больше не существует).

### Changed

- **Деградация без падения (NFR-14):** если `liborg_parser` недоступна,
  `OrgDocumentReader` использует `UnavailableOrgParserEngine` и бросает понятное
  `ParserUnavailableException` вместо `UnsatisfiedLinkError`; outline показывает
  строку `parser_unavailable`, журнал пишет `error.parser.native`.
- **Оракул семантики** — те же golden-снапшоты `.snap`: их воспроизводит
  cargo-тест и JVM-тест (`RustParserEngineTest` вместо паритета Rust↔Kotlin).
- `IncrementalReparseTest` проверяет инвариант `reparse == parse` через
  `RustOrgParserEngine.reparse` (`NativeOrgParser.parseToBlob` → `reparseToBlob`).
- `@Preview` outline собирает документ вручную — превью не зависят от нативного
  кода.
- JVM-тесты `:core:parser`, `:core:editor` и `:app` собирают host-библиотеку
  задачей `:core:parser:prepareRustParserHost` (`cargo build --release`); без
  cargo тесты честно пропускаются через `assumeTrue`. `scripts/check.sh` собирает
  host-библиотеку и пишет о пропуске явно.

### Fixed

- **Rust incremental reparse (порт из Kotlin):** граница окна теперь ищется по
  следующему **level-1** заголовку, а не по любому корню. Иначе level-2
  заголовок, бывший корнем старого документа, оставался корнем и после правки —
  нарушался инвариант `reparse == parse`. Добавлена регрессия в
  `rust/org-parser/tests/reparse_invariant.rs`.

## [M16] Сборка только под arm64-v8a (T-099) — сделано

### Changed

- **Один ABI вместо двух:** `:app` собирает только `arm64-v8a`
  (`emacsDistAbis`, `rustParserAbis`, ABI-splits). x86_64 удалён — решение
  владельца продукта (2026-11-11): современные телефоны и рабочий эмулятор
  проекта — arm64. Устройства x86_64/32-битные ARM не поддерживаются.
- `scripts/build-rust.sh` и `scripts/emacs-dist.py` по умолчанию собирают только
  `arm64-v8a`; другие ABI доступны только явным `--abi`.
- `app/emacs-dist/packages.tsv`: строки x86_64 оставлены как история пинов
  (sha256), но не используются при сборке.
- Закрыт **OQ-028** («покрытие ABI нативной библиотеки парсера»): в релизе нет
  устройств без `liborg_parser.so`. Поправки в ADR-0012 (Amendments §5) и
  ADR-0017.

## [M16] Решения по разбору и Emacs-sidecar (ADR-0017, S-016) — решение; код T-098 выше

### Decision

- **Rust-ядро — единственный парсер Org.** Kotlin-парсер (`:core:parser`: `OrgParser`,
  `HeadlineParser`, `PlanningParser`, `PropertyParser`, `DrawerParser`,
  `SrcBlockParser`, `FastPath`) удаляется; Rust (`rust/org-parser`) остаётся
  единственным источником модели `OrgDocument`. Отката на Kotlin-парсер больше
  нет ⇒ NFR-14 в новой редакции: приложение не падает и не теряет данные, но
  функции, построенные на модели, при недоступности `liborg_parser.so`
  отключаются с явным сообщением (`error.parser.native`).
- **Emacs остаётся в APK** (вопрос OQ-025 закрыт): Rust-ядро — модель приложения
  v1 + tree-sitter, а не Emacs-семантика; не покрыты произвольные `org-query`,
  `org-capture` с target'ами, refile по правилам Emacs, export, пользовательские
  `#+TODO:`/`#+SEQ_TODO`. Измеренная цена решения: Emacs — 35.2 МБ из 42.5 МБ
  debug-APK (arm64) (13.8 МБ `.so` + 22.0 МБ `emacs-31.1-3-data.zip`); release-APK
  arm64 — 37.8 МБ.
- **Правило выбора движка** (ADR-0017 §4) обязательно для каждой новой Org-фичи:
  Rust/нативно — если семантика описана в модели v1 и операция обязана работать
  без движка; Emacs-sidecar — если нужны правила Emacs или побочные эффекты по
  правилам Emacs.
- **Спека S-016** (`draft`, propose): «хвост» Org-семантики через sidecar —
  read-only (agenda по org-query, `outline/query`) и отдельным этапом write-path
  (capture/refile/export) с протоколом записи и митигацией рисков R1–R10 из T-067.

### Documentation

- **ADR-0017** (accepted) — Rust как единственный парсер, Emacs как «хвост».
- **S-016** (draft/propose) — реализация «хвоста» через Emacs-sidecar.
- Исправлена нумерация открытых вопросов: OQ-021/OQ-022 были заняты (M14:
  прогрессивный разбор, прогрев парсера) — вопросы S-015 перенумерованы:
  OQ-021 → **OQ-024** (формат кэша), OQ-022 → **OQ-025** (снимать ли Emacs из
  APK — решено: остаётся), OQ-023 → **OQ-026** (tokio — нет). Поправлены ссылки в
  S-015 §14, ADR-0016 (§5, §7 + раздел Amendments), T-087/T-088/T-089, STATE.md;
  зарегистрированы новые **OQ-027** (судьба Kotlin-парсера — удаляется),
  **OQ-028** (покрытие ABI нативной библиотеки парсера — открыт),
  **OQ-029** (приемлемый экспорт Emacs — открыт).
- Обновлены `docs/05-architecture.md`, `docs/08-local-org-parser.md`,
  `docs/09-emacs-bridge.md`, `docs/DECISIONS.md`, `docs/STATE.md`, `docs/BACKLOG.md`.

## [M15] Rust-ядро разбора Org (S-015, ADR-0016) — в работе

### Added

- **Rust-ядро парсера** (`rust/org-parser`, этапы 0–5): разбор Org-документа
  переводится на Rust — то самое узкое место, где ART тратил 495–1 957 мс на
  файле из 10 831 строки (T-077). Ядро состоит из двух частей (ADR-0016 §2):
  - **`scanner`** — порт построчных правил v1 из `:core:parser`: источник истины
    для семантики (TODO-ключевые слова, приоритет `[#A]` в обеих позициях, теги
    с Unicode, planning без учёта регистра, `:PROPERTIES:`, непрозрачные
    drawer/src-блоки, незакрытые блоки, BOM/CRLF);
  - **`syntax`** — вендорная грамматика `tree-sitter-org` (MIT): структура и
    база для инкрементального перепарсинга (этап 6), слой `mapping` сверяет
    дерево со сканером и репортит расхождения как диагностику.
  - **Оракул миграции:** Rust-ядро воспроизводит все 7 golden-снапшотов
    Kotlin-парсера **побайтово** (cargo-тест) и ту же модель на всех 11
    фикстурах (`RustParserParityTest`). Расхождение = дефект.
- **Мост Kotlin↔Rust**: интерфейс описан в UniFFI (`api.rs`), транспорт — JNI
  (`jni.rs`): один вызов → один bincode-блоб плоского документа
  (fixed-width LE, формат закреплён тестом). Kotlin-биндинги UniFFI (JNA) на
  Android не используются — ADR-0016 §4. Kotlin-сторона: `NativeOrgParser`,
  `FlatDocumentCodec`, `OrgParserEngine` (rust/kotlin) и
  `OrgDocumentReader.engine` — **Rust когда библиотека загрузилась и отвечает,
  иначе автоматический откат на Kotlin-парсер** (NFR-14, проба при старте).
- **Сборка и упаковка**: `scripts/build-rust.sh` (host + NDK: arm64-v8a,
  x86_64, ~531/570 КБ на ABI), Gradle-задача `prepareRustParser` кладёт
  `liborg_parser.so` в APK (`-PskipRustParser=true` — собрать без Rust).
  APK: 44.00 → 44.42 MB (arm64), 44.25 → 44.69 MB (x86_64).
- **Прогрев и диагностика**: `ParserWarmUp` греет активный движок и
  Kotlin-запасной; в журнал пишутся `lifecycle.parser.engine`
  (engine=kotlin|rust) и `error.parser.native`.
- **Кэш разбора (в ядре)**: `cache.rs` — bincode-кэш с версией формата и
  хэшем содержимого; подключение в приложении — этап 6 (T-087).
- **Инкрементальный разбор + кэш в приложении** (T-087): `reparse.rs` — порт
  level-1-окна из `OrgParser.reparse`, инвариант `reparse == parse` (все
  фикстуры + случайные правки); JNI `nativeReparse`. Кэш
  `nativeParseCached` + `RustParseCache` подключён в
  `MirrorOutlineDocumentRepository` (`cacheDir/parser-cache`, ключ — SHA-256
  содержимого).
- **Синтаксические факты** (T-084/T-085): таблицы, списки и экспортные ключевые
  слова из CST — отдельным API `nativeSyntaxFacts`/UniFFI `syntax_facts`, без
  утяжеления горячего пути; фикстура `tables-and-lists.org`.
- **Роль Emacs-sidecar закрыта нативно** (T-088): agenda/outline/поиск/индекс
  парсят через Rust-движок; синк/конфликты — существующая стратегия `:core:io`;
  sidecar остаётся опциональным (ADR-0005), удаление — OQ-022.
- **`scripts/check.sh`** теперь первым шагом запускает `cargo test`
  (пропуск без cargo — не провал).

### Тесты

- Rust: 13 (golden-паритет 2, wire 4, reparse-инвариант 3, facts 3, сканер 1).
- JVM: parser 224 (+кэш/reparse/facts паритет), app unit 188 — 0 failures.
- Замеры на эмуляторе (T-089): разбор `home.org` 28–31 → **7–8 мс** тёплый
  (×3.5–4.4), кэш 8 → 5 мс, `engine=rust` в журнале; откат на Kotlin при
  недоступной библиотеке проверен живьём.

### Fixed

- **Загрузка нативной библиотеки на Android:** C++-сканер грамматики линковался
  с динамическим `libc++_shared.so`, которого нет в APK — `dlopen` падал.
  Теперь на Android C++-рантайм линкуется статически (`c++_static` + `c++abi`),
  `liborg_parser.so` самодостаточен (~1.2 МБ на ABI).

## [M14] Производительность: «не тормозить» — цель продукта (ADR-0014) — в работе

### Added

- **Быстрый путь разбора** (T-078, [S-014](docs/specs/S-014-fast-outline-open.md)):
  парсер больше не зовёт все парсеры на каждой строке. Строка классифицируется по
  **первому непробельному символу**, и зовётся только тот парсер, который может
  сработать: `*` → заголовок, `#+` → src-блок, `:` → drawer, `SCHEDULED:`/`DEADLINE:`/
  `CLOSED:` → planning, иначе — обычный текст **без единого вызова парсера**. Тот же
  дешёвый отбор применён к проверкам закрытия блоков (`isClose`) в режимах
  SRC/DRAWER/PROPERTIES.
  - Сравнение planning-ключей — ручное и **регистронезависимое**: `scheduled:` — такая же
    валидная planning-строка, как и до ускорения (ADR-0015, риск «сломать разбор»).
  - Набор «пробельных» символов совпадает с `\s` регулярных выражений; BOM в начале
    строки по-прежнему пропускается.
  - **Инвариант «быстрый путь == полный путь»** (S-014 AC-1): документ разбирается
    дважды — быстрым путём и «полным» (как до T-078) — и результаты обязаны совпасть.
    Проверено на 11 фикстурах, на 2 000 fuzz-документах и на реальном файле
    `home.org` (10 831 строка). **Снапшоты разбора не изменились.**
  - Замеры «до/после» на **одном** эмуляторе (arm64-v8a, API 35; «до» — APK из
    коммита до T-078): разбор `home.org` **67 → 27 мс** тёплый и **100 → 55 мс**
    холодный (×2); открытие файла в приложении (`perf.outline.load`) **124–132 →
    71–78 мс**. E2E-флоу на эмуляторе: 5/5 PASS.
- **Прогрев парсера в фоне** (T-079): при старте приложения в фоне разбирается
  маленький **синтетический** документ (`ParserWarmUp`) — загрузка классов парсера и
  прогрев ART происходят до того, как пользователь откроет свой файл. Работа идёт вне
  main thread и вне пути UI, пользовательских данных не касается; длительность
  пишется в журнал диагностики как `perf.parser.warmup` (13–20 мс, виден на экране
  «Диагностика»).
- **Спека S-014 принята** ([docs/specs/S-014-fast-outline-open.md](docs/specs/S-014-fast-outline-open.md),
  `accepted` → `implemented`) + решение [ADR-0015](docs/adr/0015-fast-org-parse.md): ускорение открытия
  файла — узкого места, найденного замерами T-077.
  Разбор кода показал причину: на каждую строку парсер запускает ≈ 4 регулярки
  (`SrcBlockParser.parseOpen`, `DrawerParser.openName`, `DrawerParser.isClose`,
  `PlanningParser.parse`), почти все — впустую (~40 000 regex-вызовов на файл в
  10 831 строку). **Проба headroom на ART** (`FastPathHeadroomInstrumentedTest`):
  эти «слепые» вызовы — **75–80% времени разбора** (153–157 мс из 166–228 мс); с
  дешёвой диспетчеризацией по первому символу — 30–39 мс, то есть **×3–5**. Вторая
  составляющая холодного разбора (495–1 957 мс против 166–228 мс тёплого) — class
  loading и прогрев ART. Варианты: **A** — быстрый путь по первому символу строки +
  ленивые позиции; **F** — прогрев парсера в фоне при старте; **B** — кэш разбора в
  зеркале с инвалидацией по fingerprint (повторное открытие ≤ 50 мс); **D** —
  прогрессивный разбор, если нужен «первый экран». **C** (outline из индекса Room) и
  **E** (предразбор в фоне) отложены: две модели данных и лишняя фоновая нагрузка.
  Рекомендация — A → F → B, при нехватке — D.
- **Решение (ADR-0015):** **в объёме** — A (быстрый путь: отбраковка по первому символу
  строки, регистронезависимые префиксные проверки) и F (прогрев парсера в фоне при
  старте); **отложено с критериями пересмотра** — B (кэш разбора) и D (прогрессивный
  разбор); **отклонено** — C (outline из Room), E (предразбор в фоне), ленивые позиции.
  Важно: planning-ключи распознаются **без учёта регистра**, поэтому отбор по «первой
  букве A–Z» недопустим — сравнение префиксов тоже регистронезависимое.
  Задачи: T-078 (быстрый путь), T-079 (прогрев), T-080 (замеры и закрытие).
- **Пробы:** `FastPathHeadroomTest` (JVM) и `FastPathHeadroomInstrumentedTest`
  (эмулятор) — измеряют долю «слепых» regex-вызовов до/после оптимизации; основание
  для оценок в S-014 и готовый инструмент для T-078.
- **OQ-019…OQ-021** ([docs/OPEN-QUESTIONS.md](docs/OPEN-QUESTIONS.md)): формат кэша и
  версии, нужен ли кэш, нужен ли прогрессивный разбор — дефолты выбраны, решения ждут
  ADR-0015.

- **Цель продукта №1** ([docs/00-vision.md](docs/00-vision.md)): «не тормозить» —
  отклик ≤ 100 мс, открытие файла ≤ 300 мс, 60 fps, ни одна операция на main thread
  дольше кадра. Цель ограничивает архитектурные решения и проверяется автоматически.
- **Требования NFR-08…NFR-13** ([docs/04-requirements.md](docs/04-requirements.md)):
  бюджеты отзывчивости, измерение каждой горячей операции (`perf.*`), автоматические
  gates (JVM-проба на реальном `.org`-файле + E2E-флоу на эмуляторе). Функция считается
  готовой, только если её горячие пути измерены и укладываются в бюджет.
- **ADR-0014** «Производительность как цель проекта — бюджеты, замеры, gates»: бюджеты
  → требования; эталон — реальное устройство (эмулятор занижает скорость в десятки
  раз и показывает «где», а не «сколько»); регрессия производительности блокирует
  коммит так же, как красный тест.
- **План M14** ([docs/14-roadmap.md](docs/14-roadmap.md)): узкое место зафиксировано
  (разбор на ART — 495–1 957 мс на эмуляторе против 12–31 мс на JVM); кандидаты —
  ленивый/фоновый разбор, кэш разбора в зеркале, предразбор при синке; требуется спека
  S-014 → задачи T-078….
- **OQ-018** ([docs/OPEN-QUESTIONS.md](docs/OPEN-QUESTIONS.md)): реалистичный бюджет
  открытия файла и как ускорить разбор; дефолт — не ухудшать бюджет молча, нужны
  замеры на реальном устройстве.

## [M13] Диагностика: журнал событий и счётчики производительности (S-013) — завершён

### Added

- T-072: новый чистый JVM-модуль `:core:logging` — `LogRecord` (событие/тайминг/счётчик),
  `EventKind`/`TimingOutcome`, `LogSink`, `PerformanceCounters` (count/total/min/max/average),
  `EventLog` (фасад: `event`/`counter`/`measure`/`measureSuspend`, кольцо последних 500
  записей, потокобезопасен), `LogFormatter` (одна строка на запись). Замер всегда пишет
  запись (при ошибке — `outcome=failure`), ошибки sink'ов гасятся, `CancellationException`
  пробрасывается. +26 JVM-тестов (`:core:logging`).
- T-073: Android-обвязка — `AppLog` (process-wide реестр журнала), `LogcatSink`
  (теги `AndromacsEvent`/`AndromacsPerf`/`AndromacsCount`; операция ≥ 500 мс — warning),
  `FileLogSink` (`getExternalFilesDir(null)/diagnostics.log`, ротация по 512 КБ, запись в
  фоне — UI-поток не ждёт диск), установка журнала в `AndromacsApplication`; экран
  «Настройки → Диагностика» (`DiagnosticsViewModel` + `DiagnosticsScreen`): агрегаты по
  суммарному времени, последние события, «Скопировать отчёт», «Очистить», путь к файлу.
  +13 unit-тестов `:app`.
- T-074: инструментация приложения — переходы `nav.*` (один record на смену экрана),
  нажатия `ui.*` (все экраны), тайминги `perf.*` (14 операций: `folder.scan`,
  `folder.sync`, `mirror.sync`, `index.pass`, `outline.load`, `outline.query`,
  `editor.load`, `editor.save`, `capture.save`, `capture.template.save`, `refile.move`,
  `properties.save`, `search.query`, `agenda.query`), `lifecycle.app.*` и `error.*`.
  В журнал попадают только технические атрибуты (путь в зеркале, строка, тег, режим) —
  без содержимого заметок. +5 unit-тестов `:app`.
- T-075: закрытие M13 — регресс `./scripts/check.sh` SUCCESS (Android SDK 36), тесты
  **996** (io 219, parser 196, editor 92, emacs 99, logging 26, app 364), 0 failures,
  `lint` и `assembleDebug` — SUCCESS; S-013 → implemented; ADR-0013, `docs/11-performance.md`
  (раздел «Диагностика»), `docs/05-architecture.md` (модуль `:core:logging`), DECISIONS,
  STATE/BACKLOG.
- T-076: E2E на эмуляторе через **Maestro** (подход соседнего проекта `zaluka`: ассерты
  по accessibility-дереву, без распознавания скриншотов) — `.maestro/00_setup_folder.yaml`
  (выбор папки через системный SAF-пикер), `10_diagnostics.yaml` (экран «Диагностика»:
  агрегаты `perf.*`, события `nav.*`/`ui.*`, копирование отчёта, очистка),
  `20_navigation.yaml` (переходы как `nav.*`), `30_outline.yaml` (открытие файла и замер
  `perf.outline.load`); раннер `.maestro/run.sh` (сборка → эмулятор → фикстуры → APK →
  `pm clear` → флоу → артефакты → остановка эмулятора). Все 4 флоу — PASS на эмуляторе
  arm64-v8a (API 35); раздел «E2E на эмуляторе (Maestro)» в docs/13-testing-strategy.md.
- T-077: проба производительности на **реальном** пользовательском `.org`-файле
  (`home.org`: 412 KiB, 10 831 строка, 1 005 заголовков, уровни 1–7) — JVM-проба
  `HomeOrgPerfTest` (чтение, SHA-256, разбор, классификация строк, outline
  flatten/collapse/narrow, инкрементальный переразбор, буфер редактора — 11 замеров
  через тот же `EventLog`, что и приложение) и E2E-флоу `40_perf_home_org.yaml`.
  Дробление `perf.outline.load` на `perf.outline.read` и `perf.outline.parse` плюс
  тайминги folding/сужения — теперь видно, что тормозит. Вывод: на эмуляторе узкое
  место — разбор (495–1 957 мс против 12–31 мс на JVM), чтение 9–13 мс, представление
  дерева 0–3 мс. Персональный файл в git не попадает, пробы сами пропускаются без
  него.

### Fixed

- `fix(test)`: androidTest-исходники перестали компилироваться с Compose UI test 1.10 —
  `assertDoesNotExist` заменён на `assertIsNotDisplayed`, в вызовы `OutlineScreen` добавлен
  `onBack = {}` (иначе `assembleDebugAndroidTest` падал).
- `fix(diagnostics)`: экран «Диагностика» обновляет список после «Скопировать отчёт» —
  записанное событие было видно только после ручного «Обновить».

## [M12] Narrowing и фокус на поддереве в outline (S-012) — завершён

### Added

- T-069: чистая модель narrowing/фокуса в `:core:parser` — `OutlineFilter`
  (TODO-ключевые слова, теги, приоритет, текст; AND между группами критериев,
  OR внутри группы; TODO/теги/приоритет — точно, текст — регистронезависимо) и
  `OutlineNarrowing` (`filter` + `focusStartLine`) с чистой функцией `narrow(roots)`:
  фокус оставляет поддерево заголовка, фильтр оставляет совпавшие заголовки и их
  предков (`org-sparse-tree`) и скрывает несовпавшие ветки; порядок и вложенность
  сохраняются, дерево не мутируется. +20 JVM-тестов (`:core:parser` 176 → 196).
- T-070: UI-сужение outline (S-012): `OutlineViewModel.narrowing` с операциями
  `setFilter`/`focusTo`/`toggleFocus`/`focusToStartLine`/`clearNarrowing`,
  сброс при перезагрузке и авто-фокус по `initialStartLine` (строка не-заголовка
  фокуса не включает); на экране — пункт «Сузить…» с диалогом (чипы TODO-слов и
  тегов из документа, приоритет A/B/C, текст), баннер активного сужения с
  «Показать весь файл», «Фокус на поддереве» в контекстном меню строки,
  «Ничего не найдено» + «Сбросить»; сужение применяется до folding, ключи строк
  остаются `startLine`. Тесты `:app`: 9 новых unit-кейсов ViewModel.
- T-071: закрытие M12 — регресс `./scripts/check.sh` SUCCESS (Android SDK 36),
  тесты **934** (io 219, parser 196, editor 92, emacs 99, app 328), 0 failures,
  `lint` и `assembleDebug` — SUCCESS; S-012 → implemented; OQ-017 (персистентность
  сужения — дефолт «в памяти», как folding).

## [M11] Семантические методы движка (S-011) — завершён

### Added

- S-011 accepted → **implemented** (уточнения в §12: query — org MATCH, источник —
  обход зеркала, DEADLINE > SCHEDULED, лимиты); OQ-016 закрыт; задачи
  T-062…T-068.
- T-062: `agenda/build` в `andromacs-bridge.el` — обход зеркала (корень по
  `state.tsv`), `org-map-entries` по MATCH, пустой query = активные TODO
  (TODO/NEXT/WAITING, кроме DONE); entries `{path,startLine,title,date,todo}`,
  ISO-даты, DEADLINE важнее SCHEDULED (в т.ч. разные строки planning-блока),
  хвостовой `[#A]` срезается, UTF-8 пути/заголовки.
- T-062: self-test моста `emacs/tests/andromacs-bridge-self-test.el` (36 проверок:
  golden fixtures, кириллица, лимиты, traversal/absolute/missing/unknown/битый
  JSON) + раннер `scripts/emacs-bridge-selftest.sh` (adb/run-as, реальный
  `libemacs.so`).
- T-063: таймаут agenda 1 s → **3 s** (`EmacsClientConfig.agendaTimeout`);
  лимит 2000 entries и 60 000 байт на ответ; аддитивное поле `truncated` в
  `AgendaBuildResult`/`OutlineQueryResult`, пометка в agenda UI.
- T-064: `file/index` (org-индекс в памяти, `{indexed,elapsedMs}`) и
  `file/changed` (`{ok}`) — `MirrorToEngineSync` больше не получает `-32601`;
  `EmacsMirrorIndexer` возвращает outcome, `AppContainer` логирует
  `mirror reconciled (sync|save): file/index=N file/changed=M`; `status`
  отдаёт `indexedFiles`.
- T-065/T-066: `outline/query` (items `{startLine,level,title}`, MATCH, индекс с
  проверкой mtime) + UI: пункт «Emacs-запрос…» в меню outline, диалог с
  результатами и переходом к строке, сообщения (недоступен/ошибка/пусто/
  усечение). Документ остаётся нативным (ADR-0005).
- T-067: spike write-path (`capture/run`/`refile/run`) — анализ рисков R1–R10
  (рассинхрон зеркало↔SAF, отсутствие CAS-полей, неатомарность refile,
  конфликты, петли, крэш) и рекомендация M12 «движок считает — приложение
  пишет» (`capture/render`/`refile/plan`); кода записи нет.

### Fixed

- `fix(emacs)`: мост не обновлялся при апдейте приложения (данные штампуются по
  версии дистрибутива) — `BundledEmacsInstaller` теперь перезаписывает
  `andromacs-bridge.el` из ассета при каждом включении движка.
- `fix(emacs)`: `outline/query`/`file/index` на отсутствующем файле могли
  подвесить batch-сессию (Emacs спрашивал «создать файл?») — теперь `-32602`
  без промпта (найдено self-тестом).

### Notes

- Тесты: **896**, 0 failures (io 219, parser 176, editor 92, emacs 99, app 310);
  `scripts/check.sh` — SUCCESS.
- APK: 43.97 → **44.00 MB** (arm64-v8a), 44.22 → 44.25 MB (x86_64) — +30 KB.
- E2E (эмулятор arm64): «Agenda: Emacs» с записями движка;
  `file/index=3`, `file/changed=1`; outline-запрос `LEVEL=2`;
  fallback «нативная · Emacs не ответил» после kill движка.
- Не проверено: instrumented-тесты UI-диалога, x86_64-запуск; query — org MATCH
  (без произвольного org-agenda-командного языка); пагинация не реализована.

## [M10] Встроенный движок Emacs (S-010, ADR-0012) — завершён

### Added

- ADR-0012 → **accepted** (Amendments: Termux `emacs` 31.1-3, замыкание `.so`,
  `DT_RUNPATH=$ORIGIN`, zip-ассет lisp, ABI-split, GPLv3-пакет); DECISIONS,
  OQ-001 закрыт (внешняя команда остаётся override); спека
  [S-010](docs/specs/S-010-bundled-emacs-engine.md); задачи T-057…T-061.
- T-058: `scripts/emacs-dist.py` — скачивание пиннутых Termux-пакетов в
  `~/.gradle/caches/emacs-dist/`, проверка sha256/size, разбор `.deb`,
  ELF `DT_NEEDED`-замыкание, нормализация имён в `lib*.so`, перезапись
  `DT_RUNPATH` → `$ORIGIN` и `DT_NEEDED`, `jniLibs/<abi>/libemacs.so` +
  19 библиотек, `assets/emacs/emacs-31.1-3-data.zip` (lisp + `etc/{DOC,themes,
  charsets,schema}`, без `.el.gz` при наличии `.elc` и без GUI-ассетов),
  идемпотентность (`up to date`), `--offline`/`--force`.
- T-058: `app/emacs-dist/packages.tsv` (20 пакетов × 2 ABI, URL/версия/sha256/
  size), `MANIFEST.md` (провенанс, NOTICE, offer of source),
  `COPYING-GPL-3.0.txt`. В репозитории нет чужих бинарников.
- T-058: Gradle — `prepareEmacsDist`, `srcDir` для jniLibs/assets, ABI-splits
  `arm64-v8a`+`x86_64`, `jniLibs.useLegacyPackaging = true` (нужно для exec из
  `nativeLibraryDir`), `noCompress += "zip"`, `buildConfigField`
  `EMACS_DIST_VERSION`/`EMACS_DIST_BUNDLED`, `-PskipEmacsDist`/`-PemacsDistOffline`,
  `emacsDist` в Version Catalog.
- T-059: `:core:emacs` — `BundledEmacs`/`BundledEmacsInstall`/`BundledEmacsStatus`
  (резолв `nativeLibraryDir/libemacs.so` + `filesDir/emacs/<version>`, argv
  `-Q --batch -l <bridge>`, env `EMACSLOADPATH`/`EMACSDATA`),
  `EmacsEngineConfig.bundled`, ветка встроенного запуска в `EmacsEngineFactory`
  (пустая команда → встроенный, валидная → внешний, невалидная явная → Noop),
  `EMACSLOADPATH`/`EMACSDATA` в whitelist `ProcessSpecBuilder`.
- T-059: `:app` — `BundledEmacsInstaller` (zip → `filesDir/emacs/<version>` со
  штампом версии, zip-slip-защита, IO + `Mutex`), wiring в `AppContainer`
  (распаковка при включении, `hello` с `DEFAULT_TIMEOUT`, логи `AndromacsEmacs`),
  настройки: строка режима «встроенный Emacs 31.1-3 / внешняя команда»,
  сохранение с пустым полем, честное сообщение для сборки без движка, подсказка.
- T-060: `app/src/main/assets/emacs/andromacs-bridge.el` (GPL-3.0-or-later) —
  NDJSON JSON-RPC 2.0: `hello`, `status`, `cancel`, `shutdown`; `-32601` на
  остальные методы, `-32700` на битый JSON, `-32603` на внутреннюю ошибку;
  stdin через `(read-string "")`, вывод через `send-string-to-terminal`
  (flush), stderr — только диагностика.
- T-061: E2E на эмуляторе arm64 (API 35): включение флага, распаковка (1.2 с
  впервые, 1–12 мс далее), процесс `libemacs.so` под uid приложения, logcat
  `emacs engine ready: GNU Emacs 31.1 / andromacs-bridge 1 (protocol 1)`,
  настройки «Режим: встроенный Emacs 31.1-3», «Emacs-движок: доступен».

### Fixed

- `fix(emacs)`: `ProcessBuilder.Redirect.DISCARD` отсутствует в Android
  (`NoSuchFieldError` → падение приложения при включении движка). `JvmProcessLauncher`
  теперь дренирует stderr в daemon-поток (`LaunchedEmacsProcess.stderrTail`), а
  `EmacsEngineFactory` ловит `Throwable` (кроме `VirtualMachineError`).
- `fix(emacs)`: `EmacsEngineClient` отправлял `JsonRpcCodec.encodeNdjson` (с `\n`)
  в `StdioEmacsTransport`, который сам добавляет LF → `IllegalArgumentException`,
  реальный процесс был недостижим. Теперь `encodeRequest` + регресс-тест.
- `fix(settings)`: один `hello` на инстанс движка; версии не перетираются при
  повторной эмиссии того же движка; availability заменённого движка игнорируется;
  валидация команды — только для включённого движка.
- `fix(test)`: `CaptureViewModelTest` (JUnit-порядок аргументов, `inner class`) и
  `ManifestSmokeTest` (нет INTERNET/dangerous; нормальные разрешения WorkManager
  зафиксированы) — `:app` unit-тесты впервые компилируются и проходят.
- `fix(ui)`: lint-ошибки `LocalContextGetResourceValueCall` в `OutlineScreen`
  (строки вынесены в композицию) — `./gradlew lint` и `check.sh` зелёные.

### Notes

- Размер: debug-APK **14.3 MB → 43.97 MB** (arm64-v8a), 44.22 MB (x86_64);
  `assets/emacs/emacs-31.1-3-data.zip` ≈22.5 MB, jniLibs ≈13.5 MB на ABI,
  распакованные данные ≈85 MB.
- Тесты: **885** (io 219, parser 176, editor 92, emacs 96, app 302), 0 failures;
  `scripts/check.sh` — SUCCESS (test + lint + assembleDebug).
- Непроверено: запуск x86_64-бинарника (нет x86_64-эмулятора), юридический разбор
  GPLv3 до публичного релиза, instrumented-тесты и ручной прогон экранов с
  включённым движком (мост пока отвечает `-32601` на методы кроме hello/status —
  приложение использует нативный путь).

## [M9] Advanced Org features (завершён; Android/UI не проверены — нет SDK)

### Added

- S-009 (accepted): refile, properties editor, clocking, links, capture-шаблоны,
  фильтры agenda/custom query; движок опционален (ADR-0005), без сети (ADR-0010).
- Задачи T-050…T-056 (docs/tasks + BACKLOG); открытые вопросы OQ-013/OQ-014.
- T-050: `RefileEngine` (`:core:editor`) — перенос поддерева между файлами/same-file,
  сдвиг уровней на `target.level + 1` (корень → 1), CRLF/BOM/final-newline, пустые
  строки без дублей; отказы self/descendant/invalid.
- T-050: `SavePipeline.preflight` + `RefileCommit` (`:core:io`) — preflight обоих
  файлов (конфликт → ничего не записано), запись source→target, rollback source при
  ошибке target.
- T-050: `MirrorRefileRepository`, `SafSavePipeline.refile` (общий mutex, проверка
  manifest↔зеркало, уведомление движка/индекса), `feature.refile` (выбор файла/
  заголовка/корня, подтверждение/ошибки) и «Перенести…» по долгому тапу в outline.
- T-050: +17 JVM-тестов (`RefileEngineTest` 10 — editor 51, `RefileCommitTest` 7 —
  io 207); `:app` VM/UI-тесты написаны, но не запускались (нет SDK).
- T-051: `PropertiesEditor` (`:core:editor`) — read/set/remove/clear drawer'а
  `:PROPERTIES:`: порядок «заголовок → planning → drawer», канонические строки,
  idempotent set, удаление последнего свойства вместе с drawer'ом, валидация ключей,
  CRLF/BOM/final-newline.
- T-051: `MirrorPropertiesRepository` (снапшот + manifest-проверка, diff, один
  `SafSavePipeline.save`, `MIRROR_STALE`/конфликты как ошибки), `feature.properties`
  (VM/экран ключ-значение, live-валидация), вход «Свойства…» из outline и reload
  outline после сохранения.
- T-051: +16 JVM-тестов (`PropertiesEditorTest`; editor 67); `:app` VM/UI-тесты
  написаны, но не запускались (нет SDK).
- T-052: `ClockEngine` (`:core:editor`) — `CLOCK:`-строки в `:LOGBOOK:` (создание
  после planning/PROPERTIES), один активный clock на файл, закрытие `--HH:MM` в тот же
  день и полным timestamp через полночь, `totalTime` по закрытым интервалам поддерева,
  Org-формат с английскими днями.
- T-052: `MirrorClockRepository` (manifest-проверка, один файл через `SafSavePipeline`,
  инжектируемое время), `OutlineViewModel` (`clockTotals`/`clockFailure`, clockIn/out,
  reload) и меню «Начать/Остановить отсчёт» + строка «Время: …» в outline.
- T-052: +14 JVM-тестов (`ClockEngineTest`; editor 81); `:app` VM/UI-тесты написаны,
  но не запускались (нет SDK).
- T-053: `OrgLinkParser`/`OrgLink` (`:core:parser`) — `[[target][description]]`, схемы,
  позиции, malformed/вложенные скобки как текст.
- T-053: `LinkResolver` (`:core:io`) — относительные file-ссылки с нормализацией
  `.`/`..` только внутри зеркала, отказ absolute/`~`/`\`/выхода за корень, `::NN` →
  0-based, `::*Heading`, internal/bare, `id:` unsupported (OQ-015), external не
  открывается (ADR-0010). `:core:io` зависит от `:core:parser`.
- T-053: кликабельные ссылки в заголовках outline (LinkAnnotation), переход к файлу/строке,
  скролл к заголовку в текущем файле, диалог внешней ссылки с копированием, сообщения для
  `id:`/битых/ненайденных.
- T-053: +21 JVM-тест (`OrgLinkParserTest` 10 — parser 167, `LinkResolverTest` 11 —
  io 218); `:app` VM/UI-тесты написаны, но не запускались (нет SDK).
- T-054: `CaptureTemplate`/`CaptureTemplates` (`:core:editor`) — рендеринг `%t/%T/%U/%?/%%`,
  валидация (target/имя/заголовок/теги), встроенный inbox, fallback заголовка;
  `CaptureFormat.appendEntry`; ручной JSON-кодек шаблонов (толерантный decode).
- T-054: `CapturePipeline(createIfMissing = false)` для custom-шаблонов (ошибка вместо
  создания файла); `CaptureTemplateRepository` + DataStore (`capture_templates`),
  `SafSavePipeline.captureTemplate` (рендер → save pipeline, index/engine notify).
- T-054: чипы шаблонов в capture, менеджер шаблонов (CRUD/валидация) и вход из настроек;
  движковый `capture/run` не используется (нативный путь).
- T-054: +12 JVM-тестов (`CaptureTemplateTest` 11 — editor 92, `CapturePipelineTest` +1 —
  io 219); `:app` VM/DataStore/UI-тесты написаны, но не запускались (нет SDK).
- T-055: `AgendaEntry.tags` + `TagJsonCodec.decode`, `AgendaFilter`/`AgendaFilters`
  (TODO/теги: OR внутри, AND между; пустой = M6; available-списки) в `:core:parser`.
- T-055: `EmacsAgendaSource.loadQuery` — org-query как есть, только `query` в запросе,
  AVAILABLE+freshness-гейт; `AgendaViewModel.runQuery` с сообщениями
  `ENGINE_REQUIRED/UNAVAILABLE/MIRROR_STALE/QUERY_FAILED`, нативный список сохраняется;
  тег-фильтр принудительно нативный (движок не возвращает теги).
- T-055: чипы TODO/тегов, «Сбросить фильтры», поле Org-запроса/«Выполнить»/«Сбросить
  запрос» в agenda.
- T-055: +11 JVM-тестов (`AgendaFilterTest` 9 — parser 176, `EmacsAgendaTest` +2 —
  emacs 86); `:app` VM/UI-тесты написаны, но не запускались (нет SDK).
- T-056: финальный регресс — `check.sh` SUCCESS, **573 JVM-теста** (io 219, parser 176,
  editor 92, emacs 86), 0 failures; `gradlew tasks` конфигурируется без SDK.
- T-056: аудит навигации/DI/документации; `BackHandler` добавлен на Search/Agenda/
  Capture/Settings/Properties/Refile/CaptureTemplates (system back больше не закрывает
  Activity); убран дублирующий KDoc в `AppContainer`.
- T-056: закрытие M9/проекта — S-009 implemented, roadmap M9 ✅ с итоговой таблицей,
  STATE с чеклистом первого SDK-прогона, README обновлён. M10 не декомпозирован
  (проект закрыт по решению пользователя).

### Итог проекта (M0–M9)

- Реализованы: SAF-папка, приватное зеркало, парсер/outline, редактор с сохранением и
  конфликтами, индекс/поиск, agenda, опциональный Emacs-sidecar (протокол, транспорт,
  настройки, `agenda/build`, ревизии), refile, properties, clocking, links,
  capture-шаблоны, фильтры agenda/custom query.
- JVM-часть полностью протестирована (573 теста). Android-часть (`:app`, Compose, SAF,
  Room, WorkManager, реальный Emacs) **не компилировалась и не запускалась** — нет SDK;
  чеклист первого прогона — в [docs/STATE.md](docs/STATE.md).

## [M8] Optional Emacs sidecar integration (завершён; реальный Android/Emacs не проверены — нет SDK)

### Added

- T-045: `StdioEmacsTransport` (`:core:emacs`) — NDJSON over child stdin/stdout:
  send+flush, `readLine` LF/CRLF/empty lines, EOF/IOException → null, idempotent close;
  `cancelActive` no-op (closing stdin would stop the sidecar).
- T-045: `ProcessSpecBuilder` — literal argv list without shell, absolute executable,
  workingDir inside mirror root, absolute path arguments only mirror/whitelist, `~`/NUL
  rejected, environment whitelist.
- T-045: +11 JVM-тестов (`StdioEmacsTransportTest` 5, `ProcessSpecTest` 6; emacs 41).
  Unix-domain socket/Android launcher deferred — T-046; real process not exercised.

- T-046: DataStore-настройки `emacs_engine_enabled` (default `false`) и
  `emacs_engine_command` (default `null`) + `writeEmacsEngineEnabled`/
  `writeEmacsEngineCommand`; `FolderSettings` расширен полями.
- T-046: `EmacsEngineFactory`/`EmacsEngineProvider` (`:core:emacs`) — Noop при
  выключенном флаге, пустой/невалидной команде или ошибке запуска; иначе
  `EmacsEngineClient` + `StdioEmacsTransport`; `reconfigure` меняет движок и глушит
  старый; `ClosingEmacsEngine` закрывает процесс даже при неуспешном `shutdown`.
- T-046: `EmacsProcessLauncher` + `JvmProcessLauncher` — `ProcessBuilder(argv)` без
  shell, рабочая директория = mirror root, env whitelist, stderr `DISCARD`.
- T-046: `:app` wiring — ленивый `AppContainer.emacsEngineProvider`,
  `refreshEmacsEngine()` при старте приложения, `emacsEngines: StateFlow` в
  `MainActivity` (статус Files обновляется при подмене движка).
- T-046: +12 JVM-тестов (`EmacsEngineFactoryTest` 9, `JvmProcessLauncherTest` 3 на
  реальных `/bin/echo`, `/bin/cat`, `/usr/bin/env`; emacs 53). Тест DataStore-флагов
  в `:app` добавлен, но не запускался (нет SDK).

- T-047: `EmacsCommandValidator`/`EmacsCommandValidation` (`:core:emacs`) — команда
  только абсолютным путём; отклоняются `~`, shell-метасимволы, пробелы/аргументы, NUL,
  пустая строка; типизированные причины. Фабрика использует тот же валидатор.
- T-047: `EmacsEngineProvider.restart()` — пересоздание движка для retry.
- T-047: `feature.settings` — экран настроек Emacs-движка (`SettingsViewModel`,
  `SettingsScreen`, `SettingsRoute`): switch, поле пути с live-валидацией, сохранение
  через DataStore + `refreshEmacsEngine()`, availability/версии после `hello`,
  «Перезапустить»/«Остановить», объяснение при выключенном движке.
- T-047: вход из шапки Files (кнопка «Настройки», `files-settings`), Back → Files;
  новые строки ресурсов.
- T-047: +9 JVM-тестов (`EmacsCommandValidationTest` 8, provider restart 1; emacs 62);
  `:app` `SettingsViewModelTest` 7 и instrumented `SettingsScreenTest` 5 добавлены, но
  не запускались (нет SDK).

- T-048: `EmacsAgendaMapper` (`:core:emacs`) — `agenda/build` entries проецируются на
  `HeadlineIndexRow` и общий `AgendaSelector` (DONE-фильтр, даты, секции, сортировка,
  `path + startLine`); небезопасные пути отбрасываются.
- T-048: `EmacsAgendaSource`/`AgendaLoader` — движок только при AVAILABLE, жёсткий
  таймаут 1 с, native fallback при ошибке/таймауте с пометкой; payload только `query`.
- T-048: `AgendaViewModel`/`AgendaUiState` — `source` (`EMACS`/`NATIVE`) и
  `engineError`; строка «Agenda: Emacs/нативная»; `AppContainer.emacsAgendaSource`
  резолвит текущий движок.
- T-048: +12 JVM-тестов (`EmacsAgendaTest`; emacs 74). `:core:emacs` теперь зависит
  от `:core:parser` (внутренняя зависимость).

- T-049: `MirrorToEngineSync` (`:core:emacs`) — manifest-дифф `path → revision`:
  `file/index` для новых путей, `file/changed` для изменённых (без patch/range), без
  содержимого файлов; удаления не передаются (v1); события не накапливаются
  (`EngineUnavailable`), ошибка останавливает проход и резюмируется; `isFresh`.
- T-049: `EmacsAgendaSource` freshness-гейт — stale-зеркало не опрашивает движок,
  нативный agenda + «движок не синхронизирован».
- T-049: `:app` `EmacsMirrorIndexer` + хуки `SafMirrorSyncEngine.onSynced`/
  `SafSavePipeline.onMirrorChanged` (fire-and-forget), `hello`+reconcile при
  включении/рестарте движка.
- T-049: +10 JVM-тестов (`MirrorToEngineSyncTest` 8, agenda stale/fresh 2; emacs 84).

### Fixed

- `fix(files)`: несбалансированная `}` в шапке списка файлов (`FolderSetupScreen.kt`) —
  `:app` не компилировался; найдено при подготовке T-047.

### Notes

- M8 **закрыт** с оговоркой: проверены JVM-часть (протокол, транспорт, argv, фабрика,
  валидация, agenda-маппинг, ревизии) и код `:app`; реальный Android-процесс,
  Compose-экраны и настоящий Emacs-sidecar не проверялись — нет SDK/эмулятора (OQ-001).
- Удаления файлов протокол v1 движку не передаёт; known-карта ревизий живёт в памяти.

## [M7] Emacs bridge contract (завершён; Android/UI/реальный транспорт не проверены — нет SDK)

### Added

- T-041: новый чистый JVM-модуль `:core:emacs` (Kotlin 17, зависимость только `:core:io`;
  внешних зависимостей нет), подключён в `settings.gradle.kts` и `check.sh`.
- T-041: ручной JSON/NDJSON кодек, JSON-RPC 2.0 envelopes, typed calls/params/results
  для 11 методов; ошибки `-32700…-32004`; `MirrorPath` (traversal/absolute/`~`/NUL),
  payload guard 64 KiB/16 KiB и запрет content/body/text/bytes.
- T-041: 13 JVM-тестов (`JsonRpcCodecTest` 7, `ProtocolGuardTest` 6); `check.sh` гоняет
  `:core:emacs:test`.
- T-042: `EmacsEngine` + `EngineAvailability`/`EngineResult`, default timeout 10 s;
  `NoopEmacsEngine` (all `-32004`) и `FakeEmacsEngine` (FIFO success/error/timeout/
  unavailable, delay, shutdown). `kotlinx-coroutines-core` добавлен только в JVM-модуль.
- T-042: +6 JVM-тестов (`EmacsEngineTest`; emacs 19).
- T-043: `EmacsTransport`/`LineTransport`, `EmacsEngineClient` — очередь/busy, timeout,
  id matching, availability/recovery, backoff только idempotent, cancel/shutdown,
  typed result decoders. +11 JVM-тестов (`EmacsEngineClientTest`; emacs 30).
- T-044: `AppContainer.emacsEngine = NoopEmacsEngine`, `:app` зависит от `:core:emacs`;
  статус availability в шапке Files (`emacs-status`), M8 seam/точки; реальный
  транспорт/настройки/agenda-build — M8. App wiring/Compose **не проверялись**.
- M8 decomposition: T-045…T-049 (transport, feature flag, settings, agenda/build,
  mirror revisions) созданы, реализация не начата.

### Notes

- M7 — только контракт; реальный Emacs/транспорт — M8. JVM-часть зелёная:
  `:core:emacs` 30, `:core:io` 200, `:core:parser` 157, `:core:editor` 41.

## [M6] Simple agenda without Emacs (завершён; Android/Compose/Room не проверены — нет SDK)

### Added

- T-037: `AgendaDate`/`AgendaDateParser` (`:core/parser`) — ISO `YYYY-MM-DD`, active
  `<YYYY-MM-DD …>`, inactive `[...]`; weekday/time/repeater игнорируются, невалидные
  даты → `null`; DEADLINE > SCHEDULED, CLOSED не даёт дату.
- T-037: `AgendaEntry` + `AgendaEntryMapper` — title/file/line/todo/due + предикаты
  overdue/today/week с инъекцией `today` и exclusive `weekEnd` (+7 дней).
- T-037: +9 JVM-тестов (`AgendaDateTest`; parser 144). OQ-002/S-007 обновлены.
- T-038: `AgendaSelector`/`AgendaGroups` (`:core/parser`) — TODO != DONE (CANCELLED
  считается активным), группы Overdue/Today/ThisWeek (weekEnd exclusive)/NoDate,
  сортировка dueDate→filePath→startLine.
- T-038: `AgendaRepository`/`RoomAgendaRepository` + `IndexDao.getAgendaCandidates`;
  `AppContainer.agendaRepository`. Room/SQL **не компилировались** (нет SDK).
- T-038: +9 JVM-тестов (`AgendaSelectionTest`; parser 153).
- T-039: `AgendaView` (`:core/parser`) — Today = Overdue+Today, Week = Overdue+Today+
  ThisWeek+NoDate; пустые секции скрыты, counts.
- T-039: `AgendaViewModel` + `AgendaScreen` (FilterChip режимов, секции, строки
  TODO/date/file, empty/error, IndexStatus); entry «Agenda» в Files и `openAtLine`
  навигация. +4 JVM-теста (`AgendaViewTest`; parser 157); UI/Room не проверены.
- T-040: agenda auto-refresh с debounce 350 мс по завершению IndexStatus и MirrorStatus;
  save/capture обновляют agenda через IndexWorker; back stack Files→Agenda→Outline→Editor
  проверен ревью. M6 закрыт с оговоркой.

### Notes

- JVM-часть M6 зелёная: `:core:parser` 157, `:core:io` 200, `:core:editor` 41.
  UI/Room/WorkManager/таймзона устройства не проверялись; M6 закрыт с оговоркой.

## [M5] Local index and search (завершён; Android/Room/UI не проверены — нет SDK)

### Added

- T-033: KSP **2.3.12** и `room-compiler` **2.8.5** включены в `:app` (ADR-0008,
  DECISIONS); KSP-плагин только в app, JVM-модули без изменений. `room-testing` добавлен
  в Version Catalog, но не подключён (не используется).
- T-033: Room-схема `:app/core/database` — `org_files` (`relativePath` PK, sha256/size/
  mtime/syncedAt) и `headlines` (`id` PK auto, filePath/headlineIndex/level/todo/priority/
  title/tags JSON/startLine/endLine/plannedDate); индексы
  `(filePath,startLine)` unique, `todoKeyword`, `plannedDate`. `agenda_entries` и
  нормализация дат отложены до M6.
- T-033: `IndexDao` с транзакционными `replaceFile` (upsert file + delete + insert),
  `deleteFile`, `clear`; `searchByTitle` (LIKE NOCASE), `getByTodo`, `getPlanned`;
  `AppDatabase` version 1, `exportSchema=false`, destructive migration (кэш).
- T-033: чистый маппинг `OrgDocument` → `OrgIndexRows` в `:core:parser`
  (`OrgIndexMapper`, `TagJsonCodec`), 8 JVM-тестов на фикстурах; parser 114.
- T-033: `IndexDaoTest` 6 Robolectric/in-memory Room тестов написаны, **не запускались**;
  KSP/Room-код **не компилировался** без Android SDK.
- T-034: `OrgIndexer` (`:core:parser`) — инкрементальная индексация за интерфейсами:
  skip неизменённых без чтения, re-check fingerprint перед записью, удаление stale,
  per-file errors, отмена и прогресс; 8 JVM-тестов (parser 122).
- T-034: `SafOrgIndexer`, `RoomOrgIndexStore`, `IndexWorker` (unique work),
  `IndexStatusStore`; enqueue после foreground/background sync и успешного save/capture.
  Room/WorkManager-обвязка **не компилировалась/не запускалась** (нет SDK).
- T-035: OQ-004 закрыт для M5 — поиск только по заголовкам через Room LIKE +
  `OrgSearch`; тело/FTS5/скан отложены. `SearchQuery`/`SearchResult`/`OrgSearch`
  (нормализация, exact→prefix→substring, todo/planned, limit, Unicode, стабильный
  порядок), `RoomSearchRepository` (+`indexStale` по fingerprint), `SearchViewModel`
  с debounce.
- T-035: `OutlineScreen(initialStartLine)` прокручивает к заголовку; `MainActivity`
  хранит `openAtLine` для подключения результата в T-036. +9 JVM-тестов (parser 131);
  `SearchViewModelTest` 3 + instrumented `OutlineScreenTest` +1 написаны, не запускались.
- T-036: `SearchScreen`/`SearchRoute` — ввод, результаты с TODO/подсветкой/файлом/строкой,
  empty/loading/error, stale-баннер с reindex, `IndexStatus`; вход из Files; результат
  открывает Outline на `startLine`, Back возвращает в поиск. +4 JVM-теста
  (`SearchHighlighter`, parser 135); `SearchScreenTest` 5 написан, не запускался.

### Notes

- JVM-часть M5 зелёная: `:core:parser` 135, `:core:io` 200, `:core:editor` 41.
  Room/KSP/WorkManager/UI требуют SDK; риск версии KSP зафиксирован в ADR-0008.
  M5 закрыт с оговоркой «Android-часть не проверена».

## [M4] Basic editing and save (завершён; `:app`/UI/SAF не проверены — нет SDK)

### Added

- T-027: новый чистый JVM-модуль `:core:editor` (Kotlin 17, `kotlin-test-junit`,
  fixtures через `andromacs.fixtures.dir`; новых внешних зависимостей/разрешений нет).
- T-027: `EditorBuffer` — immutable line buffer: `fromBytes`/`fromText`, `lines`,
  `lineEndingStyle`, `hadBom`, `endsWithNewline`, `text()`/`toBytes()`, `range`,
  `replaceLine`, `insertLine`, `deleteLine`, `replaceRange`, content-based `isDirty`,
  `markSaved`.
- T-027: byte-exact round-trip (BOM, LF/CRLF/смешанные переносы, финальный newline) для
  всех 11 фикстур, включая `large.org`; новые строки используют стиль первого `\n`;
  существующий BOM сохраняется, отсутствующий — не добавляется (OQ-007).
- T-027: 20 JVM-тестов (`EditorBufferTest`); `scripts/check.sh` и
  `scripts/maybe-run-tests.sh` теперь гоняют `:core:io:test :core:parser:test
  :core:editor:test`.
- T-028: `EditorBuffer.editableText/withEditableText` — LF-вид для текстового поля с
  сохранением BOM/стиля/dirty при правке; +5 JVM-тестов (всего 25).
- T-028: `feature.editor` — `EditorViewModel` (Loading/Loaded/Error, mirror→buffer,
  content-dirty, exit-guard + discard state) и `EditorScreen` (Material3, моноширинный
  `BasicTextField`, «Назад», dirty-маркер `●`, disabled «Сохранить», discard-диалог,
  loading/error/retry).
- T-028: переход Outline→Editor («Редактировать» в TopAppBar) и обратно через ручной
  back stack `MainActivity`; сохранение — T-029 (кнопка disabled), подсветка заголовков
  отложена.
- T-028: app-тесты `EditorViewModelTest` (7) + instrumented `EditorScreenTest` (4) и
  кнопка Edit в `OutlineScreenTest` (+1) написаны, но **не запускались** (нет SDK);
  `:app` не компилировался.
- T-029: pure `SavePipeline` (`:core:io`, `core.io.save`) — manifest+fingerprint,
  conflict без записи, recovery-копия в зеркало, SAF atomic/fallback, `upsert` manifest
  с новым fingerprint/bump revision/syncedAt; ошибки SAF → `PERMISSION_DENIED/
  PROVIDER_ERROR/FILE_MISSING`, `mirrorWritten`; отмена пробрасывается.
- T-029: `SafExternalFile` (DocumentsContract: путь → документ, fingerprint, temp+rename,
  fallback direct) и `SafSavePipeline` (settings → FileStateStore/MirrorStore adapter,
  IO); общий `mirrorMutex` с `SafMirrorSyncEngine` — save не гонится с sync.
- T-029: Editor `Save` активирован: `EditorSaveState` (Idle/Saving/Saved/Conflict/Error),
  `markSaved` только если буфер не изменился во время записи, баннер статуса/ошибок;
  диалог конфликта — T-030.
- T-029: +15 JVM-тестов (`SavePipelineTest`; io 175); app `EditorViewModelTest` +3
  (всего 10) написан, не запускался (нет SDK).
- T-030: `SaveDecision` (`NO_CONFLICT`/`CONFLICT`/`EXTERNAL_DELETED`/`SAVE_ERROR`) и
  `decideSave`; `ConflictResolution` (USE_MINE/KEEP_THEIRS/SAVE_COPY), `ConflictOutcome`
  (`MineSaved`/`TheirsLoaded`/`CopySaved`/`ConflictAgain`/`Error`) и
  `SavePipeline.resolve/saveCopy`.
- T-030: USE_MINE перечитывает внешний файл (повторное изменение → `ConflictAgain`, без
  записи) и сохраняет внешнюю версию в `mirror/.conflict-backups/...` до перезаписи;
  папка исключена из `MirrorOrphans`. KEEP_THEIRS обновляет зеркало/manifest и даёт
  байты для перезагрузки буфера; SAVE_COPY создаёт sibling-копию с UTC-именем и
  суффиксом `-N` при коллизии. FILE_MISSING → действие «Сохранить копию».
- T-030: `SafExternalFile.readCurrentBytes/copyExists/createCopy`,
  `SafSavePipeline.resolve/saveCopy`, `EditorViewModel.resolveConflict/saveCopy`,
  диалог трёх кнопок и баннеры в `EditorScreen`; app-тесты +4 (`EditorViewModelTest` 14)
  и +1 instrumented (`EditorScreenTest` 7) написаны, не запускались (нет SDK).
- T-030: +16 JVM-тестов (`SaveDecisionTest` 5, `SavePipelineTest` 24,
  `MirrorOrphansTest` 5, `ConflictCopyNameTest` 13; io 191).
- T-031: `EditHistory` (`:core:editor`) — snapshot undo/redo с лимитами 100 шагов и
  16 MiB, ветвление, `markSaved` с rebase dirty всех снапшотов, `reset`; кнопки `↶/↷`
  в TopAppBar, `EditorViewModel.historyState`/`undo`/`redo`. +9 JVM-тестов
  (`EditHistoryTest`; editor 41).
- T-031: app-тесты +3 (`EditorViewModelTest` 17) и +1 instrumented (`EditorScreenTest` 8)
  написаны, не запускались (нет SDK); курсор/selection не восстанавливаются.
- T-032: `CaptureFormat` — timestamp-заголовок, BOM/LF/CRLF/Unicode, разделитель и
  финальный newline; `CapturePipeline` + `SavePipeline.create`/`SaveExternalFile.create`
  (create через SAF), повтор при гонке, при конфликте перечитывание + USE_MINE recovery.
- T-032: `CaptureViewModel`/`CaptureScreen`, FAB «+» на списке, `inbox.org` в корне,
  refresh + баннер «Создан/Заметка добавлена»; `SafSavePipeline` реализует
  `CaptureRepository` на общем `mirrorMutex`. +16 JVM-тестов (`CaptureFormatTest` 7,
  `CapturePipelineTest` 6, `SavePipelineTest` +3; io 200).
- T-032: app-тесты `CaptureViewModelTest` 4 + instrumented `CaptureScreenTest` 3 написаны,
  не запускались (нет SDK); `SafExternalFile.create` на устройстве не проверен.

### Notes

- T-027…T-032 JVM-часть зелёная: `:core:io` 200, `:core:editor` 41, `:core:parser` 106.
  Android/SAF/UI не компилировались без SDK; M4 закрыт с этой оговоркой.

## [M3] Outline viewer and local parser (завершён; `:app`/UI не проверены — нет SDK)

### Added

- T-021: новый чистый JVM-модуль `:core:parser` (Kotlin JVM 17, `kotlin-test-junit`,
  фикстуры через `andromacs.fixtures.dir`; новых зависимостей/разрешений нет).
- T-021: `OrgLineType` и `OrgLineClassifier.classify(line, config)` — `HEADLINE`, `PLANNING`,
  `PROPERTY`, `DRAWER_OPEN`/`DRAWER_CLOSE`, `SRC_OPEN`/`SRC_CLOSE`, `KEYWORD`, `COMMENT`,
  `TEXT`; контекстно-независимо, состояние блоков — T-022.
- T-021: `HeadlineParser.parseHeadline(line, config)` → `HeadlineSpec` (`level`,
  `todoKeyword`, `priority`, `title`, `tags`) + `HeadlinePositions`/`TextRange` с 0-based
  `[start, end)` позициями всех частей для будущего редактора.
- T-021: `OrgParseConfig(todoKeywords)` (дефолт `TODO`, `DONE`, `NEXT`, `WAITING`) и
  `OrgTodoKeywords.fromLine/fromLines` — чтение `#+TODO:`/`#+SEQ_TODO:`/`#+TYP_TODO:`
  с отбрасыванием `|` и fast-access суффиксов `(t)`, `(d!)`, `(w@/!)`.
- T-021: грамматика — заголовок только с колонки 0 и пробелом/табом после `*`; TODO —
  первый токен (case-sensitive); приоритет `[#A]`..`[#C]` (канонически после TODO и
  совместимо с фикстурами — последним токеном title); теги — хвостовой `:a:b:` с
  Unicode-буквами/цифрами и `_@#%`, пустые `::` невалидны; BOM игнорируется, `\r`
  CRLF-строки — конец строки.
- T-021: 24 JVM-теста — таблица из 50 кейсов, 31 кейс классификатора, директивы TODO,
  fuzz-lite 2 000 строк (seed `20261029`), smoke на всех 11 фикстурах (включая 1 200
  заголовков `large.org`).
- T-022: `PlanningParser` (`SCHEDULED`/`DEADLINE`/`CLOSED`, case-insensitive, сырое
  значение с обрезанными краями), `PropertyParser` (`:KEY: value`, trim значения, пустые
  значения, `:END:` не свойство), `DrawerParser` и `SrcBlockParser` (язык
  `#+BEGIN_SRC lang`, case-insensitive close).
- T-022: модель документа — `Planning`, `Block(startLine, endLine, kind: DRAWER|SRC)`,
  `Headline(..., planning, properties, startLine, endLine, children)`,
  `OrgDocument(path, lines, roots, blocks)`; `endLine` эксклюзивный.
- T-022: `OrgParser` — потоковый парсер дерева: планирование/свойства к ближайшему
  заголовку, непрозрачные drawers/src (включая незакрытые до EOF), `:END:` вне drawer —
  текст, `:PROPERTIES:` без заголовка — drawer, свойства с последним значением при
  дубликате; `:PROPERTIES:` тоже попадает в `blocks`.
- T-022: `reparse` — correctness-first пересборка (всегда равна полному `parse`);
  `changedRange` пока подсказка, инкрементальность отложена до T-024/perf.
- T-022: `OrgLineClassifier` считает планирование case-insensitive (согласовано с
  `PlanningParser`).
- T-022: 60 JVM-тестов в `:core:parser` (10 классов; +36): планирование, свойства,
  блоки, 21 документ-тест (позиции `nested.org`, `properties.org`, `planning.org`,
  `links-and-blocks.org`, CRLF/BOM/empty, 500 случайных документов), 3 reparse-инварианта.
- T-023: golden-снапшоты outline в `core/parser/src/test/resources/snapshots/*.snap`
  (7 фикстур) — нормализованный JSON (дерево заголовков с метаданными/позициями и блоки),
  свой `SnapshotCodec` без зависимостей, `SnapshotFiles` с update mode
  (`-DupdateSnapshots=true` / `UPDATE_SNAPSHOTS=1`) и diff при расхождении.
- T-023: `LargeFixtureTest` — инварианты формы `large.org` (200 секций × 5 задач, точные
  границы, TODO/A/`:work:`/planning) вместо гигантского снапшота; `EdgeFixtureTest` —
  empty/no-final-newline/crlf; `OutlineInvariantTest` — вложенность и endLine-семантика,
  блоки на всех 11 фикстурах.
- T-023: 71 JVM-тест в `:core:parser` (15 классов; +11), процесс обновления снапшотов
  задокументирован в docs/13.
- T-024: `OrgDocumentReader` (Path/InputStream/BufferedReader, потоково, Path закрывает
  свой reader) и `OrgDocumentSource` с `PathOrgDocumentSource` (переоткрытие файла,
  ленивые `readLines(range)`) / `LinesOrgDocumentSource`.
- T-024: настоящий инкрементальный `reparse(doc, changedRange, newLines, totalLines,
  source)`: окно level-1 секции, композиция `newLines` + `source`, переиспользование
  префикса, сдвиг суффикса/блоков на delta; безопасные fallback на полный parse. Старый
  full-source overload сохранён.
- T-024: 92 JVM-теста в `:core:parser` (17 классов; +21): reader на всех фикстурах,
  15 сценариев правок, 612 случайных последовательных правок vs полный parse, perf-смоук
  на `large.org` (~16 прочитанных строк вместо 3 403).
- T-025: навигация Files→Outline: ручной back stack в `MainActivity` (`rememberSaveable`,
  системный back), без Compose Navigation; `FolderSetupRoute` вызывает `onFileClick`.
- T-025: `OutlineViewModel` + `MirrorOutlineDocumentRepository` (settings → mirror root id
  → `MirrorStore.read` → `OrgDocumentReader`, IO-диспетчер; состояния Loading/Loaded/Error,
  retry, причины ROOT_ID_MISSING/NOT_IN_MIRROR/READ_ERROR).
- T-025: Material3 outline-экран — `LazyColumn` с ключом `startLine`, отступ по уровню
  (cap 8), TODO-бейджи (TODO/NEXT/WAITING/DONE + neutral), приоритет, теги-чипы,
  планирование, сворачиваемые свойства, базовый folding, empty/loading/error.
- T-025: чистая логика `OutlineTree`/`TodoBadges` в `:core:parser` (+8 JVM-тестов; всего
  100) и app-тесты `OutlineViewModelTest` (5) + instrumented `OutlineScreenTest` (4),
  которые **не запускались** (нет SDK/эмулятора); `:app` не компилировался.
- T-026: `FoldingKey(startLine, level)` и `FoldingState` (immutable toggle/collapseAll/
  expandAll/visible, независимые вложенные toggle) в `:core:parser`; `OutlineTree.flatten`
  на `Set<FoldingKey>`; +6 JVM-тестов (всего 106, 20 классов), включая `nested.org` 11→2
  и `large.org` 1200→200.
- T-026: folding в `OutlineViewModel` (`StateFlow`, in-memory; сброс при reload, OQ-006)
  и UI: шеврон/тап toggle + TopAppBar-меню «Свернуть все»/«Развернуть все»; app-тесты
  обновлены (7 unit, 5 instrumented), но не запускались (нет SDK).
- T-027…T-032: декомпозиция M4 по S-005 (редактор/буфер, экран, save pipeline,
  конфликт-диалог, undo/redo, capture-lite); реализация не начата.

### Notes

- M3 закрыт с оговоркой: парсер/golden/reader/reparse/folding проверены реальными
  JVM-тестами (`./gradlew :core:parser:test`): 106 тестов, 0 ошибок; `scripts/check.sh`
  гоняет оба JVM-модуля. `:app`/Compose/UI (T-025/T-026) **не собирались и не
  запускались** — нет Android SDK; это отмечено в STATE. Спорное поведение (приоритет в
  конце title) зафиксировано снапшотами.

## [M2] File mirror and state tracking (завершён; Android-часть не проверена — нет SDK)

### Added

- T-016: `rootIdToDirName` ( `:core:io` ) — безопасное детерминированное имя каталога
  зеркала: `<ASCII-префикс>-<SHA-256 96 бит>`, ≤ 65 символов, без `/`, `\`, NUL, `.`/`..`;
  blank root id → `null`. Raw `folder_root_id` остаётся в DataStore.
- T-016: `MirrorStore` (`:core:io`, `java.io`/`java.nio`): `ensureRoot`, `ensureDir`,
  `read`, `writeAtomically` (temp + atomic move + очистка), `deletePath`, `clearAll`.
  Валидация путей переиспользует `ScanPath`; canonical-проверки держат запись/чтение/удаление
  внутри `mirror/<rootIdDirName>`; symlink-атаки наружу отклоняются.
- T-016: `AndroidMirrorStore.create(context)` (`:app`) → `MirrorStore(filesDir/mirror)`,
  добавлен в `AppContainer`.
- T-016: +23 JVM-теста (`MirrorRootIdTest`, `MirrorStoreTest`, расширение `ScanPathTest`);
  `:core:io` всего 84 теста.
- T-017: потоковые примитивы в `:core:io` — `StreamHashing` (SHA-256, 8 КиБ), `StreamCopy`
  (с подсчётом байт), `FileFingerprint.of(path)` стал потоковым, добавлен
  `ofStream(input, mtime)`.
- T-017: `MirrorStore.writeAtomically(..., InputStream)` — temp+rename, обрыв чтения не
  портит предыдущую версию файла, input не закрывается.
- T-017: `TrackedFile`, `FileState`, `FileStateUpdate` и `FileStateStore` — manifest
  `state.tsv` (line-format v1) в корне зеркала: атомарная запись, монотонные ревизии,
  missing/corrupt → пустое состояние и пересборка, `clearAll` удаляет state, Unicode и
  управляющие символы экранируются.
- T-017: +26 JVM-тестов; `:core:io` всего 110 тестов.
- T-018: `MirrorSyncEngine` (`:core:io`) — metadata fast path (size+mtime без чтения),
  staged-копии с hash во время копирования (`MirrorStore.stageAtomically`,
  `StreamCopy.copyHashing`), `FileChangeDetector` → ADDED/MODIFIED/UNCHANGED/DELETED,
  per-file upsert, `FileStateStore.updateMetadata` (mtime без revision bump) и
  `removeAll`.
- T-018: DELETED убирается из manifest, файл зеркала остаётся (политика — T-019);
  MODIFIED с предыдущей записью попадает в `MirrorSyncResult.externalChanges`;
  unreadable/disappeared → warning; отмена через `checkCancelled` с очисткой staged;
  прогресс на файл.
- T-018: `OrgFileSummary.documentId` (скан сохраняет SAF document id), `MirrorContentSource`.
- T-018: Android-обвязка `SafMirrorSyncEngine` + `SafMirrorContentSource` в
  `AppContainer`, `Dispatchers.IO`/`ensureActive`; **не проверена** (нет SDK).
- T-018: +20 JVM-тестов; `:core:io` всего 130 тестов.
- T-019: политика DELETED/сирот — запись удаляется из manifest, зеркальный файл получает
  один полный sync «льготы», затем удаляется как сирота; orphan cleanup только при полном
  скане (при warning'ах недоступных директорий удаления не применяются).
- T-019: `MirrorOrphans` + `MirrorStore.listRelativeFiles`, `MirrorSyncResult.orphansDeleted`;
  `FolderSync`/`SafMirrorSyncEngine` принимают уже полученный скан (без повторного SAF-скана).
- T-019: `MirrorStatus` + `MirrorStatusSection` — sync после каждого скана, copied/unchanged,
  «Изменено снаружи: N» с раскрывающимися old/new hash/size/mtime, deleted/orphans/warnings;
  действий «Моя/Внешняя/Копия» нет (M4).
- T-019: чистый `conflictCopyName(originalName, timestamp)` — UTC-сортируемое имя
  `<base>.conflict-<yyyyMMdd'T'HHmmss.SSS'Z'>.org`, лимит 200 UTF-8 байт base (+12 тестов).
- T-019: +21 JVM-тест; `:core:io` всего 151 тест. App/UI-тесты написаны, но не запускались
  (нет SDK).
- T-020: `MirrorSyncWorker` (`:app`, `CoroutineWorker`) — фоновая синхронизация без UI:
  нет папки/`mirror_enabled=false` → success; отозванный доступ/пропавшая папка → failure
  без бессмысленного retry; provider/IO-ошибки → retry (экспоненциальный backoff);
  `CancellationException` пробрасывается; результат публикуется в общий статус.
- T-020: чистая `MirrorSyncDecisionPolicy` в `:core:io` (`Proceed`/`SkipDisabled`/
  `SkipNoFolder`/`Retry`/`Failure`, отмена → без решения) + 9 JVM-тестов.
- T-020: `MirrorSyncScheduler` — unique periodic work (дефолт 6 ч, WorkManager-минимум
  15 мин, `UPDATE`) и unique manual work (`REPLACE`), `BackoffPolicy.EXPONENTIAL` 30 с;
  планирование при выборе папки, отмена при отключении фоновой синхронизации/потере папки.
- T-020: `mirror_enabled` в DataStore (default `true`), `writeMirrorEnabled`,
  `Switch` «Фоновая синхронизация» в заголовке списка; foreground-скан синхронизирует
  зеркало независимо от переключателя.
- T-020: process-wide `MirrorStatusStore` + `MirrorStatus` перенесён в `core.mirror`;
  worker и ViewModel публикуют один поток статуса. Один `SafMirrorSyncEngine` с `Mutex`
  в application-level `AppContainer` (`AndromacsApplication`) сериализует foreground и
  фоновый sync; манифест получил `android:name`, новых разрешений/зависимостей нет.
- T-020: +9 JVM-тестов (`:core:io` всего 160); app-тесты (+4 ViewModel, +1 DataStore)
  написаны, но не запускались (нет SDK).

### Notes

- T-016/T-017 проверены на JVM; T-018/T-019 — чистая логика на JVM, Android-обвязка не
  собиралась. T-020: JVM-политика зелёная; `MirrorSyncWorker`, `MirrorSyncScheduler`,
  `AndromacsApplication` и UI **не компилировались и не запускались** — нет Android SDK.
  Поведение WorkManager (periodic/backoff/Doze) на устройстве не проверено.

## [M1] SAF folder access

### Added

- T-011: экран «Выберите папку» (`feature.files`) с кнопкой «Выбрать папку» и заглушкой
  «Папка выбрана» (до появления списка в T-014).
- T-011: запуск системного пикера `ActivityResultContracts.OpenDocumentTree`; отмена диалога
  не меняет состояние.
- T-011: persistable-разрешение `READ|WRITE` на выбранное дерево (`SafFolderAccess`,
  fallback на READ для read-only провайдеров).
- T-011: `FolderSettingsRepository` и `DataStoreFolderSettingsRepository` (`core.settings`),
  ключ `folder_uri` в DataStore Preferences.
- T-011: восстановление выбранной папки при старте с проверкой доступности дерева
  (`DocumentsContract` + `ContentResolver`).
- T-011: `FolderSetupViewModel` (Loading / NoFolder / Loaded) + JVM-тесты на fake-репозитории;
  instrumented-тесты статичного экрана.
- T-012: `folder_root_id` (`DocumentsContract.getTreeDocumentId`) и `last_scan_at` в DataStore;
  `FolderSettings`-снапшот и `writeLastScanAt(...)` для сканера T-013; выбор новой папки
  сбрасывает метку последнего скана.
- T-012: `FolderAccess.treeDocumentId(...)`; `Loaded`-состояние несёт root id; безопасный
  дефолт `root_id = null`, если провайдер не отдаёт id.
- T-012: тесты — 13 ViewModel-тестов на fake, `FolderSettingsTest`, и JVM-тест
  `DataStoreFolderSettingsRepositoryTest` на реальном DataStore с tmp-файлом.
- ADR-0011: обход SAF-дерева через framework `DocumentsContract`, без `androidx.documentfile`
  (один cursor-запрос на директорию вместо запроса на каждое свойство).
- T-013: чистый рекурсивный сканер в `:core:io` (`FolderTreeScanner`, `ScanRules`, `ScanPath`,
  `OrgFileSummary`, `ScanWarning`, `ScanProgress`): `.org` case-insensitive, скрытые/временные
  пропускаются, безопасные относительные пути, защита от циклов, warnings по недоступным
  вложенным папкам, отмена и детерминированная сортировка.
- T-013: Android-обход `SafFolderScanner`/`SafDocumentTreeSource` на `Dispatchers.IO` с одним
  `ContentResolver.query` на директорию (ADR-0011).
- T-013: `FolderSetupState` получил `Loaded(files, warnings, lastScanAt)` и `Error`; скан
  запускается после выбора/восстановления папки и по кнопке «Обновить»; успешный скан
  пишет `last_scan_at`.
- T-013: 23 новых JVM-теста в `:core:io` (48 всего) + 19 ViewModel-тестов и 6 instrumented
  (последние не запускались — нет SDK/эмулятора).
- T-014: полноценный экран списка `.org`-файлов: `LazyColumn` с ключом `relativePath`,
  `FileListItem` (имя/путь, системный форматтер размера, относительное/абсолютное mtime),
  сортировка mtime desc (`OrgFileSorting` в `:core:io`, +6 JVM-тестов), пустое состояние,
  счётчик, `last_scan_at`, warnings, «Обновить»/«Выбрать другую папку».
- T-014: прогресс скана в `FolderSetupState.Loading(progress)` («Сканирование: папок — N,
  файлов — M»); тап по файлу — явная toast-заглушка до M3.
- T-014: отдельный `FilesViewModel` не выделялся — один экран/lifecycle, разделение
  отложено до навигации в M3 (обоснование в задаче и KDoc).
- T-015: `FolderSetupState.FolderUnavailable` (причины: revoked/missing/provider error),
  чистый `FolderAccessErrors` в `:core:io`, `FolderAccess.checkAccess`,
  экран «Папка недоступна» с «Повторить»/«Выбрать другую папку».
- T-015: проверка доступа на старте, при refresh, при access-ошибках скана и на
  `MainActivity.onResume`; OQ-011 закрыт — `folder_uri`/`folder_root_id`/`last_scan_at`
  при недоступности не стираются, файлы/зеркало не трогаются.
- T-015: 7 новых JVM-тестов (`FolderAccessErrors`) — `:core:io` всего 61.
- Ручной DI-контейнер `AppContainer`.

### Notes

- **M1 завершён с оговоркой:** Android-сборка, lint и запуск на устройстве **не проверены**:
  в окружении нет Android SDK. JVM-тесты `:core:io` зелёные (61); тесты `:app` написаны,
  но не выполнены.

## [M0] Repository bootstrap

### Added

- Репозиторий: git, `.gitignore`, `LICENSE` (Apache-2.0), `README.md`.
- Полный каркас SDD-документации: vision, scope, requirements, architecture, data model, file sync, parser, emacs bridge, UI flows, performance, security, testing, roadmap, agent workflow, STATE, BACKLOG, OPEN-QUESTIONS, DECISIONS.
- 10 ADR (Kotlin/Compose, SAF+зеркало, файлы как источник правды, Room как кэш, Emacs как опциональный sidecar, запрет прогона целых файлов в Emacs, SDD-процесс, toolchain, чистые JVM-модули, запрет сети в MVP).
- Спецификации S-001…S-008 и шаблоны спецификаций/задач.
- Декомпозиция M0–M3: задачи T-001…T-026, BACKLOG.
- Gradle-проект: Kotlin DSL, Version Catalog, wrapper 8.14.6, AGP 8.13.2, Kotlin 2.3.21, Compose BOM 2026.01.01, compileSdk 36 / minSdk 26.
- Модуль `:app`: минимальный Compose-экран «andromacs: SDD bootstrap successful», тема, иконка, unit/Robolectric-заготовки, androidTest-заготовка.
- Модуль `:core:io` (чистый JVM): `FileFingerprint` (SHA-256/size/mtime), `FileChangeDetector` (added/modified/deleted/unchanged) + unit-тесты, работающие без Android SDK.
- Корпус тестовых фикстур `test-fixtures/org/` (11 файлов, включая edge cases).
- Скрипты `scripts/check.sh`, `scripts/maybe-run-tests.sh`.
- Каталог `emacs/` с заметками по интеграции.

### Changed

- Проект переименован: **OrgDroid → andromacs** (`rootProject.name`, app label, package `com.example.andromacs`, docs, системное свойство фикстур `andromacs.fixtures.dir`).

### Removed

- (пусто)
