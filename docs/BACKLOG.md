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
| [T-314](tasks/T-314-editor-mark-kill-ring.md) — kill-ring и mark в редакторе | [S-059](specs/S-059-mark-copy-yank.md) | M80 | `in-progress` |
| [T-315](tasks/T-315-list-selection.md) — выделение строк в списках (ч.1 — повестка; ч.2 влита в P-006) | S-059 | M80 | `in-progress` |
| [T-316](tasks/T-316-version-point-mark.md) — point/mark в просмотре версии | S-059 | M80 | `in-progress` |
| [T-317](tasks/T-317-editor-status-line.md) — единая строка статуса редактора, верхняя панель убрана | S-059 §7, S-017 FR-7 | M80 | `in-progress` |
| [T-321](tasks/T-321-agenda-mw-clears-mark.md) — `M-w` повестки снимает mark (OQ-054) | S-059 FR-4 | M80 | `in-progress` |
| [T-322](tasks/T-322-shared-kill-ring.md) — общий kill-ring на приложение (OQ-053) | S-059 FR-4/FR-6, NFR-2 | M80 | `in-progress` |
| [T-323](tasks/T-323-crash-log-handler.md) — краш-лог: стек + хвост журнала в файл (dogfood-дефект без следов) | S-013 FR-5 | M80 | `in-progress` |
| [T-324](tasks/T-324-yank-interprogram-paste.md) — `C-y` импортирует системный буфер (Emacs interprogram-paste, dogfood круг 2) | S-059 FR-5 (amend) | M80 | `in-progress` |
| [T-326](tasks/T-326-core-keys-module.md) — ядро ввода `:core:keys`: KeyInput, модификаторы, раскладки, Keymap | S-060 FR-2…FR-5 | M81 | `in-progress` |
| [T-327](tasks/T-327-keyhost-view.md) — KeyHostView (Android) + тест-хук инъекции | S-060 FR-1/FR-11 | M81 | `in-progress` |
| [T-328](tasks/T-328-agenda-keyhost-migration.md) — повестка на KeyHostView (атомарно) | S-060 FR-8/FR-10 | M81 | `in-progress` |
| [T-329](tasks/T-329-readonly-surfaces-migration.md) — пять read-only поверхностей на KeyHostView | S-060 FR-8 | M81 | `in-progress` |
| [T-330](tasks/T-330-editor-keymap-adapter.md) — редактор: адаптер в общий Keymap (этап 1) | S-060 FR-7 | M81 | `in-progress` |
| [T-331](tasks/T-331-m81-gate.md) — гейт M81: регресс, перф, деплой, dogfood | S-060 AC-5/AC-6 | M81 | `in-progress` |
| [T-333](tasks/T-333-clocktable-isearch-reveal.md) — clocktable: reveal вхождения isearch + IME-паддинг (dogfood T-331 п.3) | S-052 FR-4, S-058 FR-5 | M81 | `in-progress` |
| [T-334](tasks/T-334-editor-motion-windowed.md) — редактор: C-n/C-p в окне/сужении — мёртвые нажатия, подсветка (dogfood T-331 п.4) | S-047 FR-3, S-029 | M81 | `in-progress` |

- **M80 (2026-12-07):** все задачи пакета реализованы, AC ожидает; есть
  **дефект dogfood у владельца — описание не записано** (решение «чинить
  позже» по слову владельца); при старте фикса — запросить описание и
  создать fix-задачу. Полный регресс-гейт пакета M79/M80 — вместе с
  закрытием M80.

- **M81 = P-006 фаза A** (принят 2026-12-07, «приступай к следующим
  шагам»; OQ-048/055): спека [S-060](specs/S-060-unified-input-layer.md);
  **спайк T-325 закрыт** — вердикты в
  [task-файле](tasks/T-325-keyhost-spike.md): хорды ЙЦУКЕН подтверждены
  (коммит в окне DOWN→UP), латиница — key-события с metaState, TYPE_NULL
  не нужен, Back не потребляется (OQ-S060-1/2/3 закрыты). **T-326/T-327
  (ядро + View), T-328 (повестка) и T-329 (пять read-only поверхностей,
  старый хост удалён) реализованы** — клавиши работают с входа без тапа
  (OQ-055 закрыт, d10-репро зелёный). **T-330 и гейт T-331 круг 2
  реализованы** (деплой — [реестр](history/deployments.md)). **Dogfood
  2026-12-08:** чек-лист T-331 п.1/2/5/6/7 — ок; дефекты п.3/п.4 →
  [T-333](tasks/T-333-clocktable-isearch-reveal.md),
  [T-334](tasks/T-334-editor-motion-windowed.md). **Круг 3 (2026-12-08,
  по слову владельца «чинить сейчас»):** T-333 — reveal + imePadding
  реализованы, AC ждёт dogfood; T-334 — механика сужение+окно
  верифицирована тестами (104/104 connected), остаток — IME-эхо
  устройства (ретест владельца). Дальше: ретест п.3/п.4 → закрытие M81;
  флоу-патчи — по слову. Фазы B/C — спеки S-061/S-062 после dogfood M81.

Решения без кода, ждут спеки (2026-12-06):
[ADR-0024](adr/0024-emacs-mandatory-and-always-on.md) — Emacs обязателен и
всегда включён: убрать выбор движка ([OQ-049…OQ-052](OPEN-QUESTIONS.md)).
M75 (T-303) закрыт 2026-12-05 («принимаю»);
M73 (S-054) и M74 (T-302) — [архив](history/milestones/README.md).

## Закрытые пакеты (указатели, без деталей)

- **S-058** (Emacs-клавиатура во всех режимах: слой, `M-x`, страницы,
  isearch, `M-s o`), M79 — закрыт 2026-12-07 («ок» владельца по dogfood);
  ревью — [отчёт](reviews/M79-M80-keys-isearch-review.md); архив —
  [M79](history/milestones/M79.md).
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