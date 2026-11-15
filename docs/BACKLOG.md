# BACKLOG

Формат: задача → спецификация → milestone → статус.
Статусы: `done`, `in-progress`, `todo`, `blocked`.
Детали задач: [docs/tasks/](tasks/).

> В этом файле живут только **активные и запланированные** задачи. Закрытые
> milestone (M0…M44) и исторические разделы — в архиве:
> [docs/history/BACKLOG-archive.md](history/BACKLOG-archive.md).
> Milestone закрывается подтверждением владельца (AC) → раздел переносится в
> архив, в [STATE.md](STATE.md) остаётся строка сводной таблицы (правило —
> docs/15 п.7a).

## M45 — Командная панель M-x: fuzzy-палитра org-команд, org-schedule/deadline, поиск вниз (S-038) — ✅ реализован (T-208…T-214, 2026-11-16); **AC-8 ожидается**

| Задача | Название | Спека | Статус |
|---|---|---|---|
| T-208 | Ядро: `FuzzyMatch` (:core:parser), `PlanningEdit` (:core:editor, set/remove SCHEDULED/DEADLINE) + JVM-тесты | S-038 FR-M3, FR-P1 | done (parser 314/0, editor 273/0; +30 тестов) |
| T-209 | M-x: полоса внизу, палитра ModalBottomSheet (14 команд v1 + fuzzy по id/алиасам), pending-режим «тапни строку» (цель — фокус narrowing иначе тап), панель «Найти» переезжает вниз, журнал ui.mx.*, флоу 39a | S-038 FR-M, FR-T, FR-F | done (app 515/0; фикс ревью: Back сбрасывает pending; порядок шагов 39a) |
| T-210 | org-schedule/org-deadline: `MirrorPlanningRepository` (save-pipeline), VM `setPlanning`/`planningFailure`, DatePickerDialog + «Убрать дату», команды в реестре (итог 16), флоу 39b | S-038 FR-P2…P4 | done (app 525/0, +6 repo, +4 VM) |
| T-211 | Гейты M45 — JVM/lint, instrumented, Maestro 22/22, check-90, perf, деплой | S-038 AC-6…AC-8 | done (JVM 2017/0; Maestro 22/22, OUT `.maestro/out/20261116-001544`; check-90 10/10; perf.load 5 мс тёплый; connected закрыт после T-213/T-214; деплой 2e5d338; AC-8 ожидается) |
| T-212 | Фикс флоу 39a/39b — тапы по «Задача два» без ключевика (флоу 39 оставляет WAITING) | S-038 (гейт) | done (пойман на ревью primary до прогона) |
| T-213 | Фикс connected-падений гейта: fuzzy-фильтр «todo» в 3 M-x тестах (org-todo — 8-й, не компонуется в LazyColumn 360dp) + performClick в search-тесте | S-038 (гейт) | done (3 теста M-x зелёные; search-фикс не помог → T-214) |
| T-214 | Фикс `typing_sendsQuery` — хойст состояния поля (константный SearchUiState отбрасывал ввод на Compose BOM 2026.01) | S-038 (гейт) | done (SearchScreenTest 8/8 на эмуляторе; первый прогон по новому «быстрому контуру» AGENTS.md п.8 — один круг вместо трёх) |

> Запрос владельца (2026-11-15): «inplace поиск перенеси вниз экрана.
> Добавь внизу всегда доступную командную панель M-x. Добавь туда основные
> команды для работы с orgmode, например org-schedule. Сделай чтобы по этим
> командам работал fuzzy-search. Попробуем опыт использования emacs перенести
> таким образом». Решения владельца: 16 команд v1 (полный набор); цель
> строчных команд — фокус narrowing, иначе режим «тапни строку»; палитра —
> BottomSheet + fuzzy.

## Сопровождение процесса (2026-11-16, по итогам ревью флоу разработки)

| Задача | Название | Статус |
|---|---|---|
| T-215 | Per-flow reseed фикстур в `.maestro/run.sh` — изоляция флоу от мутаций предыдущих (корень классов T-207/T-212) | in-progress (executor; верификация — tester, полный сьют) |
| T-216 | Гигиена документов и процесса: архив STATE/BACKLOG (docs/history/), синхронизация docs/15 ↔ AGENTS.md, реестр [testing-flaky](testing-flaky.md), TEMPLATE-S, правило лимита AC-долга | in-progress (primary) |

## Правила ведения

- Новая задача → файл по [docs/tasks/TEMPLATE.md](tasks/TEMPLATE.md); для
  S-задач (≤ полдня, ≤3 файлов) — укороченная форма
  [docs/tasks/TEMPLATE-S.md](tasks/TEMPLATE-S.md). + строка в этом документе.
- Смена статуса → обновить здесь, в файле задачи и в STATE.md (в одном коммите).
- Задача без спецификации не планируется (SDD); исключение — тривиальные фиксы
  и сопровождение процесса (docs/15 п.1).
- Milestone закрыт (AC подтверждён владельцем) → раздел переносится в
  [docs/history/BACKLOG-archive.md](history/BACKLOG-archive.md).
- Долг подтверждения: не более **двух** milestone с «AC ожидается»
  одновременно (docs/15, правило 11 делегирования).
