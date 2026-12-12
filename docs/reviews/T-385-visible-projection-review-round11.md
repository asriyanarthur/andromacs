# T-385 — независимое ревью, круг 11

- **Дата:** 2026-12-12
- **Роль:** R-REVIEW-IND
- **Вердикт:** **GO**
- **Дефекты:** **0 blocker / 0 major / 0 minor**

## 1. Входы и границы проверки

Проверены ровно три заданных входа:

1. `docs/specs/S-066-editor-only-org-buffer.md`;
2. `docs/tasks/T-385-visible-projection-spike.md`;
3. `build/review-t385/review-round11.patch` (5970 строк, весь диапазон).

HANDOFF, авторский отчёт, предыдущие ревью, логи/XML и иные файлы не открывались. Тесты и команды не запускались. Фактические результаты прогонов ниже приняты из раздела «Фактические артефакты и результаты круга 8» и «Точка возобновления» task-контракта; самостоятельная проверка в этом круге — статическая.

Проверяются AC-1…AC-7 именно **T-385**, а не финальные продуктовые AC M87. Отсутствие production-интеграции, ADR и задач этапов 3–5 до этого вердикта соответствует контракту спайка.

## 2. Итог по критическим инвариантам

### 2.1 Non-empty diff закреплён за containing run

В обоих полных адаптерах исправление реализовано по координатам, а не только пост-проверкой:

- **State:** `StateVisibleProjectionSpikeHarness.kt`, `compileVisibleEdit`, patch lines 3283–3293. Для non-empty diff единственный containing run выбирается через `singleOrNull`; оба source offset вычисляются арифметически из этого же run:
  `editedRun.sourceStart + (oldStart/oldEnd - editedRun.visibleStart)`.
- **Legacy:** `VisibleProjectionSpikeHarness.kt`, `compileEdit`, patch lines 4960–4972 — та же схема с независимыми `sourceStart`/`sourceEnd` из containing run.

Таким образом `jointAffinity` не участвует в выборе source-границ удаления/замены. Дополнительно проверяются порядок и точное равенство source/visible длин удаляемого диапазона.

Регрессионные оракулы невакуумны:

- `stateBackspaceAtSecondRunStart_afterEndAffinity_doesNotDeleteHiddenSource` (patch lines 4096–4111);
- `backspaceAtSecondRunStart_afterEndAffinity_doesNotDeleteHiddenSource` (patch lines 5664–5679).

Оба после END affinity переносят caret в начало второго run, выполняют реальный `deleteSurroundingText(1, 0)` и требуют точный результат `…SECRET\nody…`, один undo, отсутствие исключения и сохранение `SECRET`. Старый вариант со скрытым удалением либо post-guard exception этими проверками не маскируется.

### 2.2 Affinity используется только для insertion

- **State:** patch lines 3276–3282.
- **Legacy:** patch lines 4948–4959.

Только ветка `oldStart == oldEnd` вызывает `sourceRunAtVisible/visibleToSource` с `jointAffinity`. START вставляет в начало второго run, END — в конец первого; обе стороны проверены точными source/visible assertions (`stateInsertAtFoldJoint_usesExplicitStartAffinity`, `stateInsertAtFoldJoint_endAffinityInsertsBeforeHiddenRun` и legacy-аналоги).

Backspace/Delete/replace на joint и touching-joint selections по-прежнему завершаются `revealAndReject`; source/dirty/undo остаются неизменными. Повтор после reveal имеет отдельный позитивный тест.

### 2.3 Projection/candidate guards завершаются до source/dirty/undo mutation

- **State:** сначала строятся `newSource`, `newRanges`, `nextToken`, `nextProjection` и выполняется `check(candidate.text == nextProjection.visibleText)` (patch lines 3295–3316). Только затем — присваивания `source`, `editCount`, `dirty`, `undoCount`, `currentToken`, `projection` (lines 3318–3323).
- **Legacy:** аналогично `newSource`/`newRanges`/`nextProjection` и candidate check идут на lines 4974–4991, а source/editCount/dirty/undo/projection mutations — только на lines 4992–4999.

Следовательно, исключение или рассогласование candidate не оставляет частично изменённые source/dirty/undo. Отдельный pre-guard stale reissue тест (`statePendingCommit_beforeObserverThenProjectionReissue_isRejectedBeforeMutation`) дополнительно требует отсутствия exception и нулевые editCount/undo после отклонения.

`StateTokenFeasibilitySpikeTest` остаётся намеренно минимальным public-origin/token gate, как прямо оговорено контрактом; доказательство полного safe-edit пути выше относится к полному State-адаптеру, а не подменяется четырьмя token-тестами.

## 3. Регрессионная проверка смежных механизмов

### Composition, direct prefix, cancel

- State observer разделяет tentative composition и source mutation: `observeComposition` не меняет source/dirty/undo/projection (patch lines 3066–3075).
- `prepareCompositionBase` компилирует ordinary direct prefix до установки atomic composing base (lines 3077–3128). Это сохраняет два логических edit/undo при direct commit → composing → commit.
- Commit/cancel/no-net finish обрабатываются в `observeWithoutComposition`; no-net terminal generation повышает projection version без dirty/undo (lines 3140–3167, 3496–3499).
- `cancelComposition` восстанавливает именно сохранённые base/baseValue, затем применяет deferred visibility (lines 3384–3403).

Покрыты и позитивные, и негативные ветки: same-frame composition commit, direct edit + composition в одном кадре, direct prefix перед наблюдаемой composition, survive-cancel, empty commit/cancel, late candidate после cancel/no-net finish. Реальные Gboard Korean update/commit/cancel имеют exact source/editCount/undo assertions и последующий live key как positive control. UK проверяет именно заявленный commit-only Compose `é` и отмену повторным Compose без ложного Android composition PASS.

### Stale reissue и selection

- Первый queued token сравнивается с внешним поколением, а последующие same-frame команды связываются через `base == publicValue` и `base.text == projection.visibleText` (patch lines 3183–3214).
- `reissueCurrentProjection` сохраняет направление selection и выбирает разные affinity для start/end reversed range (lines 3462–3488).
- Forward/reversed selection на non-last run end проверены отдельно для same-projection reissue и stale reissue (patch lines 4477–4527).
- Selection-only значения не создают content reissue; real IME selection storm содержит explicit `restartInput` positive control и затем требует неизменный served connection.

Оракулы не ограничиваются «не упало»: проверяются точные абсолютные диапазоны, направление, substring visible/source, editCount/contentReissueCount и отсутствие source mutation.

### Chunk/window guards

`StateScrollProjectionSpikeController.beginShift` до reissue проверяет оба направленных absolute-selection endpoint в целевом source window и fail-closed отклоняет shift, а не коэрсит caret к чужому краю (patch lines 2042–2068). Есть отдельные collapsed/region outside-chunk тесты с последующим commit, доказывающим, что edit остался в исходной позиции.

Forward/backward/deferred shifts сохраняют направление selection. Основной scroll gate использует реальные swipe через несколько chunk thresholds, single-flight rejection, counter-scroll ровно один раз, exact source anchor + pixel tolerance и реальный selection-handle drag с exact visible word boundary и canonical source selection. Semantics/FillableData сравниваются с текущим видимым state, source/dirty/undo остаются неизменными.

### Stage-paired memory

`StateProjectionMemorySpikeTest` соответствует уточнению владельца:

- один cold warmup и пять measured paired baseline→large циклов (patch lines 878–997);
- baseline исполняет те же open/typing/selection/fold-unfold/scroll/save stages;
- before/peak/immediatelyAfter/settled и raw heap/PSS публикуются для каждого stage;
- paired heap/PSS deltas и median summaries печатаются без удаления positive/negative outliers (lines 981–1023);
- median heap ограничен `0..3×file`; PSS имеет paired-median budget и явный reproducible 5/5 или 4/5 fail guard (lines 1036–1062);
- continuous peaks собираются отдельным monitor, но искусственного transient peak limit нет;
- paired monotonic-growth leak assertions присутствуют (lines 1024–1033).

Серии не сводятся к одному итоговому «PASS»: raw deltas/spreads и verdict каждого stage сохраняются в probe output.

## 4. AC-1…AC-7 T-385

| AC | Статический результат |
|---|---|
| **AC-1 — artifacts/API** | **PASS по совокупности входов.** Task фиксирует разбор локальных Compose/foundation/ui-text 1.10.2 AAR и фактические `javap` для CoreTextField, RecordingInputConnection, semantics, EditProcessor, handwriting и State internals. В diff IME/semantics получают видимый State text; candidate B отдельно доказывает утечку raw `InputText`. Private Compose API в решении не обнаружены. |
| **AC-2 — safe edits** | **PASS.** Insert/replace, forward/backward selection, оба joint, cross-run reject/reveal/retry, hardware и code-point deletion, Unicode, clipboard, empty/all-hidden и narrowing покрыты exact source/visible/dirty/undo assertions. Исправленный containing-run путь указан выше. B остаётся отдельным deliberately unsafe control. |
| **AC-3 — IME/selection** | **PASS.** В diff есть реальные Gboard/UK/TalkBack/handwriting paths, composing update/commit/cancel, direct commit-only UK Compose и cancel, same-frame token positive/negative gates, taps/drag/handles, semantics SetText/SetSelection и stale/restart guards. Task фиксирует fresh Korean pack-ready PASS и UK Compose commit/cancel PASS; обязательные строки не заменены SKIP. |
| **AC-4 — visibility/bytes** | **PASS.** Fold/reveal/view shift не меняют source/dirty/undo; active composition deferral есть в whole и scroll State harness. BOM/CRLF/final/no-final newline, narrowing BEGV/EGV, empty/all-hidden, targeted reveal и exact save через существующий `EditorViewModel` покрыты. Decoration рисуется отдельно и не входит в field text. |
| **AC-5 — large/perf/memory** | **PASS.** 400 КиБ fixture и synthetic ≥1 МиБ giant fold проверяют малый visible field, typing, selection, scroll, composition deferral, semantics/autofill containment и byte-exact save. Stage-paired heap/PSS oracle соответствует канону. Task фиксирует финальные 2/2 memory PASS и отсутствие FATAL/ANR в зелёном контуре. |
| **AC-6 — decision** | **PASS для GO.** В diff нет `@Ignore`/SKIP-заглушек; connected-команда содержит все девять test classes из patch. Task фиксирует полный прогон **122/122 PASS, 0 failures/errors/skips** (legacy 50 + State 72), real IME PASS и все обязательные бюджеты. Скрытый edit/private API/недетерминированный diff/потеря composition-selection в рассмотренном пути не обнаружены. |
| **AC-7 — guards/build/check-90** | **PASS.** Task фиксирует core 481/481, app JVM 1346/1346, `check.sh` SUCCESS, editor guards 134/134, Maestro 00/90 и standalone check-90 зелёными. Настоящий независимый круг завершает обязательное ревью спайка. ADR после GO будет отдельным артефактом и не должен создаваться раньше этого вердикта. |

## 5. Containment, команда и вакуумность

- Все 11 файлов patch находятся только в `app/src/androidTest/java/com/example/andromacs/feature/editor/spike/`; production `app/src/main`, `core`, feature-toggle, save-path и зависимости не изменяются.
- State/Scroll используют public `BasicTextField(TextFieldState, scrollState=…)`, public `InputTransformation`, `TextFieldState.edit`, public `ScrollState`; собственного `InputConnection`, `LazyColumn` или private Compose API нет.
- Candidate B изолирован в `ProjectionFalsificationSpikeTest` и явно не является fallback.
- Connected-команда task включает `SelectionHandleProjectionSpikeTest`, `VisibleProjectionSpikeTest`, `ProjectionFalsificationSpikeTest`, `RealImeProjectionSpikeTest`, `StateTokenFeasibilitySpikeTest`, `StateScrollProjectionSpikeTest`, `StateVisibleProjectionSpikeTest`, `StateRealImeProjectionSpikeTest`, `StateProjectionMemorySpikeTest` — то есть все тестовые классы diff. Число 122 согласуется со структурой: legacy 37+4+8+1=50, State 4+5+50+11+2=72.
- Ключевые негативные тесты имеют позитивные контроли: same-frame accept против precomputed stale reject, restartInput positive control против selection storm, preview no-op против performed handwriting reveal-reject, reject против retry-after-reveal, baseline/large paired memory вместо одиночного абсолютного замера. Вакуумных «absence of crash = PASS» оракулов в обязательном пути не найдено.

## 6. Решение

Обязательных пробелов в представленных трёх входах не осталось. Исправления круга 10 устраняют исходный blocker по координатам и порядку mutation, а проверка смежных composition/selection/stale/chunk/memory guards регрессий не выявила.

**GO.** После этого вердикта разрешены подготовка ADR/DECISIONS и task-контрактов этапов 3–5 по правилам S-066/T-385. Production-интеграция остаётся отдельными последующими задачами с собственными гейтами, ревью, deploy и dogfood.
