# T-322: Общий kill-ring на приложение (OQ-053)

> S-задача по объёму (проводка DI + push в двух местах), но файловой
> сотни больше трёх — полный список ниже.

- **ID:** T-322
- **Статус:** `done` (закрыт вместе с M80 — 2026-12-08; продолжение по
  dogfood — [T-324](T-324-yank-interprogram-paste.md))
- **Milestone / связь:** M80 / [S-059](../specs/S-059-mark-copy-yank.md)
  FR-4/FR-6, NFR-2; [OQ-053](../OPEN-QUESTIONS.md)
- **Движок:** `не применимо`

## Цель

Один kill-ring на приложение, как в Emacs (один ring на сессию). Решение
владельца 2026-12-07: «общий kill-ring, пусть будет как в emacs». S-059
NFR-2 уже требует, чтобы ring переживал смену экрана/буфера (до выхода), но
реализация T-314 держит его в VM редактора (`EditorViewModel.kt:343`, по
буферу), а повестка/просмотр версии кладут только в системный буфер.

## Файлы

- `app/src/main/java/com/example/andromacs/app/AppContainer.kt` — общий
  инстанс `killRing` (activity-scoped, паттерн `narrowingSession`).
- `feature/editor/EditorViewModel.kt` — параметр конструктора `killRing`
  (дефолт `KillRing()` — прямые вызовы/тесты), удаление приватного поля,
  параметр фабрики.
- `feature/editor/EditorScreen.kt` — параметр `EditorRoute` → фабрика.
- `feature/agenda/AgendaScreen.kt` — параметры `AgendaRoute`/`AgendaScreen`
  `killRing: KillRing?`; push в `copyRegionCommand` (вместе с T-321 —
  `onClearMark()` после копии).
- `feature/versions/FileVersionsScreen.kt` — параметры
  `VersionViewRoute`/`VersionViewScreen`; push в обеих ветках
  `KILL_RING_SAVE` (тач-выделение и регион mark/point).
- `ui/AppRoot.kt` — проводка `container.killRing` в три маршрута.
- Тесты: `EditorViewModelMarkTest` (JVM: два буфера делят один ring),
  `AgendaScreenTest`, `VersionViewScreenTest` (M-w кладёт в переданный ring).

## AC

- AC-1 (JVM): два `EditorViewModel` с одним инстансом ring: `M-w` в первом →
  `C-y`/`M-y` во втором вставляют/листают копию первого (ring один на
  приложение, Emacs). **Выполнено** —
  `shared ring one kill-ring across view models`.
- AC-2: повестка `M-w` → текст региона в системном буфере И в переданном
  ring (`ring.head()`); mark снят (T-321). **Выполнено** —
  `region_altW_clearsMark_thenAltWShowsBanner` (`ring.head() == "Row 0\nRow 1"`).
- AC-3: версия `M-w` (регион и тач-выделение) → копия в ring; `C-y`/`M-y`
  на снимке по-прежнему инертны (S-059 FR-7). **Выполнено** —
  `killRingSave_pushesTheCopyIntoTheSharedRing` (регион; тач-ветка — тот же
  `killRing?.push`), инертность — прежний
  `yankAndYankPop_areInert_showTheReadOnlyBanner_keepTheText`.
- AC-4: дефолт без проводки (прямые вызовы/тесты) — прежнее поведение
  (свой ring у VM, буфер обмена у списков); журналы не изменились; ring в
  памяти — переживает смену экрана, не переживает процесс (без DataStore).
  **Выполнено** — все дефолты сохранены; `EditorScreenTest` 82/82,
  `VersionViewScreenTest` 11/11 на дефолт-путях.

## Проверки (факт)

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest          # зелёный (EditorViewModelMarkTest +1)
# затронутые классы, по одному:
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=\
com.example.andromacs.feature.agenda.AgendaScreenTest          # 89/89
# com.example.andromacs.feature.versions.VersionViewScreenTest # 11/11
# com.example.andromacs.feature.editor.EditorScreenTest        # 82/82
scripts/visual-sanity.sh   # бут через AppContainer (DI kill-ring), light/dark
```

## Dogfood

1. Повестка: `C-SPC`, `n`, `n`, `M-w` → открыть редактор любого файла →
   `C-y` — вставились строки повестки.
2. Сразу `M-y` — вставка сменилась на предыдущую копию (история общая).
3. Редактор: `M-w` слова → повестка: `M-w` региона → редактор: `C-y`,
   `M-y` — порядок истории «поверх головы», как в Emacs.
4. Просмотр версии: `C-SPC`, `M-f`, `M-w` → в редакторе `C-y` — фрагмент
   снимка; `C-y` на самом снимке — баннер «Buffer is read-only».

## Запреты

- `KillRing` не персистится (без DataStore); системный буфер не
  импортируется в ring (S-059 §3, не-цели); состав/журналы команд не меняются.
- Редактор остаётся единственным местом вставки: read-only `C-y`/`M-y`
  инертны (FR-7) — не меняется.

## История

| Дата | Что |
|---|---|
| 2026-12-07 | Создано по решению владельца (OQ-053: «как в emacs»). Круги: 1; GLM-5.3. |
| 2026-12-07 | Реализовано (в одном коммите с T-321 — общий горячий файл `AgendaScreen.kt`, R-PARALLEL). Проводка: AppContainer → EditorRoute/AgendaRoute/VersionViewRoute; параметры с дефолтами (прямые вызовы/тесты не меняются). JVM `:app` зелёный (+`shared ring…`); instrumented: Agenda 89/89, Version 11/11 (+`killRingSave_pushes…`, 1 круг правки ожидания — регион одного `M-f`), Editor 82/82. Круги: 1 (правка теста — ожидание, не дефект); GLM-5.3. |
| 2026-12-07 | Dogfood: п.1 (M-w снимает mark) — «работает». П.2 (C-y из повестки) — у владельца «сначала ничего, после 4–5 C-y приложение закрывается». Расследование: route-level репро (`SharedKillRingFlowTest`, T-323) — ЗЕЛЁНОЕ во всех вариантах (plain/windowed, 5×C-y, реальный VM обеих сторон, один инстанс ring как в AppRoot); код-кандидаты краша проверены (`replaceRange` клампит, `applyInsertedRegion` клампит, `AppContainer` — Application-scope). Краш — устройствое; diagnostics.log — append-файл и переживает процесс (события упавшей сессии у владельца на диске). Дальше — по артефактам устройства: `diagnostics.log` целиком + с новой сборкой `diagnostics-crash.log` (T-323). |
| 2026-12-07 | Dogfood круг 2: краш **не воспроизводится** («повторил, не упало; в прошлый раз, возможно, миссклик — нажал Назад» — навигация назад, похожая на закрытие); «вставка из буфера работает, C-y — нет», латиница. Диагноз: kill-ring в памяти процесса умирает при перезапуске (владелец перезапускал приложение между шагами), системный буфер — нет. Исправление — T-324 (Emacs interprogram-paste): C-y импортирует буфер в голову ring. |
| 2026-12-09 | Статус в файле приведён к архиву: `done`, задача закрыта вместе с M80 (2026-12-08) |
