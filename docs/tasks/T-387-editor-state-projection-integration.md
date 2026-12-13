# T-387: State VisibleProjection в существующем Editor

- **ID:** T-387
- **Статус:** `in-progress` (2026-12-13, итерация 1)
- **Milestone:** M87 (S-066, этап 4a)
- **Спека/ADR:** [S-066](../specs/S-066-editor-only-org-buffer.md),
  [ADR-0027](../adr/0027-editor-only-visible-projection.md)
- **Движок (R-ENGINE):** `нативно/Kotlin + существующий Rust parser`; новых deps нет.
- **Зависимости:** от T-386; на T-388.

## Цель и текущая база

Подключить T-386 к существующему windowed Editor через public
`BasicTextField(TextFieldState, scrollState=…)`, сохранив один EditorBuffer и текущий
save/undo/MC/narrowing путь. Legacy `TextFieldValue` captured-token protocol в новую
projection не переносится.

Текущие точки:

- `app/src/main/.../feature/editor/EditorScreen.kt`: legacy `TextFieldValue`,
  `fieldValue`/`rememberSaveable` около 1333–1356 и window sync около 4035+.
- `EditorViewModel.kt`: `EditorWindowState`, `onWindowTextChanged` (823),
  `onTextChanged` (741), `onSelectionChanged` (2176),
  `onWindowScrolledToLine` (3389). Эти абсолютные VM-контракты сохранить либо явно
  адаптировать, не создавая god-VM.

## Файлы

- `app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt`,
  `EditorViewModel.kt`.
- Новый узкий `app/src/main/java/com/example/andromacs/feature/editor/StateVisibleProjectionAdapter.kt`.
- JVM: `app/src/test/.../EditorViewModelWindowScrollTest.kt`, `EditorViewModelTest.kt`.
- Новые production instrumented классы `app/src/androidTest/.../feature/editor/EditorStateProjectionTest.kt`,
  `EditorStateProjectionImeTest.kt` (real Gboard Korean + UK Compose, TalkBack и
  handwriting) и `EditorStateProjectionMemoryTest.kt`.
- Instrumented: `app/src/androidTest/.../EditorScreenStateTest.kt`,
  `EditorWindowedScrollTest.kt`, `EditorWindowedNarrowedTest.kt`,
  `EditorTouchSelectionTest.kt`, `EditorMultiCursor*Test.kt` и новые профильные State tests.
- Spike package остаётся test-only источником регрессов, не production dependency.

## Вход из T-386 (pure-примитивы)

`core/editor`: `VisibleProjection` (отображение), `VisibleProjectionEditCompiler`
(правка → `RangeEdit`), `ProjectedEditSession` (машина состояний поля и источника).
Адаптер не пишет собственный compiler и не копирует harness спайка.

- Сессия владеет ни буфером, ни полем: эффекты применяются по порядку —
  `ApplySourceEdit` → `EditorBuffer.replaceRanges` (один эффект = один undo-шаг),
  `RewriteField`/`MoveSelection` → `state.edit`.
- `source` — `buffer.editableText()` либо lazy `CharSequence` над строками буфера;
  за вызов сессия читает видимый текст и диапазон правки, не весь документ.
- Правка вне поля (Emacs-команда, undo/redo, M-x, reload) → `rebase(editCount, …)`:
  без этого сессия восстанавливается сама, но теряет команду поля.
- `ProjectionRevealPolicy` для оконного режима обязан сохранять лимит байт
  ADR-0020; selection после reveal обязан быть видимым (иначе политика
  переопределяется полным раскрытием).
- Copy — `projection.canonicalText(source, absoluteSelection)` (скрытые байты
  включаются, ADR-0027 §5); ordinary kill/cut через compiler — reveal+reject.
- До `select` и fold/narrow/sparse — finish/cancel composition: `select` при
  открытой сессии бросает `IllegalArgumentException` (текст tentative).
- Тап на joint: адаптер передаёт affinity (`START`/`END`) по позиции касания;
  affinity действует только для collapsed caret — при выделении вставка на стыке
  идёт со стороны run'а выделения, стык вне выделения — reveal+reject.
- Граница документа: вставка в виртуальном конце сохраняет финальный перенос
  (семантика `replaceRanges`) — расходится с прежним оконным путем поля;
  сверить с characterization T-383, вопрос — OQ-S066-1.
- Cancel: `cancelComposition(fieldValue, field.composition != null, source)` — до
  сброса composition поля. Пока поле composing — composition отменяется; уже
  закоммиченный IME текст не теряется.
- `RewriteField` обязан завершить composition поля (по javap сборки спайка
  `TextFieldBuffer.replace` вызывает `commitComposition` — подтвердить на устройстве
  в `EditorStateProjectionImeTest`). Флаг composition в
  `observe`/`requestVisibility`/`reveal` передавать реальный
  (`state.composition != null`), не значение сессии по умолчанию.
- `ProjectionRevealPolicy` — обязательный аргумент конструктора сессии (дефолта нет).
  Запрос уже опубликованной видимости — no-op; реальная смена видимости в одном кадре
  с live-командами делает их stale (не делать reissue по асинхронному parse в кадре
  ввода).
- Проверить на real IME (наблюдения O-1/O-2 ревью T-386): `finishComposingText` и
  сброс composition при потере фокуса идут через `InputTransformation`; echo-команда
  после `RewriteField`; ввод на клампнутом caret ([OQ-S066-2]).
- Affinity (наблюдения O-6/O-7 ревью T-386): сессия хранит одно значение и меняет
  его только в `select()`, поэтому после правок caret может оказаться на стыке с
  прежней affinity; дефолт `START`, и point в конце заголовка при folding даёт кламп.
  Адаптеру задавать affinity по тапу; выводить ли её ещё и из истории правок — решить
  на dogfood T-388 вместе с [OQ-S066-2].
- Нормализация текста командой кадра (круги 3–5 T-386): после команды, свернувшей
  переносы строк (CRLF через IME), следующая команда того же кадра stale; выделение,
  показанное полем, переносится через маппинг последней нормализующей команды
  (`ProjectionCompileResult.Edited.normalization`). Composition, начатая в одном кадре
  с нормализующей командой, отбрасывается — решение владельца вместе с OQ-S066-1
  (Q-E/Q4-E): проверить на устройстве, воспроизводится ли этот тайминг на real IME.
- `select()` между командой и наблюдателем (круг 4–5 T-386): команда, основанная на
  другом выделении, stale; отказ переписывает поле — composition закончена, следующая
  composing-команда — новая сессия на опубликованном значении. Та же позиция с другой
  affinity команду не отбрасывает: commit компилируется с новой affinity (Q4-C).
- Selection-only команда после нормализующей того же кадра — stale (предел T-386,
  закреплён пином; Q6-B ревью круга 6): выбранное выделение в одном кадре теряется, при
  наблюдателе между командами сохраняется. Вести ли её через маппинг — решение владельца
  вместе с OQ-S066-1; здесь — проверить, достижимы ли такие команды на реальном поле.
- Полный список предусловий адаптера — «Вход для T-387» в T-386 (Q-1, Q-3, Q-8, Q-9
  ревью круга 2; остаток m-2: путь commit'а и `rebase` после каждой внешней правки —
  проверка на устройстве).

[OQ-S066-2]: ../OPEN-QUESTIONS.md

## План интеграции (договор реализации, 2026-12-13)

Итерации идут по одной, каждая оставляет зелёное дерево и заканчивается
handoff-коммитом. Feature-toggle нет: поле переключается целиком в одной
итерации. Промежуточные итерации APK не выпускают (деплой — AC-7, последняя).

1. **Адаптер + вход VM + JVM-тесты** (поле ещё не переключено).
   - `ProjectedEditSession(initialEditCount)` — счётчик правок буфера на старте:
     сессия и VM держат одно значение (инвариант закреплён тестом; до этого
     сессия всегда начинала с `0`).
   - `EditorViewModel.onProjectionEdit(edit)` — единственный write-path правки
     поля вне MC: `buffer.replaceRanges(listOf(edit))`, один undo-шаг; сужение,
     маркер EGV и окно пересчитываются существующими helper'ы VM.
   - `StateVisibleProjectionAdapter`: владеет `TextFieldState`, `ScrollState` и
     сессией. `inputTransformation` → `requestLive` (отказ — `revertAllChanges`);
     `sync()` — наблюдатель public State: тот же вызов идёт из `snapshotFlow` и
     синхронно из обработчиков команд, поэтому буфер не отстаёт от поля, когда
     команда читает point. Эффекты применяются по порядку: `ApplySourceEdit` →
     хост (VM), `RewriteField`/`MoveSelection` → `state.edit`.
   - Видимость: после правки поля поле держит диапазоны сессии (правка не
     переписывает поле); окно VM запрашивается через `requestVisibility` только
     при внешнем сдвиге/прыжке/сужении — одинаковые runs дают no-op.
   - При активном MC правка мастера уходит в fan-out VM одним batch, после чего
     адаптер делает `rebase` (скрытых активных целей нет).
2. **Переключение поля** `EditorScreen` на public
   `BasicTextField(TextFieldState, scrollState=…)` без внешнего `verticalScroll`:
   перехваты `onValueChange` (префикс `M-s`, окно модификаторов, mc) переезжают
   в transformation; отступы и рисунок курсора-блока/fake-курсоров — в
   `decorator` (координаты текста); тап на planning-дату пересчитывает
   координаты с учётом внутреннего скролла.
3. **Instrumented**: `EditorStateProjectionTest`, `EditorStateProjectionImeTest`
   (real Gboard Korean, UK Compose, TalkBack, handwriting),
   `EditorStateProjectionMemoryTest`; именованные guards зелёные.
4. **Гейт**: `check.sh`, visual light/dark, R-REVIEW-IND, деплой, документы.

## Acceptance criteria

- **AC-1.** Public State/InputTransformation/ScrollState, без внешнего verticalScroll,
  private API, собственного InputConnection/LazyColumn и feature-toggle.
- **AC-2.** Live same-frame/stale/direct-prefix/composition/cancel идентичны T-386;
  visibility deferral и следующий live key работают на whole/windowed документах.
  Narrowing при активном MC/composition выполняет `finish composing → exit MC →
  apply visibility`; скрытых активных MC-целей нет, следующий ввод даёт один видимый edit.
- **AC-3.** Absolute point/mark/reversed selection, real handles, TalkBack/handwriting
  и visible TextLayoutResult не регрессируют; semantics/autofill содержат только окно.
  Copy через fold joint возвращает exact canonical source range включая hidden bytes,
  без decoration и без изменения point/folds. Ordinary cross-run kill/cut сначала
  reveal+reject; retry после reveal и paste имеют exact source/clipboard/point oracle.
- **AC-4.** Chunk threshold/single-flight/anchor/counter-scroll и retained selection;
  outside-chunk selection fail-closed, следующий edit не перенаправляется.
- **AC-5.** Narrowing/BEGV/EGV, search/replace, dirty/undo/redo, Back/kill,
  explicit save/conflict используют существующие пути. MC fan-out — только общий batch
  API + hidden/stale guards; fold/narrow/sparse не оставляют скрытых активных целей.
  Folding UI пока отсутствует; Org parity — T-388.
- **AC-6.** 400 КиБ/≥1 МиБ profile без FATAL/ANR/binder overflow; latency бюджеты PASS.
  После cold warmup пять stage-paired циклов имеют median retained heap и PSS delta
  ≤3× file на каждом stage; signed raw deltas/spread/continuous before/peak/after/
  settled и leak/post-stage assertions опубликованы. Полный source не попадает в binder.
- **AC-7.** JVM + все именованные ниже instrumented/real IME/memory классы, check.sh,
  visual light/dark и R-REVIEW-IND зелёные; debug deploy выполнен. Обязательные
  SKIP/NOT-RUN запрещены; каждая команда сохраняет XML/log в `build/T-387-*`.

## Проверки

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest :core:editor:test
adb -s emulator-5554 push test-fixtures/org/large-400k.org \
  /data/local/tmp/andromacs-t385-large-400k.org
T387_STATE_GUARDS='com.example.andromacs.feature.editor.EditorStateProjectionTest,com.example.andromacs.feature.editor.EditorStateProjectionImeTest,com.example.andromacs.feature.editor.EditorStateProjectionMemoryTest,com.example.andromacs.feature.editor.EditorScreenStateTest,com.example.andromacs.feature.editor.EditorWindowedScrollTest,com.example.andromacs.feature.editor.EditorWindowedNarrowedTest,com.example.andromacs.feature.editor.EditorTouchSelectionTest,com.example.andromacs.feature.editor.EditorMultiCursorTest,com.example.andromacs.feature.editor.EditorMultiCursorWindowedTest,com.example.andromacs.feature.editor.EditorMultiCursorPerfTest,com.example.andromacs.feature.editor.EditorMarkKillRingTest,com.example.andromacs.feature.editor.EditorRegionMotionTest'
ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class="$T387_STATE_GUARDS"
# EditorStateProjectionImeTest обязан содержать fresh Gboard Korean update/commit/cancel,
# UK direct + Compose-key commit/cancel, TalkBack и handwriting exact source/hidden/caret.
# EditorStateProjectionMemoryTest исполняет полный AC-6 protocol; превышение median = FAIL.
./scripts/check.sh
./scripts/visual-sanity.sh
```

Каждый AC сопоставляется с XML/log соответствующего класса; mutation controls для hidden
MC fan-out, UK Compose, canonical copy/kill и paired median >3× обязаны делать команду
красной.

## Запреты

Нет второго Editor/Outline renderer, нового write-path/save autosave, собственного IME,
parser-per-keystroke, полного source в semantics и соседнего рефакторинга вне контракта.

## Dogfood-чек-лист

1. Открыть большой файл → видимое окно, обычный ввод без скрытых изменений.
2. Сделать выделение вперёд/назад → scroll через chunks сохраняет диапазон и позицию.
3. Во время composing прокрутить через window threshold и выполнить narrowing → после
   terminal+MC-exit reissue применяется один раз, composition/selection не теряются.
4. Выполнить undo/redo и явный save → байты файла и конфликт-путь как прежде.
5. Проверить narrowing + поиск + MC → нет невидимого ввода/выхода за bounds.

## Точка возобновления

Старт после T-386 done и ADR accepted. Любой No-Go интеграции исправляется fix-forward;
Outline/B/C не восстанавливаются.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-12 | Создан контракт после GO T-385; primary Kimi K3.1 Pro |
| 2026-12-13 | «Вход из T-386» дополнен фактами кругов 3–5 T-386 (нормализация текста команды кадра, `select()` между командой и наблюдателем, указатель на предусловия адаптера); primary — модель основной сессии (GLM-5.4) |
| 2026-12-13 | T-386 закрыт (ревью круга 6 PASS 0/0/0) — старт T-387 разрешён; в «Вход из T-386» добавлен предел selection-only команды после нормализующей (решение владельца, OQ-S066-1) |
