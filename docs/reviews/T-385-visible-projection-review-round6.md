# T-385 — независимое follow-up ревью, круг 6 (R-REVIEW-IND)

Дата: 2026-12-12.

## Вердикт

**DECISION INCOMPLETE. Go, ADR и задачи этапов 3–5 запрещены.**

Severity по этому follow-up: **0 blocker / 0 major / 0 minor**.

По supplied diff оба дефекта круга 5 устранены: отложенный threshold/anchor теперь
сохраняется и автоматически исполняется один раз после finish с counter-scroll на
новом layout, а оба real-handle жеста получили точный visible/source oracle. Новых
дефектов в узком State token/scroll feasibility gate не выявлено. Это **не технический
No-Go**, но и **не Go**: обязательные полная State-матрица, real-keyboard composing
update/commit/cancel и числовой memory-budget остаются невыполненными.

Проверены строго только:

1. `docs/specs/S-066-editor-only-org-buffer.md`;
2. `docs/tasks/T-385-visible-projection-spike.md`;
3. `build/review-t385/review-round6.patch`.

HANDOFF, предыдущие ревью вне supplied diff, история реализации и объяснения автора
не использовались. Тесты в этом ревью не запускались; заявленные в отчёте 54/54 и
другие зелёные прогоны не перепроверялись по внешним логам. Вывод ниже — о коде и о
том, что фактически способны доказать находящиеся в diff тесты.

## 1. Deferred threshold/anchor — дефект круга 5 закрыт

### Что изменилось и почему это удовлетворяет gate

- `PendingStateScrollShift` сохраняет не только направление, но и исходный
  `StateScrollAnchor`, `targetStartLine` и признак автоматического counter-scroll
  (`review-round6.patch:735-745`).
- `tryShiftWindow()` вычисляет threshold, anchor и target **до** ветки composition и
  при активной composition сохраняет именно этот request в `deferredShift`
  (`review-round6.patch:833-865`). Это больше не счётчик без сохранённой работы.
- `syncPublicState()` распознаёт переход composition `non-null → null`, изымает saved
  request и вызывает `beginShift()` ровно для него, помечая request как
  `automaticCounterScroll` (`review-round6.patch:804-814`). Повторный threshold check
  или новый swipe для resume не нужны. Явный `syncPublicState()` здесь является
  синхронизацией public State после `finishComposingText()`, а не polling threshold.
- `beginShift()` устанавливает `pendingShift` и делает view-only reissue нового окна
  (`review-round6.patch:867-879`). `onTextLayout()` для automatic request сам вызывает
  `applyPendingCounterScroll()` (`review-round6.patch:797-802`).
- `usableLayout()` отсекает layout, текст которого не соответствует текущему State
  (`review-round6.patch:894-896`), а `applyPendingCounterScroll()` восстанавливает
  source anchor/pixel-within-line и очищает `pendingShift` после применения
  (`review-round6.patch:881-891`). Поэтому последующие layout callbacks не повторяют
  тот же request.

В тесте после `finishComposingText()` есть только `syncPublicState()` и
`waitForIdle()`: нет нового `tryShiftWindow()`, `tryShiftAndAssertAnchor()`, swipe,
`scrollBy` или ручного `applyPendingCounterScroll()` (`review-round6.patch:1096-1117`).
Assertions требуют:

- `shiftCount == shiftsBeforeDefer + 1`;
- `counterScrollCount == counterScrollsBeforeDefer + 1`;
- тот же `sourceOffset` и `offsetWithinLine` с допуском 2 px.

Таким образом, PASS этого участка не может быть получен повторным ручным запросом,
как в круге 5.

### Воспроизводимая контрольная проверка

Достаточно повторно запустить
`StateScrollProjectionSpikeTest.stateInternalScroll_chunkShiftThenRealHandleDrag_preservesProjectionAndAnchor`.
Для mutation-контроля исходного дефекта:

1. Удалить присваивание `deferredShift = request` — после finish не произойдёт
   `shiftsBeforeDefer + 1`, и тест упадёт на строке проверки `shiftCount`.
2. Оставить resume, но удалить automatic вызов из `onTextLayout()` — shift произойдёт,
   однако без нового ручного counter-scroll не увеличится `counterScrollCount`, и тест
   упадёт на следующем assertion.
3. Не очищать `pendingShift` после automatic counter-scroll — request остаётся
   способным исполниться повторно; это нарушает инвариант single-flight и подлежит
   отдельному повторному layout/idle прогону. В текущей реализации очистка присутствует.

Следовательно, существующий тест различает исправленное поведение и обе ключевые
регрессии исходного B-1.

## 2. Оба real-handle жеста — дефект круга 5 закрыт

`assertRealHandleDrag()` вызывается дважды: как initial positive control до chunk
shifts и повторно после них (`review-round6.patch:1066-1071`, `1132-1135`). Оба вызова
используют один и тот же строгий oracle, а не только факт отправки global swipe.

Для каждого жеста теперь проверяется:

- long-click действительно создал ненулевое selection (`review-round6.patch:1018-1020`);
- real global swipe через `input touchscreen swipe`, а не программная подмена
  selection в самом positive сценарии (`review-round6.patch:992-1007`, `1030`);
- selection изменился и остался ненулевым (`review-round6.patch:1032-1035`);
- fixed edge не сдвинулся: `beforeSelection.start == afterSelection.start`
  (`review-round6.patch:1036`);
- dragged edge равен ожидаемому visible offset, а не просто «какому-либо новому»
  selection (`review-round6.patch:1037-1040`);
- canonical source selection соответствует visible selection по обоим краям с явной
  affinity, а выделенный source text совпадает с выделенным visible text
  (`review-round6.patch:1041-1063`).

Word-snap обоснован для данного deterministic сценария: long-click переводит Compose в
word-selection mode, drag ведётся вперёд внутри ASCII-слова в той же строке, поэтому
ожидаемый dragged edge — `layoutResult.getWordBoundary(dragTargetOffset).end`, а не
произвольный intra-word caret. Target вычисляется от фактически выделенного слова и
ограничивается концом той же строки (`review-round6.patch:1026-1029`). Это не общий
oracle для всех будущих Unicode/RTL случаев; такие случаи остаются в полной матрице.

Вне helper после обоих сценариев также сохраняются проверки неизменных
source/dirty/undo; view-only reissue не должен добавлять text-edit transformation
(`review-round6.patch:1076-1078`, `1128-1147`).

### Воспроизводимая проверка оракула

Mutation-reproducer круга 5 больше не проходит: если вместо drag программно установить
collapsed `TextRange(beforeSelection.end + 1)`, сработает как минимум assertion
`"$label: drag collapsed selection"`. Дополнительные релевантные mutation-контроли:

- сдвинуть `afterSelection.start` — падает fixed-edge assertion;
- оставить selection ненулевым, но остановить dragged edge на другом слове — падает
  exact `expectedDraggedEdge`;
- не синхронизировать `absoluteSelection` после реального drag — падает canonical
  source range assertion;
- сопоставить selection с другим source text — падает visible/source substring
  assertion.

Поскольку одинаковый helper исполняется до и после chunk shifts, усилен не только
повторный тест, но и initial positive control.

## 3. Остальной supplied State feasibility diff

### Same-frame/publicOrigin gate

Новых замечаний к четырём blocking-тестам нет:

- `InputTransformation` использует фактические `originalText`/`originalSelection`, а
  `currentBase` обновляется после accepted selection/edit (`review-round6.patch:1254-1267`,
  `1330-1383`);
- два real `InputConnection.commitText` в одном UI batch проверяют, что второй command
  получил base после первого (`review-round6.patch:1504-1528`);
- post-edit selection и no-net finish → live commit имеют отдельные assertions
  (`review-round6.patch:1530-1568`);
- precomputed-before-finish negative получает `EXTERNAL_OBSERVER → RejectStale` без
  source/dirty/undo mutation (`review-round6.patch:1570-1595`).

Token не захватывается Composition-scoped `onValueChange` lambda: State harness
передаёт в поле заранее созданный `controller.inputTransformation`. Это соответствует
узкому контракту public-origin feasibility, но не заменяет полную State IME-матрицу.

### Source mutation и Compose API

В supplied diff не обнаружено скрытой записи source при view-only scroll/reissue,
private Compose API, reflection или обходного production write-path:

- State source изменяется в `compileVisibleEdit()` после guards и accepted decision
  (`review-round6.patch:1309-1383`);
- `reissueVisibleWindow()` меняет projection и public `TextFieldState` через
  `state.edit`, но не пишет source/dirty/undo (`review-round6.patch:1419-1436`);
- State+Scroll использует public `BasicTextField(state=…, scrollState=…)`,
  `InputTransformation`, `ScrollState`, `state.edit` и Android `InputConnection`;
  внешнего `verticalScroll` и собственного InputConnection нет;
- production `app/`/`core/` код в diff не изменяется; spike-контроллеры находятся под
  `app/src/androidTest`;
- B остаётся отдельным falsification-control, а не fallback для State.

### Отчёт не выдаёт feasibility за Go

Отчёт прямо называет State token+scroll именно feasibility gates и в §9.3 заявляет:
«Это **не Go**» (`review-round6.patch:3130-3134`). Task-контракт содержит то же
ограничение (`review-round6.patch:3177-3183`). ADR и задачи этапов 3–5 в diff не
добавляются. Заголовок отчёта сохраняет общий `DECISION INCOMPLETE`; формулировки
«1/1 PASS» и «54/54» относятся к конкретным прогонам, а не к итоговому Go.

## 4. Обязательная оставшаяся работа — не новый дефект узкого gate

Не выставляются повторные blocker/major за уже признанную незавершённость, но все эти
пункты остаются обязательными фактическими PASS перед любым Go:

1. Полная safe-edit/IME/selection/a11y/visibility/bytes/large-save матрица именно на
   State, включая fold joints, несколько runs, Unicode/RTL, CRLF/BOM/EOF,
   narrowing/empty/all-hidden, copy/cut/paste и stale cases. Legacy
   `VisibleProjectionSpikeController`/`TextFieldValue` результаты не засчитываются как
   State PASS.
2. Gboard и Unexpected Keyboard composing update/commit/cancel на State с реальными
   клавиатурами; существующие real-keyboard тесты в supplied diff используют legacy
   harness и не закрывают эту строку.
3. Числовой memory-budget и сравнение с действующими бюджетами; одного `heapDelta`
   probe недостаточно.
4. Остальные обязательные latency/ANR/autofill проверки, editor guards и полный гейт по
   S-066 §7 и T-385 AC-1…AC-7 с фактическими XML/log и без обязательных SKIP/NOT-RUN.

До их выполнения корректен только **DECISION INCOMPLETE**, независимо от закрытия
этого follow-up без новых дефектов.

## Команда для независимого повтора узкого gate

В рамках ревью не выполнялась:

```bash
. scripts/env.sh
ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.editor.spike.StateTokenFeasibilitySpikeTest,com.example.andromacs.feature.editor.spike.StateScrollProjectionSpikeTest
```

Ожидаемый результат для подтверждения заявленного feasibility — 5/5 PASS, 0 failures,
0 skips. Этот прогон даже при фактическом PASS не изменяет общий verdict в Go.
