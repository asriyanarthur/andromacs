# R-REVIEW-IND: T-384 Editor-only cutover

**Вердикт: FAIL — 0 blocker / 1 major / 2 minor.**

Проверены только `build/review-t384/full.patch` (включая обновление патча во время ревью), S-066, T-383 и T-384. Код не изменялся. В обновлённом diff учтены сброс opening-focus при `releaseBuffer()`, подавление старого focus при ordinary reopen после ошибки и новые тесты `EditorInitialFocusTest`; они не закрывают находки ниже.

## Major

### M-1 — `forceCleanReload` теряется именно на межэкранном возврате

`EditorRoute` сравнивает `refreshKey` с `previousRefreshKey`, хранящимся в обычном `remember`. `AppRoot` показывает только верхний route, поэтому при входе в Properties/Refile/Versions EditorRoute выходит из composition и это значение уничтожается. Обработчики результата затем делают `pop()` и увеличивают `editorRefresh`. При новом composition `previousRefreshKey` сразу инициализируется уже новым `refreshKey`; сравнение даёт `false`. При неизменной mirror revision `EditorViewModel.loadOnEnter()` поэтому не перечитывает clean buffer.

Новые JVM-тесты вызывают `loadOnEnter(forceCleanReload = true)` напрямую и не проходят через реальную навигацию, поэтому не обнаруживают разрыв. Это оставляет stale clean buffer после known cross-screen write и не выполняет обязательный same-revision guard T-384.

**Тест-репродьюсер (instrumented, через AppRoot/Route, не прямой вызов VM):** `crossScreenWrite_sameRevision_reloadsCleanEditorAfterPop`.

1. Открыть Editor с fake repository: `text="* Old\n"`, `revision=5`; дождаться первой загрузки.
2. Открыть Properties или Refile поверх редактора (EditorRoute должен реально уйти из composition).
3. Изменить fake source на `"* New\n"`, оставив `revision=5`; завершить штатный `onSaved`/`onMoved`, который выполняет `pop()` и `editorRefresh += 1`.
4. Дождаться возврата Editor и проверить `repository.loads == 2` и текст `"* New\n"`.

Фактически по diff: `loads == 1`, остаётся `"* Old\n"`, поскольку новый `previousRefreshKey` равен пришедшему ключу. Отдельно оставить аналогичный dirty-сценарий: dirty text обязан остаться и второй загрузки быть не должно.

## Minor

### m-1 — Ordinary reopen после failed focused open всё ещё replay-ит старый `pendingJumpLine`

В ветке `loaded == null` обновлённый `loadOnEnter()` очищает/поглощает только focus intent. `pendingJumpLine` при `startLine == null` не сбрасывается. Поэтому снятие focus после ошибки не отменяет связанный старый прыжок к строке.

Добавленный тест `ordinary reopen does not replay a focus pending under a failed load` начинает с `vm.load()`, а не с `loadOnEnter(startLine = 2, initialFocus = true)`, поэтому вообще не заполняет `pendingJumpLine` и не проверяет этот остаток.

**Тест-репродьюсер:** `ordinaryReopenAfterFailedFocusedOpen_clearsBothFocusAndJump`.

1. Создать VM с `initialStartLine=2`, `initialFocus=true` и repository, который один раз возвращает `READ_ERROR`.
2. Вызвать `loadOnEnter(startLine=2, initialFocus=true)`, дождаться Error: оба pending intent установлены.
3. Вызвать ordinary `loadOnEnter()` без строки, дождаться успешной загрузки.
4. Проверить не только отсутствие narrowing, но и обычную стартовую позицию caret/window: никакого jump на line 2 быть не должно.

По текущему diff focus подавлен, а старый `pendingJumpLine=2` применяется при успешной загрузке. Ошибки данных нет, но после сбоя ordinary navigation ведёт на уже отменённую цель.

### m-2 — Path-only Saver принимает legacy `path,lastView` пары как имена файлов

Новый `BufferListSaver.restore` принимает любой список строк. Сохранённое прежней версией состояние уже состоит из строк вида `path, "OUTLINE"|"EDITOR"`; теперь view-токены становятся самостоятельными `BufferEntry`. Это создаёт фантомные файловые буферы и может вытеснить настоящие записи по capacity при восстановлении после обновления/process restore.

**Тест-репродьюсер (JVM):**

```kotlin
val restored = BufferListSaver.restore(
    listOf("a.org", "OUTLINE", "b.org", "EDITOR"),
)
```

Ожидание: legacy input либо явно мигрируется в `[a.org,b.org]`, либо безопасно отклоняется (`null`). Фактически: `[a.org, OUTLINE, b.org, EDITOR]`; `BufferNavigation.screenOf(BufferEntry("OUTLINE"))` затем возвращает `Screen.Editor("OUTLINE")`. Добавить этот regression case в `BufferRegistryTest` вместо текущей проверки только нового path-only формата.

## Остальная проверка

Дополнительных blocker-дефектов записи/потери данных в рассмотренном diff не найдено: пять временных M-x refusals не вызывают write-path; Occur по-прежнему использует живой EditorBuffer, а file-only тесты сначала освобождают live source. Удалённые Outline-only tests/flows соответствуют перечням T-383 D/E; удаления editor characterization ради маскировки регресса в diff не обнаружено. Эти наблюдения не смягчают M-1: обязательный reload guard не работает на фактическом navigation path.
