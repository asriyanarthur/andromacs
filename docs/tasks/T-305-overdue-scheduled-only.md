# T-305: Повестка — «просрочка» только для SCHEDULED/DEADLINE

- **ID:** T-305
- **Статус:** `done` (2026-12-06; ревью R-REVIEW-IND: 0 blocker, 1 major —
  исправлен; AC-6 — dogfood владельца «подтверждаю»)
- **Milestone / связь:** M76 (уточнение к T-304) /
  [S-031](../specs/S-031-emacs-like-agenda.md) FR-A5/FR-A6 (ред. 2026-12-05)
- **Движок:** `Rust/нативно` — модель v1 (`Headline.body`, `Planning`),
  паритет индекса и движкового пути (ADR-0017 §4, R-ENGINE)

## Цель

Dogfood владельца: задача с таймстампом **в теле** и без `SCHEDULED`
(`<2019-08-29 +1y> 37 лет.`, категория `calendar`) по-прежнему попадала в
«Просрочено» и печаталась на сегодняшней строке с лидером `Sched.Nx:`.

Живой `org-agenda` (проверено 2026-12-05, Emacs 30 / org 9.8):

```
=== window 2026-12-05 ===
Saturday    5 December 2026
  t:          Sched.2655x:  TODO sched past plain
Sunday …        (у body-строки здесь нет ничего)
=== window 2026-08-24 ===
Saturday   29 August 2026
  t:          TODO body past plain          ← дата из тела печатается под СВОЕЙ датой
```

То есть: в «просрочку» Emacs берёт только `SCHEDULED`/`DEADLINE`; таймстамп
тела — обычная строка под своей датой. Прошлый таймстамп тела в текущем окне
не виден вовсе (в нашем приложении он всплывал на сегодняшней строке).

## Файлы

- `core/parser/src/main/java/com/example/andromacs/core/parser/AgendaSelection.kt`
  — группировка `overdue`;
- `core/parser/src/main/java/com/example/andromacs/core/parser/AgendaDate.kt`
  — KDoc `AgendaDateKind.BODY`, флаг просрочки;
- `core/parser/src/main/java/com/example/andromacs/core/parser/AgendaDays.kt`
  — `overdueSuffix`/`weekLeader` (в текущем дереве уже без `BODY`);
- тесты: `AgendaSelectionTest`, `AgendaDateTest`, `AgendaDaysTest`,
  `RoomAgendaRepositoryTest`, `AgendaScreenTest`, `AgendaLayoutTest`;
- docs: S-031 (FR-A5/FR-A6), `06-data-model.md`, STATE/BACKLOG/CHANGELOG,
  реестр деплоев.

## Контракт

1. **Источник просрочки.** В группу `OVERDUE` попадает строка только с
   `dateKind == SCHEDULED || dateKind == DEADLINE` и датой < today.
   `dateKind == BODY` в просрочку не попадает никогда (Emacs: «scheduled
   tasks only»); `dateKind == null` (движковая/старая индекс-строка) остаётся
   как раньше — `Sched. Nx:` в `ОТ`-разделе не используется для «Даты»,
   см. п.3.
2. **Дата из тела.** Строка `BODY` с датой в прошлом **не** показывается в
   текущем окне «Даты» (её дата вне окна); окно недели этой даты показывает её
   под собственным днём без лидера (Emacs-паритет).
3. **`isOverdue`** (флаг строки) = дата < today **и** вид `SCHEDULED`/
   `DEADLINE`; у `BODY` флаг `false`, поэтому суффикс `Sched. Nx:` не
   рисуется. Движковая строка (`null`) сохраняет прежнее поведение
   (S-031 §8: неизвестный вид → `Sched.`).
4. **Счётчики/диагностика.** `overdueCount` считается по новой группе;
   `droppedBeyondWeek` не меняется (строка `BODY` с прошлой датой не попадает
   ни в одну датированную группу — это осознанно, см. п.2).
5. «Неделя»/«Список»: строка `BODY` по-прежнему в `today`/`thisWeek` по своей
   дате; в `OVERDUE` её нет.

## AC

- AC-1: строка с `<2019-08-29 +1y>` в теле (без планирования) не появляется в
  «Просрочено» и не печатается на сегодняшней строке вида «Даты».
- AC-2: строка с `SCHEDULED: <2019-08-29 Thu>` по-прежнему в «Просрочено» с
  `Sched.Nx:`; `DEADLINE` — с `Nd. ago:`.
- AC-3: `isOverdue = false` у `BODY`-строки; unit-тесты фиксируют контракт.
- AC-4: окно недели, содержащее дату тела, печатает строку под её днём без
  лидера.
- AC-5: unit `:core:parser` + `:app` зелёные; `AgendaScreenTest` зелёный.
- AC-6: APK задеплоен (R-DEPLOY), dogfood владельца.

## Проверки

```bash
. scripts/env.sh
./gradlew :core:parser:test :app:testDebugUnitTest
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.agenda.AgendaScreenTest
./gradlew :app:assembleDebug
```

## Dogfood

1. Задача из примера (`<2019-08-29 +1y>`, без `SCHEDULED`) → в «Датах» на
   сегодняшней строке её нет, «Просрочено» не растёт.
2. Задача с `SCHEDULED: <прошлая дата>` → «Просрочено», лидер `Sched.Nx:`.
3. Задача с `DEADLINE: <прошлая дата>` → «Просрочено», лидер `Nd. ago:`.
4. Задача с датой тела на будущей неделе → видна под своим днём без лидера.
5. «Неделя»/«Список»: прежние строки на своих местах.
6. Остальные просроченные (scheduled/deadline) не сдвинулись.

## Запреты

- Не менять семантику `SCHEDULED`/`DEADLINE` (deadline важнее) и
  `AgendaDateParser.parse`.
- Не выбрасывать `BODY`-строки из `today`/`thisWeek` — только из `OVERDUE`.
- Не менять wire-контракт движка и `agenda/build`.

## История

| Дата | Что |
|---|---|
| 2026-12-05 | Создано: dogfood T-304 — body-таймстамп в «Просрочено»; сверка с живым org-agenda |
| 2026-12-05 | Реализовано: группа `pastBody`, `isOverdue=false` для `BODY`, без лидера/суффикса; unit 446/0 + 1124/0, `AgendaScreenTest` 83/83, Maestro 6/6; деплой `31ca3af` (реестр `fa11a3f`). AC ждёт dogfood |
| 2026-12-05 | Независимое ревью: 0 blocker, 1 major (`droppedBeyondWeek`) — исправлен; D-2…D-4, D-6 закрыты, D-5 — долг OQ-S031-3. Отчёт: [S-031-review](../reviews/S-031-review-overdue-scheduled-only.md) |
| 2026-12-06 | Dogfood подтверждён владельцем («m76 и m77 тоже подтверждаю»); M76 закрыт — [архив](../history/milestones/M76.md) |

Круги: 1; DeepSeek V4.1 Flash 1017 (primary).
