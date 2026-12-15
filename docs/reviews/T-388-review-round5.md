# T-388 — независимое ревью, круг 5 (финальный разрешённый)

**Вердикт: FAIL.** Находки: **blocker 1 / major 2 / minor 0**.

Ревью статическое. Вход: S-066, ADR-0027, S-046, контракт T-388, отчёты кругов
1–4 и полный diff `53d82340fd4b37f586fe56e3b71763630e4ca4c6..a03cac06`, включая
новые файлы и тесты. HANDOFF/lessons и объяснения автора как доказательства не
использовались. Код и тесты не менялись, коммита нет; прогонов этим ревью не было.
«Проверено» ниже означает трассировку кода и точный репродьюсер, а не выполненный
прогон.

## Статус всех прежних находок

| Находка | Результат круга 5 |
|---|---|
| **M-1, post-suspend identity** | **Прежние формы закрыты.** Guard есть после parse в debounce/initial, cycle/global/hide, sparse, local link и occur (`EditorViewModel.kt:613-680`, `758-876`, `1151-1156`, `1477-1496`). Held-parse тесты сохранены в `EditorViewModelStructuralTest.kt:453-590`. |
| **M-2, stale copy** | **Закрыта.** `orgCopySubtree` проверяет identity до ring (`EditorViewModel.kt:1245-1256`); clipboard публикуется только после `OK` (`EditorScreen.kt:2550-2563`). JVM ring и instrumented stale-clipboard тесты присутствуют. |
| **M-3, OLD/NEW line spans** | **Закрыта для перечисленных форм.** `MxLineTouch(current,previous)`, exact span и diff-recovery разделяют координаты (`EditorViewModel.kt:2908-3077`). Folded child и sparse match выше/ниже property имеют immediate+post-parse oracles (`EditorViewModelStructuralTest.kt:649-701`). Planning/ID/clock/replace идут теми же call paths. |
| **M-4, explicit cut/move в sparse** | **Закрыта.** `onSubtreeCut` удаляет removed identities, `onSubtreeMove` переносит обе группы (`EditorFolding.kt:497-526`); matched parent и прежний targeted reveal покрыты тестами. |
| **M-5, other-file heading** | **Happy path закрыт:** read-only load+parse возвращает path+line (`EditorViewModel.kt:1121-1149`); found/missing покрыты `EditorViewModelOpenAtPointTest.kt:155-165`. Async identity этой формы — M-12 ниже. |
| **m-1, exclusive line end** | **Закрыта.** Используется `to - 1` для non-empty selection (`EditorViewModel.kt:1992-2001`); forward/reversed тест — `EditorViewModelFoldingRevealTest.kt:357-374`. |
| **m-2, persistence ordering/lost update** | **Закрыта.** Process-wide Mutex защищает read-modify-write (`EditorFoldingStore.kt:50-85`), latest pending snapshot и отмена старого writer — в `EditorViewModel.kt:684-715`; обе release order покрыты `EditorFoldingStoreTest.kt:122-157`. |
| **m-3, неполные репродьюсеры кругов 1–2** | **Перечисленные формы закрыты тестами:** held-parse guards, stale system clipboard и cross-instance store присутствуют. Новые пробелы M-11 не выдаются за регрессию старых тестов. |
| **M-6, deletion masks** | **Закрыта.** `EditorSparseController.onLineEdit` сначала удаляет OLD `removed`, затем сдвигает survivors (`EditorFolding.kt:452-490`). Immediate и post-parse projection проверены `EditorViewModelStructuralTest.kt:592-609`. |
| **M-7, point после последнего visible run** | **Закрыта.** Общий gap-код обрабатывает и `candidate >= last`, отступая за trailing LF (`EditorViewModel.kt:572-600`); real-field far-hidden-point/Tab тест сохранён. |
| **M-8, KEEP_THEIRS reset** | **Закрыта для fold/sparse.** External reload отменяет refresh, очищает cache/controllers и заново запускает initial folding (`EditorViewModel.kt:5031-5060`). Тест одновременно содержит старые fold+sparse (`EditorViewModelTest.kt:301-335`). |
| **M-9, persisted title v2** | **Закрыта.** v2 хранит escaped title, v1/partial fail-open, `applyLoaded` требует title для persisted key и сверяет его через reconcile (`EditorFolding.kt:748-770`; `FoldingStatePersistence.kt:170-206`). Тесты renamed/missing-title/legacy/round-trip присутствуют. |
| **B-1, ordinary Tab hidden delete** | **НЕ закрыта как класс.** Исходный ordinary-Tab fixture исправлен containing-run guard (`EditorViewModel.kt:1855-1871`; real-field тест `EditorFoldingProjectionTest.kt:117-139`), но ordinary **yank** остаётся прямым скрытым replace — blocker ниже. |
| **M-10, EOF/CRLF move** | **Закрыта.** `swapEdit` добавляет separator и переносит отсутствие final newline на moved block (`EditorOrgSubtree.kt:70-91`). LF/no-final-newline и CRLF byte-exact+undo тесты — `EditorViewModelStructuralTest.kt:412-436`. Общая swap-формула покрывает оба направления. |
| **M-11, hidden MC marking/edits/motion** | **НЕ закрыта.** Marking filter и pre-mutation source guard добавлены, исходный mark-all fixture исправлен (`EditorViewModelSparseTest.kt:223-238`). Но motion по-прежнему создаёт hidden active targets, а edit guard сравнивает NEW cursor offsets с OLD ranges и отклоняет valid visible edits — major ниже. |
| **M-12, stale other-file/ID** | **Закрыта.** Other-file heading проверяет исходный buffer после load и после parse (`EditorViewModel.kt:1126-1148`), ID — после resolve (`1099-1113`). Оба gated теста fail-closed: `EditorViewModelOpenAtPointTest.kt:167-202`. |
| **m-4, newline folded headline** | **Закрыта.** Positive-delta newline внутри headline раскрывает узел синхронно (`EditorFolding.kt:140-166`); production VM immediate+post-parse тест — `EditorViewModelStructuralTest.kt:611-625`. Line-start insertion остаётся отдельным намеренным переносом. |
| **m-5, debounce/onStop/GC/atomic + cancellation race** | **Закрыта для заявленных форм.** Восстановлены 1 s coalescing и pending-slot cancellation guard (`EditorViewModel.kt:684-715`), `MainActivity.onStop → BufferRegistry.flushFolding`, Room GC и temp+ATOMIC_MOVE (`EditorFoldingStore.kt:58-100`). Timing/flush/cancellation, failed-write preservation и GC имеют тесты (`EditorViewModelFoldingRevealTest.kt:163-211`; `EditorFoldingStoreTest.kt:61-119`). |

## Blocker

### B-1 не закрыта как класс: ordinary yank заменяет canonical region через fold/sparse без reveal+reject

**Контракт:** S-066 FR-12/FR-13, ADR-0027 §5 — clipboard и non-empty replace используют
тот же containing-run guard; правка через runs сначала делает reveal+reject до source
mutation. Исправление ordinary Tab не создаёт исключение для C-y/M-x `yank`.

**Доказательство:** добавленный guard находится только в `onProjectionEdit`
(`EditorViewModel.kt:1855-1871`). Но `yank()` вычисляет range из `mark` и point и
напрямую вызывает `replaceRange` (`3601-3614`); тот вызывает `replaceTextRange` и
сразу публикует результат через `applyMxEdit` (`3646-3697`). Ни один из этих путей не
проверяет visible runs и не вызывает `projectionReveal`. Screen действительно использует
этот метод для C-y/M-x вне MC (`EditorScreen.kt:2742-2753`, `3478-3486`).

**Тест-репродьюсер (JVM, `EditorViewModelStructuralTest`; существующие `loaded`/`lines`):**

```kotlin
@Test
fun ordinaryYankAcrossAFoldRevealsAndRejectsBeforeMutation() = runTest {
    val (viewModel, _, _) = loaded()
    assertEquals(OrgSubtreeResult.OK, viewModel.orgCopySubtree(lines[0])) // seed kill ring
    viewModel.orgCycle(lines[0])
    advanceUntilIdle() // Alpha folded; Beta и тела скрыты

    val mark = lines[0] + 2
    val point = lines[4] + 2 // видимый Gamma после fold joint
    viewModel.setMark(mark)
    viewModel.movePointTo(mark, point, "hardware", "test-setup")
    val before = viewModel.text()

    val inserted = viewModel.yank(point)

    assertNull(inserted) // первая команда отклонена
    assertEquals(before, viewModel.text())
    assertFalse(viewModel.isDirty)
    assertEquals(listOf(SourceRange(0, before.length)), viewModel.projectionVisibleRanges())
    // Фактически yank → replaceRange заменяет [mark,point) вместе со скрытым
    // Alpha/Beta: inserted != null, source изменён, buffer dirty.
}
```

Real-field вариант получается теми же C-SPC → C-n к следующему видимому headline → C-y;
дополнительный oracle — source/clean/undo не меняются, fold раскрывается.

**Формы класса:** hardware/IME ordinary Tab — **проверено, исправлены**; ordinary C-y и
M-x yank — **проверено общим репродьюсером выше**; M-y после fold между yank и yank-pop
использует тот же неохранённый `replaceRange` — **проверено по коду, отдельно не
прогонялось**. Query-replace имеет собственный direct write в `applyReplacement`
(`EditorViewModel.kt:2804-2834`); если текущий match снова скрыт fold перед confirm, тот
же guard отсутствует — **проверено по коду, не прогонялось**. Explicit Org cut/move по
свежему parse являются разрешённым исключением и сюда не входят; MC рассмотрен в M-11.

## Major

### M-11 не закрыта: motion создаёт hidden targets, а NEW cursor offsets проверяются по OLD visibility

**Что исправлено:** `mcVisibleOutcome` фильтрует fake targets при marking
(`EditorViewModel.kt:3885-3899`), а `applyMcEdit` проверяет source edits до
history/source mutation (`4512-4531`). Это закрывает исходный sparse mark-all fixture.
Два оставшихся механизма независимы.

#### 1. `mcMove` публикует скрытые master/fake points без какого-либо visibility guard

`mcMove` выполняет core motion по canonical документу и безусловно присваивает/pубликует
результат (`EditorViewModel.kt:4120-4134`). `applyMcEdit` при motion не вызывается.
Следующая правка будет отклонена, но между motion и ей уже существуют запрещённые
активные hidden targets.

**Тест-репродьюсер (JVM, `EditorViewModelSparseTest`):**

```kotlin
@Test
fun sparseMcMotionNeverPublishesHiddenActiveTargets() = runTest {
    val source = "* Same\nbody one\n* Same\nbody two\n"
    val viewModel = loaded(source)
    viewModel.orgMatchSparseTree("Same")
    advanceUntilIdle() // видимы только headline lines 0 и 2: [0,7), [12,19)

    viewModel.setMark(2)
    viewModel.movePointTo(2, 6, "hardware", "test-setup")
    assertTrue(viewModel.mcMarkAll(6))
    assertTrue(viewModel.mcState.value.active) // setup: master + один видимый fake
    assertTrue(viewModel.mcKeyboardQuit()) // снять marks, остаться в MC

    viewModel.mcMove(EmacsMotion.Command.NEXT_LINE, 40, "test")

    val state = viewModel.mcState.value
    val visible = viewModel.projectionVisibleRanges()
    fun isVisible(point: Int) = visible.any { point >= it.start && point < it.endExclusive }
    assertTrue(isVisible(state.masterPoint))
    assertTrue(state.cursors.all { cursor ->
        isVisible(cursor.point) && (cursor.mark?.let { mark -> isVisible(mark) } != false)
    })
    // Фактически C-n публикует master=13 в hidden "body one" и fake=25
    // в hidden "body two"; MC остаётся active.
}
```

Допустимая реализация может отбросить hidden destinations или выйти из MC с безопасным
point; oracle намеренно требует только отсутствие hidden active targets, а не конкретную
стратегию.

#### 2. Guard отклоняет valid visible fan-out: `FanOutResult` уже в NEW coordinates

`MultiCursorState.insert` возвращает remapped points НОВОГО буфера
(`MultiCursorState.kt:177-209`). Но `applyMcEdit` сравнивает `result.masterPoint/cursors`
с ranges СТАРОГО буфера (`EditorViewModel.kt:4517-4525`). Вставка перед fold/sparse joint
сдвигает caret в позицию, которая в OLD coordinates была первым hidden байтом; команда
ошибочно отклоняется и выходит из MC.

**Тест-репродьюсер (тот же класс, независимый от motion):**

```kotlin
@Test
fun sparseMcInsertAtVisibleLineEndIsNotRejectedAgainstOldRanges() = runTest {
    val source = "* Same\nbody one\n* Same\nbody two\n"
    val viewModel = loaded(source)
    viewModel.orgMatchSparseTree("Same")
    advanceUntilIdle()
    viewModel.setMark(2)
    viewModel.movePointTo(2, 6, "hardware", "test-setup")
    assertTrue(viewModel.mcMarkAll(6))
    assertTrue(viewModel.mcState.value.active)
    assertTrue(viewModel.mcKeyboardQuit()) // points 6 и 18, оба видимы

    assertTrue(viewModel.mcInsert("X"))

    assertEquals("* SameX\nbody one\n* SameX\nbody two\n", viewModel.buffer().editableText().toString())
    assertTrue(viewModel.mcState.value.active)
    // NEW masterPoint=7. В OLD projection [0,7) его уже нет: offset 7 был
    // началом hidden body. Guard делает mcExit и source остаётся неизменным.
}
```

**Формы класса:** mark-all/next/previous/lines/edit-lines проходят общий outcome filter —
**проверено по коду**, исходный mark-all прогон представлен тестом; motion whitelist
C-f/b/n/p, M-f/b, C-a/e идёт через неохранённый `mcMove` — **проверено по коду**, primary
C-n выше. Insert/yank/delete/IME/fallback делят `applyMcEdit`; OLD/NEW cursor defect у
insert — **проверено репродьюсером**, остальные формы и boundary variants — **проверено
по общему коду, отдельно не прогонялись**. Whole-buffer `mcOrgVisibility` не ограничивает
off-screen large-buffer marking, а `mcBounds` сохраняет narrowing/EGV; новых отдельных
дефектов в этих двух правилах не найдено, но они не закрывают два механизма выше.

### M-13. Windowed scroll по-прежнему переводит visible-line indices в source lines арифметически; fold/sparse останавливает движение по файлу

**Контракт:** S-066 FR-10, ADR-0027 §1/§6 и T-388 AC-4/AC-6 — VisibleProjection
объединяет folding/sparse и visible-window, chunked scrolling сохраняет source-line anchor
и работает на large/giant-fold документах.

**Доказательство:** поле теперь содержит несколько visible runs, но scroll-report вычисляет
`local` по сжатому тексту и возвращает `topAbs = window.startLine + local`
(`EditorScreen.kt:3781-3798`). Это верно только для непрерывного окна. После скрытых строк
`local` меньше source-line index. `onWindowScrolledToLine` затем вызывает
`ensureVisible` для этой неверной строки (`EditorViewModel.kt:4707-4714`). В результате у
частично свёрнутого окна невозможно достичь порога следующего chunk: поле заканчивается,
хотя в документе остаются видимые строки. Если fold покрывает остаток source-window,
поле может состоять только из headline.

**Тест-репродьюсер (real field, `EditorFoldingProjectionTest`; использовать `ScrollBy`
helper из `EditorWindowedScrollTest.kt:59-67`):**

```kotlin
@Test
fun windowedFold_scrollsPastTheFirstSourceWindowToEof() {
    val source = buildString {
        append("* Top\n")
        repeat(100) { append("body $it ${"x".repeat(24)}\n") }
        append("* Next\n")
        repeat(8000) { append("* line $it ${"x".repeat(20)}\n") }
    } // >150 KiB, windowed; fold Top оставляет Next и последующие headlines видимыми
    setRouteContent(source)
    emacsFocusAndHome()
    pressKey(android.view.KeyEvent.KEYCODE_TAB)
    awaitField("Top folded, Next visible") {
        !editorText().contains("body 99 ") && editorText().contains("* Next")
    }

    var steps = 0
    while (!editorText().contains("* line 7999 ") && steps++ < 120) {
        if (!scrollByPx(20_000f)) break
        composeRule.waitForIdle()
    }

    assertTrue("folded projection must scroll to EOF", editorText().contains("* line 7999 "))
    assertFlags(cleanFlags)
    // Фактически исходное window ≈[0,400), а после скрытия 100 строк в поле лишь
    // ≈300 visible lines. У его низа local<300 → topAbs<300 вместо source≈400;
    // ensureVisible не сдвигает окно, ScrollBy упирается в max, EOF недостижим.
}
```

**Формы класса:** fold — **проверено primary репродьюсером**; sparse использует те же
runs/арифметику — **проверено по коду, не прогонялось**. После исправления top-line mapping
нужны oracles и для остальных форм того же преобразования: old-anchor
`previousStart + anchorLocal` (`EditorScreen.kt:2983-2993`), source `delta` как индекс
visible-lines при counter-scroll (`2966-3006`), residual anchor
`anchor.absoluteLine - window.startLine` (`3054-3066`) — **проверено по коду, отдельно не
прогонялись**. Строка статуса использует похожее `firstVisibleLine + localLine`
(`3103-3118`), но selection-request effect может затем исправить её — **независимый
runtime-эффект не проверен и в отдельную находку не выделен**. Giant fold, оставляющий
один headline внутри source-window, — **проверено по тому же base/window коду, отдельно
не прогонялось**.

## Итог по AC

- **AC-1/AC-2:** FAIL — M-11 нарушает MC/visibility контракт; M-13 затрагивает
  folding/sparse large-buffer navigation.
- **AC-5:** FAIL — B-1 допускает скрытую ordinary замену source.
- **AC-6:** FAIL — общий MC hidden/stale guard не сохраняет valid visible fan-out.
- **AC-3/AC-4 и исправления M-10/M-12/m-4/m-5:** прежние перечисленные формы закрыты,
  но не перевешивают открытые blocker/major.
- **AC-7:** PASS невозможен при открытых находках; гейты этим ревью не запускались и
  как пройденные не учитывались.
