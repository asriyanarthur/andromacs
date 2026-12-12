# T-385 VisibleProjection — R-REVIEW-IND, круг 8

- **Дата:** 2026-12-12
- **Вердикт:** **NO-GO**
- **Дефекты:** **3 blocker / 0 major / 0 minor**
- **Входы ревью:** только `S-066-editor-only-org-buffer.md`, task-контракт `T-385-visible-projection-spike.md` и `build/review-t385/review-round8.patch`.
- Тесты, сборки и connected-команды ревьюером **не запускались**. Значения PASS из task-контракта учитывались только как заявленные артефакты, а не как собственный прогон. HANDOFF, авторский отчёт, предыдущие ревью, логи и иные материалы не читались.

## Итог

Правки круга 8 действительно добавили полезные pre-guard/reveal/clamp/selection regressions, полная connected-команда теперь перечисляет все пять State-классов, а real-IME тесты различают Android composition у Gboard и commit-only capability Unexpected Keyboard. Однако в supplied diff остаются три воспроизводимых нарушения обязательного критерия S-066 §7: same-frame composition обрабатывается как обычные source edits, reversed selection теряет направление при chunk reissue, а view-only reissue разрушает selection, заканчивающийся на границе не последнего run.

Это именно **технический NO-GO**, а не `DECISION INCOMPLETE`: потеря selection и нарушение composition semantics запрещают Go независимо от заявленных зелёных прогонов. **ADR, DECISIONS и задачи этапов 3–5 создавать нельзя.**

---

## Blocker B-1 — same-frame composition до observer превращается в две обычные правки; cancel создаёт dirty/undo, deferred visibility не применяется

**Место:**

- `StateVisibleProjectionSpikeHarness.kt`, `inputTransformation` (patch lines 2864–2880): `PendingStateTransformation` хранит только token/base/candidate и не хранит composition;
- `syncPublicState` / `observeComposition` / `observeWithoutComposition` (2910–3031): composition session создаётся только если observer успел увидеть `state.composition != null`;
- обычная ветка pending-chain не вызывает `applyPendingVisibility()`;
- существующие composition tests вызывают `syncPublicState()` после каждого IME-шага (например, 3721–3750), поэтому не покрывают conflated same-frame session.

Если `setComposingText` и завершающий `commitText` выполнены в одном UI batch до `syncPublicState`, `compositionBase == null`. Оба transformation проходят обычный цикл в `observeWithoutComposition`: tentative composing text сначала записывается в `source`, затем commit записывается второй правкой. Ветка composition с одним атомарным compile и последующим `applyPendingVisibility()` не выполняется.

### Тест-репродьюсер

Добавить в `StateVisibleProjectionSpikeTest`; это существующий composition/deferred-visibility сценарий, но **без промежуточных sync**:

```kotlin
@Test
fun stateSameFrameCompositionCommit_isSingleEditAndAppliesDeferredVisibility() {
    show()
    select(TextRange(8))
    val connection = inputConnection()

    composeRule.runOnUiThread {
        assertTrue(connection.setComposingText("e", 1))
        controller.requestVisibility(listOf(0 to 7))
        assertNotNull(controller.pendingVisibility)
        assertTrue(connection.commitText("é", 1))
        controller.syncPublicState() // первый и единственный observer за batch
    }
    composeRule.waitForIdle()

    assertEquals("* Head\nSECRET\nbéody\n* Tail\n", controller.source)
    assertEquals(1, controller.editCount)
    assertEquals(1, controller.undoCount)
    assertNull(controller.pendingVisibility)
    assertEquals("* Head\n", controller.state.text.toString())
}
```

**Фактический результат по коду:** source в итоге может совпасть, но `editCount == 2`, `undoCount == 2`; `pendingVisibility` остаётся non-null и поле не сворачивается к `"* Head\n"`. То есть результат зависит от того, успел ли observer вклиниться между IME callbacks.

Ещё более строгий cancel-вариант того же дефекта:

```kotlin
composeRule.runOnUiThread {
    assertTrue(connection.setComposingText("draft", 1))
    assertTrue(connection.commitText("", 1)) // composition завершена пустым результатом
    controller.syncPublicState()
}

assertEquals("* Head\nSECRET\nbody\n* Tail\n", controller.source)
assertEquals(0, controller.editCount)
assertEquals(0, controller.undoCount)
assertFalse(controller.dirty)
```

По текущей ветке pending-chain tentative `draft` сначала добавляется, затем удаляется второй source mutation: итоговый text восстановлен, но остаются `editCount == 2`, `undoCount == 2`, `dirty == true`. Это противоречит AC-3/AC-4 и уже существующему контракту `stateCompositionCancel_...WithoutEdit`.

**Что должно закрыть исправление:** pending transformations должны сохранять достаточно public composition context либо observer/protocol должен иначе различать composition-цепочку до её завершения. Нужны regressions для same-frame update→commit, update→empty commit/cancel, deferred visibility и последующего live key; одна логическая composition = не более одного source/undo edit.

---

## Blocker B-2 — `beginShift` переворачивает reversed canonical selection в forward при chunk reissue

**Место:** `StateScrollProjectionSpikeTest.kt`, `StateScrollProjectionSpikeController.beginShift`, patch lines 1996–2011:

```kotlin
val selection = if (retainedAbsolute.start <= retainedAbsolute.end) {
    TextRange(localStart, localEnd)
} else {
    TextRange(localEnd, localStart)
}
```

Для reversed selection `localStart > localEnd`. Ветка `else` меняет аргументы местами и создаёт **forward** `TextRange`. `TextRange` сохраняет start/end и направление; это видно и в собственных backward-selection assertions спайка. Затем `reissueVisibleWindow` пересчитывает `absoluteSelection` уже из перевёрнутого visible selection.

Добавленный тест `stateChunkShifts_preserveRetainedCanonicalSelectionForwardBackwardAndDeferred` (2200–2237) создаёт только `TextRange(start, start + 2)`. Слова «ForwardBackward» в имени относятся фактически к направлениям прокрутки; reversed selection во всех трёх сценариях отсутствует.

### Тест-репродьюсер

Минимальная замена forward selection в начале существующего теста:

```kotlin
val start = controller.visibleOffsetNearViewport(6)
composeRule.runOnUiThread {
    controller.state.edit { selection = TextRange(start + 2, start) } // reversed
    controller.syncPublicState()
}
scrollBy(10_000f)
val beforeForward = controller.tokenController.absoluteSelection
assertTrue(beforeForward.start > beforeForward.end)
assertTrue(tryShiftAndAssertAnchor())
assertEquals(beforeForward, controller.tokenController.absoluteSelection)
```

**Фактический результат:** последний assert падает; после reissue получается `TextRange(beforeForward.end, beforeForward.start)`. Anchor при этом остаётся правильным, поэтому существующие anchor assertions дефект не обнаруживают.

**Что должно закрыть исправление:** сохранять `TextRange(localStart, localEnd)` с исходным порядком концов и прогнать exact canonical-selection assertions для forward и reversed selection на forward shift, backward shift и deferred shift. Дополнительно нужен сценарий selection вне нового chunk: текущий `coerceIn` + перезапись `absoluteSelection` не должен молча перенаправить следующий ввод в clamped window edge.

---

## Blocker B-3 — `sourceToVisible` не отображает конец не последнего run; same-visible-text reissue схлопывает валидный selection

**Место:**

- общая `SpikeProjection.sourceToVisible`, `VisibleProjectionSpikeHarness.kt`, patch lines 4294–4305;
- `StateVisibleProjectionSpikeController.replaceVisibility`, 3193–3236.

`sourceToVisible` обрабатывает `run.sourceStart` и внутренние offsets, но `sourceEndExclusive` учитывает только в финальном `runs.lastOrNull()`. Для стандартной проекции `(0 to 7, 14 to 26)`:

```text
sourceToVisible(7, END) == null
```

хотя source offset 7 — видимый конец первого run и обратный `visibleToSource(7, END)` как раз возвращает 7. При повторной установке той же видимости `replaceVisibility` получает null для конца selection, входит в nearest/clamp-ветку и заменяет исходный диапазон collapsed caret. Source bytes не меняются, поэтому source/dirty assertions это потерянное выделение не видят.

### Тест-репродьюсер

```kotlin
@Test
fun stateSameProjectionReissue_preservesSelectionEndingAtNonLastRunEnd() {
    show()
    select(TextRange(0, 7), SpikeAffinity.START)
    assertEquals(TextRange(0, 7), controller.absoluteSelection)

    composeRule.runOnUiThread {
        controller.requestVisibility(listOf(0 to 7, 14 to 26)) // same visible text/ranges
    }
    composeRule.waitForIdle()

    assertEquals(0, controller.editCount)
    assertEquals(0, controller.undoCount)
    assertEquals(TextRange(0, 7), controller.absoluteSelection)
    assertEquals(TextRange(0, 7), controller.state.selection)
}
```

**Фактический результат:** `visibleEnd == null`; nearest рассчитывается от `absolute.start == 0`, поэтому canonical и visible selection становятся `TextRange(0)`. Аналогично теряется reversed `(7,0)` selection и collapsed caret с END-affinity на source offset 7.

Существующий `stateVisibleSelectionEndingAtJoint_hasCanonicalRangeWithoutHiddenExpansion` проверяет только первичный `selectVisible`, но не повторную проекцию; `statePendingCommit_beforeObserverThenProjectionReissue...` выбирает caret внутри второго run и поэтому тоже не задевает этот путь.

**Что должно закрыть исправление:** двусторонний mapping обязан корректно обрабатывать оба конца каждого source-run с явной affinity. Нужны round-trip tests `visible -> source -> visible` и `source -> visible -> source` для start/end каждого run, внутренних joints, последнего EOF и reversed selection, включая same-visible-text reissue.

---

## Проверка специально запрошенных исправлений и oracles

### Что подтверждается статически

1. **Stale pending transformation + same-visible-text reissue.** `replaceVisibility` повышает `projectionVersion`; первая pending transformation затем отклоняется по `first.issued != currentToken` до `compileVisibleEdit`. Тест `statePendingCommit_beforeObserverThenProjectionReissue_isRejectedBeforeMutation` содержит реальные source/editCount/undo/dirty/stale assertions и проверяет отсутствие исключения. Этот путь pre-guard исправлен; B-3 — отдельная потеря selection на том же reissue, а не скрытая source mutation.
2. **Обычные same-frame live chains.** В `observeWithoutComposition` только первый queued token сравнивается с внешним поколением, последующие transformations связываются через `item.base == publicValue`; `publicValue` обновляется после каждого Accept. Direct `A`→`B`→`setSelection` имеет exact source/selection assertions. B-1 касается именно composition-chain, который этим тестом не покрыт.
3. **Reveal + clamp.** `selectionClampedByVisibility` выставляется при скрытии logical caret; следующая правка входит в `revealAndReject` до `source.replaceRange`. `stateEditAfterVisibilityClamp...` проверяет unchanged source, один reveal/reject и отсутствие ошибочного `"AB"`.
4. **Exact forward replacement.** `stateForwardSelectionInsideOneRun_replacesExactVisibleSourceRange` выбирает visible `(8,11)` и требует точного `"* Head\nSECRET\nbR\n* Tail\n"`, без изменения `SECRET`, с одним undo и без reject. Assertion не вакуумен.
5. **Backward/deferred chunk test существует, но недостаточен:** он проверяет backward/deferred **window shifts** только с forward selection; B-2 показывает, почему этого мало.

### Real Gboard / Unexpected Keyboard

Код соответствует capability-уточнению:

- Gboard Korean ожидает фактический non-null `state.composition`, проверяет tentative source invariants, commit и cancel, а также следующий live key;
- установка Korean дожидается свежего `HmmDataFacilitator: Opening pack for language ko`, а не старого logcat-следа;
- Unexpected Keyboard тесты требуют отсутствие Android composition, при этом отдельно проверяют direct commit, IME-internal Compose + `e` + apostrophe → точный `é`, cancel без source edit и последующий обычный `q`;
- commit-only UK не выдаётся за Android composing session.

Это корректные capability-based oracles. Они не отменяют B-1/B-2/B-3.

### Paired memory test

По supplied diff исправления памяти реализованы содержательно:

- `stage()` ограничивает `settled.heap - baseline.heap` бюджетом `3 * sourceBytes` **на каждом из пяти runs и каждом stage**, затем отдельно проверяет median;
- `MemoryPeakMonitor` непрерывно снимает heap/PSS каждые 5 ms, сохраняются before/peak/immediately-after/settled для open, typing, selection, fold-unfold, scroll и save;
- PSS переводится корректно: `Debug.getPss() * 1024L` (KiB → bytes);
- `reproducibleFailure` приводит к failed assertion, а смешанные серии явно печатаются как `INCONCLUSIVE (noise)`, а не как PASS;
- присутствуют final-cycle heap/PSS growth assertions.

Важно для последующего решения: JUnit PASS сам по себе не заменяет проверку напечатанных per-stage PSS verdicts, поскольку `INCONCLUSIVE` намеренно не проваливает тест. Для Go каждый обязательный бюджет должен иметь фактический PASS в указанном probes-артефакте; любой INCONCLUSIVE означает decision incomplete до повторного измерения. Содержимое логов в этом ревью по ограничению входов не проверялось, поэтому здесь не выносится отдельный дефект о фактических сериях.

---

## AC-1…AC-7 task-контракта

| AC | Оценка по спеке, контракту и diff |
|---|---|
| **AC-1, artifacts/API** | Task перечисляет локальные Compose 1.10.2 AAR/classes.jar, `javap`-артефакты и команды воспроизведения. В diff используются public `BasicTextField(TextFieldState, scrollState=…)`, `InputTransformation`, `ScrollState`; private/internal Compose imports не найдены. Содержимое внешних отчётов/логов ревьюером не открывалось. |
| **AC-2, safe edits** | Ambiguous fold-joint guards, exact replacement, Unicode и clipboard имеют предметные assertions. **Не закрыт из-за B-3**, а selection-direction регресс B-2 не даёт принять общий критерий «composition/selection не теряются». |
| **AC-3, IME/selection** | Real Gboard/UK capability-уточнение соблюдено; positive restartInput control и composition observations не вакуумны. **Не закрыт из-за B-1/B-2/B-3.** |
| **AC-4, visibility/bytes** | View-only source/dirty/undo guards, CRLF/BOM/EOF, empty/all-hidden и deferred reissue покрыты. **Same-frame cancel/commit нарушает editCount/dirty/undo/deferred visibility (B-1); same-visible reissue теряет selection (B-3).** |
| **AC-5, large/perf** | 400 КиБ и ≥1 МиБ fixtures выполняют typing/selection/scroll/fold/save, exact save и semantics/autofill-window assertions; paired memory harness предметный. Фактические latency/ANR/PSS PASS остаются заявленными task артефактами, не запуском ревьюера. |
| **AC-6, decision** | **NO-GO обязателен:** найдены воспроизводимые composition/selection дефекты. Полные заявленные 108/108 не могут перекрыть сценарии, отсутствующие в матрице. |
| **AC-7, gates/containment** | Обязательная connected-команда включает все State classes: `StateTokenFeasibilitySpikeTest`, `StateScrollProjectionSpikeTest`, `StateVisibleProjectionSpikeTest`, `StateRealImeProjectionSpikeTest`, `StateProjectionMemorySpikeTest`, а также legacy/B/selection classes. JVM/editor guards/check.sh/Maestro/check-90 и пути логов перечислены в task. Весь supplied production-safe diff находится в `app/src/androidTest/.../spike`; production toggles, новый write-path, зависимости, Outline restoration и private API отсутствуют. |

## Условия нового ревью

1. Исправить B-1…B-3 и добавить приведённые failing-first regressions; для B-2 расширить матрицу на reversed selection во всех shift modes.
2. Повторить профильные State/scroll/IME tests и полную обязательную connected-команду; сохранить XML/log без failures/errors/skips.
3. Повторить остальные AC-7 gates после изменений и предоставить воспроизводимые артефакты; PSS `INCONCLUSIVE` не считать PASS.
4. До независимого GO не создавать ADR/DECISIONS/задачи этапов 3–5 и не переносить спайк в production.
