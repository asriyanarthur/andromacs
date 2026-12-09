# HANDOFF — точка возобновления (2026-12-09; T-352 в работе, круг 2)

> Новая сессия: прочитать этот файл, затем [STATE.md](STATE.md),
> [BACKLOG.md](BACKLOG.md), спеку [S-061](specs/S-061-buffer-lists.md) и
> контракт [T-352](tasks/T-352-agenda-outline-buffer.md) — **§ «Точка возобновления»**
> (точная карта сделанного/остатка + паттерны миграции тестов + ПЛАН OUTLINE).
> Команда владельца для старта: «продолжай» / «продолжай по T-352».
> **Внимание: КОД T-352 в рабочем дереве НЕ закоммичен. main+JVM зелёные,
> androidTest КОМПИЛИРУЕТСЯ, instrumented повестки 134/136 (2 page-теста —
> дефекты миграции круга 1, НЕ флаки). НЕ коммитить КОД до зелёного androidTest.
> Handoff-документы зафиксированы отдельным docs-коммитом (`5e1db98`); код
> продолжать в том же рабочем дереве.** Worktree нет.

## Где мы

- **P-008 «Emacs всегда включён» закрыт кодом** («ок» владельца 2026-12-09):
  T-347 (модель/запуск/экран), T-348 (автоперезапуск), T-350 (чистка docs),
  T-349 (гейт+деплой). Деплой **`52e633f`** (sha `cc811af0c9071a3e…`) в папке
  тестирования; гейт: check.sh SUCCESS, connected **425/0** (4 м 24 с),
  Maestro **43/43** (шардинг + точечный ретрай 97/100 — п.34), visual без
  регрессий, холодный старт 713–728 мс (до 593–602; OQ-051 отложен).
  **M82 ждёт dogfood владельца** — чек-лист 7 пунктов в
  [T-349 § Dogfood](tasks/T-349-emacs-always-on-gate.md). При расхождении —
  круг фикса по пункту, не переоткрывать пакет целиком.
- **T-346** (git perf-outcome + замки) закрыт, ревью 0/0/2.
- **T-358** закрыт: fling списка файлов панели мёртв при секции «Буферы»
  (вложенный scroll) — внутренний скролл буферов только при >4 буферах.
  Дефект предсуществующий; при >4 буферах может вернуться — полный фикс
  вложенного скролла панели отдельной задачей при жалобе.
- **P-006 фундамент готов:** спеки S-061 (M83) / S-062 (M84), задачи
  T-351…T-357; **T-351 `ListBuffer`** (`:core/editor`) реализован, 6/0 +
  мутационный контроль. Независимое ревью спеки S-061 и пакета M83 ещё не
  было — провести перед закрытием milestone (R-REVIEW-IND).
- Долг подтверждения: M82 — один milestone; старт M83 санкционирован владельцем
  («сделай всё», 2026-12-09), лимит R-DEBT не превышен.

## Следующие шаги (порядок)

1. **T-352 — В РАБОТЕ (круг 2, не завершён).** Буферная модель ПОВЕСТКИ реализована,
   JVM-зелёная; **instrumented-миграция повестки ЗАВЕРШЕНА** (`AgendaScreenTest`,
   `AgendaCursorFocusTest`, `AgendaFocusRestorationTest`, `KeysReviewReproTest`,
   `SharedKillRingFlowTest`), androidTest компилируется, **134/136 зелёные**.
   ОСТАЛОСЬ (порядок): **(а)** 2 page-теста — дефекты миграции круга 1
   (`AgendaCursorFocusTest.page_ctrlV…` — журнал пуст; `KeysReviewReproTest.d12…`
   — harness не reanchor-ит offset при reload); диагностика + гипотезы фикса — в
   [T-352 § Точка возобновления, п.0](tasks/T-352-agenda-outline-buffer.md).
   **(б)** OUTLINE (main + ~12 Robolectric тап-тестов) — ПЛАН там же.
   **(в)** Maestro (`80/35/39/fold_persist/98` → doubleTapOn; pending-тапы и
   заголовки `75/85` не трогать). **(г)** независимое ревью пакета (R-REVIEW-IND).
   Коммит КОДА только зелёным. Паттерны/уроки миграции — в task-файле.
2. **T-353** — occur/clocktable/поиск/версия на том же контракте (clocktable —
   один Text: спаны + скролл по высоте строки; поиск: фокус поля не
   перехватывает буквы).
3. **T-354** — гейт M83 (перф до/после в реестр таймингов, visual, Maestro
   43/43, деплой, dogfood). Перед закрытием — независимое ревью пакета
   (R-REVIEW-IND): спека S-061 + контракты + diff.
4. **T-355/T-356** — keymap повестки (`s`/`d` через save-pipeline; RET-варианты;
   паритет keymap↔M-x), затем **T-357** гейт M84 + решение по occur-edit.

## Подводные камни (проверено этой сессией)

- **IME-сага** (testing-flaky п.25/26): перевязка KeyHostView поднимает IME
  повторно; ранние hide отклоняются/отменяются. НЕ заменять IMM-hide на
  insets-композ-hide; `releaseFocusForNavigation` ДО смерти хоста; Maestro
  `hideKeyboard` = системный BACK.
- **Панель файлов**: вложенный `verticalScroll` секции буферов ломает fling
  списка (T-358); `scrollUntilVisible` в шард-прогоне на двух эмуляторах
  флейчит (п.34) — при падении точечный перепрогон на одном эмуляторе.
- **Robolectric**: always-on распаковка Emacs в JVM-тестах мусорила и флейчила
  сьют — `BundledEmacsInstaller.ensureInstalled` теперь проверяет исполняемый
  файл до распаковки; не убирать эту проверку.
- **Движок**: `reconfigure` присоединяется к идущему запуску (не плодит второй
  процесс); фаза (б) рукопожатия отсоединена и не ждёт вызывающими (дедлок
  сверки B-1 ревью S-063); вызовы рукопожатия идут к сырому движку (метка
  `Handshake` в контексте).
- **Сборки/установки**: при параллельных задачах Gradle `:app:assembleDebug`
  может выполниться даже когда sibling-тест упал — перед установкой APK
  проверять `BUILD SUCCESSFUL` и mtime APK, иначе гоняешь старую сборку.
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
