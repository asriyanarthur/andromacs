# Независимое ревью пакета T-376 (chunked-scroll + рецентр окна после widen)

- **Дата:** 2026-12-11
- **Ревьюер:** независимый, свежий контекст (R-REVIEW-IND, docs/15-agent-workflow.md
  § «Роли и исполнение»); историю реализации и объяснения автора не читал,
  у автора не запрашивал.
- **Диапазон:** рабочее дерево против HEAD `4d48211`; патч
  `build/review-t376/t376.patch` (~1108 строк, 9 файлов).
- **Метод:** статический анализ кода, тестов и diff; полные файлы читались на
  диске (патч — только дельта). **Сборки/тесты ревьюером НЕ запускались** — shell
  в сессии ревьюера запрещён (`permission.rejected`), эмулятор занят прогоном
  автора (запрет входа). Зелёные/red-прогоны приняты по артефактам автора
  (`build/mutation-t376/check.log`, `m1-red.log`, `m2-red.log`,
  `maestro-targeted.log`) с проверкой скриптов мутаций. Код не правился.
- **Контекст прецедента:** отчёт о фиксе T-162 (`docs/tasks/T-162-…`, § «Отчёт о
  фиксе») — петля `snapshotFlow{scrollState}` ↔ counter-scroll ↔ bring-into-view,
  рассинхрон «новый scroll + старая проекция окна», ратчет 0↔EOF (2196 событий).

## Вход

| # | Материал | Что использовано |
|---|---|---|
| 1 | `docs/tasks/T-376-chunked-scroll-windowed-editor.md` | AC-1/AC-2/AC-3, «Необходимые тесты», «Риски», запреты, DoD |
| 2 | `docs/specs/S-029-windowed-editor.md` | §4 сценарии, FR-2/FR-4/FR-6, §8 edge cases, ред. T-376 |
| 3 | `docs/adr/0020-windowed-editor.md` | §Decision 1/2/4/6 (окно, порог 150 КиБ, скролл/каретка, composing-guard, narrowing) |
| 4 | `build/review-t376/t376.patch` | дельта 9 файлов |
| 5 | `docs/tasks/T-162-window-coords-desync-fix.md` § «Отчёт о фиксе» | root-cause ратчета, инвариант «пара (window, text)» |
| 6 | текущие файлы на диске (read-only) | `EditorScreen.kt` (коллектор 3000–3038, синк-эффект 2284–2449, коррекция 2458–2495, хелперы 3909–3982, `submitText` 1271–1277, `localSelection` 1585–1590), `EditorViewModel.kt` (`onWindowScrolledToLine` 3313, `showWholeFile` 3328, `applyJump`/`widenForJumpOutsideNarrowing` 586–624, `initWindow` 3707, `onSelectionChanged` 2100, `onWindowTextChanged` 753, `publishWindow` 3738, `EditorWindowState` 151), `EditWindowController.kt` (не менялся), тесты JVM/core/instrumented, `EditorScreenTestBase.kt` |
| 7 | `build/mutation-t376/{m1.sh,m2.sh,mutate.py,m1-red.log,m2-red.log,check.log,maestro-targeted.log}` | мутационный контроль и зелёные прогоны автора |

Не читалось (не нужно для независимого ревью): `docs/HANDOFF.md`, `docs/STATE.md`,
`docs/BACKLOG.md`, прочие отчёты `docs/reviews/` (кроме образца формата M86).

---

## 1. Итоговая оценка по AC

| AC | Вердикт | Комментарий (код / тест) |
|---|---|---|
| **AC-1** chunked-scroll без ратчета T-162 | **соответствует**, с замечаниями (находки 1, 2) | Коллектор восстановлен (`EditorScreen.kt:3000-3038`) с атомарной парой `(scroll, window=fieldValueWindow, text, layout, epoch)` в одном `snapshotFlow`-снапшоте; guard эпохи, guard «покоя» `scrollRestPx`, suppression composing/pendingWindowSync/pendingScrollAnchor/несинхронном пропе (`window != latestEditWindow`), дедуп `(topAbs, startLine)`. Точный counter-scroll вниз по старому layout (`dropPx`, 2416-2425), якорная delta-коррекция вверх по новому layout (2458-2495). VM/controller сдвигает чанками только при выходе viewport+margin (`EditWindowController.ensureWindow`, не менялся). Тесты: core 2, JVM VM 3, instrumented 4; мутация m1 (удаление `onWindowScrolledToLine`) → red AC-1. Замечания: классификация scroll/cursor при «утечке» маркера (находка 1) и потеря инерции fling (находка 2). |
| **AC-2** рецентр окна на каретку после widen | **соответствует** | `showWholeFile` (`EditorViewModel.kt:3342-3357`): после `setOuterBounds(null)` — `ensureVisible(EditorWindow(line,line))` по строке каретки + `publishSelection`. Whole-file путь не тронут (при `windowController == null` блок `let` пропускается); focusLost-кейс сохраняется (ранний return только при `window==null && !focusLost`). Тесты `showWholeFile_pointOutsideWindow_recentersOnCursor`, `showWholeFile_pointInsideWindow_stillContainsCursor`; мутация m2 (удаление `ensureVisible`) → red AC-2 (`m2-red.log:108`). |
| **AC-3** прыжок вне сужения снимает сужение | **соответствует** | Решение задокументировано (`widenForJumpOutsideNarrowing` KDoc 605-615: occur whole-file S-041 → прыжок обязан ПОКАЗАТЬ матч, не клампить). `applyJump` (588) + load-path `initWindow` (3710-3712). Buffer/outline-filter не трогаются (только `_narrowing`, `mcExit`, `clearFocus`); журнал `ui.editor.narrow_widen trigger=jump`; идемпотентно (повтор при `window==null` — early return). Тесты: `windowedJump_outsideNarrowing_widensAndCentersOnMatch`, `windowedJump_insideNarrowing_keepsNarrowing`, `wholeFileNarrowedJump_outside_widens`, `loadPath_initialStartLineOutsideNarrowing_widens`. |

**Запреты контракта — соблюдены:**
- `core/editor`-контракты T-156/T-157 **не менялись**: в патче из `core/editor`
  только `src/test/…/EditWindowControllerTest.kt` (+2 теста); `EditWindowController.kt`,
  `EditorBuffer`, `WindowDocument` — вне дельты.
- Whole-file путь < 150 КиБ: синк-эффект в `!windowed`-ветке добавил только сброс
  новых T-376-переменных (`scrollShiftPending/pendingScrollAnchor/scrollRestPx`,
  2330-2333) — `fieldValue`/текст/выборка не трогаются; `submitText` добавил
  `pendingScrollAnchor = null` (в whole-file всегда null — no-op); `showWholeFile`
  для whole-file пропускает `let`. Побайтовый путь правки прежний. Изменение
  narrowing-прыжка для whole-file — это **сам AC-3** (view-only, байты целы,
  тест `wholeFileNarrowedJump_outside_widens`), не регресс editing-пути.
- Соседний код «заодно» не рефакторился: дельта сфокусирована (коллектор,
  counter-scroll, коррекция, widen/jump, тесты, docs).
- Контракт `submitText`/`reportSelection` (инвариант T-162 «пара (window, text)»)
  не изменён: `reportSelection` вне дельты; `submitText` по-прежнему использует
  `fieldValueWindow`/`fieldValueStartOffset`.

---

## 2. Находки

Все находки — **minor**. Blocker/major не обнаружено: ратчет T-162 закрыт
многоуровневой защитой и подтверждён тестами-канарейками; побайтовость и
инвариант «пара (window, text)» сохранены; AC-2/AC-3 покрыты тестами и мутациями.

Условные пометки: **[гипотеза]** — вывод из статического чтения, не подтверждённый
прогоном (shell/эмулятор ревьюеру недоступны).

### 2.1 Minor

#### 1. «Утечка» маркера `scrollShiftPending`: cursor-driven сдвиг через `onSelectionChanged` может быть классифицирован как scroll-driven  · minor

**Где:** `EditorScreen.kt:3035` (коллектор ставит маркер), `2365-2366`
(`scrollDrivenShift = scrollShiftPending && windowShifted && !requestIsNew`),
`2346-2358` (сброс маркера только в no-op-ветке), `1271-1277` (`submitText`
сбрасывает `pendingScrollAnchor`, но НЕ `scrollShiftPending`);
`EditorViewModel.kt:2100-2136` (`onSelectionChanged` делает
`ensureVisible`+`publishWindow`, но НЕ `publishSelection`), `753-870`
(`onWindowTextChanged` — тоже без `publishSelection`), `151-156` + `3738-3754`
(`EditorWindowState` — data class, `publishWindow` всегда присваивает
`_windowState.value`).

**Что не так.** Коллектор ставит `scrollShiftPending = true` перед каждым
`onWindowScrolledToLine(topAbs)` — независимо от того, сдвинет ли VM окно. Если
viewport+margin ещё внутри окна, `ensureVisible` не сдвигает окно, `publishWindow`
присваивает `_windowState.value` **равное** значение (data class) → StateFlow
конфлейтит → рекомпозиции нет → синк-эффект (ключи `text/windowStartOffset/
windowed/selectionRequest/editWindow?.startLine/lineHeightPx/composition`) не
перезапускается → маркер **не сбрасывается** и остаётся `true`.

Следующий cursor-driven сдвиг через `onSelectionChanged` (тап/набор/стрелки поля)
или `onWindowTextChanged` (набор у края) **не публикует** `selectionRequest`
(`requestIsNew == false`). Синк-эффект видит `scrollShiftPending == true &&
windowShifted && !requestIsNew` → `scrollDrivenShift == true` → вместо legacy
counter-scroll + bring-into-view применяется точный counter-scroll + якорная
коррекция, сохраняющая **старую верхнюю строку вьюпорта**, а не позицию каретки.
Коррекция (2458-2495) выполняется после layout и может переопределить
bring-into-view каретки.

**Почему minor, а не major.** (а) Петли/ратчета нет: коррекция одноразовая
(`pendingScrollAnchor = null` после), эпоха и дедуп.guard'ы живы. (б) Для тапа/набора
каретка всегдаwithin видимого вьюпорта (~40 строк), а якорь — верх вьюпорта; они
в пределах одного вьюпорта друг от друга, окно ~400 строк → после сдвига каретка
остаётся видимой, расхождение — суб-вьюпортное позиционирование, не потеря
каретки/байтов. (в) Инвариант T-162 «пара (window, text)» не нарушен. (г) Emacs-
команды (`movePoint`/`publishPoint`) публикуют `selectionRequest` →
`requestIsNew == true` → защищены от misclassification. Затрагивается только
путь `onSelectionChanged`/`onWindowTextChanged` после «холостого» scroll-репорта.

**Сценарий-репродьюсер** (instrumented, `EditorWindowedScrollTest`; эмулятор
ревьюеру недоступен — сценарий для прогона автором/в зоне R-INSTR):

```kotlin
@Test
fun scrollWithinMargin_thenTapShift_keepsCaretInViewport() {
    AppLog.reset()
    setRouteContent(largeText())
    emacsFocusAndHome()                       // каретка abs 0
    // 1) «Холостой» скролл: вьюпорт уходит к нижнему margin окна, но окно
    //    ещё НЕ сдвигается (requiredEnd <= window.end). Коллектор репортит,
    //    scrollShiftPending=true, синк-эффект не перезапускается.
    scrollByPx(12_000f); composeRule.waitForIdle()
    val shiftsAfterScroll = windowRecords()
    // 2) Тап у нижней границы вьюпорта → onSelectionChanged → chunk-сдвиг
    //    окна БЕЗ selectionRequest. При утёкшем маркере сдвиг будет
    //    misclassified как scroll-driven (якорь = старый верх вьюпорта).
    composeRule.onNodeWithTag("editor-text").performTouchInput { click(bottomCenter) }
    composeRule.waitForIdle()
    assertTrue(windowRecords() > shiftsAfterScroll)   // сдвиг реально был
    // 3) Каретка обязана остаться ВО ВЬЮПОРТЕ (bring-into-view не переопределён
    //    якорной коррекцией). Существующие тесты это НЕ проверяют.
    val g = fieldGeometry()
    assertTrue("каретка вне вьюпорта после cursor-driven сдвига",
        g.lineTop >= 0 && g.lineBottom <= g.viewport.toInt())
}
```

Дополнительно — JVM-проверка классификации на уровне VM невозможна (логика в
composable); рекомендуется вынести решение `scrollDrivenShift` в чистую функцию
и покрыть её unit-тестом (см. фикс).

**Фикс (варианты):**
- Простейший: сбрасывать `scrollShiftPending = false` в `reportSelection`
  (оконная ветка) и/или в `submitText` — любое пользовательское взаимодействие
  supersede'ит холостой scroll-репорт (по аналогии с уже добавленным
  `pendingScrollAnchor = null` в `submitText`). Тогда тап/набор до синк-эффекта
  гасят утёкший маркер.
- Надёжный: VM теггирует публикацию окна причиной (`scroll` vs `selection`/`edit`),
  экран классифицирует по тегу, а не по эвристике `scrollShiftPending &&
  !requestIsNew`.
- Альтернатива: сбрасывать маркер в синк-эффекте при `windowShifted &&
  !scrollDrivenShift` уже происходит (2366), но проблема — эффект не запускается
  на холостом репорте; можно сбрасывать маркер по таймауту/по факту отсутствия
  сдвига в `onWindowScrolledToLine`-обратной связи.

#### 2. Counter-scroll `scrollTo` гасит инерцию fling — листание «спотыкается» на каждом чанке  · minor · **[гипотеза]**

**Где:** `EditorScreen.kt:2430` и `2492` (`scrollState.scrollTo(...)` в синк-эффекте
и коррекции), поле на `.verticalScroll(scrollState)` (3405).

**Что не так.** `ScrollState.scrollTo` — suspend-скролл с приоритетом Default,
который отменяет продолжающийся fling (приоритет Low) в Compose foundation. При
scroll-driven сдвиге окна counter-scroll вызывает `scrollTo` → fling пользователя
прерывается на каждом чанке. Инерция не переносится через границу окна: один
fling продвигает на ~чанк и останавливается, для продолжения нужен новый свайп.
Это не ратчет и не «стена» (окно сдвигается, EOF достижим повторными свайпами/
ScrollBy), но UX-шероховатость: листание fling'ом «спотыкается».

**Почему не покрыто тестами.** Instrumented-тесты используют `ScrollBy`-семантику
(без дисперсии fling) для длинных проходов; `swipeScroll_down…` делает ОДИН
`swipeUp(durationMillis=200)` (по сути drag) и далее переходит на ScrollBy.
Много-чанковый fling не прогоняется. Зона проверки — dogfood/R-INSTR (устройство).

**Сценарий проверки** (dogfood п.2 / instrumented fling): открыть >150 КиБ,
быстрый fling вниз (`swipeUp(durationMillis=50)` с velocity) — замерить,
останавливается ли скролл после первого chunk-сдвига (`perf.editor.window` +1)
и требуется ли повторный свайп. Ожидание UX: fling продолжается через границы
окна (или хотя бы не «липнет» резко). Факт (гипотеза): fling гасится на каждом
`scrollTo`.

**Фикс (если подтвердится на устройстве).** Для scroll-driven сдвига использовать
counter-scroll, не прерывающий fling (например, корректировать `scrollState`
через `ScrollScope.scrollBy` в том же scroll-контексте / сохранять velocity),
либо принять как известное ограничение и зафиксировать в S-029 § «Ограничения»
(честно). Решение за владельцем по итогам dogfood; на AC-1 (достижимость EOF,
ограниченность сдвигов) не влияет.

#### 3. Пробелы тест-покрытия: смешанный scroll→cursor кейс, viewport-позиция каретки, идемпотентность AC-3  · minor

**Где:** `EditorWindowedScrollTest.kt` (instrumented), `EditorViewModelWindowScrollTest.kt` (JVM).

**Что не так (три подпункта).**
- **(а)** Нет теста на границу классификации scroll/cursor (находка 1):
  «холостой» scroll-репорт → затем cursor-driven сдвиг через
  `onSelectionChanged`/`onWindowTextChanged`. Существующий JVM-тест
  `typingAfterScrollDrivenShifts_keepsDocumentByteExact` моделирует
  `onSelectionChanged(cursor)` **вручную** после `onWindowScrolledToLine` — это
  сценарий «каретка ре-анкорится», а не «утёкший маркер + тап». Реальный экранный
  путь (синк-эффект не перезапускается на холостом репорте) не покрыт.
- **(б)** `swipeScroll_down_reachesEof_boundedShifts_typingAtCaret` после набора
  проверяет `markerAt >= 0` (маркер в ТЕКСТЕ поля) и `selection.start ==
  markerAt+1`, но **не проверяет, что каретка во ВЬЮПОРТЕ** (`lineTop/lineBottom`
  в `[0, viewport]`). При scroll-to-EOF каретка abs 0 клампится в local 0 (верх
  окна), а вьюпорт — у EOF; после набора bring-into-view/якорная коррекция могут
  дать разную итоговую прокрутку. Ассерт «маркер видим в поле» в текущем виде
  viewport-слеп. Также `assertEquals(0, geometry.selection.start)` до набора
  слаб: не отличает «каретка осталась abs 0 (кламп в local 0)» от «каретка
  переехала в начало окна (local 0)» — оба дают 0.
- **(в)** AC-3 идемпотентность заявлена в KDoc («a second call with no narrowing
  does nothing»), но прямого теста «прыжок вне сужения → повторный прыжок →
  ровно ОДИН `ui.editor.narrow_widen`» нет (тест
  `windowedJump_outsideNarrowing_widensAndCentersOnMatch` делает один прыжок).
  Код идемпотентен (early return при `window==null`), но контрактный инвариант
  не закреплён тестом.

**Тесты-репродьюсеры / усиления:**
- (а) — см. находку 1 (`scrollWithinMargin_thenTapShift_keepsCaretInViewport`).
- (б) — усилить существующий тест ассертом viewport-позиции каретки после набора:
  ```kotlin
  val typed = fieldGeometry()
  assertTrue("каретка во вьюпорте после набора",
      typed.lineTop >= 0 && typed.lineBottom <= typed.viewport.toInt())
  ```
  и заменить слабый `selection.start==0` на проверку абсолютной каретки через
  VM/маркер (например, что маркер вставлен ровно в позицию каретки, а не «размазан»).
- (в) — добавить JVM-тест:
  ```kotlin
  @Test
  fun windowedJump_outsideNarrowing_twice_widensOnce() = runTest {
      val viewModel = loadedWindowed(session = narrowedSession(500, 599))
      viewModel.jumpToLine(3000)
      viewModel.jumpToLine(4000)          // сужения уже нет — no-op
      val widen = AppLog.log.recentRecords().filter { it.name == "ui.editor.narrow_widen" }
      assertEquals(1, widen.size)         // идемпотентность
      assertTrue(4000 in viewModel.windowState.value.window!!.let { it.startLine until it.endExclusive })
  }
  ```

**Фикс.** Добавить/усилить тесты выше; пробелы не меняют вердикт по AC (код
корректен в покрытых сценариях), но закрывают непровеенные границы.

---

## 3. Оценка тестов и мутационного контроля

**Покрытие AC (по контракту «Необходимые тесты»):**
- JVM `EditWindowControllerTest`: +2 (`scrollReportSequenceWalksToEofInBoundedChunks`,
  `…WalksBackToTopInBoundedChunks`) — последовательность скроллов → чанки,
  кламп к документу/0, ограниченное число сдвигов (`bound = lines/chunk + 4`),
  chunk-aligned start. Канарейка ратчета адекватна.
- JVM VM `EditorViewModelWindowScrollTest` (9 тестов): AC-1
  (`scrollReportSequence_shiftsInChunks_boundedCounter` — shifts ∈ 1..44,
  chunk-aligned; `…backToTop_clampsAtZero`; `typingAfterScrollDrivenShifts_
  keepsDocumentByteExact` — побайтово `toBytes().contentEquals`), AC-2 (2 теста),
  AC-3 (4 теста, включая whole-file и load-path). Ассерты содержательные
  (побайтовость, окно содержит каретку/матч, журнал `trigger=jump`, buffer не
  тронут), вакуумных проверок нет.
- Instrumented `EditorWindowedScrollTest` (4 теста): свайп+ScrollBy до EOF
  (счётчик 1..50, каретка не двигалась, набор в каретку, маркер ровно 1),
  scroll-up от EOF до строки 0 (счётчик 1..50), `scrollShift_preservesVisualPosition`
  (допуск +30 строк ≪ чанк 200 → телепорт на чанк ловится; shiftsSeen ≥ 3),
  `pageKeys_Cv_crossWindowBoundary_noDeadPresses` (C-v через границу, нет
  «мёртвых» нажатий, сдвигов ≤ 30). Канарейки ратчета адекватны.

**Мутационный контроль (R-DISCIPLINE, урок T-369):**
- `m1.sh`: мутирует **write/условие** — удаляет вызов `onWindowScrolledToLine(topAbs)`
  (оставляя `scrollShiftPending = true`), НЕ guard через `false &&` (smart cast
  не ломается). `m1-red.log:155-157`: `swipeScroll_down_reachesEof…` FAILED
  «окно доехало до EOF за 120 шагов» → отключение коллектора краснит AC-1. ✔
- `m2.sh`: удаляет `controller.ensureVisible(EditorWindow(line,line))` в
  `showWholeFile`. `m2-red.log:108-111`: `showWholeFile_pointOutsideWindow_
  recentersOnCursor` FAILED, «9 tests completed, 1 failed» → удаление рецентра
  краснит AC-2. ✔
- `mutate.py` проверяет ровно 1 вхождение (защита от неоднозначной мутации);
  скрипты восстанавливают оригинал через `trap restore EXIT`. Оригиналы на диске
  содержат мутированные строки (`onWindowScrolledToLine` присутствует в
  `EditorScreen.kt:3036`, `ensureVisible` — в `EditorViewModel.kt:3352`) →
  мутации восстановлены. ✔
- Red-логи обязательные — присутствуют, содержательные. ✔

**Зелёные прогоны автора (приняты по артефактам, ревьюером не воспроизводились):**
- `check.log:1477` `Result: SUCCESS`; cargo 8/5/2/5/3 теста ok; `:app:test`
  (debug+release) BUILD SUCCESSFUL; lint BUILD SUCCESSFUL; assembleDebug OK.
- `maestro-targeted.log`: флоу 00/35/36/50/90/97 — PASS (включая
  `90_editor_large_typing` — побайтовый гейт оконного набора, и
  `50_narrow_edit`/`35_outline_narrow_tap` — narrowing-регрессии).
- **Оговорка:** instrumented `EditorWindowedScrollTest` в `check.log`/
  `maestro-targeted.log` отдельным зелёным прогоном не предъявлен (check.sh —
  JVM/lint/assemble; Maestro — флоу). Зелёный instrumented-прогон класса
  подтверждается косвенно (m1-red.log — тот же класс, 1 тест, мутация; автор
  заявляет зелёный прогон). Ревьюер не может воспроизвести (эмулятор занят/
  запрещён). **Рекомендация:** приложить зелёный лог
  `:app:connectedDebugAndroidTest --tests …EditorWindowedScrollTest` (4/4) к
  отчёту круга / зоне R-INSTR.

---

## 4. Вердикт

**PASS с minor.**

- **Blocker: 0. Major: 0. Minor: 3** (находки 1–3).
- AC-1 / AC-2 / AC-3 — **соответствуют**. Ратчет T-162 закрыт (атомарная пара,
  эпоха, покой, suppression, точный counter-scroll, якорная delta-коррекция,
  дедуп, чанк-политика controller'а) и подтверждён тестами-канарейками +
  мутациями. Побайтовость и инвариант «пара (window, text)» сохранены.
- Запреты контракта соблюдены (core/editor-контракты не менялись; whole-file
  editing-путь прежний; соседний код не рефакторился; `submitText`/`reportSelection`
  контракт не изменён).
- Minor-находки не блокируют закрытие: (1) bounded-impact пробел классификации
  scroll/cursor при утёкшем маркере (рекомендуется сброс маркера в
  `reportSelection`/`submitText` + тест); (2) [гипотеза] потеря инерции fling на
  counter-scroll — проверить на устройстве (dogfood/R-INSTR), при подтверждении —
  фикс или честная оговорка в S-029; (3) пробелы тест-покрытия (смешанный кейс,
  viewport-ассерт каретки, идемпотентность AC-3) — добавить/усилить тесты.
- **К закрытию пакета:** приложить зелёный instrumented-лог
  `EditorWindowedScrollTest` (4/4) и прогнать dogfood-чек-лист (особенно п.2
  fling/визуальная позиция и п.4 набор после листания). Находки 1–3 — в бэклог
  polish/усиления тестов, не требуют отката пакета.

---

## Круг 2 (дельта)

- **Дата:** 2026-12-11.
- **Вход:** S-029 (шапка ред. T-376), S-041 (FR-O2/O4 и edge cases), контракт
  T-376 п.3/AC-3/Dogfood/«Необходимые тесты»/риски, текущее рабочее дерево.
  История реализации и объяснения автора в оценку не входили.
- **Метод:** статический анализ дельты AC-3 и новых тестов. Сборки и тесты
  ревьюером не запускались (`shell`: `permission.rejected`). Для находок ниже
  даны самодостаточные тесты-репродьюсеры и ожидаемый красный результат на
  текущем коде; это не записанные прогоны.

### Сверка фокусных пунктов

| Пункт | Результат |
|---|---|
| Auto-widen | **Исправлено.** В исходниках `app/src` не осталось `widenForJumpOutsideNarrowing` и `trigger=jump`; `ui.editor.narrow_widen` пишет только явный `showWholeFile` (`EditorViewModel.kt:3325-3337`). `applyJump`/`initWindow` не вызывают `mcExit`, `clearFocus`, не изменяют буфер. |
| `accessibleJumpLine`, обычный диапазон | **Исправлено.** Для непустого валидного сужения цели выше/ниже клампятся к `startLine`/`endExclusive - 1`, inside не меняется; `coerceIn(first, last)` не инвертирован (`EditorViewModel.kt:614-620`). Целый и оконный пути используют одну цель. Граничный дефект пустого EOF — находка 2. |
| Editor→occur | **Частично.** Полный `loaded.buffer.lines` сохраняет абсолютные `OccurMatch.line`; валидные `startIndex/endIndex` и `scanStart/scanEndExclusive` согласованы (`EditorScreen.kt:623-637`, `OccurLauncher.kt:108-146`). Пустой/инвертированный scan-range в `OccurScan` безопасен. Но игнорируется partial-EGV — находка 1. |
| Outline, find/isearch | Логика outline-occur и find/isearch в дельте не изменена. Find по-прежнему клипует corpus по `endOffset` (`EditorScreen.kt:1741-1750`), что дополнительно подтверждает расхождение нового occur-пути. |
| AC-1/AC-2 и запреты | Дельта круга 2 не меняет scroll collector, counter-scroll, `onWindowScrolledToLine` или рецентр `showWholeFile`; регрессии AC-1/AC-2 в рассмотренных ханках не обнаружены. Контракт `submitText`/`reportSelection` и `core/editor` не затронуты этой дельтой. |
| Старое/новое поведение в тестах | Outside/above/below, whole-file и load-path JVM-тесты краснят и исходный внешний point, и auto-widen круга 1. Новый instrumented editor→occur краснит старый whole-buffer scan (`[1,3]` вместо `[3]`). Inside-кейс — осмысленный regression guard, хотя сам по себе старое/новое поведение не различает. Пробелы — находки 1–3. |

### Находки круга 2

#### 1. Editor→occur сканирует скрытый хвост partial-сужения (`endOffset`) · **major**

**Где:** `EditorScreen.kt:620-635`; семантика поля — `EditorState.kt:19-30`,
`EditorScreen.kt:1231-1255`; эталонный find-corpus — `EditorScreen.kt:1741-1750`.

`EditorNarrowingState.endOffset != null` означает, что доступный конец сужения
находится **внутри последней строки** `window`: после вставки на point-max без
`\n` следующая строка файла физически слита с последней строкой сужения, но её
хвост должен остаться невидимым. Поле и find клипуют такую строку по EGV.
Новый editor→occur берёт только `window.startLine/endExclusive` и передаёт в
`OccurScan` исходную последнюю строку целиком. Поэтому occur:

- возвращает матч и spans из недоступного хвоста;
- показывает в `*Occur*` текст, которого нет в доступной части буфера;
- при прыжке клампится к началу последней строки, где найденный скрытый матч
  не виден;
- делает такую строку доступной для occur-edit, то есть дельта не ограничивается
  косметическим отображением.

Это прямое нарушение AC-3 «occur/find/isearch работают только в доступной
части» и S-029 «occur … сканирует только доступный диапазон». Текущий
`editorScan_narrowedBuffer_excludesOutsideMatches_jumpKeepsNarrowing` создаёт
только line-mode narrowing (`endOffset=null`), поэтому дефект не различает.

**Тест-репродьюсер** (добавить в `OccurScreenTest`; использует существующий
harness и публичный VM-seam):

```kotlin
@Test
fun editorScan_partialNarrowing_excludesHiddenTailAfterEgv() {
    editorRepository.text = "* A\n* B\nbody\n* C HIDDEN_NEEDLE\n"
    session.setFocus(
        "home.org",
        OutlineFocus(title = "B", level = 1, startLine = 1),
        1..2,
    )
    setHarness(NavState.of(Screen.Agenda).push(Screen.Editor("home.org")))
    composeRule.waitUntil(5_000) {
        registry.editor("home.org")?.narrowingState?.value?.window?.endExclusive == 3
    }

    // point-max=13; вставка без LF сливает «rowA» и «* C HIDDEN_NEEDLE».
    // window округляется до [1,4), но доступный конец EGV=17 — ПЕРЕД «* C…».
    composeRule.runOnUiThread {
        registry.editor("home.org")!!.yank(13, interprogramPaste = "rowA")
    }
    composeRule.waitUntil(5_000) {
        registry.editor("home.org")?.narrowingState?.value?.endOffset == 17
    }

    runOccur(editorOccur, "HIDDEN_NEEDLE")
    composeRule.waitUntil(5_000) { registry.occur.value?.query == "HIDDEN_NEEDLE" }

    // Ожидание AC-3: пусто. Текущий код RED: OccurMatch(line=3,
    // text="rowA* C HIDDEN_NEEDLE") — матч целиком за EGV.
    assertEquals(emptyList<Int>(), registry.occur.value?.matches?.map { it.line })
}
```

Нужно сохранить полный список/абсолютную нумерацию, но ограничить последнюю
строку корпуса доступным `endOffset` (и покрыть также rescan/occur-edit).

#### 2. Пустое сужение на EOF публикует point ВНЕ единственного доступного положения · **minor**

**Где:** `EditorViewModel.kt:614-620`, `3704-3728`; для оконного поля origin —
`3732-3746`, локальный кламп — `EditorScreen.kt:1635-1639`.

Для пустого сужения `[n,n)` на EOF (`n == buffer.lineCount`)
`accessibleJumpLine` сначала ограничивает `first` значением
`documentLast == n - 1` и возвращает строку `n - 1`. Но такая строка находится
**перед** пустым сужением и ему не принадлежит. В whole-file поле сужения пусто,
а его origin — EOF; в windowed режиме controller публикует пустое окно `[n,n)`
с `startOffset == EOF`, а `initWindow` отдельно публикует selection на начало
строки `n - 1`. То есть VM request/status указывают в скрытый текст; экран лишь
маскирует проблему локальным `coerceIn(0, 0)`. Последующий явный widen может
рецентрироваться на этой ошибочной скрытой строке.

Инвертированного `coerceIn` и краша нет, поэтому это не blocker; состояние
пограничное, а UI клампит локальную выборку — **minor**. Тем не менее инвариант
AC-3 «точка не остаётся невидимой вне окна» на уровне VM нарушен, и текущие
тесты пустой/дефектный диапазон вообще не создают.

**Тест-репродьюсер** (в `EditorViewModelWindowScrollTest`, существующие helpers):

```kotlin
@Test
fun wholeFileJump_emptyNarrowingAtEof_publishesAccessibleBoundary() = runTest {
    val session = NarrowingSession().apply {
        setFocus(
            "todo.org",
            OutlineFocus(title = "B", level = 1, startLine = 1),
            1..1,
        )
    }
    val viewModel = viewModel("* A\n* B\n", session)
    viewModel.load()
    advanceUntilIdle()

    viewModel.onTextChanged("") // delete-all: buffer="* A\n", narrowing=[1,1)
    assertEquals(EditorWindow(1, 1), viewModel.narrowingState.value.window)

    viewModel.jumpToLine(0) // устаревший внешний occur-target

    val onlyAccessiblePoint = viewModel.buffer().editableText().length // EOF = 4
    assertEquals(EditorWindow(1, 1), viewModel.narrowingState.value.window)
    // Текущий код RED: actual=0 (начало скрытой строки «* A»), expected=4.
    assertEquals(onlyAccessiblePoint, viewModel.selectionRequest.value?.start)
}
```

Аналог нужен для windowed EOF: дополнительно ассертировать
`selectionRequest.start == windowState.startOffset` при пустом `window`.

#### 3. Сохранение multiple-cursors не закреплено ни одним новым тестом · **minor**

Код сейчас корректно не вызывает `mcExit` из jump/load-path, а session focus
проверен. Но все пять JVM AC-3-кейсов и новый `OccurScreenTest` не читают
`mcState`. Поэтому случайный `mcExit()` в `applyJump`/`accessibleJumpLine` (или
частичный возврат auto-widen, который снимает mc, но оставляет narrowing и focus)
пройдёт весь новый набор зелёным. Это пробел именно в заявленной защите от
регресса, а не найденное текущее поведение.

**Мутационный репродьюсер / недостающий тест:**

```kotlin
@Test
fun windowedJump_outsideNarrowing_keepsMultipleCursors() = runTest {
    val viewModel = loadedWindowed(session = narrowedSession(500, 599))
    val point = offsetOfLine(viewModel.buffer(), 550)
    assertTrue(viewModel.mcMarkNext(point)) // без региона: курсор на следующей строке
    val cursors = viewModel.mcState.value.cursors
    assertTrue(viewModel.mcState.value.active)

    viewModel.jumpToLine(3000)

    assertTrue(viewModel.mcState.value.active)
    assertEquals(cursors, viewModel.mcState.value.cursors)
}
```

На текущем коде тест должен быть зелёным. Мутация «добавить `mcExit()` в
`applyJump`» обязана дать RED; сейчас такая мутация новыми тестами не ловится.

### Вердикт круга 2

**FAIL — 0 blocker / 1 major / 2 minor.**

- Основная смена семантики выполнена: auto-widen удалён, narrowing/session focus
  и mc в коде прыжка не снимаются, обычные внешние цели корректно клампятся,
  line-mode editor→occur получает правильный абсолютный диапазон.
- **AC-3 пока не выполнен полностью:** supported partial-EGV narrowing сканируется
  с невидимым хвостом (major 1). До закрытия нужен фикс и красный→зелёный прогон
  репродьюсера, включая occur-edit/rescan.
- Minor 2 закрыть boundary-обработкой пустого EOF и тестами whole-file/windowed;
  minor 3 — тестом сохранения mc. AC-1/AC-2 этой дельтой не регрессированы.

---

## Круг 2 — проверка исправлений

- **Дата:** 2026-12-11.
- **Вход:** те же S-029/S-041 и контракт T-376; новая дельта рабочего дерева
  против `2b8d727`. Отдельный test-only glyph-whitelist `57baeb3` в ревью не
  входит. История реализации и объяснения автора не использовались.
- **Метод/оговорка:** статическая проверка кода и тестов. **Тесты ревьюером не
  исполнялись (`shell` недоступен)**. В оценке использованы только разрешённые
  артефакты мутационного контроля mc: `build/t376-r2-mc-mutation-red.log` и
  `build/t376-r2-mc-restored-green.log`; остальные выводы ниже не выдаются за
  самостоятельные прогоны.

### Статус находок круга 2

| Прежняя находка | Статус | Проверка |
|---|---|---|
| **1, major — partial-EGV в editor→occur/occur-edit** | **НЕ закрыта полностью** | Основной путь исправлен: `OccurScan.accessibleEndOffset` клипует visible prefix и сохраняет полный `sourceText` (`OccurScan.kt:63-119`); EditorScreen→OccurLauncher→snapshot передают offset; guard сравнивает полный `sourceText`, write заменяет только prefix, `minimalChangeSpan` получает complete old/new lines. Но остаются два скрытых-suffix пути — новые major 1 и 2 ниже. |
| **2, minor — пустое сужение на EOF** | **Закрыта** | Empty-диапазон обрабатывается ДО `documentLast`: цель — `narrowing.startLine.coerceIn(0, lineCount)` (`EditorViewModel.kt:611-624`). Whole-file использует `motionDocument.lineStartOffset(lineCount)`; windowed публикует origin пустого окна. JVM-тесты `wholeFileJump_emptyNarrowingAtEof…` и `windowedJump_emptyNarrowingAtEof…` проверяют EOF/document.length; inverted range и скрытой предыдущей строки больше нет. |
| **3, minor — multiple-cursors без теста** | **Закрыта** | Добавлен `windowedJump_outsideNarrowing_keepsMultipleCursors` (`EditorViewModelWindowScrollTest.kt:377-389`): активность и fake-cursors сохраняются, narrowing не меняется. Авторский red-лог содержит падение именно этого теста после мутации (`mc-mutation-red.log:86-92`), restored-green — `BUILD SUCCESSFUL`; текущий jump-path не вызывает `mcExit`. |

### Что подтверждено в исправлении partial-EGV

- Скрытый suffix не участвует в первичном скане: matcher получает только
  `visibleLine`; UI/OccurFind/OccurEditState продолжают читать `OccurMatch.text`,
  а не `sourceText`. Абсолютная строка и spans корректны.
- `OccurEditApply.planApply` (`OccurEditState.kt:249-305`) сначала делает guard
  всего пакета по полному `sourceText`, затем пишет RangeEdit только на
  `text.length`; изменённый hidden suffix даёт `LINE_CHANGED`, байты suffix и
  separators сохраняются. `rescanMatches` сохраняет suffix в обновлённом
  `sourceText`.
- `EditorViewModel.applyOccurEdits` (`EditorViewModel.kt:1267-1289`) теперь
  вычисляет minimal span по полным old/new lines, поэтому EGV получает реальную
  дельту visible-prefix edit. Покрывающий JVM-кейс со вставкой в «rowA» это
  различает.
- Новые тесты OccurScan/OccurEditApply/EditorViewModel/OccurScreen и file-path
  `OccurEditApplierTest` содержательны для неизменного EGV и обычной вставки.
  Границы «EGV сдвинулся до отказа» и «prefix стал пустым после buffer apply»
  ими не покрыты — именно там остаются дефекты.

### Новые находки

#### 1. Post-refusal rescan использует СТАРЫЙ EGV после правки источника и может снова открыть hidden suffix · **major**

**Где:** `OccurViewModel.kt:350-396`, особенно `accessibleEndOffset =
snapshot.scanEndOffset` на строке 370.

После `BUFFER_EDITED` live buffer уже другой, а правки до EGV законно сдвигают
`editor.narrowingState.value.endOffset`. Rescan читает НОВЫЕ `live.buffer.lines`,
но клипует их СТАРЫМ абсолютным offset из снапшота и затем оставляет старое
`scanEndOffset` в `snapshot.copy`. При удалении символов до EGV старый offset
больше текущего: в visible prefix попадает часть скрытого suffix. Это снова
нарушает AC-3 и делает новый тест post-refusal недостаточным: его
`sourceEditCount = editor.editCount - 1` имитирует отказ БЕЗ реальной правки,
поэтому current EGV остаётся равным scan-time 17.

**Тест-репродьюсер** (на базе существующего
`ceaseEdit_partialNarrowing_postRefusalRescanStillExcludesHiddenTail`):

```kotlin
@Test
fun ceaseEdit_partialNarrowing_postRefusalRescanUsesCurrentEgv() = runTest {
    val session = NarrowingSession().apply {
        setFocus("home.org", OutlineFocus(title = "B", level = 1, startLine = 1), 1..2)
    }
    val registry = BufferRegistry()
    val editor = liveEditor(registry, "* A\n* B\nbody\n* C HIDDEN\n", session)
    editor.yank(13, interprogramPaste = "rowA") // EGV=17
    val viewModel = OccurViewModel(
        registry,
        FakeSourceRepository(editor.bufferText()),
        UnconfinedTestDispatcher(testScheduler),
    )
    registry.setOccur(
        OccurSnapshot(
            sourcePath = "home.org",
            sourceView = BufferView.EDITOR,
            query = "rowA|\\* C",
            matches = listOf(
                OccurMatch(
                    line = 3,
                    text = "rowA",
                    spans = listOf(SearchHighlightSpan(0, 4)),
                    sourceText = "rowA* C HIDDEN",
                ),
            ),
            truncated = false,
            sourceRevision = null,
            sourceEditCount = editor.editCount,
            scanStart = 1,
            scanEndExclusive = 4,
            scanEndOffset = 17,
        ),
    )
    advanceUntilIdle()
    viewModel.enterEdit(3, 0)
    viewModel.updateEdit(viewModel.editState.value!!.insert("X"))

    // Реальная правка ДО EGV: удаляем «body» (4 chars). Новые lineStart(3)=9,
    // current EGV=13; stale snapshot EGV=17 даёт visibleLength=8 вместо 4.
    editor.onTextChanged("* B\n\nrowA")
    assertEquals(13, editor.narrowingState.value.endOffset)
    viewModel.ceaseEdit()
    advanceUntilIdle()

    assertEquals(
        OccurEditEvent.Refused(OccurApplyRefusal.BUFFER_EDITED),
        viewModel.notice.value!!.event,
    )
    val refreshed = registry.occur.value!!
    // Текущий код RED: text="rowA* C " (скрытые «* C» видны), offset остаётся 17.
    assertEquals("rowA", refreshed.matches.single().text)
    assertEquals(listOf(SearchHighlightSpan(0, 4)), refreshed.matches.single().spans)
    assertEquals(13, refreshed.scanEndOffset)
}
```

Для live editor rescan должен использовать текущие narrowing bounds/EGV в той же
координатной системе, что и прочитанный буфер; запись старого offset в refreshed
snapshot также должна быть устранена.

#### 2. Buffer apply с удалением всего visible prefix сбрасывает EGV в `null`, но оставляет старый `scanEndExclusive` · **major**

**Где:** `OccurEditApplier.kt:231-243`; канонизация границы —
`EditorViewModel.kt:1894-1925`.

Когда occur-edit заменяет весь visible prefix последней merged-строки на `""`,
EGV сдвигается на начало этой строки. `canonicalizeNarrowingEnd` корректно
переводит VM в line-mode: `endOffset=null`, а `window.endExclusive` уменьшается,
исключая merged-строку. Но applier копирует только
`scanEndOffset = editor.narrowingState.value.endOffset` (то есть `null`) и
оставляет прежний `scanEndExclusive`, который всё ещё ВКЛЮЧАЕТ эту строку.
Следующий rescan вызывает `OccurScan` без clipping и снова ищет/показывает её
hidden suffix.

File-path `shiftedScanEndOffset` для этого случая сохраняет числовую границу и
не имеет этого конкретного дефекта; проблема — несогласованная пара
`scanEndExclusive/scanEndOffset` после buffer-path canonicalization. Новые тесты
покрывают лишь удлинение «rowA»→«rowAX»/«roowA», поэтому не видят переход в
line-mode.

**Тест-репродьюсер** (в `OccurEditApplierTest`; fakes/helpers уже есть):

```kotlin
@Test
fun bufferPartialApply_emptyVisiblePrefix_doesNotRescanHiddenSuffix() = runTest {
    val session = NarrowingSession().apply {
        setFocus("home.org", OutlineFocus(title = "B", level = 1, startLine = 1), 1..2)
    }
    val registry = BufferRegistry()
    val editor = EditorViewModel(
        relativePath = "home.org",
        repository = FakeEditorRepository("* A\n* B\nbody\n* C HIDDEN\n"),
        saveRepository = FakeSaveRepository(),
        narrowingSession = session,
        ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        bufferRegistry = registry,
    )
    editor.load()
    advanceUntilIdle()
    registry.attachEditor("home.org", editor)
    editor.yank(13, interprogramPaste = "rowA")
    val scan = OccurSnapshot(
        sourcePath = "home.org",
        sourceView = BufferView.EDITOR,
        query = "rowA|\\* C",
        matches = listOf(
            OccurMatch(3, "rowA", listOf(SearchHighlightSpan(0, 4)), "rowA* C HIDDEN"),
        ),
        truncated = false,
        sourceRevision = null,
        sourceEditCount = editor.editCount,
        scanStart = 1,
        scanEndExclusive = 4,
        scanEndOffset = 17,
    )

    val applied = applier(registry, null)
        .apply(scan, mapOf(3 to ""), currentRevision = 5L) as OccurApplyOutcome.Applied
    assertEquals(EditorWindow(1, 3), editor.narrowingState.value.window)
    assertNull(editor.narrowingState.value.endOffset)

    val rescanned = OccurScan.scan(
        lines = editor.buffer().lines,
        query = scan.query,
        startIndex = applied.snapshot.scanStart,
        endIndex = applied.snapshot.scanEndExclusive,
        accessibleEndOffset = applied.snapshot.scanEndOffset,
    ) as OccurScanResult.Success

    // Текущий код RED: endExclusive=4 + endOffset=null → матч «* C HIDDEN».
    assertTrue(rescanned.matches.isEmpty())
}
```

Проверка намеренно поведенческая и не навязывает представление: допустимо либо
согласованно уменьшить scan-line range, либо сохранить числовую boundary для
пустого prefix; скрытый suffix не должен вернуться ни в одном варианте.

#### 3. Dirty partial-снапшот без изменений всегда помечается stale · **minor**

**Где:** `OccurNavigation.kt:93-101` (`OccurFreshness.isStale`).

Dirty editor scan сравнивает текущую ПОЛНУЮ строку с `match.text`. Для нового
partial match `text` — только visible prefix, поэтому даже неизменная строка
`rowA* C HIDDEN != rowA` и баннер «Результаты могли устареть» появляется сразу
после скана/apply. На доступность occur-edit это не влияет, данных не портит —
minor, но это ложный FR-O6 сигнал на каждом непустом dirty partial-результате.
Сравнение должно использовать scan-time `sourceText`; при реальном изменении
hidden suffix оно по-прежнему обязано дать stale.

**Тест-репродьюсер** (в `OccurFreshnessTest`):

```kotlin
@Test
fun editorDirtyScan_partialNarrowing_sameCompleteLine_isFresh() {
    val clean = EditorBuffer.fromText("saved\n")
    val unchanged = clean.withEditableText("rowA* C HIDDEN\n") // dirty=true
    val snapshot = OccurSnapshot(
        sourcePath = "home.org",
        sourceView = BufferView.EDITOR,
        query = "rowA",
        matches = listOf(OccurMatch(0, "rowA", emptyList(), "rowA* C HIDDEN")),
        truncated = false,
        sourceRevision = null,
    )

    // Текущий код RED: сравнение с match.text даёт true.
    assertFalse(OccurFreshness.isStale(snapshot, currentRevision = 5L, editorBuffer = unchanged))

    val hiddenChanged = clean.withEditableText("rowA* C CHANGED\n")
    assertTrue(OccurFreshness.isStale(snapshot, currentRevision = 5L, editorBuffer = hiddenChanged))
}
```

### Итоговый вердикт проверки исправлений

**FAIL — 0 blocker / 2 major / 1 minor.**

- Прежние minor empty-EOF и mc **закрыты**; первичный partial scan, content guard,
  visible-prefix write и EGV-shift при обычной вставке исправлены корректно.
- Прежний major **нельзя считать закрытым**: live post-refusal rescan со сдвинутым
  EGV и buffer-apply с пустым visible prefix оба возвращают hidden suffix в
  корпус. До закрытия нужны фиксы и красный→зелёный контроль репродьюсеров 1/2.
- Дополнительный minor — ложный stale для неизменного dirty partial snapshot.
  Код ревьюером не изменялся; тесты не исполнялись.

---

## Круг 2 — финальная проверка

- **Дата:** 2026-12-11.
- **Вход:** те же S-029/S-041 и контракт T-376; текущая дельта против
  `2b8d727`. История реализации и объяснения автора не использовались.
- **Метод/оговорка:** статическая проверка исправленных ханков и тестов.
  **Тесты ревьюером не исполнялись (`shell` недоступен)**. Read-only проверены
  разрешённые авторские артефакты `build/t376-r2-second-review-red.log` и
  `build/t376-r2-second-review-green.log`.

### Статусы всех находок круга 2

| Находка | Статус | Доказательство по текущему коду |
|---|---|---|
| Исходный **major: partial-EGV в editor→occur/occur-edit** | **Закрыт** | Первичный scan/sourceText, content guard, visible-prefix write и complete-line minimal span остаются корректными; два остаточных пути закрыты исправлениями ниже. |
| **Major 1 второй партии: post-refusal rescan со stale EGV** | **Закрыт** | `OccurViewModel.rescan` (`OccurViewModel.kt:351-413`) для LIVE editor читает `live.buffer.lines`, затем до suspending scan берёт `currentWindow` и EGV того же VM, сканирует `scanStart/scanEnd/scanEndOffset` и записывает именно их в refreshed snapshot. При `live == null` сохраняются scan-time bounds. Координаты lines и границ согласованы; старый абсолютный EGV больше не применяется к изменённому буферу. |
| **Major 2 второй партии: пустой visible prefix после buffer apply** | **Закрыт** | `OccurEditApplier.kt:231-250` после apply читает CURRENT `narrowing.window` и атомарно обновляет `scanStart`, `scanEndExclusive`, `scanEndOffset`. При canonicalization в line-mode суженный `endExclusive` и `null` offset теперь согласованы, merged-строка исключена из следующего scan. File-path по-прежнему использует числовой `shiftedScanEndOffset` (строки 311, 324-329). |
| **Minor второй партии: ложный stale у dirty partial** | **Закрыт** | `OccurFreshness.isStale` (`OccurNavigation.kt:98-104`) сравнивает полную текущую строку с `match.sourceText`: неизменный partial fresh, изменение hidden suffix stale. |
| **Minor: пустое сужение на EOF** | **Остаётся закрытым** | Empty-boundary special case и whole-file `lineStartOffset(lineCount)` не изменились (`EditorViewModel.kt:586-624`); оба JVM boundary-теста остаются в наборе. |
| **Minor: сохранение multiple-cursors** | **Остаётся закрытым** | Jump-path по-прежнему не вызывает `mcExit`; `windowedJump_outsideNarrowing_keepsMultipleCursors` и его прежний red/restored-green контроль остаются действительны. |

### Проверка тестов второй партии

- `ceaseEdit_partialNarrowing_postRefusalRescanUsesCurrentEgv`
  (`OccurViewModelTest.kt:808-860`) выполняет реальную правку до EGV, а не только
  подменяет токен: проверяет visible text/spans и обратную запись current EGV=13.
  Старая реализация на этом тесте краснит, новая проходит по авторскому логу.
- `bufferPartialApply_emptyVisiblePrefix_doesNotRescanHiddenSuffix`
  (`OccurEditApplierTest.kt:237-283`) проверяет именно поведение повторного scan,
  поэтому принимает только согласованную пару line-range/EGV; hidden suffix не
  возвращается после canonicalization.
- `editorDirtyScan_partialNarrowing_sameCompleteLine_isFresh`
  (`OccurFreshnessTest.kt:124-139`) содержит оба направления: unchanged → fresh,
  hiddenChanged → stale.
- Разрешённый RED-лог (`second-review-red.log:86-97`) показывает падение ровно
  этих трёх тестов на прежнем коде. GREEN-лог завершается `BUILD SUCCESSFUL`
  (`second-review-green.log:91-94`). Это авторские артефакты, не самостоятельный
  запуск ревьюера.

### Новые дефекты и вердикт

Новых blocker/major/minor в проверенных ханках не обнаружено. Live/file-only
ветки rescan различаются корректно; buffer/file apply сохраняют свои контракты;
прежние empty-EOF/mc исправления не регрессированы.

**PASS — 0 blocker / 0 major / 0 minor.** Все находки круга 2 закрыты. Код
ревьюером не изменялся; тесты не исполнялись.
