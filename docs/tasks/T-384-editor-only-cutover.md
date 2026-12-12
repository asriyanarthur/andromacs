# T-384: Editor-only cutover — удаление Outline первым пакетом

- **ID:** T-384
- **Статус:** `done` 2026-12-12 (Dogfood подтверждён владельцем: «t-384 подтверждаю»)
- **Milestone:** M87 (P-012/S-066, этап 1)
- **Связь со спецификацией:** [S-066](../specs/S-066-editor-only-org-buffer.md),
  [P-012](../proposals/P-012-unified-file-buffer.md).
- **Обоснование выбора движка:** `нативно/Kotlin` — навигация, Compose и текущий
  EditorBuffer. Rust и Emacs wire не меняются; записи — только действующий
  EditorViewModel/save-pipeline.

## Цель

Первый implementation-коммит полностью убирает файловый Outline и одновременно
переводит все входы на существующий EditorRoute. Никакого unreachable legacy UI,
✎, pending-row или feature-toggle. Отсутствующие folding/sparse/org-query
получают явный безопасный отказ; далее только fix-forward.

## Инварианты

- Открытие/повторный вход, базовый ввод и IME/selection, dirty/undo/redo,
  explicit save/conflict/recovery, Back/kill, narrowing и специальные буферы
  сохраняются. Один per-path EditorViewModel/EditorBuffer.
- Нет записи при folding/narrowing/Back; нет нового immediate-save. Удалённые
  Outline immediate-save команды не вызываются через другой repository.
- Editor characterization T-383 остаётся зелёным. Нельзя удалять/ослаблять тест
  только потому, что он обнаружил регресс редактора.
- Все изменения — по инвентарю T-383 A–E; shared parser/ListBuffer и Agenda/
  Occur/Clocktable/Search/Versions не удаляются.

## Описание работы (контракт)

1. **Навигация.** Удалить Screen.Outline/codec/Back branch; Screen.Editor получает
   `initialFocus: Boolean = false`. EditorRoute/Factory/ViewModel принимают его;
   точная исходная строка заголовка при первом входе сужается через существующий
   native subtree scan и записывает NarrowingSession focus/range. Non-headline,
   initialFocus=false и повторный вход не создают новое сужение; occur jump —
   Editor(path, line, initialFocus=false). One-shot replace-request не кодируется.
2. **Удаление UI.** Удалить OutlineRoute/Screen/ViewModel/State/Status/FindPanel/
   FaceText, FoldingStateStore wiring и Outline-only resources/tests. Перенести
   NarrowingSession и его тесты в feature/editor без смены семантики.
3. **Shared parsed loader.** Переименовать OutlineDocumentRepository в
   feature/editor `OrgDocumentRepository` + `OrgDocumentLoadResult` +
   `MirrorOrgDocumentRepository`; `OutlineErrorReason` из удаляемого OutlineState
   становится `OrgDocumentErrorReason` (с PARSER_UNAVAILABLE). Обновить
   AppContainer/AppRoot/Occur/fakes. Это read/parse cache для consumers, не
   второй editable UI text/write-path.
4. **Registry/Occur.** BufferEntry(path), touch(path), path-only saver; удалить
   outline cache/lastView. BufferView.OUTLINE и все route-branches удалить;
   occur всегда возвращает Editor на match.line без narrowing. Live dirty buffer
   остаётся источником scan/rescan/apply; существующие revision/editCount/CAS
   guards не ослаблять.
5. **M-x.** Удалить MxMode.OUTLINE/QUICK_OUTLINE/ALL-HEADING-FILE outline views;
   перевести общие команды на EDITOR и сохранить AGENDA/OCCUR scopes. Добавить
   `editor_mx_not_ready`; пять перенесённых visibility/query команд пока пишут
   `ui.mx.command` + показывают сообщение и не меняют buffer/file. Не связывать
   голые буквы/Tab с временными заглушками. C-x C-s сохраняется.
6. **Тесты и flows.** Выполнить T-383 D/E полностью. Для shared Maestro flows
   убрать шаг ✎ и лишний Back «editor→outline», обновить route/tag/text assertions
   и R-TRACE. Удалить перечисленные Outline-only flows. Не трогать fixtures.
7. **Visual/гейт/деплой.** Проверить editor в light/dark, IME и navigation bounds;
   прогнать тесты ниже, самопроверку и независимое ревью. После зелёного коммита
   собрать/деплоить debug APK, записать реестр и дать Dogfood.

## Acceptance criteria

- **AC-1.** `Screen.Outline`, OutlineRoute/OutlineScreen/ViewModel/State,
  MxMode/KeyMode/BufferView OUTLINE, ✎/pending-row и Outline-only files отсутствуют
  в production; grep не находит живых входов или fallback.
- **AC-2.** Files/Agenda/Search/file links/Occur/buffer drawer открывают Editor;
  target line/initialFocus/one-shot replace и live dirty reentry соответствуют
  контракту. Back не имеет старой ступени Outline и не снимает narrowing.
- **AC-3.** Basic input/RET/self-insert `n`/`p`, IME/selection, dirty/undo/redo,
  explicit C-x C-s/save/conflict, kill и narrowing проходят существующие guards;
  bytes/BOM/CRLF/EOF и 400 КиБ/1 МБ characterization не регрессируют.
- **AC-4.** Registry больше не хранит Outline cache/lastView; Occur не выбирает
  Outline и не пишет поверх dirty buffer. Специальные буферы сохраняются.
- **AC-5.** EDITOR M-x содержит перенесённые команды; временные visibility/query
  отказы явны и не меняют buffer/file; registry/keymap/parity тесты зелёные.
- **AC-6.** Все оставшиеся JVM/Robolectric/instrumented тесты и check.sh зелёные;
  изменённые точечные Maestro flows и visual sanity зелёные, R-TRACE записан.
  R-REVIEW-IND PASS без blocker/major; debug APK задеплоен.
- **AC-7.** Владелец подтверждает Dogfood первого cutover; это НЕ закрытие целевых
  AC-2…AC-7 M87 и не разрешение остановиться перед projection/parity.

## Необходимые тесты

```bash
. scripts/env.sh
./gradlew :core:editor:test :core:keys:test :core:parser:test
./gradlew :app:testDebugUnitTest
CUT_OVER_CONNECTED_CLASSES='com.example.andromacs.feature.editor.EditorKeysTest,com.example.andromacs.feature.editor.EditorScreenStateTest,com.example.andromacs.feature.editor.EditorTouchSelectionTest,com.example.andromacs.feature.editor.EditorWindowedScrollTest,com.example.andromacs.feature.editor.EditorWindowedNarrowedTest,com.example.andromacs.feature.editor.EditorMultiCursorTest,com.example.andromacs.feature.editor.EditorMultiCursorWindowedTest,com.example.andromacs.feature.editor.EditorMultiCursorPerfTest,com.example.andromacs.feature.editor.EditorMxCommandsTest,com.example.andromacs.feature.editor.EditorFindReplaceTest,com.example.andromacs.feature.editor.EditorNarrowedYankTest,com.example.andromacs.feature.editor.EditorMarkKillRingTest,com.example.andromacs.feature.editor.EditorRegionMotionTest,com.example.andromacs.feature.editor.EditorRouteRefreshTest,com.example.andromacs.feature.buffer.BufferDrawerFlowTest,com.example.andromacs.feature.files.FileDrawerTest,com.example.andromacs.feature.occur.OccurScreenTest,com.example.andromacs.feature.occur.OccurVisualTest,com.example.andromacs.feature.clocktable.ClocktableScreenTest,com.example.andromacs.feature.review.KeysReviewReproTest,com.example.andromacs.feature.review.SharedKillRingFlowTest,com.example.andromacs.feature.mx.MxBufferSheetTest,com.example.andromacs.feature.mx.MxVisualTest'
ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class="$CUT_OVER_CONNECTED_CLASSES"
./scripts/check.sh
.maestro/run.sh --device emulator-5554 --only 00,30,30a,37,40,50,65,65b,70,80,86,87,88,90,95,97,98,99,100,101,102,103,105,107,108,110,111
.maestro/check-90.sh
scripts/visual-sanity.sh
```

Дополнительные стражи: ScreenCodec/NavState/BackRouting (включая process restore
initialFocus), BufferNavigation/Registry/ListModel/Saver, OccurNavigation/Launcher/
Freshness/ViewModel/EditApplier, MxCommands/EditorKeymapParity, EditorViewModel
initialFocus exact/one-shot/dirty reentry, explicit refusal no-edit/no-write.
Connected-факт обязан включать tests/failures/skips и путь к фактическому XML в
`app/build/outputs/androidTest-results/connected/debug/`; обязательный класс в
SKIP/NOT-RUN не является зелёным. Никаких `@Ignore` или удаления непройденного
editor test.

## Проверки (факт)

- Навигационный red→green: `build/T-384-navigation-red.log` до реализации содержит
  ожидаемые отсутствующие `initialFocus`/новый BufferEntry; после cutover
  `EditorOnlyNavigationTest` и весь JVM-сьют зелёные.
- **JVM:** полный `:app:testDebugUnitTest` — **1346/1346 PASS, 0 skipped**
  (`build/T-384-unit-final.log` + XML); `:core:editor:test` — 481/481.
- **Connected:** полный класс-лист из 23 классов — **303/303 PASS,
  0 skipped/failed**, `build/T-384-connected-final.log` и XML в
  `app/build/outputs/androidTest-results/connected/debug/`. После финального
  pending-jump delta повторены затронутые OccurScreenTest/EditorRouteRefreshTest —
  **78/78 PASS** (`build/T-384-connected-focus-rerun.log`). Предыдущие harness-
  находки исправлены, не удалены.
- **Maestro:** все 26 изменённых shared flows + 00 получили PASS в прогонах
  `014017…025708`; это `30`, `30a`, `37`, `40`, `50`, `65`, `65b`, `70`, `80`,
  `86`, `87`, `88`, `90`, `95`, `97`, `98`, `99`, `100`, `101`, `102`, `103`,
  `105`, `107`, `108`, `110`, `111`. Outline-only flows удалены по T-383 E.
  `check-90` PASS, включая byte-exact маркер, отсутствие FATAL/ANR и дубликата.
- **Fix-forward по реальным падениям:** live VM теперь принимает новый
  initialFocus intent; known cross-screen write (`editorRefresh`) force-reloads
  только clean buffer. Добавлены JVM guards на обе ситуации и запрет dirty reload.
- **Visual:** `build/visual-sanity/T-384-cutover/editor-light.png` и
  `editor-dark.png` прочитаны; текст читаем, editor controls ниже status bar и
  выше nav/IME; XML bounds проверены. M-x/save taps дополнительно покрыты Maestro.
- `git diff --check`, `scripts/docs-lint.sh` и финальный `scripts/check.sh` —
  SUCCESS. Инвентарный grep по production и `.maestro` не находит старых route,
  keymap, ✎/pending-row или Outline testTags.
- **Независимое ревью:** [круг 1](../reviews/T-384-editor-only-cutover-review.md)
  0 blocker/1 major/2 minor (route-local refresh loss, pending jump, legacy saver);
  [круг 2](../reviews/T-384-editor-only-cutover-review-round2.md) PASS 0/0/0 после
  fixes, [круг 3](../reviews/T-384-editor-only-cutover-review-round3.md) PASS 0/0/0
  после разделения pending jump origin. Реальная route-disposal проверка —
  EditorRouteRefreshTest (clean reload + dirty no-reload).
- **Деплой:** `5e1974a` собран после коммита на чистом дереве; APK
  `/Users/asriyanarthur/all/projects/2021-01-01 progs/andromacs-app-debug-arm64-v8a.apk`,
  49 554 885 Б, sha256 `95b81415beaf8735b6bd1b1378232f2e2c9eb8821a7a7fff4827567aa1416dc5`.
  Источник/копия имеют одинаковый sha256; строка — в реестре deployments.
  **AC-7 подтверждён владельцем 2026-12-12: «t-384 подтверждаю».**

## Самопроверка AC (до ревью)

- AC-1: удалены route/UI/VM/state, MxMode/KeyMode/BufferView OUTLINE, pending-row,
  ✎ и Outline-only tests/flows; fallback не добавлен.
- AC-2/4: Files/Agenda/Search/Occur/buffer drawer → Editor; target/focus/live
  reentry и file-only occur guards покрыты unit + instrumented + Maestro.
- AC-3: ввод/IME/selection/MC/dirty/undo/save/conflict/kill/narrowing покрыты
  1344 JVM + 301 connected + profile flows + check-90; 1 МБ core guard зелёный.
- AC-5: пять structural/query команд в EDITOR; org-cycle instrumented guard
  доказывает explicit refusal + unchanged text/clean flags. Реестр/паритет зелёный.
- AC-6: проверки выше зелёные, три круга ревью завершены PASS, деплой выполнен.
  AC-7 подтверждён владельцем 2026-12-12; целевой M87 этим не закрывается.

## Dogfood-чек-лист (только первый cutover)

1. Из «Файлы» открыть `home.org` → сразу редактируемый `(Org)` buffer; ✎ и Outline
   отсутствуют; тап ставит cursor, ввод/RET работают. (AC-1/3)
2. Из Agenda открыть задачу обычно и с сужением → Editor на нужной строке; во
   втором случае активно только её поддерево; widen работает. (AC-2/3)
3. Внести правку, уйти Back и вернуться через буферы → dirty и текст живы; Undo
   восстанавливает; до C-x C-s файл не изменён, после — сохранён. (AC-3/4)
4. Из поиска и `*Occur*` открыть совпадение → тот же Editor на строке, без Outline
   и без лишней Back-ступени; dirty buffer не перезаписан. (AC-2/4)
5. M-x → прежние editor TODO/planning/ID/clocking → dirty + один Undo, явный save;
   M-x org-cycle/sparse/query → честное «ещё не перенесено», текст/файл неизменны.
   (AC-3/5; временный принятый пробел)
6. Открыть drawer/list-buffers, переключить файлы, убить clean/dirty buffer →
   сохраняются действующие kill/dirty правила; `*Occur*`/`*Clocktable*` доступны.
   (AC-4)
7. Проверить dark theme, IME, длинное имя и `large-400k.org` → читаемость, ввод,
   скролл и save без краша/ANR; временное отсутствие folding не скрыто. (AC-3/6)

## Риски

- Массовый rename оставляет stale fakes/flows → compile + inventory grep + все
  изменённые flows, не только check.sh.
- initialFocus повторно сужает после widen → exact-line + per-VM one-shot tests.
- Occur file fallback маскирует dirty live buffer → сохранить BUFFER_DIRTY/editCount
  guards и тест реального live buffer.
- Удаление store теряет folding persistence → явно принятый временный пробел,
  финальный editor persistence обязателен после T-385 Go; не восстанавливать UI.

## Запреты

Нет нового route/renderer/ViewModel-god-object, non-identity VisualTransformation,
private Compose API, deps, release build, fixture edits, autosave, file deletion,
восстановления Outline при падении. Не начинать production projection в этой задаче.

## Зависимости, сложность, файлы

- От: T-383. На: T-385. Оценка: L.
- Production/tests/flows/resources — исчерпывающе T-383 A–E; живые docs,
  CHANGELOG, `docs/reviews/T-384-editor-only-cutover-review.md`, deployments.

## Точка возобновления

Cutover закоммичен `5e1974a` и APK задеплоен (совпадающий sha256 в записи выше).
Все гейты, ревью и Dogfood зелёные; владелец подтвердил AC-7 2026-12-12.
Задача закрыта; начат T-385. M87 не закрыт; Outline при любом дефекте не
восстанавливать, только fix-forward.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-12 | Создан контракт первого implementation-пакета; primary Kimi K3.1 Pro |
| 2026-12-12 | Реализация и гейты. Основной круг + fix-forward: `контракт` — обновление удаляемых Outline harness/Maestro; `дефект` — live initialFocus intent, clean-reload после refile и pending-jump origin закрыты новыми тестами. Модель всех кругов — primary Kimi K3.1 Pro |
| 2026-12-12 | R-REVIEW-IND: 0/1/2 → PASS круг 2 → PASS круг 3 (pending-jump delta). Все blocker/major/minor закрыты; независимые повторные запуски ревьюера не заявляются |
| 2026-12-12 | Владелец подтвердил Dogfood/AC-7 («t-384 подтверждаю»); T-384 done, T-385 in-progress |
