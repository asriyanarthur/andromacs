# T-385 — факты и матрица VisibleProjection (спайк, не независимое ревью)

Дата: 2026-12-12. Исполнитель: primary Kimi K3.1 Pro.
**Текущий вердикт: GO — R-REVIEW-IND круг 11, 0 blocker/0 major/0 minor.
Обязательный runtime-контур зелёный: полный legacy+State прогон — 122/122 PASS,
0 failures/errors/skips.** ADR-0027 `accepted` отдельным ADR R-REVIEW-IND круг 2
(0/0/0); T-385 done, следующая задача T-386. Этот файл — воспроизводимый отчёт спайка;
независимые ревью оформляются отдельно.

## 1. Фактическая база Compose

Использованы только локальные артефакты версии **1.10.2** (Compose BOM
`2026.01.01`). `classes.jar` распакованы в `build/spike-t385/`; разбор —
`javap -c -p`, JDK из `scripts/env.sh`.

| Модуль | AAR в Gradle cache | SHA-256 AAR |
|---|---|---|
| foundation-android | `androidx.compose.foundation/foundation-android/1.10.2/b61380798a21b30331d922bffddbcdf978ab78dd/foundation.aar` | `068554eb9901a03ac119fe03d153034911c87d8f3886e69bdc840ac21db16cd0` |
| ui-android | `androidx.compose.ui/ui-android/1.10.2/116d55d9482c8ad477d5bb8fe5ac89706a3984ba/ui.aar` | `e379afb41373cca55dbecebea972ddb61b05daa5073d8e90cf1073967b6c4068` |
| ui-text-android | `androidx.compose.ui/ui-text-android/1.10.2/9c0338d901f366af5b6cd3717d95157fc16765cf/ui-text.aar` | `4707709335fe698525c25f136564a4e9997aa78f4e1a579853e3fef27692d13d` |
| ui-test-junit4-android | `androidx.compose.ui/ui-test-junit4-android/1.10.2/a32cc9921c94f658b20d4eeed15054278784860f/ui-test-junit4.aar` | `cf33db608a1cb9a366a616a88c9f1813344d6609dc519226caefe8c644a4d199` |

Полные выводы: `build/spike-t385/CoreTextFieldKt.javap.txt`,
`TextFieldDelegateCompanion.javap.txt`, `RecordingInputConnection.javap.txt`,
`CoreTextFieldSemanticsModifierNode.javap.txt`, `TextInputServiceAndroid.javap.txt`,
`EditProcessor.javap.txt`, `ValidatingOffsetMapping.javap.txt`.

## 2. Координаты и ограничения legacy BasicTextField(TextFieldValue)

1. `CoreTextField` вызывает `VisualTransformation.filterWithValidation` только для
   отображения; `LegacyTextFieldState.processor` (`EditProcessor`) сбрасывается
   исходным `TextFieldValue`. `TextFieldDelegate.Companion.onEditCommand` делает
   `EditProcessor.apply(commands)` → `inputSession.updateState(...)` →
   `onValueChange(newValue)`. Следовательно, callback кандидата A работает в
   координатах реальной visible строки; у B callback и `EditProcessor` работают
   в raw/исходных offsets, а не в transformed offsets.
2. `TextInputServiceAndroid.createInputConnection` создаёт
   `RecordingInputConnection(state, ...)` из исходного `TextFieldValue`.
   `getTextBeforeCursor/getTextAfterCursor/getSelectedText` вызывают extensions
   непосредственно над этим значением. `commitText`, `setComposingText`,
   `deleteSurroundingText(InCodePoints)` и `setSelection` создают обычные
   `EditCommand`; `OffsetMapping` в этих вызовах не участвует. Для B это означает
   доступ IME к скрытому raw text и скрытым offsets; для A — только к проекции.
3. `CoreTextFieldSemanticsModifierNode.applySemantics` публикует:
   `InputText = value.annotatedString` и `FillableData` из него же (raw/full field);
   `EditableText = transformedText.text`; `TextSelectionRange = value.selection`.
   `ACTION_SET_TEXT`/autofill выполняют `DeleteAllCommand + CommitTextCommand`
   над raw `EditProcessor`; `ACTION_SET_SELECTION` при `traverse=false` переводит
   transformed offsets через `transformedToOriginal`, при `traverse=true` принимает
   raw offsets. `copyText/cutText/pasteText` используют штатный selection manager.
4. `TextLayoutResult` передаётся в IME через
   `TextInputServiceAndroid.updateTextLayoutResult(value, offsetMapping, layout, …)`;
   tap/cursor также проходят `transformedToOriginal`. У B скрытые offsets могут
   отображаться в один transformed joint; у A transformation identity, поэтому
   layout offsets непосредственно соответствуют видимой проекции.
5. `TextInputServiceAndroid.updateState`: selection/composition-only обновление
   вызывает `InputMethodManager.updateSelection`, не `restartInput`; при смене
   текста/selection/composition относительно прежнего внешнего значения возможен
   `restartInputImmediately`. Поэтому спайк обязан не создавать новый текст при
   selection-only echo и отбрасывать stale callback по identity/editCount/version.
6. `ValidatingOffsetMapping` проверяет только диапазоны результата. Он не делает
   неинъективный mapping безопасным и не участвует в командах `InputConnection`.
7. Runtime stack trace подтвердил активный новый legacy-adapter:
   `foundation.text.input.internal.RecordingInputConnection` →
   `LegacyTextInputMethodRequest` → прежний `TextFieldDelegate`. Он использует тот же
   raw `TextFieldValue` для before/after/composing/delete/selection. На API 34+
   `performHandwritingGesture`/`previewHandwritingGesture` идут через
   `HandwritingGestureApi34`; insert вычисляет offset по `TextLayoutResult`, delete —
   диапазон по screen rect, затем создаёт обычный `EditCommand`.
   Полный разбор: `build/spike-t385/FoundationRecordingInputConnection.javap.txt` и
   `HandwritingGestureApi34.javap.txt`.
8. Private/internal Compose API в harness не используются: только публичный
   `BasicTextField`, `TextFieldValue`, semantics и Android `InputConnection`/
   handwriting gestures. Собственный `InputConnection`, LazyColumn и production
   fallback не создаются.

## 3. Red/green контроль

- Red-контроль: `replaceAcrossFoldJoint_revealsAndRejectsWithoutSourceMutation`
  до включения joint-guard дал фактический `IndexOutOfBoundsException` из
  `VisibleProjectionSpikeController.compileEdit` в реальном IME callback
  (`TextFieldDelegate.onEditCommand` ← `RecordingInputConnection.finishComposingText`);
  1/1 FAILED, 0 skipped. Лог: `build/T-385-unsafe-joint-red.log`.
  Первый запуск выявил и исправил compile-only ошибку test harness
  (`layoutResult` private setter), сам по себе red-доказательством не считается.
- Green: joint/selection guards включены до любого source mutation; лог
  `build/T-385-unsafe-joint-green.log`. Полная матрица и последующие
  review-fix прогоны перечислены ниже. Никакой `SKIP`/`NOT-RUN` не считается
  PASS или основанием для Go.

## 4. Реальный контур ввода/a11y

- Эмулятор `andromacs_test`, arm64 API 35, headless; Gboard — установленный
  `com.google.android.inputmethod.latin`, Unexpected Keyboard 2.2.1 установлен из
  официального GitHub release `Julow/Unexpected-Keyboard` только на тестовый AVD.
  APK SHA-256 `14296902591e5e3c8f9040b3fc8a309d0071cd0fa4085c159f1187a48722881d`
  совпал с digest релиза. В проект зависимость не добавлена.
- TalkBack — системный `com.google.android.marvin.talkback/.TalkBackService`;
  проверка ждёт фактический bound service. UiAutomation получает
  `FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES`, interactive windows и not-important
  views; системный permission prompt закрывается отдельно, не считается PASS приложения.
- Handwriting вызывается публичными `InsertGesture`/`DeleteGesture` API 34+ на
  реальном `InputConnection`; результат обязан быть
  `HANDWRITING_GESTURE_RESULT_SUCCESS`, не fallback. Preview delete также проверяется.

## 5. Матрица решения

Общий набор: `build/T-385-spike-final.log`; фактический XML —
`app/build/outputs/androidTest-results/connected/debug/TEST-andromacs_test(AVD) - 15-_app-.xml`.
Ниже каждая строка ссылается на исполняемый тест, а не на предположение.

После исправлений первого/второго/третьего ревью: **49/49 PASS, 0 failures,
0 skipped** — `build/T-385-review-round3-fixes.log` и фактический XML.

| Область S-066/T-385 | Статус | Воспроизводимые тесты |
|---|---|---|
| Вставка/замена, collapsed/forward/backward, Unicode/RTL | PASS | `collapsedForwardBackwardSelectionAndUnicode_stayInsideSourceRun`; `insertAtFoldJoint_usesExplicitAffinityOnBothSides`; `insertAtFoldJoint_endAffinityInsertsBeforeHiddenRun` |
| Backspace/Delete/replace на joints и через runs | PASS | `backspaceAtFoldJoint_revealsAndRejectsBeforeHiddenMutation`; `deleteAtFoldJoint_revealsAndRejectsBeforeHiddenMutation`; `replaceAcrossFoldJoint_revealsAndRejectsWithoutSourceMutation`; `replacementTouchingEitherFoldJointEdge_isRejected`; `secondEditAfterReveal_changesOnlyTheNowVisibleRun` |
| Code-point API, включая surrogate boundary | PASS | `deleteInCodePointsAtFoldJoint_revealsAndRejects`; `deleteInCodePointsAfterEmoji_removesWholeEmojiOnly` |
| IME before/after, composing update/commit/cancel, no-net text, composing region | **PARTIAL / DECISION INCOMPLETE**: real InputConnection API PASS, но реальная composing-сессия клавиатуры НЕ получена | `realInputConnection_seesOnlyVisibleTextAndSupportsCompositionCommit`; `compositionCancel_restoresBaseAndAppliesDeferredVisibilityWithoutEdit`; `compositionWithNoNetText_doesNotCreateDirtyOrUndo`; `setComposingRegionWithoutTextChange_defersVisibilityAndFinishAppliesIt` |
| Late callback после cancel/reveal, включая после принятой правки и deferred visibility | PASS | `lateCompositionCallbacksAfterCancelWithoutVisibilityChange_areRejected`; `stalePreRevealCallbackAfterAcceptedEdit_cannotDeleteHiddenSource`; `lateCallbackAfterCancelFollowingAcceptedEdit_isRejected`; `lateCallbackAfterCancelWithDeferredVisibility_isRejected`; `lateCallbackAfterNoNetFinish_isRejected` — единая monotonic projection.version, включая terminal no-net finish |
| Hardware Backspace/Forward Delete | PASS | `hardwareBackspace_insideRunPreservesHiddenBytes`; `hardwareForwardDelete_insideRunPreservesHiddenBytes` |
| Tap, long-press, drag и настоящие handles | PASS | `tapLongPressAndDrag_useVisibleCoordinates`; `SelectionHandleProjectionSpikeTest.selectionHandleDrag_usesVisibleProjectionOffsets` |
| Copy/cut/paste с exact assertions | PASS | `copySelection_clipboardContainsOnlyVisibleText` (`"\nbody\n"`); `cutAcrossFoldJoint_rejectsAndPasteAfterRevealUsesVisibleClipboardText` (exact source + clipboard) |
| Semantics/autofill, SET_TEXT/SET_SELECTION, visible TextLayoutResult | PASS | `semanticsExposeOnlyProjection_andLayoutUsesVisibleOffsets` (включая `FillableData`); `semanticsSetTextAcrossFoldJoint_isRejectedThenWorksAfterReveal`; `semanticsSetSelection_forwardAndBackwardMapWithoutTextReissue` |
| Gboard / Unexpected Keyboard real keys | PASS — direct commit, composition=null | `gboardRealKey_commitUsesVisibleCoordinates`; `unexpectedKeyboardRealKey_commitUsesVisibleCoordinates` (2 commit); `gboardRealKeySequence_commitAndSpaceUseVisibleCoordinates`; `gboardRealDelete_cancelsLastCommitWithoutHiddenInput` |
| Наблюдаемый restart/selection echo | PASS | `selectionStorm_realComposeInputDoesNotRestartServedConnection` — явный restartInput меняет observable, затем 20 selection updates + внешняя пауза оставляют его неизменным |
| TalkBack и реальный ACTION_SET_TEXT | PASS | `talkBackAccessibilityTree_hasNoHiddenTextAndSetTextIsRejected` (bound service обязателен) |
| Handwriting insert/delete + preview | PASS | `handwritingInsertGesture_usesVisibleLayoutAndPreservesHiddenText`; `handwritingDeleteAtFoldJoint_previewThenRevealReject`; baseline захвачен ДО preview; result=SUCCESS |
| Identity/editCount/projection, stale и selection-only echo | PASS | `staleCallbackAndSelectionEcho_cannotWriteOrRestartContent`; lambda захватывает выданную projection |
| Fold/unfold/reveal/window/narrowing и byte bounds | PASS | `foldUnfoldWindowShiftAndHiddenReveal_areViewOnly`; `narrowingBegvEgv_editCannotChangeOutsideText`; `narrowingBegvAndEgv_insertionsUseExplicitAffinityWithoutOutsideMutation`; `targetedHiddenMatchReveal_doesNotRevealSecondHiddenRange`; `bomCrlfEofEmptyAndAllHidden_keepExactSourceOutsideEdit` |
| Canonical selection на joint | PASS | `visibleSelectionEndingAtJoint_hasCanonicalRangeWithoutHiddenExpansion` — forward/backward, без скрытого расширения |
| 400 КиБ и ≥1 МБ giant fold, open/save | PASS | `large400kFixture_giantFoldedSubtree_hasSmallFieldAndEditableSource`; `syntheticMegabyte_giantFoldedSubtree_noBinderOverflowAndNoHiddenSemantics`; ввод, selection, internal ScrollBy, fold/window и **EditorViewModel.load → onTextChanged → save** с полным byte-array comparison |
| B — falsification-control, не решение | PASS (unsafe подтверждён) | `semanticsAndAutofill_keepRawHiddenTextDespiteVisibleEditableText`; `realInputConnection_readsAndComposesHiddenRawTextAtVisibleJoint`; `hardwareDeleteAtVisibleJoint_deletesHiddenRawCharacter`; `rawSelectionInsideFold_isAnInvisibleCaretAtTheSameTransformedOffset` |

Реальные Gboard/UK в текущем контуре отправляют direct commit с
`composition=null`; это не закрывает строку composing update/cancel. Ручной
`closeConnection + controller.cancelComposition()` доказывает только модельный путь.
По M-1 второго ревью обязательная реальная composition/cancel строка остаётся
**NOT-RUN / decision incomplete**, а не PASS.

Важный integration-факт: внешний `Modifier.verticalScroll` на legacy поле в спайке
ломал координаты SelectionHandle popup. Без него internal scroller и публичный
`ScrollBy` проходят large-file проверку, а системный swipe по реальной handle меняет
selection. Возврат внешнего modifier без отдельного popup regression запрещён;
см. [testing-flaky §46](../testing-flaky.md).

Прочие факты:
- `./gradlew :core:editor:test :app:testDebugUnitTest` — core **481/481**, app
  **1346/1346**, 0 failures/skips; `build/T-385-unit-final.log` + XML.
- `scripts/check.sh` — SUCCESS (`build/T-385-check.log`).
- Maestro `00,90` PASS, standalone `check-90 emulator-5554` FAIL=0 после
  environmental adb-offline retry (testing-flaky §44); логи
  `build/T-385-maestro-90.log`, `build/T-385-check-90.log`.
- Perf logcat — `build/T-385-perf.log`. В выполненных тестах 0 skipped;
  обязательные B-2 (state+scroll), B-3 (memory) и real-composing проверки
  остаются `NOT-RUN / decision incomplete`.

## 6. Large-file факты

- Фикстура: 409 237 байт (путь на AVD `/data/local/tmp/andromacs-t385-large-400k.org`).
  Cold commit 512 мс; следующие 4 — 133/134/133/133 мс. Поле после правок — 58
  символов; heap delta +3 519 344 байта в этом прогоне (GC-noisy факт, не бюджет).
- Synthetic giant subtree: исходник ≥1 МиБ; cold 517 мс, warmed 149/164/137/149/151 мс.
  Поле 1046 символов, полный source после правок 1 156 048 байт; FATAL/ANR/binder
  overflow нет, hidden body отсутствует в `InputText`; `FillableData` отдельно
  проверен на folded harness выше.
- Тот же AVD после холодного restart, `EditorMultiCursorPerfTest`: single avg 236 мс,
  max 282 мс; mc100 avg 272 мс. Warmed A 137–164 мс ниже single baseline;
  cold не приводит к ANR. Холодные значения включают Compose instrumentation +
  ожидание кадров, не только чистый compiler. Guards: 134/134 PASS, 0 skipped,
  `build/T-385-editor-guards-cold.log`; повтор после review-fix —
  `build/T-385-editor-guards-final.log`, тоже 134/134, 0 skipped.

## 7. Историческая legacy-граница — DECISION INCOMPLETE

Ниже зафиксирована граница legacy `TextFieldValue`; фактические State token/scroll
результаты следующего круга — в §9. Независимый R-ARCH (2026-12-12) не принял Go
и не объявил технический No-Go для всей матрицы:

- Зелёная legacy-матрица доказывает projection/edit safety с **внутренним**
  scroller BasicTextField, но legacy API не даёт публично читать/менять его
  `ScrollState`. `ScrollBy` сам по себе не сохраняет текущий чанковый offset/anchor
  алгоритм ADR-0020.
- Внешний `verticalScroll`, нужный текущему EditorScreen, имеет воспроизведённый
  native-handle popup defect. Убрать его, не заменив читаемый offset, нельзя.
- Следующий обязательный спайк — **тот же кандидат A с public
  `BasicTextField(TextFieldState, scrollState = …)`**, без внешнего scroll modifier.
  Это не drop-in: editing/composition/selection/highlight adapters и вся IME/a11y
  матрица повторяются на state overload.
- Блокирующий тест следующего круга:
  `stateInternalScroll_chunkShiftThenRealHandleDrag_preservesProjectionAndAnchor`:
  ≥1 МиБ + giant fold + многоэкранный visible text; swipes через chunk thresholds,
  single-flight + тот же absolute visual anchor после counter-scroll, real handles
  после scroll/chunk, deferred shift при composition, неизменные source/dirty/undo.

Первое R-REVIEW-IND — [NO-GO 1 blocker/5 major](T-385-visible-projection-review.md).
B-1, M-1…M-3 получили реализацию/точные guards выше; M-4 получил real save,
  latency assertions и large FillableData, но **отдельный memory budget остаётся
  открытым**; M-5 закрыт этим отчётом. Требуется повторное независимое ревью
  нового diff. Это не меняет R-ARCH
`decision incomplete` и не является Go.

Второе R-REVIEW-IND — [NO-GO 3 blocker/2 major/2 minor](T-385-visible-projection-review-round2.md).
Единый monotonic version, два stale-repro + deferred variant, clipboard sentinel,
preview counters и restart positive control добавлены; текущий набор 48/48 PASS.
M-1 (реальная composing клавиатура) остаётся NOT-RUN; B-2 (state+scroll) и B-3
(memory budget) остаются открытыми. Требуется третье независимое ревью.

Третье R-REVIEW-IND — [NO-GO 4 blocker/0 major/1 minor](T-385-visible-projection-review-round3.md).
Terminal no-net finish инвалидирует версию; regression `lateCallbackAfterNoNetFinish_isRejected`
зелёный. Противоречие «0 skipped» vs обязательные NOT-RUN устранено. Нужно четвёртое
независимое ревью.

Четвёртое R-REVIEW-IND — [DECISION INCOMPLETE 3 blocker/1 major](T-385-visible-projection-review-round4.md).
B-1/B-2/B-3 остаются обязательными NOT-RUN. Дополнительный M-1: captured `issued`
может отбросить легитимный same-frame callback, но простой late commit после no-net
finish имеет идентичные token/text shape. Эвристика «разрешить insertion» обратно
сломала бы stale guard, поэтому требуется R-ARCH по публичной session identity,
а не патч допущения.

## 8. Финальный R-ARCH по M-1

Legacy captured-token протокол — **технический No-Go при текущем контракте**.
`compose → finish → live commit X` и `compose → precompute X → finish → stale X`
могут иметь одинаковые token/base/candidate/state. `TextFieldValue/onValueChange`
не даёт session identity, generation или acknowledgement. Ack/recomposition, timing,
diff shape и restartInput не являются provenance. Safe default — fail-closed; никаких
insertion whitelist/timing heuristic.

State+ScrollState **не считается token-model решением по сигнатуре**. Сначала нужен
минимальный feasibility gate, а не полный port:
`(projectionToken, publicOrigin, baseValue, candidate) → Accept | RejectStale | RevealReject`.
Положительные real-IC traces: два commit `bABody`, post-edit selection и no-net→`Z`.
Отрицательный trace: candidate precomputed до finish, доставлен после него в том же UI
batch без мутации. Сначала доказать, что positive/negative traces различимы публичным
origin; затем — chunk/anchor/handle gate и полная матрица. Если State тоже не различает
их, State token model — No-Go при текущем контракте.

До фактического PASS этого public пути **Go, ADR и задачи этапов 3–5 запрещены**.
Outline не восстанавливается; B/C не подставляются.

## 9. State/publicOrigin и ScrollState feasibility gates (2026-12-12)

Два следующих blocking-gate выполнены на отдельных test-only классах; production
и legacy harness не переключены на эксперимент.

### 9.1 Same-frame token gate — 4/4 PASS

`StateTokenFeasibilitySpikeTest` использует только public `TextFieldState`,
`InputTransformation`, `TextFieldBuffer.originalText/originalSelection`, `state.edit`
и real AndroidComposeView `InputConnection`:

- `stateSameFrameCommits_afterAcceptedEdit_areBothAccepted`: оба commit `A`/`B` в
  одном UI batch приняты; второй transformation получает фактический base после `A`;
  source `bABody`, ровно два undo, скрытый `SECRET` сохранён.
- `stateSameFrameSelection_afterAcceptedEdit_isNotLost`: post-edit selection принят
  без recomposition/wait между командами.
- `stateSameFrameCommit_afterNoNetFinish_isAccepted`: `setComposingRegion → finish →
  live commit Z` принят с public origin `INPUT_TRANSFORMATION`.
- `statePrecomputedCandidate_afterNoNetFinish_isRejectedWithoutSourceMutation`: та же
  candidate shape `Z`, сохранённая до finish и доставленная после него вне public
  transformation, получает `EXTERNAL_OBSERVER → RejectStale`; source/state/dirty/undo
  неизменны. Это paired provenance-control, а не эвристика по insertion/timing.

Лог: `build/T-385-state-token-gate.log`; итоговый общий XML — общий с §9.3.

### 9.2 State+ScrollState chunk/anchor/handle gate — 1/1 PASS

`StateScrollProjectionSpikeTest.stateInternalScroll_chunkShiftThenRealHandleDrag_preservesProjectionAndAnchor`
проверяет source ≥1 МиБ с giant hidden body и многоэкранной видимой частью:

- public internal `ScrollState` у state overload, без внешнего `verticalScroll`;
- реальные swipe вниз/вверх пересекают минимум три forward chunk threshold и один
  backward; каждый programmatic reissue идёт через public `state.edit`;
- source-offset + pixel-within-line anchor совпадает после counter-scroll с допуском
  2 px; single-flight повтор отклонён; counter-scroll выполняется по новому layout;
- активный composition region сохраняет исходный threshold/anchor и автоматически
  возобновляет ровно один shift после `finishComposingText`; counter-scroll выполняется
  по новому layout без нового swipe/polling;
- real selection-handle drag имеет отдельный initial positive control и повтор после
  chunk shifts; assertions проверяют ненулевое выделение, неподвижный anchor-край,
  word-snapped dragged visible edge, exact canonical source range и равенство
  выделенного visible/source текста; source/dirty/undo неизменны;
- `InputText` и `FillableData` равны текущему окну и не содержат hidden body;
- view-only reissue не создаёт text-edit transformation или undo.

При разборе harness найден environmental/test-geometry нюанс: `TextLayoutResult`
даёт content Y, поэтому global handle/tap координаты требуют вычитания
`ScrollState.value`; крупный +12.dp handle offset попадал в системный popup. В тесте
используется фактический anchor у курсора и positive control до scroll. Это не production
fallback и не отдельный selection-stack.

Лог: `build/T-385-state-scroll-gate.log`.

### 9.3 Общий регресс и оставшаяся граница

Общий набор legacy 49 + State 5: **54/54 PASS, 0 failures, 0 skipped**, XML
`app/build/outputs/androidTest-results/connected/debug/TEST-andromacs_test(AVD) - 15-_app-.xml`,
лог `build/T-385-state-feasibility-matrix.log`.

Дополнительные гейты этого круга:

- JVM core **481/481**, app **1346/1346**, 0 failures/skips
  (`build/T-385-state-unit.log` + XML); `scripts/check.sh` — Result: SUCCESS
  (`build/T-385-state-check.log`).
- Существующие editor guards **134/134**, 0 failures/skips
  (`build/T-385-state-editor-guards.log` + connected XML).
- Maestro `00,90` — PASS=2/FAIL=0; встроенный check-90 — FAIL=0
  (`build/T-385-state-maestro-90.log`). Standalone check-90 сначала получил известный
  environmental `device offline` при adb restart (testing-flaky §44), повтор —
  **FAIL=0** (`build/T-385-state-check-90-retry.log`).

Пятое R-REVIEW-IND — [DECISION INCOMPLETE, 1 blocker/1 major](T-385-visible-projection-review-round5.md):
B-1 (deferred request терялся) исправлен сохранением threshold/anchor, автоматическим
resume после finish и counter-scroll по новому layout; M-1 (слабый handle oracle)
исправлен exact fixed-edge/word-boundary/canonical-source assertions. После правок
State scroll gate 1/1 (`build/T-385-state-scroll-review-fixes.log`) и общий набор
54/54 повторно зелёные. Follow-up
[R-REVIEW-IND круг 6](T-385-visible-projection-review-round6.md) — **0 blocker/0 major/
0 minor**: оба исправления подтверждены, новых дефектов узкого State gate не найдено.
Общий вердикт остаётся DECISION INCOMPLETE из-за обязательной оставшейся матрицы.

Это **не Go**: State пока имеет только минимальные token/scroll adapters, а не повтор
всей safe-edit/IME/a11y/large-save матрицы. Обязательные real-keyboard composing
update/commit/cancel и числовой memory-budget остаются NOT-RUN. Следующий круг —
полная State-матрица и эти два бюджета, затем связанные editor guards и повторное
R-REVIEW-IND. ADR/этапы 3–5 по-прежнему запрещены; Outline не восстанавливать.

## 10. Полная State-матрица, real composing и memory gate (2026-12-12)

Добавлены test-only `StateVisibleProjectionSpikeHarness/Test`,
`StateRealImeProjectionSpikeTest` и `StateProjectionMemorySpikeTest`. Production,
зависимости и write-path не изменялись. State-адаптер использует только public
`InputTransformation`, `TextFieldState`, `state.edit`, `ScrollState` и `snapshotFlow`:
transformation связывает фактические same-frame `originalText/originalSelection` в
цепочку live-команд, а public observer читает `state.composition` и компилирует ровно
один терминальный source edit. Внешне доставленный candidate остаётся
`EXTERNAL_OBSERVER → RejectStale`.

### 10.1 Матрица и реальный ввод

- Полная State safe-edit/IME/a11y/visibility/bytes/large-save матрица — **50/50 PASS**;
  State real IME/a11y/handwriting/Compose-key — **11/11 PASS**; stage-paired memory —
  **2/2 PASS**. Вместе с token 4/4 и scroll 5/5 это **72 State-проверки**. Общий
  legacy+State прогон — **122/122 PASS, 0 failures/errors/skips**,
  `build/T-385-full-spike-matrix-round10-fixes.log` + сохранённый XML.
- После финального уточнения trace origin и исправлений круга 7 затронутые State
  классы повторены: State+legacy edit harness **87/87**
  (`build/T-385-review-round10-fixes.log`), real IME 11/11 и memory 2/2;
  итоговый общий набор — 122/122.
- Gboard English/Unexpected Keyboard direct commit, Gboard delete, selection-storm,
  TalkBack ACTION_SET_TEXT и оба handwriting gesture повторены именно на State.
  Для обязательной настоящей composing-сессии тест идемпотентно включает Korean
  (두벌식) через настоящий Gboard Settings на disposable AVD и делает raw touch по
  клавишам. Последовательность ㅂ → 바 → 박 даёт минимум два composing update:
  source/dirty/undo остаются неизменными, visibility отложена. Space завершает ввод
  ровно одним source edit/undo; delayed candidate отклонён, следующий ㅋ принят.
  Отдельный cancel через реальные Delete возвращает 바 → ㅂ → base: ноль source
  edits/undo, deferred visibility применяется, следующий live ввод принят.
  Логи — `build/T-385-state-real-composing-korean-commit-pass.log`,
  `build/T-385-state-real-composing-korean-cancel.log`, финальный класс —
  `build/T-385-state-real-ime-after-clamp.log`. На свежем `pm clear` Gboard тест
  дополнительно ждёт фактический `Opening pack for language ko`, чтобы не принять
  commit-only fallback до загрузки HMM за composing; оба fresh сценария PASS —
  `build/T-385-state-real-composing-fresh-pack-ready-v2.log` и
  `build/T-385-state-real-composing-fresh-cancel-pack-ready.log`.
- Unexpected Keyboard 2.2.1 не публикует Android composition. Владелец принял
  capability-уточнение AC-3: помимо direct commit, real Compose + e + ' даёт `é`
  ровно одной правкой, повторный Compose отменяет IME-internal последовательность
  без правки; оба пути сохраняют SECRET и не выдаются за Android composing session
  (`stateUnexpectedKeyboardComposeSequence_commitOnlyPathPreservesHiddenSource`,
  `stateUnexpectedKeyboardComposeSequence_cancelMakesNoSourceEdit`).
- Real-keyboard круг выявил новый краевой случай: если deferred visibility скрывала
  логический caret, следующий отдельный IME Space мог быть перенаправлен в начало
  проекции. Исправление выбирает ближайшую видимую границу и помечает clamp; первая
  следующая текстовая команда делает reveal+reject до source mutation, а explicit
  selection очищает clamp. Регресс
  `stateEditAfterVisibilityClamp_revealsAndRejectsInsteadOfRedirectingCaret` и обе
  реальные Korean-сессии зелёные.
- R-REVIEW-IND круг 7 нашёл ещё два дефекта. **B-1:** pending commit с token N мог
  пройти после view-only reissue N+1 и записать source до post-check. Теперь первый
  queued token сверяется с внешней generation, а `compileVisibleEdit` до mutation
  требует текущие projection/base/source; следующие same-frame команды остаются
  принятыми через base-chain. Регресс
  `statePendingCommit_beforeObserverThenProjectionReissue_isRejectedBeforeMutation`
  получает RejectStale без исключения/source edit. **B-2:** chunk shift всегда ставил
  selection Zero; теперь canonical absolute selection clamp'ится в новый source window
  с сохранением направления и байт-в-байт совпадает, когда run сохранён. Регресс
  `stateChunkShifts_preserveRetainedCanonicalSelectionForwardBackwardAndDeferred`
  покрывает forward, backward и deferred resume. Добавлен также accepted forward
  replacement целиком внутри одного run; connected-команда контракта содержит все
  State classes.
- R-REVIEW-IND круг 8 закрыл ещё три границы. Pending transformation хранит public
  original `state.composition`: даже если observer видит только terminal State,
  composing suffix компилируется один раз, empty commit — нулём edits, а легитимный
  direct prefix сохраняется отдельной логической правкой. Регрессы —
  `stateSameFrameCompositionCommit_isSingleEditAndAppliesDeferredVisibility`,
  `stateSameFrameCompositionEmptyCommit_isCancelWithoutDirtyOrUndo` и
  `stateSameFrameDirectEditThenCompositionCommit_preservesBothLogicalEdits`.
  Reversed selection больше не переворачивается при chunk reissue; обе directional
  матрицы покрывают forward/backward/deferred shifts. Selection вне следующего
  chunk fail-closed отклоняет shift, поэтому следующий ввод остаётся в исходной
  позиции, а не перенаправляется в clamped edge. Наконец, `sourceToVisible`
  обрабатывает `sourceEndExclusive` каждого run; round-trip и same-visible reissue
  сохраняют forward/reversed selection на не последнем run.
- R-REVIEW-IND круг 9 подтвердил необходимость единого пути независимо от observer
  scheduling. `prepareCompositionBase` теперь используется и при observer внутри
  composition, и при terminal conflation: direct prefix сначала становится ordinary
  edit, composing suffix — отдельной атомарной правкой; manual cancel восстанавливает
  base ПОСЛЕ prefix, поэтому committed `A` не теряется. Regressions проверяют оба
  timing, nonempty commit, cancel и следующий live key. Аварийный
  `reissueCurrentProjection` больше не имеет собственного unsafe mapping: directional
  affinity и сохранение порядка концов совпадают с обычным visibility reissue.
  Реальные stale callback tests требуют неизменных source/edit/undo и точных
  forward/reversed selection на границе непоследнего run.
- R-REVIEW-IND круг 10 нашёл скрытый delete при сохранённой END-affinity. Теперь
  insertion — единственный путь, где joint affinity выбирает сторону. Непустой
  deletion/replacement обязан целиком принадлежать одному containing run; оба source
  offset вычисляются арифметически из этого run и сохраняют длину visible diff.
  Поэтому Backspace `[7,8)` удаляет только source `b`, а не `SECRET\nb`. В State и
  legacy `nextProjection` и candidate consistency проверяются до присваивания source,
  editCount, dirty или undo; post-mutation guard больше не является линией защиты.

### 10.2 Числовой memory-budget S-029 §6/AC-6

Канонический oracle — stage-paired editor-attributable retained heap и PSS в том
же процессе. После одного cold warmup выполняются **пять measured циклов**. Baseline
— короткий prefix того же документа с той же visible-геометрией; он выполняет те же
open, typing, selection, rendered fold/unfold, scroll и точный save, что и large.
Large source создаётся только после baseline, pre-edit String/expected save bytes не
удерживаются в settled-замере. Каждый stage сохраняет before → continuous max-during
(monitor 5 мс) → immediately-after → три settled-after-GC samples. По принятому
владельцу протоколу budget — `median(large − sameStageBaseline) ≤ 3 × sourceBytes`.

| Сценарий | Source bytes | Бюджет 3× | Median heap open | Median heap save | Median PSS диапазон по stages | Вердикт |
|---|---:|---:|---:|---:|---:|---|
| 400 КиБ giant fold | 409 237 | 1 227 711 | **393 216** | **393 216** | 360 448…458 752 | PASS |
| ≥1 МиБ giant fold | 1 156 038 | 3 468 114 | **1 142 784** | **1 138 864** | 1 175 552…1 323 008 | PASS |

PSS измеряется public `Debug.getPss()` с явным KiB→bytes. Все raw positive/negative
deltas и baseline spread опубликованы. 5/5 либо воспроизводимое 4/5 превышение при
малом baseline spread — FAIL; paired median выше budget — тоже FAIL. В финальном
прогоне **все 12 stage PSS verdicts — paired-median PASS**; единичные emulator
outliers остаются видимыми и не становятся отдельным per-sample бюджетом по явному
решению владельца. Transient peaks не получили выдуманный лимит, но обязательны как
артефакты: каждый stage возвращается к settled heap в бюджете, paired heap/PSS не
имеют монотонного роста между циклами.

Полные baseline/large before/peak/after/settled серии, paired summaries и PSS verdicts
— `build/T-385-state-memory-stage-paired-final-probes.log`; 2/2 входят в общий
122/122. Абсолютный PSS не используется как критерий согласно S-029/ADR-0020.

### 10.3 Остальные обязательные гейты

- JVM `:core:editor:test :app:testDebugUnitTest` — core **481/481**, app
  **1346/1346**, 0 failures/skips (`build/T-385-state-full-unit.log` + XML),
  `scripts/check.sh` — **Result: SUCCESS** (`build/T-385-round8-check-final.log`).
- Существующие editor guards — **134/134 PASS, 0 failures/skips**
  (`build/T-385-state-full-editor-guards.log` + XML).
- Maestro `00,90` — **PASS=2/FAIL=0**, встроенный check-90 FAIL=0
  (`build/T-385-state-full-maestro-90.log`). Standalone check-90 повторил известный
  environmental `device offline` при adb restart (testing-flaky §44); повтор —
  **FAIL=0** (`build/T-385-state-full-check-90-retry.log`).

Все авторские обязательные проверки выполнены без SKIP/NOT-RUN. Независимый круг 11
дал **GO 0/0/0**, ADR-ревью круг 2 — **ACCEPT 0/0/0**. ADR-0027/DECISIONS accepted,
T-385 done; production-возобновление — T-386. Outline не восстанавливается.
