# Независимое ревью пакета M86 (S-065 occur-edit-mode) — круг 2: проверка фикс-круга

- **Дата:** 2026-12-11
- **Круг:** 2 (проверка фикс-круга по отчёту круга 1)
- **Ревьюер:** независимый, свежий контекст (R-REVIEW-IND, docs/15-agent-workflow.md
  § «Роли и исполнение»); историю реализации и объяснения автора не читал,
  у автора не запрашивал.
- **Диапазон:** один коммит фикс-круга `68883c6`
  (`build/review-m86/diff-fix-68883c6.patch`, 1395 строк).
- **Метод:** статический анализ кода, тестов и diff. Сборки/тесты не запускались;
  код не правился. Shell в сессии ревьюера недоступен — git не вызывался, номера
  строк даны по текущему рабочему дереву (HEAD).

## Вход

| # | Материал | Что использовано |
|---|---|---|
| 1 | `docs/reviews/M86-S-065-review.md` | отчёт круга 1: 14 находок (2 major, 12 minor), репродьюсеры |
| 2 | `build/review-m86/diff-fix-68883c6.patch` (+ `.index.txt`) | diff фикс-коммита: `OccurScreenTest.kt`, `EditorViewModel.kt`, `OccurEditApplier.kt`, `OccurScreen.kt`, `OccurViewModel.kt`, `strings.xml`, JVM-тесты, `OccurEditState.kt`, `connected-shard.sh` |
| 3 | `docs/specs/S-065-occur-edit-mode.md` | FR-1…FR-8, §8, §9, §13 AC-1…AC-7, §14 — с амендментами «ред. ревью M86» |
| 4 | `docs/adr/0026-occur-edit-batch-apply.md` | эталон Emacs 31.1 `replace.el`, отступления §Decision |
| 5 | `build/review-m86/contracts-round2.md` | contract-разделы T-366/T-367/T-368 после амендментов |
| 6 | файлы HEAD (read-only) | по заданию: `feature/occur/*`, `feature/editor/EditorViewModel.kt`, `core/editor/{OccurEditState,EditorBuffer,ListBuffer,EmacsMotion}.kt`; дополнительно для проверки взаимодействий (код и тесты, без истории реализации): `feature/editor/EditorScreen.kt` (фрагменты `selectionRequest`/IME-эхо), `feature/buffer/BufferRegistry.kt`, `feature/outline/OutlineScreen.kt` (запуск occur), `core/editor/MultiCursorState.kt`, `core/io/save/SavePipeline.kt` (типы исходов), `core/parser/{ContentSearch,OccurScan,SearchHighlight}.kt`, тесты `OccurEditApplierTest`, `OccurViewModelTest`, `OccurEditRowLogicTest`, `OccurScreenTest`, `EditorViewModelOccurApplyTest`, `EditorViewModel{,Buffer,Occur}Test` |

Не читалось (запрещено): `docs/HANDOFF.md`, `docs/STATE.md`, `docs/BACKLOG.md`,
полные task-файлы (в т.ч. `docs/tasks/T-369*`), `docs/testing-timings.md`,
`CHANGELOG.md`, прочие отчёты `docs/reviews/`.

Обозначения: **N#** — новая находка этого круга (раздел 2); «до фикса красный» —
проверено чтением: тест фикс-круга падает на коде до `68883c6` (не вакуумный).

## Вердикт

- Оба major круга 1 (№1 — резолв цели после сохранения, №2 — суррогатные пары)
  закрыты корректно (остаток №1 на пути KEEP_THEIRS — N2, minor); добавленные
  тесты — не вакуумные.
- Из 14 находок: **10 закрыты**, **1 частично** (№13), **3 отложены** (№9, 11, 12 —
  отложение допустимо, см. таблицу), необоснованных нет.
- Фиксы внесли **1 major** (N1: `shiftPointForPackage` для позиции внутри
  заменённого куска теряет дельты предыдущих span'ов — курсор/mark редактора
  после пакета оказываются на чужой позиции) и **5 minor**. N1 — однострочный
  фикс с готовым тестом-репродьюсером.
- **Закрывать M86 после этого круга можно только после точечного фикса N1**
  (полный круг ревью не нужен — достаточно повтора его репродьюсера и соседних
  тестов `EditorViewModelOccurApplyTest`); minor — по решению владельца
  (N2 и N4 — тоже однострочные, N3 — несколько строк; рекомендуется закрыть их
  тем же точечным коммитом, N5/N6 — долг либо расширение OQ-S065-7).
- Отложенные №9/11/12 допустимы как долг OQ-S065-4/5/6 при явном подтверждении
  владельцем дефолтов этих OQ (dogfood T-369 должен включать аппаратный ввод
  в edit-режиме — AC-7).

## 1. Находки круга 1 — закрытие

| № | Severity | Вердикт | Обоснование (HEAD) | Тест |
|---|---|---|---|---|
| 1 | major | **закрыта** (остаток пути `TheirsLoaded` — N2) | `EditorViewModel.kt:3483-3489` — в `save()` внутри ветки «контент не изменился в полёте» `loadedRevision = savedRevision`; `:3580-3586` — то же в `applyConflictOutcome(MineSaved)`. `OccurEditApplier.kt:199-210` теперь видит `bufferRevision == currentRevision` для только что сохранённого чистого буфера → `applyToBuffer`. Проверено: `loadOnEnter` (`:553-561`) после сохранения больше не перезагружает чистый буфер (раньше терялись undo/narrowing/окно при возврате — исправление, не регрессия; противоречащих тестов нет); «контент изменился в полёте» (`:3495-3499`) безопасен — `markSaved` не зовётся, буфер остаётся dirty даже после undo к сохранённым байтам → buffer-path; windowed-режим не затронут (ревизия не зависит от окна). | `OccurEditApplierTest.kt:394-431` — оба репродьюсера круга 1 (до фикса: `toBuffer=false`, файл записан / `Refused(SOURCE_UNAVAILABLE)`); `EditorViewModelOccurApplyTest.kt:255-286` (`loadedMirrorRevision == 6L`, `assertSame` после `loadOnEnter`). |
| 2 | major | **закрыта** | `OccurEditState.kt:83-98` — `deleteBackward` удаляет пару целиком (`isLowSurrogate`/`isHighSurrogate`); `:117-124` — `charBoundary`; применяется в `insert` (`:71`), `deleteBackward` (`:85`), `withPoint` (`:108`). Непарные суррогаты правками не возникают; `\r`/`\n` не затронуты; колонка за концом строки — `coerceIn`. UX-нюанс snapping — N6. | `OccurEditStateTest.kt:110-160` (5 тестов; три репродьюсера круга 1 стали зелёными, до фикса — «a\uD83Db»/«\uD83Dx\uDE00»). |
| 3 | minor | **закрыта** | `OccurEditApplier.kt:225-230` — `scanCount == null && isDirty → BUFFER_DIRTY`; enum `:36-42`; строка `strings.xml:72`. Ложных отказов не найдено: EDITOR-сканы всегда несут токен (`EditorScreen.kt:613-623`, `OccurLauncher.kt:144`, rescan — `OccurViewModel.kt:387`), правило достижимо только для сканов без токена; повторный цикл после apply в буфер — токен обновляется (`OccurEditApplier.kt:239`); после отказа rescan для OUTLINE-скана читает файл, для EDITOR-скана без буфера даёт `sourceEditCount = null` + строки файла → dirty-буфер затем отказывается корректно. | `OccurEditApplierTest.kt:435-452` (репродьюсер круга 1; до фикса `Applied(toBuffer=true)`). |
| 4 | minor | **закрыта** | `OccurScreen.kt:631-643` — mark редактируемой строки ведётся через `occurMarkColumnAfterEdit` (`:1625-1645`): правка до mark — сдвиг на дельту, накрывшая — в начало изменения, вставка точно в mark не двигает; mark в другой строке — пересчёт offset'а. Крайний случай неоднозначного diff — N5. | `OccurScreenTest.kt:2249-2268` (репродьюсер круга 1; до фикса «top bod»); `OccurEditRowLogicTest.kt:16-61` (7 тестов). |
| 5 | minor | **закрыта** | `OccurViewModel.kt:195-205` — `abortEdit(): Int?`, `null` = инертно; `OccurScreen.kt:310-314`, `:686` — сообщение только при `!= null`. Все вызовы согласованы (`OccurScreen.kt:234`, тесты `OccurViewModelTest.kt:391-423, 757`). | `OccurScreenTest.kt:2298-2328` (до фикса — «Правки отброшены»); `OccurViewModelTest.kt:757` (`assertNull` в полёте). |
| 6 | minor | **закрыта** | `OccurViewModel.kt:282-316` — живость читается через `sessionAlive()` (`:323`) непосредственно перед публикацией, после `rescan`/`awaitShown`. Потери уведомления в нормальном пути нет: в полёте `applying` удерживает коллектор снапшота (`:156`) и блокирует `enterEdit` (`:170`), поэтому `_editState.value != null` в момент публикации означает исходную сессию; `discardEditsOnLeave` — единственный внешний путь гашения. | `OccurViewModelTest.kt:794-826` (репродьюсер круга 1; до фикса `notice = Refused(LINE_CHANGED)`). |
| 7 | minor | **закрыта** (остатки — N3, N4) | `OccurScreen.kt:483` (`lastEditRow`), `:495-508` — при выходе из режима точка клампится к строке edit-сессии; строка обновляется в `syncEditPoint` (`:607`), `applyEdit` (`:629`), `enterEditMode` (`:670`). `lineCount == 0` и «строка исчезла после перескана» — безопасно (ветка `buffer.clamp`, краша нет). `OccurEditState.revert()` остаётся мёртвым кодом (док-контракт `OccurEditState.kt:126-139` по-прежнему расходится с фактом). | `OccurScreenTest.kt:2270-2296` (репродьюсер круга 1; до фикса выбрана `occur-match-3`). |
| 8 | minor | **закрыта** | `OccurEditState.kt:262-264` — одинокий `\r` в значении правки → `Refused(UNSUPPORTED_LINE)` (значение, не IAE), `:203-209` (Refusal); маппинг `OccurEditApplier.kt:310`, строка `strings.xml:73`. All-or-nothing сохранён; порядок проверок замечаний не вызывает: `UNSUPPORTED_LINE` стоит раньше `LINE_MISSING`/`LINE_CHANGED`, любая ветка — отказ всего пакета без изменения буфера/файла (при изменённой строке с CR причина будет `line_unsupported`, что на исход не влияет). | `OccurEditApplyPlanTest.kt:224-235` (репродьюсер круга 1), `OccurEditApplierTest.kt:456-475`. |
| 9 | minor | **отложена** (OQ-S065-6) — допустимо | Код не менялся (`OccurScreen.kt:1672-1675` — `Layouts.charFor`). Для закрытия M86 допустимо: дефект слоя ввода S-060 (не M86), данные не портит (не тот символ виден до apply), UK владельца шлёт IME-коммиты. Условие: AC-7 dogfood с аппаратной клавиатурой должен включать ввод в edit-режиме (Caps Lock/раскладка) — иначе ограничение не будет подтверждено. | — (репродьюсер круга 1 остаётся красным по дизайну; в suite не добавлен) |
| 10 | minor | **закрыта** | `OccurScreen.kt:1230-1236` — для dirty-строки edit-режима спаны считаются `occurEditedRowSpans` (`:1652-1657`, та же query, `remember` по `(query, match, rowText)`); `OccurMatchRow.spans` (`:1417-1418`, `:1447-1455`). Чистые строки и read-only — спаны снапшота. | `OccurScreenTest.kt:2330-2350` (до фикса подсветка 4..8 = «p bo»); `OccurEditRowLogicTest.kt:65-80`. |
| 11 | minor | **отложена** (OQ-S065-5) — допустимо с оговоркой | Код не менялся. (а) Гонка read→write вне `mirrorMutex` — системное свойство save-pipeline (тот же паттерн у `MirrorPlanningRepository`), окно — миллисекунды между чтением зеркала и записью. (б) `Error(mirrorWritten=true)` + «правки отброшены» при байтах в зеркале — сообщение ложно, но это поведение recovery-копии конвейера. Для закрытия допустимо **только как явно принятый владельцем дефолт OQ** (формулировка AC-4 «без частичной записи» формально нарушена в этом отказном пути). | — |
| 12 | minor | **отложена** (OQ-S065-4) — допустимо | Код не менялся. Та же семантика, что у сохранения редактора (весь файл декодируется/кодируется), ограничение зафиксировано в §9 спеки; невалидный UTF-8 в .org у владельца не подтверждён. Допустимо как дефолт OQ. | — (репродьюсер круга 1 остаётся красным; в suite не добавлен) |
| 13 | minor | **частично** | `EditorViewModel.kt:1275-1306` — `shiftPointForPackage` сдвигает selection/mark/mc-курсоры по span'ам старого буфера; undo-снапшот берётся ДО сдвига (`:1732-1733`), т.е. undo возвращает до-пакетную позицию; `clampMcToBuffer` (`:3260-3274`) выполняется после. Для позиций до/после всех span'ов — корректно; **позиция внутри заменённого куска при нескольких span'ах — дефект N1** (major). | `EditorViewModelOccurApplyTest.kt:292-345` (4 теста): точка-максимум, регион ниже пакета, курсор внутри заменённого куска — только с одним span'ом (нулевая дельта у строки пакета). |
| 14 | minor | **закрыта** | `OccurViewModel.kt:265-274` — общий `catch` → `SOURCE_UNAVAILABLE`; `OccurEditApplier.kt:283-289` — только сам `store.write` → `SAVE_ERROR` (`CancellationException` пробрасывается). | `OccurViewModelTest.kt:828-852` (репродьюсер круга 1), `:854-875`, `OccurEditApplierTest.kt:477-488`. |

Итого по кругу 1: закрыты 10 (№1-8, 10, 14), частично 1 (№13), отложены 3 (№9, 11, 12 —
допустимо), не закрыта ни одной, необоснованных нет.

## 2. Новые находки

Уровни: blocker — потеря/порча данных, краш, нарушение ключевого AC; major — нарушен
FR/AC либо неверное поведение в реалистичном сценарии; minor — крайний случай,
устойчивость. «гипотеза» — вывод из статического чтения о пользовательском эффекте,
не подтверждённый прогоном; логика самих дефектов N1-N5 прослежена по коду
арифметически (числа в сценариях — ручная трассировка).

### N1. `shiftPointForPackage`: позиция внутри заменённого куска теряет дельты предыдущих span'ов — курсор/mark редактора после пакета оказываются на чужой позиции · major

**Где:** `app/src/main/java/com/example/andromacs/feature/editor/EditorViewModel.kt:1276-1285`
(вызов — `:1261`), спецификация S-065 FR-5 «Курсор/mark/mc-курсоры редактора-цели
сдвигаются под дельту пакета (ред. ревью M86)», ADR-0026 п.8. Остаток находки 13 круга 1.

```kotlin
fun shift(offset: Int): Int {
    var result = offset
    for (span in spans) {
        when {
            offset >= span.to -> result += span.replacementLength - (span.to - span.from)
            offset > span.from -> return (span.from + span.replacementLength).coerceAtLeast(0)
        }
    }
    return result.coerceAtLeast(0)
}
```

**Что не так.** `span.from` — координата СТАРОГО буфера. Дельты уже пройденных
span'ов копятся в `result`, но ветка «позиция внутри заменённого куска» возвращает
`span.from + replacementLength`, накопленное отбрасывая. В координатах нового буфера
конец замены = `span.from + replacementLength + Σ(дельт предыдущих span'ов)`.
Тест фикс-круга (`a cursor inside a replaced piece moves to its end…`,
`EditorViewModelOccurApplyTest.kt:322-338`) проверяет эту ветку только с одним
span'ом — дефект не виден.

**Сценарий.** Буфер «* A⏎body a⏎* B⏎body b⏎» (строки 0-3); курсор редактора —
внутри «body» строки 3 (offset 17). `M-x occur` → `e` → правятся две строки: «body a» →
«body A edited» (+7) и «body b» → «note b» (замене подлежит кусок [15,19), длина
замены 4). Ожидание (FR-5, Emacs-маркеры): курсор — в конце заменённого куска своей
строки, offset 26 (после «note»). Факт: `shift(17)` = `15 + 4` = **19** — пробел в
заголовке «* B» строкой выше. Mark внутри заменённого куска уходит туда же; при
отрицательной дельте предыдущих строк результат смещается вправо — вплоть за конец
буфера (экран клампит в point-max), для невырожденной выборки возможен диапазон
`start > end`. Реалистично: любой многострочный пакет, где правка накрыла позицию
курсора/mark (переписывание текста строки под курсором — типичное применение
occur-edit) и строка выше в пакете изменила длину.

**Нюанс той же функции:** mark ровно в точке чистой вставки (`from == to`) уезжает
после вставленного текста; Emacs-маркер (insertion-type nil) остаётся до вставки —
регион в Emacs включал бы вставленный текст.

До фикс-круга поведение в этом подслучае было не лучше (сдвига не было вовсе) — это
не регрессия относительно круга 1, а дефект нового кода; находка 13 закрыта частично.

**Тест-репродьюсер** (JVM `:app`, `EditorViewModelOccurApplyTest`; текст и `matches()`
класса):

```kotlin
@Test
fun `a cursor inside a replaced piece of a LATER line carries the earlier deltas`() = runTest {
    val viewModel = loaded()
    viewModel.onSelectionChanged(17, 17)   // внутри «body» строки 3
    viewModel.setMark(16)                  // тоже внутри «body»

    // Строка 1: +7; строка 3: «body b» → «note b» (span [15,19), замена 4).
    viewModel.applyOccurEdits(matches(), mapOf(1 to "body A edited", 3 to "note b"))

    assertEquals("* A\nbody A edited\n* B\nnote b\n", viewModel.text())
    assertEquals(26, viewModel.selectionRequest.value!!.start)   // ФАКТ: 19 — внутри «* B»
    assertEquals(26, viewModel.markState.value.mark)              // ФАКТ: 19
}
```

**Фикс.** В ветке «внутри куска» возвращать `result - offset + span.from + span.replacementLength`
(т.е. конец замены плюс уже накопленные дельты). Для mark в точке чистой вставки —
не сдвигать (`mark == span.from && span.from == span.to` → на месте), если нужна
полная паритетность с insertion-type nil. Добавить тест выше и вариант с
отрицательной дельтой предыдущей строки.

### N2. `TheirsLoaded` (KEEP_THEIRS): ревизия буфера не следует его новому содержимому — чистый буфер считается «отстающим», пакет уходит в файл · minor

**Где:** `EditorViewModel.kt:3597-3618` (ветка `is ConflictOutcome.TheirsLoaded`).
`ConflictOutcome.TheirsLoaded` несёт `revision` (`core/io/.../save/SavePipeline.kt:79-83`).

```kotlin
is ConflictOutcome.TheirsLoaded -> {
    val externalBuffer = EditorBuffer.fromBytes(outcome.bytes)
    …
    publishEdited(externalBuffer)      // clean-буфер == зеркало на ревизии outcome.revision
    …                                   // loadedRevision не обновляется
```

**Что не так.** Фикс находки 1 обновляет `loadedRevision` в `save()` и `MineSaved`, но
не в третьем пути, где чистый буфер становится равен зеркалу на известной ревизии.
KDoc поля (`:405-412`: «the current buffer content corresponds to») и FR-5 («его
содержимое соответствует ТЕКУЩЕЙ ревизии зеркала») здесь нарушены.

**Сценарий.** Конфликт сохранения (внешнее изменение) → KEEP_THEIRS → буфер чист и
равен зеркалу на ревизии R2, `loadedRevision` = R1. Не уходя с редактора: `M-x occur`
(чистый скан, `sourceRevision = R2`) → `e` → правки → `C-c C-c`: `behind = true`
(`OccurEditApplier.kt:202-206`) → `applyToFile` — **файл записан**, буфер не dirty,
undo пакета нет (AC-2/FR-5; тот же класс, что находка 1 круга 1, но предусловие
редкое — конфликт + конкретный выбор диалога). Попутно `loadOnEnter` (`:553-561`)
перезагружает чистый буфер при каждом возврате (сброс undo/narrowing) — унаследовано
от T-238, причина та же. Возврат в редактор до occur снимает дефект (перезагрузка).

**Тест-репродьюсер** (JVM `:app`, `OccurEditApplierTest`; нужны `BumpingEditorRepository`,
`FakeFileStore`, `snapshot()`, `match()` класса):

```kotlin
@Test
fun `KEEP_THEIRS moves the buffer revision with its new content - the package goes to the buffer`() = runTest {
    val registry = BufferRegistry()
    val repository = BumpingEditorRepository(sourceLines.joinToString("\n") + "\n")   // ревизия 5L
    val external = "* Task one\nbody external\n* Task two\nbody beta\n".toByteArray()
    val save = object : EditorSaveRepository {
        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome =
            SaveOutcome.Conflict(SaveConflict(relativePath, null, FileFingerprint.of(bytes)))
        override suspend fun resolve(conflict: SaveConflict, resolution: ConflictResolution, bytes: ByteArray): ConflictOutcome {
            repository.revisionValue = 7L                       // манифест обновлён
            return ConflictOutcome.TheirsLoaded(external, FileFingerprint.of(external), 7L)
        }
    }
    val editor = EditorViewModel("home.org", repository, save,
        UnconfinedTestDispatcher(testScheduler), bufferRegistry = registry)
    editor.load(); advanceUntilIdle(); registry.attachEditor("home.org", editor)
    editor.onTextChanged("* Task one EDIT\nbody alpha\n* Task two\nbody beta\n")
    editor.save(); advanceUntilIdle()                             // → Conflict
    editor.resolveConflict(ConflictResolution.KEEP_THEIRS); advanceUntilIdle()
    assertFalse(editor.isDirty)

    assertEquals(7L, editor.loadedMirrorRevision)                 // ФАКТ: 5L
    val scan = snapshot(view = BufferView.EDITOR, revision = 7L, editCount = editor.editCount)
        .copy(matches = listOf(match(3, "body beta")))
    val store = FakeFileStore(bytes = external)
    val outcome = applier(registry, store).apply(scan, mapOf(3 to "note beta"), currentRevision = 7L)
    assertTrue((outcome as OccurApplyOutcome.Applied).toBuffer)   // ФАКТ: toBuffer=false, store.writes=1
}
```

**Фикс.** В ветке `TheirsLoaded`: `loadedRevision = outcome.revision`.

### N3. Кламп точки при выходе из edit-режима считает колонку в смешанных координатах — точка прыгает внутри строки после abort/отказа · minor

**Где:** `app/src/main/java/com/example/andromacs/feature/occur/OccurScreen.kt:495-503`.

```kotlin
val col = (point - buffer.lineStartOffset(row)).coerceIn(0, buffer.lineLength(row))
point = buffer.offsetOf(row, col)
```

**Что не так.** `point` — offset ОТРЕДАКТИРОВАННОГО буфера (его ведёт `applyEdit`,
`:628`), а `buffer` в момент выхода — уже новый, с исходными текстами (abort/отказ).
Если строки выше `row` правились с изменением длины, разность даёт чужую колонку,
которая затем клампится к длине строки. В пути успеха apply дефекта нет (тексты
нового снапшота = отредактированные).

**Сценарий.** occur «body» (строки списка 0 «top body» и 1 «child body») → `e` →
ввести 10 символов в начало строки 0 → `C-n` (строка 1, col 10) → `C-b`×8 (col 2) →
`C-c C-k`. Ожидание (FR-2 ред. ревью M86: «point остаётся в строке под ним и клампится
к длине её текста»): строка списка 1, col 2 (строка не менялась). Факт: `col = 2 + 10 = 12`
→ кламп в конец строки (col 10). При укорачивании строк выше точка уезжает влево
(до col 0). Тот же путь — при отказе apply.

**Тест-репродьюсер** (instrumented, `OccurScreenTest`, рядом с
`editMode_abortKeepsPointOnTheEditedLine`:2270):

```kotlin
@Test
fun editMode_abortAfterEditingARowAbove_keepsThePointColumn() {
    setHarness(); waitOutline(); runOccur(outlineOccur, "body"); waitOccurList(); enterEdit()
    performImeText("XXXXXXXXXX"); composeRule.waitForIdle()          // строка 0: +10
    performKeyInput(KeyCode.N, ctrl = true)                          // строка 1, col 10
    repeat(8) { performKeyInput(KeyCode.B, ctrl = true) }; composeRule.waitForIdle()   // col 2
    performKeyInput(KeyCode.C, ctrl = true); performKeyInput(KeyCode.K, ctrl = true); composeRule.waitForIdle()
    performKeyInput(KeyCode.SPACE, ctrl = true)                      // mark = point
    performKeyInput(KeyCode.A, ctrl = true)                          // point → col 0
    performKeyInput(KeyCode.W, alt = true); composeRule.waitForIdle()
    composeRule.runOnIdle { assertEquals("ch", killRing.head()) }    // ФАКТ: «child body» (10 симв.)
}
```

**Фикс.** Хранить последнюю позицию edit-сессии парой (row, col) в координатах
отредактированного буфера (`lastEditRow` + `lastEditCol`, присваивать в
`syncEditPoint`/`applyEdit` наряду со строкой) и клампить `col` к длине строки
нового буфера, не пересчитывая её из offset.

### N4. После поворота `lastEditRow` не восстановлен — abort/отказ снова уводят точку на следующую строку · minor

**Где:** `OccurScreen.kt:483` (`remember`, после пересоздания — `null`), `:511-515`
(эффект восстанавливает только `point`).

```kotlin
var lastEditRow by remember { mutableStateOf<Int?>(null) }          // :483
…
LaunchedEffect(editing, buffer) {                                    // :511-515
    val es = currentEditState ?: return@LaunchedEffect
    val row = es.matches.indexOfFirst { it.line == es.pointLine }
    if (row >= 0) point = buffer.offsetOf(row, es.pointColumn)       // lastEditRow не присваивается
}
```

**Что не так.** `lastEditRow` присваивается только в `enterEditMode`/`applyEdit`/
`syncEditPoint`. После поворота в edit-режиме он `null` до первой правки/движения:
`C-c C-k` или отказ apply идут по ветке `buffer.clamp(point)` — репродьюсер находки 7
круга 1 на этом пути остаётся красным. «гипотеза» по воспроизведению — рекреация
активности статически не проверена.

**Сценарий.** `e` → `C-e` → ввести «XY» (строка «top body», point col 10) → поворот →
`C-c C-k`. Ожидание: выбрана `occur-match-1` (строка edit-сессии). Факт:
`buffer.clamp(10)` → `occur-match-3` (строка списка 1, col 1).

**Тест-репродьюсер** (instrumented, `OccurScreenTest`): как `editMode_abortKeepsPointOnTheEditedLine`,
с recreate активности между вводом «XY» и `C-c C-k`.

**Фикс.** В `LaunchedEffect(editing, buffer)` (`:511-515`) присваивать и
`lastEditRow = row`.

### N5. `occurMarkColumnAfterEdit`: при неоднозначном diff (повторяющиеся символы) mark не следует за текстом · minor

**Где:** `OccurScreen.kt:1625-1645` (использование — `:637-641`).

```kotlin
while (prefix < shortest && oldLine[prefix] == newLine[prefix]) prefix++   // :1629
…
col > prefix && col >= oldEnd -> (col + (newEnd - oldEnd)).coerceAtMost(newLine.length)
col > prefix -> prefix
else -> col                                                               // mark «в тени» префикса стоит
```

**Что не так.** Диапазон правки выводится из общего префикса/суффикса старого и нового
текста строки. Когда вставленный/удалённый символ равен соседнему, выведенный диапазон
сдвигается к краю серии одинаковых символов, и mark внутри серии не сдвигается.

**Сценарий.** «ab»: point 1, mark 2 (конец строки), ввести «b» → «abb». Ожидание
(Emacs: вставка в 1, mark > точки вставки → +1): mark 3. Факт: `prefix = 2`, mark 2 →
регион пуст (`M-w` — «Mark is not set»). «x  y»: point 1, mark 2, ввести пробел →
«x   y»: ожидание 3, факт 2. Крайний случай (mark внутри серии одинаковых символов
рядом с точкой ввода), данные не затронуты.

**Тест-репродьюсер** (JVM `:app`, `OccurEditRowLogicTest`):

```kotlin
@Test
fun `mark follows the real insertion when the typed char repeats its neighbour`() {
    assertEquals(3, occurMarkColumnAfterEdit("ab", "abb", 2))        // ФАКТ: 2
    assertEquals(3, occurMarkColumnAfterEdit("x  y", "x   y", 2))    // ФАКТ: 2
}
```

**Фикс.** Передавать точный диапазон правки из операций `OccurEditState`
(`from`, `to`, `replacementLength` — как `minimalChangeSpan`/`shiftPointForPackage` в
редакторе) и сдвигать mark по нему, а не выводить из текстов.

### N6. DEL при точке между половинами пары удаляет символ ДО emoji, а не сам emoji · minor · **[гипотеза по ожиданиям]**

**Где:** `core/editor/.../OccurEditState.kt:85` (`charBoundary` → к началу символа),
`:87-95`; взаимодействия с UTF-16-движениями — OQ-S065-7.

```kotlin
fun deleteBackward(): OccurEditState {
    val current = currentText(pointLine) ?: return this
    val col = charBoundary(current, pointColumn)   // между половинами → к НАЧАЛУ пары
    if (col == 0) return this
```

**Что не так.** `charBoundary` всегда снапит точку к началу пары. Для вставки это
корректно, но для `deleteBackward` означает: при экранной точке между половинами
(после `C-b`, `EmacsMotion.kt:140-141` считает UTF-16-единицы) удаляется символ
**перед** emoji. Курсор-спан накрывает правую половину глифа — пользователь ожидает
удаления emoji. Данные не портятся (границы кодпоинтов держатся).

**Сценарий.** «a😀b»: `C-e` (col 4) → `C-b` (col 3) → `C-b` (col 2, между половинами) →
DEL. Ожидание: «ab». Факт: «😀b» (удалена «a»), point 0; повторный DEL инертен (col 0) —
emoji из этого положения курсора удалить нельзя, нужно `C-f` + DEL.

**Тест-репродьюсер** (JVM `:core:editor`, `OccurEditStateTest`):

```kotlin
@Test
fun `DEL with the point between the halves removes the character under the cursor`() {
    val state = OccurEditState.enter(listOf(match(0, "a\uD83D\uDE00b")))
        .withPoint(0, 2).deleteBackward()          // экранная точка 2 после C-b
    assertEquals("ab", state.currentText(0))       // ФАКТ: «😀b»
    assertEquals(1, state.pointColumn)             // ФАКТ: 0
}
```

**Фикс.** Направленный snapping: для `deleteBackward` точка между половинами → конец
пары (`col + 1`), для вставки/`withPoint` — начало (как сейчас); либо закрыть
OQ-S065-7 кодпоинтными движениями и убрать неоднозначность.

### Наблюдения (не считаются)

1. `occurEditedRowSpans` (`OccurScreen.kt:1652-1657`): `ContentSearch.matcher`
   компилирует regex на каждый вызов, т.е. на главном потоке в композиции — один раз
   на keystroke dirty-строки и один на каждую dirty-строку при первом показе
   (`remember` по `(query, match, rowText)` кэширует). Пустая query и невалидный regex
   недостижимы (лончер отбрасывает пустой запрос, снапшот существует только для
   валидного паттерна; `ContentMatcher` возвращает ошибку значением → пустые спаны).
   Для перф-бюджетов не критично; при желании — кэшировать matcher по query.
2. `applyToFile` (`OccurEditApplier.kt:290-297`): `rescanMatches` выполняется после
   успешной записи; гипотетическое исключение там попадёт в общий `catch` `runApply`
   и будет названо «источник недоступен / правки отброшены» при уже записанном файле
   (до фикса — «ошибка записи», что было ближе к истине). Практически недостижимо
   (`patternSpans` не бросает); защита — считать спаны до записи.
3. `finishApply` (`OccurViewModel.kt:285-310`): `slotAlive` вычисляется до
   suspending-перескана; новый occur во время медленного rescan был бы перезаписан
   пересканом старого запроса. Практически недостижимо; защита — перепроверить слот
   после `rescan`.
4. В полёте apply экранный `point` двигается (RET/DEL/коммит), хотя VM отбрасывает
   правку: `applyEdit` (`OccurScreen.kt:624-630`) обновляет `point` после
   `onUpdateEdit`, не зная, что `updateEdit` был инертен. Косметика, унаследовано
   от T-367/T-368.
5. `OccurViewModel.rescan` (`:346-390`) для EDITOR-скана с чистым буфером,
   отстающим от зеркала, подписывает строки отстающего буфера текущей ревизией файла
   (баннер не показывается); следующая правка защищена content guard. Унаследовано
   от T-368.
6. Док-нити спеки: FR-5 (строки 135-137) — вставка амендмента разорвала фразу
   «запись в файл — обычным … сохранением редактора»; строка §8 «Буфер редактора
   открыли между scan и apply → правки идут в буфер» теперь верна только для чистого
   буфера (для dirty — `buffer_dirty`); KDoc `OccurEditState.revert()`
   (`:126-139`) описывает выход из режима, которого в проде нет.

## 3. Покрытие — пробелы

Тесты фикс-круга в целом достаточны для закрытых находок: на каждую закрытую находку
есть невакуумный тест на нужном уровне (ядро/applier/VM/instrumented), репродьюсеры
круга 1 вошли в suite (кроме отложенных 9/11/12). Пробелы:

1. **N1:** многострочный пакет с курсором/mark внутри заменённого куска — без теста
   (единственный тест «внутри куска» — один span, у строки пакета нулевая дельта).
2. **mc + пакет:** сдвиг `mc`/`mcMasterPoint`/fake-курсоров и `clampMcToBuffer` после
   него — без тестов вовсе (в UI выход из редактора гасит mc, но код новый).
3. **Оконный (windowed) режим + пакет** и undo-снапшот выборки (undo → до-пакетная
   позиция, redo → после-пакетная) — без тестов (пробел круга 1 №14 сохраняется).
4. **`MineSaved`** → `loadedMirrorRevision` — без теста (покрыт только `save()`);
   **`TheirsLoaded`** — N2.
5. **VM-уровень новых причин отказа:** журнал `refused=buffer_dirty`,
   `refused=line_unsupported` и сообщения экрана — только applier-level ассерты enum;
   file-path `line_unsupported` (одинокий CR в строке ФАЙЛА) — не покрыт на уровне
   applier (только buffer-path + ядро).
6. **N3/N4:** кламп колонки при правках строк выше; поворот в edit-режиме → abort/отказ.
7. **N5/N6:** неоднозначный diff mark'а; DEL при точке между половинами.
8. **Гонки полёта:** abort в полёте через M-x; уход во время `awaitShown` в пути
   Applied (гейт-тест есть только для перескана после отказа).
9. **Наследованные пробелы круга 1** (№7, 9, 11, 12 раздела 3 того отчёта):
   `deleteSurroundingText`/`setComposingText` в edit-режиме; аппаратные Shift-символы;
   truncated-снапшот; `MIRROR_STALE`/`CONFLICT` на VM-уровне; негативный
   приватность-тест для токенов отказа (в т.ч. новых). Закрылись ассертами
   `fileStore.writes == 0` пробел №4 (AC-3 «без записи») — `OccurScreenTest.kt:1769,
   2210`; пробел №6 (поворот в edit-режиме) остаётся — N4.
10. **Замер** стоимости `occurEditedRowSpans` на keystroke (compile на главном потоке)
    в реестре таймингов гейта отсутствует.

---

Итог: blocker 0 / major 1 / minor 5 — препятствий к закрытию M86 есть
