# HANDOFF — точка возобновления (2026-12-10; M84 dogfood п.2–7 ок, п.1 дефект T-360 исправлен + деплой, повтор ожидается)

> Новая сессия: прочитать этот файл, затем [STATE.md](STATE.md),
> [BACKLOG.md](BACKLOG.md), архив [M84](history/milestones/M84.md), спеку
> [S-062](specs/S-062-agenda-keymap-parity.md) и задачи T-355/T-356/T-357/T-359/T-360.
> Команда владельца для старта: dogfood-вердикт — повтор п.1
> [T-360 § Dogfood](tasks/T-360-agenda-picker-keyboard-restore.md) + п.2–7
> [T-357 § Dogfood](tasks/T-357-m84-gate.md) («принимаю» → закрыть M84) /
> жалобы → дефект-задачи.
> Дерево чистое (после handoff-коммита), worktree нет.
> **M84 (S-062): dogfood п.2–7 подтверждены владельцем 2026-12-10; п.1 дефект**
> (клавиатура не возвращалась после s/d-picker) → **T-360 исправлен** — сборка
> `fa76846` (код `6bb03cb`) в папке тестирования (sha256 d42bd9558a195ac7…,
> 49 828 993 Б) — [реестр](history/deployments.md). Фикс restore-ветки
> (wantsSoftInput до requestFocus + ретраи по результату); Back-гейт T-328 цел.
> Проверки T-360: connected 136/0; Maestro 00,81 2/2; check.sh SUCCESS; visual
> light/dark PASS; ревью 0/0/2 minor закрыты ([отчёт](reviews/T-360-agenda-picker-keyboard-restore-review.md)).
> Гейт M84 (T-357) зелёный 2026-12-10 (connected 470/0, Maestro 44/44, check-90).
> **R-DEBT = 1** (M84 ждёт повтор dogfood п.1). M82/M83 закрыты 2026-12-10.

## Где мы

- **M84 (S-062) — keymap повестки:** `s`/`d` = org-agenda-schedule/deadline
  (планирование строки под point через существующий picker + save-pipeline),
  `RET` = org-agenda-open, `C-u RET` = org-narrow-to-subtree на point;
  M-x org-agenda-* исполняются сразу на point; pending-row команды без клавиш
  помечены `mxOnly`; паритет — полный перебор аккордов keymap с whitelist
  движений; журнал клавиша/M-x идентичен; справка «Клавиши повестки».
- **T-359 (дефект гейта, предсуществующий):** Rust-сканер читал только первый
  planning-ключ строки — DEADLINE поверх SCHEDULED терялся моделью. Фикс
  `parse_planning_all`; найдено авторским прогоном флоу 81 ДО гейта.
- **Решения primary 2026-12-10 (владелец делегировал, спать):** конфликт
  записи = поведение S-051 (refresh+журнал, без диалога) — ред. спеки FR-1,
  OQ-S062-2 (диалог — отдельная спека по решению владельца); occur-edit —
  отложен (отдельная спека после M84, P-006 §9.2).
- **Отложено (решение владельца после dogfood M84):** m-1 ревью (журнал
  отказа `ui.agenda.edit id=org-schedule/deadline` вместо вызванной
  org-agenda-* — amend контракта onSetPlanning); m-2(б) (баннер pending
  переживает C-u RET — паритет с меню); T-2 (асимметрия границ чтения/записи
  на malformed planning-строках — отдельная задача).
- Прежние отложенные M83 (ellipsis-класс D-3/D-4/D-8, drawer-семантика п.37,
  mark-навигация наблюдение 7) — без жалоб, остаются наблюдениями.

## Следующие шаги (порядок)

1. Dogfood владельца: повтор п.1 T-360 (клавиатура возвращается после s/d-picker
   → OK/Отмена) + регресс п.2–7 T-357: «принимаю» → закрыть T-360 и M84
   (архив/STATE/BACKLOG, R-DEBT=0); жалобы → дефект-задачи, не новый milestone.
2. Решение владельца по occur-edit-mode (отдельная спека) и OQ-S062-2
   (диалог конфликта), m-1/m-2(б)/T-2 — по запросу.
3. Новый milestone — только после закрытия M84 (R-DEBT).

## Подводные камни (проверено этой сессией)

- **Maestro умеет буквы повестки через `inputText`** (IME-коммит в
  KeyHostView.commitText → Keymap, T-328): `pressKey` букв по-прежнему нельзя
  (OQ-S053-4), но inputText — штатный путь простых клавиатур; флоу 81 это
  использует. C-u/аппаратные хорды — только instrumented.
- **Tap по item палитры в scratch-флоу — по тексту ОПИСАНИЯ** (уникален), не
  по id (testTag item в unmerged-дереве, Maestro его не видит) и не по id-тексту
  (совпадает с текстом поля ввода — тап уходит в поле).
- **Planning-строка с двумя ключами** — канон Org и write-пути PlanningEdit;
  парсер обязан читать все ключи (T-359). Регрессия видна как «запись успешна,
  повестка не изменилась» + `perf.index.file deadline=N` не растёт.
- **Отложенный onClick тапа (~300 мс):** между tapOn и буквой — ассерт строки
  (латентность Maestro); паттерн tap→ENTER флоу 80 эмпирически зелёный.
- **Мутационный контроль паритет-стражей:** пересечение `names ∩ registry`
  вакуумно для новых имён — классифицируй whitelist'ом движений (M-1 ревью).
- Прежние уроки (Maestro-шарды параллельно, --only включает 00, uimode-тоггл
  ломает adb-навигацию → scratch zz-флоу, waitUntil(Selected) не waitForIdle,
  мутационный контроль репродьюсеров) — в [testing-flaky.md](testing-flaky.md)
  и историях T-352/T-353/T-354.

## Машинные заметки

- `. scripts/env.sh` перед Gradle/adb/эмулятором. Эмулятор — только
  `scripts/avd.sh start` (headless); второй AVD — `AVD=andromacs_test2`.
- JVM: `./gradlew :app:testDebugUnitTest :core:keys:test :core:editor:test
  :core:emacs:test :core:parser:test`; Rust: `(cd rust/org-parser && cargo test)`.
- Полный гейт — `scripts/check.sh` + `scripts/connected-shard.sh`
  (полнота **470**, EXPECTED_TOTAL в скрипте) + Maestro шардингом ×2 (44 флоу).
- Instrumented точечно: `-Pandroid.testInstrumentationRunnerArguments.class=<FQCN>`;
  тесты редактора — 6 классов, ключи только `pressKey` (OQ-056).
- Деплой (R-DEPLOY): сборка ПОСЛЕ коммита → `cp` в
  `/Users/asriyanarthur/all/projects/2021-01-01 progs/` → sha256 → строка в
  [реестр](history/deployments.md) + dogfood-чек-лист в task-файле.
- Конец рабочего блока: `scripts/avd.sh stop` (оба AVD), `adb kill-server`,
  `./gradlew --stop` + kill демонов по jps (RAM-политика AGENTS.md).
- Отчётность: таблица последнего хода `scripts/turn-report.sh` (полная история
  `--history` — по запросу владельца); ntfy-пуш — строго последний tool-call
  хода (`~/.config/opencode/ntfy-attn.sh`).