# BACKLOG

Формат: задача → спецификация → milestone → статус.
Статусы: `in-progress`, `todo`, `blocked`. **Done-строки в таблицах запрещены**
(docs-lint, T-296): закрытая задача уходит в архив вместе с milestone.
Детали задач: [docs/tasks/](tasks/).

> В этом файле живут только **активные и запланированные** задачи. Закрытые
> milestone и процессные задачи — в едином архиве:
> [docs/history/milestones/](history/milestones/README.md) (один milestone —
> один файл; сводная таблица M0–M67 — там же).
> Milestone закрывается подтверждением владельца (AC) → раздел переносится в
> архив, в [STATE.md](STATE.md) остаётся строка сводной таблицы (правило —
> docs/15 п.7a).

## Активные задачи

| Задача | Спека | Milestone | Статус |
|---|---|---|---|
| [T-310](tasks/T-310-screen-keyboard-layer.md) — общий клавиатурный слой и `M-x` во всех режимах | [S-058](specs/S-058-emacs-keys-all-modes.md) | M79 | `in-progress` |
| [T-311](tasks/T-311-page-scroll-all-modes.md) — `C-v`/`M-v` во всех режимах | S-058 | M79 | `in-progress` |
| [T-312](tasks/T-312-isearch-all-modes.md) — isearch во всех режимах | S-058 | M79 | `in-progress` |
| [T-313](tasks/T-313-meta-s-occur.md) — `M-s o` = occur | S-058 | M79 | `in-progress` |
| [T-314](tasks/T-314-editor-mark-kill-ring.md) — kill-ring и mark в редакторе | [S-059](specs/S-059-mark-copy-yank.md) | M80 | `in-progress` |
| [T-315](tasks/T-315-list-selection.md) — выделение строк в списках (ч.1 — повестка; ч.2 влита в P-006) | S-059 | M80 | `in-progress` |
| [T-316](tasks/T-316-version-point-mark.md) — point/mark в просмотре версии | S-059 | M80 | `in-progress` |
| [T-317](tasks/T-317-editor-status-line.md) — единая строка статуса редактора, верхняя панель убрана | S-059 §7, S-017 FR-7 | M80 | `in-progress` |
| [T-321](tasks/T-321-agenda-mw-clears-mark.md) — `M-w` повестки снимает mark (OQ-054) | S-059 FR-4 | M80 | `in-progress` |
| [T-322](tasks/T-322-shared-kill-ring.md) — общий kill-ring на приложение (OQ-053) | S-059 FR-4/FR-6, NFR-2 | M80 | `in-progress` |
| [T-323](tasks/T-323-crash-log-handler.md) — краш-лог: стек + хвост журнала в файл (dogfood-дефект без следов) | S-013 FR-5 | M80 | `in-progress` |
| [T-324](tasks/T-324-yank-interprogram-paste.md) — `C-y` импортирует системный буфер (Emacs interprogram-paste, dogfood круг 2) | S-059 FR-5 (amend) | M80 | `in-progress` |

Дальше — большой пакет [P-006](proposals/P-006-everything-is-a-buffer.md)
«Everything is a buffer» (решение владельца 2026-12-07, OQ-048/055): фазы
A/B/C → спеки S-060…S-062 + task-файлы после закрытия M79/M80 (R-DEBT).

Решения без кода, ждут спеки (2026-12-06):
[ADR-0024](adr/0024-emacs-mandatory-and-always-on.md) — Emacs обязателен и
всегда включён: убрать выбор движка ([OQ-049…OQ-052](OPEN-QUESTIONS.md)).
M75 (T-303) закрыт 2026-12-05 («принимаю»);
M73 (S-054) и M74 (T-302) — [архив](history/milestones/README.md).

## Закрытые пакеты (указатели, без деталей)

- **S-049** (M-x 30/29/16/10/10), M66–M69 — закрыт 2026-12-03 («принимаю»).
- **S-054** (не наследуемые теги в org-запросах), M73 — закрыт 2026-12-05
  («принимаю»; ревью — [отчёт](reviews/S-054-review-tags-exclusion.md)).
- **M76** (повестка «Даты» как org-agenda, просрочка по планированию, курсор через сетку; T-304, T-305, T-307) — закрыт 2026-12-06 («подтверждаю»).
- **M75** (повестка: дата из тела задачи, T-303) — закрыт 2026-12-05 («принимаю»).
- **M74** (IME повестки и файловый drawer, T-302) — закрыт 2026-12-05 («принимаю»).
- **S-053** (редактируемая повестка), M70 — закрыт 2026-12-04 («принимаю»).
- **S-053 FR-11** (`RET`), M71 — закрыт 2026-12-04 («подтверждаю»).
- **S-053 FR-7** (журнал `source`), M72 — закрыт 2026-12-04.
- Сопровождение процесса T-215…T-295 — [архив](history/milestones/README.md);
  исторические решения владельца — [process-notes.md](history/process-notes.md).

## Правила ведения

- Новая задача → файл по [docs/tasks/TEMPLATE.md](tasks/TEMPLATE.md); для
  S-задач (≤ полдня, ≤3 файлов) — укороченная форма
  [docs/tasks/TEMPLATE-S.md](tasks/TEMPLATE-S.md). + строка в этом документе.
- Смена статуса → обновить здесь, в файле задачи и в STATE.md (в одном коммите).
- Задача без спецификации не планируется (SDD); исключение — тривиальные фиксы
  и сопровождение процесса (docs/15 п.1).
- Milestone закрыт (AC подтверждён владельцем) → раздел переносится в
  [docs/history/milestones/](history/milestones/README.md) (файл M<N>);
  done-строки из BACKLOG убираются (docs-lint).
- Деплой владельцу — с dogfood-чек-листом (R-DEPLOY, раздел «Dogfood» в
  task-файле); подтверждение AC — по пунктам чек-листа.
- Долг подтверждения: не более **двух** milestone с «AC ожидается»
  одновременно (docs/15, R-DEBT).