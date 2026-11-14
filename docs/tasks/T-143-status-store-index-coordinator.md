# T-143: StatusStore<T> + IndexCoordinator — единый путь пересборки индекса

- **ID:** T-143
- **Статус:** `todo`
- **Milestone:** M31
- **Связь со спецификацией:** [S-025](../specs/S-025-unified-index-pipeline.md)
  (accepted) — FR-1…FR-5, FR-7
- **Обоснование выбора движка (ADR-0017 §4):** не применимо — инфраструктура
  индексации, Org-семантика не меняется; Emacs не участвует.

## Контекст

Два пути пересборки индекса (WorkManager `IndexWorker` + прямая корутина
`AppContainer.indexInvalidated()`, T-129) дублируют логику и дают двойной
`perf.index.pass` на одно сохранение. `MirrorStatusStore`/`IndexStatusStore` —
копии одного шаблона. Спека: S-025.

## Описание работы

1. `app/.../core/common/StatusStore.kt` — generic-хранилище
   (`MutableStateFlow` + `flow`/`publish`/`clear`); `MirrorStatusStore` и
   `IndexStatusStore` перевести на него **с сохранением публичного API**
   (подписки `AgendaViewModel`, `FolderSetupViewModel` не меняются).
2. `app/.../core/index/IndexCoordinator.kt` — единственная точка прохода:
   `invalidate(reason)` (applicationScope), коалисинг (pending-флаг: ≤ 1
   дополнительный проход), исполнение под `mirrorMutex`, публикация
   `IndexStatus` и `perf.index.pass` — только отсюда.
3. Делегирование: `IndexWorker` → координатор (свою копию прохода удалить);
   `AppContainer.indexInvalidated()` → `coordinator.invalidate("save")`;
   хук `SafSavePipeline.onIndexInvalidated` и сброс при смене TODO-набора
   (T-120) — через координатор.
4. Тесты: `IndexCoordinatorTest` (коалисинг, ошибка→статус, порядок),
   `StatusStoreTest`; существующие `AgendaViewModelTest`/`AgendaEditChainTest` —
   без ослабления ассертов.

## Acceptance criteria

- AC-1: S-025 AC-1…AC-3 выполнены (один путь; коалисинг доказан тестом;
  существующие тесты зелёные).
- AC-2: `perf.index.pass` публикуется только координатором (grep — единственная
  точка); на один save — один проход.
- AC-3: публичный API статус-сторов сохранён (VM-подписки не правятся).
- AC-4: `:app:testDebugUnitTest` зелёный; `assembleDebug` собирается.

## Definition of done

- AC выполнены; обновлён только этот файл задачи (STATE/BACKLOG/CHANGELOG
  консолидирует primary — параллельно идёт T-142); коммиты — не делать.

## Необходимые тесты

- Robolectric/unit: IndexCoordinatorTest (≥ 4), StatusStoreTest (≥ 2),
  AgendaEditChainTest (переиспользовать обвязку) — зелёные.

## Риски

- Сломать доставку «проход завершён» в activity-scoped `AgendaViewModel`
  (M27) → митигация: AC-3 + `AgendaViewModelTest` без изменений.
- Гонка pending/running → митигация: TC-1 + mutex.

## Зависимости

- От: — (желательно после M30); на: T-144 (регресс/закрытие), T-148 (S-027).

## Оценка сложности

M

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/core/common/StatusStore.kt` (новый)
- `app/src/main/java/com/example/andromacs/core/index/{IndexCoordinator.kt (новый), IndexWorker.kt, IndexStatus.kt}`
- `app/src/main/java/com/example/andromacs/core/mirror/MirrorStatusStore.kt`
- `app/src/main/java/com/example/andromacs/app/AppContainer.kt`
- `app/src/test/java/com/example/andromacs/core/{common/IndexCoordinatorTest…}` (новые)

## Запреты

- НЕ трогать `MainActivity` (кроме неизбежного — согласовать с primary);
  НЕ запускать Maestro/полный `check.sh` (это T-144/tester); НЕ менять имена
  событий журнала; НЕ править STATE/BACKLOG/CHANGELOG; НЕ коммитить.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-14 | Создано (S-025 accepted) |
