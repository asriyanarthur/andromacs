# T-398: Скрытые ordinary edits, MC coordinates и windowed scroll после T-388

- **ID:** T-398
- **Статус:** `in-progress`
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

1. Fold → region через скрытое тело → C-y: первая команда только раскрывает; source
   не теряется; повторный видимый yank работает.
2. Sparse с двумя видимыми заголовками → MC → C-n/C-e и ввод: скрытых правок нет,
   оба видимых заголовка получают fan-out.
3. Large-файл со свёрнутым верхним subtree → прокрутка до EOF и обратно; движение не
   останавливается на первом source-window.

## Точка возобновления

Ветка `task/T-398`, HEAD `08ea25d0`: **C-1/C-2 закоммичены**, полный JVM
**1577/1577** (`build/T-398-c1-c2-full-jvm-final.log`). Общий ordinary guard после
единого [B,E] clamp покрывает projection/yank/yank-pop/query-replace; rejected yank
не меняет ring, query traversal не продвигается. MC motion fail-closed, source edits
проверяются по OLD runs, результат — по NEW runs через descending
`VisibleProjection.remapRanges`; narrowing/EGV/off-screen регрессы зелёные.

**C-3 реализован после повторного R-ARCH.** Scroll report, old-anchor,
counter-scroll, residual и status используют visible↔source mapping одного
projection snapshot; source delta служит только направлением. Для giant fold
нулевой consumed scroll/drag является отдельным exhausted-intent: VM переходит к
следующей/предыдущей действительно видимой строке, EOF/narrowing — no-op. Сам fold
окно не двигает; source/dirty/undo не меняются.

RED → GREEN: три исходных real-field теста **3/3**
(`build/T-398-c3-device-first.log`); fold/giant-fold также возвращаются к `* Top`.
Полные folding/sparse/windowed классы **32/32**
(`build/T-398-c3-device-classes.log`). Полный app JVM **1582/1582**, core SUCCESS
(`build/T-398-full-jvm.log`), `check.sh` SUCCESS (`build/T-398-check.log`).
Первый полный connected набрал **763**, но нашёл регресс custom semantics:
`ScrollBy(0)` вернул `false` в `EditorHighlightBandTest`; нулевой delta исправлен как
успешный no-op, класс на исходном AVD **5/5** (`build/T-398-highlight-rerun.log`).
Финальный `check.sh` SUCCESS (`build/T-398-check-final.log`); повторный полный
connected **763/763, 0 фаз с падениями** (`build/T-398-connected-final.log`).

[R-REVIEW-IND круг 1](../reviews/T-398-review-round1.md): FAIL 0/3/0. M-1/M-2/M-3
получили RED → GREEN: общий `isVisibleMcResult` проверяет и master mark; scroll
sample/anchor сверяют source buffer identity + editCount; Initial-pass touch observer
сообщает exhausted intent на нижнем и верхнем краю при ненулевом range. Оба real-touch
drag-теста зелёные (`build/T-398-review1-drag-final.log`), затронутые device-классы
**34/34** (`build/T-398-review1-device-classes.log`), app JVM **1585/1585**, core
SUCCESS (`build/T-398-review1-full-jvm.log`), `check.sh` SUCCESS
(`build/T-398-review1-check.log`). Далее — полный connected (EXPECTED_TOTAL=765)
и независимый круг 2.

Полный connected после круга 1: **765/765**, 0 фаз с падениями
(`build/T-398-review1-connected.log`). [R-REVIEW-IND круг 2](../reviews/T-398-review-round2.md):
FAIL 0/3/0. Добавлены RED-репродьюсеры collapsed fold/sparse yank/projection edit,
всех marking-команд с hidden master/mark и NEW projection + stale captured buffer:
6 failures/59 (`build/T-398-review2-red.log`). Guard теперь применяет containing-run
и к collapsed точкам; marking до публикации проверяет master point/mark с reveal+
reject; collector использует `rememberUpdatedState(buffer)`, helper дополнительно
сверяет projection sourceLength. После разделения sparse yank/edit на независимые
фикстуры три затронутых JVM-класса GREEN **60/60** (`build/T-398-review2-green.log`).

**Следующая сессия:** полный app/core JVM, device folding+sparse+windowed,
`check.sh`, полный connected 765, затем R-REVIEW-IND круг 3. Последние полные гейты
относятся к дереву ДО дельты круга 2 и не должны выдаваться за финальные.
Не запускать ревью T-388, не сливать и не деплоить до T-398 PASS.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-16 | Создана задача после решения владельца «Новая задача + R-ESC»; исход — T-388 round 5 FAIL 1/2/0 |
| 2026-12-16 | **Круг 1 (переходный):** C-1/C-2 реализованы и закоммичены (`08ea25d0`), полный JVM 1577/1577; C-3 — три instrumented RED (fold/sparse/giant), только тесты остаются в дереве. R-ESC architect отменён для переноса в новую сессию, отчёта нет; продолжить с R-ARCH C-3 |
| 2026-12-16 | **C-3:** повторный R-ARCH закрыл пять coordinate-путей и отдельный zero-pixel giant-fold intent; три RED → GREEN, device 32/32, app JVM 1582/1582, `check.sh` SUCCESS, EXPECTED_TOTAL=763. Полный connected и независимый круг 1 T-398 — далее |
| 2026-12-16 | **R-REVIEW-IND круг 1 (дефект):** FAIL 0/3/0 — master mark, source snapshot, nonzero-edge drag. Все классы исправлены с RED → GREEN; device 34/34, app JVM 1585/1585, `check.sh` SUCCESS, EXPECTED_TOTAL=765; далее полный connected и круг 2 |
| 2026-12-16 | **R-REVIEW-IND круг 2 (дефект):** FAIL 0/3/0 — collapsed hidden writes, MC marking master/mark, NEW projection + captured OLD buffer. RED 6/59 → GREEN 60/60 на трёх классах; полные гейты после дельты и круг 3 — следующая сессия |
