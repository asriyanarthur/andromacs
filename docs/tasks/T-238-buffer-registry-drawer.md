# T-238: BufferRegistry + секция буферов в панели + переключение/kill (M54)

- **ID:** T-238
- **Статус:** `in-progress`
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

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-23 | Создано (primary): S-041 accepted, контракт по разведке кода |
