# T-388 — независимое ревью, круг 4

**Вердикт: FAIL.** Находки: **blocker 1 / major 3 / minor 2**.

Ревью статическое. Вход: S-066, ADR-0027, S-046, контракт T-388, отчёты кругов
1–3 и полный diff `53d82340fd4b37f586fe56e3b71763630e4ca4c6..HEAD`, включая
новые файлы и тесты. HANDOFF/lessons и объяснения автора как доказательства не
использовались. Код и тесты не менялись, коммита нет; прогонов этим ревью не было.
«Проверено» ниже означает трассировку кода и точный репродьюсер, а не выполненный
прогон.

## Статус прежних находок

| Находка | Результат круга 4 |
|---|---|
| **M-1, post-suspend identity** | **Прежние формы закрыты.** Identity guard есть в debounce/initial (`EditorViewModel.kt:634-675`), cycle/global/hide (`734-825`), sparse (`836-842`), local link (`1114-1117`) и occur (`1439-1454`). Held-parse тесты сохранены в `EditorViewModelStructuralTest.kt:427-562`. Новые незакрытые async-формы other-file/ID — **M-12** ниже. |
| **M-2, stale copy** | **Закрыта.** `orgCopySubtree` проверяет identity до ring (`EditorViewModel.kt:1207-1216`); clipboard публикуется только после `OK` (`EditorScreen.kt:2550-2563`). JVM ring и instrumented `STALE`-clipboard тесты присутствуют. |
| **M-3, OLD/NEW line spans** | **Прежние формы закрыты.** `MxLineTouch(current,previous)` и exact-span путь разделяют координаты (`EditorViewModel.kt:2889-2930`, `2968-3025`). Property над folded child и над sparse match проверены до/после parse (`EditorViewModelStructuralTest.kt:607-657`); planning/ID/clock/replace идут теми же call paths. |
| **M-4, explicit cut/move в sparse** | **Закрыта для исходного класса.** `onSubtreeCut` удаляет removed identities, `onSubtreeMove` переносит обе sibling-группы (`EditorFolding.kt:492-526`); matched parent и прежний targeted reveal имеют тесты. Дефект байтового move на EOF — новый **M-10**, не sparse-mask регрессия. |
| **M-5, other-file heading** | **Happy path закрыт:** read-only load+parse возвращает path+line (`EditorViewModel.kt:1095-1110`), found/missing покрыты `EditorViewModelOpenAtPointTest.kt:141-150`. Post-suspend identity этой новой формы не закрыт — **M-12**. |
| **m-1, exclusive line end** | **Закрыта.** Для non-empty selection используется `to - 1` после нормализации направления (`EditorViewModel.kt:1940-1949`); forward/reversed тест сохранён. |
| **m-2, persistence ordering/lost update** | **Закрыта.** Per-VM `previous?.join()` (`EditorViewModel.kt:683-690`) и process-wide Mutex (`EditorFoldingStore.kt:42-67`) остаются; оба release order покрыты `EditorFoldingStoreTest.kt:55-91`. |
| **m-3, неполные репродьюсеры** | **Перечисленные в круге 2 формы закрыты тестами:** held-parse guards, stale system clipboard и cross-instance store присутствуют. |
| **M-6, deletion masks** | **Закрыта.** `EditorSparseController.onLineEdit` сначала выбрасывает OLD `removed`, затем сдвигает survivors и лишь после этого добавляет NEW touched (`EditorFolding.kt:452-490`). Основной reveal→delete тест проверяет и immediate, и post-parse projection (`EditorViewModelStructuralTest.kt:565-581`). `replaceRange`/yank/query-replace идут через тот же exact-span path; negative-delta property/planning/clock используют OLD span из diff. Explicit cut/move имеют отдельный remap и не затронуты. |
| **M-7, point после последнего visible run** | **Закрыта.** `candidate >= last` больше не возвращает `last` напрямую: общий gap-код отступает за trailing LF (`EditorViewModel.kt:570-593`). Native sparse, engine query, global/hide используют этот же `keepPointVisible`; real-field far-hidden-point/Tab тест — `EditorSparseProjectionTest.kt:103-115`. |
| **M-8, KEEP_THEIRS reset** | **Закрыта для fold/sparse.** External reload отменяет refresh, очищает identity cache, folding, sparse и notice, публикует новый buffer и заново запускает initial folding (`EditorViewModel.kt:4910-4941`). Тест одновременно содержит старые fold+sparse (`EditorViewModelTest.kt:300-335`). |
| **M-9, persisted title v2** | **Закрыта.** v2 пишет `(startLine level "title")` с escaping (`FoldingStatePersistence.kt:58-79`), читает v1/v2 (`170-206`); `applyLoaded` отбрасывает persisted key без title и сверяет title через reconcile (`EditorFolding.kt:744-760`). Same-title, renamed, missing-title/legacy и round-trip тесты присутствуют. Quote/backslash проходят через тот же уже проверенный escaping helper, что и пути. |

## Blocker

### B-1. Ordinary Tab напрямую заменяет canonical selection через fold/sparse joint, минуя reveal+reject и удаляя скрытые байты

**Контракт:** S-066 FR-12, ADR-0027 §5 — non-empty replace обязан принадлежать
одному visible source-run; replace через runs сначала делает reveal+reject до любой
source mutation. T-388 AC-1 сохраняет ordinary-editor Tab, но не создаёт исключение
из hidden-edit guard.

**Доказательство:** `insertOrdinaryTab` берёт canonical `field.absoluteSelection`,
строит `RangeEdit(min,max,"\t")` и вызывает `field.editSource`
(`EditorScreen.kt:2424-2433`). `editSource` напрямую вызывает
`host.applySourceEdit(edit)` (`StateVisibleProjectionAdapter.kt:544-548`), а
`EditorViewModel.onProjectionEdit` лишь проверяет границы source offsets и сразу
делает `replaceRanges` (`EditorViewModel.kt:1816-1841`). Ни один из этих путей не
проверяет containing run и не вызывает reveal. Это обход компилятора
`ProjectedEditSession`, через который обычный IME/keyboard replace получает guard.

**Тест-репродьюсер (real field, `EditorFoldingProjectionTest`):**

```kotlin
@Test
fun ordinaryTabAcrossAFoldJointRevealsAndRejectsWithoutDeletingHiddenBytes() {
    val source = "* Alpha\nbody alpha\n* Beta\nplain\n"
    setRouteContent(source)
    emacsFocusAndHome()
    pressKey(android.view.KeyEvent.KEYCODE_TAB)
    waitText("* Alpha\n* Beta\nplain\n")

    // Visible [2,18) = canonical [2,29): оно пересекает скрытый body alpha.
    // Point находится в plain, поэтому Tab идёт ordinary-input веткой.
    composeRule.runOnUiThread { inputConnection().setSelection(2, 18) }
    composeRule.waitForIdle()
    assertEquals(TextRange(2, 18), editorSelection())
    pressKey(android.view.KeyEvent.KEYCODE_TAB)

    // Guard обязан раскрыть затронутый fold и отклонить первую команду.
    assertEquals(source, editorText())
    assertFlags(cleanFlags)
    // Фактически editSource выполняет canonical replace [2,29): скрытый
    // "body alpha\n" удалён, поле становится "* \tin\n", buffer dirty.
}
```

**Формы класса:** hardware Tab и IME commit `\t` — **проверено по общему
dispatcher** (`EditorScreen.kt:3586-3589`), обе приходят в эту функцию; collapsed
caret и selection внутри одного run — **проверено, этой формой не затронуты**;
MC-ветка использует другой write-path и рассмотрена отдельно в **M-11**. Table Tab
и planning-date `editSource` в этот репродьюсер не входят.

## Major

### M-10. Move последнего sibling без final newline склеивает две subtree и меняет структуру файла

**Контракт:** T-388 AC-5, S-066 FR-9/FR-13, ADR-0027 §1/§5 — move использует
canonical subtree ranges и один edit; final/no-final newline и bytes вне изменённого
range сохраняются. Команда не должна превращать два заголовка в один.

**Доказательство:** `EditorOrgSubtree.swapEdit` формирует замену как
`text(secondRange) + text(firstRange)` (`EditorOrgSubtree.kt:70-80`). Если второй
блок был последним в файле без final newline, его текст не заканчивается `\n`;
между ним и первым блоком не добавляется separator. Одновременно первый блок всё
ещё имеет свой старый trailing newline, поэтому результат не только склеен, но и
получает final newline, которого не было.

**Тест-репродьюсер (JVM, `EditorViewModelStructuralTest`; существующий `loaded`
принимает произвольный source):**

```kotlin
@Test
fun moveLastSiblingUpWithoutFinalNewlineKeepsTwoHeadlinesAndNoFinalNewline() = runTest {
    val (viewModel, save, _) = loaded("* A\n* B")

    assertEquals(OrgSubtreeResult.OK, viewModel.orgMoveSubtree(point = 4, up = true))
    advanceUntilIdle()

    assertEquals("* B\n* A", viewModel.text())
    assertTrue(viewModel.undo())
    assertEquals("* A\n* B", viewModel.text())
    assertEquals(0, save.saves)
    // Фактически swapEdit.replacement == "* B* A\n": headline'ы склеены,
    // а исходный no-final-newline заменён на final newline.
}
```

**Формы класса:** move-last-up и move-previous-down в последний sibling — **проверено
по одной и той же swap-формуле**, направление меняет только выбор `moved/sibling`;
final-newline fixture и move не на EOF — **проверено, этим дефектом не затронуты**;
copy/cut не конкатенируют два блока и не затронуты. CRLF/no-final-newline имеет тот
же пробел в LF-представлении и требует отдельного byte-exact assert после исправления.

### M-11. После установленного fold/sparse MC снова создаёт скрытые цели и fan-out пишет в них до mutation guard

**Контракт:** S-066 FR-14, ADR-0027 §4/§5, T-388 AC-2/AC-6 — скрытые активные
MC-цели не создаются; late/hidden MC edit отклоняется до mutation; fan-out идёт через
общий batch **и hidden/stale guard**. Выход из MC перед самой сменой visibility не
закрывает команды, выполненные ПОСЛЕ того, как sparse/fold уже активен.

**Доказательство:**

- `mcBounds` ограничивает поиск только narrowing, не visible runs
  (`EditorViewModel.kt:3781-3788`).
- `mcMarkAll` сканирует весь этот canonical диапазон и передаёт результат в
  `mcApplyMarkOutcome` без фильтрации по projection (`3934-3943`, `3860-3870`).
- `mcInsert`/yank/delete/IME готовят canonical edits для всех cursors, а общий
  `applyMcEdit` сразу делает `history.record` + `publishEdited`; hidden guard там
  отсутствует (`4132-4149`, `4377-4392`, `4400-4416`).
- Экран после sparse по-прежнему разрешает marking-команды
  (`EditorScreen.kt:2380-2407`). Невидимый fake cursor лишь не рисуется; это не
  мешает его правке.

**Тест-репродьюсер (JVM, `EditorViewModelSparseTest`):**

```kotlin
@Test
fun sparseCannotCreateHiddenMcTargetsOrFanOutIntoThem() = runTest {
    val source = "* Alpha\nAlpha\n* Beta\nAlpha\n"
    val viewModel = loaded(source)
    viewModel.orgMatchSparseTree("Alpha")
    advanceUntilIdle()
    assertEquals(listOf(SourceRange(0, 8)), viewModel.projectionVisibleRanges())

    // Видимый master выделяет только Alpha в headline; остальные два Alpha скрыты.
    viewModel.setMark(2)
    viewModel.movePointTo(2, 7, "hardware", "test-setup")
    assertTrue(viewModel.mcMarkAll(7))

    // После удаления hidden matches других cursors нет, MC не должен включиться.
    assertFalse(viewModel.mcState.value.active)
    assertFalse(viewModel.mcInsert("X"))
    assertEquals(source, viewModel.buffer().editableText().toString())
    // Фактически fake points=13,26 находятся в скрытых строках, MC активен,
    // а mcInsert даёт "* X\nX\n* Beta\nX\n" — обе hidden правки применены.
}
```

**Формы класса:** mark-all — **проверено репродьюсером**; mark-next/previous-like-this,
mark-next/previous-lines и edit-lines — **проверено по коду**, используют те же
narrowing-only bounds и не фильтруют outcome, отдельно не прогонялись; MC motion после
входа также не имеет visibility guard — **проверено по коду, не прогонялось**. Записи
insert/yank/delete/IME/fallback — **проверено по общему `applyMcEdit`**, отдельные
прогоны не выполнялись. Порядок composing→MC-exit→visibility в самих fold/sparse
командах исправен, но этот класс возникает в обратном порядке «visibility → MC».

### M-12. `org-open-at-point` не отбрасывает поздние other-file heading и ID ответы после смены buffer identity

**Контракт:** S-066 FR-4/FR-6/FR-11 и T-388 AC-2/AC-5 — навигация работает от текущего
point/buffer; поздний результат не должен выполнять переход, вычисленный из текста,
который пользователь уже изменил. Именно поэтому local heading получил identity guard
при закрытии M-1.

**Доказательство:** `resolveOpenAtPoint` фиксирует `buffer`
(`EditorViewModel.kt:1039-1047`). Local heading после parse проверяет `isCurrent`
(`1114-1117`), но `otherFileHeadingTarget` выполняет два suspend-этапа (load и parse)
и возвращает `OrgOpenTarget.File` без проверки исходного buffer (`1095-1110`). Ветка
`ResolvedLink.Id` также ждёт `idLinkRepository.resolve` и сразу возвращает Local/File
(`1075-1080`). Screen выполняет полученный переход без дополнительного token/identity
(`EditorScreen.kt:2582-2599`).

**Тест-репродьюсер (JVM, `EditorViewModelOpenAtPointTest`):** другому файлу в fake
repository добавить `CompletableDeferred` gate в `load("notes/other.org")`.

```kotlin
@Test
fun otherFileHeadingAnswerFromAnOlderBufferDoesNotNavigate() = runTest {
    val gate = CompletableDeferred<Unit>()
    val viewModel = loadedWithOtherFileGate(
        other = "* Root\nroot body\n** Beta\n",
        gate = gate,
    )
    var answer: OrgOpenTarget? = null
    val command = launch {
        answer = viewModel.resolveOpenAtPoint(inLink("[[file:notes/other.org::*Beta]]"))
    }
    runCurrent() // ответ other.org удерживается gate

    val end = viewModel.buffer().editableText().length
    assertTrue(viewModel.mxInsertText(end, "new edit\n")) // B → C
    gate.complete(Unit)
    advanceUntilIdle(); command.join()

    // Тот же fail-closed ответ, что у localTarget после identity guard.
    assertEquals(OrgOpenTarget.HeadingNotFound, answer)
    // Фактически File("notes/other.org", 2); screen вызовет onOpenFileLink.
}
```

Повторить с gated `IdLinkRepository.resolve`: после B→C ожидается `IdNotFound`, а
фактически возвращается прежний Local/File. **Other-file heading — проверено
репродьюсером; ID — проверено по той же отсутствующей post-suspend проверке, отдельно
не прогонялось.** Same-file heading защищён; numeric same/other-file и external links
не делают suspend и этой формой не затронуты.

## Minor

### m-4. Newline в середине folded headline не раскрывает узел синхронно: insertion с пустым OLD span сдвигает fold на строку тела

**Контракт:** S-066 FR-15 и T-388 AC-4 — затронутый/неоднозначный узел раскрывается,
anchors корректируются по edit delta до parse. Допустимый перенос целых строк в начале
headline не отменяет reveal при разбиении самой строки.

**Доказательство:** для `RangeEdit(4,4,"\n")` внутри folded headline exact-span helper
возвращает OLD span `[line,line)` и NEW span `[line,line+1)`
(`EditorViewModel.kt:2968-3025`). В `EditorFolding.applyEdit` условие
`line >= oldEnd` истинно уже для `line == oldEnd`; поэтому headline на `editedLine`
сдвигается вниз вместо reveal (`EditorFolding.kt:140-166`). Существующий тест
`aStructuralEditOnAFoldedHeadlineLineRevealsIt` передаёт NEW end=2 и не воспроизводит
фактический one-newline span (`EditorFoldingTest.kt:483-494`). Debounce позднее
раскроет drifted key, но до parse projection и decoration описывают не ту строку.

**Тест-репродьюсер (JVM, через production VM; `runCurrent`, без продвижения 300 ms):**

```kotlin
val (vm, _, _) = loaded("* Alpha\nbody\n* Beta\n")
vm.orgCycle(0); advanceUntilIdle()
assertTrue(vm.onProjectionEdit(EditorBuffer.RangeEdit(4, 4, "\n")))
runCurrent()
val current = vm.text() // "* Al\npha\nbody\n* Beta\n"
assertEquals(listOf(SourceRange(0, current.length)), vm.projectionVisibleRanges())
// Фактически collapsed key стал (1,1), а body остаётся скрытым до debounce-parse.
```

Newline в середине/несколько newline — **проверено по общему exact-span пути**;
newline ровно в начале строки имеет `insertedAtLineStart=true` и является отдельным
намеренным переносом узла, а не этой формой; in-line правка без newline не затронута.

### m-5. Новый editor folding store не сохраняет политику записи S-046: ни debounce, ни GC, ни атомарной замены

**Контракт:** S-046 FR-2/FR-6 и NFR-2 — coalescing ~1 с, удаление записей исчезнувших
из mirror файлов при следующей записи и temp+rename. T-388 меняет владельца на Editor,
но не отменяет эти требования.

**Доказательство:** каждый `persistFolding` сразу запускает сохранение, delay/debounce
отсутствует (`EditorViewModel.kt:683-690`). `FileEditorFoldingStore.save` делает
read-modify-write всех записей без mirror/index GC и завершает обычным
`file.writeText(...)` (`EditorFoldingStore.kt:50-64`), без temp+rename. Последнее при
kill/failure посреди записи может заменить последний валидный snapshot усечённым файлом.

**Тест-репродьюсеры:**

1. **Debounce (Robolectric/JVM, существующий `RecordingStore`):** выполнить один
   `orgCycle`, затем `runCurrent()` без продвижения времени. По FR-2 `saved` ещё пуст;
   после 999 ms пусто, после ~1 с ровно один snapshot. Фактически snapshot появляется
   уже на `runCurrent()`. Три toggle внутри окна должны дать один снимок, а не три.
2. **GC (`EditorFoldingStoreTest`):** записать `gone.org`, удалить его из mirror fixture,
   затем сохранить живой `live.org`; `load("gone.org")` обязан быть `null`, а raw `.el`
   не должен содержать путь. Фактически запись сохраняется бессрочно — store вообще не
   получает index/scan.
3. **Атомарность (fault-injection filesystem/writer):** seed валидный snapshot, выдать
   IOException после части нового payload; после неуспешного `save` bytes обязаны быть
   старым валидным snapshot. Прямой `writeText` этот oracle не обеспечивает; для
   детерминированного теста writer допускается вынести за узкий injected seam.

Debounce — **проверено точным timing oracle**; GC — **проверено call path/отсутствие
входа index**; atomic failure — **проверено по прямому write, не прогонялось**. Это
потеря/рост только view-state, не содержимого `.org`, поэтому severity minor.

## Итог

Исправления M-6…M-9 закрывают свои исходные репродьюсеры, а прежние классы кругов 1–2
не регрессировали. Задачу это не разблокирует: B-1 допускает скрытое удаление source,
M-10 портит structural move на EOF, M-11 разрешает скрытый MC fan-out, а M-12 оставляет
две async-навигационные формы без identity guard. **PASS невозможен до закрытия этих
классов и их reproducer-тестов.** Гейты этим ревью не запускались и как пройденные не
учитывались.
