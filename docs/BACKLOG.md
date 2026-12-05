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
| [T-304](tasks/T-304-agenda-week-emacs-output.md) — повестка «Даты»: недельный вывод как в org-agenda | [S-055](specs/S-055-agenda-week-emacs-output.md) | M76 | `in-progress` (AC-8 — dogfood) |
| [T-305](tasks/T-305-overdue-scheduled-only.md) — «Просрочено» только для SCHEDULED/DEADLINE | [S-031](specs/S-031-emacs-like-agenda.md) FR-A6 | M76 | `in-progress` (AC-6 — dogfood) |
| [T-306](tasks/T-306-monospace-everywhere.md) — моноширинный шрифт во всём интерфейсе | [S-056](specs/S-056-monospace-everywhere.md) | M77 | `in-progress` (AC-7 — dogfood) |
| [T-307](tasks/T-307-agenda-cursor-scroll-grid.md) — курсор повестки не уезжает за экран при проходе сетки | S-053 FR-9 | M76 | `in-progress` (AC-5 — dogfood) |
| [T-308](tasks/T-308-agenda-recenter-c-l.md) — `C-l` в повестке: центр/верх/низ без движения курсора | [S-057](specs/S-057-recenter-c-l.md) | M78 | `in-progress` (AC-6 — dogfood) |
| [T-309](tasks/T-309-editor-recenter-c-l.md) — `C-l` в редакторе: recenter-top-bottom | [S-057](specs/S-057-recenter-c-l.md) | M78 | `in-progress` (AC-5 — dogfood) |

Дальше — по новому запросу: новая спека → task-файлы → реализация.
M75 (T-303) закрыт 2026-12-05 («принимаю»);
M73 (S-054) и M74 (T-302) — [архив](history/milestones/README.md).

## Закрытые пакеты (указатели, без деталей)

- **S-049** (M-x 30/29/16/10/10), M66–M69 — закрыт 2026-12-03 («принимаю»).
- **S-054** (не наследуемые теги в org-запросах), M73 — закрыт 2026-12-05
  («принимаю»; ревью — [отчёт](reviews/S-054-review-tags-exclusion.md)).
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