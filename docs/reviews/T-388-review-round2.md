# T-388 — независимое ревью, круг 2

**Вердикт: FAIL.** Находки: **blocker 0 / major 2 / minor 1**.

Ревью статическое. Вход: S-066, ADR-0027, контракт T-388, отчёт круга 1 и состояние
`HEAD` ветки `task/T-388` для диапазона
`53d82340fd4b37f586fe56e3b71763630e4ca4c6..HEAD`. HANDOFF/lessons и история
реализации как доказательства не использовались. Код и тесты не менялись, коммита нет;
прогонов этим ревью не было. «Проверено» ниже означает трассировку кода и точный
репродьюсер, а не заявление о выполненном прогоне.

## Major

### M-3 не закрыта: NEW-buffer line span сравнивается с OLD-buffer anchors; многострочная правка раскрывает нижележащий folded child

**Контракт:** T-388 AC-4/AC-5, S-066 FR-8/FR-15, ADR-0027 §7 — anchors синхронно
следуют edit deltas; правка drawer над child не является правкой child и не должна
раскрывать его ни до, ни после debounce-parse.

**Доказательство:**

- `applyMxEdit` восстанавливает диапазон через `lineTouchFromTextDiff` и передаёт его в
  `folding.onLineEdit` (`EditorViewModel.kt:2882-2906`). Для exact span используется тот
  же NEW-buffer `lineTouchForOffsets` (`2887-2890`, `2943-2955`).
- Но `EditorFolding.applyEdit` получает ещё СТАРЫЕ `anchors`/`collapsed`, а сравнивает их
  `startLine` с NEW-buffer `editedEndLineExclusive` (`EditorFolding.kt:125-183`, особенно
  `147-152`). При вставке трёх строк с NEW-span `[1,4)` старый child на line 2 попадает в
  `touched` и удаляется из `collapsed`, хотя должен сдвинуться на line 5.
- Существующий тест `propertyInsideAFoldDoesNotExposeItsBodyBeforeOrAfterTheParse`
  (`EditorViewModelStructuralTest.kt:430-445`) сворачивает РОДИТЕЛЯ Alpha. Внешний fold
  маскирует потерю fold у Beta, поэтому тест зелёный при дефекте.

**Тест-репродьюсер (добавить в `EditorViewModelStructuralTest`):**

```kotlin
@Test
fun propertyAboveAFoldedChildDoesNotRevealThatChild() = runTest {
    val (viewModel, _, _) = loaded()
    viewModel.orgCycle(lines[2]) // Beta folded; Alpha expanded
    advanceUntilIdle()
    assertEquals(
        listOf(SourceRange(0, 27), SourceRange(37, 99)),
        viewModel.projectionVisibleRanges(),
    )

    assertEquals(
        MxSetPropertyResult.OK,
        viewModel.mxSetProperty(lines[0], "Effort", "2:00"),
    )
    runCurrent() // до 300 ms debounce

    // Drawer занимает 32 chars. Beta: 19→51, её скрытое body: [27,37)→[59,69).
    val expected = listOf(SourceRange(0, 59), SourceRange(69, 131))
    assertEquals(expected, viewModel.projectionVisibleRanges())
    advanceUntilIdle()
    assertEquals(expected, viewModel.projectionVisibleRanges())

    // Фактически сразу и после parse: [SourceRange(0, 131)] — body beta раскрыто.
}
```

**Формы того же класса:**

- property над folded child — **проверено**, репродьюсер выше;
- native sparse в той же точке — **проверено по коду**: `sparse.onLineEdit` тоже получает
  NEW-span, но сдвигает СТАРЫЕ `retainedLines` от `editedEndLineExclusive`
  (`EditorFolding.kt:448-468`). После sparse `Beta` и property на Alpha фактический
  immediate projection — `[0,40)`; новый match Beta на `[51,59)` скрыт. Нужен отдельный
  assert сразу после `runCurrent()`;
- planning/ID/clocking без exact span — **проверено по общему call path**
  (`EditorViewModel.kt:2202-2211`, `2228-2251`, `2486-2520`), отдельно не прогонялись;
  затронуты, когда их многострочная правка находится выше fold/sparse line;
- query-replace/generic exact span — **проверено по коду**, тот же OLD/NEW переход через
  `lineTouchForOffsets`; отдельные многострочные формы не прогонялись;
- `insertedAtLineStart=true` — **частично проверено**: специальная ветка спасает только
  `line == editedLine`, но не остальные старые строки, попавшие в ширину NEW-span
  (`EditorFolding.kt:147-152`). Существующий тест вставки одной строки эту форму не покрывает;
- однострочная in-line правка (`delta == 0`, один touched line) — **проверено**, этим
  дефектом не затронута.

### M-4 не закрыта: `revealSparseTouched=false` не удаляет/не переносит старые sparse lines при cut/move

**Контракт:** T-388 AC-2/AC-5, ADR-0027 §5 — после cut виден ближайший surviving target,
после move — moved target; surviving lines не должны получить visibility удалённого или
перемещённого subtree только потому, что заняли его числовые indices.

**Доказательство:**

- Cut/move действительно передают `revealSparseTouched=false`
  (`EditorViewModel.kt:1185-1190`, `1237-1242`), и это закрывает только добавление
  `touched` в конце `onLineEdit` (`EditorFolding.kt:464-468`).
- Но перед этим безусловно сдвигаются/сохраняются старые `retainedLines` и
  `revealedLines` (`460-463`). При cut удалённого match или его предка старые retained
  indices остаются; при move с `delta == 0` не меняются вообще. `onParsed` затем делает
  union старых retained с новыми matches, а не удаляет устаревшие (`418-439`).
- Поэтому свежие тесты (`EditorViewModelStructuralTest.kt:213-236`, `328-349`) проходят
  лишь потому, что редактируют Gamma ниже неизменных match Alpha/Beta и не создают
  предварительных targeted reveals.

**Тест-репродьюсер 1 — cut удаляет match и его parent:**

```kotlin
@Test
fun cutOfAMatchedParentDoesNotTransferOldMatchIndicesToSurvivors() = runTest {
    val (viewModel, _, _) = loaded()
    viewModel.orgMatchSparseTree("Beta") // retained OLD {0 Alpha, 2 Beta}
    advanceUntilIdle()

    assertEquals(OrgSubtreeResult.OK, viewModel.orgCutSubtree(lines[0])) // Alpha+Beta removed
    advanceUntilIdle()

    assertEquals(gammaBlock + epsilonBlock, viewModel.text())
    // Matches исчезли вместе с Alpha/Beta; targeted jump открывает только Gamma headline.
    assertEquals(listOf(SourceRange(0, 8)), viewModel.projectionVisibleRanges())
    // Фактически OLD retained {0,2} остаются: дополнительно виден Delta [19,28).
    assertTrue(viewModel.undo())
    assertEquals(text, viewModel.text())
}
```

**Тест-репродьюсер 2 — move переставляет match и его parent:**

```kotlin
@Test
fun moveOfAMatchedParentMovesSparseLinesWithContentNotOldIndices() = runTest {
    val (viewModel, _, _) = loaded()
    viewModel.orgMatchSparseTree("Beta")
    advanceUntilIdle()

    assertEquals(OrgSubtreeResult.OK, viewModel.orgMoveSubtree(lines[0], up = false))
    advanceUntilIdle()

    assertEquals(gammaBlock + alphaBlock + epsilonBlock, viewModel.text())
    // NEW Alpha=4 (39..47), NEW Beta=6 (58..66): surviving match + moved target/ancestor.
    assertEquals(
        listOf(SourceRange(39, 47), SourceRange(58, 66)),
        viewModel.projectionVisibleRanges(),
    )
    // Фактически дополнительно видны чужие Gamma [0,8) и Delta [19,28) от OLD {0,2}.
}
```

**Ещё одна форма — уже существующий targeted reveal, проверено по коду:** после sparse
`Beta` выполнить `jumpToLine(5)` (OLD `revealedLines += {4,5}`), затем cut Gamma на
`lines[4]`. Ожидаются runs `[0,8)`, `[19,27)`, `[37,47)`; фактически `{4,5}` остаются на
Epsilon и его body, последний run — `[37,60)`. Этот вариант отдельным тестом в diff не
покрыт.

Итого: исходные формы «cut/move ниже неизменных matches, без прежних reveals» —
**проверено, исправлены**; удаление/перестановка самих retained nodes и destructive edit
с прежними `revealedLines` — **проверено, НЕ исправлены**.

## Minor

### m-3. Не все формы классов круга 1 получили mutation-sensitive репродьюсеры

R-REVIEW-IND требует закрывать класс тестом на каждую форму. Код guard'ов в основном
есть, но опубликованные тесты доказывают только часть форм:

- **M-1:** stale sparse и occur имеют тесты
  (`EditorViewModelStructuralTest.kt:367-405`). Для `orgCycle`, global cycle, hide-suball,
  initial folding, local link и debounce refresh отдельных held-parse тестов нет; единственный
  `HeldDispatcher` находится в этом же классе и используется только для cut/copy/sparse/occur.
  **Репродьюсер:** параметризовать свежие VM для `orgCycle(lines[0])`, `orgGlobalCycle()`,
  `orgHideSubAll()`: начать held parse B, опубликовать C, снять snapshots
  `selectionRequest`/`foldingVersion`, затем `io.release(); runCurrent()` и assert, что оба
  snapshot не изменились. Для debounce сначала установить fold, начать задержанный refresh B,
  затем C и повторить те же assertions. Для local link запустить `resolveOpenAtPoint` на B,
  изменить C до release и ожидать `HeadingNotFound` без jump. Для initial folding удержать
  parse persisted/STARTUP-state, сменить buffer и проверить отсутствие projection publication.
- **M-2:** JVM-тест (`EditorViewModelStructuralTest.kt:260-276`) доказывает только kill ring.
  **Репродьюсер системного clipboard:** instrumented-команда с предустановленным `STALE`, held
  parse B → edit C → release; результат `STALE_PARSE`, clipboard остаётся `STALE`. Сейчас
  instrumented copy-тест (`EditorStructuralEditTest.kt:194-213`) покрывает только happy path.
- **m-2:** per-VM порядок имеет красный/зелёный oracle
  (`EditorViewModelFoldingRevealTest.kt:166-177`). Cross-instance read-modify-write — нет.
  **Репродьюсер:** два `FileEditorFoldingStore` на одном test filesDir, синхронно начать save
  двух разных paths с gated dispatchers, после завершения `load` обязан вернуть обе записи;
  повторить с противоположным порядком освобождения.

Это test-evidence дефект, а не отдельно доказанная runtime-регрессия: соответствующий код
guard/lock присутствует. Поэтому severity — minor.

## Статус каждой прежней находки

| Находка | Код в круге 2 | Репродьюсер/статус |
|---|---|---|
| **M-1 post-suspend identity** | Guard есть после parse в debounce (`EditorViewModel.kt:638-642`), initial (`673-676`), cycle (`737-740`), global (`791-794`), hide (`816-819`), sparse (`839-842`), local link (`1114-1116`) и occur (`1446-1449`). Structural refresh также guarded (`1153-1158`). | Runtime-дефект по перечисленным путям **закрыт кодом**; sparse/occur имеют прямые тесты. Полное доказательство класса частичное — **m-3**. |
| **M-2 stale copy** | `orgCopySubtree` проверяет `isCurrent` до `killRing.push` (`1205-1216`); screen публикует clipboard только при `OK` (`EditorScreen.kt:2550-2557`). | **Закрыта кодом**, stale ring покрыт тестом; stale clipboard — **m-3**. |
| **M-3 line-span derivation** | Prefix/suffix recovery добавлен, но NEW-span неправильно применяется к OLD coordinates. | **НЕ закрыта — major выше.** |
| **M-4 cut/move в sparse** | Добавлен `revealSparseTouched=false`, но старые retained/revealed indices не инвалидируются. | **НЕ закрыта — major выше.** |
| **M-5 other-file heading** | `otherFileHeadingTarget` делает read-only load+parse и возвращает path+line (`EditorViewModel.kt:1094-1110`); AppRoot открывает Editor с этим line (`AppRoot.kt:1083-1085`). Второй live/write buffer не создаётся. | **Закрыта кодом и JVM-тестом** `EditorViewModelOpenAtPointTest.kt:142-149` (found + missing). |
| **m-1 exclusive line end** | `lastIncluded = to - 1` для non-empty range, направление нормализуется (`EditorViewModel.kt:1935-1944`). | **Закрыта кодом и forward/reversed тестом** `EditorViewModelFoldingRevealTest.kt:323-340`. |
| **m-2 latest-write persistence** | Per-VM `previous?.join()` сохраняет invocation order (`EditorViewModel.kt:681-689`); process-wide Mutex защищает read-modify-write (`EditorFoldingStore.kt:42-67`). | **Закрыта кодом**; per-VM ordering покрыт, cross-file concurrency — **m-3**. |

## Остальные новые правки

- Все call sites `parsedOrgDocument` просмотрены: либо непосредственный post-parse identity
  guard, либо guard в cut/copy/move до mutation/publication. Нового незащищённого применения
  stale `OrgDocument` к projection/point не найдено.
- Direct STARTUP scan (`EditorViewModel.kt:652-678`) не вызывает `OrgDocumentReader` для
  default/expanded/persisted-empty load; non-empty initial fold остаётся identity-guarded.
- Other-file heading, exclusive reveal и persistence lock дополнительных blocker-дефектов не
  показали. Отсутствие тестов отдельных форм отражено в m-3, а не выдаётся за фактический
  красный прогон.

## Итог по AC

- **AC-1/AC-2:** FAIL — M-4 нарушает targeted visibility в sparse; M-3 также затрагивает
  sparse/folding после правок.
- **AC-3:** код persistence исправлен; полное покрытие класса требует m-3.
- **AC-4:** FAIL — M-3 нарушает синхронный edit-delta перенос anchors/lines.
- **AC-5:** FAIL — M-3 и M-4 затрагивают property/planning/ID/clock/replace и cut/move.
- **AC-6/AC-7:** не могут закрыть задачу при двух открытых major; этим ревью гейты не
  запускались и за пройденные не выдаются.
