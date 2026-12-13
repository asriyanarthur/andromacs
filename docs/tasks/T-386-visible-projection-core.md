# T-386: Чистая VisibleProjection и projected-edit compiler

- **ID:** T-386
- **Статус:** `in-progress` (круг 5: закрыт остаток m-6 круга 4 — m-1, `d442487e`;
  ожидает R-REVIEW-IND круга 5 — дельта `8a4c880c..d442487e`)
- **Milestone:** M87 (S-066, этап 3)
- **Спека/ADR:** [S-066](../specs/S-066-editor-only-org-buffer.md) §5/§8/§11,
  [ADR-0027](../adr/0027-editor-only-visible-projection.md)
- **Движок (R-ENGINE):** `нативно/Kotlin`; существующий Rust parser остаётся
  derived-structure engine. Новых зависимостей нет.
- **Круги:** 5 (круг 2 — `дефект`: ревью круга 1 NO-GO 0/3/6; круги 3–5 — `дефект`: minor
  ревью кругов 2–4); primary — модель основной сессии (GLM-5.4).

## Цель и текущая база

Реализовать production pure model без Compose/UI: source/visible runs, narrowing +
fold ranges + visible window, identity/editCount/projectionVersion, canonical absolute
selection и projected-diff→`RangeEdit`. Спайк под `app/src/androidTest` — только
behavioral oracle, не класс для копирования целиком.

Примитивы, на которые опирается задача:

- `core/editor/.../EditorBuffer.kt`: `RangeEdit(start,end,replacement)` и
  `replaceRanges(edits)` — единственный write-path скомпилированных правок, работает в
  абсолютных LF-offsets (`editableText`).
- `core/editor/.../EditWindowController.kt`: `WindowDocument`, `visibleRange`,
  `toLocalOffset/toAbsoluteOffset` — второй window model не создаётся: окно задаётся
  диапазоном источника, а без скрытых байтов отображение проекции совпадает с
  отображением контроллера (закреплено тестом).

## Файлы

Новые (production, `core/editor/src/main/java/com/example/andromacs/core/editor/`):

- `VisibleProjection.kt` — отображение source↔visible, affinity, канонический selection.
- `VisibleProjectionEditCompiler.kt` — compiler projected-diff→`RangeEdit`, план правки,
  эффекты, политика reveal, LF-модель `replaceRanges`.
- `ProjectedEditSession.kt` — машина состояний «поле ↔ источник» (токены, цепочки
  same-frame, composition, отложенная видимость). Вынесен из compiler-файла при
  самопроверке diff (R-REVIEW): файл в 1200 строк смешивал две ответственности;
  поведения это не меняло.

Новые (тесты, `core/editor/src/test/java/com/example/andromacs/core/editor/`):

- `VisibleProjectionTest.kt` — AC-1, свойство отображения.
- `VisibleProjectionEditCompilerTest.kt` — AC-2…AC-5, property-тесты против
  настоящего `EditorBuffer`.

Расширение контракта (найдено зондом LF-модели до реализации, см. «Находки»):

- `EditorBuffer.kt` (+ `EditorBufferReplaceRangesTest.kt`) — дефекты
  `replaceRanges` на границе документа (два в круге 1, «фантомная» форма входа —
  в круге 2 по ревью MIN-3). Правка обязательна: проекция предсказывает текст
  источника после правки, а он зависел от внутреннего представления буфера.

Фикстуры не добавлялись: используется существующий `test-fixtures/org/large-400k.org`.

## Acceptance criteria

- **AC-1 mapping.** Round-trip start/end каждого run, joints, EOF, empty/all-hidden,
  reversed selection, START/END affinity; BOM/CRLF/final newline не нормализуются.
- **AC-2 edits.** Insert использует explicit joint affinity; non-empty diff принадлежит
  одному containing run и сохраняет source/visible diff length. Cross-run/joint/
  clamped-caret ambiguity возвращает `RevealReject` до `RangeEdit`/source mutation.
- **AC-3 versions.** identity/editCount/projectionVersion и same-frame base chains;
  stale/external candidate отклоняется до mutation. View-only reissue не создаёт
  source/dirty/undo операцию.
- **AC-4 composition model.** Ordinary direct prefix отдельно от atomic composing suffix;
  observer-timing варианты дают одинаковые edits; empty cancel=0, committed prefix
  переживает cancel; deferred visibility применяется один раз.
- **AC-5 mutation order.** nextSource/ranges/token/projection и candidate consistency
  проверяются до публикации нового состояния; exceptions не оставляют partial edit.
- **AC-6 tests.** Профильные JVM tests и `:core:editor:test` зелёные; mutation controls
  доказывают hidden-delete/stale/selection guards. UI/production Editor не подключён.

## Реализация

Три чистых компонента, без Compose/Android/IO; источник текста остаётся только в
`EditorBuffer` — сессия его не копирует и читает за один вызов видимый текст и
диапазон правки (закреплено счётчиком чтения: O(window), не O(document)).

- **`VisibleProjection`** — неизменяемое значение в канонической форме (проверяется в
  конструкторе): runs отсортированы, разделены ≥1 скрытым байтом, непустые, кроме
  единственного пустого run пустого/полностью скрытого документа (единственная позиция
  курсора). Форма даёт взаимно однозначное отображение: каждая видимая позиция
  принадлежит ровно одному run на каждый affinity. Поиск — двоичный (тысячи folds).
  Region хранит направление: первый endpoint → START, последний → END, поэтому регион
  никогда не вырастает на скрытые байты; канонический текст региона — весь source-диапазон,
  включая скрытый (copy).
- **`VisibleProjectionEditCompiler`** — чистый, без состояния. Diff (общий префикс/суффикс)
  → не более один `RangeEdit`. Все стражи до чего-либо, что может быть применено:
  clamped caret; selection поверх скрытых байтов; diff вне одного run; caret на joint
  (Backspace/Delete); заменённый selection, начинающийся/заканчивающийся на joint.
  Непустая правка считает оба source-offset арифметикой содержащего run — никогда через
  affinity (иначе Backspace с END-affinity на старте следующего run удалял бы скрытое).
  План (`ProjectedEditPlan`) проверяет цепочку: тот же буфер, следующее поколение, длина
  источника = старая + длина правки, объём скрытых байтов неизменен — непротиворечивый
  план нельзя даже построить. Проекция после правки сверяется с источником, который
  правка породит (`EditedSource` — представление без копирования).
- **`ProjectedEditSession`** — состояние — неизменяемый объект, заменяется целиком после
  полного перехода; эффекты (`ApplySourceEdit`, `RewriteField`, `MoveSelection`) только
  возвращаются владельцу. Протокол повторяет public `TextFieldState`: `requestLive` из
  `InputTransformation` (цепочка по значению предыдущей live-команды, не по токену из
  composition), `observe` из наблюдателя с реальным источником, `select`/
  `requestVisibility`/`reveal`/`cancelComposition`/`rebase` для всего остального.
  Composition — tentative: обычный direct prefix компилируется отдельно, вся сессия — ≤1
  правка; отложенная видимость применяется один раз на terminal-переходе.

Правила, добавленные или уточнённые в круге 2 (по ревью и самопроверке):

- **Наблюдение — один переход.** `observe` и `cancelComposition(observed, composing,
  source)` идут через общий переход: отказ (stale, изменённый источник, непроецированный
  текст), затем composition/без composition. Cancel сначала наблюдает поле — composition,
  которую наблюдатель ещё не видел, закрепляется и отменяется; текст, который поле больше
  не сообщает как composing, компилируется как обычное наблюдение и не отбрасывается.
- **Переписанное поле без composition.** После `RewriteField` сессия публикует
  `composing = false` без открытой сессии (контракт адаптера: переписанное поле без
  composition; по javap сборки спайка `TextFieldBuffer.replace` завершает её). Иначе следующий запрос видимости ждал сессии, которой нет, а `select`
  бросал исключение.
- **Текст открытой сессии — не «непроецированный».** Когда поле перестаёт composing,
  tentative-текст становится единственной правкой сессии (parity с oracle); текст, который
  не создала ни одна допущённая команда, отклоняется и во время composition (ADR §3).
- **Отложенная видимость.** Откладывается, только пока composition существует
  (закреплённая сессия или поле, которое сессия не переписывала); применяется ровно один
  раз, когда очередное наблюдение не оставляет открытой сессии; сбрасывается вместе с
  сессией, потерянной из-за изменившегося источника. Немедленный запрос заменяет
  отложенный. Запрос уже опубликованной видимости — no-op: без нового поколения и
  перезаписи поля, чтобы не делать stale команды в полёте.
- **Кламп caret.** Снимается только сдвинувшимся выделением (в том числе live-командой
  `setSelection`); no-op команда и no-op наблюдение его оставляют. Каноническая точка
  клампнутого caret — граница, выбранная сменой видимости (или ближайшая при открытии);
  она не перемапливается на другую сторону стыка.
- **Цепочка кадра.** Selection-only команда публикует своё значение: следующая команда
  того же кадра строится на нём, а не отбрасывается как stale.
- **Вставка на стыке при выделении** идёт со стороны run'а, в котором лежит выделение;
  стык, к которому выделение не примыкает, — `Reveal(INSERTION_AWAY_FROM_SELECTION)`.
  Affinity — только для collapsed caret (ADR §5). Недостижимые ветки `Reveal(UNMAPPED)`
  заменены инвариантами.
- **`replaceRanges` и «фантомная» форма.** Пустая последняя строка без окончания
  (`["a", ""]` + `[LF, null]` — так может оставить построчный API) перед правкой
  приводится к завершённой форме: результат правки больше не зависит от того, как текст
  пришёл к текущему виду.
- **`ProjectionRevealPolicy` обязательна** — дефолта `ALL` нет: для оконного редактора
  он отдал бы полю весь источник.

Круг 3 (minor-находки ревью круга 2):

- **Видимость сравнивается канонически.** Запрос прогоняется через `VisibleProjection.of`
  (сортировка, слияние, клампинг — и валидация на месте запроса: отложенный запрос не
  может упасть позже, внутри наблюдения). No-op определяется по равенству run'ов, поэтому
  сохраняется маркер позиции caret проекции «ничего не видно» (пустой или полностью
  скрытый документ). `union` из запросов убран: он отбрасывал этот маркер.
- **Цепочка кадра — по кандидатам команд.** Первая команда кадра опирается на
  опубликованное значение, каждая следующая — на кандидата предыдущей, как их видит IME.
  Если предыдущая команда нормализовала текст (вставка в виртуальный конец дописывает
  финальный перенос), следующая компилируется в координатах опубликованного текста —
  хвост дописывается после кандидата. В конце кадра поле переписывается один раз.
  Правка внутри нормализованных переносов строк (CRLF в предыдущей команде кадра) точного
  соответствия не имеет и остаётся stale.
- **Composition после нормализующей команды того же кадра — stale.** Поле ещё не
  переписано, IME начал composition на прежнем тексте; переписывание его завершит.
  Прямой prefix остаётся, сессия непротиворечива для следующей команды IME.
- **`reissueCount`** считает инструкции переписать поле (одна на вызов, сколько бы
  внутренних переписываний ни было).

Круг 4 (minor-находки и вопросы ревью круга 3):

- **Выделение в нормализованном кадре.** В конце кадра публикуется текст последней правки
  (с дописанным хвостом) и выделение, выбранное последней командой или показанное полем
  без трансформации (тап). Если нормализация свернула переносы строк (CRLF), точным
  является только перемапленное выделение последней правки.
- **Одна инструкция переписать поле на вызов.** Переписывание поля заменяет весь текст и
  выделение, поэтому снимает все более ранние инструкции для поля этого вызова — в том
  числе стоящие перед правкой источника (кадр «нормализация → правка → reveal»).
- **Отложенный запрос уже опубликованной видимости — тоже no-op** (без нового поколения),
  а не reissue в конце composition.
- **Первая команда composition-батча** опирается на опубликованное значение, как любая
  команда кадра: `select()` между первой composing-командой и наблюдателем делает её
  stale (раньше сессия закреплялась на значении до `select()`, и cancel возвращал caret
  на старое место).
- **Исключение m-2 записано в KDoc `observe`:** конец открытой сессии без команды —
  текст поля становится единственной правкой сессии без сверки с tentative-текстом
  (ADR §4 важнее строгой сверки ADR §3); все стражи компилятора применяются.

Круг 5 (остаток m-6 и вопросы ревью круга 4):

- **Компилятор сообщает, как нормализовал вставленный текст.** `Edited.normalization` —
  `TextNormalization` (начало вставки, сырой и нормализованный текст): отображает смещение
  поля из текста, который произвёл IME, в опубликованный — до вставки и после неё
  переносом длины, внутри — по нормализованной длине префикса. `null`, когда ни один
  перенос не свёрнут: тексты отличаются разве что дописанным хвостом, он смещений не
  двигает. Прежний `remapSelection` — его метод; поведение компилятора то же.
- **Выделение, показанное полем после свёрнутых переносов строк, переносится.** В конце
  нормализованного кадра выделение поля идёт через маппинг последней нормализующей
  команды, endpoint за endpoint (тап, drag, reversed). Такая команда всегда последняя в
  полностью принятом кадре: следующая не имеет точного соответствия и stale. Если
  ни одна команда маппинга не сообщила — публикуется выделение последней правки.

## Доказательства AC

| AC | Где и как проверено |
|---|---|
| AC-1 | `VisibleProjectionTest`: round-trip границ каждого run, joint (две source-позиции, одна видимая), скрытые/вне диапазона → `null`, EOF; пустой и полностью скрытый документ — один пустой run; нормализация ranges; регион держит направление и не растёт на скрытое; BOM/CRLF/без финального `\n` — байт-в-байт через настоящий `replaceRanges` (`BOM CRLF and a missing final newline…`); без скрытых байтов отображение = `EditWindowController` (`without hidden bytes the mapping…`); property: 3000 случайных источников/видимостей. |
| AC-2 | `VisibleProjectionEditCompilerTest`: replace/Backspace/Delete через joint и на joint, replacement начинающийся/заканчивающийся на joint, cut, SetText, delete-in-code-points → `REVEAL_REJECT`, source неизменен, всё раскрыто; insert на joint START/END; каждый страж имеет имя причины (`each guard names its reason`); exhaustive property (весь алфавит {a,b,LF} до длины 4 × каждый скрытый диапазон × каждая замена внутри run) и random property (6000 предложений с BOM/CRLF/Unicode): ≤1 правка, буфер = оракул, скрытые байты те же, байты документа сохраняют BOM/стиль. **Круг 2:** `MAJ-3 …` (вставка на стыке — со стороны run'а выделения; стык вне выделения — reveal); `MAJ-2 …` (кламп не снимается no-op командой и no-op наблюдением, снимается сдвинувшимся выделением, переживает composition без net-изменения); `MIN-6c` (commit на клампнутом caret раскрывает без правки); `MIN-3 …`, `a trailing empty line without an ending edits like the terminated form` и property LF-модели с «фантомными» буферами. |
| AC-3 | Внешний кандидат всегда stale (даже с текущим токеном); команда предыдущего поколения отклоняется до mutation (очередь + reissue, очередь + текст команды в поле); view-only fold/unfold/reveal не дают правки и не двигают editCount; `rebase` подхватывает внешнюю правку и сбрасывает очередь. **Круг 2:** `a redundant visibility request changes nothing`; `MAJ-2 a moved selection ends the clamp…`; `a composition batch queued around a reissue is stale before anything is compiled`; `a programmatic selection inside a composition batch drops the commands`; MIN-6a/6b (текст не из допущенных команд; selection вне текста). **Круг 3:** `R2-m1 a projection that shows nothing survives a visibility request`; `a redundant visibility request replaces an older deferred one without a rewrite`. |
| AC-4 | Composition откладывает source и видимость до commit; cancel восстанавливает base и применяет отложенную видимость без правки; late candidate после cancel — stale; no-net finish = смена поколения без правки; same-frame commit — одна правка + отложенная видимость; direct prefix + commit = две логические правки; direct prefix переживает cancel; empty commit = cancel без правки; **observer timing не влияет на правки** (`observer timing does not change the edits`). **Круг 2:** `MAJ-1 …` (composition, завершённая без live-команды, — одна правка, сессия закрыта, тап после commit — обычный select); `a cancel before the first observation also cancels`; `a cancel after the field stopped composing is exactly an observation…`; `a rewritten field has no composition…`; MIN-2 (`…deferred by the composing flag alone…`, `an immediate visibility request replaces a deferred one`, `…applied when the composition is refused…`, `…dropped with a session lost to a changed source…`); `MIN-4 …`; `MIN-1 …`. **Круг 3:** `R2-m5 two direct commands of one frame at the virtual end keep both` (команда после нормализующей не теряется); `R2-m5b …` (composition после нормализующей команды — stale, прямой prefix остаётся); `R2-m5c …` (правка внутри нормализованного CRLF — stale); `a deferred visibility applied by a refused observation ends the composition the session reports`. **Круг 4:** `R3-m6 a selection-only command after a normalizing one keeps the caret it chose`; `a programmatic selection between a composing command and the observer drops it`; `a frame that ends in a reveal after a normalizing command rewrites the field once`; `an inverted range is refused where it is requested - also while a composition would defer it`; `a deferred request for the published visibility is not applied as a reissue`. **Круг 5:** `R4-m1 a selection the field shows after a command with normalized line breaks survives the frame`; `R4-m1 a selection the field shows is mapped endpoint by endpoint`; `R4-m1 two normalizing commands of one frame - the map is the last one's`; `a composition that commits CRLF stores LF and keeps the caret after the line break`; `a frame that ends in a refusal after a normalizing command rewrites the field once` (пин варианта Q-B с отказом); `a programmatic selection between a composing command and the observer drops it` дополнен (Q4-D: после отказа composition закончена, новая composition — новая сессия, ввод продолжается с выбранной позиции). |
| AC-5 | `an exception leaves the state exactly as it was` (недопустимые диапазоны/selection/rebase → исключение, состояние побайтно прежнее, сессия продолжает работать); `a plan cannot be built inconsistently`; source другой длины/с другим текстом → fail-closed восстановление без правки; `a keystroke reads the window and the edit - never the whole document`. **Круг 2:** `MIN-6 the compiler refuses inputs that break its own contract` (длина источника, selection кандидата, расхождение поле↔источник, позиция вне видимого текста); `MIN-6 visibility and cancel recover from a source of another length`. **Круг 3:** `R2-m4 a visibility request after a recovery is one reissue` (счётчик переписываний); причина `INSERTION_AWAY_FROM_SELECTION` asserted в `each guard names its reason`. |
| AC-6 | Круг 5: `:core:editor:test` 641/641, профильный запуск 181/181, `check.sh` SUCCESS (`build/T-386-round5-check.log`); мутационный контроль ниже; числа кругов 1–4 — в «Истории изменений». Editor UI не подключён (нет ссылок из `app/`). |

Property «`replaceRanges` — это LF-модель компилятора» (20 000 случайных документов
с BOM/CRLF, по две последовательные правки) — доказательство того, что предсказание
сессии совпадает с реальным буфером, в том числе на границе документа.

## Мутационный контроль

`build/mutation-t386/mutate.py` (63 мутанта, четыре файла — `EditorBuffer.kt`,
`VisibleProjection.kt`, `VisibleProjectionEditCompiler.kt`, `ProjectedEditSession.kt`;
восстановление в `finally`, сверка sha256 до/после; логи `build/mutation-t386/*.log`,
сводки `summary.log` — круг 1, `summary-round2.log` … `summary-round5.log` — круги 2–5). Каждый мутант ломает один
страж production-кода; профильные классы (`VisibleProjectionTest`,
`VisibleProjectionEditCompilerTest`, `EditorBufferReplaceRangesTest`) обязаны краснеть.

- **Убито 58/63 (круг 5; круг 4 — 50/55, круг 3 — 46/51, круг 2 — 43/48, круг 1 — 20/22).** Круг 1 — hidden-delete (diff вне run, affinity для непустой правки,
  регион растёт на скрытое), joint (caret/selection), clamped caret, stale (токен первого
  команды батча, токен перед composition, внешний кандидат), composition (начало сессии =
  одна правка), remap runs, флаг clamp, явный selection, направление reversed региона,
  виртуальный EOF, рассинхронизация источника.
- **Круг 2** (M23…M48, кроме выживших): cancel до первого наблюдения; переписанное поле
  без composition; отложенная видимость применяется/сбрасывается и не откладывается для
  потерянной composition; MAJ-1 (текст сессии не «непроецированный»); MIN-4; MAJ-2 (кламп
  не снимается no-op) и каноническая точка клампнутого caret (наблюдение и открытие);
  MIN-1 (цепочка кадра) и цепочка composition-батча; MAJ-3 (сторона выделения, стык вне
  выделения); MIN-3 («фантомная» форма входа `replaceRanges`); контракт компилятора
  (длина источника, selection кандидата, поле↔источник, позиция вставки); refusal-ветки
  MIN-6a/6b; восстановление в `requestVisibility`; no-op для той же видимости.
- **Круг 3** (M50…M54): цепочка в координатах опубликованного текста; composition после
  нормализующей команды; одна финальная перезапись кадра; счётчик переписываний. M45 —
  цепочка по кандидатам, общая для обоих циклов кадра. M39 и M53 удалены: код, который они
  мутировали, оказался ненаблюдаемым (цепочку держат кандидаты, вход публикует состояние
  последним), и этот код убран.
- **Круг 4** (M55…M58): выделение нормализованного кадра; no-op для отложенного
  избыточного запроса; переписывание снимает все более ранние инструкции поля; M47 —
  база composition-батча — стал живым стражем (первая команда опирается на
  опубликованное значение) и убит; M52 переопределён (снятие финальной переписи кадра).
- **Круг 5** (M59…M66; M55 переопределён): маппинг не используется (M59), маппинг команд
  кадра не сохраняется (M60), компилятор не сообщает маппинг (M61); база composition-батча
  сравнивается сама с собой — код, который M47 заменил (M62); смещение после вставки без
  переноса длины (M63), смещение внутри — по всей усадке, а не по переносам до него (M64);
  выделение кандидата без отображения (M65); свёрнутые переносы приняты за дописанный
  хвост (M66). M55 теперь мутирует только ветку «дописан один хвост». Метка M47 в шапке
  скрипта: живой страж с круга 4.
- **Ожиданно выживает 5 — defense in depth, с обоснованием в шапке скрипта:**
  - `M09-terminal-token` — токен и текст базы в конце composing-сессии: через публичный
    API поколение не двигается под открытой сессией
    (`the generation does not move while a composing session is open`).
  - `M46-anchored-token` — тот же токен, перепроверенный наблюдателем: тот же аргумент.
  - `M15-candidate-consistency-check` — сверка проекции с текстом кандидата: при
    корректном remap ничего не отличается; `M22 = M15 + M14` убит — сверка избыточна со
    свойствами, а не заменяет их.
  - `M48-run-range-length` — длина диапазона, вычисленного из одного run: арифметика.
  - `M58-normalized-line-breaks` — команда внутри нормализованных переносов строк
    отбрасывается дважды: отображением координат и сверкой базового текста в `applyLive`
    (пин `R2-m5c`).

Три неожиданных выживших первого прогона круга 2 разобраны тестами, а не переквалификацией:
M08 (тест с no-op запросом видимости перестал попадать в страж — добавлен
`a composition batch queued around a reissue…`), M31 (под мутантом то же исключение
бросала проекция — добавлена проверка сообщения и selection-only предложение), M35
(сценарий попадал в `DIFF_TOUCHES_JOINT` — заменён на чистую вставку на дальнем стыке).

## Отклонения от oracle спайка

Спайк — поведенческий oracle; отличия перечислены явно, каждое обосновано.

1. **Сессия не владеет текстом источника.** В спайке `source` — вторая копия всего
   текста в контроллере. Здесь источник только в `EditorBuffer` (ADR-0027 §1), сессия
   получает его параметром и читает O(window).
2. **Нет пустого run между непустыми.** Спайк оставлял пустой run на месте удалённого
   целиком run; тогда на одной видимой позиции оказываются три source-позиции при двух
   affinity и отображение перестаёт быть взаимно однозначным (поймано property-тестом
   до первого прогона property). Пустой run — только единственный run пустой проекции.
   Последующая вставка после удаления всего run идёт к началу/концу соседнего run по
   affinity — скрытые байты не затрагиваются так же.
3. **Кламп caret — по point (`end`), не по anchor.** В спайке — по `start`; угол не
   покрыт тестами oracle. Канон проекта (T-371): point = `end`.
4. **Явный selection снимает clamp.** В спайке флаг снимали только `selectVisible` и
   no-op candidate; здесь также принятая правка и изменение selection, наблюдённое без
   transformation (тап). Иначе после тапа первый символ терялся на reveal.
5. **Stale восстанавливает поле сразу.** Спайк делал это на следующем sync и считал
   второй stale; здесь — в том же вызове, один отказ. Наблюдаемый результат (текст поля,
   source, правки) тот же; адаптеру не нужно помнить о повторном sync.
6. **`ProjectionRevealPolicy`.** Спайк раскрывал всё; для оконного редактора нужна
   политика, сохраняющая лимит байт ADR-0020. Если политика оставила бы selection
   скрытым — переопределяется полным раскрытием, иначе повтор был бы невозможен.
7. **Нормализация и виртуальный EOF.** Замена с `\r` нормализуется как в `replaceRanges`,
   поле перезаписывается эффектом; вставка в виртуальном конце сохраняет финальный
   перенос. В спайке не моделировалось (там источник — обычная строка).
8. **Рассинхронизация источника — fail-closed.** Нового в oracle нет: если буфер
   изменился без уведомления сессии, она пересобирает проекцию из источника и ничего
   не применяет, вместо того чтобы компилировать по чужому тексту.
9. **`select` запрещён при открытой composing-сессии** (текст tentative, source-координат
   нет) — сначала finish/cancel, как для остальных команд ADR-0027 §4.
10. **Terminal-stale восстанавливает поле**, а не принимает observed (в спайке —
    принимает). Ветка недостижима (M09); выбран симметричный правилу «stale ⇒ поле
    возвращено на проекцию» вариант.

Круг 2 (по ревью и самопроверке):

11. **Cancel сначала наблюдает поле.** `cancelComposition(observed, composing, source)`.
    В oracle cancel при закреплённой сессии отменяет независимо от того, composing ли
    поле ещё. Здесь поле сначала наблюдается: composition, которую наблюдатель не видел,
    закрепляется и отменяется; текст, который поле больше не сообщает как composing,
    компилируется как обычное наблюдение — закоммиченный IME текст не отбрасывается.
    Результат cancel не зависит от тайминга наблюдателя.
12. **Непроецированный текст отклоняется и во время composition** (ADR §3; oracle
    принимает его как tentative).
13. **Переписанное поле без composition.** После `RewriteField` сессия не сообщает о
    composition (в oracle флаг не отслеживался).
14. **Запрос уже опубликованной видимости — no-op**; в oracle он всегда поднимал
    поколение и делал stale команды в полёте.
15. **Каноническая точка клампнутого caret не перемапливается.** В oracle
    selection-only наблюдение пересчитывало её по affinity — граница меняла сторону
    стыка.
16. **Отложенная видимость при отказе или потере сессии** применяется или сбрасывается
    сразу; в oracle она оставалась в `pendingVisibility` до конца чужой composition.

Круг 3:

17. **Composition после нормализующей команды того же кадра — stale**, прямой prefix
    остаётся. В oracle сессия закреплялась на нёнормализованном значении и тут же
    терялась — тот же итог, но с рассогласованным состоянием.
18. **Команда после нормализующей компилируется в координатах опубликованного текста.**
    В oracle она отбрасывалась как stale — потеря набранного (коммит и следующий символ в
    одном кадре на виртуальном EOF).
19. **Первая команда composition-батча опирается на опубликованное значение.** В oracle
    она сравнивалась сама с собой: `select()` до наблюдателя не отбрасывал её, и cancel
    возвращал caret на позицию до `select()`.

## Находки

1. **Дефекты `EditorBuffer.replaceRanges` на границе документа** (предсуществующие,
   найдены зондом до реализации; исправлены отдельным коммитом, байты неизменны):
   - пустой документ глотал хвостовой `\n` замены — Enter на новом (0-байтном) файле
     через `C-j`/MC ничего не делал (оконный путь поля не затронут);
   - после правки до конца документа буфер оставлял фантомную пустую строку без
     окончания: байты те же, но `endsWithNewline=false` при байтах, заканчивающихся на
     `\n`, и следующая вставка в конце вела себя иначе, чем после загрузки того же
     файла с диска.
   Затрагивает MC, occur-edit apply и M-x правки в этих углах; JVM-тесты `:app` зелёные
   (`check.sh`).
2. **Виртуальный конец документа — два пути записи расходятся** ([OQ-S066-1]:
   `replaceRanges` сохраняет финальный перенос — `a\nX\n`; прежний оконный путь поля
   даёт `a\nX`). Дефолт — семантика `replaceRanges` (решение — T-387/dogfood).
3. **Cancel до первого наблюдения** (находка самопроверки круга 1): `cancelComposition`
   не закреплял composition, которую наблюдатель ещё не видел, — отмены не происходило, и
   tentative-текст затем коммитился. Исправлено: cancel наблюдает поле первым.
4. **Composition, завершённая без live-команды, терялась** (MAJ-1 ревью круга 1): отказ
   «text nobody projected» применялся к открытой сессии — commit отбрасывался, сессия
   оставалась «открытой», `select()` бросал исключение, видимость откладывалась навсегда.
5. **Устаревший composition-флаг после переписанного поля** (найдено при разборе п.3):
   после cancel/rebase/отказа сессия считала поле composing — следующий запрос видимости
   откладывался навсегда. Исправлено: переписанное поле без composition.
6. **По ревью круга 1:** кламп caret снимался no-op командой IME (MAJ-2); вставка на
   стыке при выделении уходила не на ту сторону свёрнутого диапазона (MAJ-3);
   selection-only команда рвала цепочку кадра (MIN-1); отложенная видимость утекала
   (MIN-2); «фантомная» форма буфера теряла финальный перенос от ввода в конце (MIN-3);
   текст без live-команды принимался во время composition (MIN-4); вакуумный assert
   сериализации (MIN-5); стражи без доказательства (MIN-6). Все закрыты в `e907254f`.
7. **Ревью круга 2 (PASS 0/0/5):** `requestVisibility` терял маркер позиции caret
   проекции «ничего не видно» и не узнавал избыточный запрос для пустого документа (m-1);
   вакуумный тест MAJ-1 (m-3); неточные KDoc, счётчик `reissueCount`, непроверенная
   причина reveal (m-4); команда после нормализующей в одном кадре терялась (m-5, код
   круга 1) — закрыты в круге 3. **Принято как есть:** m-2 — на конце открытой сессии без
   команды полю доверяют (parity с oracle): строгая сверка отбросила бы закоммиченный IME
   текст, если тот пришёл мимо `InputTransformation` (класс MAJ-1); пересмотр — после
   проверки на устройстве в T-387 (O-1). Остаток m-5: правка внутри нормализованного CRLF
   того же кадра — stale (fail-closed).
8. **Ревью круга 3 (PASS 0/0/2):** в нормализованном кадре терялось выделение, выбранное
   после последней текстовой правки (m-6, регрессия круга 3 — снятый код M39 нёс ещё и
   перенос выделения); контракт круга 3 ссылался на промежуточный красный лог (m-7) —
   закрыты в круге 4 вместе с вопросами Q-B (две инструкции поля в кадре с отказом),
   Q-C (отложенный избыточный запрос применялся как reissue), Q-F (`select()` до
   наблюдателя не отбрасывал composing-команду), Q-G (пин инвертированного диапазона) и
   условием m-2 (исключение записано в KDoc `observe`). **За владельцем (Q-E):** composition,
   начатая в том же кадре, что и нормализующая команда, отбрасывается — буква ADR §4 для
   этого тайминга не выполнена; альтернатива требует состояния «поле показывало сырой
   текст» до конца сессии; пересмотреть вместе с [OQ-S066-1].
9. **Ревью круга 4 (PASS 0/0/1):** остаток m-6 — в кадре со свёрнутыми переносами строк
   выделение, показанное полем, отбрасывалось, caret ставился на выделение последней правки
   (m-1); неточный комментарий ветки (Q4-G); KDoc `requestVisibility` обещал применение
   каждого отложенного запроса (Q4-B); тест Q-F не проверял продолжение ввода (Q4-D); в
   `mutate.py` метка M47 устарела, код, который он заменил, не был в наборе — закрыты в
   круге 5 (`d442487e`). Q4-C (affinity при `select()` между командой и наблюдателем) —
   в «Входе для T-387»; Q4-E — за владельцем вместе с [OQ-S066-1].

[OQ-S066-1]: ../OPEN-QUESTIONS.md
[OQ-S066-2]: ../OPEN-QUESTIONS.md

## Вход для T-387

- Адаптер применяет эффекты по порядку: `ApplySourceEdit` → `buffer.replaceRanges`,
  `RewriteField`/`MoveSelection` → `state.edit`. Один эффект-правка = один undo-шаг.
- `source` — `buffer.editableText()` (или lazy `CharSequence` над строками буфера);
  сессия читает видимый текст и диапазон правки, не весь документ.
- После каждой правки вне поля (Emacs-команда, undo/redo, M-x, reload) — `rebase` с
  `editCount` буфера; без этого сессия восстановится сама, но команду поля потеряет.
- **Cancel composition:** `cancelComposition(fieldValue, field.composition != null,
  source)` — до того, как адаптер сбрасывает composition поля. Пока поле composing —
  composition отменяется; если IME уже закоммитил — правка не теряется.
- **`RewriteField` обязан завершить composition поля** (по javap сборки спайка
  `TextFieldBuffer.replace` вызывает `commitComposition`; подтвердить на устройстве в
  T-387) — сессия публикует состояние после переписывания с расчётом на это.
- **Флаг composition** в `observe`/`requestVisibility`/`reveal` — реальный
  (`state.composition != null`), не значение по умолчанию `state.composing`: то, что
  сессия видела последним, отстаёт от команд IME текущего кадра.
- **`ProjectionRevealPolicy` обязательна**; для оконного режима обязана сохранять лимит
  байт ADR-0020; selection после reveal обязан быть видимым (иначе политика
  переопределяется полным раскрытием).
- **Запрос уже опубликованной видимости — no-op** (без нового поколения): адаптер может
  безопасно повторно применять видимость после каждой правки; реальная смена видимости в
  одном кадре с live-командами делает их stale — не делать reissue по асинхронному parse
  в кадре ввода.
- Copy — `projection.canonicalText(source, absoluteSelection)` (включая скрытые байты,
  ADR-0027 §5); обычный kill/cut через compiler даёт reveal+reject.
- До `select` и fold/narrow/sparse — finish/cancel composition (ADR-0027 §4): `select`
  при открытой сессии бросает `IllegalArgumentException`.
- Тап на joint: адаптер передаёт affinity (`START`/`END`) по позиции касания; affinity
  действует только для collapsed caret.
- **Проверить на устройстве (из наблюдений ревью круга 1):** приходит ли
  `finishComposingText()` и сброс composition при потере фокуса через
  `InputTransformation`; echo после `RewriteField` (no-op команда с тем же выделением);
  ввод на клампнутом caret при мягкой клавиатуре ([OQ-S066-2]).
- **Предусловия адаптера (вопросы ревью круга 2):** собственная перезапись поля
  (`RewriteField`/`MoveSelection`) не должна попадать в `requestLive` — иначе
  `original != queuedValue`, и перезапись отменится как stale (Q-1); `rebase` после
  каждой внешней правки буфера — иначе на конце сессии без команды вставка попадает в
  верный offset, а замена по изменившимся символам бросает исключение (Q-3); политика
  reveal обязана сама показывать selection — иначе сессия подменяет её на `ALL` и отдаст
  полю весь источник (Q-8); тап во время composition — сначала завершить composition,
  затем `select()` (иначе `IllegalArgumentException`, Q-9).
- **`select()` с той же позицией, но другой affinity** между командой и наблюдателем не
  делает команду stale: `ProjectedValue` не содержит affinity, commit компилируется с новой
  affinity (Q4-C ревью круга 4; oracle и путь без composition ведут себя так же; скрытые
  байты не затронуты — вставка на стыке уходит на видимую сторону). Учитывать адаптеру.
- **Отказ по Q-F переписывает поле** (в нём оставался текст кандидата): composition
  закончена, следующая composing-команда — новая сессия на опубликованном значении, ввод
  продолжается с выбранной позиции (пин в `a programmatic selection between a composing
  command and the observer drops it`).
- **Не решено в T-386, передано в T-387/T-388:** affinity — одно значение на сессию,
  меняется только в `select()`; после правок caret может оказаться на стыке с прежней
  affinity, дефолт `START` (наблюдения O-6/O-7 ревью круга 1).

## Проверки

```bash
. scripts/env.sh
./gradlew :core:editor:test
./gradlew :core:editor:test --tests 'com.example.andromacs.core.editor.VisibleProjection*' \
  --tests 'com.example.andromacs.core.editor.EditorBufferReplaceRangesTest'
./scripts/check.sh
python3 build/mutation-t386/mutate.py
```

Результаты и артефакты — в «Истории изменений» и выше.

## Запреты

Соблюдены: нет Compose/Android dependencies в core, нового save-path, parser rewrite,
Outline/B/C, production feature-toggle; Android test harness в app main не копировался.

## Dogfood

Не применимо до интеграции T-387; APK не деплоится на pure-этапе.

## Точка возобновления

Круг 5 завершён: остаток m-6 круга 4 (m-1) и вопросы круга 4 Q4-B, Q4-D, Q4-G закрыты,
закоммичены `d442487e`, все проверки зелёные, мутационный контроль 58/63 (5 defense in
depth). Ожидает независимого ревью круга 5 (R-REVIEW-IND) — отчёт
`docs/reviews/T-386-visible-projection-core-review-round5.md`; пакет ревьюера —
`build/review-t386/round5-contract.md` и `r5-*.patch` там же. После вердикта: закрыть
blocker/major (если будут), перевести статус в `done` (task/STATE/BACKLOG одним
коммитом) и начинать T-387 по разделу «Вход для T-387».

Ревью: круг 1 — NO-GO 0/3/6 ([отчёт](../reviews/T-386-visible-projection-core-review.md));
круг 2 — PASS 0/0/5 ([отчёт](../reviews/T-386-visible-projection-core-review-round2.md));
круг 3 — PASS 0/0/2 ([отчёт](../reviews/T-386-visible-projection-core-review-round3.md));
круг 4 — PASS 0/0/1 ([отчёт](../reviews/T-386-visible-projection-core-review-round4.md));
круг 5 — дельта фикса m-1.

Production Editor не подключён. Следующая задача T-387 использует эти примитивы и не
реализует собственный compiler в UI.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-12 | Создан контракт после GO T-385; primary Kimi K3.1 Pro |
| 2026-12-12 | Круг 1 (primary, модель основной сессии GLM-5.4): реализация AC-1…AC-6; контракт расширен — исправлены два дефекта `EditorBuffer.replaceRanges` на границе документа, найденные зондом LF-модели; сессия вынесена в `ProjectedEditSession.kt`; mutation control 20/22 (2 defense in depth); OQ-S066-1 |
| 2026-12-12 | Ревью круга 1 (R-REVIEW-IND): NO-GO, 0 blocker / 3 major / 6 minor — [отчёт](../reviews/T-386-visible-projection-core-review.md) |
| 2026-12-12 | Круг 2 (primary, модель основной сессии GLM-5.4; причина — `дефект` по ревью): закрыты MAJ-1…MAJ-3, MIN-1…MIN-6 и находки самопроверки 3–5; `e907254f`; `:core:editor:test` 624/624, профиль 164/164, `check.sh` SUCCESS; mutation control 43/48 (5 defense in depth); OQ-S066-2 |
| 2026-12-12 | Ревью круга 2 (R-REVIEW-IND): PASS, 0 blocker / 0 major / 5 minor — [отчёт](../reviews/T-386-visible-projection-core-review-round2.md) |
| 2026-12-12 | Круг 3 (primary, модель основной сессии GLM-5.4; причина — `дефект`: minor ревью круга 2): закрыты m-1, m-3, m-4, m-5 и вопросы Q-4…Q-6; m-2 принят как есть (parity с oracle, пересмотр — T-387); `c508074e`; `:core:editor:test` 631/631, профиль 171/171, `check.sh` SUCCESS; mutation control 46/51 (5 defense in depth; M39/M53 удалены как ненаблюдаемые) |
| 2026-12-12 | Ревью круга 3 (R-REVIEW-IND): PASS, 0 blocker / 0 major / 2 minor — [отчёт](../reviews/T-386-visible-projection-core-review-round3.md) |
| 2026-12-12 | Круг 4 (primary, модель основной сессии GLM-5.4; причина — `дефект`: minor ревью круга 3): закрыты m-6, m-7 и вопросы Q-B…Q-G; условие m-2 (KDoc `observe`); Q-E — решение владельца вместе с OQ-S066-1; `8a4c880c`; `:core:editor:test` 636/636, профиль 176/176, `check.sh` SUCCESS; mutation control 50/55 (5 defense in depth; M47 стал живым стражем) |
| 2026-12-12 | Ревью круга 4 (R-REVIEW-IND): PASS, 0 blocker / 0 major / 1 minor — [отчёт](../reviews/T-386-visible-projection-core-review-round4.md) |
| 2026-12-13 | Круг 5 (primary, модель основной сессии GLM-5.4; причина — `дефект`: minor ревью круга 4): закрыт m-1 (`TextNormalization`, выделение поля переносится через маппинг последней нормализующей команды), Q4-B, Q4-D, Q4-G; пин варианта Q-B с отказом; Q4-C → вход T-387; `d442487e`; red 124/3 (ровно три `R4-m1`), `:core:editor:test` 641/641, профиль 181/181, `check.sh` SUCCESS; mutation control 58/63 (5 defense in depth; новые M59…M66, M62, M55 переопределён) |
