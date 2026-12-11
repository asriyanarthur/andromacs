# S-066 / stage 0 — независимое ревью (R-REVIEW-IND)

- **Дата:** 2026-12-12
- **Входы:** `build/review-t383/stage0.patch`, S-066, T-383, T-384, T-385. История реализации, объяснения автора и исходники вне patch не использовались.
- **Вердикт:** **FAIL** — **0 blocker / 2 major / 2 minor**.
- **Повторная проверка patch:** текущий `stage0.patch` перечитан после исправлений characterization. Подтверждено, что `textBuildCount` сравнивается с baseline, снятым до window edit (а не с абсолютным числом), а nullable undo/redo проходят через `checkNotNull`. Эти исправления не порождают новых замечаний; выводы M-1…m-2 остаются в силе. Прогоны ревьюером не повторялись.
- **Итог по Outline fallback:** контракты не требуют скрытого Outline UI/route fallback. Разрешённый `OrgDocumentRepository`/`MirrorOrgDocumentRepository` описан как read/parse loader, а не второй editable/write path; Occur обязан предпочитать live dirty `EditorBuffer`. Однако перечисленные ниже пробелы гейтов не дают надёжно доказать безопасный cutover/Go.

## Major

### M-1 — Instrumented-ворота T-383/T-384 не имеет воспроизводимой команды запуска

**Ссылки:** T-383, «Необходимые тесты», строки 170–189; T-384, строки 84–104; S-066 §10.1–10.2.

T-383 перечисляет обязательный instrumented baseline, а T-384 — затронутые connected-классы, но в bash-блоках обеих задач нет `connectedDebugAndroidTest`. В T-384 список классов находится только в комментарии. Следовательно, контракт не задаёт способ прогнать именно эти IME/selection/window/MC/navigation guards и не требует артефакт их фактического результата. Неопределённая ссылка на `check.sh` не заменяет явный класс-лист и результат: из разрешённых входов нельзя установить, что скрипт запускает именно перечисленные классы.

Это существенно для T-384: unit-тесты и Maestro не доказывают сохранность нативного IME/selection на реальном `BasicTextField`, хотя S-066 §4.2 и T-384 AC-3 делают её обязательной.

**Репродьюсер (проверка самого контракта):**

```bash
for f in \
  docs/tasks/T-383-editor-only-inventory-characterization.md \
  docs/tasks/T-384-editor-only-cutover.md
do
  sed -n '/^```bash$/,/^```$/p' "$f" | grep -q connectedDebugAndroidTest
  echo "$f: $?"   # сейчас 1: команды нет
done
```

Комментарий с именами классов в T-384 исполняется shell как пустая операция и запускает ноль connected-тестов.

**Acceptance/исправление:** добавить в T-383 и T-384 явные `connectedDebugAndroidTest`-команды с полным `-Pandroid.testInstrumentationRunnerArguments.class=...` списком (или отдельной воспроизводимой задачей/скриптом, чей фиксированный класс-лист приведён в контракте). В фактических проверках каждой задачи должны быть путь к XML/log и счётчик tests/failures/skips; обязательный класс в SKIP не считается зелёным.

### M-2 — T-385 допускает SKIP существующих guards, не связывая его с запретом Go

**Ссылки:** T-385 AC-5…AC-7 и команды, строки 84–106; S-066 §7, строки 165–173.

T-385 AC-7 требует, чтобы существующие editor guards оставались зелёными, а S-066 требует зелёных latency/ANR/autofill/memory бюджетов для Go. Но комментарий в командах T-385 разрешает для test-only спайка записать «фактический SKIP/прогон» профильных Editor IME/selection/window/MC классов и check-90, не определяя последствие SKIP. Для TalkBack/handwriting аналогичный пробел прямо объявлен No-Go, а здесь — нет.

Получаются противоречивые правила решения: один исполнитель может посчитать честно записанный SKIP допустимым при Go, другой — обязанным провалить AC-7. Для safety-решения это недопустимая неоднозначность.

**Репродьюсер/тест решения:** сформировать матрицу, в которой обе spike-компоненты и все новые строки PASS, а `EditorTouchSelectionTest` (либо check-90) имеет `SKIP/NOT-RUN` с записанной причиной. Такой пакет буквально соответствует разрешённому комментарием режиму test-only спайка, но не имеет однозначного вердикта: AC-7 не выполнен, а запрет Go для этого случая не сформулирован.

**Acceptance/исправление:** одним правилом связать S-066 §7 и T-385 AC-6/AC-7: любой обязательный Editor guard или обязательный бюджет в `SKIP/NOT-RUN` означает **Go запрещён** (No-Go либо отдельно названный «decision incomplete», без ADR/этапов 3–5). Добавить проверку отчёта: при наличии обязательного SKIP вердикт Go должен автоматически отклоняться ревью; для Go нужны фактические зелёные результаты, а не только запись о пропуске.

## Minor

### m-1 — «Полный» инвентарь T-383 не содержит части обязательных production-изменений T-384

**Ссылки:** T-383 A–D, особенно строки 64–104; T-384 п.1/п.3, строки 33–45, и утверждение об исчерпывающем инвентаре в строках 143–145; T-383 AC-2.

T-384 обязует изменить `EditorRoute`/Factory/`EditorViewModel`, чтобы принять и однократно применить `initialFocus`, а также обновить `AppContainer` и `MirrorOrgDocumentRepository` для shared loader. В T-383 A–E нет соответствующих checklist-решений для этих обязанностей:

- `initialFocus` описан только для `Screen.kt` и constructor-sites `AppRoot`; отсутствует запись об изменении Editor route/factory/ViewModel и его state/one-shot wiring.
- `AppContainer` упомянут лишь как потребитель `NarrowingSession`; его shared-loader wiring не инвентаризован.
- `MirrorOrgDocumentRepository` впервые появляется в T-384, хотя T-384 называет T-383 A–E исчерпывающим списком production/tests/flows/resources.

T-384 сам содержит достаточные общие указания, поэтому это не blocker реализации, но T-383 AC-2 («инвентарь полон») пока недоказуем и не может служить полным deletion/rewrite/keep списком.

**Репродьюсер:** для каждого обязательного изменения T-384 п.1/п.3 найти запись delete/rewrite/keep в T-383 A–E. Для `initialFocus` wiring в Editor Factory/ViewModel и shared-loader wiring `AppContainer`/`MirrorOrgDocumentRepository` такой записи нет; эти требования существуют только вне объявленного исчерпывающего инвентаря.

**Acceptance/исправление:** добавить в T-383 явные записи для EditorRoute/Factory/ViewModel (включая consumption/process-restore state), AppContainer и конкретной mirror-реализации loader, а также связанные test/fake решения. Повторить трассировку каждого production-пункта T-384 к инвентарю: ни один обязательный файл/компонент не должен появляться только в T-384.

### m-2 — `one MiB narrowed edit cannot leak into prefix or suffix` не выполняет narrowing

**Ссылки:** `stage0.patch`, строки 92–113 (второй тест `OneMiBEditorCharacterizationTest`).

Переменная `narrowing = EditorWindow(7_000, 7_400)` не передаётся в `EditorBuffer`, `windowText`, `replaceWindowEditPreservingEndings` или другой компонент. Она используется только в последних двух проверках координат `edit.window`. Фактически редактируется обычный `original` через `editWindow`; тест доказывает window containment/full-document byte fidelity, но не поведение narrowed editor.

Это не отменяет основные обязательные сильные стороны characterization: вход действительно >1 MiB, ожидаемый полный `ByteArray` проверяет prefix/suffix, CRLF/BOM/final-newline и undo/redo присутствуют, wall-clock assertions нет. Дефект именно в ложном названии/отсутствии заявленного narrowed сценария.

**Репродьюсер:** заменить в тесте `narrowing` на любой другой диапазон, всё ещё содержащий `7_100..7_200` (например, `EditorWindow(0, 12_000)`). Результат теста не изменится. Более того, реализация без какого-либо narrowed-state поведения проходит этот тест, поскольку narrowing нигде не применяется.

**Acceptance/исправление:** либо переименовать тест в честный window-containment/window-edit guard и оставить доказательство narrowing профильным `EditorWindowedNarrowedTest`, либо предпочтительно прогнать сценарий через реальный production narrowing entry point: открыть synthetic buffer, применить narrow к диапазону 7_000..7_400, изменить строку 7_100 внутри сужения, проверить полный `toBytes()` до/после widen и неизменность prefix/suffix, dirty/undo. Недопустимо ограничиться сравнением координат двух независимых `EditorWindow`.

## Подтверждённые сильные стороны

- S-066/T-384 последовательно запрещают восстановление Outline, feature-toggle, file-backed structural fallback и запись поверх live dirty buffer.
- Временные visibility/query refusals обязаны оставлять buffer/file неизменными; это безопасный cutover без скрытого legacy UI.
- Первый тест characterization корректно строит ожидаемые строки независимо от результата редактирования и сравнивает весь документ, включая CRLF/BOM/final-newline; undo/redo проверяется в обе стороны.
- Пользовательские `.org` и production/write-path файлы в представленном patch не изменяются.

**Условие PASS:** устранить M-1/M-2 и учесть m-1/m-2; после этого достаточно повторного независимого ревью тех же входов/обновлённого diff.
