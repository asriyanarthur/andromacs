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
