# Независимое ревью пакета M86 (S-065 occur-edit-mode)

- **Дата:** 2026-12-11
- **Ревьюер:** независимый, свежий контекст (R-REVIEW-IND, docs/15-agent-workflow.md
  § «Роли и исполнение»); историю реализации и объяснения автора не читал,
  у автора не запрашивал.
- **Диапазон:** коммиты `ad7002a` (T-366 — ядро), `11c8ac5` (T-367 — клавиши/UI/ввод),
  `d00779e` (T-368 — apply).
- **Метод:** статический анализ кода, тестов и diff. Сборки/тесты не запускались;
  код не правился. Shell в сессии ревьюера недоступен — git не вызывался, номера
  строк даны по текущему рабочему дереву (в нём есть коммиты после `d00779e`,
  например перф-проба T-369 в `OccurScreenTest`); затронутые diff-ом файлы
  сверены с HEAD — содержимое совпадает.

## Вход

| # | Материал | Что использовано |
|---|---|---|
| 1 | `docs/specs/S-065-occur-edit-mode.md` | FR-1…FR-8, §8 edge cases, §10 Performance, §13 AC-1…AC-7, §14 TC-1…TC-7 |
| 2 | `docs/adr/0026-occur-edit-batch-apply.md` | эталон Emacs 31.1 `replace.el`, отступления §Decision |
| 3 | `build/review-m86/contracts.md` | contract-разделы T-366/T-367/T-368; «Уточнения контракта» проверялись на обоснованность (см. §2.3), как данность не принимались |
| 4 | `build/review-m86/diff-T366-ad7002a.patch` | `OccurEditState.kt`, `OccurEditApplyPlanTest`, `OccurEditStateTest`, `core/editor/build.gradle.kts` |
| 5 | `build/review-m86/diff-T367-11c8ac5.patch` | режим OCCUR_EDIT, `OccurScreen/ViewModel`, `KeyHost*`, `KeyNormalizer/Keymap/Layouts`, тесты |
| 6 | `build/review-m86/diff-T368-d00779e.patch` | `OccurEditApplier`, apply в `OccurViewModel/Screen`, `EditorViewModel`, `BufferRegistry`, `MxCommands`, wiring, тесты |
| 7 | `docs/adr/0009-pure-jvm-core-modules.md` | оценка зависимости `:core:editor → :core:parser` |
| 8 | текущие файлы HEAD (read-only) | `EditorBuffer`, `ListBuffer`, `OccurScan`, `OccurLauncher`, `OccurNavigation`, `BufferRegistry`, `EditorViewModel/Screen`, `OutlineScreen`, `KeyHost/KeyHostView`, `KeyNormalizer`, `ModifierMachine`, `AndroidKeys`, `SavePipeline`, `SafSavePipeline`, `MirrorPlanningRepository`, `MirrorOutlineDocumentRepository`, `EditorDocumentRepository`, `BufferRowVisuals` |

Не читалось (запрещено): `docs/HANDOFF.md`, `docs/STATE.md`, `docs/BACKLOG.md`, полные
`docs/tasks/T-366…T-369`, `docs/testing-timings.md`, `CHANGELOG.md`, прочие отчёты
`docs/reviews/`.

---

## 1. Итоговая оценка

### 1.1 По FR

| FR | Вердикт | Комментарий (код / тест) |
|---|---|---|
| FR-1 Вход/выход и клавиши | соответствует | `occurKeymap`/`occurEditKeymap` (`OccurScreen.kt:1535-1637`): read-only `e` → edit, `C-c C-c` → goto, `C-c C-k` в read-only не связан; в OCCUR_EDIT — cease/abort/`C-g` от root, `RET`/`DEL`, прочие хорды Unbound. Родитель edit-карты — root, голые `n/p/e/r` — текст. M-x-квартет в `MxCommands.forOccur()` (`MxCommands.kt`, OCCUR-only), паритет — `OccurKeymapParityTest` (полный перебор, mode-зависимый `C-c C-c`, мутационный контроль стража). Команда вне режима — no-op + сообщение (`OccurScreen.kt:628-668, 741-747`). |
| FR-2 Модель правок | соответствует, с замечаниями | `OccurEditState.kt`: immutable, dirty по содержимому, обрезка по первый `\n` (и `\r`), no-join, клампы point (`OccurEditStateTest`, TC-1). `ListBuffer` не менялся. Пересборка буфера из `editState.texts` (`OccurScreen.kt:467-469`). Замечания: удаление/вставка по UTF-16-единице режет суррогатные пары (находка 2); mark в редактируемой строке не сдвигается (находка 4). |
| FR-3 Ввод | соответствует, с ограничением | Коммиты — перехват целого коммита (`KeyHost.kt:141-147`, `KeyHostView.kt:186-193`), key-события — hook Unbound (`KeyHost.kt:179-183`) + `selfInsertChar`; find-панель ищет по `editState.texts` (`OccurScreen.kt:354-355`). `setComposingText` поглощён. Ограничение: для аппаратных key-событий символ берётся из US-таблицы `Layouts.charFor` (находка 9). |
| FR-4 Рендер | соответствует | Отредактированный текст + курсор-спан, dirty-маркер «●» (`occur-edit-row-<line>`), modeline `occur-edit-indicator`, подсказка `occur-edit-hint` (`OccurScreen.kt:1106-1120, 1153-1154, 1457-1469`). Косметика: спаны снапшота в edit-режиме не пересчитываются (находка 10). Читаемость light/dark статически не проверяема (T-369). |
| FR-5 Apply | **частично** | Порядок токен → guard → freshness/CAS соблюдён (`OccurEditApplier.kt:173-271`), all-or-nothing, одна запись/одна правка, одна undo-запись (`EditorViewModel.kt:1239-1259`), `editCount` растёт на все 8 путей публикации содержимого и не растёт на save (441-444, 3435-3443, 3529-3537), метаданные после успеха обновляются, отказ → read-only + сообщение + перескан + журнал. **Не соответствует:** резолв цели для чистого буфера, сохранённого после загрузки, — ложный «буфер отстал» (находка 1); токен buffer-path не работает для снапшотов не-EDITOR-скана (находка 3). |
| FR-6 Abort | соответствует | `abortEdit` (`OccurViewModel.kt:193-203`): отброс, источник не тронут, журнал `ui.occur.edit_abort discarded=N`. Замечание: abort в полёте показывает «Правки отброшены» (находка 5). |
| FR-7 Lifecycle | соответствует | Коллектор идентичности снапшота (`OccurViewModel.kt:154-161`), `DisposableEffect` + `isChangingConfigurations` (`OccurScreen.kt:203-209`), состояние в VM (поворот сохраняет). Гонки: «висячее» уведомление после ухода (находка 6), дрейф point после abort/отказа (находка 7). |
| FR-8 Тест-хук | соответствует | Instrumented-тесты подают клавиши только через `performKeyInput`/`performImeText`. |

### 1.2 По AC

- **AC-1** — соответствует (кроме не-BMP символов: находка 2): `OccurScreenTest`
  `editMode_eEnters_modelineAndHint`, `editMode_imeCommitInsertsAtPoint_dirtyMarkerAndCount`,
  `editMode_hardwareBareLettersAreText_notMotions`, `editMode_newlineTruncated_backspaceNoJoin`.
- **AC-2** — **нарушается в распространённом состоянии** «буфер сохраняли после загрузки»:
  файл пишется напрямую вместо правки открытого буфера, буфер не dirty, undo пакета
  недоступно (находка 1Б). В состоянии «буфер не сохраняли/не грязный» — соответствует
  (`OccurScreenTest.editMode_ceaseAppliesToTheEditorBuffer_undoReturnsTheWholePackage`,
  `OccurEditApplierTest`:320-357, 414-445, `EditorViewModelOccurApplyTest`:118-215).
  Спаны/метаданные/повторный цикл — соответствуют.
- **AC-3** — соответствует (`OccurScreenTest.editMode_abortDiscardsAndExits`,
  `editMode_newOccurWithDifferentQuery_discardsEdits`, `editMode_leaveAndReturn_discardsEdits`).
- **AC-4** — соответствует для stale/изменённой строки/недоступного источника
  (`OccurScreenTest.editMode_ceaseRefusedWhenTheSourceChanged_rescansAndExits`,
  `editMode_ceaseWithoutAFileSource_refusesAndExits`; `OccurViewModelTest`:579-668).
  Оговорки по «без частичной записи» и «данные вне dirty-строк сохранены»: находки 11, 12.
- **AC-5** — соответствует (`OccurKeymapParityTest`, `MxCommandsTest`,
  `OccurScreenTest.occurMx_editCommands_enterAbortAndWrongModeIsANoOp`, `readOnly_mxGotoOccurrence_jumpsToTheSourceLine`).
  Остальные поверхности: hooks `KeyHostController` по умолчанию `null`, поля
  `OccurSnapshot` аддитивны, `publishEdited` сохраняет прежние публикации.
- **AC-6, AC-7** — гейт T-369 (Maestro, visual, перф, dogfood) вне диапазона ревью;
  JVM/instrumented часть в диапазоне есть.

### 1.3 Приватность

Соответствует. Запрос occur нигде не логируется (`OccurViewModel.rescan`, `OccurEditApplier`
не пишут журнал с содержимым); `ui.occur.edit_apply applied=N|refused=<token>`,
`ui.occur.edit_abort discarded=N`, `ui.occur.key command=…`, `ui.mx.command id=…` —
только счётчики/имена. Self-insert не журналируется. Наблюдение (не дефект):
`RET`/`DEL` — именованные команды, поэтому каждое нажатие (включая автоповтор DEL)
пишет `ui.occur.key command=delete-backward-char` — без содержимого, но много записей.

### 1.4 Зависимости

`:core:editor` получил `implementation(project(":core:parser"))` (`core/editor/build.gradle.kts:23`).
Оба модуля — `kotlin.jvm`, без Android-зависимостей; `:core:parser` не зависит от
`:core:editor` — цикла нет. ADR-0009 соблюдён, `:core:editor` остаётся чистым JVM.
Формулировка спеки «новых зависимостей нет» относится к внешним библиотекам —
внутримодульное ребро допустимо, но его стоит отразить в спеке (док-правка, не считается находкой).

---

## 2. Находки

Условные пометки: **[уточнение]** — следствие «уточнения контракта» автора;
**[гипотеза]** — вывод из статического чтения, не подтверждённый прогоном.

### 2.1 Major

#### 1. Чистый буфер, сохранённый после загрузки, ошибочно считается «отстающим» — пакет уходит в файл или ложно отклоняется как «источник недоступен»  · major · **[уточнение T-368 №1]**

**Где:** `app/src/main/java/com/example/andromacs/feature/occur/OccurEditApplier.kt:185-194`,
`app/src/main/java/com/example/andromacs/feature/editor/EditorViewModel.kt:409, 416, 498-500, 3435-3443, 3529-3537`.

```kotlin
val bufferRevision = editor?.loadedMirrorRevision
val behind = loaded != null &&
    !loaded.buffer.isDirty &&
    bufferRevision != null &&
    currentRevision != null &&
    bufferRevision != currentRevision
if (editor != null && loaded != null && !behind) {
    return applyToBuffer(snapshot, edits, editor)
}
return applyToFile(snapshot, edits)
```

**Что не так.** `loadedMirrorRevision` — это `loadedRevision`, который присваивается
только в `load()` (`EditorViewModel.kt:498-500`). Успешный `save()` (3435-3443) и
`applyConflictOutcome(MineSaved)` (3529-3537) поднимают ревизию манифеста, но
`loadedRevision` не обновляют — до следующего входа на экран редактора он остаётся
равным ревизии **до** сохранения. Поэтому чистый буфер, только что записанный в файл
(содержимое буфера == содержимое файла), проходит проверку `bufferRevision != currentRevision`
и объявляется «отстающим». Само правило из уточнения №1 (не править чистый буфер, который
отстаёт от зеркала) разумно; ошибочна реализация на устаревающем значении.

**Сценарий Б (основной поток спеки §4.1):** открыть файл в редакторе → править →
`C-x C-s` (ревизия R0→R1, `loadedRevision` остаётся R0) → `M-x occur` из этого же
редактора (чистый скан: `sourceRevision = R1`) → `e` → правки → `C-c C-c`.
Факт: `behind = true` → `applyToFile` → **файл записан**, буфер не dirty, undo пакета
нет. Ожидание (FR-5, ADR-0026 п.2, AC-2): «открытый буфер редактора для sourcePath →
правки применяются к его EditorBuffer, буфер dirty, запись в файл — обычным
сохранлением редактора; файл не пишется». Достаточно одного сохранения с момента
загрузки (и до следующего входа на экран редактора, где `loadOnEnter` перезагрузит
чистый буфер) — и буферный путь не используется.

**Сценарий А (ложный отказ):** occur по грязному редактору (`sourceRevision = null`,
`sourceView = EDITOR`) → с `*Occur*` вернуться в редактор (прыжок/переключение буфера),
сохранить, снова открыть `*Occur*` — без повторного входа в редактор →
`e` → правки → `C-c C-c`. Факт: `behind = true` → `applyToFile` →
`snapshot.sourceRevision == null` → `Refused(SOURCE_UNAVAILABLE)` → сообщение
«Правки отброшены: источник недоступен — откройте файл или повторите occur», пакет
пользователя отброшен, хотя файл открыт в редакторе и чист. Ожидание (FR-5, §8
«dirty-редактор … apply в буфер»): применить в буфер. (Баннер FR-O6 при этом показывается
— но причина отказа всё равно ложная, а после повторного occur по подсказке баннера
вступает сценарий Б.)

**Тест-репродьюсер** (JVM `:app`, `OccurEditApplierTest`; нужны локальные фейки с
подвижной ревизией — существующий `FakeEditorRepository` вернёт константу 5L и дефект не видит):

```kotlin
private class BumpingEditorRepository(private val text: String) : EditorDocumentRepository {
    var revisionValue = 5L
    override suspend fun load(relativePath: String) =
        EditorLoadResult.Loaded(EditorBuffer.fromText(text))
    override suspend fun revision(relativePath: String): Long? = revisionValue
}
private class BumpingSaveRepository(private val repository: BumpingEditorRepository) : EditorSaveRepository {
    override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome {
        repository.revisionValue = 6L            // реальный save поднимает ревизию манифеста
        return SaveOutcome.Saved(SaveSuccess(relativePath, FileFingerprint.of(bytes), revision = 6L, usedFallback = false))
    }
    override suspend fun resolve(conflict: SaveConflict, resolution: ConflictResolution, bytes: ByteArray): ConflictOutcome = error("not used")
}

@Test
fun `clean buffer saved since load is NOT behind - the package goes to the buffer`() = runTest {
    val registry = BufferRegistry()
    val repository = BumpingEditorRepository(sourceLines.joinToString("\n") + "\n")
    val editor = EditorViewModel("home.org", repository, BumpingSaveRepository(repository),
        UnconfinedTestDispatcher(testScheduler), bufferRegistry = registry)
    editor.load(); advanceUntilIdle(); registry.attachEditor("home.org", editor)
    editor.onTextChanged("* Task one EDIT\nbody alpha\n* Task two\nbody beta\n")
    editor.save(); advanceUntilIdle()
    assertFalse(editor.isDirty)
    val store = FakeFileStore(bytes = sourceBytes)

    // occur, запущенный из редактора ПОСЛЕ сохранения: чистый скан на ревизии 6
    val outcome = applier(registry, store)
        .apply(snapshot(view = BufferView.EDITOR, revision = 6L, editCount = editor.editCount), edits, currentRevision = 6L)

    assertTrue((outcome as OccurApplyOutcome.Applied).toBuffer)   // ФАКТ: toBuffer = false
    assertEquals(0, store.writes)                                  // ФАКТ: 1 (файл записан)
    assertTrue(editor.isDirty)                                     // ФАКТ: false
}

@Test
fun `dirty scan whose buffer was saved before the apply is not refused as unavailable`() = runTest {
    // …тот же arrange; scan взят ПОКА буфер грязный:
    val scan = snapshot(view = BufferView.EDITOR, revision = null, editCount = editor.editCount)
    editor.save(); advanceUntilIdle()                              // ревизия 5 → 6

    val outcome = applier(registry, FakeFileStore(bytes = sourceBytes)).apply(scan, edits, currentRevision = 6L)

    assertTrue((outcome as OccurApplyOutcome.Applied).toBuffer)   // ФАКТ: Refused(SOURCE_UNAVAILABLE)
}
```

**Фикс.** Либо обновлять `loadedRevision = outcome.result.revision` при успешном
`save()`/`MineSaved` (содержимое в полёте не менялось — `SaveSuccess.revision` и
`repository.revision()` читают один счётчик манифеста: `SavePipeline.kt:542-560`,
`OutlineDocumentRepository.kt:141-156`); либо хранить отдельное `savedMirrorRevision`
и в `OccurEditApplier.apply` считать чистый буфер отстающим только когда
`currentRevision` не равен ни loaded, ни saved ревизии. Внимание: первый вариант
заодно снимает лишнюю перезагрузку чистого буфера в `loadOnEnter` (548-552) после
сохранения — это существующее поведение вне диапазона M86, решение за владельцем.
Добавить оба теста выше; существующий
`EditorViewModelOccurApplyTest.kt:249` (`saving does not move the edit counter`)
фиксирует устаревшее значение `loadedMirrorRevision == 5L` и дефект не видит.

#### 2. `deleteBackward`/`insert` работают по UTF-16-единице и режут суррогатные пары — не-BMP символ превращается в битую пару и в `?` при записи  · major

**Где:** `core/editor/src/main/java/com/example/andromacs/core/editor/OccurEditState.kt:79-85`
(`deleteBackward`), `65-72` (`insert`), `92-95` (`withPoint`); движения `C-b`/`C-f` —
`EmacsMotion.kt:140-141` (`point ± 1`).

```kotlin
fun deleteBackward(): OccurEditState {
    …
    val updated = current.substring(0, col - 1) + current.substring(col)
```

**Что не так.** DEL удаляет одну UTF-16-единицу. Для символа вне BMP (😀 = U+1F600 =
D83D DE00, 📌, 🎯, 🔥 …) первое нажатие удаляет только младший суррогат: в строке
остаётся непарный D83D (в строке рисуется «квадрат»), второе — старший. Аналогично
`C-b` ставит point между половинами пары, и ввод вставляет символ внутрь пары.
При apply такая строка уходит в буфер/файл как есть, а `EditorBuffer.toBytes()`
(`EditorBuffer.kt:527-528, 862-864`) кодирует непарный суррогат в `?` — в файле
вместо emoji остаётся `?`. Комментарий в коде ссылается на «same unit semantics as
the editor's DEL fan-out, S-064», но сам редактор удаляет через Compose TextField
и пару не режет.

**Ожидание.** FR-1 «DEL — удаление назад внутри строки» в смысле Emacs
`delete-backward-char` (ADR-0026: Emacs-паритет) — удаляется один символ (кодпоинт),
не половина; §9 — данные вне правки сохранены.

**Тест-репродьюсер** (JVM `:core:editor`; первые два — `OccurEditStateTest`,
третий — `OccurEditApplyPlanTest`):

```kotlin
@Test
fun `deleteBackward removes a whole non-BMP character`() {
    val state = OccurEditState.enter(listOf(match(0, "a\uD83D\uDE00b")))   // a😀b
        .withPoint(0, 3)
        .deleteBackward()
    assertEquals("ab", state.currentText(0))          // ФАКТ: "a\uD83Db" — непарный суррогат
    assertEquals(1, state.pointColumn)
}

@Test
fun `insert and point never split a surrogate pair`() {
    val state = OccurEditState.enter(listOf(match(0, "\uD83D\uDE00")))
        .withPoint(0, 1)                              // C-b после emoji
        .insert("x")
    assertEquals("x\uD83D\uDE00", state.currentText(0))   // ФАКТ: "\uD83Dx\uDE00"
}

@Test
fun `a half-deleted character must not reach the file as a question mark`() {
    val edited = OccurEditState.enter(listOf(match(0, "a\uD83D\uDE00b")))
        .withPoint(0, 3).deleteBackward().editedTexts                  // "a\uD83Db"
    val plan = OccurEditApply.planApply(listOf(match(0, "a\uD83D\uDE00b")), edited,
        OccurApplyTargetKind.FILE, EditorBuffer.fromText("a\uD83D\uDE00b\n"))
    assertEquals("a?b\n", String(applied(plan).buffer.toBytes()))      // ФАКТ: emoji → '?'
}
```

**Фикс.** В `deleteBackward` удалять кодпоинт (если `current[col-1]` — low surrogate
и `current[col-2]` — high surrogate, удалить две единицы); в `withPoint`/`insert`
запрещать колонку внутри пары (сдвиг к границе пары); желательно — графемный кластер
(`java.text.BreakIterator`, паритет с Compose TextField) для комбинирующих и ZWJ-последовательностей.

### 2.2 Minor

#### 3. Файловый снапшот + грязный буфер без базового токена: stale-токен buffer-path пропускается  · minor

**Где:** `OccurEditApplier.kt:203-206`.

```kotlin
val scanCount = snapshot.sourceEditCount
if (scanCount != null && editor.editCount != scanCount) {
    return OccurApplyOutcome.Refused(OccurApplyRefusal.BUFFER_EDITED)
}
```

**Что не так.** Для снапшота не-EDITOR-скана (`sourceEditCount == null` всегда) условие
не срабатывает — пакет применяется к грязному буферу только по content guard. Спека
(§8, строка «Буфер редактора открыли между scan и apply») требует «stale-токен — счётчик
правок буфера». Базового значения у скана нет, поэтому честная реализация правила —
«грязный буфер без токена ⇒ отказ `buffer_edited`» (буфер правили после открытия,
его содержимое уже не то, по чему считались номера строк).

**Сценарий.** occur из outline → открыть файл в редакторе, вставить копию строки
выше оригинала (без сохранения) → вернуться на `*Occur*` → `e` → `C-c C-c`: guard
«номер + текст» проходит на дубликате, правка уходит в копию. Без дубликатов — отказ
с причиной «строка источника изменилась» (безопасно, но вводит в заблуждение).

**Тест** (JVM, `OccurEditApplierTest`):

```kotlin
@Test
fun `outline scan plus a dirty buffer without a baseline token is refused by the token`() = runTest {
    val registry = BufferRegistry()
    val editor = editor(registry)                       // загружен на ревизии 5L
    editor.onTextChanged(listOf(sourceLines[0], sourceLines[1], sourceLines[1], sourceLines[2], sourceLines[3])
        .joinToString("\n") + "\n")                     // дубль строки 1 вставлен выше оригинала
    val outcome = applier(registry, FakeFileStore(bytes = sourceBytes))
        .apply(snapshot(), mapOf(1 to "body ALPHA"), currentRevision = 5L)   // OUTLINE-скан, editCount = null
    assertEquals(OccurApplyOutcome.Refused(OccurApplyRefusal.BUFFER_EDITED), outcome)
    // ФАКТ: Applied(toBuffer = true) — правка ушла в дубль
}
```

**Фикс.** В `applyToBuffer`: `scanCount == null && loaded.buffer.isDirty` →
`Refused(BUFFER_EDITED)` (либо записывать в снапшот токен открытия буфера).

#### 4. Mark в редактируемой строке не сдвигается под вставку/удаление до него — `M-w` копирует не тот текст  · minor

**Где:** `OccurScreen.kt:609-613`.

```kotlin
mark = oldMark?.let { m ->
    val mp = buf.positionOf(m)
    val col = if (mp.row == pos.row) minOf(mp.col, newBuf.lineLength(mp.row)) else mp.col
```

**Что не так.** Реализован только кламп к концу строки. Если mark в той же строке
после point, при вводе он остаётся на старой колонке (Emacs сдвигает маркер вместе с
текстом), при удалении между point и mark — тоже (Emacs: mark − дельта).

**Сценарий.** `C-e`, `C-SPC` (mark = конец строки), `C-a`, ввести `X`, `M-w`:
факт — «top bod», ожидание (FR-2 «регион копируют отредактированный текст», Emacs) — «top body».

**Тест** (instrumented, `OccurScreenTest`, рядом с `editMode_mwCopiesEditedRegion`:2021):

```kotlin
@Test
fun editMode_markAfterPointShiftsOnInsert_mwCopiesTheWholeLine() {
    setHarness(); waitOutline(); runOccur(outlineOccur, "body"); waitOccurList(); enterEdit()
    performKeyInput(KeyCode.E, ctrl = true)        // col 8
    performKeyInput(KeyCode.SPACE, ctrl = true)    // mark = 8
    performKeyInput(KeyCode.A, ctrl = true)        // point = 0
    performImeText("X"); composeRule.waitForIdle() // «Xtop body», mark должен уехать на 9
    performKeyInput(KeyCode.W, alt = true); composeRule.waitForIdle()
    composeRule.runOnIdle { assertEquals("top body", killRing.head()) }   // ФАКТ: "top bod"
}
```

**Фикс.** В `applyEdit` для mark в той же строке: старая колонка ≥ колонки правки →
± дельта длины; удаление, накрывающее mark → колонка начала удаления; затем кламп.
Соответственно расширить уточнение контракта T-367 №5.

#### 5. `C-c C-k` во время полёта apply показывает «Правки отброшены», хотя ничего не отброшено  · minor · **[уточнение T-368 №8]**

**Где:** `OccurScreen.kt:647-655`, `OccurViewModel.kt:193-203`.

```kotlin
onAbortEdit()                       // результат (число отброшенных) игнорируется
showEditMessage(editAbortedMessage) // «Правки отброшены» — всегда
```
```kotlin
if (applying) return 0              // VM: abort в полёте инертен
```

**Что не так.** Контракт: «В полёте: … abort … инертны». Экран всё равно показывает
«Правки отброшены», а apply завершается успехом («Применено строк: N»). Для файлового
пути запись необратима: пользователь, нажавший `C-c C-c`, затем `C-c C-k` и ушедший
с экрана в окно полёта, получает применённый файл и никогда не узнаёт об этом
(уведомление об успехе после ухода гасится).

**Тест** (instrumented, `OccurScreenTest`; store с «затвором» на `write`):

```kotlin
private class GatedFileStore(private val gate: CompletableDeferred<Unit>) : OccurEditFileStore {
    var writes = 0
    override suspend fun read(path: String) = OccurFileSource("* Top\ntop body\n** Child\nchild body\n".toByteArray(), fresh = true)
    override suspend fun write(path: String, bytes: ByteArray): SaveOutcome {
        gate.await(); writes++
        return SaveOutcome.Saved(SaveSuccess(path, FileFingerprint.of(bytes), revision = 6L, usedFallback = false))
    }
}

@Test
fun editMode_abortWhileApplyInFlight_doesNotClaimDiscard() {
    val gate = CompletableDeferred<Unit>()
    val store = GatedFileStore(gate)
    setHarness(occurFileStore = store)
    waitOutline(); runOccur(outlineOccur, "body"); waitOccurList(); enterEdit()
    performImeText("X"); composeRule.waitForIdle()
    performKeyInput(KeyCode.C, ctrl = true); performKeyInput(KeyCode.C, ctrl = true); composeRule.waitForIdle()
    performKeyInput(KeyCode.C, ctrl = true); performKeyInput(KeyCode.K, ctrl = true); composeRule.waitForIdle()
    composeRule.onNodeWithTag("occur-edit-message").assertDoesNotExist()   // ФАКТ: «Правки отброшены»
    gate.complete(Unit)
    composeRule.waitUntil(5_000) { composeRule.onAllNodesWithTag("occur-edit-indicator").fetchSemanticsNodes().isEmpty() }
    composeRule.onNodeWithTag("occur-edit-message").assertTextContains("Применено", substring = true)
}
```

**Фикс.** Вернуть из VM признак «в полёте» (например, `abortEdit(): Int?` — `null` =
инертно, или отдельный `val isApplying`) и не показывать сообщение в этом случае.

#### 6. Уход с экрана во время перескана/`awaitShown` оставляет «висячее» уведомление — при возврате показывается устаревшее сообщение  · minor

**Где:** `OccurViewModel.kt:278` (`val alive = _editState.value != null` — до точек
suspending `rescan`/`awaitShown` на 288-306), `398-401`.

**Что не так.** `alive` вычисляется один раз до `rescan(scan)` (разбор всего документа
через `repository.load`) и `awaitShown`. Если пользователь уходит в этом окне,
`discardEditsOnLeave()` гасит уведомление, но после suspend выполняется
`if (alive) publishNotice(...)` уже для ушедшей сессии. Нарушает собственный инвариант
контракта («уведомление — только живой edit-сессии», «no stale message on return»).
Существующий `OccurViewModelTest.kt:768` уходит до старта корутины и окно не покрывает.

**Тест** (JVM, `OccurViewModelTest`):

```kotlin
@Test
fun leaveDuringThePostRefusalRescan_dropsTheNotice() = runTest {
    AppLog.install(EventLog())
    val registry = BufferRegistry()
    val gate = CompletableDeferred<Unit>()
    val repository = object : OutlineDocumentRepository {
        override suspend fun load(relativePath: String): OutlineLoadResult {
            gate.await()
            return OutlineLoadResult.Loaded(TestDocuments.parse(sourceText.lines(), relativePath), sourceText)
        }
        override suspend fun revision(relativePath: String): Long? = 5L
    }
    val store = FakeFileStore("* Task one\nbody changed\n* Task two\nbody beta\n".toByteArray()) // guard → LINE_CHANGED
    val viewModel = OccurViewModel(registry, repository, StandardTestDispatcher(testScheduler), store)
    registry.setOccur(scanOf()); advanceUntilIdle()
    viewModel.enterEdit(1, 0); viewModel.updateEdit(viewModel.editState.value!!.insert("X"))

    viewModel.ceaseEdit(); advanceUntilIdle()     // apply завершился отказом и висит в rescan() на gate
    viewModel.discardEditsOnLeave()               // пользователь ушёл с *Occur*
    gate.complete(Unit); advanceUntilIdle()

    assertNull(viewModel.notice.value)            // ФАКТ: Refused(LINE_CHANGED) — сообщение при возврате
}
```

**Фикс.** Перечитывать `_editState.value != null` непосредственно перед `publishNotice`.

#### 7. После abort/отказа point не клампится к строке — уезжает на следующую строку; `OccurEditState.revert()` не используется  · minor

**Где:** `OccurScreen.kt:486-492` (`point = buffer.clamp(point)` — только по длине
буфера), `OccurEditState.kt:103-110` (`revert()` — мёртвый в проде код, только тесты).

**Что не так.** Point — offset пересобранного буфера. Если редактируемая строка стала
длиннее оригинала, после отброса правок offset выходит за её конец и попадает в
следующую строку (или за пределы, если строка последняя). Курсор-спан оказывается на
чужой строке; `RET` в read-only прыгнет по ней. К doc-контракту `revert()` («point …
clamps to the ORIGINAL text length») поведение не соответствует, сам `revert()` VM не зовёт.

**Тест** (instrumented, `OccurScreenTest`):

```kotlin
@Test
fun editMode_abortKeepsPointOnTheEditedLine() {
    setHarness(); waitOutline(); runOccur(outlineOccur, "body"); waitOccurList(); enterEdit()
    performKeyInput(KeyCode.E, ctrl = true)        // col 8
    performImeText("XY"); composeRule.waitForIdle() // «top bodyXY», point col 10
    performKeyInput(KeyCode.C, ctrl = true); performKeyInput(KeyCode.K, ctrl = true); composeRule.waitForIdle()
    composeRule.onNodeWithTag("occur-match-1").assertIsSelected()   // ФАКТ: выбрана occur-match-3 (offset 10)
}
```

**Фикс.** При выходе из edit-режима восстанавливать point по (line, column) с клампом
к длине строки исходного текста (использовать `revert()` или явно
`point = buffer.offsetOf(row, minOf(col, lineLength))`), а не `buffer.clamp`.

#### 8. Одинокий CR в редактируемой строке источника даёт `IllegalArgumentException` → отказ `save_error` «ошибка записи»  · minor

**Где:** `OccurEditState.kt:219-222` (`require(!text.contains('\n') && !text.contains('\r'))`),
док-контракт 201-203 («OccurEditState guarantees both»).

**Что не так.** `EditorBuffer` делит строки только по `\n` (`EditorBuffer.kt:840-860`) —
для EDITOR-скана текст строки может содержать одинокий `\r`. Любая правка такой строки
даёт значение с `\r`, `require` бросает IAE (декларируемый как «programming error»),
`runApply` ловит его общим `catch` (`OccurViewModel.kt:263-269`) → `refused=save_error`,
«Правки отброшены: ошибка записи» — записи не было, причину пользователь не понимает.
Безопасно (ничего не записано), но строку с CR править невозможно, и журнал лжёт о причине.

**Тест** (JVM `:core:editor`, `OccurEditApplyPlanTest`):

```kotlin
@Test
fun `editing a source line that contains a lone CR is a refusal value, not an exception`() {
    val target = EditorBuffer.fromBytes("head\r\ntail\r\nx\ry\r\n".toByteArray())     // line 2 = "x\ry"
    val plan = OccurEditApply.planApply(listOf(match(2, "x\ry")), mapOf(2 to "Xx\ry"),
        OccurApplyTargetKind.FILE, target)
    // Ожидание: Applied (CR сохранён) либо Refused; ФАКТ: IllegalArgumentException
    //   "edit value must be single-line"
}
```

**Фикс.** Либо пропускать CR в guard/`replaceRanges` (заменять только изменённый кусок
— `minimalChangeSpan` уже считает общий префикс/суффикс), либо возвращать
`Refused(UNSUPPORTED_LINE)` с отдельным токеном журнала и сообщением.

#### 9. Аппаратные key-события: символ берётся из US-таблицы — не-US раскладка, Caps Lock и AltGr дают не те символы  · minor · **[гипотеза по раскладке владельца]**

**Где:** `OccurScreen.kt:1585-1588` (`input.char ?: Layouts.charFor(it, input.mods.shift)`),
`KeyNormalizer.kt:39-46` (`char = null` для key-событий), `KeyHostView.kt:103-122`
(в нормализатор уходят только keyCode/metaState), `AndroidKeys.kt:85-90` (CAPS не входит
в `Mods`), `Layouts.kt:74-89`.

**Что не так.** `KeyEvent.getUnicodeChar()` (символ текущей системной раскладки и Caps Lock)
теряется. На аппаратной русской раскладке клавиша «ф» → `KEYCODE_F` → вставится `f`;
Shift-цифры не-US раскладок, AltGr-символы (Alt в `Mods` → `selfInsertChar` вернёт `null`)
не вводятся; Caps Lock даёт строчные вместо заглавных. Редактор (Compose TextField)
и Emacs вводят символ клавиатуры. В уточнении контракта T-367 №1 это отмечено только
для Caps Lock («наблюдение, не блокер»).

**Тест** (JVM `:app`, `OccurEditKeysTest`):

```kotlin
@Test
fun selfInsertChar_hardwareEvent_losesTheKeyboardLayoutCharacter() {
    // Аппаратная русская раскладка: KeyEvent(KEYCODE_F).getUnicodeChar() == 'ф'
    val input = KeyNormalizer().offer(
        RawEvent.KeyEvent(key = KeyCode.F, action = KeyAction.DOWN, mods = Mods.NONE),
    ).single()
    assertNull(input.char)                       // символ события потерян в KeyNormalizer.onKey
    assertEquals('ф', selfInsertChar(input))     // ФАКТ: 'f' (US-таблица Layouts.charFor)
    // Caps Lock: getUnicodeChar() == 'A', META_CAPS_LOCK_ON в Mods не попадает
    assertEquals('A', selfInsertChar(KeyInput.key(KeyCode.A)))   // ФАКТ: 'a'
}
```

**Фикс.** Аддитивно протащить в `RawEvent.KeyEvent`/`KeyInput` символ аппаратного события
(`event.getUnicodeChar(event.metaState)`, без Ctrl/Alt/Meta) и брать его первым в
`selfInsertChar`; `Layouts.charFor` оставить как fallback.

#### 10. В edit-режиме спаны снапшота рисуются по старому тексту — подсветка съезжает  · minor

**Где:** `OccurScreen.kt:1153`, `1403-1411`, `1492-1525`.

```kotlin
val base = remember(rowText, match.spans, …) { highlightedText(rowText, match.spans, …) }
```

**Что не так.** Спаны относятся к тексту скана, а рисуются на отредактированном тексте.
Вставка `x` в начало «TODO buy milk» (спан `milk` 9..13) подсвечивает « mil». FR-4
требует «отредактированный текст + курсор-спан»; визуально вводящая строка вводит в
заблуждение до apply. Безопасно: спаны клампятся (`highlightedText`, 1503-1509), краша нет.

**Тест** (instrumented, `OccurScreenTest`): войти в edit, `C-a`, `performImeText("x")`;
в `AnnotatedString` строки `occur-match-1` (семантика `Text`) аннотация `background`
должна покрывать «body» (5..9), фактически — 4..8 (« bod»).

**Фикс.** Для dirty-строк в edit-режиме пересчитывать спаны ядром (`OccurEditApply.rescanMatches`
по одному `editedTexts[line]`) или не рисовать спаны снапшота на dirty-строке.

#### 11. Файловый путь: read→write не под общим `mirrorMutex`; `SAVE_ERROR` после recovery-копии оставляет «отменённые» правки в зеркале  · minor · **[гипотеза; унаследовано от паттерна `MirrorPlanningRepository`]**

**Где:** `OccurEditApplier.kt:116-135` (`read` без mutex, `write` — `SafSavePipeline.save`
под mutex, `SafSavePipeline.kt:68-83`), `256-269`; `SavePipeline.kt:527-540`
(recovery-копия в зеркало до внешней записи; `Error(mirrorWritten = true)`).

**Что не так.** (а) Между чтением зеркала/манифеста (и чтением ревизии в `runApply`)
и записью может пройти синк: CAS конвейера сравнивает только манифест с внешним файлом,
оба уже обновлены синком — внешнее изменение перезаписывается без конфликта. Спека
предписывает именно этот паттерн, риск системный; усугубление специфично для occur-edit:
токен ревизии читается раньше чтения байтов. (б) При `SaveOutcome.Error(mirrorWritten = true)`
зеркало уже содержит новые байты: перескан после отказа читает зеркало и показывает
«отменённые» правки в списке occur, а следующая успешная запись этого файла любым
поверхностью их вынесет и во внешний файл. Сообщение «Правки отброшены: ошибка записи»
при этом фактически неверно.

**Тест** (JVM): (а) — реальный `MirrorStore` + `SavePipeline` с фейком external; между
`store.read()` и `store.write()` имитировать синк (обновить external + манифест);
ожидание `SaveOutcome.Conflict`, факт — `Saved` с перезаписью. (б) — fake-store, который
пишет байты в своё «зеркало» и возвращает `Error(mirrorWritten = true)`; после
`ceaseEdit()` ожидание: строки снапшота исходные, факт — `matches[0].text == "Xbody alpha"`
при уведомлении `Refused(SAVE_ERROR)`.

**Фикс.** Выполнить read+write под общим `mirrorMutex` (вынести в `SafSavePipeline`
операцию «edit-under-lock» по образцу `captureEmacs`/`refile`); для (б) — различать
`mirrorWritten` в сообщении/журнале.

#### 12. Невалидные UTF-8 байты вне dirty-строк переписываются (свойство `EditorBuffer`)  · minor · **[гипотеза по актуальности]**

**Где:** `OccurEditApplier.kt:244` (`EditorBuffer.fromBytes(source.bytes)`), `256`
(`plan.buffer.toBytes()`); `EditorBuffer.kt:805` (`String(payload, UTF_8)` заменяет
невалидные последовательности на U+FFFD), `862-864`.

**Что не так.** Файловый путь прогоняет весь файл через декодирование; байт вне
dirty-строк, не являющийся валидным UTF-8 (Latin-1 «é» = E9, обрыванный multi-byte),
превращается в EF BF BD. Спека §9 и TC-2 требуют «байты вне dirty-строк сохранены»
(покрыты разделители/CRLF/BOM/финальный newline — не это). То же делает сохранение
редактора, но для «точечной правки» гарантия строже.

**Тест** (JVM `:core:editor`, `OccurEditApplyPlanTest`):

```kotlin
@Test
fun `invalid UTF-8 byte outside the dirty lines survives byte-for-byte`() {
    val bytes = byteArrayOf(0x61, 0xE9.toByte(), 0x0A, 0x62, 0x0A)       // "aé\nb\n" в Latin-1
    val plan = OccurEditApply.planApply(listOf(match(1, "b")), mapOf(1 to "B"),
        OccurApplyTargetKind.FILE, EditorBuffer.fromBytes(bytes))
    assertContentEquals(byteArrayOf(0x61, 0xE9.toByte(), 0x0A, 0x42, 0x0A), applied(plan).buffer.toBytes())
    // ФАКТ: 61 EF BF BD 0A 42 0A
}
```

**Фикс.** Править байты, а не декодированный текст (замена строки по байтовым offset'ам),
либо честно зафиксировать в спеке ограничение «источник — валидный UTF-8».

#### 13. Курсор/mark/fake-курсоры редактора-источника не сдвигаются под дельту пакета  · minor · **[гипотеза]**

**Где:** `EditorViewModel.kt:1239-1259` (`applyOccurEdits`), `3213-3227` (`clampMcToBuffer`).

**Что не так.** `selectionStart/End`, `mark`, координаты mc-курсоров — абсолютные
offset'ы; после пакета, изменившего длину строк выше курсора, они указывают на другое
место (при укорачивании могут уйти на предыдущую строку). Общий `applyMxEdit` их не
правит — его вызовы обычно ставят курсор сами, occur-edit — нет. Emacs сдвигает маркеры.
Спека это не оговаривает, но при возврате в редактор курсор «прыгает»; в mc-режиме
fake-курсоры уводят последующий ввод.

**Тест** (JVM `EditorViewModelOccurApplyTest`, после проверки способа чтения курсора;
либо instrumented): курсор на point-max буфера «* A\nbody a\n* B\nbody b\n» (offset 22);
`applyOccurEdits(matches(), edits)` (строка 1: +7 символов); ожидание — курсор на
point-max (29), факт — offset 22 = начало строки 3. Для mc — `clampMcToBuffer` только
клампит, не сдвигает.

**Фикс.** Пересчитать `selectionStart/End`/`mark`/mc-курсоры по `editSpans` (тот же
`shiftMarkerForSpans`), clamp — как сейчас.

#### 14. Сбой чтения ревизии даёт `refused=save_error` «ошибка записи», хотя записи не было  · minor

**Где:** `OccurViewModel.kt:255-269`.

```kotlin
} catch (_: Exception) {
    OccurApplyOutcome.Refused(OccurApplyRefusal.SAVE_ERROR)
}
```

**Что не так.** Исключение из `repository?.revision(...)` (манифест не читается) или
структурная ошибка до записи попадает в общий `catch` и сообщается как «ошибка записи»
и журналом `refused=save_error`. Причина отказа и журнал неточны; для пользователя это
выглядит как сбой носителя, а не «источник недоступен — повторите occur».

**Тест** (JVM, `OccurViewModelTest`): репозиторий, у которого `revision()` бросает
`IOException`, буфера нет; `ceaseEdit()`; ожидание `Refused(SOURCE_UNAVAILABLE)` и
`refused=source_unavailable`, факт — `Refused(SAVE_ERROR)` / `refused=save_error`.

**Фикс.** Разделить `catch`: сбои до записи → `SOURCE_UNAVAILABLE`, сбои самой записи →
`SAVE_ERROR`.

### 2.3 Оценка «Уточнений контракта» (проверка обоснованности)

| Уточнение | Оценка |
|---|---|
| T-366: носитель строк цели — `EditorBuffer`; `targetKind` — контекст | Обоснованно: побайтовая точность на `List<String>` невыразима, тесты-инварианты есть. `targetKind` в `planApply` не используется. |
| T-366: зависимость `:core:editor → :core:parser` | Обоснованно (оба pure JVM, ADR-0009, цикла нет); отразить в спеке. |
| T-367 №1: self-insert через hook Unbound + перехват целого коммита | Обоснованно: обрезка `\n` на целом коммите корректна, «undefined key» префикса текст не вставляет (тесты `KeyHostControllerUnboundTest`). Ограничение — аппаратные key-события без символа раскладки (находка 9). |
| T-367 №2: карта OCCUR_EDIT — потомок root | Обоснованно: соответствует FR-1/FR-3 (голые `n/p/e/r` — текст), движения продублированы. |
| T-367 №4: testTags | Обоснованно, соответствует §7. |
| T-367 №5: point/mark | По point — обоснованно (синхронно, урок T-353). По mark — упрощение (только кламп) расходится с Emacs и обесценивает «регион копирует отредактированный текст» (находка 4). |
| T-367 №6: lifecycle (`DisposableEffect` + идентичность снапшота) | Обоснованно; нюанс conflate StateFlow честно зафиксирован тестом. |
| T-367 №7: двойной тап в edit инертен | Обоснованно (прыжок отбросил бы правки, FR-7). |
| T-367 №8: find-панель по отредактированному тексту | Обоснованно. |
| T-368 №1: резолв цели («чистый отстающий буфер» не получает пакет) | Правило разумно, но реализовано на устаревающем `loadedRevision` — дефект (находка 1); для грязного буфера без токена правило неполно (находка 3). |
| T-368 №2: счётчик `editCount` | Обоснованно: все 8 путей публикации содержимого идут через `publishEdited`, save не двигает (проверено grep-ом по `_state.value = EditorState.Loaded`). |
| T-368 №3: пакет = одна правка, `editSpans` | Обоснованно: undo/redo, EGV-маркер покрыты тестами (`EditorViewModelOccurApplyTest`:130-215, 297-357). |
| T-368 №4: порядок file-path | Обоснованно (токен до чтения источника — тест `OccurEditApplierTest`:197). |
| T-368 №5: файловая цель за интерфейсом `OccurEditFileStore` | Обоснованно. |
| T-368 №6: аддитивные поля снапшота | Обоснованно. |
| T-368 №7: перескан тем же запросом | Обоснованно. Наблюдение: пара «тексты + токен» в `rescan` читается не атомарно (строки — `OccurViewModel.kt:341-343` до скана, `editCount` — :376 после); расхождение закрывает content guard. |
| T-368 №8: асинхронный apply | Расходится с реализацией: abort в полёте не молчит (находка 5), уведомление после ухода возможно (находка 6). |
| T-368 №9: M-x-квартет OCCUR-only | Обоснованно. |
| T-368 №10: токены журнала | Обоснованно; токен `save_error` используется не по назначению (находки 8, 14). |
| T-368 №11: расхождение формулировки про `C-/` | Верно (в карте редактора `C-/` не связан) — нужна док-правка S-065/ADR-0026. |

### 2.4 Справочно (не считаются)

- Спека/ADR (FR-5, AC-2, ADR-0026 п.8) говорят «`C-/` в редакторе возвращает все строки»,
  но `C-/` в карте редактора не связан (undo — ↶ / M-x `undo`) — уточнение контракта
  T-368 №11 верно, нужна док-правка S-065/ADR-0026.
- `OccurApplyTargetKind` в `planApply` не используется (dead-параметр).
- Тесты «мутационного контроля» `OccurEditKeysTest.mutation_*` строят изменённую карту
  локально и утверждают очевидное — контрольной силы не имеют (полезное утверждение там —
  про реальную карту).

---

## 3. Покрытие тестами — пробелы

1. **Резолв цели «чистый буфер, сохранённый после загрузки»** (находка 1): оба сценария
   без тестов; `EditorViewModelOccurApplyTest.kt:249` фиксирует устаревшее значение
   `loadedMirrorRevision`, `OccurEditApplierTest` использует репозиторий с константной ревизией.
2. **Не-BMP символы** (находка 2): ни в `OccurEditStateTest`, ни в apply-plan — удаление,
   вставка и движение point по кодпоинту/графеме не покрыты.
3. **Outline-скан + грязный буфер без токена** (находка 3): тесты покрывают только
   EDITOR-скан с токеном (`OccurEditApplierTest:359`) и чистый буфер (320).
4. **Abort без записи**: `OccurScreenTest.editMode_abortDiscardsAndExits` (:1750) и
   `editMode_leaveAndReturn_discardsEdits` (:2185) не утверждают `fileStore.writes == 0`
   (AC-3 «без записи» не доказан на уровне store).
5. **Гонки полёта**: abort/leave/kill/повторный `C-c C-c` покрыты только до старта
   корутины (`OccurViewModelTest:740, 768`); уход во время `rescan`/`awaitShown`,
   abort в полёте, kill `*Occur*` в полёте (инструментально) — нет.
6. **Поворот в edit-режиме** (FR-7): VM-уровень покрыт, инструментального
   восстановления point/правок после пересоздания Activity нет.
7. **IME в edit-режиме**: `deleteSurroundingText` (экранный Backspace), поглощение
   `setComposingText`, многострочный paste через `commitText` — только через
   `performImeText`; `deleteSurroundingText`/`setComposingText` не дергаются.
8. **Аппаратная клавиатура**: только bare-буквы (`editMode_hardwareBareLettersAreText_notMotions`);
   Shift-символы, Caps Lock, не-US раскладки — unit-уровень `LayoutsCharForTest`, интеграций нет.
9. **Truncated-снапшот**: правка показанных строк и не затрагивание скрытых не тестируется
   (верно по построению, но AC/§8-строка без теста).
10. **Отказ «буфер закрыл»** для dirty-скана: только applier-уровень
    (`file without a revision token is refused as unavailable`:265); VM-сценарий
    «снапшот EDITOR → буфер убит → отказ + перескан из зеркала» отдельно не закреплён.
11. **`MIRROR_STALE`/`CONFLICT` на VM-уровне** и журнал для них — только applier-тесты.
12. **Приватность**: нет негативного теста «в журнале нет ни запроса, ни текста строк»
    для `edit_apply`/`edit_abort` (есть только позитивные ассерты атрибутов).
13. **Spans в edit-режиме** (находка 10) и **mark при вставке** (находка 4) — без тестов;
    как и тесты находок 7, 8, 12, 14 (point после abort, одинокий CR, невалидный UTF-8,
    причина отказа при сбое чтения ревизии).
14. **Undo пакета в оконном (large-file) режиме редактора** и при активном mc/replace-сеансе
    (находка 13) — не покрыто.
15. AC-6 (Maestro, visual light/dark, перф-базы) и AC-7 (dogfood) — гейт T-369, вне диапазона.

---

Итог: blocker 0 / major 2 / minor 12 — препятствий к закрытию M86 есть
