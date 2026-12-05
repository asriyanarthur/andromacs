# Ревью T-305 — «просрочка только для SCHEDULED/DEADLINE»

- **Дата:** 2026-12-05
- **Предмет:** `31ca3af` (контекст: `fa11a3f` — реестр, `caa5dc4` — отчёт)
- **Вход:** S-031 FR-A5/A6/D1/§8, контракт T-305 (AC-1…AC-6), diff
- **Ревьюер:** независимая сессия (R-REVIEW-IND), история реализации не
  передавалась
- **Итог:** 0 blocker, 1 major, 5 minor

## Blocker

Нет.

## Major

### D-1. `droppedBeyondWeek` съедал `pastBody`

- **Где:** `AgendaSelection.kt:121-122` — `groupedSum` не учитывал
  `pastBody.size`, поэтому `droppedBeyondWeek = candidates - groupedSum`
  включал каждую прошлую `BODY`-строку.
- **Что не так:** инвариант `groupedTotal + droppedBeyondWeek ==
  candidatesTotal` ломался; KDoc поля обещает «дата ≥ weekEnd». Метрика идёт
  в `perf.agenda.select` и `warn.agenda.empty_after_select`.
- **Репро:** `[("Body past", "<2019-08-29 Thu>", body), ("Today", …, scheduled)]`
  → ожидалось `beyond_week = 0`, было `1`.
- **Исправление:** `pastBody.size` добавлен в `groupedSum`;
  тест `AgendaSelectionTest.a past body date is not overdue but scheduled and
  deadline are` проверяет `droppedBeyondWeek == 0`.

## Minor

| ID | Дефект | Статус |
|---|---|---|
| D-2 | S-055 FR-R3 и §8 всё ещё описывали просрочку `body` как `Sched.Nx:` | исправлено: спека ссылается на S-031 FR-A6 |
| D-3 | Тестовая база в доке занижена (443 вместо фактических) | исправлено: STATE, T-305, реестр |
| D-4 | Нет сквозных тестов на сценарий владельца (Room, фильтры, WEEK/LIST) | исправлено: `RoomAgendaRepositoryTest`, `AgendaFilterTest`, `AgendaLayoutTest` |
| D-5 | Повторитель `+1y` не разворачивается: строка стоит под 2019-08-29, Emacs — под 2026-08-29 | принято как долг: OQ-S031-3, KDoc в тесте |
| D-6 | Чипы фильтров могли появляться от невидимой `pastBody`-строки | исправлено: чипы строятся по видимым группам, тест |

## Проверено и корректно

- `dateKind == null` не деградировал: `OVERDUE` (`!= BODY`), суффикс
  `Sched. Nx:`, лидер `Sched.NNx:` — S-031 §8 соблюдён.
- WEEK/LIST при offset 0 не показывают прошлую `BODY`-строку (Emacs тоже);
  в сдвинутом окне она видна под своим днём.
- Строка `BODY` не открывает сетку/`now` (T-304 D-2 цел).
- `isOverdue` согласован у всех продюсеров; двойная защита в
  `AgendaRowText`.
- Пустое состояние при корпусе только из прошлых `BODY`-строк корректно.
- Производительность: один линейный фильтр, лишних сортировок нет.
