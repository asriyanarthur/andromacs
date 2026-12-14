# T-387: State VisibleProjection в существующем Editor

- **ID:** T-387
- **Статус:** `done` 2026-12-13 (Dogfood подтверждён владельцем 2026-12-14: «t-387 ок»)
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
- Новый узкий `app/src/main/java/com/example/andromacs/feature/editor/StateVisibleProjectionAdapter.kt`
  и его хост реальной VM `EditorProjectionHost.kt` (добавлены в итерации 1).
- Итерация 2: `EditorOutputTransformation.kt` (заменил `OrgHighlightTransformation`
  и `FindOverlayTransformation` — у State-поля нет `VisualTransformation`),
  `EditorFindPanel.kt`; удалён `OrgHighlightTransformation.kt`.
- `scripts/connected-shard.sh` — полнота сьюта обновляется по фактическому raw `@Test`.
- Итерации 1–3, core: `ProjectedEditSession.kt`, `VisibleProjectionEditCompiler.kt`,
  `EditorBuffer.kt` (lazy source, packed large lines), `VisibleProjection.kt`
  (visible-run subsequence); тесты `ProjectedEditSessionInitialEditCountTest.kt`,
  `VisibleProjectionEditCompilerTest.kt`, `EditorBufferTest.kt`.
- JVM: `app/src/test/.../EditorViewModelWindowScrollTest.kt`, `EditorViewModelTest.kt`;
  новые (итерация 1): `StateVisibleProjectionAdapterTest.kt`,
  `EditorProjectionHostTest.kt`, `EditorViewModelProjectionEditTest.kt`.
- Новые production instrumented классы `app/src/androidTest/.../feature/editor/EditorStateProjectionTest.kt`,
  `EditorStateProjectionImeTest.kt` (real Gboard Korean + UK Compose, TalkBack и
  handwriting) и `EditorStateProjectionMemoryTest.kt`; общий test-only scaffold —
  `EditorStateProjectionTestBase.kt`.
- Instrumented: `app/src/androidTest/.../EditorScreenStateTest.kt`,
  `EditorWindowedScrollTest.kt`, `EditorWindowedNarrowedTest.kt`,
  `EditorTouchSelectionTest.kt`, `EditorMultiCursor*Test.kt` и новые профильные State tests.
  Итерация 3 дополнительно перевела все `GetTextLayoutResult` чтения на штатный
  `performSemanticsAction`: `EditorScreenTestBase.kt`, перечисленные классы и
  `EditorFindReplaceTest.kt`.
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
- Direct suffix terminal composition при reveal (OQ-S066-4): public API не отличает
  его от composing update. Bundled — fail-closed без source edit; после reveal —
  отдельная live-команда. Оба исхода имеют core paired и real IME guards.
- Полный список предусловий адаптера — «Вход для T-387» в T-386 (Q-1, Q-3, Q-8, Q-9
  ревью круга 2; остаток m-2: путь commit'а и `rebase` после каждой внешней правки —
  проверка на устройстве).

[OQ-S066-2]: ../OPEN-QUESTIONS.md
[OQ-S066-1]: ../OPEN-QUESTIONS.md
[T-390]: T-390-clamped-caret-input-dropped.md
[T-391]: T-391-find-last-match-clamped-at-end.md

## План интеграции (договор реализации, 2026-12-13)

Итерации идут по одной, каждая оставляет зелёное дерево и заканчивается
handoff-коммитом. Feature-toggle нет: поле переключается целиком в одной
итерации. Промежуточные итерации APK не выпускают (деплой — AC-7, последняя).

1. **Адаптер + вход VM + JVM-тесты** — выполнено 2026-12-13 (`b52e1e1f`, `477157f4`;
   поле ещё не переключено).
   - `ProjectedEditSession(initialEditCount)` — счётчик правок буфера на старте:
     сессия и VM держат одно значение (инвариант закреплён тестом; до этого
     сессия всегда начинала с `0`).
   - `ProjectionEffect.ApplySourceEdit(edit, selectionBefore)` — эффект несёт
     каноническую выборку, на которой была основана команда: владельцу
     нескольких курсоров нужно отличить правку у caret от прочей.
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
   - При активном MC правка мастера уходит в fan-out VM одним batch
     (`EditorViewModel.projectionFanOut`: классификация как в
     `classifyMcImeDiff`), после чего адаптер делает `rebase` (скрытых активных
     целей нет).
   - Хост реальной VM — `EditorProjectionHost`; диапазоны видимости =
     `EditorViewModel.projectionVisibleRanges()` (тот же срез, что получало
     legacy-поле: окно, иначе сужение, иначе документ; partial-EGV клипнет).
   - Reveal в оконном режиме (`projectionReveal`): политика окна вокруг строки
     true-point VM, если он скрыт (caret клампнут к краю), иначе вокруг
     последнего endpoint'а выборки; VM принимает это окно, так что следующий
     `syncVm` не требует старое. Лимит байт ADR-0020 сохраняет контроллер.
   - В `sync()` выборка сообщается VM только после правки или после выборки,
     которую выбрало само поле; отказ (reveal/stale) не сообщается — иначе VM
     следует за caret, оставленным на краю окна, и отменяет reveal.
   - Не проверено на JVM (нужен real IME — итерации 2–3): composition-пути
     адаптера (`finishComposition`, `cancelComposition`, отложенная видимость).
2. **Переключение поля** `EditorScreen` на public
   `BasicTextField(TextFieldState, scrollState=…)` без внешнего `verticalScroll`
   — **выполнено 2026-12-13** (см. «Как переключено» ниже); feature-toggle нет,
   legacy `TextFieldValue`-путь удалён.

   **Шаг 0 — зонды на эмуляторе** — выполнено 2026-12-13 (`3d509784`):
   `EditorStateProjectionTest` 8/8 на `andromacs_test` (API 35, Compose 1.10.2),
   три зелёных прогона подряд; XML `build/T-387-iter2-step0-probe.xml`, лог
   `build/T-387-iter2-step0-probe.log`; мутационный контроль instrumented-стражей
   C01–C04 — 4/4 (`build/mutation-t387/summary-connected-step0*.log`).
   - (a) подтверждено: composition tentative, `state.edit { replace(k, k, "") }`
     (public; `finishEditing()` — internal) завершает её; commit — одна правка,
     следующий commit — новая правка у caret; cancel возвращает base.
   - (b) javap, отдельным зондом не проверялось: каждый `state.edit {}` с
     изменением текста/selection завершает composition.
   - (c) `setSelection` и semantics `SetText` приходят **через**
     `InputTransformation`: эхо режется уже в transformation (фильтр
     наблюдателя — defense in depth, мутант C04 добивается только обоими);
     `SetText` применяется как live-правка сессии — поле вне проекции не остаётся.
   - (d) отступ `decorator` **статичен**: viewport = высота поля минус отступы
     (поле 630 px, отступы 42 + 294 → viewport 294 px), скроллится только текст,
     места после последней строки нет → нижний отступ find-панели S-043 FR-5
     (T-262) так не воспроизводится — [OQ-S066-3]. Свайп скроллит поле;
     `horizontalScroll` снаружи вместе с внутренним вертикальным скроллом
     работают, строка абзаца одна. Видимость, запрошенная при composition,
     применяется один раз после commit (в том же кадре, до наблюдателя).
   - (e) начальный caret — решение в итерации 2: `EditorContent` задаёт
     начальную выборку адаптера (legacy whole-file — конец текста, VM — `0`).
   - (f) методика: composition-сценарии в instrumented-тестах — одним блоком
     на UI-потоке (IME-вызов → `adapter.sync()`), как в спайке: с подключённым
     real IME composition завершается «между кадрами», асинхронный наблюдатель
     даёт гонку.

    **Как переключено (итерация 2, факты для ревью гейта):**
    - `EditorScreen`/`EditorContent` получают `projection: StateProjectionHost?`
      (route — `EditorProjectionHost(viewModel)`; `null` в прямых вызовах и
      preview — `StandaloneProjectionHost`: поле правит собственную копию буфера,
      показывает срез, который прежде собирался из props). Колбэки экрана
      `onTextChanged`/`onWindowTextChanged`/`onSelectionChanged` удалены вместе с
      проводкой в route: единственный write-path поля — `onProjectionEdit`,
      отчёт выборки — через хост. Методы VM `onTextChanged`/`onWindowTextChanged`
      не тронуты (JVM-тесты).
    - `FieldHost` (обёртка хоста в экране): выборка, выбранная полем, сбрасывает
      маркер scroll-сдвига (T-376 m-1) и возвращает доводку каретки.
    - Наблюдатель — `snapshotFlow { field.observation }` → `field.sync()`; перед
      чтением point команды вызывают `field.sync()` (`absoluteCursorOffset`).
      Команды, приходящие IME-коммитом (`M-s`-префикс, хорды ЙЦУКЕН, RET в mc),
      разбирает `field.commandInterceptor` (`consumeImeCommit`); исполняются
      после наблюдения отменённой команды — внутри transformation поле занято.
    - Синк-эффект (буфер/окно/сужение/selectionRequest/composition) →
      `field.syncVm(selection?)`; откладывание оконного сдвига при композиции
      (`shouldApplyWindowedSync`, `pendingWindowSync`) сохранено.
    - Подсветка: `EditorOutputTransformation` (`OutputTransformation` поля) —
      только стили: faces, find, текущий матч replace. JVM-тест — `stylesFor`
      (буфер `OutputTransformation` на plain JVM не создать).
    - Внутренний скролл поля сам доводит каретку до видимости при каждой смене
      текста/выборки (`TextFieldCoreModifier`). При scroll-driven сдвиге это
      дёргало бы вьюпорт обратно: на время этого сдвига курсор поля
      `Color.Unspecified` (`caretFollowSuspended`: выставляет коллектор на
      отчёте, снимают синк-эффект не-scroll-driven, команда поля, выборка
      пользователя, `showSelection`).
    - Исполнитель скроллов (`scrollCommands`) теперь принимает `By(delta)` и
      `CaretIntoView` (считается в свою очередь, после более ранних скроллов);
      «покой» (`settleScroll`) фиксируется, только когда очередь пуста и нет
      отложенного caret/anchor — иначе коллектор сообщал переходное положение
      окна как прокрутку, и VM сдвигала окно лишним чанком (ратчет 0→600,
      поймано на `EditorMultiCursorWindowedTest`).
    - Коллектор не считает прокруткой смещение, пришедшее вместе со сменой
      каретки (`scrollRestSelection`): это поле ведёт свой курсор.
    - Отступы — статичный `decorator` (16 dp); нижний отступ find-панели
      убран — дефолт B по [OQ-S066-3], доводка find/replace стала однократной
      (повтор возвращал бы вьюпорт к матчу на каждой правке).
    - Координаты: узел `editor-text` теперь покрывает и отступы; тап по
      planning-дате переводит координаты касания с учётом внутреннего скролла;
      тесты — через `fieldTouchPosition` (база).
    - Semantics: внутренний скролл State-поля не публикует
      `VerticalScrollAxisRange` — узел не «scrollable» для TalkBack/autofill;
      экран публикует его сам (`scrollState`).
    - `onTextLayout` State-поля вызывается во время measure текущего текста:
      отставание layout на кадр (T-335) ушло; guard'ы остались как дешёвые
      инварианты.
    - Адаптер: клампнутый caret — это граница, а не point. После reveal и при
      повторном сдвиге уже клампнутого курсора каноническая выборка снова
      берётся у владельца (`anchorToOwner`) — иначе окно, вернувшееся через
      курсор, оставляло его на прежней границе, а reveal показывал край окна.

    **Устаревшая карта точек** (номера строк на `477157f4`, до переключения):
   - 94 чтения `fieldValue` → `field.text`/`textLength`/`selection`/`composition`;
   - 8 записей: синк-эффект 2397/2462 → `field.syncVm(request)`; `onValueChange`
     3502/3518/3527/3546 → transformation + `commandInterceptor`; DatePicker
     3944 → `RangeEdit` строки + `syncVm`;
   - 7 `issueFieldSelection` и 4 `submitText` → `syncVm(selection)` / эффекты
     адаптера;
   - обработчики команд: синхронный `field.sync()` до чтения point;
   - тап по planning-дате: координаты касания + внутренний скролл;
   - `imeResyncTick` (ресинк value-based поля) больше не нужен;
   - отступы `EditorContentPadding` и `findBottomPad` — в `decorator` (статичные,
     текст под ними не скроллится); lower-find-pad — по [OQ-S066-3] (дефолт B:
     clamp к концу, пока владелец не решил).

[OQ-S066-3]: ../OPEN-QUESTIONS.md
[OQ-S066-4]: ../OPEN-QUESTIONS.md
3. **Instrumented**: `EditorStateProjectionTest`, `EditorStateProjectionImeTest`
   (real Gboard Korean, UK Compose, TalkBack, handwriting),
   `EditorStateProjectionMemoryTest`; именованные guards зелёные.
   - Общий test-only `EditorStateProjectionTestBase` держит реальный `EditorBuffer`
     и production-адаптер на public State-поле; spike-controller не используется.
     Сквозной `EditorRoute → real Gboard → VM → explicit save` проверяет точные байты.
   - Матрица real IME: direct commit/delete; Korean update/commit/cancel и следующий
     live key; UK direct + IME-internal Compose commit/cancel без ложного Android
     composition; focus loss на втором реальном State-контроле → один commit;
     deferred visibility; stale candidate; selection storm; TalkBack;
     handwriting insert/preview/delete; виртуальный EOF (обычная клавиша и Korean);
     composition на caret, клампнутом сменой видимости, → reveal+reject всего слова
     и retry в истинном point. Все формы имеют exact source/hidden/caret/edit oracle.
   - Memory: cold warmup + пять измеренных paired циклов на 400 КиБ и ≥1 МиБ,
     одинаковые open/typing/selection/fold-unfold/scroll/save. Критерий — медианы
     deltas ≤3× file, без дополнительного per-sample или transient-peak бюджета.
   - AC-6 fix-forward: `EditorBuffer.editableTextView()` — ленивый line-backed
     `CharSequence`; production host/length guards не создают полный `editableText`.
     `VisibleProjection` материализует только visible-run subsequence. Большие буферы
     дополнительно используют immutable packed `List<String>` (один joined text +
     checkpoint offsets вместо retained String на строку), а однородные separators —
     `body + last`; view использует тот же packed store, проходы
     сериализации/размеров читают packed-диапазоны без временных строк. Точность view
     и packed-списка (empty/LF/CRLF/BOM/final newline/Unicode, все индексы/
     subsequences/bounds, >1024 строк, правки) — JVM-тесты `EditorBufferTest`;
     существующий allocation guard `isDirty` сохранён.
4. **Гейт**: `check.sh`, visual light/dark, R-REVIEW-IND, деплой, документы.

## Формы классов независимого ревью, круг 1

Исходные находки: [круг 1 — 0 blocker / 4 major / 1 minor](../reviews/T-387-state-projection-review-round1.md).
До повторного PASS закрываются все формы, не только primary-репродьюсеры:

- **M-1, same-frame FIFO:** consumed RET → ordinary commit (выход из MC до одной
  правки master); RET → RET (после выхода второй newline обычный); ordinary →
  consumed RET (fan-out до выхода); consumed prefix → consumed prefix-command
  (второй разрешается только после первого); два consumed действия не
  перезаписываются. Классификатор и диспетчер читают live MC/keymap, не Compose
  snapshot до первого действия. Каждая instrumented-форма — один UI-task без
  `beginBatchEdit` (batch схлопывает команды); exact source/MC/undo либо JVM FIFO
  oracle. Отложенный candidate классифицируется заново после предыдущего действия.
- **M-2, deferred visibility × explicit selection:** collapsed и reversed selection
  маппятся после terminal commit через новую projection; collapsed дополнительно
  доказывает следующий live edit. Скрытый canonical endpoint вызывает reveal policy,
  stale visible offset применять запрещено.
- **M-3, canonical copy/cut:** M-x и hardware M-w, forward и reversed; exact canonical
  range/clipboard/source/folds и следующий edit из point после copy. Production
  adapter: первый cross-run CutText — reveal+reject без source edit, retry после
  reveal и PasteText имеют exact source/edit/point/clipboard.
- **M-4, постоянная линейная утечка:** для каждого stage сравниваются абсолютные
  settled large-side серии; robust median pairwise slope retained heap ≤ file/2 на
  measured cycle. Baseline и signed PSS/heap серии публикуются. Абсолютный PSS slope
  диагностический из-за независимого native/driver drift; прежние paired median ≤3×
  file и monotonic PSS/heap assertions не ослаблены. Mutation на 400 КиБ,
  удерживающий один large editor на цикл, падает именно на absolute heap guard;
  normal protocol зелёный для 400 КиБ и ≥1 МиБ.
- **m-1, pinned real IME:** уже установленный UK не принимается по package name:
  установленный base APK скачивается и сверяется с официальным SHA-256; при
  отсутствии/несовпадении ставится проверенный 2.2.1 либо provisioning fail-closed.
- **Гейт, off-main snapshot writer:** после Default-scanner вся публикация
  `readyHighlight` и связанные State-чтения возвращаются на `Main.immediate`;
  measure/SnapshotStateObserver race закрыт temporary Looper negative control и
  исходными narrowed/fling assertions, без test retry или новой изоляции.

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
6. На файле с `#+TITLE` перейти в конец → M-x `org-id-get-create` → явный save →
   повторить команду → появляется «У заголовка уже есть ID», а caret не уходит в начало.
7. В MC быстро выполнить RET+x и RET+RET → x идёт только в бывший master, второй
   RET вставляет один обычный newline, MC остаётся выключенным, undo откатывает
   одну текстовую правку. На selection через fold joint M-w копирует скрытые байты;
   первый cut делает reveal+reject без скрытой правки, retry/paste сохраняют point.

## Точка возобновления

Итерации 1–3 закрыты; итерация 3 — `e6f21c55`. В итерации 4 получен первый
независимый FAIL (0/4/1), все M-1…M-4/m-1 исправлены fix-forward. Финальный
контур исправлений: `check.sh` SUCCESS (app JVM 1396 + core editor 652),
connected **700/700** на канонических main+IME фазах (`build/connected-shard/20261213-191603/`),
Maestro 34 уникальных флоу зелёные на production Main-fix (18/18 + 16/17 и
R-RERUN `00,30a` 2/2), `check-90` PASS, visual State-редактора light/dark прочитан
(`build/visual-sanity/T-387-review2-main-fix-editor/`).
[R-REVIEW-IND круг 2 — PASS 0/0/0](../reviews/T-387-state-projection-review-round2.md);
повторный connected для stability — тоже 700/700 (`build/connected-shard/20261213-195553/`).
**T-387 закрыт.** Debug deploy на чистом HEAD `a54ce500`: APK 49 974 607 байт,
SHA-256 `3118f4325499e3b1f124ae3381e02dc8174b01c84396e6e3785c6343f4ed6f97`;
источник и копия совпадают, [реестр](../history/deployments.md). Dogfood из 7
пунктов подтверждён владельцем 2026-12-14 («t-387 ок»); M87 не закрыт,
продолжается T-388/T-389. Открыты
[OQ-S066-1], [OQ-S066-2], [OQ-S066-3], [OQ-S066-4]. Решения владельца по
T-390/T-391 не менять; Outline/B/C не восстанавливать.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-12 | Создан контракт после GO T-385; primary Kimi K3.1 Pro |
| 2026-12-13 | «Вход из T-386» дополнен фактами кругов 3–5 T-386 (нормализация текста команды кадра, `select()` между командой и наблюдателем, указатель на предусловия адаптера); primary — модель основной сессии (GLM-5.4) |
| 2026-12-13 | T-386 закрыт (ревью круга 6 PASS 0/0/0) — старт T-387 разрешён; в «Вход из T-386» добавлен предел selection-only команды после нормализующей (решение владельца, OQ-S066-1) |
| 2026-12-13 | Итерация 1 (primary — модель основной сессии, GLM-5.4): `ProjectedEditSession(initialEditCount)` и `ApplySourceEdit.selectionBefore` — `b52e1e1f`; `StateVisibleProjectionAdapter`, `EditorProjectionHost`, `onProjectionEdit`/`projectionFanOut`/`projectionVisibleRanges`/`projectionReveal` — `477157f4`. Новые JVM-классы: `EditorViewModelProjectionEditTest` 18, `StateVisibleProjectionAdapterTest` 16, `EditorProjectionHostTest` 11, `ProjectedEditSessionInitialEditCountTest` 4. `:app:testDebugUnitTest` 1391/1391, `:core:editor:test` 647/647 (`build/T-387-iter1-jvm.log`), `check.sh` SUCCESS (`build/T-387-iter1-check.log`), мутационный контроль 12/12 (`build/mutation-t387/summary-iter1.log`). Production-поле не переключено, APK не деплоился. Отличие от прежнего пути: в оконных и суженных углах байты теперь Emacs-exact (`replaceRanges`), а не построчная замена окна — закреплено тестами (Backspace, склеивающий слитую строку, не восстанавливает перенос) |
| 2026-12-13 | Шаг 0 итерации 2 (primary — модель основной сессии, GLM-5.4): зонды на эмуляторе — `EditorStateProjectionTest` 8/8 (composition tentative и публичное завершение, finish = одна правка + cancel, отложенная видимость, эхо IME двух видов, `SetText` через transformation, внутренний скролл со статичным отступом `decorator`, truncate-lines), мутации C01–C04 4/4 — `3d509784`; открыт OQ-S066-3 (отступ `decorator` статичен — нижний отступ find-панели S-043 FR-5 не воспроизводится; дефолт B) |
| 2026-12-13 | Итерация 2 — переключение поля (primary — модель основной сессии, GLM-5.4): `EditorScreen` на `BasicTextField(TextFieldState, inputTransformation, outputTransformation, scrollState, decorator)`; legacy `TextFieldValue`-путь, `imeResyncTick`, очередь IME-эха экрана, `OrgHighlightTransformation`/`FindOverlayTransformation` удалены; добавлены `EditorOutputTransformation`, `FieldHost`, `StandaloneProjectionHost`, `DeferredCommand`, `ScrollCommand`. Адаптер: `origin`/`visibleRanges`/`caretClamped`/`editSource`, `anchorToOwner`. Проверки: JVM 2040/2040 (`:app:testDebugUnitTest` 1393, `:core:editor:test` 647; `build/T-387-iter2-jvm-final.log`), `check.sh` SUCCESS (`build/T-387-iter2-check.log`), instrumented 263/263 — 15 классов редактора + `BufferDrawerFlowTest`, `FileDrawerTest`, `OccurScreenTest`, `KeysReviewReproTest`, `SharedKillRingFlowTest` (`build/T-387-iter2-instr-10.log`), Maestro smoke `00,30,30a` PASS (`build/T-387-iter2-maestro-smoke.log`; остальное — гейт итерации 4), visual light/dark прочитаны (`build/visual-sanity/T-387-iter2/`), мутации M01–M12 12/12 (`build/mutation-t387/summary-iter2.log`) + новые M13/M14 (`summary-iter2-new.log`). Тесты, переписанные под новые факты: `EditorWindowedScrollTest` (набор на клампнутый caret — reveal+reject, AC-4; прежний T-376 «набор идёт в каретку поля» = перенаправление), `EditorFindReplaceTest` (последний матч — дефолт B OQ-S066-3; тест переименован), `EditorTouchSelectionTest`/база (координаты касания), `EditorWindowedNarrowedTest` (layout читается на UI-потоке: с потока теста в `waitUntil` падало measure поля), `EditorProjectionHostTest` (отказ — не отчёт: регион жив; курсор после reveal — истинный), `StateVisibleProjectionAdapterTest` (FakeHost хранит отчёты; +тест возврата окна), `EditorOutputTransformationTest` вместо `OrgHighlightTransformationTest`. M01 выжил после `anchorToOwner` (отчёт стал идемпотентным по значениям) — страж усилен ассертом «регион переживает отказ». APK не деплоился |
| 2026-12-13 | Решение владельца по двум изменившимся поведениям итерации 2: оставить как есть, зафиксировать как баги — [T-390](T-390-clamped-caret-input-dropped.md) (ввод на клампнутый caret отбрасывается; варианты A/B/C) и [T-391](T-391-find-last-match-clamped-at-end.md) (последний матч поиска не на 10% от верха; дефолт B OQ-S066-3). OQ, шапки S-029/S-043, BACKLOG обновлены |
| 2026-12-13 | Итерация 3 (primary Kimi K3.1 Pro): production adapter получил общий test-only State harness, `EditorStateProjectionImeTest` 16/16 (fresh/real Gboard Korean update/commit/cancel, focus loss = один commit, UK direct/Compose commit/cancel, TalkBack, handwriting, EOF, clamped fold + retry, stale/selection storm и сквозной EditorRoute→VM→save), `EditorStateProjectionMemoryTest` 2/2 (400 КиБ + ≥1 МиБ, все paired heap/PSS/leak checks; raw серии — `build/T-387-iter3-memory-{400k,megabyte}-logcat.txt`). AC-6 red→green: lazy `editableTextView`, packed large lines + checkpoint index + uniform endings, allocation-free служебные проходы. Layout race устранён переводом всех `GetTextLayoutResult` на `performSemanticsAction`. Новый OQ-S066-4: bundled direct suffix fail-closed, после reveal — новая live-команда; paired core + real IME guards. Полный guards 95/95 (`build/T-387-iter3-guards-final-2.log`, `…-guards.xml`), JVM app 1393/1393 + core 652/652 (`build/T-387-iter3-jvm-final.log`), `check.sh` SUCCESS (`build/T-387-iter3-check.log`). Мутации M01–M14 14/14, C02/C04 2/2, C05–C09 5/5 (C07 сужен до уникального insert-блока; `build/mutation-t387/summary-*iter3*`). `connected-shard.sh` raw expected = 688. APK на промежуточной итерации не выпускался |
| 2026-12-13 | Итерация 4, разбор первого connected: оба шарда исполнили 688 тестов, 8 падений (`build/connected-shard/20261213-110149/`). На AVD2 отсутствовали Unexpected Keyboard и memory fixture; добавлены pinned official UK 2.2.1 provisioning/preflight (SHA-256 сверен с T-385) и push fixture на оба AVD. Изолированный production IME на AVD1 сначала 15/16: Gboard EOF Space пришёл отдельной live-командой после `박`, а не bundled; oracle теперь принимает ровно две доказанные wire-формы с exact edits/source/caret, затем 16/16 (`build/T-387-iter4-ime-isolated-2.log`). UK Compose corner-swipe 30×30 давал `m` в raw/series/platform формах; платформенный swipe 60×60 внутри `m` — 2/2 и полные production+State real IME 27/27 (`build/T-387-iter4-uk-swipe-methods-2.log`, `…-ime-swipe-rerun-2.log`); зафиксировано в testing-flaky п.47. Память 400 КиБ/1 МиБ на AVD2 зелёная в 37-тестовом прогоне до позднейшего test-only swipe-fix. Итоговая печать первого скрипта оборвана собственной in-place правкой работающего Bash; shard raw/rc полные, урок — lessons. Полный повтор — впереди |
| 2026-12-13 | Второй полный connected (`build/T-387-iter4-connected-final.log`, `build/connected-shard/20261213-113345/`): шард 1 — 338/338; шард 0 — 350 с 3 падениями. Whole-document Korean helper не выставлял UiAutomation windows — вынесен общий `prepareAccessibility` для whole/folded форм. ScrollBy вызывался вручную с test thread; все шесть форм в editor/spike переведены на `performSemanticsAction`, два оставшихся GetTextLayoutResult в feature/review — тоже. Минимальный краш `selectionStorm` → `fling` разобран A/B: setup/restart/storm по отдельности зелёные, сочетание в одной Activity красное. Positive-control explicit restart и storm разделены на самостоятельные тесты production и State-spike без потери assertions; ожидаемая полнота 690. Результат: production IME + Windowed 24/24 (`build/T-387-iter4-ime-windowed-split.log`), остальные изменённые memory/spike/review 124/124 (`build/T-387-iter4-semantics-fix-rest.log`). Полный повтор — впереди |
| 2026-12-13 | Третий полный connected (`build/T-387-iter4-connected-final-2.log`, `build/connected-shard/20261213-121648/`): шард 0 — 352/352, шард 1 — Process crashed на `fling` после real IME. Разделения restart/storm оказалось недостаточно. Точный состав shard 1 воспроизвёл краш; последовательный A/B сузил до `handwritingDelete → fling` (preview-only и insert зелёные, delete без reveal тоже красный). Во всех трёх real-IME классах добавлены 300 мс после gesture SUCCESS и teardown `clearFocus → hide IME → Compose idle → UiAutomation idle`; production+Windowed 24/24 (`build/T-387-iter4-ime-windowed-cleanup.log`), оба spike+Windowed 27/27 (`build/T-387-iter4-spikes-windowed-cleanup.log`). Полный повтор — впереди |
| 2026-12-13 | Четвёртый connected (`build/T-387-iter4-connected-final-3.log`, `build/connected-shard/20261213-124706/`) — **690/690 PASS**. Полный Maestro: шард 1 — 18/18 + check-90 FAIL=0; шард 2 — 16 PASS + `98_id_create` FAIL. Снимок показал caret на `#+TITLE`: начальный canonical selection поля не публиковался VM, и первая внешняя M-x правка делала rebase на stale `host.selection=0`. C-x save route-тест с exact point PASS — save не виноват. Instrumented red→green: `#+TITLE` перед первым заголовком + повтор ДО undo/redo (`…-id-initial-point-red-2.log` / `…-green.log`). Добавлен одноразовый `reportSelectionToOwner()` при `LaunchedEffect(field)` + JVM handshake guard. Исходный Maestro `00,98` после фикса PASS (`build/T-387-iter4-maestro-98-fixed.log`). Изменилась production-логика — полный connected/Maestro повторяются на финальном коде |
| 2026-12-13 | Повтор после initial-selection fix: шард 1 — 338/338, шард 0 — Process crashed на Narrowed после 9 IME (`build/connected-shard/20261213-133045/`). Cleanup снизил, но не устранил общий UiAutomation/SnapshotStateObserver риск; hidden `disconnect()` не существует в public SDK и попытка была полностью отменена. `connected-shard.sh` теперь исполняет main с `notClass` трёх real-IME классов, затем те же методы отдельной `am instrument`-сессией с `class`, тем же shardIndex; логи/RC/счётчики обеих фаз обязательны и входят в 690. Это process isolation, не пропуск тестов |
| 2026-12-13 | Main-only повтор после process isolation всё ещё содержал observer crash; A/B дал `EditorStateProjectionTest.composingText… → fling`. Общие State/Editor базы теперь делают явный `setContent {}` + idle в `@After` до Activity teardown; production-only hidden `disconnect()` не использовался (в SDK его нет, попытка отменена). Минимальная пара и расширенные projection+IME+narrowed+windowed — 34/34 (`build/T-387-iter4-dispose-broad.log`). Полный повтор — впереди |
| 2026-12-13 | Итерация 4, фикс-круг ревью 1 (primary Kimi K3.1 Pro): M-1 — FIFO deferred candidates с повторной классификацией; M-2 — mapping explicit selection после terminal reissue + reveal скрытого endpoint; M-3 — обе M-w ветки на canonical absolute range; M-4 — absolute large-side heap slope на каждом stage + mutation control; m-1 — digest уже установленного UK. Добавлены 10 connected guards (+2 JVM), все формы перечислены выше; RET→RET сначала красный (второй newline потерян), после live MC/keymap dispatch 4 same-frame формы зелёные (`build/T-387-review2-m1-live-mode-green.log`). `check.sh` SUCCESS (app 1396, core editor 652; `build/T-387-review2-check.log`), connected **699/699** (`build/T-387-review2-connected.log`, `build/connected-shard/20261213-170906/`), M-4 normal PASS + mutation RED по heap slope (`…-m4-final-green.log`, `…-m4-final-mutation-red.log`). Maestro: шард 1 — 16 PASS + 101/111 FAIL на drawer overscroll, шард 2 — 17/17; исходные `00,101,111` — 3/3 PASS (`build/T-387-review2-maestro-rerun-101-111.log`), итого 34 уникальных флоу; `check-90` FAIL=0. Visual State-редактора light/dark прочитан (`build/visual-sanity/T-387-review2-editor-open/`). Ожидается независимый круг 2; APK не выпускался |
| 2026-12-13 | Гейт после R-ESC (read-only architect, затем primary): off-main `readyHighlight` после Default-scanner доказан temporary Looper-check на обоих narrowed; production effect теперь публикует через `Dispatchers.Main.immediate`, scanner остаётся Default. Negative control RED и narrowed 2/2 + fling 1/1 GREEN сохранены (`build/T-387-review2-highlight-{thread-negative-control,main-green,main-fling-green}.log`). Временные isolation/polling откачены. `check.sh` SUCCESS + connected **700/700** без дополнительных фаз (`build/T-387-review2-{check-main-fix,connected-main-fix}.log`). Полный Maestro на этом коде: 18/18 + 16/17 (30a — известный drawer п.43), `00,30a` 2/2 PASS, итого все 34 уникальных; check-90 FAIL=0. Повторяющийся drawer-класс вынесен в [T-392](T-392-maestro-drawer-file-lookup.md). Visual editor Main-fix light/dark PASS. Деплой ждёт R-REVIEW-IND |
| 2026-12-13 | [Независимый круг 2](../reviews/T-387-state-projection-review-round2.md) — **PASS 0 blocker / 0 major / 0 minor**; отчёт закоммичен `5db54130`, код/тесты — `d637fea2`. Stability-повтор полного connected — **700/700** (`build/T-387-review2-connected-main-fix-stability.log`, `build/connected-shard/20261213-195553/`). Кругов ревью: 2; причина второго — дефект. Следующий шаг — debug APK на чистом HEAD и Dogfood |
| 2026-12-13 | Debug deploy выполнен на чистом HEAD `a54ce500`: `andromacs-app-debug-arm64-v8a.apk`, 49 974 607 байт, SHA-256 `3118f4325499e3b1f124ae3381e02dc8174b01c84396e6e3785c6343f4ed6f97`; sha источника/копии совпадает, `BuildConfig.GIT_COMMIT=a54ce500`. Запись в [реестре](../history/deployments.md). T-387 done; Dogfood ожидает владельца, M87 не закрыт |
| 2026-12-14 | Владелец подтвердил Dogfood T-387 («t-387 ок», чек-лист из 7 пунктов); сборку владелец не уточнял — в папке тестирования на момент подтверждения была верхняя строка реестра (`039438c9`, T-395 круг 2; код T-387 входит). OQ-S066-1…4 и решения по T-390/T-391 («пока как есть») без изменений; R-DEBT = 0; следующая — T-388, старт по команде |
