# BACKLOG

Формат: задача → спецификация → milestone → статус.
Статусы: `done`, `in-progress`, `todo`, `blocked`.
Детали задач: [docs/tasks/](tasks/).

> В этом файле живут только **активные и запланированные** задачи. Закрытые
> milestone — в едином архиве:
> [docs/history/milestones/](history/milestones/README.md) (один milestone —
> один файл).
> Milestone закрывается подтверждением владельца (AC) → раздел переносится в
> архив, в [STATE.md](STATE.md) остаётся строка сводной таблицы (правило —
> docs/15 п.7a).

> Решения владельца 2026-11-23 (S-043, пакет M56…M59): дефолты §15 приняты;
> функционал в приоритете над перфомансом (замедления — в docs/11 § «Долг
> производительности»); вопросы не задавать — primary решает сам;
> APK по готовности пакета. M56 закрыт 2026-12-01; M57…M59 — план S-043 §12.

## M60 — Dogfood-фиксы пакета (S-043 ред. 2026-11-24)

| Задача | Название | Статус |
|---|---|---|
| [T-262](tasks/T-262-find-position-every-match.md) | Поиск: каждый матч всегда на 10% от верха (outline/occur/editor, IME) | done (2026-11-24; 970/0, connected 147/0+115/0, Maestro 3/3, visual с IME; Круги: 3, executor flash alibaba) |
| [T-263](tasks/T-263-agenda-compact-rows.md) | Agenda: компактные строки (padding 2dp, lineHeight ×1.2) | done (2026-11-24; AgendaScreenTest 59/0, Maestro 4/4, visual XS/M light+dark: XS 43 строки/экран; Круги: 1, executor flash alibaba) |

## M58/M59 — Replace + Clocktable (S-044/S-045 accepted; старт после M57)

| Задача | Название | Статус |
|---|---|---|
| [T-256](tasks/T-256-buffer-query-replace.md) | S-044 FR-R1: query-replace буфера (literal/regexp, y/n/!/q, undo) | done (2026-11-24; editor 326/0, app 905/0, EditorScreenTest 42/0, флоу 103 PASS; Круги: 1, executor-pro) |
| [T-257](tasks/T-257-project-replace.md) | S-044 FR-R2: project-replace по зеркалу (dry-run, CAS, стоп) | done (2026-11-24; JVM 2078/0, connected 180/0+46/0, флоу 104 PASS ×2; Круги: 1, executor-pro) |
| [T-258](tasks/T-258-org-clocktable.md) | S-045: мост clock/table (версия 7) + буфер *Clocktable* | done (2026-11-24; emacs 157/0, app 961/0, selftest 241/0 ×2, ClocktableScreenTest 10/0, флоу 105 PASS; Круги: 1, executor-pro) |
| [T-260](tasks/T-260-fix-buffer-drawer-tests.md) | Тест-онли фикс BufferDrawerFlowTest после T-255 (иконка ✎) | done (2026-11-24; BufferDrawerFlowTest 14/0, OutlineScreenTest 70/0; Круги: 1, executor flash) |
| [T-259](tasks/T-259-final-gate-deploy.md) | Финальный гейт пакета: полный JVM/connected/Maestro + деплой + отчёт | done (2026-11-24; JVM 2125/0, connected 325/0, selftest 241/0, Maestro 39/39, check-90 PASS — после T-261) |
| [T-261](tasks/T-261-gate-test-fixes.md) | Тест-онли фиксы гейта: OccurVisualTest (T-254) + 19 флоу drawer-состояние (T-249) | done (2026-11-24; OccurVisualTest 10/0, Maestro 39/39; Круги: 1, executor-pro) |
| [T-265](tasks/T-265-replace-from-outline.md) | S-044 ред.: query-replace из outline — открывает редактор на текущей позиции + автодиалог | todo (dogfood 2026-12-01) |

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
> **Решение владельца 2026-11-25: субагенты отменены** — все шаги (код,
> проверки, деплой) выполняет модель основной сессии; файлы
> `.opencode/agents/*.md` удалены; (4), (7) и (8) выше в части
> executor/executor-pro/tester/deployer — исторические
> ([docs/15](15-agent-workflow.md) § «Роли и исполнение», R-MODEL).

## M62 — Emacs-курсор (S-047 accepted 2026-12-01, «принимаю» владельца)

| Задача | Название | Статус |
|---|---|---|
| [T-266](tasks/T-266-emacs-motion-core.md) | EmacsMotion: чистые функции перемещения point (:core:editor) | done (2026-12-01; EmacsMotionTest 26/0, :core:editor:test зелёный; Круги: 1, qwen4-max primary) |
| [T-267](tasks/T-267-movepoint-vm.md) | EditorViewModel.movePoint: document-координаты + окно | done (2026-12-01; MovePointTest 12/0, :app:testDebugUnitTest зелёный; Круги: 2, qwen4-max primary) |
| [T-268](tasks/T-268-emacs-key-input-paths.md) | Пути ввода: KeyBar-перехват + hardware; C-s/C-r/C-g; флоу 106 | done (2026-12-01; EmacsKeysTest 10/0, EditorScreenTest 52/0, Maestro 00,106 2/2; Круги: 1, qwen4-max primary) |
| [T-269](tasks/T-269-block-cursor-settings.md) | Курсор-блок + тумблер настройки | done (2026-12-02; 66/0 instrumented, visual light+dark; Круги: 1, qwen4-max primary) |
| [T-270](tasks/T-270-m62-gate-deploy.md) | Финальный гейт M62 + деплой | done (2026-12-02; JVM 2225/0, connected 66/0, Maestro 7/7, check-90 PASS; Круги: 1, qwen4-max primary) |
| [T-271](tasks/T-271-gate-fix-flow104-seed.md) | Тест-онли фикс гейта: флоу 104 против seed-набора M61 | done (2026-12-02; 00,104 2/2; Круги: 1, qwen4-max primary) |
| [T-272](tasks/T-272-ime-echo-race-fix.md) | Hardening: синхронное применение selection + guard IME-эха | done (2026-12-02; гипотеза эха не подтверждена, оставлено как hardening; Круги: 1, qwen4-max primary) |
| [T-273](tasks/T-273-visual-line-cn-cp.md) | C-n/C-p по экранным строкам + eol/empty-line фикс (OQ-S047-3) | done (2026-12-02; EditorScreenTest 58/0, Maestro 5/5; Круги: 2, qwen4-max primary) |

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
