# T-385 VisibleProjection — независимое ревью, круг 3

Дата: 2026-12-12. Роль: R-REVIEW-IND.

## Вердикт

**NO-GO для текущей ревизии: 4 blocker / 0 major / 1 minor.**
Архитектурный статус по S-066 §7 — **DECISION INCOMPLETE**, а не принятый Go и не
автоматический технический No-Go кандидата A. **Go, ADR и задачи этапов 3–5
запрещены** до исправления B-1 и фактических PASS по B-2…B-4 в исправном контуре.
Outline, B/C и production fallback не подставлять.

Это свежий просмотр только S-066, контракта T-385 и
`build/review-t385/review-round3.patch`; прежние ревью и история реализации как
доказательства не использовались. Shell/adb/Gradle были недоступны
(`permission denied`), поэтому ревью **только статическое**: тесты, XML и заявленные
48/48 PASS независимо не запускались и не подтверждаются.

## Сводка findings

| ID | Severity | Суть |
|---|---|---|
| B-1 | blocker | No-net composition finish не повышает `projection.version`; поздний callback снова принимается и меняет source |
| B-2 | blocker | Реальная клавиатурная composing update/cancel-сессия остаётся NOT-RUN; ручной `InputConnection` её не заменяет |
| B-3 | blocker | Обязательный public `TextFieldState + ScrollState` путь и chunk/anchor/handle regression отсутствуют |
| B-4 | blocker | Memory budget для 400 КиБ/≥1 МиБ не измерен и не проверен; heap print не является PASS |
| m-1 | minor | Отчёт одновременно фиксирует обязательные NOT-RUN и утверждает, что обязательных NOT-RUN нет |

## B-1 — blocker: terminal no-net finish оставляет старые callback валидными

**Контракт:** S-066 FR-11/FR-14, T-385 AC-3: поздний callback по
identity/editCount/projection отбрасывается; composition и visibility transitions не
создают скрытый/запаздывающий ввод.

В `VisibleProjectionSpikeHarness.onVersionedFieldChange` версия проверяется до
обработки candidate. Это достаточно только при условии, что каждый terminal transition
инвалидирует выданную projection. Но в `compileEdit` ветка `oldText == newText`:

1. записывает `field`/`absoluteSelection`;
2. очищает `compositionBase` и `compositionBaseField`;
3. вызывает `applyPendingVisibility()`;
4. **не повышает `projection.version`**, если pending visibility нет.

Поэтому `compositionWithNoNetText_doesNotCreateDirtyOrUndo` проверяет только отсутствие
source edit, но не инвалидацию старого callback. После finish тот же
`(identity, editCount, projection.version)` снова проходит guard; следующий поздний
candidate уже обрабатывается как новая правка.

### Тест-репродьюсер

Добавить в spike-тест (до исправления) и выполнить без реального IME — этого
достаточно для детерминированного воспроизведения модели:

```kotlin
@Test
fun lateCallbackAfterNoNetFinish_isRejected() {
    val c = VisibleProjectionSpikeController(
        initialSource = "* Head\nSECRET\nbody\n* Tail\n",
        initialRanges = listOf(0 to 7, 14 to 26),
    )
    c.selectVisible(TextRange(8))
    val issued = c.projection
    val before = c.source

    // Composing region без изменения текста гарантированно создаёт compositionBase.
    val composing = TextFieldValue(
        c.field.text,
        c.field.selection,
        TextRange(7, 11),
    )
    c.onVersionedFieldChange(
        issued.bufferIdentity, issued.editCount, issued.version, composing,
    )

    // Finish: текст тот же, composition=null, pending visibility отсутствует.
    c.onVersionedFieldChange(
        issued.bufferIdentity,
        issued.editCount,
        issued.version,
        TextFieldValue(composing.text, composing.selection),
    )
    assertEquals(0, c.editCount)

    val late = TextFieldValue(
        composing.text.replaceRange(8, 8, "X"),
        TextRange(9),
    )
    c.onVersionedFieldChange(
        issued.bufferIdentity, issued.editCount, issued.version, late,
    )

    assertEquals(1, c.staleCount)
    assertEquals(before, c.source)
}
```

На текущем коде оба финальных assert падают: `staleCount == 0`, source становится
`* Head\nSECRET\nbXody\n* Tail\n`, `editCount == 1`. Нужен version bump при terminal
finish даже без source edit (и regression также после accepted edit, reveal и cancel,
включая deferred visibility), а не post-hoc изменение expected source.

## B-2 — blocker: реальная composing/cancel клавиатуры не проверена

**Контракт:** T-385 AC-3 и S-066 §7 требуют фактические composing update/commit/cancel
на Gboard/Unexpected Keyboard; Robolectric или ручной вызов API не заменяет real IME.
Обязательный NOT-RUN означает decision incomplete.

Текущий diff сам содержит отрицательное доказательство покрытия:

- `gboardRealKeySequence_commitAndSpaceUseVisibleCoordinates` и другие real-key тесты
  требуют `callbackLog.none { it.contains("composition=TextRange") }`;
- `unexpectedKeyboardRealKey_commitUsesVisibleCoordinates` также подтверждает только
  direct commit;
- `realInputConnection_seesOnlyVisibleTextAndSupportsCompositionCommit` вручную вызывает
  `setComposingText`/`commitText`;
- `compositionCancel_restoresBaseAndAppliesDeferredVisibilityWithoutEdit` вручную вызывает
  `closeConnection()` и затем `controller.cancelComposition()`.

Это полезные API/model guards, но не жизненный цикл реальной клавиатуры. Отчёт в §5
честно называет строку PARTIAL/NOT-RUN; основания для Go нет.

### Воспроизводитель обязательного пробела

Запустить real-IME сценарий, в котором клавиатура **сама** создаёт non-null composition
(зафиксировать это в `callbackLog`, а не предполагать по вставленному тексту), затем:

1. во время composition вызвать `requestVisibility(listOf(0 to 7))` и отдельно window
   shift;
2. реальной клавиатурой обновить composing text;
3. реальной клавиатурой отменить composition;
4. проверить исходные source/dirty/undo, отсутствие остаточной composition, ровно одно
   применение deferred visibility и reject позднего callback старой версии;
5. повторить commit-вариант и весь путь после public state+scroll перехода из B-3.

Существующие real-key тесты при их текущих assertions будут зелёными именно потому, что
composition не возникла; их PASS не закрывает этот repro.

## B-3 — blocker: `TextFieldState + ScrollState` и chunk/handle path не реализованы

**Контракт:** S-066 FR-10/FR-14 и AC-4/AC-5 требуют view-only window shift, сохранение
selection/composition и large-file scroll; T-385 AC-5 требует реальный scroll/handles на
400 КиБ и ≥1 МиБ. Текущий отчёт сам определяет public state+scroll путь как обязательный
следующий блокирующий spike.

Фактический Composable остаётся legacy:

```kotlin
BasicTextField(
    value = controller.field,
    onValueChange = { ... },
    ...
)
```

`TextFieldState` и внешне читаемый `scrollState` в harness отсутствуют.
`syntheticMegabyte...` вызывает `SemanticsActions.ScrollBy`, но это не доказывает читаемый
chunk offset, сохранение absolute visual anchor, single-flight counter-scroll или рабочие
native handles после chunk shift.

### Тест-репродьюсер

Реализовать и запустить обязательный
`stateInternalScroll_chunkShiftThenRealHandleDrag_preservesProjectionAndAnchor` на
public `BasicTextField(TextFieldState, scrollState = …)`, без внешнего
`Modifier.verticalScroll`:

- source ≥1 МиБ, giant folded subtree и многоэкранный visible text;
- swipes через несколько chunk thresholds с фактически прочитанными значениями
  `scrollState` до/после;
- один и тот же absolute visual anchor после counter-scroll и single-flight при
  быстрых повторных swipes;
- настоящий drag selection handle после scroll/chunk с проверкой canonical absolute
  selection и координат popup;
- deferred chunk/window shift при активной composition;
- неизменные source/dirty/undo и отсутствие hidden text в semantics.

Сейчас такого теста и самого overload в diff нет: это NOT-RUN, а не PASS legacy
`ScrollBy`. До фактического PASS ADR запрещён.

## B-4 — blocker: memory budget остаётся NOT-RUN

**Контракт:** S-066 §7 и T-385 AC-5 требуют фактические latency/autofill/**memory** facts,
сравнение с действующими бюджетами и зелёные обязательные бюджеты на 400 КиБ и ≥1 МиБ.

`large400kFixture...` вычисляет heap before/after и лишь печатает `heapDelta`.
`syntheticMegabyte...` печатает latency/source size, но не измеряет память. Ни один тест
не содержит memory threshold/assert или сравнения с бюджетом. Заявленный в отчёте
`+3 519 344 байта` прямо назван GC-noisy фактом, не бюджетом. Следовательно, тесты могут
пройти при любом превышении памяти, пока не случился FATAL.

### Тест-репродьюсер

Для каждого large fixture выполнить воспроизводимый сценарий
open → fold/unfold → repeated typing → selection → chunk scroll → save с измерением
памяти процесса до/после стабилизации/GC (например, `dumpsys meminfo` плюс зафиксированная
heap-метрика), повторами и исходным baseline. Добавить assertion против действующего
бюджета из документов, названных контрактом, отдельно для 400 КиБ и ≥1 МиБ/giant fold.

Отрицательный контроль обязателен: искусственное превышение порога должно дать FAIL.
Текущие тесты в таком контроле останутся PASS, поскольку heap delta только печатается;
это воспроизводит отсутствие budget guard без необходимости ждать OOM.

## m-1 — minor: противоречие о NOT-RUN в отчёте

В §5 отчёта реальная composing/cancel строка прямо обозначена NOT-RUN, а §7 оставляет
state+scroll и memory открытыми. При этом конец §5 утверждает: «Обязательные
`SKIP`/`NOT-RUN` отсутствуют».

**Репродьюсер:** сопоставить эти три утверждения в
`docs/reviews/T-385-visible-projection-spike-report.md`; они несовместимы. Нужно формулировать
отдельно «в выполненных 48 тестах 0 skipped» и «обязательные проверки B-2…B-4 остаются
NOT-RUN». Итоговый DECISION INCOMPLETE при этом менять не требуется.

## Что в текущем diff действительно усилено

Статически, без подмены этого вывода динамическим PASS:

- accepted edit, reveal/reject, reveal-all, обычный visibility change и cancel повышают
  projection version; cancel с deferred visibility проходит дополнительный version bump;
  отдельные late-callback тесты для edit/reveal/cancel/deferred присутствуют. B-1 относится
  именно к непроверенному no-net **finish**, а не отменяет эти guards;
- canonical forward/backward selection на joint имеет exact absolute assertions и не
  расширяется в hidden source;
- `deleteSurroundingTextInCodePoints` проверен и на fold joint, и на удалении целого emoji;
  CRLF/BOM/final/no-final newline имеют exact source assertions, а save — сравнение полного
  byte array через существующий `EditorViewModel` path;
- clipboard sentinel действительно опровергается cut: финальный clipboard сравнивается с
  точной visible строкой, а paste даёт exact full source;
- handwriting preview захватывает baseline до preview и проверяет нулевые
  reject/reveal/undo/dirty до commit, затем ровно один reject/reveal;
- restart-тест содержит positive control: явный `restartInput` обязан изменить observable,
  после чего selection storm обязан оставить его неизменным.

Эти исправления не закрывают четыре блокера выше. Текущий пакет нельзя переводить в Go;
ADR/DECISIONS/этапы 3–5 создавать запрещено.
