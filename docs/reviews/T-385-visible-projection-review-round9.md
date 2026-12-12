# T-385 VisibleProjection — независимое ревью, круг 9

**Вердикт: NO-GO.** Найдены **2 blocker / 0 major / 0 minor**. Оба дефекта относятся к обязательным гарантиям сохранения ввода/selection; по S-066 §7 это технический No-Go, а не `DECISION INCOMPLETE`. ADR, DECISIONS и задачи этапов 3–5 создавать нельзя.

## Область и способ проверки

Прочитаны ровно три заданных входа:

1. `docs/specs/S-066-editor-only-org-buffer.md`;
2. `docs/tasks/T-385-visible-projection-spike.md`;
3. `build/review-t385/review-round9.patch` (все 5775 строк).

HANDOFF, авторский отчёт, предыдущие ревью, логи/XML и другие файлы не читались. Тесты и сборки не запускались. Значения `116/116 PASS`, `134/134`, JVM/check/Maestro PASS и memory PASS ниже относятся только к заявлениям task-контракта, а не к моему прогону.

## Blockers

### B-1. Direct prefix сохраняется отдельно только в terminal-conflated ветке; промежуточный observer объединяет его с composition, а cancel вообще отбрасывает committed prefix

**Место:**

- `StateVisibleProjectionSpikeHarness.kt`, `observeComposition`: patch **3066–3082**;
- `observeWithoutComposition`, специальная same-frame ветка: **3084–3137**;
- `cancelComposition`: **3356–3375**;
- существующий positive-test без промежуточного observer: `stateSameFrameDirectEditThenCompositionCommit_preservesBothLogicalEdits`, patch **4295–4312**.

`originalComposition` из public `state.composition` действительно сохраняется в каждом `PendingStateTransformation` (patch 2990–3010). Терминальная ветка `observeWithoutComposition` правильно находит direct prefix до composing suffix и компилирует его отдельно. Поэтому добавленный тест, где `commitText("A") → setComposingText → commitText` выполнен целиком до одного `syncPublicState`, статически даёт два edit.

Но при observer после `setComposingText` и до terminal commit/cancel `observeComposition` выбирает:

```kotlin
val baseValue = pending.firstOrNull()?.base ?: publicValue
compositionBaseValue = baseValue
```

Здесь `pending.first()` — **direct commit A**, поэтому базой composition ошибочно становится значение **до A**. Direct prefix в этой ветке не компилируется. Дальше поведение зависит от момента observer:

- без промежуточного observer: `A + composition commit` = 2 edits/undo;
- с observer во время composition: весь `A + composition commit` компилируется из pre-A базы как 1 edit/undo;
- с отменой через предусмотренный harness-путь `closeConnection(); cancelComposition()`: восстанавливается pre-A `compositionBaseValue`, то есть уже отправленный direct `A` теряется вместе с tentative composition.

Это не только разница в undo-гранулярности: cancel даёт потерю committed пользовательского ввода. Тот же пользовательский сценарий имеет разный edit/undo результат в зависимости от scheduling observer.

**Тест-репродьюсер 1 — потеря direct prefix при cancel:**

```kotlin
@Test
fun stateDirectPrefixBeforeObservedComposition_survivesCancel() {
    show()
    select(TextRange(8))
    val connection = inputConnection()

    composeRule.runOnUiThread {
        assertTrue(connection.commitText("A", 1))
        assertTrue(connection.setComposingText("draft", 1))
        controller.syncPublicState() // observer во время composition
        assertNotNull(controller.state.composition)

        connection.closeConnection()
        controller.cancelComposition()
    }
    composeRule.waitForIdle()

    // Отменяется только draft; предшествующий direct commit обязан остаться.
    assertEquals("* Head\nSECRET\nbAody\n* Tail\n", controller.source)
    assertEquals("* Head\nbAody\n* Tail\n", controller.state.text.toString())
    assertEquals(1, controller.editCount)
    assertEquals(1, controller.undoCount)
    assertTrue(controller.source.contains("SECRET"))
}
```

Статический результат текущего кода: `cancelComposition()` восстанавливает исходные `* Head\nbody…` и `baseValue.selection`; `source` остаётся исходным, `editCount == 0`, `undoCount == 0`. То есть `A` потерян.

**Тест-репродьюсер 2 — timing-dependent coalescing даже без cancel:**

```kotlin
@Test
fun stateDirectPrefixBeforeObservedComposition_commitKeepsTwoLogicalEdits() {
    show()
    select(TextRange(8))
    val connection = inputConnection()

    composeRule.runOnUiThread {
        assertTrue(connection.commitText("A", 1))
        assertTrue(connection.setComposingText("e", 1))
        controller.syncPublicState() // отличается от существующего теста только этим observer
        assertTrue(connection.commitText("é", 1))
        controller.syncPublicState()
    }
    composeRule.waitForIdle()

    assertEquals("* Head\nSECRET\nbAéody\n* Tail\n", controller.source)
    assertEquals(2, controller.editCount)
    assertEquals(2, controller.undoCount)
}
```

Текущий путь с уже установленным `compositionBase` выполняет один `compileVisibleEdit(pre-A, observed Aé)`, поэтому финальный текст правильный, но `editCount/undoCount == 1`. Существующий same-frame тест без промежуточного `syncPublicState` ожидает 2; этот вариант обязан давать ту же пару логических edits.

**Почему блокирует:** нарушены AC-3 T-385 и S-066 §7 (`composition/selection не теряются`), а также заявленная цель review-fix — direct prefix является ordinary edit, а composition даёт не более одного отдельного composition edit. Нужны оба варианта observer-timing (terminal-conflated и observer-in-composition), включая nonempty commit и empty/manual cancel, с exact source/edit/undo assertions и последующим live key.

### B-2. `reissueCurrentProjection()` всё ещё теряет reversed selection на конце непоследнего run; новый reversed reissue-тест вызывает другой метод

**Место:**

- `StateVisibleProjectionSpikeHarness.kt`, `reissueCurrentProjection`: patch **3434–3445**;
- `SpikeProjection.sourceToVisible`: patch **4604–4621**;
- добавленный тест `stateSameProjectionReissue_preservesSelectionEndingAtNonLastRunEnd`: patch **4360–4376**, который покрывает только `replaceVisibility`, но не аварийный `reissueCurrentProjection`.

`replaceVisibility` теперь учитывает направление selection (patch 3381–3400), и его positive-test на `(7,0)` корректен. Однако stale/fail-closed reissue использует другой код:

```kotlin
val start = projection.sourceToVisible(selection.start, SpikeAffinity.START) ?: 0
val end = projection.sourceToVisible(selection.end, SpikeAffinity.END) ?: start
this.selection = if (selection.start <= selection.end) {
    TextRange(start, end)
} else {
    TextRange(end, start)
}
```

Для канонического reversed absolute selection `(7,0)` в проекции runs `[0,7)` и `[14,26)`:

1. `sourceToVisible(7, START)` возвращает `null`: 7 — конец непоследнего run, а ветка `sourceEndExclusive` принимает только `END` (либо последний run).
2. `?: 0` превращает это в visible 0.
3. `sourceToVisible(0, END)` также даёт 0.
4. reversed ветка создаёт `TextRange(0,0)` — selection становится collapsed, направление и диапазон потеряны.

Этот путь вызывается именно при stale pending callback и при обнаружении расхождения public state. Следовательно, stale generation хоть и не пишет source, но ломает selection, что отдельно запрещено Go-критерием.

**Тест-репродьюсер через реальный `InputConnection` и существующий stale-before-observer сценарий:**

```kotlin
@Test
fun stateStaleReissue_preservesReversedSelectionAtNonLastRunEnd() {
    show()
    select(TextRange(7, 0), SpikeAffinity.END)
    assertEquals(TextRange(7, 0), controller.absoluteSelection)
    val connection = inputConnection()
    val before = controller.source

    composeRule.runOnUiThread {
        assertTrue(connection.commitText("A", 1))
        // Меняем generation до observer; видимый текст остаётся тем же.
        controller.requestVisibility(listOf(0 to 7, 14 to 26))
        controller.syncPublicState()
    }
    composeRule.waitForIdle()

    assertEquals(before, controller.source)
    assertEquals(0, controller.editCount)
    assertEquals(0, controller.undoCount)
    assertEquals(1, controller.staleCount)
    assertEquals(TextRange(7, 0), controller.state.selection)
    assertEquals(TextRange(7, 0), controller.absoluteSelection)
    assertEquals(
        controller.state.text.substring(0, 7),
        controller.source.substring(
            controller.absoluteSelection.min,
            controller.absoluteSelection.max,
        ),
    )
}
```

Статический результат: stale callback отклоняется до source mutation, но `reissueCurrentProjection()` выдаёт `TextRange(0,0)`; после следующего public-state sync `absoluteSelection` также схлопывается. Существующий `statePendingCommit_beforeObserverThenProjectionReissue_isRejectedBeforeMutation` (patch 4391–4411) использует collapsed caret и потому не обнаруживает дефект, а новый reversed-тест завершается до stale reissue.

**Почему блокирует:** это воспроизводимая потеря reversed selection на обязательном stale/reissue пути, то есть AC-3 и S-066 §7 No-Go. Нужны forward и reversed варианты именно через `reissueCurrentProjection`, с selection на начале/конце каждого run и без fallback к unrelated offset 0.

## Проверка особо запрошенных исправлений

### Same-frame composition

- Public original `state.composition` сохраняется в `PendingStateTransformation.originalComposition`; private Compose API для этого не используется.
- В terminal-conflated ветке direct prefix отделяется, composing suffix компилируется один раз; empty commit/cancel без direct prefix не создаёт dirty/undo.
- Но гарантия не инвариантна относительно observer timing: см. **B-1**. Существующие exact assertions не покрывают observer между composing update и terminal commit/cancel.

### Stale generations

- `deliverPrecomputed` всегда reject как external origin; pending live commands проверяют token/base до source mutation.
- `statePendingCommit_beforeObserverThenProjectionReissue…` доказывает отсутствие source mutation для collapsed случая.
- Source write-path в найденных reproducer также остаётся неизменным, однако stale reissue портит selection: **B-2**.

### Reversed selection и outside-chunk guard

- `StateScrollProjectionSpikeController.beginShift` (patch 2042–2068) проверяет оба absolute selection edge до изменения `pendingShift/windowStartLine/windowEndLine`; `TextRange(localStart, localEnd)` сохраняет направление.
- Тесты forward/reversed для forward/backward/deferred shifts и collapsed/region outside-next-chunk содержат предметные assertions, включая следующий `commitText("X")` с exact expected source. Это не вакуумные проверки.
- Дефект находится не в chunk guard, а в отдельном full-projection stale reissue: **B-2**.

### `sourceToVisible`, run ends и same-visible reissue

- Boundary-test перебирает все runs и проверяет start/START и end/END round-trip; явно проверены совместные visible offset 7 и EOF.
- `replaceVisibility` корректно разводит affinity для reversed selection, и новый same-ranges тест предметен.
- Параллельный `reissueCurrentProjection` оставлен с противоположными/небезопасными affinity и fallback 0: **B-2**.

### Stage-paired memory / PSS

Статически обязательные элементы владельческого протокола присутствуют:

- один cold warmup и пять measured cycles (`repeat(6)`, в `runs` попадают только `cycle > 0`);
- baseline выполняет те же named stages на коротком prefix того же документа;
- canonical budget — paired median heap/PSS `<= 3L * sourceBytes`;
- raw positive/negative deltas печатаются на каждом stage и в summary;
- 5/5 over-budget и 4/5 при малом baseline spread ведут к assertion failure; median over-budget также всегда assertion failure, ветка `FAIL` не остаётся только текстом;
- continuous heap/PSS monitor, before/peak/immediately-after/settled samples и отдельные growth assertions есть; transient peak limit не добавлен.

Дополнительный per-cycle retained-heap assertion строже median-критерия, но не создаёт ложный PASS. В коде memory-gate вакуумного PSS verdict не найдено. Численные PASS при этом мной не воспроизводились.

## AC-1…AC-7 T-385

| AC | Статическая оценка |
|---|---|
| **AC-1 artifacts/public API** | В diff используются public `BasicTextField(TextFieldState)`, `InputTransformation`, `TextFieldState.composition/edit`, `ScrollState`, Android `InputConnection`; internal Compose imports/reflection/private helpers не найдены. Task заявляет разбор локальных Compose 1.10.2 AAR/javap; сами артефакты в рамках ограничения входов не проверялись. |
| **AC-2 safe edits** | Fold-joint reveal/reject, forward/backward replacement, Unicode/code-points, clipboard и exact hidden-source assertions присутствуют. Общий safe-edit gate не закрыт из-за потери direct committed prefix на composition-cancel пути (**B-1**). |
| **AC-3 IME/selection** | Есть предметные real Gboard Korean update/commit/cancel, UK direct/Compose commit/cancel, TalkBack, handwriting и restart positive control. **FAIL:** B-1 теряет committed prefix, B-2 теряет reversed selection. |
| **AC-4 visibility/bytes** | View-only source/dirty/undo checks, deferred visibility для whole/windowed, narrowing, BOM/CRLF/newline/empty/all-hidden и targeted reveal присутствуют. Отдельных дефектов в этих участках не найдено; это не смягчает NO-GO по AC-3. |
| **AC-5 large/perf/memory** | 400 КиБ/≥1 МиБ, giant fold, exact save, small semantics payload, latency assertions и owner-approved paired-median PSS/heap guards представлены в diff. Фактические числа не проверялись запуском. |
| **AC-6 decision** | **FAIL:** обязательные composition/selection гарантии имеют воспроизводимые статические контрпримеры. Это технический NO-GO по S-066 §7. |
| **AC-7 build/guards/review** | Полная connected-команда в контракте перечисляет все 9 классов из diff (legacy + State, включая memory). Task заявляет 116/116 и остальные зелёные гейты, но это не мой запуск; заявленный набор не содержит двух reproducer выше и потому не закрывает текущий diff. |

## Containment и содержимое diff

- Все добавленные исходники находятся под `app/src/androidTest/java/com/example/andromacs/feature/editor/spike/`; production editor, save-path, feature-toggle, зависимости, ADR и этапы 3–5 в diff не изменяются.
- Candidate B остаётся отдельным falsification-control и не подставляется как fallback.
- Собственного `InputConnection`, `LazyColumn` и нового production write-path нет. Сохранение проверяется через существующий `EditorViewModel` с capturing test repository.
- Assert-only и слабые smoke-проверки местами дополняют матрицу, но ключевые source/hidden/caret/editCount/undo/memory guards имеют конкретные оракулы. Обязательные пробелы здесь — не отсутствие assertions вообще, а два непокрытых execution ordering/reissue пути, описанные выше.

## Разблокировка

Исправить **B-1/B-2**, добавить оба reproducer как обязательные connected-тесты (включая observer-in-composition commit/cancel и stale reversed reissue на всех run boundaries), затем повторить профильный и полный connected-набор и следующий R-REVIEW-IND. До нового GO решение остаётся **NO-GO**; ADR/DECISIONS/этапы 3–5 запрещены.
