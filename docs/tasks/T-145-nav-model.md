# T-145: Навигационная модель: Screen/NavState/BackRouting + JVM-тесты

- **ID:** T-145
- **Статус:** `todo`
- **Milestone:** M32
- **Связь со спецификацией:** [S-026](../specs/S-026-typed-navigation-stack.md)
  — FR-1…FR-3; [ADR-0019](../adr/0019-typed-navigation-stack.md)
- **Обоснование выбора движка (ADR-0017 §4):** не применимо — навигация,
  Org-семантика не меняется; Emacs не участвует.

## Контекст

Первый шаг миграции с ~20 флагов `MainActivity` на typed-стек: чистая модель
без подключения к UI (UI — T-146).

## Описание работы

1. Инвентаризация целей: выписать из текущего `when`/флагов `MainActivity`
   полный перечень экранов и их параметров → `sealed interface Screen`
   (`app/.../ui/navigation/Screen.kt`).
2. `NavState` — стек (push/pop/replace/top), `Saver` для `rememberSaveable`
   (параметры — примитивы/saveable), восстановление после смерти процесса.
3. `BackRouting` — чистая функция приоритета «Назад» (S-026 FR-3):
   drawer → контекстное действие экрана (enum-результат: CloseDrawer /
   HandledByScreen / Pop / ExitApp).
4. JVM-тесты на всю матрицу S-026 §8 (≥ 12) + Saver round-trip.
5. UI не подключать — `MainActivity` не трогать.

## Acceptance criteria

- AC-1: S-026 AC-2 (тесты матрицы) и AC-6 (Saver round-trip) выполнены.
- AC-2: новые файлы компилируются в `:app`; существующий код не изменён.
- AC-3: `:app:testDebugUnitTest` зелёный (старые тесты не сломаны).

## Definition of done

- AC выполнены; обновлён только этот файл задачи (STATE/BACKLOG/CHANGELOG —
  в T-147 при закрытии M32); коммиты — не делать.

## Необходимые тесты

- JVM: NavStateTest, BackRoutingTest (матрица §8), SaverTest.

## Риски

- Перечень экранов неполон → митигация: инвентаризация по `when` и всем
  `rememberSaveable` флагам, список в истории задачи.

## Зависимости

- От: T-144 (M31 закрыт — не параллельно по AppContainer); на: T-146.

## Оценка сложности

M

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/ui/navigation/{Screen.kt, NavState.kt, BackRouting.kt}` (новые)
- `app/src/test/java/com/example/andromacs/ui/navigation/*Test.kt` (новые)

## Запреты

- НЕ трогать `MainActivity`, экраны, `DrawerHost`; НЕ добавлять зависимости;
  НЕ запускать Maestro; НЕ править STATE/BACKLOG/CHANGELOG; НЕ коммитить.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-14 | Создано (S-026 accepted) |
