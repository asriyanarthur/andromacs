# STATE — текущее состояние проекта

> Обновлять после каждой задачи ([docs/15-agent-workflow.md](15-agent-workflow.md) п.7).
> Этот файл — только **текущее** состояние (≤80 строк, проверяет docs-lint):
> статусные строки и ссылки, без пересказа фактов (п.7б). Milestone M0–M67 —
> [единый архив](history/milestones/README.md) (сводная таблица + один файл на
> milestone); активные задачи — [docs/BACKLOG.md](BACKLOG.md); деплои —
> [реестр](history/deployments.md); environmental-падения —
> [docs/testing-flaky.md](testing-flaky.md).
> Дата последнего обновления: 2026-12-05 (M75 закрыт — «принимаю»).

## Сейчас

- **T-303 (2026-12-05):** задача с датой только в теле (`<2026-12-14 Mon 19:00>`)
  попадает в повестку — «принимаю», M75 — [T-303](tasks/T-303-agenda-body-date.md),
  [реестр](history/deployments.md).
- **M74 закрыт 2026-12-05** («принимаю»): IME повестки не перекрывает
  файловый drawer — `fileDrawerOpen` в подавлении ввода; тест-обход T-301
  снят — [T-302](tasks/T-302-drawer-ime-fix.md), [архив](history/milestones/M74.md).
- **M73 закрыт 2026-12-05** («принимаю»): настройка
  `org-tags-exclude-from-inheritance` (список не наследуемых тегов в
  org-запросах); ревью R-REVIEW-IND — 0 blocker/major —
  [отчёт](reviews/S-054-review-tags-exclusion.md), [архив](history/milestones/M73.md).
  Исполнитель — deepseek 4.1 flash (selectel).
- **M72 (S-053 FR-7) закрыт 2026-12-04** (проверка T-293): журнал пишет
  `source=ime`, флейк R-INSTR устранён — [T-294](tasks/T-294-agenda-key-journal-source.md).
- **Справка по org-запросу** (T-295): разделы «Файл и категория», «Приоритет и уровень», «Текст заголовка».
- **M71 (S-053 FR-11) закрыт 2026-12-04** («подтверждаю»): `RET`/Enter
  открывает заметку строки под курсором — как короткий тап (T-293).
- **M70 (S-053) закрыт 2026-12-04** («принимаю»): повестка с курсором и клавиатурой — [архив](history/milestones/M70.md).
- **Пакет S-049 закрыт 2026-12-03** («принимаю»): M-x 30/29/16/10/10 — [архив](history/milestones/README.md).
- **Ревью 2026-12-03:** [T-287](tasks/T-287-day-review-fixes.md) — agenda/clocktable.
- **Процесс (T-296, 2026-12-04):** быстрый режим — DEFAULT; независимое ревью
  R-REVIEW-IND; еженедельный регресс-гейт по расписанию; запрет субагентов снят.
- **Тестовая база:** M75 unit `:core:parser` 436/0, `:app` 1096/0,
  `:core:emacs` 161/0; M73 unit 1094/0, bridge 262/0, Maestro 109 2/2;
  M74: `AgendaScreenTest` 78/78, Maestro 00/109 2/2 без обхода;
  M72: connected 407/407, agenda 96/96.
- **Последний деплой:** [реестр](history/deployments.md).

## Milestones (последние 5; ранние — в архиве)

Детали каждого milestone — в [едином архиве](history/milestones/README.md)
(сводная таблица M0–M67 + один milestone — один файл).

| Milestone | Суть | Спека/ADR | Статус |
|---|---|---|---|
| M71 | Повестка: `RET`/Enter открывает строку как тап | S-053 FR-11 | закрыт 2026-12-04 («подтверждаю», T-293) — [архив](history/milestones/M71.md) |
| M72 | Повестка: честный `source` в журнале клавиш, стабильный R-INSTR | S-053 FR-7 | закрыт 2026-12-04 (T-294) — [архив](history/milestones/M72.md) |
| M73 | Не наследуемые теги в поиске (`org-tags-exclude-from-inheritance`) | S-054 | закрыт 2026-12-05 («принимаю»; ревью 0 blocker/major) — [архив](history/milestones/M73.md) |
| M74 | IME повестки не перекрывает файловый drawer | T-302 (ревью M73 D-3) | закрыт 2026-12-05 («принимаю») — [архив](history/milestones/M74.md) |
| M75 | Повестка: задача с датой только в теле попадает в агенду | S-031 FR-A5 (T-303) | закрыт 2026-12-05 («принимаю») — [архив](history/milestones/M75.md) |

## Инфраструктура и процесс (текущее)

- **Роли и правила:** docs/15 § «Роли и исполнение» — primary исполнитель по
  умолчанию; субагенты разрешены (2026-12-04), независимое ревью R-REVIEW-IND;
  машинное (пути, RAM, ntfy) — `~/.config/opencode/AGENTS.md` (не коммитится).
- **Гейты и проверки:** docs/15 § «Инфраструктура проверок». Хуки: pre-commit
  (docs-lint) + commit-msg (fixture-guard) — активны (T-296); pre-push **спит**
  (git remote нет; бэкап-remote владелец сделает позже).
- **Окружение:** `scripts/env.sh` — автодетект JDK/SDK/adb; visual sanity —
  `scripts/visual-sanity.sh` (артефакты light/dark + hierarchy).
- **Перф-базы:** канон — эмулятор (OQ-018 закрыт); цифры —
  [docs/11-performance.md](11-performance.md) § «Гейт-базы»; разброс —
  [testing-flaky.md](testing-flaky.md) п.11. Эталонный замер владельца
  (`home.org`, outline.load 38 мс) — docs/11 § «Замер на реальном устройстве».

## Открытые хвосты (честно)

- **GPLv3:** юридический разбор Emacs-дистрибутива — до публичного релиза (поправка ADR-0018).
- **Release-сборка не подписана** — выпускается только debug.
- **Бэкап/CI:** git remote появится позже (решение владельца 2026-12-04, п.2 ревью).
- Полный список: [docs/OPEN-QUESTIONS.md](OPEN-QUESTIONS.md).

## Текущие решения, которые можно отменить позже (temporary)

- `targetSdk/compileSdk = 36`, `minSdk = 26` — см. ADR-0008.
- Фикстуры дублируются: канон в `test-fixtures/org/`, JVM-тесты читают их через `andromacs.fixtures.dir` (без копий) — пересмотреть при появлении instrumented-тестов.
- DI вручную; Dagger/Hilt — только с ADR, когда возникнет боль (OQ-009).
- E2E-флоу независимы по фикстурам: `run.sh` делает reseed seed-папки перед каждым флоу (T-215); `large-edit.org` — исключение (check-90 после сьюта).