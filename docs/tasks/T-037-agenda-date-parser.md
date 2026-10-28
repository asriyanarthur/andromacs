# T-037: Нормализация дат agenda (M6)

- **ID:** T-037
- **Статус:** done (JVM проверено; UI/таймзона устройства не проверялись)
- **Milestone:** M6
- **Связь со спецификацией:** S-007

## Контекст

В индексе `headlines.plannedDate` хранится сырой Org-текст (`<2026-04-30 Thu>`).
Agenda нужны сравнимые даты, но полный sexp-парсер — вне M6 (OQ-002).

## Что сделано (2026-10-29)

### Парсер (`:core:parser`)

`AgendaDate(date: LocalDate, raw: String)`.

`AgendaDateParser`:

- ISO `YYYY-MM-DD`;
- active `<YYYY-MM-DD [Day] [HH:MM] [repeater]>`;
- inactive `[YYYY-MM-DD …]`;
- жёсткая проверка через `LocalDate.parse`: невалидные месяцы/дни/високосный год →
  `null`, без исключений;
- mismatched brackets, мусор, timestamp с `T`/временем как ISO-datetime → `null`;
- после даты допускается только пробел + произвольный хвост (weekday/time/repeater);
- `parse(raw): AgendaDate?`, `parseDate(raw): LocalDate?`;
- **repeater/время не интерпретируются**: `+1w`, `10:00` остаются в `raw`, дата берётся
  из первых 10 символов;
- `select(headline)` — **DEADLINE > SCHEDULED**; CLOSED не используется; невалидный
  deadline fallback на scheduled.

### Модель `AgendaEntry`

```kotlin
data class AgendaEntry(
    headline: String,
    filePath: String,
    startLine: Int,
    dueDate: LocalDate?,
    todoKeyword: String?,
    isOverdue: Boolean,
    isToday: Boolean,
    isThisWeek: Boolean,
)
```

`AgendaEntryMapper.fromRow(row, today, weekEnd = today + 7)` и
`fromHeadline(headline, filePath, today, weekEnd)`. Предикаты вычисляются с **инъекцией
`today`** (тесты не зависят от часов); `weekEnd` эксклюзивный, окно 7 дней. Нет даты →
все предикаты `false`. `isThisWeek` включает сегодня; overdue — строго раньше.

### Тесты (факт)

`AgendaDateTest` — **9 тестов**:

- ISO, active/inactive, weekday/time/repeater;
- невалидные строки/даты/mismatched brackets;
- leap year и границы года;
- deadline-over-scheduled + fallback;
- CLOSED не даёт дату;
- overdue/today/week с fake-today и exclusive weekEnd;
- file/line/todo/title из index-row.

Итог: `:core:parser:test` — **144 теста, 0 ошибок** (было 135; +9).
`:core:io` 200, `:core:editor` 41.

## Acceptance criteria

- AC-1: ISO, `<...>` и `[...]` парсятся; weekday/time/repeater не ломают — ✅ JVM.
- AC-2: Нестандартные значения → `null`, без исключений — ✅ JVM.
- AC-3: Unit-тесты на planning-фикстурах/edge-кейсах — ✅ 8.
- Таймзона: `LocalDate` не хранит зону; приложение передаёт локальный `today`; на
  устройстве с другой TZ не проверялось (риск).

## Definition of done

- OQ-002/S-007/STATE/BACKLOG/CHANGELOG обновлены.
- `./scripts/check.sh` ✅ (JVM; Android SKIP).
- UI не требуется; дерево чистое.

## Необходимые тесты

- unit: ISO/`<...>`/`[...]`, weekday/time/repeater, invalid, leap, predicates — ✅.
- UI/таймзона — вне T-037.

## Риски

- M5 `plannedDate` — deadline-or-scheduled одно поле; T-038 при необходимости разделит
  scheduled/deadline (кэш допускает destructive migration).
- Repeater/time не семантические: задача с `+1w` считается датой первого вхождения.
- `now`/таймзона на устройстве: T-039 должен передавать локальную дату; device-проверка
  не выполнена.
- Даты в свободном теле/заголовке не парсятся — только planning.

## Зависимости

От: T-035. На: T-038.

## Оценка сложности

S/M

## Затронутые файлы

- `core/parser/.../AgendaDate.kt` (+`AgendaDateTest`)
- docs/OPEN-QUESTIONS, S-007, STATE, BACKLOG, CHANGELOG, roadmap

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M6 по S-007) |
| 2026-10-29 | Реализовано: `AgendaDate`/`AgendaDateParser`/`AgendaEntry`/`AgendaEntryMapper`; +9 JVM-тестов (parser 144). OQ-002 закрыт для M6. |
