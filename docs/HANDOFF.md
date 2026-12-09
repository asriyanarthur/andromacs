# HANDOFF — точка возобновления (2026-12-09; T-352 ЗАКРЫТ коммитом a126627)

> Новая сессия: прочитать этот файл, затем [STATE.md](STATE.md),
> [BACKLOG.md](BACKLOG.md), спеку [S-061](specs/S-061-buffer-lists.md) и
> контракт [T-353](tasks/T-353-occur-clocktable-search-version.md).
> Команда владельца для старта: «продолжай» / «продолжай по T-353».
> Дерево чистое, worktree нет. T-352 закрыт (`a126627`): повестка+outline на
> буфере, ревью round 1 (0 blocker/3 major/7 minor) — major+5 minor исправлены
> кругом 5, D-7/D-8 отложены с обоснованием (мониторинг гейта T-354 / dogfood M83).
> Проверки: JVM 1348/0, outline Robolectric 85/85, instrumented 140/140,
> Maestro 11/11 точечно, visual sanity light/dark + WEEK-спаны PASS.
> Деплой/полный гейт M83 — на T-354 (контракт T-352 санкционирует перенос).

## Где мы

- **M83 (S-061):** T-351 `ListBuffer` и T-352 (повестка+outline) закрыты.
  Осталось: **T-353** (occur/clocktable/поиск/версия), **T-354** (гейт M83:
  перф до/после + замер памяти 400k по D-3, visual, Maestro 43/43, деплой,
  dogfood, пакетное ревью R-REVIEW-IND). Затем M84: T-355/T-356 → T-357.
- **P-008 «Emacs всегда включён» закрыт кодом** («ок» владельца 2026-12-09):
  деплой **`52e633f`** в папке тестирования; гейт: check.sh SUCCESS, connected
  **425/0**, Maestro **43/43**, visual без регрессий, холодный старт 713–728 мс
  (OQ-051 отложен). **M82 ждёт dogfood владельца** — чек-лист 7 пунктов в
  [T-349 § Dogfood](tasks/T-349-emacs-always-on-gate.md). При расхождении —
  круг фикса по пункту, не переоткрывать пакет целиком.
- Долг подтверждения: M82 — один milestone; M83 санкционирован владельцем
  («сделай всё», 2026-12-09), лимит R-DEBT не превышен.
- Отложено с обоснованием (T-352 ревью): **D-7** (Maestro tapOn+ENTER гонка с
  отложенным onClick; sleep-команды в Maestro 2.10 нет, детерминированный
  страж требует semantics-маркера point — при флейке на гейте T-354);
  **D-8** (спан-каретка: конец строки == последний символ, пустая строка без
  каретки — предел подхода спеки, проверить на dogfood M83). Наблюдения ревью
  для T-353/T-354: кламп `ListBuffer.lineLength` на пустом буфере; harness
  `KeysReviewReproTest.onMove` без goalColumn; автоскролл outline ставит начало
  slice к верху viewport (dogfood).

## Следующие шаги (порядок)

1. **T-353** — occur/clocktable/поиск/версия на буферном контракте S-061:
   clocktable — один Text (спаны + скролл по высоте строки); поиск: фокус поля
   не перехватывает буквы; Maestro-миграция occur-строк (флоу `99`) — паттерн
   `tapOn`+`pressKey ENTER`. Кламп `lineLength` пустого буфера — сюда же.
2. **T-354** — гейт M83: перф до/после в реестр таймингов + замер Java-heap на
   базе 400k (D-3: один split), visual, Maestro 43/43 (шардинг; при флейке
   п.34 — точечный ретрай), деплой + dogfood-чек-лист, пакетное ревью
   R-REVIEW-IND (спека S-061 + контракты + diff диапазона). Мониторинг D-7.
3. **T-355/T-356** — keymap повестки (`s`/`d` через save-pipeline; RET-варианты;
   паритет keymap↔M-x), затем **T-357** гейт M84 + решение по occur-edit.

## Подводные камни (проверено этой сессией)

- **Maestro:** `doubleTapOn` (2.10.0) НЕ распознаётся Compose `combinedClickable`
  → `tapOn` (ставит point) + `pressKey: ENTER`; text-regex — FULL-match
  (testing-flaky п.36): ведущий пробел display-текста ломает «X.*».
- **adb-жесты:** C-SPC через `keycombination 113 62` ест Gboard при открытом IME
  → аппаратная альтернатива C-2 (`113 9`); тап по строке СНИМАЕТ mark (регион
  тапами не поставить — mark ставить между тапом и клавишами); uiautomator dump
  ломает input-состояние последующих connected-классов (п.19).
- **IME-сага** (testing-flaky п.25/26): перевязка KeyHostView поднимает IME
  повторно; ранние hide отклоняются/отменяются. НЕ заменять IMM-hide на
  insets-композ-hide; `releaseFocusForNavigation` ДО смерти хоста.
- **Панель файлов**: вложенный `verticalScroll` секции буферов ломает fling
  списка (T-358); `scrollUntilVisible` в шард-прогоне на двух эмуляторах
  флейчит (п.34) — при падении точечный перепрогон на одном эмуляторе.
- **Robolectric**: always-on распаковка Emacs в JVM-тестах мусорила и флейчила
  сьют — `BundledEmacsInstaller.ensureInstalled` проверяет исполняемый файл до
  распаковки; не убирать эту проверку.
- **Движок**: `reconfigure` присоединяется к идущему запуску; фаза (б)
  рукопожатия отсоединена и не ждёт вызывающими; вызовы рукопожатия идут к
  сырому движку (метка `Handshake`).
- **Сборки/установки**: при параллельных задачах Gradle `:app:assembleDebug`
  может выполниться даже когда sibling-тест упал — перед установкой APK
  проверять `BUILD SUCCESSFUL` и mtime APK.
- **Семантика заголовков секций (T-352 D-2)**: шеврон+пробел — один Text
  (cols 0–1 буфера), title — сдвиг −2; merged-семантика склеивает region с
  foldDescription шеврона — ассерты на unmerged-дереве.
- Флейки/среда — сверяться с [testing-flaky.md](testing-flaky.md) ДО
  расследования; тайминги каждого прогона — в [testing-timings.md](testing-timings.md).

## Машинные заметки

- `. scripts/env.sh` перед Gradle/adb/эмулятором. Эмулятор — только
  `scripts/avd.sh start` (headless); второй AVD — `AVD=andromacs_test2`.
- JVM: `./gradlew :app:testDebugUnitTest :core:keys:test :core:editor:test
  :core:emacs:test`; полный гейт — `scripts/check.sh` + `scripts/connected-shard.sh`
  (полнота 425) + `.maestro/run.sh --shard 1/2 & --shard 2/2 & wait`.
- Instrumented точечно: `-Pandroid.testInstrumentationRunnerArguments.class=<FQCN>`;
  тесты редактора — 6 классов, ключи только `pressKey` (OQ-056).
- Деплой (R-DEPLOY): сборка ПОСЛЕ коммита → `cp` в
  `/Users/asriyanarthur/all/projects/2021-01-01 progs/` → sha256 → строка в
  [реестр](history/deployments.md) + dogfood-чек-лист в task-файле.
- Конец рабочего блока: `scripts/avd.sh stop` (оба AVD), `adb kill-server`,
  `./gradlew --stop` + kill демонов по jps (RAM-политика AGENTS.md).
- Отчётность: таблица последнего хода `scripts/turn-report.sh` (полная история
  `--all`/`--history` — по запросу владельца); ntfy-пуш — строго последний
  tool-call хода (`~/.config/opencode/ntfy-attn.sh`).