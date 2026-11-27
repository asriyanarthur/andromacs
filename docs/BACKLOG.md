# BACKLOG

Формат: задача → спецификация → milestone → статус.
Статусы: `done`, `in-progress`, `todo`, `blocked`.
Детали задач: [docs/tasks/](tasks/).

> В этом файле живут только **активные и запланированные** задачи. Закрытые
> milestone (M0…M54) — в едином архиве:
> [docs/history/milestones/](history/milestones/README.md) (один milestone —
> один файл).
> Milestone закрывается подтверждением владельца (AC) → раздел переносится в
> архив, в [STATE.md](STATE.md) остаётся строка сводной таблицы (правило —
> docs/15 п.7a).

## M56 — Agenda UX + иконка (S-043 accepted 2026-11-23; старт после M55)

| Задача | Название | Статус |
|---|---|---|
| [T-249](tasks/T-249-agenda-ux-batch.md) | FR-7/13/14: жесты agenda (тап—открыть, долгий—меню), нижняя панель ‹ › + 3 режима вида, теги-чипы | done (2026-11-24; app 840/0, AgendaScreenTest 59/0, Maestro 5/5; 30 флоу ☰→свайп — полный сьют на финальном гейте; Круги: 1, executor-pro) |
| [T-250](tasks/T-250-app-icon-android-emacs.md) | FR-6: иконка — андроид #3DDC84 на emacs-фиолетовом #7F5AB6 | done (2026-11-24; vector, скриншоты launcher/app-drawer; Круги: 1, executor flash) |

> Решения владельца 2026-11-23 (S-043): дефолты §15 приняты; функционал
> в приоритете над перфомансом (замедления — в docs/11 § «Долг
> производительности»); вопросы не задавать — primary решает сам;
> APK по готовности пакета. M57…M59 — план S-043 §12 (задачи при старте).

## M61 — Folding-персистентность между сессиями (S-046 accepted 2026-11-27; решение OQ-006 «как в Emacs»)

| Задача | Название | Статус |
|---|---|---|
| [T-264](tasks/T-264-folding-persistence-el.md) | S-046 FR-1..9: folding живёт между сессиями в `filesDir/andromacs-folding.el` (ограниченный elisp-подмножество, дебаунс ~1 с single-flight, flush ON_STOP, GC по live-путям зеркала, base в `load()` после STARTUP, пустая запись = «всё развёрнуто», битый файл → пустая карта) | done (2026-11-27; JVM :app 987/0 + :core:parser 409/0; instrumented FoldingPersistenceInstrumentedTest 5/0 (реальный IO) + OutlineScreenTest 72/0; **Maestro AC-6 00/30/35/40/80/fold_persist 6/6 — live-гейт на эмуляторе выполнен**, `.el` переживает kill+reopen и побеждает STARTUP; docs-lint SUCCESS; Круги: 3, основная сессия + read-only субагент) |

> Решение владельца 2026-11-27: хранилище v1 — `filesDir/andromacs-folding.el` (app-private; `~/.andromacs-state.el` отклонён — Android `user.home` ненадёжен, пересмотр по запросу).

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

## M57 — Editor/outline UX + M-x (S-043; старт после M56)

| Задача | Название | Статус |
|---|---|---|
| [T-251](tasks/T-251-font-size-setting.md) | FR-1: настройка шрифта XS/S/M/L (0.8/0.9/1.0/1.2), всё UI | done (2026-11-24; app 861/0, SettingsScreenTest 10/0, visual 16/16; Круги: 1, executor-pro) |
| [T-252](tasks/T-252-landscape-modal-drawer.md) | FR-2: landscape — drawer всегда modal | done (2026-11-24; DrawerHostTest 3/0, DrawerOrientationTest 4/0; Круги: 1, executor flash) |
| [T-253](tasks/T-253-widen-focus-anchor.md) | FR-8: widen сохраняет якорь фокуса задачи | done (2026-11-24; OutlineViewModelTest 85/0, OutlineScreenTest+FileDrawerTest 73/0; Круги: 1, executor flash) |
| [T-254](tasks/T-254-search-overhaul.md) | FR-5: поиск M-x/10%/Back/regexp/editor-find | done (2026-11-24; parser 389/0, app 870/0, instrumented 130/0, Maestro 5/5 + флоу 102; Круги: 1, executor-pro) |
| [T-255](tasks/T-255-mx-full-topbar-date.md) | FR-9/10/12: полный M-x, чистка панели outline, org-time-stamp | done (2026-11-24; app 884/0, instrumented 107/0, Maestro 14/14; Круги: 1, executor-pro) |

## M55 — Быстрая agenda (S-042 accepted 2026-11-23, «apply»; дефолты §16)

| Задача | Название | Статус |
|---|---|---|
| [T-245](tasks/T-245-bridge-agenda-index.md) | FR-1: `agenda/build` моста из in-memory индекса (пустой query) + selftest-паритет/mtime/бюджет; версия моста 6 | done (2026-11-23; selftest 204/0 ×2, тёплый 66.9/66.6 мс ≤100 (аманд FR-1.5); Круги: 3, executor-pro) |
| [T-246](tasks/T-246-native-default-agenda.md) | FR-2: нативный дефолтный вид agenda всегда + метка «нативная»; JVM/instrumented/флоу | done (2026-11-23; app 816/0, emacs 143/0, AgendaScreenTest 55/0, Maestro 5/5; Круги: 1, executor-pro) |
| [T-247](tasks/T-247-refresh-coalescing.md) | FR-3: коалесинг стартовых refresh (1 query, trailing не теряется, outcome отмены); хвост T-221 | done (2026-11-23; app 821/0, logging 27/0, AgendaScreenTest 55/0, Maestro 3/3; старт 3→1+trailing, 0 failure; Круги: 2, executor-pro) |
| [T-248](tasks/T-248-m55-gate-deploy.md) | Гейт M55: точечные проверки + деплой + dogfood владельца | done (2026-11-23; гейт зелёный: 821/143/27/377/253/0, 55/0, selftest 204/0, Maestro 5/5; dogfood — финальный отчёт) |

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
