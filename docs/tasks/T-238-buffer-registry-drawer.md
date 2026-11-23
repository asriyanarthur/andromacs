# T-238: BufferRegistry + секция буферов в панели + переключение/kill (M54)

- **ID:** T-238
- **Статус:** `done`
- **Milestone:** M54
- **Связь со спецификацией:** [S-041](../specs/S-041-occur-and-buffer-list.md)
  FR-B1…B9, FR-N2/N3, AC-4…AC-7, TC-3…TC-6, TC-8
- **Обоснование выбора движка:** `Rust/нативно` — реестр буферов и навигация
  не являются Org-семантикой; Emacs не участвует (ADR-0017 §4, R-ENGINE).

## Контекст

S-041 accepted (дефолты §18). T-237 даёт чистые `OccurScan` и
`BufferListModel`. Особенности модели T-237 (зафиксированы в её task-файле):
`entries` ВКЛЮЧАЕТ `*Occur*` (`BufferListModel.OCCUR_PATH`) в MRU-порядке
(в capacity не считается); текущий (первый) буфер и `*Occur*` никогда не
вытесняются; `evictOverflow()` возвращает пути oldest-first для освобождения
состояния. Разведка кода (2026-11-23):

- `AppRoot.kt`: `drawerState` :136, `showDrawer` только Outline/Agenda/Search
  :148-150 (Files/Editor — нет), `openFileFromDrawer` :198-213 (СБРАСЫВАЕТ
  стек: `NavState.initial(home).push(Outline(path))`; тот же файл на вершине —
  просто закрыть), тап файла на экране Files :354-358 (тот же сброс),
  результат поиска :456-458 (push), строка agenda :339-341 (push),
  `[[id:]]`/file-ссылка :535-537 (replace), outline→editor :514 (push);
  `drawerContent` лямбда :214-270; back-диспетчер :272-309.
- `NavState.kt`: push/pop/replace/replaceAll :34-44, дедупликации НЕТ;
  `NavStateSaver` :74 (Bundle-примитивы).
- `FileDrawerContent.kt`: секции DrawerHeader :125 / DrawerFiles :265
  (фильтр rememberSaveable :270, `OrgFileSorting.sorted` :271,
  `FileListFilter.filter` :272, строки `drawer-file:<path>` :361) /
  DrawerNavigation :370; колбэки :62-73.
- `OutlineViewModel.kt`: VM key
  `"outline:$relativePath:$refreshKey:${initialStartLine ?: -1}:$initialFocus"`
  (OutlineRoute, OutlineScreen.kt:211); `LaunchedEffect(relativePath,
  refreshKey) { load() }` :227 — при возврате в композицию load() СБРАСЫВАЕТ
  folding (:300) и переприменяет narrowing; `folding: StateFlow<FoldingState>`
  :176; `narrowing` :190 через ОБЩИЙ `NarrowingSession`
  (`feature/outline/NarrowingSession.kt`, инстанс AppContainer :451);
  скролл `rememberLazyListState()` OutlineScreen.kt:1172 — НЕ saveable.
- `EditorViewModel.kt`: key `"editor:$relativePath"` :124 (activity-scoped,
  переживает навигацию); `isDirty` :194-195; полный `EditorBuffer` + undo
  (:154-155) в памяти; `save()` :943; confirmDiscard-диалог по «Назад».
- `BackRouting.kt`: исходы CloseFilterPanel → CloseQuickPanel → CloseDrawer →
  HandledByScreen → Pop → ExitApp; `BackSignals.editorDirty` :55-62 →
  HandledByScreen (диалог выброса).
- `AppContainer.kt`: `narrowingSession` :451 — прецедент session-holder.

## Описание работы

1. **BufferRegistry (FR-B1/B6/B8).** Новый `feature/buffer/BufferRegistry.kt`
   — activity-scoped holder в `AppContainer` (прецедент `narrowingSession`):
   обёртка `BufferListModel` (T-237) как `StateFlow`; dirty-карта;
   per-buffer кэш UI-состояния outline (`FoldingState`-снимок + индекс/офсет
   скролла); слот `*Occur*` (результаты — объект-снапшот, тип определить
   здесь, наполняет T-239); `setDirty(path, Boolean)`; Saver списка
   (path/порядок/lastView — Bundle-примитивы, паттерн NavStateSaver) —
   восстановление после смерти процесса (dirty/`*Occur*`/кэш — нет).
   Регистрация буфера — в единой точке AppRoot при ЛЮБОМ открытии файла
   (все 6 точек выше; `touch(path, view)`).
2. **Секция «Буферы» в панели (FR-B2).** `FileDrawerContent`: новая секция
   НАД DrawerFiles (заголовок «Буферы», MRU-строки: `*` dirty + `.`/выделение
   текущего + ✕ kill; `*Occur*` — моноширинная строка; нет буферов — секция
   скрыта). Теги: `drawer-buffers`, `drawer-buffer:<path>`,
   `drawer-buffer-kill:<path>`, `drawer-buffer-occur`. Секция файлов, фильтр,
   теги `drawer-file*`, навигация — БЕЗ изменений (S-020 жив).
3. **Переключение (FR-B3, FR-N3).** Тап по буферу → закрыть панель →
   `lastView`-экран: вершина Outline/Editor → `replace`, иначе → `push`.
   Тап по текущему — закрыть панель. `openFileFromDrawer` (секция файлов)
   сохраняет прежний сброс стека (S-020 поведение не ломать) + touch буфера.
   `*Occur*` → `Screen.Occur` (экран появляется в T-239; здесь — заглушка
   навигации НЕ нужна: слот пуст до T-239, строка не показывается).
4. **Kill (FR-B4).** ✕ чистого — немедленно (kill + освободить состояние:
   editor-VM буфера — сброс буфера/undo через явный `releaseBuffer()` VM,
   реестр держит ссылки на VM или карту released-paths; кэш outline —
   удалить). ✕ dirty — диалог «Буфер изменён» [Сохранить / Не сохранять /
   Отмена]: Сохранить — существующий save-pipeline редактора (ошибка →
   буфер НЕ закрывать, сообщение); Не сохранять — releaseBuffer + kill;
   Отмена/«Назад» — ничего. Kill текущего → следующий MRU (FR-B3), нет
   буферов → home. Файлы на диске НЕ удаляются (правило 8).
5. **Состояние при переключении (FR-B5).** Outline: при возврате к буферу
   load() ПРОПУСКАЕТСЯ, если ревизия зеркала не изменилась (freshness —
   существующий механизм manifest/FileState); folding + скролл
   восстанавливаются из кэша реестра (снимок при уходе из композиции);
   `rememberSaveable`/сохраняемый скролл. Narrowing — PER-PATH: переработать
   `NarrowingSession` в хранение по path (семантика S-012/S-017 внутри
   буфера сохраняется; сужение файла A не видно в файле B). Редактор:
   буфер/undo/dirty уже живут в VM — сохранить; курсор/окно — best-effort
   saveable. Освобождение editor-VM при kill/вытеснении (FR-B1) — иначе
   накопление буферов (§1.2 спеки).
6. **Панель в редакторе + «Назад» (FR-B7, FR-N2).** `showDrawer` расширяется
   на Editor (кнопка ☰/свайп — существующий паттерн DrawerHost). «Назад» из
   dirty-редактора — Pop БЕЗ диалога выброса (буфер жив; `BackSignals.
   editorDirty` больше не ведёт в confirmDiscard; диалог — только kill).
   Матрица S-026 §8 иначе 1:1; приоритеты исходов НЕ менять. JVM-тест
   матрицы обновить под новую строку.
7. **Журнал (FR-B9).** `ui.buffer.open` (path, view), `ui.buffer.switch`
   (path, from), `ui.buffer.kill` (path, dirty); `ui.drawer.*` сохранить.
8. **Строки.** `drawer_buffers_title`, `drawer_buffer_close`,
   `kill_dirty_title`, `kill_dirty_message`, `kill_save`, `kill_discard`,
   `kill_cancel` (тексты — S-041 §7).
9. **Docs.** В task-файл: трассировки instrumented-проверок, числа тестов
   было/стало; amend-баннеры в S-020 (FR-A1/A3), S-026 (§8), S-012/S-017
   (narrowing per-path) — короткие указатели «ред. M54/S-041» (паттерн
   S-020 §17); STATE/BACKLOG — primary.

## Acceptance criteria

- AC-4…AC-7 — по [S-041 §13](../specs/S-041-occur-and-buffer-list.md).
- AC-D1: секция файлов панели и флоу 20/37 (testTags `drawer-file*`,
  `drawer-filter`, `drawer-refresh`…) не сломаны; сброс стека при тапе по
  файлу секции файлов сохранён.
- AC-D2: editor-VM освобождается при kill/вытеснении (буфер/undo сброшены,
  память не накапливается); файл на диске цел.
- AC-D3: Saver реестра — round-trip списка после смерти процесса (JVM-тест).

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: STATE.md, BACKLOG.md, этот файл, CHANGELOG.md (≤3 строк).
- «Круги: N; модель каждого круга» — в истории.
- Коммиты — Conventional Commits (исполняет primary после ревью).

## Необходимые тесты

- JVM: BufferRegistry (регистрация/dirty/кэш/Saver round-trip),
  NarrowingSession per-path (два файла — независимые сужения),
  OutlineViewModel (пропуск reload при неизменной ревизии, восстановление
  folding/скролла), BackRouting (матрица S-026 + dirty-editor → Pop),
  BufferListModel-интеграция (evict → release).
- Instrumented (R-INSTR, точечно затронутые классы): секция буферов
  (маркеры/✕/теги), тап → переключение, kill dirty → диалог, панель в
  редакторе открывается, «Назад» dirty-editor без диалога.
- Visual sanity light+dark (быстрый режим §2): панель с секцией буферов,
  диалог kill, скриншоты прочитать; bounds новых контролов ниже статус-бара.

## Команды проверки (быстрый режим)

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=<затронутые FQCN>
```

Полный сьют/Maestro/check.sh НЕ гонять (флоу 99/100 — T-240). Эмулятор
поднять один раз, `--keep-emulator`/не гасить (тёплый контур).

## Риски

- VM key outline включает refreshKey/initialStartLine → возврат к буферу
  может создать НОВУЮ VM вместо существующей → кэш реестра должен быть
  источником восстановления независимо от key; проверить тестом.
- Освобождение activity-scoped VM по ключу нетривиально (индивидуальный
  clear ViewModelStore недоступен) → допустимый механизм: явный releaseBuffer() +
  карта ссылок в реестре; НЕ ломать другие VM.
- NarrowingSession общий для outline/editor одного файла → per-path
  переработка не должна сломать S-017 (сужение редактора следует за outline).
- Диалог kill при save-ошибке не закрывает буфер → тест обязателен.

## Запреты

- НЕ трогать occur-экран/скан-интеграцию (T-239), реестр MxCommands и
  палитры (T-240), `.maestro/*` (флоу 99/100 — T-240; существующие флоу
  править только если сломаны testTags — с трассировкой в отчёте).
- НЕ менять приоритеты BackOutcome, MxPaletteSheet/MxFab, save-pipeline,
  зеркало/индекс, пользовательские данные.
- Не коммитить; не останавливать демоны/эмулятор (тёплый контур).
- В отчёте: `memory_pressure -Q` (free %).

## Зависимости

- От: T-237 (BufferListModel). На: T-239 (occur-слот реестра), T-240.

## Оценка сложности

L (навигация/hoisted-состояние/VM-жизненный цикл — executor-pro, R-MODEL)

## Затронутые файлы

- `app/.../feature/buffer/BufferRegistry.kt` (новый, +тест)
- `app/.../AppContainer.kt`, `app/.../ui/AppRoot.kt`
- `app/.../feature/files/FileDrawerContent.kt` (+instrumented)
- `app/.../feature/outline/{NarrowingSession,OutlineViewModel}.kt`,
  `OutlineScreen.kt` (OutlineRoute) (+тесты)
- `app/.../feature/editor/{EditorViewModel,EditorScreen}.kt` (dirty/release/
  backGuard) (+тесты)
- `app/.../ui/navigation/BackRouting.kt` (+тест матрицы)
- `app/.../res/values/strings.xml`
- docs: S-020/S-026/S-012/S-017 amend-баннеры, этот файл; STATE/BACKLOG/CHANGELOG — primary

## Результат

Реализовано полностью по контракту (S-041 FR-B1…B9, FR-N2/N3; AC-4…AC-7,
AC-D1…D3). Отклонений от контракта нет; уточнения реализации — ниже.

### Что сделано по пунктам

1. **BufferRegistry** — `feature/buffer/BufferRegistry.kt` (новый):
   activity-scoped holder в `AppContainer` (прецедент `narrowingSession`);
   `StateFlow<BufferListSnapshot>` поверх `BufferListModel` (T-237);
   dirty-карта; per-buffer кэш outline (`OutlineBufferState`: folding-снимок +
   индекс/офсет скролла + ревизия зеркала); слот `*Occur*` — тип снапшота
   `OccurSnapshot` определён здесь (наполняет T-239, экран не реализован);
   `BufferListSaver` (path/порядок/lastView, Bundle-примитивы, паттерн
   `NavStateSaver`) — восстановление после смерти процесса через
   `restore()` только в пустой реестр (поворот живой реестр не трогает);
   dirty/`*Occur*`/кэши не персистятся. Регистрация при ЛЮБОМ открытии файла —
   единая точка `LaunchedEffect(top)` в AppRoot: все 6 точек диспетчеризации
   (панель :198, Files :354, поиск :456, agenda :339, ссылки :535,
   outline→editor :514) проходят через `Screen.Outline/Editor` (+ восстановление
   текущего буфера после смерти процесса).
2. **Секция «Буферы»** — `FileDrawerContent`: НАД секцией файлов, MRU-строки
   `NavigationDrawerItem` (маркеры `*` dirty цветом error + `.` текущий,
   выделение `selected`, ✕ `IconButton` в badge-слоте, `*Occur*` — моноширинная
   строка; нет буферов — секция скрыта; список ограничен 280 dp со скроллом,
   чтобы 20 буферов не выдавили секцию файлов). Теги `drawer-buffers`,
   `drawer-buffer:<path>`, `drawer-buffer-kill:<path>`, `drawer-buffer-occur`.
   Секция файлов, фильтр, теги `drawer-file*`, сброс стека при тапе по файлу —
   БЕЗ изменений (AC-D1: instrumented FileDrawerTest 9/0, включая новые
   проверки сосуществования секций).
3. **Переключение** — чистые правила вынесены в `BufferNavigation.kt`
   (новый, JVM-тесты): тап по буферу → закрыть панель → lastView-экран;
   вершина Outline/Editor → `replace`, иначе `push`; тап по текущему —
   закрыть панель. `openFileFromDrawer` сохраняет прежний сброс стека + touch
   через единую точку регистрации. `*Occur*`-строка не показывается до T-239
   (слот пуст), заглушка навигации не добавлялась.
4. **Kill** — чистый: немедленно, `registry.kill` освобождает состояние
   (editor-VM `releaseBuffer()`: буфер/undo/окно/dirty сброшены; кэш outline
   удалён; per-path narrowing очищен). Dirty: диалог «Буфер изменён»
   [Сохранить/Не сохранять/Отмена] в AppRoot; «Сохранить» — существующий
   save-pipeline editor-VM (`vm.save()` + ожидание `saveState`), ошибка/конфликт/
   правка во время записи → буфер НЕ закрывается, сообщение в диалоге
   (`kill_save_failed`); «Не сохранять» — release+kill; «Отмена»/«Назад» —
   ничего. Kill текущего → следующий MRU (`BufferNavigation.afterKill`), нет
   буферов → home. Файлы на диске не удаляются (JVM: save-pipeline при
   discard не вызывается; instrumented: fake-зеркало не тронуто). Панель после
   kill остаётся открытой (ibuffer-поведение; «Назад» закрывает).
5. **Состояние при переключении** — outline: `load()` ПРОПУСКАЕТСЯ при
   неизменной ревизии зеркала (`OutlineDocumentRepository.revision()` —
   манифест `FileStateStore`, дефолт `null` = не пропускать); folding
   восстанавливается из кэша реестра и при создании НОВОЙ VM (ключ включает
   refreshKey/startLine — риск контракта закрыт тестом), скролл — hoisted
   `rememberLazyListState` из кэша + снимок в `DisposableEffect.onDispose`.
   Narrowing — per-path: `NarrowingSession` УЖЕ хранил состояние по path
   (разведка контракта предполагала общий — переработка не потребовалась);
   независимость двух файлов подтверждена новым JVM-тестом через два VM на
   общем session; связь outline↔editor одного файла (S-017) сохранена.
   Редактор: `loadOnEnter()` — живой буфер сохраняет правки/undo/dirty
   (dirty НИКОГДА не перезагружается), чистый перезагружается только при
   сдвиге ревизии зеркала; курсор/окно живут в VM (best-effort). Освобождение
   editor-VM при kill/вытеснении — явный `releaseBuffer()` + карта ссылок в
   реестре (индивидуальный clear ViewModelStore недоступен — допустимый
   механизмом контракта).
6. **Панель в редакторе + «Назад»** — `showDrawer` расширен на Editor; ☰ в
   шапке редактора (паттерн outline, тег `drawer-open`) + свайп DrawerHost.
   «Назад» из dirty-редактора — Pop БЕЗ диалога выброса: `BackSignals.editorDirty`
   больше не ведёт в `HandledByScreen` (сигнал сохранён в матрице, роутинг
   игнорирует); новый сигнал `editorSaveConflict` удерживает «Назад» только
   при неразрешённом конфликте сохранения (поведение T-030 сохранено).
   Приоритеты BackOutcome НЕ менялись; матрица S-026 обновлена (JVM
   BackRoutingTest 43/0: строка dirty → Pop, конфликт → HandledByScreen).
   Top-bar «Назад» редактора тоже просто pop (консистентно с системной).
   `requestExit/confirmDiscard` VM оставлены (не вызываются из навигации;
   используются standalone-экраном/тестами EditorScreenTest 25/0).
7. **Журнал** — `ui.buffer.open` (path, view), `ui.buffer.switch` (path, view,
   from), `ui.buffer.kill` (path, dirty) в единой точке регистрации/kill;
   `ui.drawer.*` сохранены без изменений.
8. **Строки** — `drawer_buffers_title`, `drawer_buffer_close`,
   `kill_dirty_title`, `kill_dirty_message`, `kill_save`, `kill_discard`,
   `kill_cancel` (тексты S-041 §7) + `kill_save_failed` (сообщение об ошибке
   сохранения, требуемое FR-B4).
9. **Docs** — amend-баннеры «ред. M54/S-041 (T-238)»: S-020 FR-A1/A3 + запись
   §17, S-026 §8 (над golden-таблицей), S-012/S-017 (шапки) — короткие
   указатели, тела не переписаны. STATE/BACKLOG — primary.

### Тесты: было/стало

- JVM `:app`: **688 → 736, 0 failures** (+48: BufferRegistryTest 18,
  BufferNavigationTest 11, OutlineViewModelBufferTest 8,
  EditorViewModelBufferTest 8, BackRoutingTest 40→43).
- Instrumented (R-INSTR, только затронутые классы, эмулятор andromacs_test):
  **96/96, 0 failures** — BufferDrawerFlowTest 10 (новый: секция/маркеры/✕,
  тап→переключение replace/push, kill dirty→диалог (отмена/discard/save
  ошибка/save успех), панель в редакторе, «Назад» dirty-editor без диалога,
  kill последнего→home), FileDrawerTest 9 (5 новых + 4 прежних),
  EditorScreenTest 25, OutlineScreenTest 52.
- Visual sanity light+dark (быстрый режим §2): скриншоты панели с секцией
  буферов и диалога kill ПРОЧИТАНЫ (4 шт., `t238-{light,dark}-{buffers,kill-dialog}.png`
  во временной папке сессии); фон/читаемость/маркеры/выделение корректны в
  обеих темах; `uiautomator dump`: все новые контролы ниже статус-бара
  (заголовок «Буферы» y=389, строки y=485…737, ✕ y=485…737 при статус-баре
  ≈0…147); тапы проверены вживую: файл→outline, буфер→переключение,
  dirty-правки сохранены при возврате в редактор («* ЗаметкиEDIT» уцелел),
  ✕→диалог, «Отмена» закрывает.

### Команды и результаты

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest                        # 736/0, BUILD SUCCESSFUL
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.buffer.BufferDrawerFlowTest,com.example.andromacs.feature.files.FileDrawerTest,com.example.andromacs.feature.editor.EditorScreenTest,com.example.andromacs.feature.outline.OutlineScreenTest
                                                          # 96/0, BUILD SUCCESSFUL
```

Полный сьют/Maestro/check.sh не гонялись (контракт). Эмулятор поднят один раз
и НЕ погашен (тёплый контур); демоны не останавливались.
`memory_pressure -Q`: free 70% до работы → 55% после (эмулятор + прогоны).

### Самопроверка по AC

- **AC-4** (S-041): секция буферов (MRU/`*`/текущий/✕/`*Occur*`-слот) —
  FileDrawerTest (маркеры/теги/скрытие/occur-строка) + visual sanity; секция
  файлов S-020 не сломана — FileDrawerTest прежние 4 теста + сосуществование.
- **AC-5**: replace/push — BufferNavigationTest 11 + BufferDrawerFlowTest
  (тап→переключение, стек не растёт); folding/скролл — OutlineViewModelBufferTest
  (пропуск reload, восстановление из кэша, в т.ч. новой VM); буфер/undo/dirty
  редактора — EditorViewModelBufferTest + живой sanity-прогон; narrowing не
  протекает — OutlineViewModelBufferTest (два VM, общий session).
- **AC-6**: чистый kill сразу — BufferDrawerFlowTest; dirty-диалог — он же
  (отмена/discard/save-ошибка/save-успех); save-ошибка НЕ закрывает буфер —
  JVM (BufferRegistryTest) + instrumented; текущий→следующий MRU/home —
  BufferNavigationTest + BufferDrawerFlowTest; файлы целы — save-pipeline не
  вызывается при discard (JVM+instrumented).
- **AC-7**: «Назад» dirty-editor без диалога, буфер жив с `*` —
  BackRoutingTest (матрица) + BufferDrawerFlowTest; панель в редакторе —
  BufferDrawerFlowTest + visual sanity (☰ в шапке).
- **AC-D1**: теги/поведение секции файлов — FileDrawerTest 9/0; сброс стека
  `openFileFromDrawer` не менялся (AppRoot).
- **AC-D2**: editor-VM освобождается (буфер/undo сброшены) —
  BufferRegistryTest (kill/evict→releaseBuffer), EditorViewModelBufferTest;
  файл на диске цел — saveRepository.calls == 0.
- **AC-D3**: Saver round-trip списка — BufferRegistryTest (порядок/lastView,
  occur исключён, повреждённые данные → null, restore только в пустой реестр).

### Замечания к реализации (не отклонения)

- `NarrowingSession` уже был per-path (map по relativePath) — «переработка»
  свелась к подтверждению тестами (JVM: два VM на общем session; существующие
  NarrowingSessionTest 10/0 не менялись).
- Правила switch/kill вынесены в чистый `BufferNavigation` (AppRoot вызывает
  его же) — иначе навигационные правила не покрыть JVM-тестом; instrumented
  harness использует те же функции (реальные компоненты, fake-зеркало).
- Outline-VM-инстансы остаются в activity ViewModelStore (индивидуальный
  clear недоступен, как и для editor); при kill/вытеснении освобождается
  кэш состояния и editor-буфер — накопление undo/буферов (§1.2 спеки) устранено.
- Найден и исправлен в круге 1 дефект порядка инициализации: init-коллектор
  dirty в EditorViewModel стоял до объявления `_state` — на Main.immediate
  корутина стартовала синхронно и видела null (JVM-тесты с отложенным
  диспетчером этого не ловили; instrumented поймал). Перенесён после `_state`.

### План коммитов (Conventional Commits, каждый зелёный; исполняет primary)

1. `feat(buffer): BufferRegistry + BufferNavigation — реестр буферов, кэш outline, saver, правила switch/kill (T-238, S-041 FR-B1/B3/B4/B8)`
   — BufferRegistry.kt, BufferNavigation.kt, AppContainer.kt,
   OutlineDocumentRepository.kt, EditorDocumentRepository.kt,
   OutlineViewModel.kt, EditorViewModel.kt + JVM-тесты (BufferRegistryTest,
   BufferNavigationTest, OutlineViewModelBufferTest, EditorViewModelBufferTest).
2. `feat(drawer): секция «Буферы», переключение/kill-диалог, панель в редакторе, «Назад» dirty без диалога (T-238, S-041 FR-B2…B7/B9, FR-N2)`
   — FileDrawerContent.kt, OutlineScreen.kt, EditorScreen.kt, AppRoot.kt,
   BackRouting.kt, strings.xml, BackRoutingTest.kt, FileDrawerTest.kt,
   BufferDrawerFlowTest.kt.
3. `docs(m54): amend-баннеры S-020/S-026/S-012/S-017, T-238 done, CHANGELOG`
   — спеки-баннеры, task-файл, CHANGELOG.md.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-23 | Создано (primary): S-041 accepted, контракт по разведке кода |
| 2026-11-23 | Реализовано: реестр/секция/переключение/kill/состояние/панель в редакторе/«Назад»/журнал; JVM 688→736/0, instrumented 96/0, visual sanity light+dark; задача `done`. Круги: 1; executor-pro qwen4-max-preview |
