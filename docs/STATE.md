# STATE — текущее состояние проекта

> Обновлять после каждой задачи ([docs/15-agent-workflow.md](15-agent-workflow.md) п.7).
> Этот файл — только **текущее** состояние (≤80 строк, проверяет docs-lint):
> статусные строки и ссылки, без пересказа фактов (п.7б). Milestone M0–M67 —
> [единый архив](history/milestones/README.md) (сводная таблица + один файл на
> milestone); активные задачи — [docs/BACKLOG.md](BACKLOG.md); деплои —
> [реестр](history/deployments.md); environmental-падения —
> [docs/testing-flaky.md](testing-flaky.md).
> Дата последнего обновления: 2026-12-07 (T-313, T-312, T-316, T-311, T-317, T-314, T-315 ч.1, T-310;
> ADR-0024, P-005).

## Сейчас

- **M80: T-317** — единая строка статуса редактора (mode line: флаги/файл/
  `(Org)`/процент/«Сужено»/mark + иконки undo/redo/save), верхняя панель
  удалена; «Назад» и ☰ убраны (панель — M-x `list-buffers`).
  [T-317](tasks/T-317-editor-status-line.md)
- **M79/M80 (2026-12-06):** спеки S-058/S-059 приняты. **M80: T-314**
  (kill-ring + mark/region в редакторе), **T-315 ч.1** (`ListCursor`/`ListKey`
  + region в повестке); **M79: T-310** — общий клавиатурный слой + `Alt+x` на
  семи поверхностях, режимы `SEARCH`/`VERSION`; **T-311** — страницы
  `C-v`/`M-v` (окно едет, курсор виден); **T-312** — isearch на всех
  поверхностях; **T-313** — `M-s o`; **M80: T-316** — Emacs-клавиатура
  просмотра версии. Следующие — остаток T-315 (M80). Точка возобновления — [HANDOFF](HANDOFF.md).
- **Решение без кода (2026-12-06):** Emacs обязателен и всегда включён —
  [ADR-0024](adr/0024-emacs-mandatory-and-always-on.md) заменил ADR-0005;
  выбор «использовать движок или нет» убирается реализацией (спека не
  написана; дефолты OQ-049…OQ-052 подтверждены владельцем —
  [реестр](OPEN-QUESTIONS.md)). Единый слой ввода — предложение
  [P-005](proposals/P-005-unified-input-layer.md) с результатами изысканий;
  решение отложено ([OQ-048](OPEN-QUESTIONS.md)), до решения код не меняется.
- **M75/M74/M73** закрыты 2026-12-05; **M72/M71/M70, S-049, T-295** — ранее —
  [архив](history/milestones/README.md).
- **Процесс (T-296, 2026-12-04):** быстрый режим — DEFAULT; R-REVIEW-IND; регресс-гейт; субагенты разрешены.
- **Тестовая база:** unit `:core:parser` 446/0, `:app` 1146/0;
  `AgendaScreenTest` 85/85, cursor/focus 15/15, `EditorScreenTest` 69/69;
  Maestro 6/6.
- **Последний деплой:** [реестр](history/deployments.md).

## Milestones (последние 5; ранние — в архиве)

Детали каждого milestone — в [едином архиве](history/milestones/README.md)
(сводная таблица M0–M67 + один milestone — один файл).

| Milestone | Суть | Спека/ADR | Статус |
|---|---|---|---|
| M74 | IME повестки не перекрывает файловый drawer | T-302 (ревью M73 D-3) | закрыт 2026-12-05 («принимаю») — [архив](history/milestones/M74.md) |
| M75 | Повестка: задача с датой только в теле попадает в агенду | S-031 FR-A5 (T-303) | закрыт 2026-12-05 («принимаю») — [архив](history/milestones/M75.md) |
| M76 | Повестка «Даты» как в org-agenda + просрочка только scheduled/deadline + курсор через сетку | S-055 (T-304), S-031 FR-A6 (T-305), S-053 FR-9 (T-307) | закрыт 2026-12-06 («подтверждаю»; ревью 0 blocker/0 major) — [архив](history/milestones/M76.md) |
| M77 | Моноширинный шрифт во всём интерфейсе | S-056 (T-306) | закрыт 2026-12-06 («подтверждаю»; ревью 0 blocker/1 major — исправлен) — [архив](history/milestones/M77.md) |
| M78 | `C-l` (recenter-top-bottom) в повестке и редакторе | S-057 (T-308, T-309) | закрыт 2026-12-06 («подтверждаю»; ревью 0/0/0) — [архив](history/milestones/M78.md) |

## Инфраструктура и процесс (текущее)

- **Роли и правила:** docs/15 § «Роли и исполнение» — primary исполнитель по
  умолчанию; субагенты разрешены (2026-12-04), независимое ревью R-REVIEW-IND;
  машинное (пути, RAM, ntfy) — `~/.config/opencode/AGENTS.md` (не коммитится).
- **Гейты и проверки:** docs/15 § «Инфраструктура проверок». Хуки: pre-commit
  (docs-lint) + commit-msg (fixture-guard) + pre-push (`check.sh`) — активны
  (T-296); remote — GitHub по SSH (2026-12-06).
- **Окружение:** `scripts/env.sh` — автодетект JDK/SDK/adb; visual sanity —
  `scripts/visual-sanity.sh` (артефакты light/dark + hierarchy).
- **Перф-базы:** канон — эмулятор (OQ-018 закрыт); цифры —
  [docs/11-performance.md](11-performance.md) § «Гейт-базы»; разброс —
  [testing-flaky.md](testing-flaky.md) п.11. Эталонный замер владельца
  (`home.org`, outline.load 38 мс) — docs/11 § «Замер на реальном устройстве».

## Открытые хвосты (честно)

- **GPLv3:** юридический разбор Emacs-дистрибутива — до публичного релиза (поправка ADR-0018).
- **Release-сборка не подписана** — выпускается только debug.
- **Бэкап/CI:** remote GitHub есть (SSH, 2026-12-06); CI не настроен.
- Полный список: [docs/OPEN-QUESTIONS.md](OPEN-QUESTIONS.md).

## Текущие решения, которые можно отменить позже (temporary)

- `targetSdk/compileSdk = 36`, `minSdk = 26` — см. ADR-0008.
- Фикстуры дублируются: канон в `test-fixtures/org/`, JVM-тесты читают их через `andromacs.fixtures.dir` (без копий) — пересмотреть при появлении instrumented-тестов.
- DI вручную; Dagger/Hilt — только с ADR, когда возникнет боль (OQ-009).
- E2E-флоу независимы по фикстурам: `run.sh` делает reseed seed-папки перед каждым флоу (T-215); `large-edit.org` — исключение (check-90 после сьюта).