# T-294: Повестка — журнал клавиш честно пишет `source=ime` и стабильный R-INSTR

- **ID:** T-294
- **Статус:** `done` (2026-12-04)
- **Milestone / связь:** M72 / [S-053](../specs/S-053-agenda-editable-cursor.md)
  (FR-7 — соблюдение уже записанного контракта; FR-9 — гигиена проверок)
- **Движок:** `Rust/нативно` — UI-слой клавиш и журнал; запись не затрагивается
  (ADR-0017 §4, R-ENGINE).

## Цель

1. **Контракт журнала.** FR-7 S-053 требует `ui.agenda.key.source = hardware |
   ime`. На деле `ret` (T-293) источник писал, а `n`/`p`/`t` — всегда
   `hardware`, даже когда буква набрана в невидимом IME-поле (FR-10). Журнал
   не отличал телефон без аппаратной клавиатуры от физической.
2. **Стабильность R-INSTR.** `AgendaScreenTest` флейковал: 7 из 10 полных
   прогонов падали, каждый раз на другом тесте (`mx-*`, `mxFab_isVisible_inList`,
   `verticalScroll_notBrokenBySwipeDetector`). Причина — FR-9 поднимает
   системную клавиатуру уже ПОСЛЕ первой композиции, а в тестовом хосте
   IME-инсеты не доставляются (`imePadding` = 0): открытая клавиатура
   перекрывает низ экрана, тап по FAB уходит в окно IME, `assertIsDisplayed`
   для палитры/нижних панелей падает.

## Файлы

- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaScreen.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/agenda/AgendaScreenTest.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/agenda/AgendaCursorFocusTest.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/agenda/AgendaFocusRestorationTest.kt`
- `docs/specs/S-053-agenda-editable-cursor.md` (FR-7 — уточнение источника)
- `docs/testing-flaky.md` (новый пункт: IME между тестами)

## Реализация

1. `onCursorMove: (Int, String)` и `onTodoAtCursor: (String)` — второй
   аргумент «источник» (`hardware`/`ime`) приходит из экрана. `runImeText`
   передаёт `ime`, аппаратный `onPreviewKeyEvent` — `hardware`;
   `AgendaRoute` пробрасывает его в `viewModel.moveCursor(source = …)` и в
   `ui.agenda.key` для `t`. Прямые вызовы экрана по-прежнему компилируются:
   второй параметр у колбэков имеет значение по умолчанию (`{ _, _ -> }`).
2. Тесты (R-INSTR):
   - `@After closeSoftKeyboard()` в трёх классах agenda — клавиатура системный
     ресурс на процесс, гасим после каждого теста;
   - `hideImeAfterCompose()` — закрыть клавиатуру ПОСЛЕ `setContent`
     (+`waitForIdle`), а не до него: иначе отложенный `show()` композиции
     выигрывает гонку; применён в тестах, которые тапают FAB/низ экрана,
     палитру и вертикальный скролл;
   - `mxFab_isVisible_inList` — диагностические значения в сообщениях assert.

## AC

- **AC-1.** `n`/`p`/`t`, набранные в невидимом IME-поле, журналируются
  `source=ime`; аппаратные — `source=hardware` (unit + instrumented).
- **AC-2.** `AgendaScreenTest` без флейка: 10 полных прогонов подряд — 10/10
  зелёных (до правки — 7/10 падений).
- **AC-3.** Полный connected-набор agenda-пакета зелёный (96/96), весь
  instrumented-набор (407/407) — без падений; unit 1086/0; lint без ошибок.
- **AC-4.** Контракт FR-7 S-053 не изменён — исправлено лишь расхождение кода
  со спекой; новых полей журнала/API нет.

## Проверки

- `./gradlew :app:testDebugUnitTest` — 1086/0.
- `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.package=com.example.andromacs.feature.agenda`
  — 96/96.
- `./gradlew :app:connectedDebugAndroidTest` — 407/407.
- `./gradlew :app:lintDebug` — без ошибок.
- Флейк-стресс: класс `AgendaScreenTest` ×10 подряд — 10/10.

## Запреты

- Не менять семантику клавиш (`f`/`b`/`n`/`p`/`t`/`RET`) и save-pipeline.
- Не менять схему журнала (имена событий/полей) — только корректное значение
  `source`, уже описанное в FR-7.
- Не отключать FR-9 (авто-показ клавиатуры) — это пользовательское поведение;
  лечится только гигиеной тестов.

## История

| Дата | Что |
|---|---|
| 2026-12-04 | Найдено при проверке «последней разработки» (T-293): журнал `n`/`p`/`t` писал `source=hardware` с экранной клавиатуры (расхождение с FR-7). Пробрасывание источника через колбэки; новый тест `cursor_imeKeysJournalSourceIme`. Отдельно диагностирован и устранён флейк `AgendaScreenTest` (7/10 → 0/10): `@After closeSoftKeyboard()` + `hideImeAfterCompose()` после `setContent`. Проверки: unit 1086/0, agenda instrumented 96/96, весь connected 407/407, lint чисто. |
| 2026-12-04 | Статус `done`; AC подтверждён прогонами (AC пользовательского поведения — dogfood владельца). |

> Круги: 1; модель основной сессии (DeepSeek V4.1 Flash 1017).
