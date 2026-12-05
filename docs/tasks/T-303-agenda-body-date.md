# T-303: Повестка — задача с датой в теле попадает в агенду

- **ID:** T-303
- **Статус:** `done` (2026-12-05; AC-1…AC-5 проверены тестами/сборкой,
  AC-6 — владелец «принимаю» по dogfood; деплой `bb7e3e3`)
- **Milestone / связь:** сопровождение (запрос владельца) /
  [S-031](../specs/S-031-emacs-like-agenda.md) FR-A5 (новое, ред. 2026-12-05)
- **Движок:** `Rust/нативно` — модель v1 (`Headline.body`, `Planning`),
  паритет индекса и движкового пути (ADR-0017 §4, R-ENGINE)

## Цель

Владелец: «сейчас в agenda не попадают задачи, у которых `SCHEDULED` пусто, но
при этом есть дата в теле задачи». Пример:

```org
** TODO корпоратив :calendar:
   :PROPERTIES:
   :CREATED_AT: [2026-12-05 Sat 11:06]
   :END:

<2026-12-14 Mon 19:00> время от балды
```

Дата живёт только в `Headline.body`, а повестка читала исключительно
`SCHEDULED`/`DEADLINE` — строка уходила в «Без даты» (а в виде «Даты» вообще не
показывалась). Теперь тело задачи — фолбэк источника даты.

## Файлы

- `core/parser/src/main/java/com/example/andromacs/core/parser/AgendaDate.kt`
- `core/parser/src/main/java/com/example/andromacs/core/parser/OrgIndexRows.kt`
- `core/parser/src/main/java/com/example/andromacs/core/parser/AgendaDays.kt`
- `app/src/main/java/com/example/andromacs/core/database/AppDatabase.kt`,
  `IndexEntities.kt`, `core/index/SafOrgIndexer.kt`
- тесты: `AgendaDateTest`, `AgendaDaysTest`, `AgendaSelectionTest`,
  `OrgIndexMapperTest`, `RoomAgendaRepositoryTest`, `SafOrgIndexerTest`
- docs: S-031 (FR-A5), `06-data-model.md`, STATE/BACKLOG/CHANGELOG,
  реестр деплоев.

## Контракт

1. `AgendaDateParser.parseFirstInText(text)` — первый **активный** таймстамп
   текста. Перед сканированием из текста вырезаются конструкции ссылок
   (`[[…][…]]`, `[[…]]`, `<scheme:…>`), чтобы `<https://…>` не стал датой.
   Невалидный таймстамп (`<2026-02-30 …>`) пропускается — ищется следующий.
2. `AgendaDateParser.selectWithBody(headline)` = `select(headline)` (deadline
   приоритетнее scheduled) иначе `parseFirstInText(headline.body)`.
3. `OrgIndexMapper`: при отсутствии планирования `plannedDate` = raw найденного
   таймстампа, `plannedKind = "body"`; статистика — `withBodyDate`.
4. `AgendaDateKind.BODY`; `AgendaDays.overdueSuffix` → `Sched. Nx:` (как
   scheduled). `AgendaEntryMapper.fromHeadline` — `selectWithBody` + kind
   `BODY`; `fromRow` — строгий маппинг `"body"`.
5. Room: схема **не меняется** (та же колонка `plannedKind`), версия 4→5 —
   чтобы destructive-сброс пересобрал кэш: без него индекс-проход пропускает
   неизменённые файлы по отпечатку, и уже проиндексированная задача осталась
   бы без даты.
6. Тело ребёнка родителю не достаётся (`Headline.body` — свой текст, S-018).

## AC

- AC-1: задача без `SCHEDULED`/`DEADLINE`, но с `<2026-12-14 Mon 19:00>` в
  теле, появляется в повестке на своей дате (`thisWeek`/`today` по дате),
  `startTime = 19:00`, `dateKind = BODY`; в «Без даты» её нет.
- AC-2: дата планирования важнее даты тела; неактивные `[…]`, «голые» даты и
  ссылки датой не считаются; таймстамп ребёнка не датирует родителя.
- AC-3: индекс (Room) и путь `fromHeadline` дают одинаковые дату/kind —
  паритет native-индекса и движкового пути.
- AC-4: unit-тесты `:core:parser` и `:app:testDebugUnitTest` зелёные.
- AC-5: сборка `:app:assembleDebug` успешна, APK задеплоен в папку
  тестирования (R-DEPLOY).
- AC-6: dogfood — задача из примера видна в повестке 14.12; задача с
  `SCHEDULED` не сдвинулась.

## Проверки

```bash
. scripts/env.sh
./gradlew :core:parser:test :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

## Dogfood

1. Положить в тестовую папку файл с задачей из примера → открыть повестку →
   «корпоратив» видна под датой 14.12 (19:00 в колонке времени).
2. У той же задачи добавить `SCHEDULED: <2026-12-07 Mon>` → после синка
   задача стоит на 7.12, а не на 14.12.
3. Задача с датой только в `[…]` (неактивный таймстамп) → остаётся в
   «Без даты» (режим «Неделя»).
4. Ссылка вида `<https://example.com>` в теле задачи не делает её датированной.
5. Просроченная задача с датой в теле (вчерашняя) → в «Просрочено» суффикс
   `Sched. 2x:`.
6. Остальные задачи повестки на прежних датах (пересборка индекса не сдвинула
   ничего лишнего).

## Запреты

- Не менять семантику `SCHEDULED`/`DEADLINE` (deadline по-прежнему важнее) и
  `AgendaDateParser.parse` — только добавление фолбэка.
- Не искать даты в тексте заголовка (title) и в таймстампах детей.
- Не менять wire-контракт движка и `agenda/build`.

## История

| Дата | Что |
|---|---|
| 2026-12-05 | Создано, круг 1: реализация + unit-тесты (436/0 `:core:parser`, 1096/0 `:app`), деплой `bb7e3e3` — модель DeepSeek V4.1 Flash |
| 2026-12-05 | AC-6 подтверждён владельцем («принимаю»); M75 закрыт, [архив](../history/milestones/M75.md) |

Круги: 1; DeepSeek V4.1 Flash (primary).
