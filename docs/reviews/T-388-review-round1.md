# T-388 — независимое ревью, круг 1

**Вердикт: FAIL.** Находки: **blocker 0 / major 5 / minor 2**.

Ревью статическое. Вход: S-066, ADR-0027, контракт T-388 и diff
`53d82340fd4b37f586fe56e3b71763630e4ca4c6..HEAD` (включая новые файлы и тесты).
Продуктовый код и тесты не менялись; коммит не делался. Ниже «проверено» означает
проверку по коду/diff, а не заявление о прогоне на устройстве.

## Major

### M-1. Результаты async parse применяются к уже сменившемуся буферу; occur также публикует point в координатах старого буфера

**Контракт:** T-388 AC-2/AC-4, S-066 FR-4/FR-11/FR-15, ADR-0027 §7 — parse
latest-wins по версии; stale parse отбрасывается, навигация работает с текущим
EditorBuffer.

**Доказательство:**

- `EditorViewModel.kt:604-619` кеширует parse по identity, но сам не отбрасывает
  завершившийся поздно parse.
- `orgMatchSparseTree` (`802-825`), `orgCycle` (`703-753`), `orgGlobalCycle`
  (`756-769`), `orgHideSubAll` (`780-792`) и `applyInitialFolding` (`639-651`)
  после suspend не проверяют, что `_state.value.buffer` всё ещё тот объект, для
  которого делался parse. Они передают старый `OrgDocument` в общие
  `folding`/`sparse` уже после появления нового buffer identity.
- Особенно вреден `jumpToLine` (`1340-1358`): после parse он вызывает
  `applyJump(loaded.buffer, line)` именно со СТАРЫМ buffer. `applyJump`
  (`1367-1380`) затем вычисляет и публикует selection по старому тексту, а
  `revealNavigationTarget` меняет общую проекцию по старому parse.

Это не закрыто отложенным refresh: при `orgMatchSparseTree` обе правки могут
произойти, пока sparse ещё неактивен, поэтому `scheduleOrgAnchorRefresh` на
`627-636` вообще не ставит новый parse. Более того, `sparse.onParsed` объединяет
старые `retainedLines` с новыми (`EditorFolding.kt:418-439`), а не удаляет их.

**Тест-репродьюсер 1 (JVM, `EditorViewModelSparseTest`, по образцу
`HeldDispatcher` из `EditorViewModelStructuralTest`):**

```kotlin
@Test fun sparseAnswerFromAnOlderBufferIsNotApplied() = runTest {
    val io = HeldDispatcher()
    val vm = loadedWithHeldIo(io) // исходный text полностью загружен и распарсен
    vm.mxInsertText(0, "one\n")   // buffer B, sparse ещё неактивен

    vm.orgMatchSparseTree("Beta")
    runCurrent()                  // parse B удерживается io
    vm.mxInsertText(0, "two\n")   // buffer C, refresh снова не запланирован
    io.release()                  // завершается parse именно B
    runCurrent()

    // В C: two(0), one(1), Alpha(2), body(3), Beta(4)…
    // Ожидаются Alpha+Beta текущего C, не строки по индексам B (1 и 3).
    assertEquals("two\none\n" + text, vm.buffer().editableText())
    assertEquals(
        listOf(SourceRange(8, 16), SourceRange(21, 29)),
        vm.projectionVisibleRanges(),
    )
    // Фактически retainedLines взяты из B (1 и 3): runs [4,8) и [16,21),
    // то есть видны "one\n" и "body\n" вместо Alpha/Beta.
}
```

Достаточно и более узкого oracle: видимый текст обязан содержать `* Alpha` и
`** Beta`, но не `one\n`/`body\n`; текущая реализация даёт обратное.

**Тест-репродьюсер 2 (JVM, occur/sparse):** активировать sparse, сделать buffer B,
запустить `jumpToLine(5)` с held parse, до `io.release()` сделать buffer C с
добавленной первой строкой. После `io.release(); runCurrent()` (без продвижения
debounce) ожидать selection на `lineStartOffset(C, 5)` и reveal по C. Фактически
`applyJump(B, 5)` публикует offset на один источник-разделитель меньше и раскрывает
строки B.

**Формы класса:**

- sparse query — **проверено**, репродьюсер 1;
- occur/jump — **проверено**, репродьюсер 2;
- `orgCycle`, global cycle, hide-suball и initial folding — **проверено по коду**,
  тот же отсутствующий post-suspend identity guard, отдельно не прогонялись;
- local `org-open-at-point` после `localTarget` — **не проверено**;
- `org-query` сюда НЕ относится: у него проверки identity есть и до, и после parse
  (`928-943`); cut/move также имеют post-parse guard (`1099`, `1143`).

### M-2. `org-copy-subtree` принимает stale parse и публикует чужой kill в kill ring/system clipboard

**Контракт:** T-388 AC-5, S-066 FR-13, ADR-0027 §5 — explicit Org copy использует
canonical range по свежему parse; stale parse отклоняется. Свежий canonical kill
публикуется в системный clipboard.

**Доказательство:** `subtreeTarget` suspend-ится на parse
(`EditorViewModel.kt:1067-1075`). Cut и move затем проверяют `isCurrent(buffer)`
(`1099`, `1143`), а `orgCopySubtree` (`1118-1125`) такой проверки не имеет и сразу
делает `killRing.push(...)`. Screen по результату `OK` дополнительно пишет head в
системный clipboard (`EditorScreen.kt:2550-2556`). Таким образом, после правки во
время parse команда вернёт `OK`, положит текст старой версии в ring и заменит им
системный clipboard.

Существующий `cutOnAStaleParseIsRefused` проверяет только cut; тест copy
(`EditorViewModelStructuralTest.kt:214-231`) гонки не создаёт.

**Тест-репродьюсер (можно почти дословно повторить stale-cut тест):**

```kotlin
@Test fun copyOnAStaleParseIsRefusedAndDoesNotPublish() = runTest {
    val io = HeldDispatcher()
    val (vm, _, ring) = loaded(ioDispatcher = io)
    assertTrue(vm.mxInsertText(lines[9], "!")) // B ещё никто не парсил
    var result: OrgSubtreeResult? = null
    val command = launch { result = vm.orgCopySubtree(lines[1]) }
    runCurrent()                               // copy ждёт parse B

    assertTrue(vm.mxInsertText(lines[9], "?")) // текущий уже C
    io.release(); advanceUntilIdle(); command.join()

    assertEquals(OrgSubtreeResult.STALE_PARSE, result)
    assertNull(ring.head())                    // фактически OK + Alpha из B
}
```

Instrumented-вариант должен дополнительно предустановить `STALE` в clipboard и
проверить, что после отказа он не заменён. Сейчас UI-ветка `publishKill = true`
делает замену, поскольку получает `OK`.

### M-3. Строкоизменяющие M-x правки без exact span оставляют fold/sparse anchors на старой версии до debounce

**Контракт:** T-388 AC-4/AC-5, S-066 FR-8/FR-15 — anchors синхронно следуют edit
deltas, ручные folds не перезаписываются dirty-parse; скрытые байты не должны
внезапно появляться из-за локальной Org-правки.

**Доказательство:** в `applyMxEdit` (`EditorViewModel.kt:2777-2791`) при изменении
`lineCount` и `editedEndLineExclusive == 0` получается `touched = null`, поэтому ни
`folding.onLineEdit`, ни `sparse.onLineEdit` не вызываются. При этом новый buffer и
`foldingVersion`-независимая rebase поля публикуются сразу.

Так вызываются:

- `mxSetProperty` — `1163-1170`;
- `mxSetPlanningAt` — `2101-2110`;
- `mxCreateId` — `2127-2150`;
- `mxClockIn`/`mxClockOut` — `2385-2419`;
- строкоизменяющий `applyReplacement` — `2646-2671`.

Например, добавление property drawer внутри folded Alpha увеличивает subtree, но
`subtreeEndLine` остаётся прежним. Сразу после команды hidden range заканчивается
в середине нового drawer, а остаток drawer, body и дети становятся видимыми до
следующего parse. Тест property проверяет buffer/undo, но не fold projection.

**Тест-репродьюсер (JVM, `EditorViewModelStructuralTest` или FoldingRevealTest):**

```kotlin
@Test fun propertyInsideFoldDoesNotExposeItsBodyBeforeTheParse() = runTest {
    val (vm, _, _) = loaded()
    vm.orgCycle(lines[0]); advanceUntilIdle()  // folded Alpha
    fun visibleText() = vm.projectionVisibleRanges().joinToString("") { r ->
        vm.buffer().editableTextView().subSequence(r.start, r.endExclusive).toString()
    }
    val before = visibleText()                 // Alpha headline + всё после Alpha

    assertEquals(MxSetPropertyResult.OK,
        vm.mxSetProperty(lines[0], "Effort", "2:00"))
    runCurrent()                               // НЕ advanceTimeBy(300)

    assertEquals(before, visibleText())
    // Фактически появляются часть drawer + body alpha + Beta/body beta.
}
```

**Формы класса:** property — **проверено репродьюсером**; planning, ID и clocking —
**проверено по call sites**, отдельные прогоны не выполнялись; replace — **не
проверено**. `mxInsertText`, обычный `replaceRange` и projection typing передают
span и в этот дефектный подкласс не входят. Пакетный occur-edit с несколькими
spans здесь отдельно не оценивался.

### M-4. Cut/move в активном sparse массово раскрывают surviving lines, а не только целевой headline

**Контракт:** T-388 AC-2/AC-5, ADR-0027 §5 — после delete point идёт на ближайший
surviving headline, после move reveal получает moved target; targeted reveal не
открывает другие диапазоны.

**Доказательство:** cut передаёт старый `target.headline.endLine`
(`EditorViewModel.kt:1105`), move — старый конец union двух subtree (`1146-1150`).
Для folding это старый диапазон, но тот же аргумент попадает в
`EditorSparseController.onLineEdit`. Его `touched` (`EditorFolding.kt:463-465`)
безусловно добавляется в `retainedLines`. После удаления это индексы выживших строк,
занявших старые позиции; при move с неизменным line count это вообще все строки обеих
subtree. Поздний `sparse.onParsed` эти ложные retained lines не удаляет.

**Тест-репродьюсер 1 (cut; JVM на существующем fixture `EditorViewModelStructuralTest`):**

```kotlin
vm.orgMatchSparseTree("Beta"); advanceUntilIdle() // retained {Alpha 0, Beta 2}
assertEquals(OrgSubtreeResult.OK, vm.orgCutSubtree(lines[4])) // Gamma, старые 4..8
advanceUntilIdle()

// Новый текст = alphaBlock + epsilonBlock. Ждём только matches + headline Epsilon:
assertEquals(
    listOf(SourceRange(0, 8), SourceRange(19, 27), SourceRange(37, 47)),
    vm.projectionVisibleRanges(),
)
// Фактически touched={4,5} становятся текущими Epsilon+body epsilon:
// последний run = SourceRange(37, 86), body epsilon раскрыто.
```

**Тест-репродьюсер 2 (move):** на том же sparse вызвать
`orgMoveSubtree(lines[4], up = false)`. Ожидать matches + только moved Gamma
headline на новой строке 6; `Epsilon` и тела обеих subtree должны остаться скрытыми.
Фактически `touched=4..9` раскрывает все строки Gamma и Epsilon. Оба теста также
должны проверить source/undo, чтобы отличить visibility-дефект от правки текста.

### M-5. `org-open-at-point` теряет `::*Heading` у ссылки на ДРУГОЙ файл

**Контракт:** T-388 AC-5, S-066 FR-1/FR-6 — org-open-at-point и навигационный target
работают от point; стандартная file+heading ссылка должна вести к заголовку, а не к
началу файла.

**Доказательство:** `ResolvedLink.File` содержит и `line`, и `heading`: это видно по
ветке того же файла `EditorViewModel.kt:1024-1030`. Но для другого пути ветка
`1021-1023` возвращает только `OrgOpenTarget.File(resolved.path, resolved.line)`.
`heading` отбрасывается; `OrgOpenTarget.File` (`EditorOrgLink.kt:18-19`) вообще не
может его перенести. `AppRoot` затем открывает `Screen.Editor(filePath, startLine)`
с `startLine == null`, то есть начало файла.

Тесты покрывают same-file heading (`fileLinksOfThisBufferAreLocalJumps`) и other-file
numeric line, но комбинация other-file + heading пропущена.

**Тест-репродьюсер (JVM, `EditorViewModelOpenAtPointTest`):** дать repository два
файла: текущий `links.org` с `[[file:notes/other.org::*Beta]]` и
`notes/other.org`, где Beta находится на 0-based line 3. Для point внутри ссылки:

```kotlin
assertEquals(
    OrgOpenTarget.File("notes/other.org", 3),
    vm.resolveOpenAtPoint(pointInOtherFileHeadingLink),
)
// Фактически OrgOpenTarget.File("notes/other.org", null) → открывается верх файла.
```

UI-вариант должен проверить не только callback, но итоговый point/reveal в Editor
назначения.

## Minor

### m-1. Sparse reveal включает строку на EXCLUSIVE конце selection

**Контракт:** T-388 AC-2, ADR-0027 §5/§6 — reveal ровно того canonical range,
который встретила неоднозначная правка; `[start,end)` не включает байт/строку на
`end`.

**Доказательство:** `projectionReveal` нормализует `[from,to)`
(`EditorViewModel.kt:1840-1843`), но вызывает
`sparse.revealLines(lineOfOffset(from), lineOfOffset(to))`. Если `to` — начало
строки, последняя включённая в selection строка заканчивается на `to - 1`, а код
раскрывает ещё и новую строку на `to`. Folding рядом использует корректное
полуоткрытое сравнение (`EditorFolding.kt:291-295`). Существующий sparse range test
заканчивает selection в середине строки и границу не ловит.

**Тест-репродьюсер (JVM, `EditorViewModelFoldingRevealTest`):** после sparse
`Beta` вызвать `projectionReveal` для `ProjectionSelection(lines[2], lines[4])`.
Selection покрывает Beta headline и body beta, но НЕ Gamma на `lines[4]`.

```kotlin
assertEquals(
    listOf(SourceRange(0, 8), SourceRange(19, 37)),
    vm.projectionReveal(vm.projectionVisibleRanges(), ProjectionSelection(lines[2], lines[4])),
)
// Фактически раскрывается и Gamma headline: последний run продолжается до 45.
```

Повторить с reversed selection `(lines[4], lines[2])`: min/max ведут к тому же
дефекту. Collapsed point и конец внутри строки — **проверено**, ошибки в них нет;
forward/reversed exclusive line boundary — **проверено по коду**, репродьюсер выше.

### m-2. Folding persistence не сериализует save: поздний старый save перезаписывает новое состояние

**Контракт:** T-388 AC-3, S-066 FR-8 — восстанавливается последняя ручная folding
конфигурация.

**Доказательство:** каждый `persistFolding` запускает независимую coroutine
(`EditorViewModel.kt:654-659`), без sequence/token. `FileEditorFoldingStore.save`
(`EditorFoldingStore.kt:46-57`) дополнительно выполняет read-modify-write всего файла
без mutex. Поэтому два toggle могут завершиться не в порядке вызовов; записи разных
buffer VM также могут потерять друг друга при одновременном read-modify-write.

**Детерминированный JVM-репродьюсер:** fake `EditorFoldingStore` задерживает первый
save (collapsed) на `CompletableDeferred`, а второй (expanded) завершает сразу.
Выполнить collapse → expand → отпустить первый save. Ожидание: последняя
завершившаяся/восстановленная запись expanded. Фактически после release последней
завершается collapsed, и следующий clean load применит устаревший fold.
Cross-file lost update двух одновременных `save` — **проверено по коду**, отдельный
прогон не выполнялся.

## Что проверено без дополнительных находок

- **org-query clean/identity/stale:** dirty отклоняется до вызова engine; successful
  response проверяет buffer identity/clean дважды, включая повторную проверку после
  off-main parse (`EditorViewModel.kt:835-854`, `928-943`). Items сверяются с живым
  parse по startLine/level/title (`973-987`), mutation sparse начинается только после
  всех guard'ов. Error/Unavailable/timeout ветки проекцию не применяют; empty и
  truncated передаются в dialog state. Новые JVM-тесты действительно покрывают dirty,
  late answer, несовпавший title, failure, empty/truncated.
- **Cut/move fresh parse:** в отличие от copy, post-parse identity guard есть; edit
  идёт через один `replaceRanges`/`applyMxEdit`, без save. Clipboard публикуется
  screen только после `OK`.
- **Счастливые пути folding/sparse/occur:** headline leaf/EOF, decoration вне field,
  composing→MC-exit→visibility, canonical M-w через fold joint, ordinary delete
  reveal+reject и базовые fold/sparse occur reveal имеют прямые тесты в новом diff.
- **AC-6 registry:** новые structural ids и Tab/Shift+Tab/C-x n/C-c C-o wiring
  присутствуют; `editor_mx_not_ready` в изменённом editor-коде не найден.
- **AC-7 (только статическая комплектность):** пять обязательных новых instrumented
  классов и flows 112/113 есть; `@Ignore`/SKIP в новых guard-классах не найдено.
  Это не заменяет фактические XML/log гейта и не смягчает FAIL выше.

## Итог по AC

| AC | Статический результат |
|---|---|
| AC-1 | Базовые пути покрыты, но latest-wins дефект M-1 затрагивает cycle. |
| AC-2 | **FAIL:** M-1, M-4, m-1 нарушают stale/targeted reveal. |
| AC-3 | **FAIL:** m-2; stale initial folding также входит в класс M-1. |
| AC-4 | **FAIL:** M-1 и M-3 нарушают latest-wins/edit-delta контракт. |
| AC-5 | **FAIL:** M-2, M-3, M-4, M-5. |
| AC-6 | org-query guards проверены; общий AC не закрыт из-за stale/occur/structural дефектов. |
| AC-7 | Не может быть PASS с открытыми major; прогоны этим ревью не воспроизводились. |
