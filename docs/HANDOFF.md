# HANDOFF — точка возобновления (2026-12-09; T-353 ЗАКРЫТ коммитом 48cbef9)

> Новая сессия: прочитать этот файл, затем [STATE.md](STATE.md),
> [BACKLOG.md](BACKLOG.md), спеку [S-061](specs/S-061-buffer-lists.md) и
> контракт [T-354](tasks/T-354-m83-gate.md) (§ «Вход пакетного ревью»).
> Команда владельца для старта: «продолжай» / «проведи гейт M83».
> Дерево чистое (после handoff-коммита), worktree нет. T-353 закрыт
> (`48cbef9`): occur/clocktable/search на ListBuffer, версия — паритет T-316
> без правок; ревью round 1 0/0/7 — D-1/D-2/D-5/D-6/D-7 исправлены кругом 2,
> D-3/D-4 отложены на dogfood M83. Проверки: JVM зелёные, instrumented 90/90
> (3 класса), Maestro 6/6 (00,99,37,101,105,95) + 3/3 (00,99,37), visual
> light+dark PASS. Деплой `48cbef9` в папке тестирования (sha256
> 008d44ed5e68267c…, 49 361 628 Б) — [реестр](history/deployments.md);
> dogfood-чек-лист — [T-353 § Dogfood](tasks/T-353-occur-clocktable-search-version.md).
> Полный гейт M83 (перф/память 400k/Maestro 43/43/check-90/деплой-гейт/пакетное
> ревью) — **T-354**, следующая задача.

## Где мы

- **M83 (S-061):** T-351/T-352/T-353 закрыты. Осталось: **T-354** — гейт M83:
  перф до/после в реестр таймингов + замер Java-heap на базе 400k (D-3 T-352:
  один split), visual, Maestro 43/43 (шардинг; при флейке п.34 — точечный
  ретрай), check-90, деплой + dogfood-чек-лист, пакетное ревью R-REVIEW-IND
  (спека S-061 + контракты T-351…T-353 + diff диапазона a126627^..HEAD).
  **Вход пакетного ревью — находки F-1/F-2/F-3** (§ «Вход пакетного ревью»
  T-354): F-1 agenda/outline копируют пустой регион (против S-059 §8,
  major-кандидат), F-2 outline copyRegionCommand stale remember-проекция
  (major-кандидат), F-3 выровнять FR-2 об исключении версии. F-1/F-2 — фикс
  тривиален паттерном T-353 (живые mark/point + no-op пустого региона),
  решает пакетное ревью/primary на гейте. Затем M84: T-355/T-356 → T-357.
- **P-008 «Emacs всегда включён» закрыт кодом, M82 ждёт dogfood владельца**
  (чек-лист 7 пунктов [T-349 § Dogfood](tasks/T-349-emacs-always-on-gate.md));
  деплой M82 — `52e633f`. Долг подтверждения: M82 + M83 = 2 (лимит R-DEBT,
  M83 санкционирован владельцем «сделай всё» 2026-12-09) — новый milestone
  не стартовать до dogfood.
- Отложено с обоснованием: **D-3/D-4 T-353** (point/регион за ellipsis
  maxLines=2 невидимы; каретка при point==length/пустой строке) — пределы
  спан-каретки (класс D-8 T-352), проверить на dogfood M83; **D-7 T-352**
  (гонка tapOn+ENTER с отложенным onClick) — мониторинг на гейте T-354;
  **D-8 T-352** (спан-каретка конец строки == последний символ) — dogfood M83.

## Следующие шаги (порядок)

1. **T-354** — гейт M83 (контракт + вход F-1/F-2/F-3): перф до/после
   (повестка 1413, outline 400k, occur ≤1000, поиск) + память 400k;
   check.sh → connected-shard (425+) → Maestro 43/43 шардингом → check-90;
   visual light/dark; пакетное ревью R-REVIEW-IND диапазона M83; фиксы
   F-1/F-2 по вердикту ревью; деплой + dogfood-чек-лист (T-353 § Dogfood +
   пункт смены семантики тапа).
2. **T-355/T-356** — keymap повестки (`s`/`d` через save-pipeline;
   RET-варианты; паритет keymap↔M-x), затем **T-357** гейт M84 + решение по
   occur-edit.

## Подводные камни (проверено этой сессией)

- **Maestro:** `doubleTapOn` (2.10.0) НЕ распознаётся Compose
  `combinedClickable` → `tapOn` (ставит point) + `pressKey: ENTER`;
  text-regex — FULL-match (testing-flaky п.36). Sleep-команды в 2.10 нет;
  гонку отложенного onClick (~300 мс) закрывать в продукте (фокус на
  тап-down, T-353 D-1) или единственным результатом в фикстуре.
- **adb-жесты visual:** C-SPC через `keycombination 113 62` ест Gboard →
  C-2 (`113 9`); C-n=`113 42`, C-f=`113 34`, C-e=`113 33`, C-a=`113 29`,
  M-w=`57 51`. Тап по центру КОРОТКОЙ строки клампится в её конец — C-f там
  инертен (Emacs point-max); жесты региона начинать с C-a/C-n. Повторный
  C-2 при активном mark СНИМАЕТ его (toggle). Реальный org-clocktable
  начинает таблицу с `\n` — строка 0 буфера пустая, C-e на ней инертен,
  каретка на `\n` невидима (предел D-8).
- **LazyColumn-стражи:** узел за viewport НЕ существует в семантике —
  `assertIsNotSelected` падает «could not find node»; сильнее и корректнее
  `assertDoesNotExist` (point не может быть на несуществующей строке).
- **Серии инъекций без waitForIdle** обгоняют рекомпозицию: remember-проекции
  (regionBounds/buffer) устаревают в обработчиках — читать живые делегаты
  state / rememberUpdatedState (дефекты круга 1 T-353 и F-2 outline).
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