# HANDOFF — точка возобновления (2026-12-08, после T-337)

> Для продолжения в **чистом контексте**: прочитать этот файл, затем
> [STATE.md](STATE.md), [BACKLOG.md](BACKLOG.md) и task-файлы T-331/T-332
> (дрейф Maestro), [T-337](tasks/T-337-test-speedup.md) (тестовый контур).

## Где мы

- **M79 закрыт 2026-12-07** («ок» владельца по dogfood) — [архив
  M79](history/milestones/M79.md); **M80 закрыт 2026-12-08**
  («работает»/«подтверждаю») — mark/kill-ring S-059 + дефект dogfood
  [T-335](tasks/T-335-yank-narrowed-crash.md); гейт
  [T-336](tasks/T-336-m80-gate.md) (Maestro 35/8, check-90 PASS); архив
  [M80](history/milestones/M80.md). R-DEBT погашен.
- **T-337 закрыт 2026-12-08 — ускорение тестового контура.** Причина
  медленных прогонов — окно эмулятора (с окном тот же батч 19 мин, без
  окна — 3.6 мин), не тесты. Теперь эмулятор поднимается только через
  `scripts/avd.sh` (headless, анимации off), `run.sh` стартует без окна;
  полный connected — 11,5 мин, полный Maestro — 39 мин.
  `EditorScreenTest` разбит на 6 классов + базу `EditorScreenTestBase`
  (список — в задаче); тайминги и хотспоты — [реестр](testing-timings.md).
  Наблюдения по продукту OQ-056 (клавиши быстрее кадра в windowed-режиме)
  и OQ-057 (C-p из конца буфера) закрыты решением владельца «пусть так
  работает» — продукт не меняется.
- **M81: T-325…T-330 реализованы; гейт T-331 круг 2 завершён** (деплой
  `97f69bc`, реестр): ревью [M81-S-060](reviews/M81-S-060-input-layer-review.md)
  — 0 blocker/0 major/5 minor (D-1…D-4 закрыты); check.sh SUCCESS; полный
  connected 498 (1 env-флейк — EditorScreenTest IME-путь, **изолированно
  85/85 ×3**, п.23-пойзон); канонический Maestro **34/9, check-90 PASS**
  (с 28/15); перф в базах; visual сняты.
- **Остаток Maestro 9 = дрейв ДО-M70-флоу** (НЕ регрессии M81): повестка
  поднимает клавиатуру на входе (M70, S-053) — свайпы на 50% высоты уходят
  в IME, back-счётчики старых флоу сломаны конвенцией «IME гасится первым
  Back» (20/37/88/70/96/65b), состояние outline от порядка (38), палитра
  ниже fold (39c), движок-env (109). Назначения в
  [T-331 § История](tasks/T-331-m81-gate.md) — флоу-патчи следующим кругом
  по слову владельца.
- **IME-сага (уроки для любых будущих правок ввода)**:
  - Корень: перевязка KeyHostView после закрытия панели/палитры поднимает
    IME повторно; ранние hide отклоняются (`PHASE_CLIENT_VIEW_SERVED`) или
    отменяются insets-анимацией. Фикс: крючок
    `KeyHostView.onCreateInputConnection` (hide сразу после установления
    новой сессии; гейт `wantsSoftInput`).
  - НЕ заменять работающий IMM-hide на insets-композ-hide (регрессия
    20/88/90/98/102/106 — откаты в `97f69bc`).
  - Класс T-329: навигационный выход из host-экрана —
    `releaseFocusForNavigation` ДО смерти хоста (теперь в палитрах ВСЕХ
    экранов + AppRoot перед пушем редактора).
  - Maestro `hideKeyboard` = системный BACK: при скрытой IME выходит из
    приложения (флоу 100 → лаунчер). Реестр: testing-flaky п.25/26.
- **Ждёт dogfood:** сборка `97f69bc` (реестр) — чек-лист
  [T-331 § Dogfood](tasks/T-331-m81-gate.md) п.1–7 (повестка, read-only
  поверхности, редактор, хорды ЙЦУКЕН, журнал, kill-последнего-буфера).

## Порядок следующих шагов

1. **M80/M81 и T-337 закрыты** (2026-12-08). Дальше по слову владельца:
   флоу-патчи дрейфа ДО-M70 (флоу 37/38/39c/65b/96/109 — падают в полном
   Maestro, назначения в [T-331](tasks/T-331-m81-gate.md)); фазы B/C
   P-006 (S-061/S-062) — спеки.
2. Любой ответ с tool-вызовами — таблица ходов `ход | токены in/out/reas |
   длительность | конец` (`scripts/turn-report.sh`; docs/15 п.9 режимов).

## Машинные заметки

- `. scripts/env.sh` перед Gradle (JDK/SDK/adb/эмулятор).
- JVM: `./gradlew :app:testDebugUnitTest :core:keys:test :core:editor:test`.
- **Эмулятор — только `scripts/avd.sh start`** (headless; с окном прогоны
  в ~5 раз медленнее — testing-flaky п.29). Полный connected — одним
  запуском на холодном эмуляторе: `scripts/avd.sh stop && scripts/avd.sh
  start`, затем `./gradlew :app:connectedDebugAndroidTest` (~11,5 мин).
  В конце рабочего блока — `scripts/avd.sh stop`, `adb kill-server`,
  `./gradlew --stop` (RAM-политика AGENTS.md).
- Instrumented (R-INSTR), только затронутые классы:
  `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=<FQCN>`.
  Тесты редактора — 6 классов: `EditorScreenStateTest`,
  `EditorMxCommandsTest`, `EditorFindReplaceTest`, `EditorKeysTest`,
  `EditorMarkKillRingTest`, `EditorWindowedNarrowedTest` (общие хелперы — в
  `EditorScreenTestBase`); ключи в тестах — только `pressKey` (кадр после
  каждого нажатия; пакетная инъекция ломает windowed-режим, OQ-056).
- **Флейк-реестр:** [testing-flaky.md](testing-flaky.md) — сверяться ДО
  расследования; новые п.25 (Maestro hideKeyboard=BACK) и п.26 (IME-хвост,
  PHASE-классы, уроки каналов гашения).
- **IME-пойзон-флейки полного сьюта (п.22–23):** на headless-эмуляторе
  полный connected дважды прошёл без них (T-337); при подозрительном
  падении — перепроверить класс изолированно, не чинить вслепую. Медленные
  прогоны — сначала testing-flaky п.29 (окно эмулятора).
- **Краш владельца без logcat:** просить `diagnostics-crash.log` ФАЙЛОМ.
- Деплой (R-DEPLOY): `:app:assembleDebug` → `cp` в
  `/Users/asriyanarthur/all/projects/2021-01-01 progs/` → sha256 → строка в
  [реестр](history/deployments.md). Сборка после коммита.
- ntfy-пуш и пути — машинная копия `~/.config/opencode/AGENTS.md`.
