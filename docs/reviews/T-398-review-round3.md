# R-REVIEW-IND — T-398, круг 3

- **Вердикт: FAIL.**
- **Blocker: 0; major: 2; minor: 0.**
- Основание: M-1/M-2/M-3 круга 2 закрыты всеми перечисленными формами
  (проверено по коду и добавленным тестам), но в дельте найдены две новые
  формы класса C-1: (1) общий ordinary guard принимает край edit-окна за
  «скрытые байты» и необратимо отбрасывает пересекающие край окна
  регионы/матчи, работавшие на базе ветки; (2) ordinary-путь `mxInsertText`
  (M-x `org-time-stamp`) остался без guard и пишет в скрытые байты.
- Проверены только разрешённые входы: контракт T-398, разделы FR-4/FR-10/
  FR-12/FR-13/FR-14 спеки S-066, §1/§4/§5/§6 ADR-0027, отчёт круга 2,
  `git diff c8fa0f33` (включая индексный `EditorProjectionScrollTest.kt`)
  и код репозитория вокруг дифа. HANDOFF, STATE, lessons, отчёт круга 1 и
  history не открывались. Production/tests не изменялись.
- Точечные JVM-перепроверки в этом ревью **не выполнялись**: оба запуска
  `./gradlew :app:testDebugUnitTest --tests …` отклонены окружением
  (permission denied, одиночная и составная команды). Заключение по коду
  опирается на чтение дифа и текущего дерева; полные гейты приняты как
  заявленные факты для ЭТОГО дерева (см. AC-4).

## Major

### M-1 (новая форма C-1). Ordinary guard принимает край edit-окна за скрытые байты: пересекающие край окна операции отвергаются навсегда

`rejectHiddenReplace` (`EditorViewModel.kt:1858-1863`) проверяет диапазон
по `projectionVisibleRanges()` (`EditorViewModel.kt:1951-1986`) — то есть по
runs, **клипнутым к текущему edit-окну** (`currentEditWindow`). Но входы
guard'а живут в координатах всего сужения: корпус query-replace — вся
суженная slice/весь текст (`replaceCorpus`, `EditorViewModel.kt:2771-2785`),
а регион yank — canonical `[mark, point]` источника. Байты за пределами
окна не скрыты fold/sparse — они видимы в документе; MC-guard сознательно
не считает окно барьером (`mcOrgVisibility`, `EditorViewModel.kt:3873-3896`,
комментарий «The edit window is not an MC barrier»).

Следствие — две формы регресса против базы `c8fa0f33` (на базе guard'а не
было вовсе, обе операции работали):

**Форма A — `!` (replaceAll) останавливается на первом матче за окном.**
Цикл `replaceAll` (`EditorViewModel.kt:2714-2731`) не прыгает окно к матчу
(прыжок делает только `advanceReplaceSession`, которого в цикле нет);
`applyReplacement` (`EditorViewModel.kt:2846`) при матче вне окна получает
reject → `rejected = true` → break, сессия не завершена. FR-R1.3 («Все» —
заменяет текущий и каждый оставшийся матч без дальнейших подтверждений)
на windowed-файле больше не выполняется: каждая window-граница требует
нового нажатия `!`.

**Форма B — `C-y` поверх canonical региона, пересекающего край окна,
отвергается без возможности повтора.** Mark переживает прокрутку
(движение point не снимает mark — `publishPoint`,
`EditorViewModel.kt:3513-3519`); после скролла на несколько окон регион
`[mark, point]` не принадлежит одному window-клипнутому run → reveal+reject.
Reveal (`projectionReveal`, `EditorViewModel.kt:1997-2031`) делает только
`ensureVisible(point line)` — центр viewport'а ~40 строк вокруг **point**,
окно ≤ `targetLines`; регион шире окна никогда не станет «внутри одного
run», и каждая повторная команда отвергается так же. Нарушена половина
контракта C-1 «повторная команда на видимом регионе работает штатно»
(задача, C-1) и ADR-0027 §5 «Explicit retry редактирует уже видимый текст».
До дельты `C-y` заменял весь canonical регион (S-059 FR-5).

Детерминированные репродьюсеры (JVM, в ревью не добавлялись — tests менять
запрещено). Форма A, для `EditorViewModelWindowScrollTest`:

```kotlin
@Test
fun replaceAllStopsAtTheFirstMatchOutsideTheCurrentWindow() = runTest {
    val source = buildString {
        append("needle\n")                                  // матч 1 — окно открывается на нём
        repeat(4_000) { append("filler $it ${"x".repeat(24)}\n") } // ~145 KiB, без матча
        append("needle\n")                                  // матч 2 — далеко за первым окном
        repeat(500) { append("tail $it ${"x".repeat(24)}\n") } // итого >150 KiB → windowed
    }
    val viewModel = loadedWindowed(source)
    assertEquals(ReplaceStartResult.Started,
        viewModel.startQueryReplace("needle", "Q", false, 0))

    viewModel.replaceAll()

    // FR-R1.3: один `!` обязан заменить ОБА матча и завершить сессию.
    // Текущее дерево: второй "needle" не тронут (см. ниже assertion
    // падает — матч за окном получил reveal+reject вместо замены).
    assertFalse(
        "the out-of-window match must be replaced by one `!`",
        viewModel.buffer().editableText().contains("\nneedle\n"),
    )
    assertNull("…and the session must be finished", viewModel.replaceState.value)
}
```

Форма B, туда же:

```kotlin
@Test
fun yankOverARegionCrossingTheWindowEdgeIsRejectedForever() = runTest {
    // loadedWindowed понадобит параметр killRing (как loaded в
    // EditorViewModelSparseTest): на базе c8fa0f33 регион заменяется
    // головой ring, без неё yank null и там.
    val ring = KillRing().apply { push("Y") }
    val viewModel = loadedWindowed(largeText(), killRing = ring)
    val buffer = viewModel.buffer()
    viewModel.setMark(offsetOfLine(buffer, 10))          // ОДИН C-SPC: mark в первом окне
    // Чистый скролл несколькими окнами — mark живёт (publishPoint его не
    // снимает; повторный setMark снял бы, его в сценарии нет):
    viewModel.onWindowScrolledToLine(6_000)
    advanceUntilIdle()
    val point = offsetOfLine(buffer, 6_000)
    viewModel.movePointTo(point, point, "hardware", "test")

    // Контракт S-059 FR-5 / ADR-0027 §5: C-y поверх активного региона
    // заменяет его (на базе c8fa0f33 — так и было). Текущее дерево: вызов
    // возвращает null — assertion ниже ПАДАЕТ; повторные вызовы тоже null
    // (проверено кодом): reveal перецентрирует окно только на point, и
    // регион [10, point] никогда не помещается в один клипнутый к окну run.
    val inserted = viewModel.yank(point)
    assertNotNull("C-y over the active region must replace it", inserted)
}
```

Класс-форма: одно преобразование — «ordinary write через диапазон,
клипнутый к окну» — проявляется у всех ordinary-входов с не-оконными
координатами. Формы, которые я вижу в дельте:
- `!` (replaceAll) — матч за окном: **проверено (M-1, форма A)**;
- `C-y` регион mark↔point через край окна: **проверено (M-1, форма B)**;
- `y` (confirmReplace) с матчем, уехавшим за окно между прыжком и
  подтверждением (правка/undo сдвинули матч): та же пара
  guard/reveal — **проверено кодом** (транзиент, повтор после прыжка
  работает);
- `M-y` (yankPop) с `lastYank`, частично оказавшимся за краем нового
  окна после скролла: тот же guard (`EditorViewModel.kt:3659`) —
  **проверено кодом**, форма та же, что B (upstream-fix закрывает разом);
- collapsed-точка вне окна (та же формула для пустого диапазона) —
  **проверено кодом** (recenter на point делает повтор рабочим, если
  точка не дальше окна).

Рекомендация по закрытию: guard должен различать «скрыто fold/sparse» и
«вне edit-окна» — либо проверять принадлежность одному run по
**не-оконной** видимости (как `mcOrgVisibility`), с reveal только для
первого; либо reveal обязан довести окно/видимость до состояния, в котором
повторная команда проходит (для региона — покрыть оба endpoint'а), а циклу
`!` — продолжать после reveal, а не break.

### M-2 (новая форма C-1). `mxInsertText` — ordinary-путь записи без guard: collapsed-вставка строго внутри скрытых байтов мутирует source/dirty/undo до всякого reveal

`mxInsertText` (`EditorViewModel.kt:2369-2404`) — вставка M-x
`org-time-stamp` (T-393, review M-1) — после клампа к `[B,E]` сразу вызывает
`replaceTextRange` (`EditorViewModel.kt:2381`) и `applyMxEdit`: ни
`rejectHiddenReplace`, ни reveal+reject. Это не structural-исключение
(«Явные Org cut/move по свежему parse»): такая же одношаговая ordinary
запись, как yank/replaceRange, и её собственный doc-comment обещает
ordinary-семантику. Собственный комментарий guard'а
(`EditorViewModel.kt:1837-1842`) заявляет: structural-команды «deliberately»
guard не используют — из чего следует, что все прочие ordinary-записи его
проходят. `mxInsertText` — единственный ordinary write-path дифа, оставшийся
без guard (editSource/date-picker идёт через `onProjectionEdit`, ordinary
kill через поле — тоже).

Форма класса: collapsed hidden insert (та же форма, за которую круг 2
давал M-1 у `yank(8)`) на пути палитры; fold и sparse оба скрытые
источники — проверено на sparse ниже, fold даёт тот же путь
(`projectionVisibleRanges` вычитает оба).

Детерминированный репродьюсер (JVM, для `EditorViewModelSparseTest`; в
ревью не добавлялся):

```kotlin
@Test
fun paletteInsertStrictlyInsideSparseGapWritesHiddenBytes() = runTest {
    val source = "* Same\nbody one\n* Same\nbody two\n"
    val viewModel = loaded(source)
    viewModel.orgMatchSparseTree("Same")
    advanceUntilIdle()

    // offset 10 — строго внутри скрытого "body one", не joint.
    assertTrue(viewModel.mxInsertText(10, "X"))

    // Контракт C-1/ADR-0027 §5: reveal+reject ДО мутации source/dirty/undo.
    // Текущее дерево: скрытая запись состоялась (assertion ниже падает —
    // источник уже "* Same\nbodXy one\n* Same\nbody two\n", isDirty=true,
    // canUndo=true), плюс sparse «revealTouched» раскрывает строку ПОСЛЕ записи.
    assertEquals(source, viewModel.buffer().editableText().toString())
    assertFalse(viewModel.isDirty)
    assertFalse(viewModel.historyState.value.canUndo)
}
```

Замечание о досягаемости: сегодняшние экраны передают
`absoluteCursorOffset()` (карет поля — видимый/joint), так что
production-путь к строго скрытому offset'у через экран сегодня не строится —
но круг 2 принял ровно тот же стандарт (VM-boundary контракт, репродьюсер
`yank(8)`), и задача требует закрыть класс «ordinary source writes через
скрытые диапазоны», а AC-1 — «все формы C-1 … доказанный общий guard».
Форма не покрыта ни guard'ом, ни тестом.

## Закрытие находок круга 2 (контракт фиксов)

### Круг-2 M-1 (collapsed ordinary writes) — ЗАКРЫТ

- `rejectHiddenReplace` больше не пропускает collapsed: точка обязана
  лежать в одном run или на его границе (`EditorViewModel.kt:1858-1863`).
- Порядок «reveal+reject до мутаций» соблюдён во всех перечисленных формах:
  `yank` — guard до импорта/push в ring (`3628-3642`); `yankPop` — guard до
  `killRing.older()` (`3656-3661`, ring не расходуется); `replaceRange` —
  общий кламп+guard до записи (`3682-3688`); `onProjectionEdit` — guard до
  `replaceRanges` (`1883-1888`); `applyReplacement` — guard до записи,
  traversal не продвигается (`2846`), `replaceAll` не зацикливается
  (`2714-2731`).
- Прямые тесты в дельте: collapsed yank в fold и в sparse gap;
  collapsed `onProjectionEdit` в fold и sparse gap с видимым контролем
  (retry проходит); оба joint-side коллапса остаются рабочими;
  yank-pop без расхода ring с retry; query-replace confirm без
  продвижения с retry (`EditorViewModelStructuralTest`,
  `EditorViewModelSparseTest`). Non-empty формы круга 1 не регрессировали
  (зелёный полный JVM — заявленный факт гейтов).
- Итог: все перечисленные формы — **проверено**; новая проблема формы
  «окно≠скрытое» — M-1 этого круга (вне перечня круга 2).

### Круг-2 M-2 (hidden active master/mark) — ЗАКРЫТ

- `mcMarkingTargetIsVisible(point, mark ?: mcTouchMark())`
  (`EditorViewModel.kt:3939-3958`) стоит до любой публикации: общий вход
  `mcApplyMarkOutcome` (`4051`) закрывает `mcMarkAll`, `mcMarkNext`,
  `mcMarkPrevious`, `mcMarkNextLines`, `mcMarkPreviousLines`
  (все идут через `mcApplyMarkOutcome`), а `mcEditLines` — напрямую (`4069`).
  При hidden point/или hidden master mark: reveal → (`mc != null` →
  `mcExit` + `keepPointVisible`) / (`mc == null` → `clearMarkCycle`) —
  до мутаций; буфер не пишется.
- `mcMove` — fail-closed по `isVisibleMcResult` до публикации (`4197-4214`);
  fan-out `applyMcEdit` — edits по OLD runs, результат по NEW runs через
  descending `remappedMcVisibility` (`3898-3914`, `4600-4619`).
- Прямые тесты: `markingDoesNotActivateHiddenMasterAndMark`,
  `allMarkingCommandsRejectAHiddenMasterBeforePublishing` (все 5 команд),
  `mcMoveRejectsHiddenMasterMark`, `fanOutRejectsNewHiddenMasterMark…`,
  `sparseMcMotionNeverPublishesHiddenActiveTargets`,
  `sparseMcInsertAtVisibleLineEnd…`, `sparseMcDeleteYankAndImeUseTheSame…`.
- Формы класса, помеченные по факту проверки:
  - sparse, все 6 команд — **проверено** (тесты);
  - fold, те же команды — **проверено кодом** (общий `mcOrgVisibility`
    вычитает folding и sparse одинаково), прямого fold-теста marking'а нет
    (пробел покрытия, дефектом не считаю);
  - NEW-coordinate fan-out круга 1 — **проверено** (тесты + зелёный
    `EditorViewModelMultiCursorTest`/`McLargeBuffer` по фактам гейтов);
  - `mcSetMark`/`mcKeyboardQuit`/`mcToggleMode` — **проверено кодом**
    (marks ставятся в точках курсоров; quit/toggle ничего не публикуют).

### Круг-2 M-3 (NEW projection + captured OLD buffer) — ЗАКРЫТ

- Scroll report: collector собран через `latestBuffer`
  (`rememberUpdatedState(buffer)`, `EditorScreen.kt:3790`) и на emission,
  и на collect (`3827`, `3867`); `sourceLineForScrollSample`
  (`4863-4882`) сверяет buffer identity, editCount (сэмпл×текущий),
  `projection.editCount == sourceEditCount` и
  `projection.sourceLength == buffer.editableLength`. Прямой тест
  production-пары «NEW projection + captured OLD buffer» —
  `scrollSampleRejectsNewProjectionPairedWithStaleCapturedBuffer`
  (`EditorProjectionScrollTest`), плюс парный OLD-projection/NEW-buffer и
  same-count-reload. Mapping — `sourceLineAtVisibleLine`/`visibleLineAtSourceLine`
  через один projection snapshot (`4849-4899`).
- Old-anchor: захват из OLD projection до `syncVm`, identity+editCount
  у якоря и у NEW projection до использования (`2975-3026`).
- Counter-scroll: дельта — разница visible-line позиций той же source line
  (`removed = oldAnchorLocal - newAnchorLocal`, `3027-3042`); источник
  не используется как счётчик строк.
- Residual: identity+editCount+projection editCount перед маппингом
  (`3104-3115`); покинувший окно якорь отбрасывается.
- Exhausted giant-fold intent: `onWindowScrollExhausted`
  (`EditorViewModel.kt:4810-4841`) — только к следующей действительно
  видимой строке, EOF/narrowing no-op, без source/dirty/undo; входы —
  semantics `scrollBy` (нулевая дельта — успешный no-op) и Initial-pass
  touch observer (`EditorScreen.kt:4331-4361`), single-flight через
  `scrollAwaitingAck` (`3795-3815`). Device-формы: scrollBy до EOF
  (fold/giant/sparse), drag в обе стороны, wrapped headline c
  `maxValue > 0`, возврат к `* Top` — покрыты добавленными
  `EditorWindowedScrollTest`/`EditorSparseProjectionTest` (34/34 по
  заявленным фактам).
- Формы класса, помеченные по факту проверки:
  - report/old-anchor/counter-scroll/residual — **проверено** (код+тесты
    helper-уровня; wiring — кодом);
  - `%p` status-line (`EditorScreen.kt:3162-3170`): переписан на canonical
    source line через adapter; guard — только счётчики
    (`projectionSnapshot.editCount == fieldHost.editCount`),
    `buffer` — composition-захват. Детерминированного производственного
    пути к неверной строке не найдено: любая newline-смена буфера меняет
    fieldText/fieldSelection (релaunch эффекта) или идёт через
    `EditorState.Loading` (полный dispose); line-count-preserving правки
    (occur-edit) не сдвигают номера строк. **проверено кодом, дефектом не
    считаю**; жёсткая форма (identity-check как у report) осталась бы
    полезной.

## Оценка правки `EditorViewModelPackedKeystrokeTest` (пункт 5)

Сетап `viewModel.onSelectionChanged(caret, caret)` до первой клавиши
корректен и AC задачи T-393 не ослабляет:

- Реальная сессия поля сообщает выборку до компиляции первой клавиши
  (`StateVisibleProjectionAdapter.sync()` → `host.onSelectionChanged`,
  `StateVisibleProjectionAdapter.kt:441-443`), и окно следует за кареткой —
  тест вызывает тот же VM-вход (`EditorProjectionHost.onSelectionChanged`),
  без обхода guard'а: первый keystroke попадает В окно.
- Без сетапа тест подавал бы в `onProjectionEdit` правки вне окна — их
  реальное поле не компилирует; новый guard честно их отверг бы
  (`assertTrue` в `key()` падал бы). Т.е. правка НЕ маскирует дефект — она
  устраняет физически недостижимый для production вход.
- Измеряемый путь не изменился: те же `onProjectionEdit` +
  `onSelectionChanged` на клавишу, те же бюджеты на команду
  (`linesPerCommand`/`lookupsPerCommand`), сценарий yank/M-y/
  region-yank/org-time-stamp/query-replace/undo/redo/scroll сохранён;
  добавленный сетап сам не измеряется (вне `command()`).

## Проверки и AC

Выполненные проверки этого круга — только статические (чтение дифа и
кода; см. шапку): полные гейты первичного приняты как заявленные факты
по этому же дереву. Прогоны ревьюера: `git diff c8fa0f33 --stat`/по
файлам, `git log c8fa0f33..HEAD`; JVM/connected/mutation не запускались
(отказ окружения; connected/mutation запрещены инструкцией).

| Пункт | Результат независимой проверки |
|---|---|
| Круг-2 M-1 / AC-1 | **закрыт по перечисленным формам**; новая форма «окно ≠ скрытое» (регресс `!` и region-yank) — **FAIL, M-1 этого круга** |
| Круг-2 M-2 / AC-2 | **закрыт**: marking/motion/fan-out не публикуют hidden master/fake/mark, NEW-координаты подтверждены тестами; fold-форма закрыта общим кодом (прямого fold-теста marking нет — пробел покрытия) |
| Круг-2 M-3 / AC-3 | **закрыт**: report/old-anchor/counter-scroll/residual отбрасывают NEW projection + OLD buffer (identity+editCount+sourceLength), collector на живом buffer, exhausted-intent покрыт JVM+device формами |
| AC-1 | **FAIL** — M-1 (retry-инвариант C-1 на windowed-регионах) и M-2 (форма ordinary-записи без guard/теста) |
| AC-2 | закрыт (см. M-2 круга 2 выше) |
| AC-3 | закрыт (см. M-3 круга 2 выше); `%p`-форма — без детерминированного дефекта |
| AC-4 | принят по заявленным фактам гейтов на этом дереве (полный app JVM 1593/1593, core зелёные, device 34/34, `check.sh` SUCCESS, connected 765/765, `EXPECTED_TOTAL=765` в `scripts/connected-shard.sh` обновлён); собственные перепроверки не выполнены (отказ окружения) |
| AC-5 | **FAIL** по результату настоящего R-REVIEW-IND |

Для PASS круга 4 достаточно: (1) разделить в ordinary guard «скрыто
fold/sparse» и «вне edit-окна» (или сделать reveal завершаемым для
окон-пересекающих регионов, а циклу `!` — продолжать после reveal) с
прямыми RED-тестами форм A и B; (2) провести `mxInsertText` через общий
guard (или обосновать его structural-исключением в контракте) с прямым
тестом collapsed hidden вставки fold+sparse. Повторный разбор всего diff
не требуется.
