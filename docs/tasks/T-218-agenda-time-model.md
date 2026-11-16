# T-218: Время в модели agenda — парсер HH:MM, поля entry, порядок timed→untimed

- **ID:** T-218
- **Статус:** `done` (2026-11-16 — реализовано executor'ом (flash, круг 1);
  `:core:parser:test` 329/0, `:core:emacs:test`/`:core:editor:test` зелёные;
  коммит — primary)
- **Milestone:** M46
- **Связь со спецификацией:** S-039 FR-A (FR-A1…FR-A4)
- **Исполнитель:** executor (flash, S-задача с жёстким контрактом)

## Контекст

Индекс уже хранит raw-таймстамп (`HeadlineIndexRow.plannedDate`, напр.
`<2026-11-16 Mon 9:00>`), но `AgendaDateParser.parse` берёт только первые
10 символов (OQ-002). S-039 извлекает время **для отображения/сортировки**;
семантика отбора дат (deadline-приоритет) не меняется. Room/Rust не
трогаем (FR-A4).

## Описание работы

1. `AgendaDate` + поля `time: LocalTime? = null`, `endTime: LocalTime? = null`.
2. `AgendaDateParser.parse`: после даты (и опционального дня недели)
   извлечь `HH:MM` (час 1–2 цифры 0–23, минуты 2 цифры 0–59) и диапазон
   `HH:MM-HH:MM`. Невалидное время → `time=null`, дата остаётся валидной.
   `endTime <= time` → `endTime=null`. Время ищется только в токенах
   после даты; repeater (`+1w`) и прочий текст игнорируются как раньше.
3. `AgendaEntry` + `startTime: LocalTime? = null`, `endTime: LocalTime? = null`;
   `AgendaEntryMapper.fromRow` — из `parse(row.plannedDate)`,
   `fromHeadline` — из `select(headline)` (deadline-приоритет как у даты).
4. Новый файл `AgendaTimeOrder.kt` (`:core:parser`):
   `fun orderDay(entries: List<AgendaEntry>): List<AgendaEntry>` —
   timed (`startTime != null`) ascending по `startTime`, стабильно при
   равенстве; затем untimed в порядке входа. **`AgendaDays.group` НЕ
   менять** (OVERDUE/NO_DATE порядок не затрагивается; UI применит
   `orderDay` только к TODAY/THIS_WEEK в T-219).

## Acceptance criteria

- AC-1: TC-1…TC-6 спеки S-039 покрыты JVM-тестами и зелёные.
- AC-2: существующие тесты `:core:parser` зелёные без правок ожиданий
  (обратная совместимость: поля по умолчанию `null`).
- AC-3: затронут только `:core:parser`; Room/Rust/UI не тронуты.

## Definition of done

- AC выполнены; `:core:parser:test` зелёный; сборка модуля не сломана.
- Обновлены: STATE.md, BACKLOG.md, этот файл (primary ревьюит и коммитит).
- Круги и модель фиксируются в истории.

## Необходимые тесты

- `AgendaDateTest`: время `9:00`/`09:00`, диапазон `9:00-10:30`,
  невалидные `25:99`/`9:7` → null при валидной дате, `end<=start` →
  `endTime=null`, время без даты невозможно, repeater после времени
  игнорируется, `<…>`/`[…]`/голый ISO — все три формы.
- `AgendaDateTest`/mapper: `fromRow`/`fromHeadline` проброс времени,
  deadline-приоритет времени.
- Новый `AgendaTimeOrderTest`: [untimed A, timed 10:00 B, timed 9:00 C,
  untimed D, timed 9:00 E] → [C, E, B, A, D]; пустой вход; все untimed —
  порядок входа; все timed — сортировка.

## Риски

- Регресс парсера дат → существующие `AgendaDateTest`/`AgendaSelectionTest`
  как страховка; не менять логику первых 10 символов.

## Зависимости

- От: нет (чистый core). На: T-219 (UI использует поля и `orderDay`).

## Оценка сложности

S (полдня)

## Затронутые файлы

- `core/parser/src/main/java/com/example/andromacs/core/parser/AgendaDate.kt`
- `core/parser/src/main/java/com/example/andromacs/core/parser/AgendaTimeOrder.kt` (новый)
- `core/parser/src/test/java/com/example/andromacs/core/parser/AgendaDateTest.kt`
- `core/parser/src/test/java/com/example/andromacs/core/parser/AgendaTimeOrderTest.kt` (новый)

## Проверки

- `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew :core:parser:test`
- НЕ запускать: эмулятор, Maestro, connected, полный `check.sh`.

## Запреты

- Не коммитить; не менять `AgendaDays.kt`, Room, Rust, UI; не добавлять
  зависимости; не менять семантику отбора дат.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-16 | Создано (S-039 accepted) |
| 2026-11-16 | Реализовано (executor flash, круг 1). `AgendaDate` + `time`/`endTime`, `AgendaDateParser.parse` извлекает `H:MM`/`H:MM-H:MM` из whitespace-токенов после даты (первый структурно подходящий токен; вне 0–23/0–59 → `time=null`; `end <= start` или невалидный конец → `endTime=null`, старт остаётся); первые 10 символов/`select` не менялись. `AgendaEntry` + `startTime`/`endTime` (дефолты `null`), проброс в `fromRow`/`fromHeadline`. Новый `AgendaTimeOrder.orderDay` (timed ascending стабильно → untimed в порядке входа); `AgendaDays` не тронут. Тесты: `AgendaDateTest` +7 (TC-1…TC-4, формы `<…>`/`[…]`/ISO, диапазоны, невалидное, repeater), новый `AgendaTimeOrderTest` 7 (TC-5, TC-6). Проверки: `:core:parser:test` 329/0, `:core:emacs:test`+`:core:editor:test` SUCCESS. Отклонений от контракта нет. **Круги: 1; executor flash** |
