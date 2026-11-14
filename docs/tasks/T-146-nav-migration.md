# T-146: Миграция MainActivity и экранов на typed-стек

- **ID:** T-146
- **Статус:** `todo`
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
