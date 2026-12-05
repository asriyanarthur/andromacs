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

- **T-305 / M76 (2026-12-05):** «Просрочено» — только `SCHEDULED`/`DEADLINE`;
  дата из тела задачи больше не всплывает на сегодняшней строке
  ([S-031](specs/S-031-emacs-like-agenda.md) FR-A6,
  [T-305](tasks/T-305-overdue-scheduled-only.md)). AC ждёт dogfood.
- **T-304 / M76 (2026-12-05):** «Даты» — недельный вывод org-agenda
  (7 дней, сетка часов и `now` у сегодня, лидеры в колонке времени) —
  [T-304](tasks/T-304-agenda-week-emacs-output.md),
  [S-055](specs/S-055-agenda-week-emacs-output.md). AC ждёт dogfood.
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
- **M72/M71/M70, S-049, справка T-295** закрыты ранее — [архив](history/milestones/README.md).
- **Процесс (T-296, 2026-12-04):** быстрый режим — DEFAULT; независимое ревью
  R-REVIEW-IND; еженедельный регресс-гейт по расписанию; запрет субагентов снят.
- **Тестовая база:** M76 unit `:core:parser` 443/0, `:app` 1122/0;
  `AgendaScreenTest` 83/83, agenda cursor/focus 20/20; Maestro 00/70/75/80/85/109
  6/6; M75 — 436/0 и 1096/0 (архив).
- **Последний деплой:** [реестр](history/deployments.md).

## Milestones (последние 5; ранние — в архиве)

Детали каждого milestone — в [едином архиве](history/milestones/README.md)
(сводная таблица M0–M67 + один milestone — один файл).

| Milestone | Суть | Спека/ADR | Статус |
|---|---|---|---|
| M72 | Повестка: честный `source` в журнале клавиш, стабильный R-INSTR | S-053 FR-7 | закрыт 2026-12-04 (T-294) — [архив](history/milestones/M72.md) |
| M73 | Не наследуемые теги в поиске (`org-tags-exclude-from-inheritance`) | S-054 | закрыт 2026-12-05 («принимаю»; ревью 0 blocker/major) — [архив](history/milestones/M73.md) |
| M74 | IME повестки не перекрывает файловый drawer | T-302 (ревью M73 D-3) | закрыт 2026-12-05 («принимаю») — [архив](history/milestones/M74.md) |
| M75 | Повестка: задача с датой только в теле попадает в агенду | S-031 FR-A5 (T-303) | закрыт 2026-12-05 («принимаю») — [архив](history/milestones/M75.md) |
| M76 | Повестка «Даты»: недельный вывод как в org-agenda | S-055 (T-304) | AC ожидает dogfood — [T-304](tasks/T-304-agenda-week-emacs-output.md) |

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