# T-038: Выборка и группировка agenda (M6)

- **ID:** T-038
- **Статус:** todo
- **Milestone:** M6
- **Связь со спецификацией:** S-007

## Контекст

Нужна agenda «Сегодня/Неделя/Просрочено» из индекса S-006 без полного Org-agenda.
M5 хранит заголовки, todo и `plannedDate`; T-037 даёт нормализованные даты.

## Описание работы

1. Чистый `AgendaSelector` в `:core:parser`:
   - фильтр `todo != null && todo != "DONE"`;
   - диапазоны: overdue (< today), today, week (today..today+7);
   - «Без даты» — TODO без `plannedDate`;
   - группировка в стабильном порядке: Просрочено → Сегодня → Неделя → Без даты;
   - `AgendaItem` (filePath, startLine, title, todo, date, group).
2. `AgendaRepository` в `:app`: читает `headlines` (Room), маппит в rows, применяет
   `AgendaSelector`; параметры `today`/`weekStart`/`zone`.
3. Учитывать `plannedDate` deadline/scheduled; при необходимости расширить схему/
   `agenda_entries` (кэш, destructive migration).
4. Пустая agenda и нестандартные даты — предсказуемые состояния.

## Acceptance criteria

- AC-1: «Сегодня»/«Неделя»/«Просрочено» корректны на фикстурах `todo.org`/`planning.org`.
- AC-2: DONE исключён; задача без даты не попадает в датированные группы.
- AC-3: Порядок стабилен; результат ≤ 100 мс на 10k строк (замер/ограничение).
- AC-4: Repository не блокирует UI (suspend/IO).

## Definition of done

- Стандарт; S-007/06 обновлены; JVM-тесты; Room-запросы unverified без SDK.

## Необходимые тесты

- unit: границы today/week/overdue, DONE, no-date, порядок, пустой вход.
- Robolectric: DAO-выборка (позже, SDK).

## Риски

- Разделение scheduled/deadline в M5-схеме; при необходимости — миграция кэша.
- Часовой пояс/`today` должен быть инъектируемым и стабильным в тестах.
- Дата в заголовке/теле не ищется — только `plannedDate`.

## Зависимости

От: T-037. На: T-039.

## Оценка сложности

M

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M6 по S-007) |
