# ADR-0027: Editor-only VisibleProjection на public TextFieldState

- **Status:** accepted (2026-12-12; GO спайка T-385 + ADR R-REVIEW-IND круг 2 ACCEPT 0/0/0)
- **Дата:** 2026-12-12
- **Связано:** [S-066](../specs/S-066-editor-only-org-buffer.md),
  [P-012](../proposals/P-012-unified-file-buffer.md),
  [ADR-0020](0020-windowed-editor.md), [T-385](../tasks/T-385-visible-projection-spike.md),
  [GO R-REVIEW-IND круг 11](../reviews/T-385-visible-projection-review-round11.md)

## Context

T-384 удалил файловый Outline. Единственный файловый экран — существующий Editor;
возврат Outline или второй renderer запрещены решением владельца. Для folding,
narrowing и sparse tree нужен редактируемый текст, который содержит только видимую
часть `EditorBuffer`, а правки компилируются обратно в абсолютные source offsets.

Спайк T-385 исследовал локальные Compose 1.10.2/BOM 2026.01.01 и реальные IME/a11y.
Legacy `TextFieldValue/onValueChange` с Composition-captured token оказался техническим
No-Go: live и precomputed same-frame callbacks могут иметь одинаковый token/text shape.
Raw window + non-identity `VisualTransformation` (B) даёт IME/autofill доступ к скрытому
raw text и невидимый caret. Собственный editable LazyColumn/InputConnection (C)
запрещён S-066.

Финальный test-only State harness прошёл независимый GO 0/0/0 и полный connected-
набор 122/122, включая реальные Gboard Korean composing update/commit/cancel,
Unexpected Keyboard commit-only Compose/cancel, TalkBack, handwriting, large exact
save и stage-paired memory. Это разрешает архитектурное решение, но не является
production-интеграцией или закрытием продуктовых AC M87.

## Decision

### 1. Источник истины и чистая проекция

`EditorBuffer` остаётся единственным владельцем полного текста, dirty, document-wide
undo/redo и существующего save/CAS/conflict/recovery path. `OrgDocument`,
`FoldingState`, parser cache и `VisibleProjection` — производные значения.

`VisibleProjection` объединяет narrowing `[BEGV,EGV)`, folding/sparse и visible-window.
Она содержит:

- buffer identity, `editCount` и monotonic `projectionVersion`;
- упорядоченные non-empty/empty source runs и visible ranges;
- двусторонний source↔visible mapping с явной START/END affinity на joints;
- canonical absolute point/mark/selection в LF-offsets источника, включая направление
  reversed selection;
- правила view-only reissue без source/dirty/undo mutation.

BOM, CRLF/LF, final/no-final newline и байты вне edit range сохраняются. Ellipsis и
другие fold decorations не входят в field text, selection, clipboard, semantics или file.

### 2. Public State overload вместо legacy captured callback

Интеграция использует public `BasicTextField(TextFieldState, inputTransformation=…,
scrollState=…)` и внутренний `ScrollState` поля. Внешний `Modifier.verticalScroll` на
этом поле не добавляется. Разрешены только public `InputTransformation`,
`TextFieldState.text/selection/composition/edit` и наблюдение public State; private
Compose API, reflection и собственный InputConnection запрещены.

Highlight остаётся identity `VisualTransformation` поверх уже видимого текста. Второй
файловый renderer, feature-toggle, production fallback и новый write-path не создаются.

### 3. Same-frame provenance и stale pre-guard

`InputTransformation` фиксирует фактические `originalText/originalSelection`,
public original `state.composition` и выданный token. Команды одного live batch
связываются по значению base→candidate без Composition-captured lambda.

- Первая queued transformation сверяется с внешней generation. Последующие команды
  допускаются только через точную base/projection цепочку после принятой правки.
- Externally delivered/precomputed candidates не имеют live public origin и получают
  `RejectStale`.
- Stale, changed projection и непроецированный public text отклоняются до любых
  source/dirty/undo mutations.
- `nextSource`, `nextRanges`, `nextToken`, `nextProjection` и candidate consistency
  проверяются до присваивания source/editCount/dirty/undo/projection.

View-only reissue инвалидирует старую projection generation, но сам не создаёт
text-edit/undo и сохраняет selection по directional affinity.

### 4. Composition — tentative и observer-timing invariant

Direct commands перед composition компилируются отдельно. Общий composition-base
helper используется и при observer внутри composition, и при terminal same-frame
conflation. Поэтому результат не зависит от scheduling observer:

- direct prefix остаётся committed даже при cancel;
- вся логическая composing session создаёт не более одного source/undo edit;
- empty commit/cancel не создаёт dirty/undo;
- cancel восстанавливает base ПОСЛЕ committed direct prefix;
- следующий live key после commit/cancel принимается, late candidate отклоняется.

Fold/window/visibility reissue при активной composition откладывается до terminal
transition. Deferred request сохраняет threshold/anchor/selection и автоматически
возобновляется один раз на новом layout.

Перед fold/narrow/sparse действует обязательный порядок: **finish composing → выйти
из MC через существующий путь → применить visibility**. Даже отложенный request не
оставляет активных скрытых MC-целей после применения проекции. MC fan-out использует
только общий `EditorBuffer`/batch API и тот же hidden-edit/stale guard. Выход из MC,
fold/narrow/sparse и visibility reissue сами не создают source/dirty/undo edit;
следующий live key после terminal+MC-exit даёт один разрешённый видимый source edit.

### 5. Координатная безопасность projected edits

- Insert внутри run компилируется в один source `RangeEdit`.
- Только collapsed insertion на joint использует explicit START/END affinity для выбора
  стороны.
- Non-empty delete/replace обязан целиком принадлежать одному containing run. Оба
  source offset вычисляются арифметически из этого run и сохраняют visible diff length.
- Backspace/Delete/replace через runs, на неоднозначном joint, а также edit после
  visibility-clamped caret выполняют reveal+reject до source mutation. Explicit retry
  редактирует уже видимый текст.
- Semantics SET_TEXT/SET_SELECTION, IME deleteSurroundingText(InCodePoints), hardware
  keys, clipboard и handwriting используют те же compiler/guards, не отдельный write-path.

**Canonical region/kill/copy.** Region строится от canonical absolute source range,
а не от concatenation visible runs. Non-mutating copy разрешён через fold joint и
возвращает байт-в-байт весь canonical source range, включая скрытые source bytes между
endpoint'ами; decoration «…» не включается. Copy не меняет source, point, selection или
fold visibility. При paste в expanded target вставляется именно этот canonical текст.

Ordinary kill/cut — это edit: если canonical range пересекает hidden/cross-run joint,
он сначала выполняет reveal+reject без source mutation; retry после reveal работает по
уже видимому canonical range. Таким образом copy не теряет скрытое содержимое, а kill не
удаляет его неявно.

Удаление/перенос ещё скрытого поддерева разрешены только отдельной явной Org-командой
по свежему parse текущей версии. Она использует canonical subtree source range и общий
`EditorBuffer`/batch/undo/save path: одна логическая операция = один undo + dirty, диск
меняется только explicit save. Stale parse отклоняет операцию. После delete point идёт
на ближайший видимый parent/следующий surviving headline; после move target раскрывается,
и point следует за moved headline. Скрытые активные MC-цели запрещены.

### 6. Selection и chunked scrolling

Absolute selection сохраняет направление и оба endpoint. Start/end affinity выбирается
по направлению selection; same-visible и stale reissue не схлопывают reversed range на
границе непоследнего run.

Chunked window использует public internal `ScrollState`, single-flight и counter-scroll
на новом layout. Source-line + pixel-within-line anchor и retained canonical selection
сохраняются при forward/backward/deferred shifts. Если selection не входит в следующий
chunk, shift отклоняется fail-closed до явного point/reveal; caret не коэрсится к чужому
window edge для перенаправления следующего ввода.

### 7. Visibility, autofill и структура

IME, autofill и semantics получают только текущую видимую проекцию/окно. Полный source
не публикуется в `InputText`/`FillableData` и не отправляется в binder.

Parser не вызывается на движение point и не блокирует обычный ввод. `OrgDocument`
привязан к `editCount`; parse вне main, conflated/latest-wins, stale parse отбрасывается.
Проекция синхронно корректируется по edit deltas до свежего parse. Folding-only изменение
не запускает parse неизменённого текста.

Folding anchors пересчитываются по edit deltas с проверкой title/level; неоднозначные
или затронутые узлы раскрываются. Structural-команды ждут parse текущей версии; ошибка
parser отклоняет только Org-операцию, expanded-редактор остаётся доступным.

### 8. Performance и memory gate

Действующие latency/ANR/autofill бюджеты ADR-0020/S-029 сохраняются. Memory facts
собираются на 400 КиБ и ≥1 МиБ giant fold после cold warmup в девяти stage-paired
baseline→large циклах. Baseline выполняет те же open/typing/selection/fold/scroll/save.

Канонический критерий (пересмотр T-394 разрешён владельцем 2026-12-17): median
paired retained heap delta ≤3×file, PSS budget — 4×file на каждом stage. Для PSS
на стадии берутся несколько post-settle проб; raw positive/negative deltas,
baseline spread и continuous before/peak/after/settled samples публикуются. PSS
FAIL требует median>budget и превышения минимум в 8 из 9 циклов; редкие outliers
остаются опубликованным шумом. Heap и absolute leak assertions не ослабляются.
Transient peak не получает отдельного выдуманного лимита, но post-stage budget и
leak assertions обязательны.

## Alternatives

- **Legacy `TextFieldValue` + captured token:** отклонён — same-frame provenance не
  различим public API.
- **B, raw window + non-identity OffsetMapping:** отклонён как продуктовый путь; IME,
  autofill и selection видят/изменяют скрытый raw text. Остаётся только falsification-control.
- **C, собственный editable LazyColumn/InputConnection:** отклонён — собственный IME,
  selection handles, TalkBack и clipboard вне допустимого риска/объёма.
- **Восстановление Outline/второго renderer:** запрещено владельцем и S-066, не является
  fallback ни при каком результате fix-forward.

## Consequences

- Этап 3 реализует чистые projection/compiler primitives и property/regression tests.
- Этап 4 подключает State adapter к существующему Editor и переносит folding/sparse,
  navigation, search/MC/narrowing и structural-команды без god-ViewModel.
- Этап 5 выполняет полный регресс, visual/a11y, large/perf, независимое ревью, deploy и
  owner dogfood. Только после него M87 может быть закрыт.
- Test-only spike является доказательством feasibility, а не production кодом, который
  разрешено копировать без переноса его guards в чистые компоненты.
- Ошибки интеграции исправляются fix-forward в editor-only дереве; B/C и Outline не
  подставляются автоматически.
