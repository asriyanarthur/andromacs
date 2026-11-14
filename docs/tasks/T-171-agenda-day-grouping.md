# T-171: Agenda-модель: plannedKind, dateKind, AgendaDays (`:core:parser`)

- **ID:** T-171
- **Статус:** `done` (2026-11-15 — `plannedKind` (deadline-приоритет,
  дефолт null), `AgendaDateKind`/`AgendaEntry.dateKind` (строгий маппинг,
  мусор→null), `AgendaDays` (group ascending/null-last/стабильно, header
  «Воскресенье, 15 ноября 2026 W46», overdueSuffix Sched. N=days+1 /
  -Nd. / null-kind→Sched.); `:core:parser:test` 278/0, +19 тестов; AC-2 —
  все новые поля с дефолтами, call-sites в :app именованные (ревью primary);
  TC-5 спеки поправлен: 2511x для today=2026-11-15)
- **Milestone:** M39
- **Связь со спецификацией:** [S-031](../specs/S-031-emacs-like-agenda.md) FR-A1/FR-A2/FR-B, FR-D (формулы)

## Контекст

`:core:parser` (чистый JVM): `HeadlineIndexRow` (без признака даты —
`plannedDate` raw, deadline-приоритет), `AgendaEntry`/`AgendaEntryMapper`
(`AgendaDate.kt`), `AgendaView.sections`. Для Emacs-суффиксов
(`Sched. Nx:` vs `-Nd.:`) нужен kind, для дневных заголовков — группировка.
**Обязательны default-значения новых полей** — `:app` компилируется без
изменений до T-172/T-173.

## Описание работы

1. `OrgIndexRows.kt`: `HeadlineIndexRow` + `val plannedKind: String? = null`
   (`"deadline"` | `"scheduled"` | null); `OrgIndexMapper.map` заполняет:
   `AgendaDateParser.parse(planning.deadline) != null` → `"deadline"`, иначе
   parse(scheduled) != null → `"scheduled"`, иначе null (приоритет как в
   `AgendaDateParser.select`).
2. `AgendaDate.kt`: `enum class AgendaDateKind { SCHEDULED, DEADLINE }`;
   `AgendaEntry` + `val dateKind: AgendaDateKind? = null`;
   `AgendaEntryMapper.fromRow` — из `row.plannedKind` (строгое сопоставление,
   мусор → null), `fromHeadline` — из planning (deadline-приоритет).
3. Новый файл `AgendaDays.kt`:
   ```kotlin
   data class AgendaDayGroup(val date: LocalDate?, val entries: List<AgendaEntry>)

   object AgendaDays {
       fun group(entries: List<AgendaEntry>): List<AgendaDayGroup>
       // по dueDate ascending; null — последняя группа; порядок внутри дня стабилен

       fun header(date: LocalDate, locale: Locale): String
       // «EEEE, d MMMM yyyy» (locale) + « W##» (IsoFields.WEEK_OF_WEEK_BASED_YEAR);
       // первый символ — заглавный (ru/en)

       fun overdueSuffix(entry: AgendaEntry, today: LocalDate): OverdueSuffix?
       // SCHEDULED/unknown → OverdueSuffix(text="Sched. Nx: <yyyy-MM-dd Ddd>", face=SCHED)
       //   где N = DAYS.between(date, today) + 1, Ddd — EEE Locale.ENGLISH
       // DEADLINE → OverdueSuffix(text="-Nd.: <yyyy-MM-dd Ddd>", face=WARNING),
       //   N = DAYS.between(date, today); null если date == null или date >= today
   }
   data class OverdueSuffix(val text: String, val face: OrgFace)
   ```
   (`OrgFace.SCHED`/`WARNING` — из T-167; если T-167 ещё не влит — enum можно
   временно заменить на локальный `SuffixKind { SCHED, DEADLINE_OVERDUE }` —
   предпочтение: дождаться T-167 и использовать OrgFace.)
4. Тесты (`core/parser/src/test/.../AgendaDaysTest.kt` + расширение
   существующих mapper-тестов): kind-маппинг (deadline+scheduled / только
   scheduled / ничего), группировка (порядок, стабильность, null), заголовок
   дня (ru: 2026-11-15 → «Воскресенье, 15 ноября 2026 W46»; en), суффиксы
   (TC-5 S-031: 2020-01-01 → N по формуле; deadline -Nd.; kind=null → Sched.).

## Acceptance criteria

- AC-1: `:core:parser:test` — 0 failures; ≥ 12 новых тестов.
- AC-2: новые поля имеют дефолты → `:app:compileDebugKotlin` проходит БЕЗ
  правок `:app` (проверить).
- AC-3: существующее поведение (sections/фильтры/поиск по plannedDate) не
  изменилось — старые тесты зелёные без правок.

## Definition of done

- AC-1…AC-3; статус `done`; коммит — primary.

## Зависимости

- От: — (параллельно с T-165/T-167; для OrgFace в суффиксе — T-167);
  на: T-172, T-173.

## Оценка сложности

M

## Затронутые файлы

- `core/parser/src/main/java/com/example/andromacs/core/parser/OrgIndexRows.kt`
- `core/parser/src/main/java/com/example/andromacs/core/parser/AgendaDate.kt`
- `core/parser/src/main/java/com/example/andromacs/core/parser/AgendaDays.kt` (новый)
- `core/parser/src/test/java/.../AgendaDaysTest.kt` (новый), mapper-тесты

## Проверка

```bash
cd /Users/asriyanarthur/andromacs
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew :core:parser:test
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:compileDebugKotlin
```

## Запреты

- Не коммитить. Не трогать `:app` (Room/UI — задачи T-172/T-173), Rust,
  `.maestro/`.
