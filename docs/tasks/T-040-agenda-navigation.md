# T-040: Навигация, обновление и закрытие M6 (M6)

- **ID:** T-040
- **Статус:** done (JVM/VM-код написан; Compose/Room/WorkManager не проверялись — нет SDK)
- **Milestone:** M6
- **Связь со спецификацией:** S-007

## Контекст

Agenda должна открываться из списка, вести к заголовку и обновляться после sync/save.
Это последняя задача M6.

## Что сделано (2026-10-29)

### Автообновление

- `AgendaViewModel.scheduleRefresh()` — debounce 350 мс, отменяет предыдущий
  debounce-Job; `refresh()` отменяет предыдущий load-Job.
- `AgendaRoute` подписан на:
  - `IndexStatusStore.status` — только завершённые проходы (`!running`);
  - `MirrorStatusStore.status` — после foreground/background sync.
- `SafSavePipeline.onIndexInvalidated` уже ставит `IndexWorker`; его финальный
  `IndexStatus` вызывает refresh. Capture и save попадают в тот же путь.
- Начальные значения StateFlow отбрасываются (`drop(1)`), чтобы вход не делал двойной
  запрос; debounce склеивает sync→index серию.

### Навигация (код-ревью)

- Files → Agenda → Outline → Editor:
  - Agenda item передаёт `filePath + startLine` → Outline с `openAtLine`;
  - Back из Outline возвращает в Agenda (`openedFromAgenda`), из Agenda — в Files;
  - Editor Back возвращает в Outline, затем Agenda;
  - Search/Agenda/Files флаги взаимоисключаются при входе.
- Найденных поломок back stack нет; состояние сохраняется в `rememberSaveable`.
- `AgendaScreenTest`/`AgendaViewModelTest` — заготовки; device-проверка не выполнялась.

### Тесты

- JVM pure: новых parser-тестов в T-040 нет; T-037…T-039 покрывают даты/выборку/режимы
  (parser 157).
- App (написаны, **не запускались**): `AgendaViewModelTest` +1 (debounce), всего 5;
  `AgendaScreenTest` 5; `FolderSetupScreenTest` 13.
- `:core:io` 200, `:core:editor` 41; `./scripts/check.sh` ✅ (Android SKIP).

## Acceptance criteria

- AC-1: Agenda открывается из Files, возврат работает — ✅ код/ревью; UI unverified.
- AC-2: Клик открывает Outline на `startLine`, back stack не сломан — ✅ код; UI unverified.
- AC-3: После sync/save agenda обновляется автоматически — ✅ подписки/debounce; WorkManager
  unverified.
- AC-4: Пустой/ошибочный индекс объясняется — ✅ `AgendaState`/UI; Room unverified.

## Definition of done

- docs/10/S-007/roadmap/STATE/BACKLOG/CHANGELOG обновлены; M6 закрыт с оговоркой.
- Дерево чистое; новых зависимостей нет.

## Необходимые тесты

- JVM: debounce/refresh — заготовка VM (5), не запускалась.
- instrumented: Files → Agenda → item → Outline — заготовки, не запускались.
- SDK/device: Room/WorkManager/Compose — вручную.

## Риски

- App/Compose/Room/WorkManager не компилировались; автообновление и back stack выявит
  первый SDK-прогон.
- Sync публикует статус до завершения индексации: возможен промежуточный refresh
  (debounce смягчает, но не исключает).
- AgendaViewModel activity-scoped; `scheduleRefresh` может выполниться после ухода с
  экрана (безвредно, но лишний запрос).
- Таймзона/локальная дата не проверялись.

## Зависимости

От: T-039. На: M6 закрытие.

## Оценка сложности

M

## Затронутые файлы

- `app/.../feature/agenda/{AgendaViewModel,AgendaScreen}.kt`
- `app/.../MainActivity.kt`, `core/mirror/MirrorStatusStore` (использование)
- app tests, docs/10/S-007/STATE/BACKLOG/CHANGELOG/roadmap

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M6 по S-007) |
| 2026-10-29 | Реализовано: debounce-refresh по Index/Mirror status, проверка back stack, VM-тест debounce; M6 закрыт с оговоркой. |
