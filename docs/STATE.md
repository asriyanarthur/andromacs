# STATE — текущее состояние проекта

> Обновлять после каждой задачи ([docs/15-agent-workflow.md](15-agent-workflow.md) п.7).
> Этот файл — только **текущее** состояние (≤80 строк, проверяет docs-lint):
> статусные строки и ссылки, без пересказа фактов (п.7б). Milestone M0–M67 —
> [единый архив](history/milestones/README.md) (сводная таблица + один файл на
> milestone); активные задачи — [docs/BACKLOG.md](BACKLOG.md); деплои —
> [реестр](history/deployments.md); environmental-падения —
> [docs/testing-flaky.md](testing-flaky.md).
> Дата последнего обновления: 2026-12-07 (T-322, T-321, T-320, T-319,
> T-318, T-313, T-312, T-316, T-311, T-317, T-314, T-315 ч.1, T-310;
> ADR-0024, P-006, P-005).

## Сейчас

- **M79/M80 (2026-12-07): пакет клавиатурного слоя S-058/S-059 реализован,
  ждёт dogfood и закрытия:** **T-311** — страницы `C-v`/`M-v`; **T-312** —
  isearch; **T-313** — `M-s o`; **T-316** — клавиатура версии; **T-321** —
  `M-w` повестки снимает mark; **T-322** — общий kill-ring; **T-323** —
  краш-лог в файл; **T-324** — `C-y` импортирует системный буфер
  (interprogram-paste, dogfood круг 2). Ревью —
  [отчёт](reviews/M79-M80-keys-isearch-review.md); возобновление — [HANDOFF](HANDOFF.md).
- **Следующий большой пакет — [P-006](proposals/P-006-everything-is-a-buffer.md)
  «Everything is a buffer»** (решение владельца 2026-12-07, OQ-048/055):
  слой ввода P-005 → символьный point на списках → keymap повестки; спеки
  S-060…S-062 и код — после закрытия M79/M80 (R-DEBT). T-315 ч.2 влита
  (row-модель superseded, stash — справочник).
- **Решения без кода:** [ADR-0024](adr/0024-emacs-mandatory-and-always-on.md)
  — Emacs обязателен (спека/task-файлы не написаны; OQ-049…OQ-052 —
  [реестр](OPEN-QUESTIONS.md)). Решено 2026-12-07: OQ-048/OQ-055 — единый
  слой ввода делаем (P-006); OQ-053/OQ-054 — реализованы (T-321/T-322).
- **Процесс (T-296, T-318…T-320):** быстрый режим убран (T-320) — тесты
  задачи обязательны, полный гейт — на пакет и по запросу; R-REVIEW-IND;
  субагенты разрешены; маршрутизация — R-DELEG/R-ESC/R-VARIANT/R-CTX/
  R-PRE-REV/R-ARCH (модели — `.opencode/`). Долг: M79, M80 (+ ревью T-317) — R-DEBT.
- **Тестовая база:** unit `:app` 1276/0; `KeysReviewReproTest` 18/18
  (+1 `@Ignore`, OQ-055); затронутые классы зелёные (Agenda 89/89, Version
  11/11, Editor 83/83, `SharedKillRingFlowTest` 1/1); Maestro не гонялся.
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