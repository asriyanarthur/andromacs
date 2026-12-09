# HANDOFF — точка возобновления (2026-12-09, пакет P-008 на гейте)

> Для продолжения в **чистом контексте**: прочитать этот файл, затем
> [STATE.md](STATE.md), [BACKLOG.md](BACKLOG.md) и
> [S-063](specs/S-063-emacs-always-on.md) / [T-349](tasks/T-349-emacs-always-on-gate.md).

## Где мы

- **Пакет P-008 «Emacs всегда включён»** («ок» владельца 2026-12-09):
  T-347 (модель/запуск/экран), T-348 (автоперезапуск), T-350 (чистка
  документации) закрыты; **T-349 — гейт, деплой, dogfood** (флоу 86/87/88/105/109
  без шага включения; instrumented настроек/export переписаны). Спека S-063
  прошла два круга независимого ревью (B-1 дедлок сверки и N-1/N-2 закрыты).
- **T-346 закрыт** (git: честные perf-outcome + восстановление замков),
  ревью 0/0/2, F-2 закрыт тестом. Деплой T-346+T-347 — в реестре (`d4c597f`).
- **Долг подтверждения (R-DEBT):** M82 (P-008) ждёт dogfood владельца.
  Фазы B/C P-006 владелец разрешил тем же решением 2026-12-09 («p-006 тоже
  делай… сделай всё, порядок определи сам») — продолжение без ожидания
  подтверждения санкционировано; при деплое M82 чек-лист уходит владельцу.
- **Следующая работа после P-008:** фазы B/C [P-006](proposals/P-006-everything-is-a-buffer.md)
  (спеки S-061/S-062 ещё не написаны; T-315 ч.2 влита в фазу B).
- **M79, M80, M81 закрыты** (2026-12-07/08, dogfood владельца): единый слой
  ввода S-060 (P-006 фаза A), mark/kill-ring S-059 — архивы
  [M79](history/milestones/M79.md), [M80](history/milestones/M80.md),
  [M81](history/milestones/M81.md).
- **P-007 закрыт 2026-12-09** (ускорение тестов, этап 2): JVM 26 с, Maestro
  43/43 за ~19 мин (шардинг ×2), connected — 427 тестов на двух эмуляторах
  за ~4 м 15 с. T-345 (index.lock) подтверждён владельцем по dogfood.
- **T-343:** JVM-Robolectric-класс outline — канон (79 тестов), в connected
  осталось 2 IME-теста. Масштабирование Robolectric — «не масштабируем»
  (владелец, 2026-12-09).
- **IME-сага (уроки для любых будущих правок ввода):**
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

## Порядок следующих шагов

1. **Довести [T-349](tasks/T-349-emacs-always-on-gate.md):** полный гейт
   (check.sh, connected-shard, Maestro 43/43 шардингом, check-90, перф,
   light/dark), замер холодного старта (AC-7; «до» — строка T-344 C5 в
   [реестре таймингов](testing-timings.md)), деплой + dogfood-чек-лист.
2. Затем фазы B/C [P-006](proposals/P-006-everything-is-a-buffer.md):
   спеки S-061 (буферные списки, M83) и S-062 (keymap повестки, M84) — по
   решениям proposal §3–§4; T-315 ч.2 (уроки stash) — в фазу B.
3. Любой ответ с tool-вызовами — таблица только последнего хода
   `ход | модель | токены in/out/reas | длительность | конец`, строки по
   моделям и подзадачам (`scripts/turn-report.sh`; полная история для
   анализа — `--history`; docs/15 п.9 режимов).

## Машинные заметки

- `. scripts/env.sh` перед Gradle (JDK/SDK/adb/эмулятор).
- JVM: `./gradlew :app:testDebugUnitTest :core:keys:test :core:editor:test`.
- **Эмулятор — только `scripts/avd.sh start`** (headless; с окном прогоны
  в ~5 раз медленнее — testing-flaky п.29). Полный connected — одним
  запуском на холодном эмуляторе: `scripts/avd.sh stop && scripts/avd.sh
  start`, затем `./gradlew :app:connectedDebugAndroidTest`; на двух
  эмуляторах — `scripts/connected-shard.sh` (~4 м 15 с, 427 тестов).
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
  расследования; пункты 25 (Maestro hideKeyboard=BACK) и 26 (IME-хвост,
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
