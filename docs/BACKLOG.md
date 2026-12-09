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
| [T-346](tasks/T-346-git-perf-outcome-reflock.md) git perf-outcome + ref-lock (follow-up ревью P-007) | [ревью P-007](reviews/P-007-test-speedup-review.md) m-5/m-7 | сопровождение | in-progress |
| [T-347](tasks/T-347-emacs-always-on-model-launch.md) Emacs всегда включён: модель, запуск, экран настроек | [S-063](specs/S-063-emacs-always-on.md) FR-1, FR-2, FR-6 | M82 | todo |
| [T-348](tasks/T-348-emacs-autorestart-settings.md) автоперезапуск движка и статус в настройках | [S-063](specs/S-063-emacs-always-on.md) FR-3…FR-5 | M82 | todo |
| [T-349](tasks/T-349-emacs-always-on-gate.md) тесты, флоу, полный гейт, деплой пакета | [S-063](specs/S-063-emacs-always-on.md) FR-7, гейт | M82 | todo |
| [T-350](tasks/T-350-emacs-always-on-docs.md) чистка документации пакета | [S-063](specs/S-063-emacs-always-on.md) FR-8 | M82 | todo |

> Пакет P-007 «ускорение тестов, этап 2» **закрыт 2026-12-09**: все задачи
> T-338…T-344 + дефект T-345; ревью 0 blocker/2 major/12 minor — M-1/M-2
> исправлены, финальный гейт Maestro 43/43 на HEAD ([отчёт](reviews/P-007-test-speedup-review.md),
> [тайминги](testing-timings.md)). Итог: JVM 44→26 с, connected ~5 мин
> (шардинг ×2, host-GPU −33%), Maestro ~19 мин (шардинг), Robolectric-пилот
> ×10–14. Follow-up: T-346 (m-5/m-7 ревью). m-12 (пересмотренные цели
> T-342) — **принято владельцем 2026-12-09 («принимаю цели»)**.
> **2026-12-09, решение владельца по пилоту T-343:** быстрый Robolectric-класс
> — канон (79), instrumented `OutlineScreenTest` сокращён до 2 IME-тестов,
> `@Ignore` нет; connected 506 → 427 (`connected-shard.sh`, docs/15).

- **T-337 закрыт 2026-12-08** — ускорение тестового контура: эмулятор
  проверок без окна (полный connected 60+ мин → 11,5 мин, Maestro 76 → 39 мин),
  тесты редактора разбиты на 6 зоновых классов — [задача](tasks/T-337-test-speedup.md),
  [ревью](reviews/T-337-test-speedup-review.md); наблюдения по продукту
  OQ-056/OQ-057 закрыты решением владельца «пусть так работает»
  ([реестр](OPEN-QUESTIONS.md)).

- **M80 закрыт 2026-12-08** («работает»/«подтверждаю»): mark/kill-ring S-059
  (T-314…T-324) + дефект dogfood T-335 — архив [M80](history/milestones/M80.md),
  гейт [T-336](tasks/T-336-m80-gate.md) (Maestro 35/8, check-90 PASS).

- **M81 закрыт 2026-12-08** (dogfood п.1–7 все подтверждены; дефекты п.3/п.4
  закрыты T-333/T-334) — архив [M81](history/milestones/M81.md), ревью —
  [отчёт](reviews/T-333-T-334-round3-review.md) (пакет:
  [M81-S-060](reviews/M81-S-060-input-layer-review.md)). Деплой —
  [реестр](history/deployments.md). Дрейв ДО-M70-флоу закрыт в
  [T-339](tasks/T-339-maestro-drift-flows.md) (Maestro 43/43); дальше —
  спеки фаз B/C (S-061/S-062) после P-008.

Пакет [P-008](proposals/P-008-emacs-always-on.md) «Emacs всегда включён» —
«ок» владельца 2026-12-09; спека [S-063](specs/S-063-emacs-always-on.md)
(`accepted`), задачи T-347…T-350 созданы (R-TASK), реализация идёт.
Реализация [ADR-0024](adr/0024-emacs-mandatory-and-always-on.md) — Emacs всегда
включён. Порядок работ (владелец, 2026-12-09: «порядок определи сам»;
выбрано primary): T-346 → P-008 → фазы B/C
[P-006](proposals/P-006-everything-is-a-buffer.md) (спеки S-061/S-062 — по
решениям proposal; номера milestone — после M82).
M75 (T-303) закрыт 2026-12-05 («принимаю»);
M73 (S-054) и M74 (T-302) — [архив](history/milestones/README.md).

## Закрытые пакеты (указатели, без деталей)

- **S-058** (Emacs-клавиатура во всех режимах: слой, `M-x`, страницы,
  isearch, `M-s o`), M79 — закрыт 2026-12-07 («ок» владельца по dogfood);
  ревью — [отчёт](reviews/M79-M80-keys-isearch-review.md); архив —
  [M79](history/milestones/M79.md).
- **S-059** (mark/region, kill-ring, `M-w`/`C-y`/`M-y` по Emacs), M80 —
  закрыт 2026-12-08 («работает»/«подтверждаю»; дефект dogfood T-335, ревью
  4 круга 0/0); архив — [M80](history/milestones/M80.md).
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