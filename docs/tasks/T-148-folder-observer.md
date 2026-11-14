# T-148: FolderObserver — ContentObserver на папке пользователя

- **ID:** T-148
- **Статус:** `done` (2026-11-14 — реализовано; 12 новых тестов, `:app:testDebugUnitTest`
  333/0 failures, `assembleDebug` зелёный; эмулятор/E2E — T-149)
- **Milestone:** M33
- **Связь со спецификацией:** [S-027](../specs/S-027-saf-content-observer.md)
  — FR-1…FR-5
- **Обоснование выбора движка (ADR-0017 §4):** не применимо — файловая
  инфраструктура; Emacs не участвует.

## Контекст

Внешняя правка файла при открытом приложении не видна до сверки (M26).
Добавляем `ContentObserver` как ускоритель; поллинг сохраняется целиком.

## Описание работы

1. `app/.../core/mirror/FolderObserver.kt`: регистрация на tree URI
   (`notifyForDescendants = true`) в onStart при выбранной/доступной папке;
   unregister в onStop и при смене/очистке/недоступности папки;
   `SecurityException` → warning в журнал, работа без наблюдателя.
2. Debounce 2 с + коалисинг серии → вызов существующего
   `FolderSetupViewModel.syncInBackground()` (путь T-128; индекс — через
   `IndexCoordinator` S-025).
3. Журнал: `mirror.observer.registered/.unregistered/.changed` (одно changed
   на debounce-окно).
4. Проводка в lifecycle `MainActivity` (после S-026) и `AppContainer`.
5. Тесты: Robolectric (регистрация/unregister по lifecycle), unit (debounce —
   серия onChange → один trigger; SecurityException → warning без падения).

## Acceptance criteria

- AC-1: S-027 AC-2, AC-3 выполнены (тестами).
- AC-2: поллинг-пути не изменены — `FolderSetupViewModelTest` и связанные
  зелёные без правок.
- AC-3: нет утечек: unregister на onStop/смене папки/недоступности (тест).
- AC-4: `:app:testDebugUnitTest` зелёный; `assembleDebug` собирается.

## Definition of done

- AC выполнены; обновлён только этот файл задачи (документы — T-149);
  коммиты — не делать.

## Необходимые тесты

- Robolectric: FolderObserverLifecycleTest; unit: debounce/коалисинг,
  SecurityException.

## Риски

- Провайдер не шлёт уведомления (DocumentsUI на эмуляторе) → фича
  деградирует в no-op; проверяется в T-149, фиксируется в OQ-044.
- Шторм уведомлений при массовом копировании → debounce + коалисинг + mutex.

## Зависимости

- От: T-147 (M32 — новая MainActivity), T-143 (координатор); на: T-149.

## Оценка сложности

M

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/core/mirror/FolderObserver.kt` (новый)
- `app/src/main/java/com/example/andromacs/MainActivity.kt` (lifecycle-проводка)
- `app/src/main/java/com/example/andromacs/app/AppContainer.kt`
- `app/src/test/java/com/example/andromacs/core/mirror/*` (новые)

## Запреты

- НЕ менять периодический/onStart/ручной sync; НЕ добавлять разрешения и
  настройки-переключатели; НЕ запускать Maestro (это T-149/tester); НЕ править
  STATE/BACKLOG/CHANGELOG/OPEN-QUESTIONS; НЕ коммитить.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-14 | Создано (S-027 accepted) |
| 2026-11-14 | Реализовано: `FolderObserver` (+`ContentObserverRegistrar`), проводка `MainActivity`/`AppContainer`, тесты `FolderObserverLifecycleTest` (8) и `FolderObserverDebounceTest` (4); `:app:testDebugUnitTest` 333/0, `assembleDebug` зелёный. Отклонение: `syncInBackground(force = false)` — наблюдатель передаёт `force = true`, чтобы 30-секундная пауза T-128 не теряла внешнюю правку в первые секунды (S-027 AC-1); поллинг-вызовы не изменены (default) |
