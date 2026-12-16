# T-398: Скрытые ordinary edits, MC coordinates и windowed scroll после T-388

- **ID:** T-398
- **Статус:** `done` (R-REVIEW-IND круг 4 — PASS 0/0/0; T-388 закрыт этим же пакетом)
- **Milestone:** M87 (S-066, fix-forward после пятого ревью T-388)
- **Спека/ADR:** [S-066](../specs/S-066-editor-only-org-buffer.md) FR-4/FR-10/FR-12/FR-13/FR-14,
  [ADR-0027](../adr/0027-editor-only-visible-projection.md) §1/§4/§5/§6
- **Основание:** решение владельца 2026-12-16 — «Новая задача + R-ESC» после
  [T-388 round 5](../reviews/T-388-review-round5.md) FAIL 1 blocker/2 major.
- **Ветка:** `task/T-398` от `task/T-388` (`c8fa0f33`); T-388 остаётся `blocked`
  до PASS этой задачи. Обе задачи сливаются одним пакетом, push — по команде.
- **Движок:** существующий нативный EditorBuffer/VisibleProjection; отдельный Outline
  и второй write-path не восстанавливать.
- **R-ESC:** архитектурный разбор и независимое ревью — на усиленном/сильном контуре;
  реализация и проверки — primary. Новый лимит ревью — до пяти кругов уже для T-398.

## Цель

Закрыть все формы трёх оставшихся классов, не перенося исправления по одному fixture:
ordinary source writes через скрытые диапазоны, MC visibility/OLD↔NEW coordinates и
visible↔source line mapping оконного редактора.

## Файлы и границы

- `app/.../feature/editor/EditorViewModel.kt`, `EditorScreen.kt`,
  `StateVisibleProjectionAdapter.kt`; при необходимости `EditorFolding.kt` и узкий
  line/offset mapper в `core/editor`.
- JVM: `EditorViewModelStructuralTest.kt`, `EditorViewModelSparseTest.kt`,
  существующие yank/replace/MC/narrowing/window классы.
- Instrumented: `EditorFoldingProjectionTest.kt`, `EditorSparseProjectionTest.kt`,
  `EditorWindowedScrollTest.kt`; real-field scroll helper переиспользовать.
- Явные Org cut/move по свежему parse — разрешённое structural исключение, не запрещать.
- T-389 (полный гейт M87) и T-394 (400k PSS) не входят; unrelated refactoring запрещён.

## Классы и обязательные формы

### C-1. Ordinary replace/yank не удаляет скрытые байты

- Общий containing-run guard для non-empty replace: `onProjectionEdit`, ordinary
  `replaceRange`, `yank`, `yank-pop`, query-replace confirm при снова скрытом match.
- Первая команда через fold/sparse gap: reveal+reject ДО source/history/dirty mutation;
  selection/point восстанавливаются по ADR-0027. Повторная команда на видимом регионе
  работает штатно. Region внутри одного run и collapsed insert не ломаются.
- Тесты: ordinary yank через fold; тот же класс через sparse; yank-pop после смены
  visibility; query-replace с match, скрытым перед confirm; visible controls для каждого
  изменённого пути. Source, clean и undo остаются неизменными у rejected edit.

### C-2. MC не публикует hidden targets и проверяет NEW coordinates

- `mcMove` whitelist C-f/b/n/p, M-f/b, C-a/e: hidden destination либо отбрасывается,
  либо MC завершается с безопасным point; скрытые active master/fake/mark не публикуются.
- Marking, insert/yank/delete/IME/fallback и motion используют общий guard. Source edits
  проверяются по OLD visible runs до mutation; результирующие master/fake/mark — по NEW
  visible runs НОВОГО буфера, не по старым offsets.
- Вставка на видимом конце строки перед fold/sparse gap обязана сохранить MC и дать
  ожидаемый fan-out. Off-screen large-buffer `mark-all`, narrowing и EGV не ограничиваются
  сверх прежних правил.
- Тесты: sparse C-n из двух visible headlines; insert на обоих visible line ends;
  boundary delete/yank/IME; off-screen и narrowing/EGV регрессы остаются зелёными.

### C-3. Windowed scrolling не смешивает visible-line и source-line

- Scroll report переводит local visible line в source line через маппинг проекции,
  а не `window.startLine + local`.
- Тот же маппинг у old-anchor `previousStart + anchorLocal`, counter-scroll delta,
  residual `anchor.absoluteLine - window.startLine` и status-line top-line; никакой
  арифметики между разными системами координат после первого gap.
- Каждый offset переводится через line index ТОГО ЖЕ source buffer, что и projection/
  text snapshot; identity и editCount проверяются у report, old-anchor и residual.
  При newline-changing edit/reload stale sample отбрасывается.
- Real-field: large >150 KiB с folded Top достигает `* line 7999`; отдельный sparse
  вариант достигает EOF; giant fold, оставляющий один headline в source-window, не
  блокирует продвижение. Exhausted touch-drag проверяется в обе стороны и при
  `maxValue == 0`, и на завёрнутом headline с `maxValue > 0`. Back/counter-scroll
  и clean/source flags не регрессируют.

## AC

- **AC-1:** все формы C-1 имеют RED→GREEN или доказанный общий guard + прямые тесты;
  rejected edit не меняет source/dirty/undo.
- **AC-2:** все формы C-2 закрыты; hidden active targets отсутствуют после каждой
  команды, valid NEW-coordinate fan-out принят.
- **AC-3:** fold, sparse и giant-fold real-field scrolling достигают EOF; обратные и
  residual-anchor преобразования покрыты тестами.
- **AC-4:** полный app/core JVM, затронутые instrumented классы, `check.sh` и полный
  connected зелёные либо environmental рерун оформлен по R-RERUN; EXPECTED_TOTAL
  обновлён при новых instrumented-тестах.
- **AC-5:** независимый R-REVIEW-IND T-398 — PASS; финальный debug-деплой и реестр.
  После PASS T-388 и T-398 закрываются и сливаются в `main`; T-389 остаётся следующим
  полным milestone-гейтом.

## Команды проверки

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest :core:parser:test :core:editor:test \
  :core:io:test :core:emacs:test
ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=<затронутые-классы>
scripts/check.sh
scripts/connected-shard.sh --warm
```

## Dogfood финального APK

1. Свернуть задачу с телом (`TAB` на заголовке) → выделить регион ЧЕРЕЗ
   место сгиба (`C-SPC` + `C-n`/`C-f`, или тач-выделение; «…» внутри
   региона) → нажать `TAB` (обычная правка региона через скрытые байты):
   первая команда только раскрывает складку — тело возвращается, ничего
   не вставляется и не удаляется, флаг `-UUU:`, ↶ неактивна; повторная
   команда на уже видимой области работает штатно. Device-эквивалент:
   `ordinaryTabAcrossAFoldJointRevealsAndRejectsWithoutDeletingHiddenBytes`.
   Вариант с `C-y` поверх такого же региона — та же пара reveal/retry.
2. Sparse с двумя видимыми заголовками → MC → C-n/C-e и ввод: скрытых правок нет,
   оба видимых заголовка получают fan-out.
3. Large-файл со свёрнутым верхним subtree → прокрутка до EOF и обратно; движение не
   останавливается на первом source-window.

## Точка возобновления

**Закрыта 2026-12-16: R-REVIEW-IND круг 4 — PASS 0/0/0**
([отчёт](../reviews/T-398-review-round4.md)); код — `b99a13e6` (C-3 + фиксы
кругов 1–3 одним коммитом). Финальные гейты на этом дереве: app JVM
**1597/1597**, core зелёные, device folding/sparse/windowed **34/34**,
`check.sh` SUCCESS, connected **765/765** (`build/T-398-review3-*.log`).
[Круг 3](../reviews/T-398-review-round3.md) FAIL 0/2/0 закрыт RED → GREEN
**4/4**: guard переведён на unclipped runs сужения (окно не барьер — паритет
`mcOrgVisibility`; `!`/region-yank через край окна — снова обычные записи),
`mxInsertText` — через общий guard (reveal+reject до source/history/dirty).
Замечание круга 4 без статуса находки: тест формы B не пининирует содержимое
вставки — достаточно для фиксировавшегося вечного reject; `%p` status-line —
счётчиковый guard, детерминированного пути нет (круг 3).

Догфуд финального APK — подтверждён владельцем 2026-12-16: **пп. 1–3 «ок»**
(п. 1 — «работает»: fold → регион через сгиб → `TAB` — первая команда
только раскрывает; п. 2 — sparse+mark-all корректен и по Emacs; п. 3 —
прокрутка large-файла со свёрнутым верхом до EOF и обратно). **AC-5
закрыт полностью.** Обе задачи (T-388+T-398) слиты в `main` fast-forward;
деплой — [реестр](../history/deployments.md). Далее — T-389 (полный гейт M87).

## Хроника реализации

C-1/C-2 закоммичены (`08ea25d0`), полный JVM **1577/1577**. C-3 реализован
после повторного R-ARCH: scroll report, old-anchor, counter-scroll, residual
и status — через visible↔source mapping одного projection snapshot; source
delta только направление; для giant fold нулевой consumed scroll/drag —
отдельный exhausted-intent (VM переходит к следующей действительно видимой
строке; сам fold окно не двигает; source/dirty/undo не меняются). Три
real-field RED → GREEN **3/3** (`build/T-398-c3-device-first.log`), классы
**32/32** (`build/T-398-c3-device-classes.log`), app JVM **1582/1582**
(`build/T-398-full-jvm.log`), `check.sh` SUCCESS. Первый полный connected
набрал **763** и нашёл регресс custom semantics: `ScrollBy(0)` в
`EditorHighlightBandTest` — нулевой delta исправлен как успешный no-op
(класс **5/5**, `build/T-398-highlight-rerun.log`); EXPECTED_TOTAL=763 → 765.

Круг 1 (FAIL 0/3/0) исправлен: `isVisibleMcResult` проверяет и master mark;
scroll sample/anchor сверяют identity + editCount; exhausted-edge touch
observer. Drag-тесты зелёные (`build/T-398-review1-drag-final.log`),
device-классы **34/34**, app JVM **1585/1585**, connected **765/765**
(`build/T-398-review1-connected.log`). Круг 2 (FAIL 0/3/0) исправлен:
RED **6/59** (`build/T-398-review2-red.log`) → GREEN **60/60** на трёх
классах (`build/T-398-review2-green.log`) — guard применяет containing-run и
к collapsed точкам, marking проверяет master point/mark до публикации,
collector на `rememberUpdatedState(buffer)` + сверка projection sourceLength.
Полный гейт дельты круга 2 поймал единственный регресс: сетап
`EditorViewModelPackedKeystrokeTest` (T-393) не ставил карет до сессии —
карет ставится через `onSelectionChanged`, как реальное поле
(`build/T-398-review2-full-jvm.log`, app JVM 1593/1593; connected 765/765,
`build/T-398-review2-connected.log`). Круг 3 — см. точку возобновления.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-16 | Создана задача после решения владельца «Новая задача + R-ESC»; исход — T-388 round 5 FAIL 1/2/0 |
| 2026-12-16 | **Круг 1 (переходный):** C-1/C-2 реализованы и закоммичены (`08ea25d0`), полный JVM 1577/1577; C-3 — три instrumented RED (fold/sparse/giant), только тесты остаются в дереве. R-ESC architect отменён для переноса в новую сессию, отчёта нет; продолжить с R-ARCH C-3 |
| 2026-12-16 | **C-3:** повторный R-ARCH закрыл пять coordinate-путей и отдельный zero-pixel giant-fold intent; три RED → GREEN, device 32/32, app JVM 1582/1582, `check.sh` SUCCESS, EXPECTED_TOTAL=763. Полный connected и независимый круг 1 T-398 — далее |
| 2026-12-16 | **R-REVIEW-IND круг 1 (дефект):** FAIL 0/3/0 — master mark, source snapshot, nonzero-edge drag. Все классы исправлены с RED → GREEN; device 34/34, app JVM 1585/1585, `check.sh` SUCCESS, EXPECTED_TOTAL=765; далее полный connected и круг 2 |
| 2026-12-16 | **R-REVIEW-IND круг 2 (дефект):** FAIL 0/3/0 — collapsed hidden writes, MC marking master/mark, NEW projection + captured OLD buffer. RED 6/59 → GREEN 60/60 на трёх классах; полные гейты после дельты и круг 3 — следующая сессия |
| 2026-12-16 | **Полный гейт дельты круга 2:** единственный регресс — сетап `EditorViewModelPackedKeystrokeTest` (T-393): карет до первой клавиши через `onSelectionChanged`, как реальное поле; app JVM 1593/1593, device 34/34, `check.sh` SUCCESS, connected 765/765 |
| 2026-12-16 | **R-REVIEW-IND круг 3 (дефект):** FAIL 0/2/0 — guard принимал край edit-окна за скрытые байты (`!`/region-yank регресс против базы `c8fa0f33`), `mxInsertText` без guard. Оба закрыты RED → GREEN 4/4 (`build/T-398-review3-*.log`): guard на unclipped runs сужения, палитра через общий guard; app JVM 1597/1597, device 34/34, connected 765/765 |
| 2026-12-16 | **R-REVIEW-IND круг 4 — PASS 0/0/0** ([отчёт](../reviews/T-398-review-round4.md)): M-1/M-2 круга 3 закрыты, регрессов нет. Код `b99a13e6`; задача и T-388 закрыты, слиты в `main` fast-forward; финальный debug-деплой — [реестр](../history/deployments.md) |
| 2026-12-16 | Dogfood п.1 переформулирован под device-проверенную форму (регион через сгиб + `TAB`) после вопроса владельца «как тестировать»; пп. 2–3 подтверждены владельцем («ок») |
| 2026-12-16 | **Dogfood закрыт владельцем: пп. 1–3 подтверждены** («1. работает», «2 — ок», «3 — ок») — **AC-5 полный, задача завершена**; далее T-389 по команде |
