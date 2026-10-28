# T-037: Нормализация дат agenda (M6)

- **ID:** T-037
- **Статус:** todo
- **Milestone:** M6
- **Связь со спецификацией:** S-007

## Контекст

В индексе `headlines.plannedDate` хранится сырой Org-текст (`<2026-04-30 Thu>`).
Agenda нужны сравнимые даты, но полный sexp-парсер — вне M6 (OQ-002).

## Описание работы

1. Чистый `AgendaDateParser` в `:core:parser`:
   - ISO `YYYY-MM-DD`;
   - `<YYYY-MM-DD …>` и `[YYYY-MM-DD …]` без времени/repeater;
   - optional weekday после даты игнорируется;
   - `null` для пустого/нестандартного текста (не ломаемся).
2. `AgendaDate`/`ParsedAgendaDate` с `LocalDate` + исходным текстом (для UI).
3. Нормализация `plannedDate` из `HeadlineIndexRow`; при необходимости `deadline`/
   `scheduled` разделяются (schema M5 хранит одно raw-поле — уточнить в T-038).
4. Решение OQ-002 зафиксировать в OPEN-QUESTIONS.

## Acceptance criteria

- AC-1: ISO и `<...>`/`[...]` даты парсятся; weekday/repeater не ломают дату.
- AC-2: Нестандартные значения → `null`, без исключения.
- AC-3: Unit-тесты на всём `planning.org` + edge-кейсы.

## Definition of done

- Стандарт; OQ-002 обновлён; JVM-тесты; UI не требуется.

## Необходимые тесты

- unit: ISO, `<...>`, `[...]`, weekday, repeater, пустое, мусор, границы месяца/года.

## Риски

- В M5 `plannedDate` — deadline-or-scheduled; для разделения нужен T-038/расширение
  схемы. Полные timestamps/sexp отложены.

## Зависимости

От: T-035. На: T-038.

## Оценка сложности

S/M

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M6 по S-007) |
