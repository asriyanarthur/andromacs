# T-383: Editor-only — инвентарь Outline и characterization редактора

- **ID:** T-383
- **Статус:** `done` 2026-12-12 (этап 0; production APK не менялся, dogfood не применим)
- **Milestone:** M87 (P-012/S-066, этап 0)
- **Связь со спецификацией:** [S-066](../specs/S-066-editor-only-org-buffer.md)
  (`accepted`), [P-012](../proposals/P-012-unified-file-buffer.md) (`accepted`).
- **Обоснование выбора движка:** `не применимо` — инвентарь и characterization;
  Org-семантика и production write-path не меняются.

## Контекст и текущий контракт

P-012 принят владельцем; ручное сжатие контекста выполнено. До cutover нужны
полный список удаляемых поверхностей и измеримая база редактора, чтобы под видом
временных UI-регрессий не ослабить dirty/undo/save, IME/selection/MC и байтовые
гарантии.

Текущая двойная навигация (`ui/navigation/Screen.kt`):

```kotlin
data class Outline(
    val path: String,
    val initialStartLine: Int? = null,
    val initialFocus: Boolean = true,
) : Screen

data class Editor(
    val path: String,
    val initialStartLine: Int? = null,
    val initialReplaceRegex: Boolean? = null,
) : Screen
```

`BufferRegistry.kt` одновременно владеет `outlineStates` и `editorViewModels`;
`BufferListModel.kt` хранит `BufferEntry(path, lastView: BufferView)`. Это и есть
удаляемое различие, а не модель, которую следует сохранять ради совместимости.

## Инвентарь удаления/cutover (обязательный чек-лист T-384)

### A. Удалить как Outline-only production

- `app/src/main/java/com/example/andromacs/feature/outline/OutlineScreen.kt`:
  `OutlineRoute`, `KeyMode.OUTLINE`, `outline-key-host`, ✎/`outline-edit-action`,
  `outline-*` tags, pending-row UI, double-tap menu и long-press narrowing.
- Там же: `OutlineViewModel.kt` (`_pendingCommandId`, `setPendingCommand`),
  `OutlineState.kt`, `OutlineStatus.kt`, `OutlineFindPanel.kt`,
  `OutlineFaceText.kt`, `README.md`.
- `OutlineDocumentRepository.kt` не удаляется без замены: его parsed-document
  contract нужен Occur и чтению planning в AppRoot. Перенос/переименование —
  `OrgDocumentRepository`/`OrgDocumentLoadResult` в `feature/editor`; живущий в
  `OutlineState.kt` `OutlineErrorReason` переносится как `OrgDocumentErrorReason`
  (включая PARSER_UNAVAILABLE), а не исчезает вместе с UI state.
  `MirrorOrgDocumentRepository` — конкретная mirror/parse-cache реализация;
  `app/AppContainer.kt` заменяет `outlineRepository` на `orgDocumentRepository`
  и удаляет `foldingStore`/GC wiring. Все AppRoot/Occur/fake consumers и
  `OutlineErrorReason` imports получают новый контракт в том же cutover.
- `FoldingStateStore.kt` и его wiring сейчас обслуживают только Outline. Они
  удаляются в cutover вместе с временно отсутствующим folding; финальный editor
  persistence реализуется заново по S-066 после Go, без восстановления Outline.
- `NarrowingSession.kt` — НЕ удалять по смыслу: `NarrowingSession`/`FileNarrowing`
  нужны EditorViewModel, EditorScreen, BufferRegistry и AppContainer. Перенести в
  `feature/editor`, убрать outline-only комментарии, сохранить JVM-тесты.
- `core/parser`: `OrgDocument`, `FoldingState`, `FoldingKey`, `OutlineFocus`,
  `OutlineFilter`, `OutlineNarrowing`, STARTUP/persistence helpers — общие модели,
  не UI. Не удалять. `ListBuffer` также общий для специальных буферов.
- `core/keys/Keymap.kt`: удалить только `KeyMode.OUTLINE`; протокол
  `EmacsMethods.OUTLINE_QUERY` является wire-именем `org-query`, не route и не
  удаляется этой задачей.

### B. Навигация и per-path lifecycle

- `ui/navigation/Screen.kt`: удалить `Screen.Outline` и codec `OUTLINE`; в
  `Screen.Editor` добавить one-shot `initialFocus`, сериализовать его вместе со
  startLine. `initialReplaceRegex` остаётся одноразовым и не сериализуется.
- `ui/AppRoot.kt`: все пять constructor-site (`Screen.Outline` из Agenda, Files,
  Search, file links и navigation helpers) и `OutlineRoute` заменить EditorRoute;
  удалить `outlineGuard`, `outlineOccurController`, outline repository/folding
  wiring. Сохранить editor registry/drawer/find/occur/export/refile/properties.
- `feature/editor/EditorScreen.kt` (`EditorRoute`) и `EditorViewModel.kt`
  (constructor/factory/load/loadOnEnter): принять `initialFocus`, хранить
  consumption в per-path VM, применять один раз к точной строке заголовка и
  записывать NarrowingSession focus/range. ScreenCodec восстанавливает флаг, но
  one-shot не срабатывает повторно в живой VM; occur jump — scroll-only `false`,
  обычный вход без строки остаётся полным. Добавить exact/non-headline/reentry
  JVM/instrumented guards.
- `ui/navigation/BackRouting.kt`: удалить Outline branch и
  `outlineNarrowingActive`; быстрая панель остаётся только у `*Occur*`, а не
  становится новой файловой поверхностью. Dirty Back редактора не меняется.
- `feature/buffer/BufferListModel.kt`, `BufferRegistry.kt`,
  `BufferNavigation.kt`: `BufferEntry` содержит только path; `touch(path)` без
  view; удалить OutlineBufferState/outline cache/lastView saver. Файловый
  `screenOf` всегда `Screen.Editor`, special slots Occur/Clocktable сохраняются.
  `BufferView` пока остаётся только как provenance `OccurSnapshot`/`OccurSource`
  со значением EDITOR; OUTLINE и выбор другого route удаляются. Это НЕ lastView.
- `feature/occur/OccurNavigation.kt`, `OccurViewModel.kt`, `OccurLauncher.kt`,
  `OccurEditApplier.kt`, `OccurScreen.kt`: убрать OUTLINE branch и owner-based
  Outline jump. Любой match → Editor на исходной строке, `initialFocus=false`.
  Live editor/editCount — основной scan/rescan/apply; file fallback допустим
  только при отсутствии живого буфера по прежним S-065 guards, никогда поверх
  dirty EditorBuffer.

### C. M-x, keymap и ресурсы

- `feature/mx/MxCommand.kt`: удалить `MxMode.OUTLINE`.
- `feature/mx/MxCommands.kt`: `OUTLINE_EDITOR*` заменить соответствующими
  EDITOR/AGENDA/OCCUR sets; `ALL`, `HEADING`, `FILE`, `QUICK_OUTLINE` и другие
  Outline-only views удалить. `forEditor()` — единственная файловая палитра.
- В EDITOR остаются/переносятся `ORG_CYCLE`, `ORG_MATCH_SPARSE_TREE`,
  `ORG_QUERY`, `ORG_SHOW_SUBALL`, `OUTLINE_HIDE_SUBALL`. До projection они дают
  явный `editor-mx-message` «команда ещё не перенесена; буфер не изменён» и
  журнал; никакого вызова file-backed Outline repository. Существующие editor
  TODO, planning, properties/ID, clocking, narrow/widen и keymap не ломать;
  org-open-at-point — обязательный последующий parity, а не скрытое обещание
  уже существующего editor-обработчика.
- `app/src/main/res/values/strings.xml`: удалить неиспользуемые `outline_*`,
  ✎/status/pending ресурсы; добавить один временный editor refusal. Общие
  `drawer_open`, Org/M-x descriptions и parser wire names не удалять.

### D. Тесты

- Удалить Outline-only: `app/src/testDebug/.../outline/OutlineScreenRobolectricTest.kt`,
  `app/src/androidTest/.../outline/OutlineScreenTest.kt`, unit
  `OutlineViewModelTest`, `OutlineViewModelBufferTest`, `OutlinePendingCommandTest`,
  `OutlineFaceTextTest`, `OutlineIdLinkTest`, `OutlinePageClampTest`,
  `OutlineStatusTest`; folding store/persistence tests удаляются вместе со store.
- Перенести без ослабления `NarrowingSessionTest`; переписать BufferList/Registry/
  Navigation/Filter, ScreenCodec/NavState/BackRouting, Mx registry/parity, Occur
  unit/instrumented и fakes на новый contract. `AppContainerMirrorKeysTest` удаляется
  вместе с folding-store-only `mirrorLiveKeys`; новые `EditorOnlyNavigationTest`,
  `EditorInitialFocusTest` и force-clean guards в `EditorViewModelBufferTest`
  обязательны. Editor characterization не удалять и не переводить в `@Ignore`.
- Instrumented с direct OutlineRoute/Screen.Outline/fakes:
  `BufferDrawerFlowTest`, `ClocktableScreenTest`, `OccurScreenTest`,
  `OccurVisualTest`, `FileDrawerTest`, `KeysReviewReproTest`,
  `SharedKillRingFlowTest`, Mx buffer/visual tests. Переписать на EditorRoute или
  специальный буфер, удаляя только действительно Outline-only сценарии.

### E. Maestro: удалить или перевести, без нерабочих ссылок на Outline

- **Удалить как Outline-only/временно отсутствующую функциональность:**
  `30b_startup_overview`, `30c_outline_keyboard`, `35_outline_narrow_tap`,
  `36_outline_back_cancels_narrowing`, `38_outline_find`, `39_outline_todo_cycle`,
  `39a_mx_palette`, `39b_mx_schedule`, `39c_mx_gestures`, `96_id_link` (тап-ссылка
  Outline), `106_replace_from_outline`, `109_tags_exclude_inheritance` (org-query
  Outline), `fold_persist`. Финальные editor-замены folding/sparse/link/STARTUP
  обязательны по S-066 после Go.
- **Перевести на прямой Editor, сохранив предметный guard:**
  `30_outline` → editor open/read (+rename файла), `30a_outline_body` → editor body,
  `37_drawer_search`, `40_perf_home_org` (временно без folding),
  `50_narrow_edit`, `65_todo_keywords`/`65b` где есть файловый вход,
  `70_agenda_home`, `80_agenda_edit_refresh`, `86_emacs_capture`,
  `87_emacs_refile`, `88_emacs_export`, `90_editor_large_typing`,
  `95_file_versions`, `97_mx_editor`, `98_id_create` (только editor half),
  `99_occur`, `100_buffers`, `101_occur_find`, `102_editor_find`,
  `103_query_replace`, `105_clocktable`, `107_narrow_reentry`,
  `108_truncate_lines` (только editor), `110_mc_mark_lines`, `111_occur_edit`
  (buffer path; отдельный file fallback остаётся JVM/instrumented).
- Каждый изменённый flow получает R-TRACE комментарии состояния после шагов.
  Fixture-файлы и count-ожидания не менять без отдельного Fixture-Check анализа.

## Описание работы этапа 0

1. Создать/принять S-066 и контракты T-383…T-385; синхронизировать живые docs.
2. Провести read-only инвентарь по чек-листу выше; зафиксировать пробелы и
   классификацию shared vs Outline-only в этом task-файле.
3. Прогнать существующие editor guards до cutover. Добавить чистый JVM
   `OneMiBEditorCharacterizationTest` в `core/editor/src/test/...`: синтетический
   документ ≥1 MiB без нового fixture; byte-exact load/save, windowed edit вне
   окна неизменна, CRLF/BOM/final newline, undo/redo. Тест без wall-clock assert.
4. Записать фактические команды/результаты и известные пробелы (реальные Gboard/
   TalkBack/1 МБ UI относятся к спайку T-385, а не выдаются за уже доказанные).

## Acceptance criteria

- **AC-1.** S-066 accepted; T-383…T-385 существуют и содержат пути, AC, проверки,
  запреты; HANDOFF больше не ожидает compaction.
- **AC-2.** Инвентарь A–E полон: production, navigation/registry/occur/M-x,
  ресурсы, JVM/Robolectric/instrumented и Maestro имеют решение delete/rewrite/keep.
- **AC-3.** Существующие core/editor и профильные app editor guards зелёные;
  новый 1 MiB characterization зелёный и доказывает byte/window/undo инварианты.
- **AC-4.** Ни один production/write-path файл этой задачей не изменён; нет
  удалённых editor guards, `@Ignore`, пользовательских `.org` или новых deps.
- **AC-5.** Проверки и честные SKIP/пробелы записаны ниже; T-384 готов к старту.

## Необходимые тесты

```bash
. scripts/env.sh
./gradlew :core:editor:test
./gradlew :app:testDebugUnitTest \
  --tests 'com.example.andromacs.feature.editor.*' \
  --tests 'com.example.andromacs.feature.occur.*' \
  --tests 'com.example.andromacs.feature.buffer.*' \
  --tests 'com.example.andromacs.ui.navigation.*'
./scripts/check.sh
```

Instrumented baseline перед T-384 (ровно один эмулятор, R-INSTR) запускается
воспроизводимой командой с полным класс-листом:

```bash
CONNECTED_CLASSES='com.example.andromacs.feature.editor.EditorKeysTest,com.example.andromacs.feature.editor.EditorScreenStateTest,com.example.andromacs.feature.editor.EditorTouchSelectionTest,com.example.andromacs.feature.editor.EditorWindowedScrollTest,com.example.andromacs.feature.editor.EditorWindowedNarrowedTest,com.example.andromacs.feature.editor.EditorMultiCursorTest,com.example.andromacs.feature.editor.EditorMultiCursorWindowedTest,com.example.andromacs.feature.editor.EditorMxCommandsTest,com.example.andromacs.feature.editor.EditorFindReplaceTest,com.example.andromacs.feature.editor.EditorNarrowedYankTest,com.example.andromacs.feature.editor.EditorMarkKillRingTest'
ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class="$CONNECTED_CLASSES"
```

Фактический результат сопровождается счётчиком tests/failures/skips и путём
`app/build/outputs/androidTest-results/connected/debug/TEST-andromacs_test(AVD) - 15-_app-.xml`
(имя AVD может отличаться, путь к фактическому XML обязателен). Обязательный
класс в SKIP не является зелёным. Точечные Maestro 00,50,90,97,99,100,102,103,
107,110,111 переносятся в T-384 после переписывания; этап 0 не выдаёт старый
Outline-сьют за доказательство editor-only.

## Dogfood-чек-лист

Не применимо: docs + чистый JVM characterization, production APK не меняется.

## Риски и запреты

- Пропущенный consumer удалённого класса → inventory grep по всему `app/src`,
  затем compile/check T-384; не оставлять unreachable fallback.
- «Временный регресс» как повод удалить editor guard → запрещено S-066 §4.4.
- Огромный synthetic fixture → генерировать в памяти, не коммитить 1 МБ файл.
- Не запускать release, не менять Rust, save-pipeline, fixtures или соседние фичи.

## Зависимости и сложность

- От: accepted P-012/S-066. На: T-384. Оценка: M.

## Затронутые файлы этапа 0

- `docs/specs/S-066-editor-only-org-buffer.md`
- `docs/tasks/T-383…T-385-*.md`, STATE/BACKLOG/HANDOFF/P-012
- `core/editor/src/test/java/com/example/andromacs/core/editor/OneMiBEditorCharacterizationTest.kt`

## Проверки (факт)

- `OneMiBEditorCharacterizationTest`: первый авторский прогон нашёл ошибку самого
  теста (absolute `textBuildCount` уже включал явные round-trip `toBytes`); страж
  исправлен на before/after baseline, nullable undo/redo проверки уточнены.
  Повтор: **2/2 PASS**; никакого production-дефекта этот red не показывал.
- `./gradlew :core:editor:test` — **481/481 PASS, 0 skipped** (XML aggregate).
- Профильный `:app:testDebugUnitTest` editor/occur/buffer/navigation — SUCCESS;
  последующий полный `./scripts/check.sh` — **SUCCESS** (Rust, полный JVM,
  app JVM **1612/1612 PASS**, lint, assembleDebug; XML aggregate).
- Instrumented baseline 11 Editor-классов: **126/126 PASS, 0 failed/skipped** на
  emulator-5554, XML `app/build/outputs/androidTest-results/connected/debug/
  TEST-andromacs_test(AVD) - 15-_app-.xml`. Первый короткий background-запуск был
  остановлен таймаутом harness; следующий батч дал известный environmental п.27
  testing-flaky (пустой failure/Process crashed на первом тесте). После холодного
  перезапуска AVD полный тот же класс-лист зелёный — продуктовый FAIL не скрыт.
- Gboard/TalkBack/handwriting и реальный 1 МБ UI здесь не заявляются: это
  обязательная матрица T-385. Сужение на 1 МБ доказывает профильный
  `EditorWindowedNarrowedTest`; новый core test честно назван window-containment,
  а не narrowed VM test (m-2 ревью).
- Независимое ревью [круг 1](../reviews/S-066-stage0-review.md):
  **0 blocker/2 major/2 minor**; M-1/M-2/m-1/m-2 исправлены. [Круг 2](../reviews/S-066-stage0-review-round2.md)
  — **PASS 0/0/0**. Финальный `./scripts/check.sh` после правок — SUCCESS.
- RAM-наблюдение: free 81% до AVD, 67% после baseline — устойчивого <15% нет;
  контур оставлен тёплым для T-384.

## Самопроверка AC

- AC-1: S-066 accepted, T-383…T-385 и HANDOFF обновлены после compaction.
- AC-2: инвентарь A–E + m-1 review включает все production/test/flow consumers.
- AC-3: core 481/481, app JVM 1612/1612, connected 126/126, новый 1 MiB 2/2.
- AC-4: diff содержит только docs и новый core test; production/write-path,
  fixtures и существующие guards не изменены/не удалены, `@Ignore` не добавлен.
- AC-5: команды, XML, environmental rerun, пробелы T-385 и ревью записаны;
  T-384 переведён in-progress. Круги реализации: 1 (primary Kimi K3.1 Pro);
  ревью: 2 круга, все находки закрыты.

## Точка возобновления

T-383 закрыт. Production-код не изменён, база зелёная. Текущая задача —
[T-384](T-384-editor-only-cutover.md): сначала навигационные red/green guards и
замена shared loader/NarrowingSession, затем полный cutover по инвентарю A–E.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-12 | Создано после accepted P-012 и compaction; круг 1, модель primary Kimi K3.1 Pro |
