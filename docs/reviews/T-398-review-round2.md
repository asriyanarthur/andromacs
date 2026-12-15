# R-REVIEW-IND — T-398, круг 2

- **Вердикт: FAIL.**
- **Blocker: 0; major: 3; minor: 0.**
- Основание: C-1/AC-1, C-2/AC-2 и C-3/AC-3 нарушены новыми формами,
  которые не покрыты добавленными тестами.
- Проверены только разрешённые FR/ADR/разделы задачи и diff от `c8fa0f33`,
  включая новые файлы. HANDOFF, STATE, lessons и прошлые review-отчёты не
  открывались. Production/tests не изменялись; connected/mutation не
  запускались.

## Major

### M-1. C-1: collapsed ordinary yank внутри hidden range пишет в источник без reveal+reject

`rejectHiddenReplace()` немедленно разрешает любой collapsed диапазон
(`EditorViewModel.kt:1857-1862`). Поэтому общий guard проверяет только
non-empty replace, а `yank()` и `replaceRange()` повторно вызывают тот же
бессильный для collapsed point guard (`EditorViewModel.kt:3628-3642`,
`3682-3688`). Тот же bypass остаётся у прямого collapsed
`onProjectionEdit()`.

Это не разрешённый collapsed insert внутри run и не joint с явной affinity:
point может находиться строго внутри скрытых байтов. Результат — source,
dirty и undo меняются до reveal, вопреки FR-12, ADR-0027 §5 и общей цели C-1.

Детерминированный репродьюсер для `EditorViewModelStructuralTest` (в ревью
не добавлялся, поскольку tests изменять запрещено):

```kotlin
@Test
fun collapsedYankStrictlyInsideFoldIsRejectedBeforeMutation() = runTest {
    val (viewModel, _, ring) = loaded("* Top\nhidden\n* Next\n")
    ring.push("X")
    viewModel.orgCycle(0)
    advanceUntilIdle()
    val before = viewModel.text()

    // 8 — внутри "hidden", не joint: "* Top\n" занимает [0, 7).
    val inserted = viewModel.yank(8)

    assertNull(inserted)
    assertEquals(before, viewModel.text())
    assertFalse(viewModel.isDirty)
    assertFalse(viewModel.historyState.value.canUndo)
}
```

По текущему коду `yank(8)` возвращает `Region(8, 9)`, а источник становится
`* Top\nhXidden\n* Next\n`; все четыре assertions на reject/mutation падают.
Нужен direct JVM-тест также для collapsed `onProjectionEdit()` строго внутри
fold и sparse gap; visible collapsed insertion и оба допустимых joint affinity
должны остаться зелёными controls.

### M-2. C-2: marking фильтрует fake, но публикует hidden active master и master mark

`mcVisibleOutcome()` фильтрует только `outcome.cursors`
(`EditorViewModel.kt:3938-3950`). `mcApplyMarkOutcome()` затем передаёт в
`mcEnterOrExtend()` исходный `point`, а тот публикует его вместе с текущим
`mark` без какой-либо проверки (`4003-4020`, `4024-4033`). Следовательно,
видимые fake после фильтрации достаточны для активации MC со скрытым master.
Отдельный успешный branch `mcEditLines()` имеет ту же форму напрямую
(`4040-4059`).

Это нарушает явное требование C-2: hidden active master/fake/mark не должны
публиковаться; marking должен использовать общий visibility guard.

Детерминированный репродьюсер для `EditorViewModelSparseTest`:

```kotlin
@Test
fun markingDoesNotActivateHiddenMasterAndMark() = runTest {
    val viewModel = loaded("* Same\nbody Same\n* Same\nbody two\n")
    viewModel.orgMatchSparseTree("Same")
    advanceUntilIdle()

    // Скрытый region "Same" в body; оба видимых headline дают visible fakes.
    viewModel.setMark(12)
    assertTrue(viewModel.mcMarkAll(16))

    val visible = viewModel.projectionVisibleRanges()
    fun isVisible(point: Int) = visible.any {
        point >= it.start && point < it.endExclusive
    }
    val state = viewModel.mcState.value
    assertFalse(state.active && !isVisible(state.masterPoint))
    assertFalse(state.active && viewModel.markState.value.mark?.let(::isVisible) == false)
}
```

Текущий результат: `state.active == true`, `state.masterPoint == 16`,
`markState.mark == 12`; оба offset находятся внутри первого hidden body.
Первое и второе assertions падают. Нужны аналогичные прямые проверки master
для fold, `mcMarkNext/Previous`, `mcMarkNext/PreviousLines` и `mcEditLines`,
а не только проверки отфильтрованных fake.

### M-3. C-3: scroll report принимает NEW projection со STALE captured source buffer

Collector запущен как `LaunchedEffect(windowed, scrollAwaitingAck)` и читает
`buffer` из захваченного composable-вызова (`EditorScreen.kt:3819-3827`).
`buffer` не является ключом и не переносится через `rememberUpdatedState`.
После обычной in-window правки effect продолжает использовать старый buffer.

При этом `sourceEditCount` и `currentEditCount` читаются из живого host, а
`ProjectedEditSession` после принятой правки уже содержит projection с новым
`editCount`. Вызов `sourceLineForScrollSample()` получает
`currentBuffer = buffer` из того же старого захвата (`3862-3868`). Поэтому
проверка `sample.sourceBuffer !== currentBuffer` (`4862-4880`) сравнивает один
и тот же старый объект и не обнаруживает, что projection/text уже от нового
источника. Newline-changing sample не отбрасывается, а новый source offset
переводится через старый line index — прямое нарушение C-3.

Pure JVM-репродьюсер моделирует именно production-захват (старый
`sourceBuffer/currentBuffer`, новые projection/counters):

```kotlin
@Test
fun scrollSampleRejectsNewProjectionPairedWithStaleCapturedBuffer() {
    val oldBuffer = EditorBuffer.fromText("* Top\na\nb\nc\n")
    val newBuffer = EditorBuffer.fromText("* Top\n\n\na\nb\nc\n")
    val newProjection = VisibleProjection.of(
        "editor", 1L, 1L, newBuffer.editableLength,
        listOf(SourceRange(0, newBuffer.editableLength)),
    )
    val newText = newProjection.visibleText(newBuffer.editableTextView())
    val sample = ScrollReportSample(
        scrollPx = 1,
        visible = newProjection.visibleRanges(),
        projection = newProjection,
        sourceBuffer = oldBuffer,
        sourceEditCount = 1L,
        text = newText,
        composing = false,
        layout = null,
        selection = TextRange.Zero,
        settling = false,
        epoch = 0,
    )

    assertNull(
        sourceLineForScrollSample(
            sample, starts(newText), localLine = 4,
            currentBuffer = oldBuffer, currentEditCount = 1L,
        ),
    )
}
```

Ожидается `null`; текущий helper возвращает `3`, хотя visible line 4 в NEW
тексте — `b`. Существующий тест `sourceLineLookupRejectsANewlineChangedBufferOutsideTheSnapshot`
(`EditorProjectionScrollTest.kt:75-102`) проверяет противоположную пару:
OLD projection + NEW current buffer. Он зелёный, но production-пару
NEW projection + captured OLD buffer не покрывает.

## Проверки и AC

Выполнены два разрешённых точечных JVM-прогона `:app:testDebugUnitTest`:

1. `EditorProjectionScrollTest`, `EditorViewModelStructuralTest`,
   `EditorViewModelSparseTest`, `EditorViewModelWindowScrollTest`,
   `EditorViewModelMultiCursorTest` — **98 tests, 0 failures/errors**.
2. `EditorViewModelMarkTest`, `EditorViewModelProjectionEditTest`,
   `EditorViewModelRangeWriteTest`, `EditorViewModelReplaceTest`,
   `EditorProjectionHostTest`, `EditorViewModelNarrowingEndTest`,
   `EditorViewModelMcLargeBufferTest` — **119 tests, 0 failures/errors**.

Итого **217 существующих тестов зелёные**. Три приведённых выше репродьюсера
являются кодовыми/статическими и намеренно не добавлялись в tests в этом
ревью; зелёный существующий suite их не опровергает.

| Пункт | Результат независимой проверки |
|---|---|
| C-1 / AC-1 | **FAIL — M-1**; non-empty fold/sparse/yank-pop/query-replace tests зелёные, collapsed hidden write не закрыт |
| C-2 / AC-2 | **FAIL — M-2**; NEW-coordinate fan-out и hidden fake controls зелёные, hidden active master/mark не закрыты |
| C-3 / AC-3 | **FAIL — M-3**; mapping helpers и существующие window tests зелёные, stale captured source принимается |
| AC-4 | Полный гейт не подтверждён этим ревью: выполнены только 217 точечных JVM-тестов; `check.sh`, connected и mutation не запускались |
| AC-5 | **FAIL** по результату настоящего R-REVIEW-IND |

Для PASS необходимо закрыть M-1…M-3 и добавить прямые регрессии именно этих
форм, включая production-порядок buffer/projection/counters для C-3.
