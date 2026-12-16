# T-388: Folding, sparse и structural parity в editor-only

- **ID:** T-388
- **Статус:** `done` (закрыта вместе с T-398 — R-REVIEW-IND круг 4 PASS
  0/0/0; фиксы пятого круга ушли в [T-398](T-398-hidden-yank-mc-windowed-scroll.md)
  по R-ESC, обе задачи слиты в `main` одним пакетом)
- **Milestone:** M87 (S-066, этап 4b)
- **Спека/ADR:** [S-066](../specs/S-066-editor-only-org-buffer.md) §3/§5/§6,
  [ADR-0027](../adr/0027-editor-only-visible-projection.md)
- **Движок (R-ENGINE):** `нативно/Kotlin + существующий Rust parser`;
  Emacs-sidecar сохраняет текущую org-query/capture/refile/export роль.
- **Зависимости:** от T-387; на T-389.

## Цель и текущая база

Закрыть временные пробелы T-384: folding/sparse/reveal, STARTUP/persistence, ссылки и
структурные команды работают прямо в Editor, без отдельного Outline.

Текущие примитивы:

- `core/parser/.../FoldingState.kt`: `FoldingKey(startLine,level)`, collapsed/toggle/
  collapseAll/expandAll/visible.
- `OutlinePresentation.kt`: `OutlineTree.flatten`; `StartupFolding.kt`;
  `FoldingStatePersistence.kt` (`andromacs-folding.el`); `OrgDocument.kt`.
- `app/.../feature/mx/MxCommands.kt`: ORG_CYCLE/ORG_MATCH_SPARSE_TREE/ORG_QUERY/
  ORG_SHOW_SUBALL/OUTLINE_HIDE_SUBALL зарегистрированы, но `EditorScreen.kt:2151–2156`
  сейчас даёт `editor_mx_not_ready`.
- `core/keys/.../Keymap.kt` + `Keymaps`; parity guard `EditorKeymapParityTest`.

## Файлы

- `core/parser/.../FoldingState.kt`, `StartupFolding.kt`, `FoldingStatePersistence.kt`
  только при необходимости расширения anchors/persistence; semantics сохранить.
- `app/src/main/.../feature/editor/EditorScreen.kt`, `EditorViewModel.kt`, узкие
  `EditorFolding.kt` (folding + sparse-контроллеры), `EditorOrgLink.kt` (org-open-at-point),
  `EditorOrgSubtree.kt` (команды поддерева), `EditorFoldingStore.kt`, `EditorSparseDialog.kt`,
  `EditorOrgLinkDialog.kt`, `EditorPropertyDialog.kt`; `feature/mx/MxCommands.kt`,
  `EditorKeys.kt`, `StateVisibleProjectionAdapter.kt` (маппинг absolute↔visible);
  `core/keys/.../Keymap.kt` + `Keymaps`; wiring — `app/AppContainer.kt`, `ui/AppRoot.kt`.
- Тесты `core/parser/.../FoldingStateTest.kt`, `FoldingStatePersistenceTest.kt`,
  `StartupFoldingTest.kt`, `OutlineTreeTest.kt`; app `MxCommandsTest`,
  `EditorKeymapParityTest`, JVM `EditorFoldingTest`, `EditorViewModelFoldingRevealTest`,
  `EditorViewModelSparseTest`, `EditorViewModelStructuralTest`, `EditorOrgLinkTest`,
  `EditorViewModelOpenAtPointTest`, `EditorViewModelOrgQueryTest`; instrumented
  `EditorFoldingProjectionTest`, `EditorSparseProjectionTest`, `EditorStructuralEditTest`,
  `EditorOrgQueryProjectionTest` и `EditorOccurNavigationProjectionTest`
  (база `EditorRouteImeTestBase` — реальный InputConnection).
- Изменённые/новые Maestro flows с обязательной R-TRACE.

## Acceptance criteria

- **AC-1.** Tab/Shift+Tab и M-x org-cycle/global cycle на заголовке/в разрешённом Org
  контексте; table и ordinary-editor bindings сохраняются. Decoration вне field, point
  на видимом заголовке, folding не меняет source/dirty/undo. Перед fold обязателен
  `finish composing → exit MC → apply visibility`; следующий live key даёт один видимый
  edit, скрытых активных MC-целей нет.
- **AC-2.** Sparse tree — visibility той же projection; навигация/occur/find к hidden
  match делает targeted reveal и не раскрывает второй диапазон. Перед sparse действует
  тот же composing→MC-exit→visibility порядок; late/hidden MC edit отклоняется до mutation.
- **AC-3.** STARTUP и `.el` folding применяются при open/clean reload; ручные toggles не
  перезаписываются dirty-parse; ambiguous anchors раскрываются; narrowing не сохраняется
  между процессами.
- **AC-4.** Folding anchors пересчитываются по edit deltas + title/level. Parse вне main,
  latest-wins по editCount; обычный ввод не ждёт parser, folding-only не запускает parse.
- **AC-5.** narrow/widen, org-open-at-point, TODO/planning/properties/ID/clocking работают
  от point на текущем EditorBuffer: одна команда = dirty + один undo; диск меняется только
  explicit save. Refile сохраняет существующую семантику. Copy через fold joint копирует
  exact canonical source range включая hidden bytes без «…»; ordinary kill/cut сначала
  reveal+reject. Explicit Org cut/copy публикуют canonical kill и в системный clipboard,
  чтобы yank не импортировал stale external text. Explicit Org delete/move hidden subtree по свежему parse даёт один batch/
  undo, stale parse отклоняется, point/reveal соответствуют ADR-0027 §5.
- **AC-6.** Keymap↔M-x registry parity; временный `editor_mx_not_ready` для перечисленных
  команд удалён. `org-query` передаёт MATCH через `outline/query`, применяет совпадения к
  той же sparse-проекции только для clean и неизменного за запрос буфера; dirty/stale/error
  не меняют её, источник/пустой/truncated результат видны. MC/search/occur/narrowing и
  composition guards T-387 зелёные; fan-out только через общий batch+hidden/stale guard,
  скрытых активных целей после visibility нет.
- **AC-7.** Unit, все именованные ниже instrumented классы, точечные Maestro + check.sh +
  visual light/dark + R-REVIEW-IND + debug deploy зелёные без обязательных SKIP/NOT-RUN.
  Новые flows прогнаны автором до гейта; каждый AC имеет XML/log `build/T-388-*`.

## Проверки

```bash
. scripts/env.sh
./gradlew :core:parser:test :core:keys:test :app:testDebugUnitTest
T388_ORG_GUARDS='com.example.andromacs.feature.editor.EditorFoldingProjectionTest,com.example.andromacs.feature.editor.EditorSparseProjectionTest,com.example.andromacs.feature.editor.EditorStructuralEditTest,com.example.andromacs.feature.editor.EditorOrgQueryProjectionTest,com.example.andromacs.feature.editor.EditorOccurNavigationProjectionTest,com.example.andromacs.feature.editor.EditorFindReplaceTest,com.example.andromacs.feature.editor.EditorNarrowedYankTest,com.example.andromacs.feature.editor.EditorMxCommandsTest,com.example.andromacs.feature.editor.EditorMultiCursorTest'
ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class="$T388_ORG_GUARDS"
./scripts/check.sh
.maestro/run.sh --device emulator-5554 --only 00,<новые-и-затронутые>
```

Новые instrumented классы обязаны включать headline/table/plain Tab contexts, fold/sparse
при composing+MC (observer in composition и same-frame), canonical copy/kill и hidden
subtree delete/move со stale-parse/point/reveal oracles. Mutation каждого guard делает
опубликованную команду красной.

Для новых flows в task добавить письменную трассировку fixture/screen после каждого
состояния; fixture-правки требуют Fixture-Check.

## Запреты

Нет Outline route/read-only UI, second write-path, file-backed structural fallback поверх
dirty EditorBuffer, god-ViewModel, parser-per-point/keystroke и скрытого widen.

## Dogfood-чек-лист

1. Tab/Shift+Tab на `home.org`, включая последнюю задачу без подзадач → тело скрывается
   до конца поддерева/файла, заголовок остаётся; dirty/undo не меняются. После
   touch-scroll/C-v/M-v «…» остаётся на конце своего заголовка, без старых точек на экране.
   **ПОДТВЕРЖДЕНО владельцем 2026-12-15: «fold работает. подтверждаю.»**
2. Sparse/search → targeted reveal, ordinary typing после него безопасен. `TAB` на
   совпавшем или найденном через isearch заголовке локально показывает/скрывает его тело,
   не снимая sparse и не раскрывая соседние ветки.
   **ПОДТВЕРЖДЕНО владельцем 2026-12-15: «подтверждаю пункт 2».**
   `org-cycle` учитывает фактическую sparse-видимость и локально раскрывает/скрывает subtree;
   pre-folded match с «…» и isearch headline reveal приняты вместе с остальным п.2.
3. Переоткрыть файл → STARTUP/ручные folds восстановлены по правилам.
   **ПОДТВЕРЖДЕНО владельцем 2026-12-15: «3 - ok».**
4. TODO/planning/property под point → dirty + один undo, до save диск неизменен.
   **ПОДТВЕРЖДЕНО владельцем 2026-12-15: «4 - ok».**
5. Ссылка/narrow/widen/M-x → единый point и отсутствие отдельного Outline.
   **ПОДТВЕРЖДЕНО владельцем 2026-12-15: «подтверждаю».**
6. При MC и активном composing запросить fold/narrow/sparse → после terminal MC выходит,
   скрытых целей нет, следующий ввод меняет только один видимый source range.
   **ПОДТВЕРЖДЕНО владельцем 2026-12-15: «6 - ok».**

## Точка возобновления

Ветка `task/T-388`, круги 1–11 закоммичены (`a03cac06` — hidden edits/MC/store);
app JVM **1570/1570**, folding+sparse device **22/22**, Maestro regression **8/8**,
`check.sh` SUCCESS. Контрольный connected насчитал **760**, одиночный Agenda
DEADLINE FAIL → targeted PASS на том же AVD (testing-flaky п.54).
[R-REVIEW-IND round 5](../reviews/T-388-review-round5.md) — **FAIL 1/2/0**:
ordinary yank через hidden region; hidden MC motion + NEW offsets против OLD ranges;
windowed scroll смешивает visible/source lines. Пятикратный лимит исчерпан:
шестой круг по T-388 не запускается. Владелец 2026-12-16 выбрал новую задачу
+ R-ESC: [T-398](T-398-hidden-yank-mc-windowed-scroll.md) вёл три оставшихся
класса на ветке `task/T-398` до её PASS (круг 4, 2026-12-16). Осознанные
остатки круга 4:
сканер лиц работает по видимому тексту — строка сразу после стыка может получить
чужой контекст (список/таблица через разрыв); пакетные правки (occur-edit, MC
fan-out) не сдвигают якоря до debounce-парса; Enter внутри строки свёрнутого
заголовка раскрывает узел (консервативно, FR-15).

Промежуточный dogfood-APK после исправления sparse-local `org-cycle` собран на
чистом `22b345d8` (2026-12-15): `:app:assembleDebug` SUCCESS, копия в
`~/all/small-proj/`, sha256 совпадает; факт и ограничения — в
[реестре](../history/deployments.md). Полный app JVM 1529/1529, sparse + folding
device 20/20; пункты Dogfood 1–6 подтверждены владельцем. Этот деплой не закрывает AC-7
и не заменяет оставшиеся гейты.

**Закрыта 2026-12-16:** T-398 — R-REVIEW-IND круг 4 PASS 0/0/0
([отчёт](../reviews/T-398-review-round4.md)); обе задачи слиты в `main`
fast-forward (`b99a13e6`), финальный debug-деплой —
[реестр](../history/deployments.md). Остатки круга 4 выше остаются осознанными
(вне AC, без заведённых задач); полный milestone-гейт M87 — T-389.

Старт после T-387 done. Полный гейт и владельческий AC-7 — только T-389.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-12 | Создан контракт после GO T-385; primary Kimi K3.1 Pro |
| 2026-12-15 | **Круг 1 — ядро folding (ветка `task/T-388`):** чистая модель `EditorFolding`/`EditorFoldingController` (anchors из парса, edit-delta сдвиг ключей, reconcile по title/level — FR-15); парс вне main с identity-кешом и дебаунсом 300 мс (`perf.editor.org_parse`), typing не ждёт парсер; `projectionVisibleRanges` вычитает скрытые поддеревья — runs поверх T-387 без rebase; `org-cycle` (Tab/M-x) с порядком composing→MC→visibility и point на видимом заголовке; Tab сохраняет таблицу/обычный ввод, в mc — обычный ввод; глобальный цикл (Shift+Tab/M-x `org-global-cycle`), `org-show-suball`/`outline-hide-suball` — заглушки сняты; STARTUP + `.el`-персистентность (`FileEditorFoldingStore`, пустая запись бьёт STARTUP — S-046 FR-4); undo/redo — дебаунс-reconcile. Тесты: `EditorFoldingTest` (anchors/reconcile/lineEdit/runs/cycle/persist, 13), `EditorKeymapParityTest` с TAB/S-TAB — зелёные (20/20); `:app:compileDebugKotlin` зелёный. **Осталось на следующие круги:** decoration «…» (FR-3), sparse tree + targeted reveal (AC-2), структурные команды/canonical copy/hidden delete (AC-5), STARTUP-dirty-parse тесты, instrumented 4 класса + Maestro + visual; ORG_MATCH_SPARSE_TREE/ORG_QUERY ещё `not_ready` |
| 2026-12-15 | **Круг 2 — decoration «…» (FR-3):** VM `foldedHeadlineLineEnds()` — концы строк свёрнутых заголовков (абсолютные LF-offset'ы); `EditorFolding.fieldLocalOffset` маппит абсолютный offset в локальный через runs проекции (заголовок, скрытый свёрнутым родителем, → null — декорируется только внешняя свёртка); экран рисует три точки-«…» в существующем слое `decorator.drawWithContent` (block-cursor/MC-регионы) — **вне буфера поля**, ни одного символа в тексте, cursor/tap/окно не сдвигаются; цвет — `onSurfaceVariant` темы. Тест `fieldLocalOffsetMapsThroughVisibleRuns`. **Visual light/dark** (Maestro 00+30a PASS → Shift+Tab → скриншоты; распознано субагентом deepseek-v4.1-flash): редактор demo.org, `* TODO Задача два` свёрнут (тело и `** Подзаголовок` скрыты), три серые точки в конце строки, наложений нет; вертикальный блок слева от «Готово.» — штатный block-cursor S-047 FR-5. Артефакты: `build/t388-c2/fold-light.png`, `fold-dark2.png`. Побочно: на «Диагностике» виден `perf.editor.org_parse — вызовов: 1`. **Осталось:** sparse + targeted reveal (AC-2), структурные команды (AC-5), instrumented 4 класса + финальный гейт; ORG_MATCH_SPARSE_TREE/ORG_QUERY ещё `not_ready` |
| 2026-12-15 | **Круг 3 — sparse + targeted reveal (AC-2, JVM-часть):** `EditorSparseController` — visibility-проекция того же EditorBuffer, не второй outline: query (подстрока заголовка, бывшая семантика OutlineFilter) оставляет совпадения + цепочку предков, всё остальное вычитается из `projectionVisibleRanges` через `SourceRange`; пустой результат даёт один caret-position (`VisibleProjection` принимает пустой run), blank query снимает sparse. `jumpToLine` при активном sparse делает targeted reveal — добавляет целевую строку и её ancestors, не раскрывает второй диапазон; dirty-parse сохраняет валидные reveal-строки. M-x `org-match-sparse-tree`: диалог запроса (`sparse-input/run/cancel`), перед применением — `finishComposition` → выход MC, временный `not_ready` снят (ORG_QUERY остаётся), dirty/undo/source не меняются. One-shot notice «нет совпадений» из VM (`sparseNotice`, token). Тесты: `EditorFoldingTest` (+5: sparse/reveal/reparse), `EditorViewModelSparseTest` (4: runs/hidden, dirty/undo, no-match notice). `:app:testDebugUnitTest` — зелёный. **Осталось:** instrumented sparse/MC/composition guards, Maestro + visual sparse, структурные команды AC-5, финальный гейт; ORG_QUERY ещё `not_ready` |
| 2026-12-15 | **Круг 4 — Tab на устройстве, reveal, структурный паритет (AC-1/2/4/5, FR-4/5/6/12/13/14/15; сессия OpenCode после Codex):** instrumented-тесты нашли, что **Tab без модификаторов не доходил до keymap** (`onPreviewKeyEvent` пропускал голые клавиши в поле) — биндинг круга 1 работал только в JVM-тестах карты. Теперь связанная в карте голая клавиша идёт в Keymap; Tab-как-ввод — через `editSource` (правку поля извне сессия отбрасывает как stale); M-x org-cycle вне заголовка сообщает и не правит буфер. **Targeted reveal:** `projectionReveal`, `revealNavigationTarget` (в `applyJump`, для оконного пути тоже) и `foldedInto`/`revealLines` раскрывают ровно то, чего касается выделение или цель — fold и sparse; narrowing не расширяют. `keepPointVisible` после каждой смены видимости ставит point на видимую позицию: до этого следующий live key после Shift+Tab/sparse получал reveal+reject (нарушение «следующий live key = один видимый edit»). **Якоря по edit deltas (AC-4):** `applyEdit` двигает и якоря, и ключи; правка заголовка в одну строку не раскрывает свёрнутый узел (раньше раскрывала), вставка целых строк в начале заголовка уезжает вместе со свёрткой; парс перезаписывает title-эталон, якорь не мигает до парса. Sparse — Emacs parity: дерево задаётся командой один раз и на наборе не пересчитывается (строка под курсором не исчезала бы иначе), строки следуют за правками; первый запрос без совпадений не публиковал смену видимости (флаг `changed` сравнивал пустые множества). **Паритет:** `C-x n s` / `C-x n w`; `org-open-at-point` (M-x и `C-c C-o`) — internal/file/`id:` (индекс Room)/external, цель раскрывается, внешняя ссылка показывается и копируется, не открывается; `org-cut/copy/move-subtree` — явные команды по parse текущей версии, отказ `STALE_PARSE`, один undo, point/reveal по ADR-0027 §5; `org-set-property` — правка живого буфера одним изменением (диалог «свойство/значение»), экран Properties остаётся для повестки. **Экран через проекцию:** «origin + local» (визуальные C-n/C-p, подсветка find/replace, fake-курсоры MC, date picker) неверен после первого стыка — теперь `field.absoluteOffset/visibleOffset/visibleRange`; M-w берёт канонический регион VM (маппинг поля на стыке даёт другую сторону разрыва). Гонка баннера «нет совпадений» (эффект закрытия диалога стирал флаг в том же кадре, что и заметка) закрыта. Store свёрток инжектится из AppRoot — маршрут без него (тесты) не пишет файл устройства. Тесты: JVM — `EditorFoldingTest` (+12), `EditorViewModelFoldingRevealTest` (10), `EditorViewModelSparseTest` (+1), `EditorOrgLinkTest`, `EditorViewModelOpenAtPointTest` (7), `EditorViewModelStructuralTest` (13), `EditorKeysTest` (+2), реестр 52 команды; `:app:testDebugUnitTest` зелёный. **Instrumented 107/107** — `EditorFoldingProjectionTest` (9), `EditorSparseProjectionTest` (7), `EditorStructuralEditTest` (10), `EditorMxCommandsTest` (22), регрессии `EditorKeysTest`/`EditorMarkKillRingTest`/`EditorFindReplaceTest`/`EditorMultiCursorTest` (`build/t388-c4-instr-10.log`); база `EditorRouteImeTestBase` печатает при таймауте текст поля, выделение, флаги и журнал процесса. Уроки — [lessons.md](../lessons.md), раздел T-388. **Осталось:** `org-query` ещё `not_ready` (AC-6), instrumented occur-навигация, Maestro + visual, `check.sh`, R-REVIEW-IND, merge в main, деплой |
| 2026-12-15 | **Dogfood-фикс пункта 1 — лист с телом и последняя задача файла:** владелец нашёл, что Tab сворачивал только родителей с подзадачами. Корень: `anchorsOf()` создавал anchor по `children.isNotEmpty()`, хотя скрываемый диапазон уже задан как `[startLine + 1, subtreeEndLine)`. Теперь anchor есть у любого заголовка с содержимым после его строки (`endLine > startLine + 1`), включая leaf и EOF; пустой заголовок остаётся no-op, S-066 FR-3 уточнён по Emacs parity. Регрессионные JVM + real-field тесты последней leaf-задачи воспроизвели дефект RED → GREEN; полный app JVM **1527/1527**, `EditorFoldingProjectionTest` **9/9**. Global cycle и structural-move ожидания обновлены под fold тела листьев |
| 2026-12-15 | **Dogfood-фикс decoration при прокрутке:** владелец нашёл, что после touch-scroll/C-v/M-v «…» остаётся на старой экранной позиции вместо конца своего заголовка. Корень: decorator статичен и текст внутри него скроллится; block-cursor/MC прибавляли `top = -scrollState.value`, а fold decoration рисовал `midY` без `top`. Теперь у всех decorations один viewport translation; S-066 FR-3 и Dogfood п.1 уточнены. Пиксельный real-field репродьюсер touch-scroll: RED (точка осталась при scroll=3546 после ухода заголовка) → GREEN; `C-v` покрыт тем же oracle. Полный app JVM **1527/1527**, `EditorFoldingProjectionTest` **11/11**. Урок — [lessons.md](../lessons.md), раздел T-388 |
| 2026-12-15 | **Dogfood 2 FAIL — локальный `org-cycle` внутри sparse/после isearch:** владелец подтвердил, что query находит matches, но `TAB`/unfold не показывает тело ни совпавшей, ни найденной через isearch задачи. Корень по коду: `projectionVisibleRanges()` объединяет независимые `folding.hiddenRanges + sparse.hiddenRanges`; `orgCycle()` меняет только первый набор, поэтому sparse-маска продолжает скрывать body. Контроль на **GNU Emacs 31.1 / Org 9.8.7** (batch, реальные `org-match-sparse-tree` + `org-cycle`): match body исходно HIDDEN → первый `TAB` VISIBLE → второй `TAB` HIDDEN, соседние sparse-ветки не раскрываются. `org-reveal` на hidden body + последующий `TAB` даёт тот же локальный цикл. Следовательно, нужен sparse-local reveal при unfold и его возврат при повторном fold, а не снятие всего sparse и не no-op. Код в проверке не менялся |
| 2026-12-15 | **Dogfood 2 fix — sparse-local `org-cycle`:** `EditorSparseController.hasHiddenSubtreeLines` определяет направление по фактической видимости тела; при скрытом теле `revealLines` раскрывает только subtree (и обычный fold, если он уже стоял), повторный collapse вызывает `hideSubtreeLines`, убирая local reveals тела, но оставляя headline, matches/ancestors и другие targeted reveals. Обычный folding вне sparse не меняется; persist вызывается только при реальной смене folding keys. RED → GREEN: JVM match binary cycle + partial targeted reveal многострочного тела; real-field `TAB` на pre-folded match с «…» и `isearch → org-cycle` на найденном заголовке. Полный app JVM **1529/1529**, device `EditorSparseProjectionTest` + `EditorFoldingProjectionTest` **20/20**. S-066 FR-4 и Dogfood п.2 обновлены; ожидается ретест владельца |
| 2026-12-15 | **Круг 5 — `org-query` в той же sparse-проекции (AC-6):** M-x больше не возвращает `not_ready`; EditorRoute передаёт VM текущий EmacsEngine, MATCH идёт через `outline/query` с общим таймаутом 3 с и явными Loading/Results/Unavailable/Failed/Dirty/Stale. Ответ применяется только к clean identity буфера, начавшего запрос, с повторной проверкой после off-main parse; каждый `OutlineItem` сверяется с живым parse по startLine/level/title, любая рассинхронизация сохраняет прежнюю проекцию. Совпадения + ancestors идут через `EditorSparseController.applyEngineMatches`; поздний parse НЕ трактует MATCH как substring, targeted reveal/cycle и dirty/undo/source guards общие. Диалог помечает «Результаты (Emacs)», показывает пустой/truncated исход и ошибки без второго списка/Outline. OQ-S050-1 закрыт, S-050/S-066 уточнены. Проверки: полный app JVM **1537/1537** + `:core:emacs:test` (`build/T-388-org-query-jvm.log`); instrumented **55/55** — новый `EditorOrgQueryProjectionTest` (2, real field + dirty save-first) и sparse/folding/structural/M-x регрессии (`build/T-388-org-query-instr-all.log`). Два первых красных запуска относились к самому тесту (нет focused InputConnection; виртуальный EOF сохраняет финальный `\n`), продукт не менялся; финальный прогон зелёный. **Осталось:** instrumented occur-навигация, Maestro + visual, `check.sh`, R-REVIEW-IND, merge и финальный деплой |
| 2026-12-15 | **Круг 6 — occur → скрытая цель на реальном поле (AC-2):** новый `EditorOccurNavigationProjectionTest` (2) гоняет производственный путь `OccurViewModel.jumpTo` → `OccurNavigation` → смену `initialStartLine` в существующем EditorRoute. Цель внутри fold раскрывается, точка встаёт на начало source-строки; при активном sparse добавляются только target + ancestors, остальные ветки и второе тело остаются скрытыми. BufferRegistry проверяет полный source неизменным, clean/undo не меняются. Production-код не потребовался. Полный набор именованных guard-классов T-388 + org-query/occur — **92/92** на `emulator-5554` (`build/T-388-c6-guards-instr.log`). **Осталось:** Maestro + visual, `check.sh`, R-REVIEW-IND, merge и финальный деплой |
| 2026-12-15 | **Круг 7 — Maestro + visual и найденный clipboard-дефект:** новая фикстура `zz-t388.org` и flows **112/113** с R-TRACE покрывают local/global folding, substring sparse + blank reset, НАСТОЯЩИЙ Emacs `org-query LEVEL=2` → Alpha + Beta/Gamma, property, move/copy/cut + один undo. 112 PASS дважды (dark/light, `build/T-388-maestro-c7-7.log`, `build/T-388-maestro-c7-light.log`), 113 PASS (`build/T-388-maestro-c7-9.log`). Flow нашёл продуктовый дефект: `org-copy-subtree` писал только kill ring, а `C-y` мог импортировать старый system clipboard. RED `orgCopySubtree_publishesTheKill…` (`build/T-388-copy-clipboard-red.log`) → fix: cut/copy публикуют canonical head в system clipboard, move не затронут; `EditorStructuralEditTest` **11/11** GREEN (`build/T-388-copy-clipboard-green.log`). Полный app JVM **1537/1537** (`build/T-388-c7-jvm.log`). Visual light/dark — `build/t388-c7-org-query-{light,dark}.png`: источник и 2 совпадения читаются, диалог/кнопки без наложений. Отладка самого flow (не продуктовых откатов): селекторы по описаниям команд вместо совпадения с M-x input, drawer filter вместо scroll, isearch для point, hideKeyboard перед отрицательным текстовым assert из-за Gboard clipboard. **Осталось:** `check.sh`, R-PRE-REV, R-REVIEW-IND, merge и финальный деплой |
| 2026-12-15 | **Круг 8 — R-REVIEW-IND round 1 FAIL 0/5/2 → все классы находок закрыты** ([отчёт](../reviews/T-388-review-round1.md)): (M-1) identity guard после КАЖДОГО suspend parse в cycle/global/hide/sparse/initial/occur/local links + debounce; stale не пишет projection/point, occur-тест отделяет selection самого typing. (M-2) copy получает тот же post-parse guard, что cut/move, stale не трогает ring/clipboard. (M-3) applyMxEdit восстанавливает точный NEW line span из одиночного MxEditSpan либо common-prefix/suffix для property/planning/ID/clock/replace; trailing LF не захватывает следующую строку. (M-4) cut/move не помечают surviving NEW indices как typed; перед target jump обновляют parse, чтобы ancestors не указывали на старого parent. (M-5) other-file `::*Heading` разрешается read-only load+parse в path+line, без второго live/write buffer. m-1 — `[from,to)` на границе строки в forward/reversed; m-2 — per-VM ordered folding saves + process-wide Mutex read-modify-write store. **Memory:** full connected обнаружил настоящий 1MiB+ PSS-регресс от initial folding; теперь default/expanded load вообще не парсит OrgDocument, а STARTUP читается прямым packed-lines scan без whole-text copy/Sequence. Production 1MiB+ снова зелёный (`build/T-388-memory-direct-scan-both.log`), State-spike **2/2** зелёный (`build/T-388-memory-spike-direct-scan.log`); 400k меняет stage вокруг прежнего бюджета — известный T-394/testing-flaky п.50, без retry/skip. Полный connected насчитал **757** (новый EXPECTED_TOTAL), других падений нет. Финальные прогоны: app JVM **1547/1547** (`build/T-388-review1-full-jvm.log`), именованные device guards **93/93** (`build/T-388-review1-fixes-instr.log`), structural после последней дельты **11/11**. **Осталось:** финальный `check.sh`, R-REVIEW-IND round 2, merge и деплой |
| 2026-12-15 | **Круг 9 — R-REVIEW-IND round 2 FAIL 0/2/1 → координаты и content identity закрыты** ([отчёт](../reviews/T-388-review-round2.md)): (M-3) `MxLineTouch(current,previous)` несёт OLD и NEW line spans. Insertion имеет пустой OLD span, поэтому OLD folded child/retained match сдвигается, а не попадает в раздутый NEW touched range; exact `MxEditSpan` обрабатывается без document scan и идёт перед legacy foldingTouch. Отдельные флаги различают сдвиг sparse, публикацию inserted lines и exact cut/move remap. Тесты: property над folded child (до/после parse), property над sparse match, planning/ID/clock идут тем же путём. (M-4) `onSubtreeCut` выбрасывает удалённые retained/revealed lines и сдвигает только нижние; `onSubtreeMove` переносит обе sibling-группы с их содержимым. Fresh parse перед target jump использует новых ancestors. Тесты: удаление matched parent, move matched parent, удаление subtree с прежним targeted reveal + исходные формы. (m-3) добавлены held-parse cycle/global/hide, debounce, STARTUP initial, local link; screen stale outcome не меняет clipboard; `EditorFoldingStoreTest` — два instance/два release order на общем файле. **Проверки:** app JVM **1557/1557** (`build/T-388-review2-full-jvm.log`), device guards **94/94** (`build/T-388-review2-guards-instr.log`); Maestro regression **8/8** (`build/T-388-maestro-regression.log`). EXPECTED_TOTAL=758. **Осталось:** финальный `check.sh`, R-REVIEW-IND round 3, merge и деплой |
| 2026-12-15 | **Круг 10 — R-REVIEW-IND round 3 FAIL 0/4/0 → deletion/point/reload/persistence закрыты** ([отчёт](../reviews/T-388-review-round3.md)): (M-6) generic sparse edit сначала УДАЛЯЕТ OLD deleted retained/revealed lines, затем сдвигает survivors; ordinary delete после reveal+retry оставляет только NEW line под caret, а не Delta/body. (M-7) `keepPointVisible` больше не возвращает сразу `last` для `candidate > last`: общий gap-код отступает за trailing LF, иначе point оказывался в начале скрытой строки и Tab писал в тело. Real-field тест `tabAfterSparseFromAFarHiddenPoint…` подтверждает local cycle без dirty. (M-8) `KEEP_THEIRS` — clean external reload: cancel parse, clear identity cache, reset folding/sparse/notice, затем initial folding уже по новому буферу. Тест одновременно содержит старые fold + sparse. (M-9) persistence v2 хранит `(startLine level "title")`; `applyLoaded` требует title для persisted key и reconcile проверяет его. Legacy v1/partial без title читается, но fail-open, не сворачивает другой headline. S-046 обновлена; round-trip/escaped title + same-title/missing-title/legacy тесты зелёные. Финальный connected: **758/758 полнота**, одиночный Agenda picker `mInputShown=false` на втором AVD → тот же сценарий PASS на том же AVD (`build/T-388-agenda-picker-rerun.log`, testing-flaky п.54), FAIL не выдаётся за PASS. Новый sparse point test → EXPECTED_TOTAL=759. **Проверки:** app JVM **1560/1560** (`build/T-388-review3-full-jvm.log`), device guards **95/95** (`build/T-388-review3-guards-instr.log`). **Осталось:** финальный `check.sh`, R-REVIEW-IND round 4, merge и деплой |
| 2026-12-15 | **Круг 11 — R-REVIEW-IND round 4 FAIL 1/3/2 → hidden edits/MC, EOF move, async links и store policy закрыты** ([отчёт](../reviews/T-388-review-round4.md)): (B-1) общий `onProjectionEdit` отклоняет non-empty edit вне одного visible run и сначала делает reveal; ordinary Tab через fold joint на real field оставляет source/clean/undo нетронутыми. (M-10) swap последнего sibling без final newline вставляет separator и переносит отсутствие final newline на moved block; LF+CRLF byte-exact undo. (M-11) marking отбрасывает hidden fold/sparse targets, а общий `applyMcEdit` до history/source mutation проверяет edits и конечные cursor positions по полному документу; edit-window/off-screen и narrowing/EGV не ограничены сверх прежних правил. (M-12) other-file heading после load/parse и ID после resolve проверяют исходный buffer identity; gated stale тесты fail-closed. (m-4) newline внутри folded headline синхронно раскрывает узел до 300 ms parse. (m-5) восстановлены 1 s coalescing, `MainActivity.onStop → BufferRegistry.flushFolding`, GC по Room index и temp+ATOMIC_MOVE; отдельно проверены failed-write preservation и cancellation/flush race. **Проверки:** app JVM **1570/1570** (`build/T-388-review4-full-jvm-final.log`), folding+sparse device **22/22** (`build/T-388-review4-device.log`), `check.sh` **SUCCESS** (`build/T-388-final-check-round5.log`). EXPECTED_TOTAL=760. Контрольный connected: **760 полнота**, одиночный Agenda DEADLINE picker FAIL → тот же сценарий PASS на том же AVD (`build/T-388-agenda-deadline-rerun.log`, testing-flaky п.54), остальные фазы зелёные; FAIL не выдаётся за PASS. **Осталось:** R-REVIEW-IND round 5 (последний), merge и деплой |
| 2026-12-15 | **Круг 12 — R-REVIEW-IND round 5 FAIL 1/2/0, СТОП по лимиту** ([отчёт](../reviews/T-388-review-round5.md)): прежние M-10/M-12/m-4/m-5 и исходные fixtures закрыты, но класс B-1 ещё включает ordinary yank/M-y через hidden region; M-11 включает unguarded `mcMove` и сравнение NEW cursor offsets с OLD ranges; новая M-13 — visible/source line arithmetic в windowed scrolling. Код после отчёта НЕ менялся. Пять кругов исчерпаны: merge/деплой/шестой ревью-круг остановлены. **Решение владельца 2026-12-16:** новая [T-398](T-398-hidden-yank-mc-windowed-scroll.md) + R-ESC; T-388 blocked до её PASS |
