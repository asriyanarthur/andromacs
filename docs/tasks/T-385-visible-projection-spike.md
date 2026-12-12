# T-385: VisibleProjection — обязательный Go/No-Go спайк на editor-only дереве

- **ID:** T-385
- **Статус:** `done` 2026-12-12 (спайк GO R11; ADR-0027 accepted ADR R-REVIEW-IND круг 2)
- **Milestone:** M87 (P-012/S-066, этап 2)
- **Связь со спецификацией:** [S-066](../specs/S-066-editor-only-org-buffer.md)
  §5/§7, [P-012](../proposals/P-012-unified-file-buffer.md) §5,
  [ADR-0020](../adr/0020-windowed-editor.md).
- **Обоснование выбора движка:** `нативно/Kotlin` — Compose input/projection;
  Rust parser остаётся существующим derived-structure engine, write-path не
  создаётся. Никаких новых зависимостей.

## Цель и границы

Проверить кандидат A: BasicTextField получает реальную видимую проекцию, а
projected edits компилируются в абсолютные source edits. B (raw window +
non-identity VisualTransformation) — только falsification-control. C и любой
собственный IME/LazyColumn запрещены. Outline уже удалён T-384 и не является
точкой возврата ни при каком результате.

До Go спайк живёт только в test/androidTest и отчёте: production editor не
переключается на эксперимент, feature-toggle и новый write-path не добавляются.
После Go primary пишет новый ADR, DECISIONS и задачи этапов 3–5. При No-Go ADR
не принимается; M87 blocked для нового R-ARCH, B/C не подставляются.

## Фактическая база и локальные артефакты

`gradle/libs.versions.toml`: Compose BOM `2026.01.01`, фактические UI/foundation
артефакты `1.10.2`. Обязательные локальные входы (hash-каталог выбирается glob):

```text
~/.gradle/caches/modules-2/files-2.1/androidx.compose.foundation/
  foundation-android/1.10.2/*/foundation.aar
~/.gradle/caches/modules-2/files-2.1/androidx.compose.ui/
  ui-android/1.10.2/*/ui.aar
  ui-text-android/1.10.2/*/ui-text.aar
  ui-test-junit4-android/1.10.2/*/ui-test-junit4.aar
```

Распаковать `classes.jar` только в `build/spike-t385/`; `jar tf`/`javap -c -p`
для CoreTextField, TextFieldDelegate, RecordingInputConnection, TextFieldSemantics
и связанных OffsetMapping/EditProcessor классов. Не использовать исходники другой
версии/androidx-main как доказательство. В отчёт — пути, версии и фактические
сигнатуры/ограничения; private API в решении запрещены.

## Тестовый harness (контракт)

- `app/src/androidTest/java/com/example/andromacs/feature/editor/spike/VisibleProjectionSpikeTest.kt`:
  минимальный test-only Composable на существующем `BasicTextField`, immutable
  source + explicit source/visible runs, absolute point/selection и versioned
  `onValueChange`. Fold decoration «…» рисуется отдельно и не входит в field text.
- `.../ProjectionFalsificationSpikeTest.kt`: кандидат B в отдельном test-only
  harness; никакого production fallback. Фиксирует, какие raw offsets/IME/a11y
  действительно видят/изменяют скрытый текст; отсутствие краша не считается Go B.
- `.../StateTokenFeasibilitySpikeTest.kt`: отдельный минимальный harness на public
  `BasicTextField(TextFieldState, scrollState=…)`; без внешнего scroll modifier и
  captured Compose lambda. `InputTransformation` даёт фактические `originalText`/
  `originalSelection` и public origin; четыре blocking-теста: два same-frame commit,
  post-edit selection, no-net finish→live commit и precomputed-before-finish negative.
  Negative обязан завершаться `RejectStale` до source mutation. Это feasibility gate,
  не полный port IME/selection/projection и не основание для Go без остальных AC.
- `.../StateScrollProjectionSpikeTest.kt`: следующий blocking-gate
  `stateInternalScroll_chunkShiftThenRealHandleDrag_preservesProjectionAndAnchor`;
  ≥1 МиБ source + giant fold, public internal `ScrollState`, реальные swipe через
  chunk thresholds, exact source-line/pixel anchor после counter-scroll в обе стороны,
  single-flight, deferred shift при composition и real selection-handle drag.
  Semantics/FillableData ограничены текущим окном; source/dirty/undo неизменны.
- При необходимости чистые helpers спайка — только под тем же spike test package;
  production `VisibleProjection` и универсальный edit-compiler — уже следующая
  задача после ADR, чтобы спайк не превратился в скрытую массовую реализацию.
- Реальные вводы через существующие Compose/instrumentation helpers Editor*Test;
  Gboard и Unexpected Keyboard — на эмуляторе/доступном устройстве, TalkBack и
  handwriting получают либо фактический PASS, либо честный NOT-RUN с No-Go, если
  обязательный риск не проверен. Robolectric не заменяет real IME.

## Матрица и Acceptance criteria

- **AC-1 (artifacts).** Разобраны именно локальные 1.10.2 классы; документированы
  координаты onValueChange, InputConnection getTextBefore/AfterCursor,
  deleteSurroundingText(InCodePoints), setComposingText, setSelection и semantics
  ACTION_SET_TEXT/SET_SELECTION. Доказано, какие данные видит IME/autofill/a11y.
- **AC-2 (safe edits).** Для A: insert/replace внутри run, collapsed/forward/
  backward selection, Backspace/Delete/replace на каждом fold joint и через runs,
  emoji/surrogate/combining/RTL, copy/cut/paste. Неоднозначная правка даёт
  reveal+reject: bytes/dirty/undo/скрытый текст неизменны; повтор после reveal
  редактирует только видимый run. B получает отдельные фактические выводы.
- **AC-3 (IME/selection).** Gboard commit и настоящие Android composing update/
  commit/cancel; Unexpected Keyboard commit и его IME-internal Compose-key
  commit/cancel; hardware Backspace/Delete, taps/drag/handles, setSelection и
  ACTION_SET_TEXT/SET_SELECTION не оставляют невидимый caret/скрытый ввод.
  **Уточнение владельца 2026-12-12:** Unexpected Keyboard 2.2.1 не публикует
  Android `composition` на обычном и Compose-key путях (только `commitText`), поэтому
  для него capability-based PASS — direct commit + Compose + e + ' → `é` и отмена
  повторным Compose без source edit; это не подмена Android composition, которая
  обязательна и проверяется на Gboard Korean. Старый callback по
  identity/editCount/projection отброшен; selection-only echo и restartInput не
  зацикливаются. TextLayoutResult соответствует visible offsets.
- **AC-4 (visibility/bytes).** Fold/unfold/reveal и view-only window shift не
  меняют source/dirty/undo; активная composition откладывает fold/window reissue
  на whole и windowed документах. Narrowing/BEGV/EGV, CRLF, BOM, final/no-final
  newline, empty/all-hidden и hidden match reveal покрыты. Ellipsis не попадает в
  field/selection/copy/file.
- **AC-5 (large/perf).** 400 КиБ fixture и synthetic ≥1 МБ, включая один giant
  folded subtree: открытие, fold/unfold, typing, selection, scroll и save без
  FATAL/ANR/binder overflow; собраны latency/autofill/memory факты и сравнение с
  docs/11/ADR-0020. Полный source не публикуется в semantics/autofill. По решению
  владельца 2026-12-12 retained heap/PSS используют cold warmup + пять stage-paired
  циклов и median deltas ≤3× file; воспроизводимое PSS-превышение 5/5 или 4/5 при
  малом baseline spread — FAIL, raw outliers публикуются, отдельного transient peak
  limit нет.
- **AC-6 (decision).** Все обязательные строки матрицы имеют reproducible test/
  artifact и PASS/FAIL. Отчёт формулирует однозначный Go только при полном S-066
  §7 критерии. При любом скрытом edit/private API/недетерминированном diff/
  потере composition-selection — No-Go. Любой обязательный тест/бюджет в
  `SKIP`/`NOT-RUN` — **decision incomplete: Go, ADR и этапы 3–5 запрещены**;
  сначала добиться фактического PASS в исправном контуре. ADR/задачи соответствуют
  итоговому вердикту.
- **AC-7.** Build, все перечисленные существующие editor guards и check-90 имеют
  фактические зелёные XML/log, без обязательных SKIP; независимое ревью спайка и
  ADR (при Go) выполнено. Test-only спайк не требует APK dogfood; production после
  Go меняется отдельными задачами с обычным deploy/dogfood.

## Команды проверки

```bash
. scripts/env.sh
./gradlew :core:editor:test :app:testDebugUnitTest
adb -s emulator-5554 push test-fixtures/org/large-400k.org \
  /data/local/tmp/andromacs-t385-large-400k.org
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.editor.spike.SelectionHandleProjectionSpikeTest,com.example.andromacs.feature.editor.spike.VisibleProjectionSpikeTest,com.example.andromacs.feature.editor.spike.ProjectionFalsificationSpikeTest,com.example.andromacs.feature.editor.spike.RealImeProjectionSpikeTest,com.example.andromacs.feature.editor.spike.StateTokenFeasibilitySpikeTest,com.example.andromacs.feature.editor.spike.StateScrollProjectionSpikeTest,com.example.andromacs.feature.editor.spike.StateVisibleProjectionSpikeTest,com.example.andromacs.feature.editor.spike.StateRealImeProjectionSpikeTest,com.example.andromacs.feature.editor.spike.StateProjectionMemorySpikeTest
./scripts/check.sh
SPIKE_EDITOR_GUARDS='com.example.andromacs.feature.editor.EditorKeysTest,com.example.andromacs.feature.editor.EditorScreenStateTest,com.example.andromacs.feature.editor.EditorTouchSelectionTest,com.example.andromacs.feature.editor.EditorWindowedScrollTest,com.example.andromacs.feature.editor.EditorWindowedNarrowedTest,com.example.andromacs.feature.editor.EditorMultiCursorTest,com.example.andromacs.feature.editor.EditorMultiCursorWindowedTest,com.example.andromacs.feature.editor.EditorMultiCursorPerfTest,com.example.andromacs.feature.editor.EditorMxCommandsTest,com.example.andromacs.feature.editor.EditorFindReplaceTest,com.example.andromacs.feature.editor.EditorNarrowedYankTest,com.example.andromacs.feature.editor.EditorMarkKillRingTest,com.example.andromacs.feature.editor.EditorRegionMotionTest'
ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class="$SPIKE_EDITOR_GUARDS"
.maestro/run.sh --device emulator-5554 --only 00,90
.maestro/check-90.sh emulator-5554
# Для Go все команды выше обязательны также при test-only спайке. SKIP/NOT-RUN
# обязательной проверки = decision incomplete, а не допустимый Go.
```

Каждая новая Maestro проверка (если понадобится для реальной клавиатуры) получает
R-TRACE и авторский `--only 00,<id>`; fixtures не меняются без Fixture-Check.

## Фактические артефакты и итоговый Go

- **AC-1:** локальные Compose 1.10.2 AAR/classes.jar разобраны в
  `build/spike-t385/`; фактические `javap` — `CoreTextFieldKt`,
  `TextFieldDelegateCompanion`, `RecordingInputConnection`,
  `FoundationRecordingInputConnection`, `CoreTextFieldSemanticsModifierNode`,
  `TextInputServiceAndroid`, `EditProcessor`, `HandwritingGestureApi34`,
  `StateInputPublicApi` и `StateInputInternals` (одноимённые `.javap.txt`). AAR
  paths/hashes зафиксированы в §1–2 отчёта спайка; private/internal API в решении
  не используются.
- **Полная connected-команда выше:** **122/122 PASS, 0 failures/errors/skips**;
  log `build/T-385-full-spike-matrix-round10-fixes.log`, сохранённый XML —
  `build/T-385-full-spike-matrix-round10-fixes.xml`. Входят legacy 50 и State 72
  (token 4, scroll 5, full safe-edit 50, real IME 11, memory 2).
- **R-REVIEW-IND круг 10 fixes:** non-empty diff получает source offsets только из
  фактически содержащего run; insertion-only END affinity больше не перенаправляет
  Backspace в скрытый source. Новая projection проверяется до source/dirty/undo
  mutation в State и legacy. Профильные 87/87 —
  `build/T-385-review-round10-fixes.log`; итоговый full — 122/122.
- **Real IME:** fresh `pm clear` Gboard → автоматическая установка Korean → ожидание
  фактического `HmmDataFacilitator: Opening pack for language ko` → raw-key commit
  и cancel оба PASS (`build/T-385-state-real-composing-fresh-pack-ready-v2.log`,
  `build/T-385-state-real-composing-fresh-cancel-pack-ready.log`). UK real Compose
  commit/cancel — `build/T-385-state-uk-compose-insets.log`,
  `build/T-385-state-uk-compose-cancel.log`.
- **Memory:** cold warmup + пять measured stage-paired циклов на каждый файл;
  baseline выполняет те же open/typing/selection/fold-unfold/scroll/save на коротком
  prefix того же документа. Continuous heap/PSS peaks, before/max/immediately-after/
  settled сохраняются на каждом stage. Канонический budget — median paired deltas
  ≤3× file для heap и PSS (решение владельца 2026-12-12); воспроизводимое PSS
  превышение 5/5 или 4/5 при малом baseline spread — FAIL, raw positive/negative
  outliers не скрываются. Отдельного transient peak limit нет, post-stage budget и
  paired leak assertions обязательны. Финальные 2/2 входят в 122/122; все серии —
  `build/T-385-state-memory-stage-paired-final-probes.log`.
- **Остальные гейты:** core 481/481 + app JVM 1346/1346, `check.sh` SUCCESS,
  editor guards 134/134, Maestro 00/90 PASS=2/FAIL=0 и standalone check-90 FAIL=0
  после environmental adb-offline retry; файлы `build/T-385-state-full-*`.

## Dogfood-чек-лист

Для test-only спайка не применимо. Go/No-Go подтверждается тестами/артефактами и
ревью; целевой owner dogfood — финальный гейт M87 после integration/parity.

## Риски/запреты

- Ложный Go по JVM/Robolectric → real IME/semantics обязательны.
- Небезопасный diff «починили post-guard» → это не доказательство; скрытый ввод
  должен быть невозможен по координатам либо rejected до source mutation.
- Большой отчёт без фактов → каждая строка ссылается на тест/класс/лог в build.
- Нет production toggles, Outline restoration, private Compose API, deps, B/C
  substitution, собственного InputConnection/LazyColumn и нового save path.

## Зависимости, сложность, файлы

- От: T-384. На: ADR + новые task-контракты этапов 3–5 после вердикта. Оценка: L.
- Test spike files выше, `docs/tasks/T-385…`, `docs/reviews/T-385…`,
  `docs/adr/0027-*.md`/DECISIONS только после Go (номер подтвердить glob на старте),
  HANDOFF/STATE/BACKLOG. Production projection вне этой задачи.

## Точка возобновления

**T-385 DONE.** Спайк принят R-REVIEW-IND круг 11 — **GO 0/0/0**
([отчёт](../reviews/T-385-visible-projection-review-round11.md)); ADR-0027 принят
отдельным ADR R-REVIEW-IND круг 2 — **ACCEPT 0/0/0**
([отчёт](../reviews/T-385-adr-0027-review-round2.md)). Полный набор 122/122,
editor guards 134/134, JVM/check.sh/00/90/check-90 и все stage-paired heap/PSS stages
зелёные. Test-only спайк закоммичен `c71db147`; production не менялся, APK deploy/
Dogfood не применимы по контракту.

[ADR-0027](../adr/0027-editor-only-visible-projection.md) и DECISIONS — `accepted`;
контракты T-386…T-389 созданы. **Возобновление — T-386**, чистая VisibleProjection и
projected-edit compiler; production Editor подключается только в T-387. M87 остаётся
активным до T-389 и владельческого Dogfood. Outline/B/C не восстанавливать.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-12 | Создан контракт обязательного спайка; круг 1 запланирован, primary Kimi K3.1 Pro |
| 2026-12-12 | Круги: 6; все primary Kimi K3.1 Pro. Legacy A/B и review-fix; причины дополнительных кругов: `дефект` (cancel/finish version, affinity), `контракт` (недостающие code-point/save/budget guards), `среда` (IME/popup/adb). R-REVIEW-IND: NO-GO 1/5/0 → 3/2/2 → 4/0/1; monotonic version включая no-net finish исправлена, 49/49 PASS. R-ARCH: decision incomplete. State+scroll путь обязателен, ADR не создан |
| 2026-12-12 | R-REVIEW-IND круг 4: DECISION INCOMPLETE 3/1/0; M-1 — same-frame/stale ambiguity. Запущен R-ARCH по session identity; эвристический fix не применялся |
| 2026-12-12 | R-ARCH: legacy token protocol = технический No-Go; State не считается решением до парного positive/negative same-frame gate. Test-only код с M-1 остаётся в дереве, не коммитится |
| 2026-12-12 | State same-frame publicOrigin gate 4/4 и State+ScrollState chunk/anchor/real-handle gate 1/1 PASS; общий legacy+State 54/54. Круг 7 primary Kimi K3.1 Pro; причина круга — `дефект` legacy token model. Полная State-матрица, real composing/cancel и memory-budget ещё обязательны; Go/ADR нет |
| 2026-12-12 | R-REVIEW-IND круг 5: DECISION INCOMPLETE 1/1/0. B-1 deferred resume и M-1 exact handle/source oracle исправлены primary Kimi K3.1 Pro; State scroll 1/1 и общий 54/54 повторены. Следующее follow-up ревью |
| 2026-12-12 | R-REVIEW-IND круг 6: 0 blocker/0 major/0 minor; State token+scroll feasibility подтверждён статически. T-385 остаётся decision incomplete до полной State-матрицы, real composing/cancel и memory-budget |
| 2026-12-12 | Полная State-матрица и memory gate; R-REVIEW-IND круг 7 NO-GO 2/2/0 → stale pre-guard, retained selection, connected contract и paired heap/PSS/peak oracle исправлены primary Kimi K3.1 Pro; fresh Gboard и UK Compose проверены; владелец принял capability-уточнение AC-3. Общий прогон 108/108; следует круг 8 |
| 2026-12-12 | R-REVIEW-IND круг 8 NO-GO 3/0/0 → same-frame composition/cancel/prefix, reversed/outside selection и run-end mapping исправлены primary Kimi K3.1 Pro; stage-paired memory и paired-median PSS приняты владельцем. Профильные 49/49, общий 116/116; следует круг 9 |
| 2026-12-12 | R-REVIEW-IND круг 9 NO-GO 2/0/0 → observer-invariant direct prefix/cancel и directional stale reissue исправлены primary Kimi K3.1 Pro; профильные State full 49/49, общий 120/120; следует круг 10 |
| 2026-12-12 | R-REVIEW-IND круг 10 NO-GO 1/0/0 → non-empty diff закреплён за containing run, END-affinity hidden Backspace устранён в State/legacy, projection guards перенесены до mutation; профильные 87/87, общий 122/122; следует круг 11 |
| 2026-12-12 | R-REVIEW-IND круг 11 — **GO 0/0/0**. Созданы ADR-0027 `proposed`, DECISIONS и контракты T-386…T-389; T-385 остаётся in-progress до независимого ADR-ревью |
| 2026-12-12 | ADR-ревью круг 1 — CHANGES REQUIRED 0/3/2: добавлены MC→visibility lifecycle, canonical copy/kill/hidden Org operations, полные исполняемые T387/T388 suites и Tab/Dogfood уточнения; ожидается ADR-ревью круг 2 |
| 2026-12-12 | ADR R-REVIEW-IND круг 2 — **ACCEPT 0/0/0**; ADR-0027/DECISIONS accepted, T-385 done. Спайк test commit `c71db147`; следующая задача T-386 |
