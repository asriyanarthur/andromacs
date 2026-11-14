# T-146: Миграция MainActivity и экранов на typed-стек

- **ID:** T-146
- **Статус:** `done` (2026-11-14 — `MainActivity`/экраны на typed-стек:
  экранных флагов нет, один `NavigationBackHandler`, распределённые
  `BackHandler` и `LocalDrawerOpen` удалены; `:app:testDebugUnitTest` 321/0,
  `:app:compileDebugAndroidTestKotlin` и `:app:assembleDebug` зелёные;
  полный `check.sh`/E2E — T-147)
- **Milestone:** M32
- **Связь со спецификацией:** [S-026](../specs/S-026-typed-navigation-stack.md)
  — FR-3…FR-6; [ADR-0019](../adr/0019-typed-navigation-stack.md)
- **Обоснование выбора движка (ADR-0017 §4):** не применимо; Emacs не участвует.

## Контекст

Модель (T-145) готова; подключаем её к UI: `MainActivity` без флагов, один
`BackHandler`-диспетчер, экраны отдают контекстные действия «Назад» через
callback'и.

## Описание работы

1. `MainActivity`: `NavState` (rememberSaveable + Saver), роутинг `when (top)`;
   все `rememberSaveable`-флаги экранов удалить; стартовая цель —
   `StartDestination.home` (без изменений).
2. Единственный `BackHandler` в корне: приоритет по `BackRouting`
   (drawer → контекст экрана → pop → выход); `LocalDrawerOpen`-костыль убрать
   (его заменяет приоритет drawer).
3. Экраны: `OutlineRoute` (cancelNarrowing как контекстное действие),
   `EditorRoute` (dirty-guard), поиск (источник = предыдущий элемент стека),
   agenda/файлы/настройки/диагностика/capture — по матрице S-026 §8.
4. События `nav.*` сохранить (семантика T-074: один переход на смену экрана).
5. Instrumented-тесты back/drawer (включая починенные T-142) обновить под новую
   структуру без ослабления; компиляция androidTest чиста.

## Acceptance criteria

- AC-1: S-026 AC-3 (нет флагов; роутинг `when(top)`) и AC-4 (instrumented 0
  failures) выполнены.
- AC-2: поведение 1:1 с матрицей §8 — локальная проверка целевыми
  instrumented-тестами; полный E2E — в T-147 (tester).
- AC-3: `MainActivity` ≤ ~250 строк; `assembleDebug` собирается.

## Definition of done

- AC выполнены; обновлён только этот файл задачи (документы — T-147);
  коммиты — не делать.

## Необходимые тесты

- Instrumented: «Назад» при открытой панели; «Назад» в outline с сужением;
  editor dirty-диалог; восстановление стека после пересоздания activity.

## Риски

- Тонкие сценарии «Назад» (M21/M24) сломаются → митигация: матрица §8 +
  E2E 15/15 в T-147 без правок флоу — любой регресс виден.
- Потеря состояния при смерти процесса → SaverTest (T-145) + instrumented
  recreate-тест.

## Зависимости

- От: T-145; на: T-147, T-148 (lifecycle-проводка наблюдателя).

## Оценка сложности

L

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/MainActivity.kt`
- `app/src/main/java/com/example/andromacs/ui/navigation/DrawerHost.kt`
- `app/src/main/java/com/example/andromacs/feature/{outline,editor,search,agenda,files,settings,diagnostics,capture}/*Route*` (BackHandler-части)
- `app/src/androidTest/...` (back/drawer-тесты)

## Запреты

- НЕ менять UI/визуальную часть экранов; НЕ добавлять зависимости; НЕ запускать
  Maestro (это T-147/tester); НЕ править STATE/BACKLOG/CHANGELOG; НЕ коммитить.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-14 | Создано (S-026 accepted) |
| 2026-11-14 | Миграция выполнена: `MainActivity` — только Activity/ViewModel/lifecycle (84 строки); корневая композиция с `NavState` (rememberSaveable + `NavStateSaver`), роутинг `when (navState.top)`, панель и единственный `NavigationBackHandler` — в новом `ui/AppRoot.kt`. Удалены все экранные `rememberSaveable`-флаги и распределённые `BackHandler` экранов; `LocalDrawerOpen` удалён из `DrawerHost`. Контекст экрана («Назад») передаётся диспетчеру через `ScreenBackGuard` (editor — dirty/конфликт, outline — активное сужение). `OutlineScreenTest.systemBack_*` переведён на настоящий диспетчер (без ослабления ассертов). Проверки: `:app:testDebugUnitTest` 317/0, `:app:compileDebugAndroidTestKotlin`, `:app:assembleDebug` — SUCCESS. |
| 2026-11-14 | Правки по ревью primary: `openAgenda()` вынесен в `ui/navigation/NavTransitions.kt` и исправлен (else-ветка — `push`, а не `replaceAll`: «повестка с экрана файлов → „Назад“ → файлы», S-026 §8/M24); добавлены 8 JVM-тестов переходов; подмена корня при смене `homeScreen` схлопывает смежный дубль (`[Files, Agenda]` → `[Agenda]`); удалены мёртвые `DrawerBackPolicy`/`DrawerBackAction` и их тест. Проверки: `:app:testDebugUnitTest` 321/0 (включая `NavTransitionsTest` 8/0), `:app:compileDebugAndroidTestKotlin`, `:app:assembleDebug` — SUCCESS. |

## Отклонения и решения (T-146)

1. **Новые файлы** (владение `ui/navigation`/`ui`):
   - `ui/navigation/BackDispatcher.kt` — `ScreenBackGuard` (мост «экран →
     диспетчер») и `NavigationBackHandler` (единственный `BackHandler`, поверх
     чистой `BackRouting`). Нужен, чтобы экранные обработчики удалить, а
     контекстные действия оставить.
   - `ui/AppRoot.kt` — корневая композиция со стеком, панелью, диспетчером и
     `when (navState.top)`. Вынесено из `MainActivity` ради AC-3
     (`MainActivity` ≤ 250 строк): сама Activity — 84 строки.
   - `ui/navigation/NavTransitions.kt` — `NavState.openAgenda()` (переход
     «Повестка» из панели) вынесен из `AppRoot` в тестируемую чистую функцию;
     `NavTransitionsTest` (8 тестов) покрывает все ветки.
2. **1:1-инварианты, проверенные по коду** (без изменения поведения):
   открытие файла из панели/с экрана файлов начинает новую ветку
   `[домашний, Outline]` (раньше сбрасывались все флаги — «Назад» вёл на
   домашний экран, а не на экран файлов); «Файлы» из панели при открытом
   поиске встаёт **под** поиск (флаг `searching` оставался включённым).
3. **«Повестка» из панели** (`NavState.openAgenda()`): повторный вызов при
   `top == Agenda` — no-op; открытый поиск снимается; поверх любого экрана
   (файл, «Файлы .org», прочее) повестка кладётся в стек (`push`) — «Назад»
   возвращает на предыдущий экран, в том числе «повестка с экрана файлов →
   „Назад“ → экран файлов» (S-026 §8, M24). Раньше else-ветка делала
   `replaceAll(Agenda)`, что нарушало эту строку матрицы.
4. **Поиск**: `currentFilePath` берётся из `Screen.Search.returnPath`
   (эквивалент прежнего `openedFilePath` при открытии из outline; для поиска с
   экрана файлов остаётся `null`, как и раньше).
5. **Журнал**: `nav.*` — без изменений (одна запись на смену экрана). События
   `ui.*.back` системной кнопки, которые писали обработчики экранов
   (`agenda/outline/search/editor/properties/refile`), пишет диспетчер в
   `AppRoot` — имена сохранены.
6. **`DrawerBackPolicy`** (и `DrawerBackAction`) удалены вместе с
   `DrawerBackPolicyTest`: после переноса «Назад» в `BackRouting` класс нигде
   не использовался (`grep -rn "DrawerBackPolicy\|DrawerBackAction"` пуст).
7. **Динамический корень стека**: при смене `homeScreen` корень подменяется, и
   смежный дубль схлопывается — `[Files, Agenda]` + «папка вылечилась» →
   `[Agenda]` (уточнение к прежнему deviation #3: без этого в стеке оставался
   `[Agenda, Agenda]`).
8. **Инструментальные тесты**: `OutlineScreenTest.systemBack_*` теперь
   собирает `NavState` + `NavigationBackHandler` + `ScreenBackGuard` — те же
   ассерты (первое «Назад» снимает сужение, второе выходит из файла).
