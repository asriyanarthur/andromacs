# T-385 — независимое ревью VisibleProjection, круг 4

Дата: 2026-12-12. Роль: R-REVIEW-IND.

## Вердикт

**DECISION INCOMPLETE. Go, ADR и задачи этапов 3–5 запрещены.**

| Класс | Количество |
|---|---:|
| Blocker | **3** |
| Major | **1** |
| Minor | **0** |

Три blocker — это явно обязательные, но не выполненные гейты: реальная
IME-composing/cancel-сессия, путь `TextFieldState + ScrollState` и memory-бюджет.
Они не переименованы в PASS и не подменены зелёными тестами legacy-harness.

Дополнительно найден **M-1**: после принятой правки или no-net finish следующий
легитимный callback того же UI/IME-batch может быть ошибочно отброшен как stale,
потому что Composable продолжает вызывать старую captured-версию до recomposition.
Это риск потери обычного ввода и selection; до исправления и фактического прогона
репродьюсера зелёная stale-матрица не закрывает этот переход.

Это не PASS и не основание объявлять полный технический No-Go по всей матрице:
обязательный контур для трёх блокеров ещё не выполнен. M-1 обязателен к
исправлению/проверке перед следующим решением независимо от этих гейтов.

## Границы и метод

Входы: только `docs/specs/S-066-editor-only-org-buffer.md`,
`docs/tasks/T-385-visible-projection-spike.md` и
`build/review-t385/review-round4.patch`. Другие ревью и историю реализации я не
открывал; ссылки и заявленные числа PASS внутри diff не принимал как независимое
доказательство.

**Проверка только статическая.** Вызов shell завершился `permission.rejected`,
поэтому Gradle, connected-тесты, adb, XML/log и bytecode-артефакты не запускались и
не сверялись. Все репродьюсеры ниже написаны для существующего harness, но **не
запускались этим ревьюером**. Формулировки «подтверждено» ниже означают только
проверку control flow и assertions в diff, а не фактический runtime PASS.

Production-кода, feature-toggle, нового write-path и ADR в diff нет. B остаётся
отдельным falsification-control, а не fallback.

## Blockers — обязательные гейты NOT-RUN

### B-1. Реальная composing update/commit/cancel клавиатуры не получена

`RealImeProjectionSpikeTest` доказывает real-key direct commit, а тесты
`gboardRealKeySequence…` и `unexpectedKeyboardRealKey…` дополнительно утверждают,
что `composition=TextRange` в callback log **отсутствует**. Вызовы
`setComposingText`, `finishComposingText` и ручной `controller.cancelComposition()`
проверяют Android API/model path, но не реальную клавиатурную composition-session.
Это прямо оставляет обязательную строку S-066 §7 / T-385 AC-3 в NOT-RUN.

**Воспроизведение пробела / закрывающий тест:** на Gboard и Unexpected Keyboard
получить настоящую composing-session (не прямой `InputConnection`-синтетический
вызов), выполнить минимум два composing update, затем отдельно commit и cancel.
Во время активной composition запросить fold и window/visibility shift. Обязательные
assertions:

- в callback log фактически есть non-null composition от клавиатуры;
- до commit/cancel `source`, dirty и undo не меняются;
- visibility не reissue'ится до terminal transition;
- commit добавляет ровно один видимый source edit/undo, cancel — ноль;
- скрытый `SECRET` неизменен, caret/selection не исчезают;
- delayed callback старой projection отклоняется, а следующий легитимный ввод —
  нет (см. M-1).

Текущие real-key тесты с `composition=null` воспроизводят именно отсутствие нужного
сценария, а не его PASS.

### B-2. `BasicTextField(TextFieldState, scrollState=…)` и chunk/handle путь не проверены

Текущий `VisibleProjectionSpikeContent` использует только legacy overload с
`TextFieldValue`. Внутренний `SemanticsActions.ScrollBy` в synthetic-1 МиБ тесте не
даёт читаемого scroll/chunk offset и не проверяет сохранение absolute visual anchor
или real handles после chunk shift. Следовательно, обязательный следующий путь не
реализован и не выполнен.

**Воспроизведение пробела / закрывающий тест:** добавить и фактически прогнать на
public state overload обязательный тест
`stateInternalScroll_chunkShiftThenRealHandleDrag_preservesProjectionAndAnchor`:
≥1 МиБ, giant fold и многоэкранный visible text; swipes через chunk thresholds;
single-flight и тот же absolute visual anchor после counter-scroll; реальный handle
drag после scroll/chunk; deferred shift во время composition; неизменные
source/dirty/undo и отсутствие скрытого semantics/autofill текста. Legacy
`ScrollBy` и отдельный handle-тест без chunk/anchor не закрывают этот сценарий.

### B-3. Memory-бюджет остаётся NOT-RUN

`large400kFixture…` только печатает GC-noisy `heapDelta`; synthetic-1 МиБ тест печатает
latency/source size. Ни один не содержит assertion по обязательному memory-бюджету.
Отсутствие FATAL/ANR/binder overflow и latency ≤300 мс не являются memory PASS.

**Воспроизведение пробела / закрывающий тест:** прогнать 400 КиБ и ≥1 МиБ giant-fold
сценарии open → fold/unfold → repeated typing/selection/scroll → save с измерением
памяти в установленном бюджетном контуре и явными assertions против действующего
лимита. Нужен сохранённый результат PASS/FAIL, а не только `println`. Числовой лимит
нельзя выдумывать из этого diff; он должен быть взят из обязательного бюджета,
указанного контрактом.

## Major

### M-1. Capture `issued` отбрасывает легитимный следующий callback в том же UI-batch

**Место:** `VisibleProjectionSpikeHarness.kt` в diff,
`VisibleProjectionSpikeContent` (patch-строки 1068–1081),
`onVersionedFieldChange` (823–829), `compileEdit` (910–918 и 961–968).

`val issued = controller.projection` захватывается во время composition и передаётся
в каждый `onValueChange`. Принятая правка синхронно увеличивает `editCount` и
`projection.version`; no-net finish увеличивает version даже без source edit. Но до
следующей recomposition BasicTextField продолжает вызывать прежнюю lambda со старым
`issued`. Внутренний `EditProcessor` BasicTextField уже содержит первый кандидат,
поэтому второй `commitText`/`setSelection` в том же `runOnUiThread` является
легитимным продолжением ввода, а не поздним callback старой проекции. Контроллер всё
равно попадает в stale-branch и молча теряет его.

Проверки stale после reveal/cancel не опровергают этот случай: там старый callback
действительно должен быть запрещён. Здесь нет внешнего reveal/cancel, а IME продолжает
текущую сессию после обычного accepted edit или terminal no-net finish.

**Репродьюсер 1 — два обычных commit подряд:**

```kotlin
@Test
fun sameFrameCommits_afterAcceptedEdit_areBothAccepted() {
    show()
    select(TextRange(8))
    val connection = inputConnection()

    composeRule.runOnUiThread {
        connection.commitText("A", 1)
        connection.commitText("B", 1) // тот же InputConnection, до recomposition
    }
    composeRule.waitForIdle()

    assertEquals("* Head\nSECRET\nbABody\n* Tail\n", controller.source)
    assertEquals(TextRange(10), controller.field.selection)
    assertEquals(2, controller.undoCount)
    assertEquals(0, controller.staleCount)
}
```

Ожидание по контракту: обе видимые буквы приняты, скрытый `SECRET` сохранён.
Статический результат текущего control flow: принимается только `A`; второй callback
имеет прежние `identity/editCount/version`, поэтому источник остаётся
`"* Head\nSECRET\nbAody\n* Tail\n"`, `undoCount == 1`, `staleCount == 1`.

**Репродьюсер 2 — selection сразу после accepted edit:**

```kotlin
@Test
fun sameFrameSelection_afterAcceptedEdit_isNotLost() {
    show()
    select(TextRange(8))
    val connection = inputConnection()

    composeRule.runOnUiThread {
        connection.commitText("A", 1)
        connection.setSelection(8, 8)
    }
    composeRule.waitForIdle()

    assertEquals(TextRange(8), controller.field.selection)
    assertEquals(TextRange(15), controller.absoluteSelection)
    assertEquals(0, controller.staleCount)
}
```

По текущему коду selection-callback несёт старый `issued` и отбрасывается; остаётся
selection после `A` (visible 9), а не запрошенный visible 8. Это одновременно positive
control для различения «поздний callback» и «следующая команда живого IME».

**Репродьюсер 3 — ввод сразу после no-net finish:**

```kotlin
@Test
fun sameFrameCommit_afterNoNetFinish_isAccepted() {
    show()
    select(TextRange(8))
    val connection = inputConnection()

    composeRule.runOnUiThread {
        connection.setComposingRegion(7, 11)
        connection.finishComposingText()
        connection.commitText("Z", 1)
    }
    composeRule.waitForIdle()

    assertEquals("* Head\nSECRET\nbZody\n* Tail\n", controller.source)
    assertEquals(1, controller.undoCount)
    assertEquals(0, controller.staleCount)
}
```

No-net finish правильно не создаёт dirty/undo, но увеличивает version. До recomposition
следующий `Z` поэтому будет отброшен: источник останется исходным, `undoCount == 0`,
`staleCount == 1`.

Нужно различать generation внешней projection/reveal/cancel и последовательные
команды живого input session. Решение нельзя проверять только повторными кликами с
`waitForIdle()` между ними: такие тесты гарантированно обновляют captured lambda и
не покрывают данный переход.

## Статическая проверка текущих переходов и защит

Ниже — что именно в текущем diff проверено без запуска.

| Переход / guard | Статический результат |
|---|---|
| Accepted edit | При валидном diff source меняется один раз, `editCount`/version растут, dirty=true и ровно один undo; новые runs сдвигаются по delta. Старый token затем отклоняется. Остаётся M-1 для следующего callback до recomposition. |
| Reveal / reject | `revealAndReject` раскрывает source без source/dirty/undo mutation и повышает version. `secondEditAfterReveal…` и `semanticsSetText…ThenWorksAfterReveal` являются positive retry-controls. Targeted reveal объединяет только заданный range и не раскрывает второй hidden range. |
| `revealAllForTest` | Повышает version, очищает composition/pending и делает полный source field text; старый callback не проходит triple-check. Тест `stalePreRevealCallbackAfterAcceptedEdit…` имеет кандидат, который без guard изменил бы source, то есть это не пустой stale-assertion. |
| Cancel | Восстанавливает `compositionBase`/`compositionBaseField`, повышает version даже без pending visibility и затем применяет deferred ranges. После предшествующего accepted edit base содержит этот edit; undo не откатывается. Оба late-callback теста (с accepted edit и с deferred visibility) конструктивно способны поймать отсутствие version bump. |
| No-net finish | Ветка `oldText == newText` очищает composition, не создаёт dirty/undo и повышает version. `lateCallbackAfterNoNetFinish_isRejected` содержит последующий реальный source-edit candidate, поэтому является содержательным regression control. Следующий легитимный callback в том же batch — M-1. |
| Deferred visibility | Во время non-null composition ranges сохраняются; accepted edit remap'ит обе границы по source delta; no-net finish и cancel вызывают `applyPendingVisibility`. Каждый `replaceVisibility` повышает version, поэтому pre-deferral token не пишет в новую проекцию. |
| Selection/edit safety | Forward/backward selection используют START для min и END для max; canonical range на joint не включает hidden bytes. Cross-run и охраняемые joint replacements отклоняются до `source.replaceRange`; insert на joint имеет явную affinity; code-point delete и hardware keys имеют как reject-, так и accept-controls. |
| Ellipsis | Decoration рисуется отдельными кругами и не добавляется в field text; copy/source assertions не содержат символ `…`. |

Отдельного скрытого source mutation в проверенных joint/diff ветках я не нашёл.
M-1 относится к обратной стороне version guard: ложному отбрасыванию живого ввода.

## Exact save и positive controls

- `saveThroughExistingViewModel` проходит `EditorViewModel.load → onTextChanged →
  save` и перехватывает bytes на существующей границе `EditorSaveRepository`; нового
  save/write-path не создаётся.
- BOM+CRLF/no-final-newline и final-newline cases сравниваются полным
  `assertArrayEquals`, а не только строкой/размером. Large 400 КиБ и ≥1 МиБ cases тоже
  сравнивают весь byte array; размеры +5/+10 служат дополнительным exact control.
- Clipboard cut использует sentinel до операции, затем проверяет exact rejected
  source, exact post-reveal paste source и exact clipboard `"\nbody\n"`.
- Candidate B имеет реальные unsafe positive controls: raw IME read/composing и
  hardware Delete действительно меняют скрытый raw текст, а semantics/autofill
  exposing raw `SECRET` проверяется отдельно.
- Restart-loop тест сначала требует изменения observable после явного
  `restartInput`, а уже затем неизменности после 20 selection updates. Это настоящий
  positive control наблюдаемости, а не сравнение двух потенциально пустых строк.
- Handwriting delete фиксирует baseline **до** preview и отдельно проверяет нулевые
  counters/source mutation на preview и reveal+reject на commit.

Эти controls корректно построены статически. Их авторские runtime PASS и точная save
сериализация на SDK/AVD этим статическим ревью не подтверждены.

## Необходимый следующий круг

1. Добавить и прогнать три same-frame repro из M-1; исправить ложное stale rejection,
   сохранив rejection после внешнего reveal/cancel и после смены deferred projection.
2. Получить фактическую real-keyboard composing update/commit/cancel строку (B-1).
3. Выполнить state+scroll chunk/anchor/real-handle/deferred-composition гейт (B-2).
4. Выполнить числовой memory gate для обоих large-file сценариев (B-3).
5. Повторить связанные editor guards и полную матрицу после изменений.

До фактических PASS всех обязательных строк и закрытия M-1 решение остаётся
**DECISION INCOMPLETE**; ADR/Go/этапы 3–5 не создавать. Outline, B и C не
подставлять как обходной путь.
