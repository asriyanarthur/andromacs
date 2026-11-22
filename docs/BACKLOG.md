# BACKLOG

Формат: задача → спецификация → milestone → статус.
Статусы: `done`, `in-progress`, `todo`, `blocked`.
Детали задач: [docs/tasks/](tasks/).

> В этом файле живут только **активные и запланированные** задачи. Закрытые
> milestone (M0…M50) — в едином архиве:
> [docs/history/milestones/](history/milestones/README.md) (один milestone —
> один файл).
> Milestone закрывается подтверждением владельца (AC) → раздел переносится в
> архив, в [STATE.md](STATE.md) остаётся строка сводной таблицы (правило —
> docs/15 п.7a).

## Сопровождение процесса (2026-11-16, по итогам ревью флоу — продолжение)

| Задача | Название | Статус |
|---|---|---|
| T-217 | `.maestro/run.sh`: `--only` — точное совпадение номера/имени флоу (`30` не выбирает `30a`) | done (стаб-прогон: `--only 30,30a,39,39a,39b` → ровно 5 флоу без дублей; bash -n OK; ревью primary; Круги: 1) |
| T-225 | Гигиена документации A–G: реестр деплоев, R-ID правил, жизненный цикл OQ, диета CHANGELOG, снапшоты docs/00–14, STATE ≈1 экран, roadmap без статусов | done (2026-11-17; −891 строка нетто, 79 битых ссылок починено; Круги: 1; primary) |
| T-226 | Гигиена документации H–I: единый архив milestone (47 файлов), docs-lint | done (2026-11-17; перенос дословный, верификация 3636 строк; docs-lint 5/5 OK; Круги: 1; primary) |

> Решения владельца 2026-11-16: (2) git remote — пока без него; (3) OQ-018
> закрыт — каноническая база перф-замеров эмулятор; (4) дифференциация
> executor'ов применена (R-MODEL: `executor` flash S/M + `executor-pro`
> M/L/эскалации; с 2026-11-16 executor-pro = qwen4-max-preview, замена
> kimi-k2.7-code); (6) `--only` — точное совпадение
> (T-217). T-215/T-216 — done, см. архив. (7) В истории задач фиксировать
> модель исполнителя каждого круга; RAM-политика agent-файлов приведена к
> режиму наблюдения (тёплый контур, мониторинг free % в отчётах tester/deployer).
> Решение владельца 2026-11-17: (8) мелкие UI-правки (S, ≤3 файлов, без
> навигации/hoisted-состояния/диспетчера «Назад») — executor flash
> (R-MODEL ред. 2026-11-17).

## M51 — «хвост» Emacs-семантики (S-016, accepted 2026-11-22)

> Решение владельца 2026-11-22: «возьми по S-016», сложные части не делаем
> (export latex/pdf исключён, OQ-029 закрыт). Write-path — по
> [ADR-0023](adr/0023-engine-computes-app-writes.md) («движок считает —
> приложение пишет», рекомендация T-067). Порядок: read-only gaps →
> write-path (capture → refile → export, общий горячий файл `andromacs-bridge.el`
> — последовательно, R-PARALLEL) → полный гейт (write-path = чувствительные
> данные, T-097).

| Задача | Название | Статус |
|---|---|---|
| T-090 | Правило выбора движка: шаблоны + R-ENGINE в docs/15 | done (2026-11-22; primary; Круги: 1) |
| T-091 | EngineChoice (TC-4) + InstrumentedEmacsEngine (FR-12, `perf.emacs.call`/`error.emacs.*`) | done (2026-11-22; emacs 111/0, app 581/0; Круги: 1; executor-pro qwen4-max-preview) |
| T-092 | Outline-query паритет FR-8/FR-9 + selftest match/planning | done (2026-11-22; app 581/0, selftest 44/44; Круги: 1; executor-pro qwen4-max-preview) |
| T-093 | Протокол записи: ADR-0023 + amend S-016 §11 + OQ-045/046 | done (2026-11-22; primary; Круги: 1) |
| T-094 | Emacs-capture: `capture/render` + предпросмотр + save-pipeline | done (2026-11-22; emacs 119/0, editor 288/0, app 596/0, selftest 110/0, instr 6/0; Круги: 3; executor-pro qwen4-max-preview) |
| T-095 | Emacs-refile: `refile/plan` + RefileCommit (двухфайловый, rollback) | done (2026-11-22; emacs 130/0, editor 299/0, app 608/0, selftest 158/0, instr 7/0; Круги: 1; executor-pro qwen4-max-preview) |
| T-096 | Emacs-export: html/txt → `.exports/` temp → SAF | done (2026-11-22; emacs 143/0, io 247/0, app 629/0, selftest 190/0, instr 49/0; Круги: 1; executor-pro qwen4-max-preview) |
| T-097 | Гейт M51: полный прогон (обоснован write-path) + замеры + деплой + AC владельца | done (2026-11-22: check.sh JVM 1715/0+cargo 19/0, connected 166/0 (1 skip), Maestro 29/29 после T-233, check-90 11/11, selftest 190/0, перф в бюджетах; Круги: 1+4 итерации перезапуска; tester flash) |
| T-233 | Фикс Maestro-флоу гейта: детерминированный движок 87/88 + scrollUntilVisible 90/92 | done (2026-11-22; Круги: 4; executor flash — тумблер/full-match/фильтр/отдельные окна+скролл; цепочка 00,86,87,88 4/4) |

## Правила ведения

- Новая задача → файл по [docs/tasks/TEMPLATE.md](tasks/TEMPLATE.md); для
  S-задач (≤ полдня, ≤3 файлов) — укороченная форма
  [docs/tasks/TEMPLATE-S.md](tasks/TEMPLATE-S.md). + строка в этом документе.
- Смена статуса → обновить здесь, в файле задачи и в STATE.md (в одном коммите).
- Задача без спецификации не планируется (SDD); исключение — тривиальные фиксы
  и сопровождение процесса (docs/15 п.1).
- Milestone закрыт (AC подтверждён владельцем) → раздел переносится в
  [docs/history/milestones/](history/milestones/README.md) (файл M<N>).
- Долг подтверждения: не более **двух** milestone с «AC ожидается»
  одновременно (docs/15, R-DEBT).
