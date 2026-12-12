# T-385: VisibleProjection — обязательный Go/No-Go спайк на editor-only дереве

- **ID:** T-385
- **Статус:** `in-progress` 2026-12-12 (после подтверждения Dogfood T-384)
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
- **AC-3 (IME/selection).** Gboard/Unexpected Keyboard commit, composing update/
  commit/cancel, hardware Backspace/Delete, taps/drag/handles, setSelection и
  ACTION_SET_TEXT/SET_SELECTION не оставляют невидимый caret/скрытый ввод. Старый
  callback по identity/editCount/projection отброшен; selection-only echo и
  restartInput не зацикливаются. TextLayoutResult соответствует visible offsets.
- **AC-4 (visibility/bytes).** Fold/unfold/reveal и view-only window shift не
  меняют source/dirty/undo; активная composition откладывает fold/window reissue
  на whole и windowed документах. Narrowing/BEGV/EGV, CRLF, BOM, final/no-final
  newline, empty/all-hidden и hidden match reveal покрыты. Ellipsis не попадает в
  field/selection/copy/file.
- **AC-5 (large/perf).** 400 КиБ fixture и synthetic ≥1 МБ, включая один giant
  folded subtree: открытие, fold/unfold, typing, selection, scroll и save без
  FATAL/ANR/binder overflow; собраны latency/autofill/memory факты и сравнение с
  docs/11/ADR-0020. Полный source не публикуется в semantics/autofill.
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
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.editor.spike.VisibleProjectionSpikeTest,com.example.andromacs.feature.editor.spike.ProjectionFalsificationSpikeTest
./scripts/check.sh
SPIKE_EDITOR_GUARDS='com.example.andromacs.feature.editor.EditorKeysTest,com.example.andromacs.feature.editor.EditorScreenStateTest,com.example.andromacs.feature.editor.EditorTouchSelectionTest,com.example.andromacs.feature.editor.EditorWindowedScrollTest,com.example.andromacs.feature.editor.EditorWindowedNarrowedTest,com.example.andromacs.feature.editor.EditorMultiCursorTest,com.example.andromacs.feature.editor.EditorMultiCursorWindowedTest,com.example.andromacs.feature.editor.EditorMultiCursorPerfTest,com.example.andromacs.feature.editor.EditorMxCommandsTest,com.example.andromacs.feature.editor.EditorFindReplaceTest,com.example.andromacs.feature.editor.EditorNarrowedYankTest,com.example.andromacs.feature.editor.EditorMarkKillRingTest,com.example.andromacs.feature.editor.EditorRegionMotionTest'
ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class="$SPIKE_EDITOR_GUARDS"
.maestro/check-90.sh
# Для Go все команды выше обязательны также при test-only спайке. SKIP/NOT-RUN
# обязательной проверки = decision incomplete, а не допустимый Go.
```

Каждая новая Maestro проверка (если понадобится для реальной клавиатуры) получает
R-TRACE и авторский `--only 00,<id>`; fixtures не меняются без Fixture-Check.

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

T-384 закрыт подтверждением владельца 2026-12-12. Спайк начат: сначала сохранить
bytecode facts и написать unsafe-joint red tests, затем harness A; B — короткий
контроль, не вторая полная реализация. При No-Go остановиться на архитектурном
решении, дерево остаётся editor-only.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-12 | Создан контракт обязательного спайка; круг 1 запланирован, primary Kimi K3.1 Pro |
