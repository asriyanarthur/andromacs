# T-388 — независимое ревью, круг 3

**Вердикт: FAIL.** Находки: **blocker 0 / major 4 / minor 0**.

Ревью статическое. Вход: S-066, ADR-0027, контракт T-388, отчёты кругов 1–2 и полный
diff `53d82340fd4b37f586fe56e3b71763630e4ca4c6..HEAD`, включая новые файлы и тесты.
HANDOFF/lessons и объяснения автора как доказательства не использовались. Код и тесты
не менялись, коммита нет; прогонов этим ревью не было. «Проверено» ниже означает
трассировку кода и точный репродьюсер, а не заявление о выполненном прогоне.

## Сначала: статус находок кругов 1–2

| Находка | Результат круга 3 |
|---|---|
| **M-1, post-suspend identity** | **Закрыта.** Guard после parse есть в debounce (`EditorViewModel.kt:638-642`), initial (`673-676`), cycle (`737-740`), global (`791-794`), hide (`816-819`), sparse (`839-842`), local link (`1113-1117`) и occur (`1449-1454`). Held-parse формы cycle/global/hide, debounce, STARTUP initial и local link получили тест `EditorViewModelStructuralTest.kt:467-562`; stale sparse/occur — `425-464`. |
| **M-2, stale copy** | **Закрыта.** `orgCopySubtree` проверяет identity до `killRing.push` (`EditorViewModel.kt:1206-1217`). JVM проверяет ring (`EditorViewModelStructuralTest.kt:300-317`), screen публикует clipboard только при `OK` (`EditorScreen.kt:2550-2563`), а instrumented `staleCopyResultDoesNotReplaceTheSystemClipboard` (`EditorStructuralEditTest.kt:221-252`) сохраняет предустановленный `STALE`. |
| **M-3, OLD/NEW line spans** | **Прежние формы закрыты.** `MxLineTouch(current, previous)` разделяет NEW и OLD spans (`EditorViewModel.kt:2888-2928`, `2980-3024`). У insertion OLD span пуст; folded child и sparse match сдвигаются по OLD end, а не попадают в раздутый NEW range. Одиночный `MxEditSpan` идёт первым и использует `lineTouchForSpan`, без common-prefix/suffix document scan. Property над folded child и над sparse match проверены до и после parse (`EditorViewModelStructuralTest.kt:604-638`); planning/ID/clocking используют тот же путь (`EditorViewModel.kt:2214`, `2254`, `2503`, `2523`), query-replace/generic edit — exact span (`2772-2776`, `3621-3630`). |
| **M-4, cut/move в sparse** | **Формы explicit Org cut/move закрыты.** `onSubtreeCut` удаляет строки удалённого subtree и сдвигает нижние, `onSubtreeMove` переносит обе sibling-группы и оба набора retained/revealed (`EditorFolding.kt:480-513`; вызовы — `EditorViewModel.kt:1191`, `1244`). Есть тесты cut/move matched parent (`EditorViewModelStructuralTest.kt:245-259`, `392-408`) и cut с прежним targeted reveal (`261-277`). Move с прежним reveal дополнительно проверен по общему remap кода. **Обычная destructive правка вне explicit cut/move осталась дефектной — новая M-6 ниже.** |
| **M-5, other-file heading** | **Закрыта.** Read-only load+parse возвращает path+line (`EditorViewModel.kt:1094-1109`), AppRoot передаёт line в `Screen.Editor` (`AppRoot.kt:1083-1085`); found/missing покрыты `EditorViewModelOpenAtPointTest.kt:142-149`. |
| **m-1, exclusive line end** | **Закрыта.** Для non-empty range используется `to - 1` после нормализации направления (`EditorViewModel.kt:1939-1948`); forward/reversed тест — `EditorViewModelFoldingRevealTest.kt:323-340`. |
| **m-2, persistence ordering/lost update** | **Закрыта.** Per-VM `previous?.join()` сохраняет invocation order (`EditorViewModel.kt:681-689`), process-wide Mutex защищает read-modify-write (`EditorFoldingStore.kt:42-67`). Per-VM ordering покрыт `EditorViewModelFoldingRevealTest.kt:166-177`; два instance на общем файле и обе расстановки путей/освобождения — `EditorFoldingStoreTest.kt:56-87`. |
| **m-3, неполные репродьюсеры классов** | **Закрыта для перечисленных в круге 2 форм:** добавлены все named held-parse тесты, stale system clipboard и cross-instance store, перечисленные выше. |

## Major

### M-6. Обычное удаление/замена нескольких строк переносит sparse visibility удалённых строк на survivors

**Контракт:** T-388 AC-2/AC-5, S-066 FR-4/FR-12, ADR-0027 §5 — после reveal retry
обычная правка редактирует видимый canonical range, но строки удалённого содержимого не
должны оставаться в sparse-маске и раскрывать unrelated survivors.

**Доказательство:**

- Explicit cut/move теперь имеют отдельный exact remap, но все остальные exact edits идут
  через `EditorSparseController.onLineEdit` (`EditorViewModel.kt:2892`, `2919-2928`).
- `onLineEdit` сдвигает только строки `>= oldEnd`; строки в OLD deleted range
  `[editedLine, oldEnd)` не удаляются ни из `retainedLines`, ни из `revealedLines`
  (`EditorFolding.kt:452-477`). Добавление NEW `touched` не убирает эти старые индексы.
- Последующий `onParsed` делает union старых retained с новыми matches (`435-438`), поэтому
  debounce не исправляет перенос visibility на другое содержимое.

**Тест-репродьюсер (JVM, `EditorViewModelStructuralTest`; fixture и `lines` уже есть):**

```kotlin
@Test
fun ordinaryDeleteOfARevealedSparseParentDropsAllRemovedSparseLines() = runTest {
    val (viewModel, _, _) = loaded()
    viewModel.orgMatchSparseTree("Beta") // retained OLD {0 Alpha, 2 Beta}
    advanceUntilIdle()
    val selection = ProjectionSelection(lines[0], lines[4]) // весь Alpha+Beta, Gamma НЕ входит

    // Первый ambiguous ввод делает reveal+reject; retry на видимом canonical range разрешён.
    viewModel.projectionReveal(viewModel.projectionVisibleRanges(), selection)
    assertTrue(viewModel.onProjectionEdit(EditorBuffer.RangeEdit(lines[0], lines[4], "")))
    runCurrent()

    assertEquals(gammaBlock + epsilonBlock, viewModel.text())
    // NEW line 0 = Gamma под caret. Все строки удалённого Alpha+Beta должны исчезнуть из masks.
    assertEquals(listOf(SourceRange(0, 8)), viewModel.projectionVisibleRanges())
    advanceUntilIdle()
    assertEquals(listOf(SourceRange(0, 8)), viewModel.projectionVisibleRanges())

    // Фактически OLD retained {0,2} и revealed {1,3} не удалены: видны Gamma/body gamma
    // и чужие Delta/body delta, то есть SourceRange(0, 39), также после parse.
}
```

**Формы класса:**

- projected region delete после reveal — **проверено**, репродьюсер выше;
- `replaceRange`/yank и query-replace с отрицательным line delta — **проверено по общему
  exact-span call path**, отдельно не прогонялись;
- строкоизменяющие planning/property/clock правки с прежним reveal в удаляемом OLD span —
  **проверено по тому же `onLineEdit`**, отдельно не прогонялись;
- explicit Org cut/move — **проверено, этим дефектом не затронуты** благодаря отдельным
  `onSubtreeCut`/`onSubtreeMove`;
- insertion и in-line edit — **проверено**, этим дефектом не затронуты.

### M-7. `keepPointVisible` оставляет canonical point в скрытой строке после последнего visible run; следующий Tab пишет в тело вместо cycle

**Контракт:** T-388 AC-1/AC-2, S-066 FR-3/FR-4/FR-13 — после visibility change point
находится на видимом заголовке; Tab на видимом sparse match локально раскрывает тело, а не
вставляет символ в скрытую строку.

**Доказательство:** в `safe()` (`EditorViewModel.kt:578-591`) случай `candidate > last`
сразу возвращает `last` — `sourceEnd` последнего visible run. Если за ним следует trailing
hidden gap и run заканчивается `\n`, этот source offset уже является НАЧАЛОМ следующей
скрытой строки. Ветка, которая правильно отступает на `gapStart - 1`, выполняется только
для остальных случаев. Поэтому, например, sparse `Beta` при исходном point на последней
скрытой строке публикует source offset начала `body beta`. Screen затем видит не headline и
уходит в `insertOrdinaryTab` (`EditorScreen.kt:2478-2491`).

**Тест-репродьюсер (real field, `EditorSparseProjectionTest`; существующие `text`,
`caretOnLine`, `runSparseQuery`):**

```kotlin
@Test
fun tabAfterSparseFromFarHiddenPointCyclesTheVisibleMatchInsteadOfEditingItsBody() {
    setRouteContent(text)
    caretOnLine(9) // body epsilon; далеко ПОСЛЕ последнего visible run, не на его joint
    runSparseQuery("Beta")
    waitText(betaSparse)

    pressKey(android.view.KeyEvent.KEYCODE_TAB)

    waitText("* Alpha\n** Beta\nbody beta\n")
    assertFlags(cleanFlags)
    // Фактически point = началу скрытого body beta; в него вставляется '\t', поле показывает
    // "** Beta\n\tbody beta\n", source становится dirty вместо локального org-cycle.
}
```

**Формы класса:** native sparse — **проверено репродьюсером**; engine `org-query` —
**проверено по `applyOrgQueryResult` → `keepPointVisible`** (`EditorViewModel.kt:986-991`);
global cycle и hide-suball — **проверено по их общему вызову** (`795-800`, `820-824`).
Локальный `orgCycle` при сворачивании имеет собственный `bodyStart - 1` и этой формой не
затронут. Случай point точно на `last` имеет отдельный корректный отступ; дефектен именно
`candidate > last`.

### M-8. `KEEP_THEIRS` подставляет внешний текст под старые fold/sparse indices без reset или свежего parse

**Контракт:** T-388 AC-3/AC-4, S-066 FR-8/FR-15, ADR-0027 §7 — clean/external reload не
переносит слепо anchors между версиями; неоднозначный узел раскрывается, а sparse-маска
старого документа не применяется к новому.

**Доказательство:** ветка `ConflictOutcome.TheirsLoaded` создаёт новый external buffer,
сбрасывает history/narrowing/window и публикует его (`EditorViewModel.kt:4909-4932`), но не
вызывает ни `folding.reset()`/`sparse.reset()`, ни `applyInitialFolding`, ни
`scheduleOrgAnchorRefresh`. Для сравнения обычный `load()` сбрасывает оба контроллера
(`1289-1291`). После conflict resolution `projectionVisibleRanges()` продолжает вычитать
старые folding/sparse ranges из внешнего текста (`1898-1911`) не только до debounce, а
бессрочно, пока другая Org-команда не сделает parse.

**Тест-репродьюсер (JVM; использовать существующий conflict fixture по образцу
`EditorViewModelTest.keep theirs reloads external bytes and clears dirty`):**

```kotlin
@Test fun keepTheirsDoesNotApplyTheOldFoldToExternalContent() = runTest {
    // initial = "* Alpha\nbody\n"; saveRepository возвращает Conflict, затем
    // TheirsLoaded(bytes = "* External\nsecret\n".toByteArray(), …).
    val viewModel = viewModelWithConflict(initial = "* Alpha\nbody\n")
    viewModel.load(); advanceUntilIdle()
    viewModel.orgCycle(0); advanceUntilIdle() // collapsed OLD key (0,1)
    assertEquals(MxSetPropertyResult.OK, viewModel.mxSetProperty(0, "Effort", "1h"))
    viewModel.save(); advanceUntilIdle()

    viewModel.resolveConflict(ConflictResolution.KEEP_THEIRS)
    advanceUntilIdle()

    assertEquals("* External\nsecret\n", viewModel.buffer().editableText())
    val expected = listOf(SourceRange(0, "* External\nsecret\n".length))
    assertEquals(expected, viewModel.projectionVisibleRanges())
    // Фактически OLD (0,1)/subtreeEnd=2 скрывает "secret\n" в новом документе.
}
```

Тот же тест с активным sparse вместо fold обязан показать весь external text: сейчас старые
`retainedLines`/`revealedLines` также сохраняются. **TheirsLoaded + fold — проверено
репродьюсером; TheirsLoaded + sparse — проверено по коду.** `MineSaved` содержимое не меняет
и не входит в дефект; обычный clean `load()` имеет reset и также не входит.

### M-9. Persisted fold восстанавливается по line+level без обязательной title-проверки

**Контракт:** T-388 AC-3/AC-4 и S-066 FR-15 — `FoldingKey(startLine, level)` не переносится
слепо между версиями; anchor проверяется по title/level, неоднозначный узел раскрывается.

**Доказательство:** `EditorFoldingController.applyLoaded` вызывает
`EditorFolding.reconcile(..., emptyMap(), anchors)` (`EditorFolding.kt:732-740`). В
`reconcile` отсутствие прежнего title означает безусловное `true` (`86-98`). Поэтому после
перезапуска/чистого восстановления запись, созданная для `* Alpha`, молча сворачивает другой
заголовок с тем же startLine/level, например `* Renamed`. Отсутствие anchor и смена level
отбрасываются, а обязательная title-проверка для persisted формы отсутствует.

**Тест-репродьюсер (чистый JVM, `EditorFoldingTest`):**

```kotlin
@Test
fun persistedFoldWithTheSameLineAndLevelButAnotherTitleIsAmbiguousAndOpens() {
    val renamed = OrgDocument(
        path = "folding.org",
        lines = 2,
        roots = listOf(headline(level = 1, title = "Renamed", startLine = 0, endLine = 2)),
    )
    val persisted = FoldingState(collapsed = setOf(FoldingKey(0, 1))) // сохранено для "Alpha"
    val controller = EditorFoldingController()

    controller.applyLoaded(renamed, startup = FoldingState(), persisted = persisted)

    assertTrue(controller.collapsed.isEmpty())
    // Фактически collapsed == {FoldingKey(0,1)}: titleAtCollapse == null → keep.
}
```

**Формы класса:** тот же title/level — **проверено, должен восстанавливаться**; missing
anchor или changed level — **проверено, отбрасывается кодом**; changed title при том же
key — **проверено репродьюсером, не отбрасывается**. In-memory `onParsed` имеет title map и
не закрывает persisted-форму.

## Остальные части полного diff

- `org-query`: clean/dirty, identity до/после off-main parse, item startLine/level/title,
  error/empty/truncated paths просмотрены; нового несоответствия, кроме общего point-дефекта
  M-7, не найдено.
- Canonical copy/kill, explicit subtree cut/move, other-file heading, decoration вне field,
  composing→MC-exit→visibility и registry/keymap wiring дополнительных blocker-дефектов не
  показали. Это не отменяет находки выше и не является заявлением о прогоне гейтов.

## Итог по AC

| AC | Статический результат |
|---|---|
| AC-1 | **FAIL:** M-7 нарушает point/Tab после visibility change. |
| AC-2 | **FAIL:** M-6 и M-7 нарушают sparse visibility и локальный cycle. |
| AC-3 | **FAIL:** M-8 и M-9 затрагивают clean/external reload и persisted anchors. |
| AC-4 | **FAIL:** M-6 сохраняет stale sparse indices после parse; M-8/M-9 нарушают identity guard. |
| AC-5 | Прежние explicit cut/copy/move дефекты закрыты, но M-6 затрагивает обычный retry после reveal. |
| AC-6 | Отдельные org-query guards проверены; общий AC не закрыт из-за открытых major. |
| AC-7 | Не может быть PASS с открытыми major; гейты этим ревью не запускались и не выдаются за пройденные. |
