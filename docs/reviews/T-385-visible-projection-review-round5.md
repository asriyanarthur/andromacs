# T-385 — независимое ревью, круг 5 (R-REVIEW-IND)

Дата: 2026-12-12.

## Вердикт

**DECISION INCOMPLETE. Go, ADR и задачи этапов 3–5 запрещены.**

Это не технический No-Go: в новом State-коде не обнаружено скрытой записи source,
подмены кандидата B/C или использования private Compose API. Однако обязательный
State+ScrollState gate пока нельзя считать доказанным в полном объёме: один его
пункт заменён повторным ручным запросом, а real-handle oracle принимает любое
изменение selection.

Severity: **1 blocker / 1 major / 0 minor**.

Проверены строго только:

1. `docs/specs/S-066-editor-only-org-buffer.md`;
2. `docs/tasks/T-385-visible-projection-spike.md`;
3. `build/review-t385/review-round5.patch`.

Предыдущие ревью, HANDOFF, история реализации и объяснения автора не использовались.
Запуск тестов в рамках этого ревью не выполнялся; выводы ниже относятся к тому, что
фактически доказывают находящиеся в diff проверки.

## B-1 — deferred window shift фактически теряется, а тест выдаёт новый запрос вручную

**Severity: blocker** — обязательный пункт State+ScrollState blocking-gate отмечен
как PASS, хотя поведение «отложить и затем выполнить исходный shift» не реализовано
и не проверено.

### Доказательства

В `StateScrollProjectionSpikeController.tryShiftWindow()` ветка активной composition
только увеличивает счётчик и возвращает `false`:

- `review-round5.patch:832-835`: `deferredShiftCount++`, затем `return false`;
- `PendingStateScrollShift` при этом не создаётся, отдельной очереди отложенного
  порога/направления тоже нет;
- `syncPublicState()` после завершения composition лишь синхронизирует token/state и
  не возобновляет отложенный shift (`review-round5.patch:1212-1226`).

В тесте после `finishComposingText()` выполняется новый явный вызов
`tryShiftAndAssertAnchor()` (`review-round5.patch:1039-1043`). Этот helper заново
вызывает `tryShiftWindow()` (`review-round5.patch:934-946`). Следовательно, PASS
получен благодаря новому запросу после finish, а не выполнению запроса, пришедшего
во время composition. Сообщение `"deferred forward threshold was lost"` проверяет
только то, что повторный polling в том же положении снова способен начать shift.

Это не соответствует обязательному «deferred shift при composition» из контракта
T-385 и S-066 FR-14: отложенный сдвиг не должен зависеть от того, что тест или
пользователь после finish инициирует ещё одну попытку.

### Воспроизводимый тест

В существующем тесте после установки composing region и неуспешного
`controller.tryShiftWindow()` заменить участок после finish на проверку без нового
swipe, `scrollBy`, `tryShiftWindow()` или `tryShiftAndAssertAnchor()`:

```kotlin
val shiftsBefore = controller.shiftCount
val counterScrollsBefore = controller.counterScrollCount
assertFalse(controller.tryShiftWindow()) // threshold достигнут во время composition

composeRule.runOnUiThread {
    assertTrue(connection.finishComposingText())
    controller.syncPublicState()
}
composeRule.waitForIdle()

// Исходный deferred request должен быть выполнен после finish и нового layout.
assertEquals(shiftsBefore + 1, controller.shiftCount)
assertEquals(counterScrollsBefore + 1, controller.counterScrollCount)
```

На представленном контроллере оба последних утверждения падают: после первого
`false` нет ни сохранённого запроса, ни пути, который вызовет shift после finish.
Если задуман явный resume из обработчика завершения composition, тест обязан вызвать
именно его, а не повторно инициировать threshold check через `tryShiftWindow()`.

Допустимое доказательство gate: исходный запрос сохраняется во время composition и
после finish исполняется однократно, с новым layout, counter-scroll и прежним anchor;
повторный swipe/polling для этого не требуется.

## M-1 — real-handle positive control не проверяет ни попадание в handle, ни результат drag

**Severity: major** — реальный global swipe отправляется, но assertions не отличают
drag системного selection handle от произвольного изменения или сворачивания selection.

### Доказательства

`assertRealHandleDrag()` вычисляет `handle` и `dragTargetOffset`, но после global
swipe проверяет только:

```kotlin
assertNotEquals(beforeSelection, controller.state.selection)
```

(`review-round5.patch:978-1003`). Нет проверок, что:

- selection после жеста остался ненулевым;
- неподвижный край selection сохранился;
- конец selection попал в вычисленный `dragTargetOffset` либо в допустимый glyph-pixel
  tolerance;
- `absoluteSelection` соответствует именно выделенному видимому тексту.

Одинаково слабый oracle используется и для initial positive control, и для повтора
после chunk shifts (`review-round5.patch:1009`, `1058`). Поэтому initial control не
фальсифицирует ошибочную геометрию handle: жест, который промахнулся мимо handle, но
каким-либо образом изменил/схлопнул selection, также будет засчитан как успех.

Это не доказывает заявленный `real selection-handle drag` и корректный visible/source
mapping после chunk reissue. Проверки неизменности source/dirty/undo и ограниченного
semantics окна полезны, но не восполняют отсутствие selection-result oracle.

### Воспроизводимая проверка оракула

Сделать mutation-reproducer: в обоих вызовах helper заменить
`dragGlobal(handle, charCenter(dragTargetOffset))` на программное произвольное
изменение selection, например:

```kotlin
controller.state.edit {
    selection = TextRange((beforeSelection.end + 1).coerceAtMost(length))
}
controller.syncPublicState()
```

Существующий `assertNotEquals` проходит, хотя selection стал collapsed и никакого
handle drag не было; последующие проверки source/dirty/undo/semantics также не
обнаруживают подмену. Это демонстрирует, что текущий oracle не доказывает обязательный
пункт gate.

Для фактического PASS нужно как минимум проверять ненулевую selection после обоих
реальных жестов, сохранение anchor-края и попадание dragged-края в ожидаемый visible
offset с технически обоснованным pixel/glyph tolerance. Затем следует сравнить
`absoluteSelection` с canonical source range той же строки. Полезен и негативный
контроль: swipe с координатами вне handle не должен засчитываться как handle drag.

## Что новые same-frame State/publicOrigin тесты действительно доказывают

Дефекта в узком заявленном same-frame gate не найдено:

- `stateSameFrameCommits_afterAcceptedEdit_areBothAccepted` отправляет два реальных
  `InputConnection.commitText` в одном UI batch; второй trace явно проверяет base
  после `A`, а source содержит `bABody`, два undo и неизменный `SECRET`.
- `stateSameFrameSelection_afterAcceptedEdit_isNotLost` проверяет post-edit selection
  без recomposition/wait между commit и `setSelection`.
- `stateSameFrameCommit_afterNoNetFinish_isAccepted` получает live commit через
  `INPUT_TRANSFORMATION` после no-net finish.
- Парный negative создаёт candidate до finish, доставляет его вне transformation и
  получает `EXTERNAL_OBSERVER → RejectStale`; source/state/dirty/undo остаются
  неизменными. Это именно provenance-control, а не доказательство всей будущей
  stale/IME-матрицы; в текущем узком контракте такой negative не засчитан как дефект.

В State-пути используются public `TextFieldState`, `InputTransformation`,
`originalText`/`originalSelection`, `state.edit`, `ScrollState` и Android
`InputConnection`. Reflection, captured Compose lambda для token, внешний
`verticalScroll` и private Compose API в новом diff отсутствуют.

У State+ScrollState gate также фактически присутствуют проверки нескольких forward и
одного backward chunk shift, source-offset/pixel-within-line anchor, single-flight,
неизменности source/dirty/undo и отсутствия hidden body в `InputText`/`FillableData`.
Они не отменяют B-1 и M-1: исполняемый тест может быть зелёным, пока contractual
пункты deferred/resume и real-handle correctness остаются недоказанными.

## Оставшиеся обязательные проверки — не новые дефекты этого круга

В соответствии с заданием ревью отдельно не штрафуются уже явно незавершённые:

- полная State safe-edit/IME/a11y/large-save матрица;
- real-keyboard composing update/commit/cancel;
- числовой memory-budget;
- последующие editor guards и общий полный гейт.

Их обязательность сохраняется. Даже после устранения B-1/M-1 текущие 54/54 не могут
быть основанием для Go: сначала нужны фактические PASS всех обязательных строк
S-066 §7 и T-385 AC-1…AC-7.
