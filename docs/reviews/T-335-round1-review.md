# Ревью T-335 круг 1 — краш/невидимая вставка C-y в сужении

- **Роль:** независимый ревьюер (R-REVIEW-IND), свежий контекст.
- **Дата:** 2026-12-08.
- **Объект:** незакоммиченный diff рабочего дерева (12 файлов, +372/−22) + untracked `docs/tasks/T-335-yank-narrowed-crash.md`.

## Вход и метод

Вход только: контракт T-335, спеки S-017 (FR-3/FR-4/FR-5/FR-8, edge cases), S-059 (FR-5/FR-6), сам `git diff`. История реализации не запрашивалась.

Метод:
1. Контракт и спеки прочитаны целиком; diff снят `git diff` (shell ревьюера ограничен `git diff*`/`git log*`/`git show*`).
2. Для проверки инвариантов прочитан окружающий код (не менялся): `EditorViewModel` (вызовы `applyMxEdit`, `replaceRange`, `yank`/`yankPop`, `undo`/`redo`/`restoreHistory`, `revalidateWindow`, `onTextChanged`/`onWindowTextChanged`, `mxInsertText`, query-replace), `EditWindowController` (`setWindow`/`setOuterBounds`/`ensureVisible` — клампы), `EditorBuffer.windowText`, `CrashLogHandler` (ротация 512 КБ), `DiagnosticsScreen` (вызов `report()`), `AgendaViewModel.regionText` (формат копии).
3. Граничные кейсы пересчитаны вручную по строкам/смещениям (LF-пространство `editableText`).
4. Тесты не прогонялись (read-only ревью, shell-allowlist не позволяет gradle): репродьюсеры ниже — конкретные JVM-тесты с пошаговой арифметикой; числа гейтов из контракта приняты как заявленные и сверены арифметически (см. D-4).

Суть изменения сверена с контрактом: рост конца сужения/окна при вставке на границе (`editedLine == endExclusive`, `delta > 0`), точный конец правки из `replaceRange`, хвост краш-лога в отчёте диагностики, 1 JVM-граница + 3 JVM-диагностики + 1 route-репро. Файлы вне заявленных не тронуты; логгер/`CrashLogHandler` не изменён (запрет контракта соблюдён); спеки не правились.

## Дефекты

### D-1 | major | `EditorViewModel.kt:1455` (+ `:1417`) | однострочная вставка на границе конца сужения (`delta == 0`) по-прежнему невидима

Фикс закрыл только `delta > 0`. `shiftNarrowingForMxEdit` выходит при `delta == 0` (строка 1455) ДО новой граничной ветки; оконная ветка `applyMxEdit` требует `delta != 0` (строка 1417). Между тем вставка однострочного текста без `\n` ровно на границе конца сужения (point-max, `M->` + `C-y`) слипается с первой строкой ЗА сужением — и эта строка остаётся за статической границей. Формула контракта AC-2 «конец = max(end + delta, конец правки)» при `delta = 0` даёт `end + 1` (конец правки = `editedEndLineExclusive`), но не применяется. Это тот же корень M80 («невидимая вставка»), AC-2 закрыт не полностью.

Достижимо штатными клавишами: `M-w` ОДНОЙ строки повестки (или региона-слова в редакторе: `C-SPC M-f M-w` — копия без завершающего `\n`) → задача → сужение → редактор → `M->` → `C-y`. В windowed-режиме `ensureVisible` после `replaceRange` клампится границами сужения (`EditWindowController.ensureVisible`, boundsEnd = end сужения) и строку не показывает.

Пошаговая арифметика (буфер `"* A\n* B\nbody\n* C\n"`, сужение `[1,3)`, point = 13 = начало строки 3):
- ring head `"rowA"` → новый буфер `"* A\n* B\nbody\nrowA* C\n"`, lineCount 4 → 4, `delta = 0`;
- `after = 17`, `lineOfAbsoluteOffset(next, 17) = 3`, `editedEndLineExclusive = 4`;
- `shiftNarrowingForMxEdit`: `delta == 0` → return; сужение остаётся `[1,3)`;
- срез `windowText([1,3)) = "* B\nbody\n"` — вставленный `rowA` невидим, хотя в полном буфере он есть (уйдёт в save).

**Репродьюсер** (JVM, паттерн нового теста в `EditorViewModelMarkTest`, упал бы и на старом, и на новом коде):

```kotlin
@Test
fun `single-line yank at the narrowing end boundary stays visible`() = runTest {
    val session = com.example.andromacs.feature.outline.NarrowingSession().apply {
        setFocus("todo.org", OutlineFocus(title = "B", level = 2, startLine = 1), 1..2)
    }
    val ring = KillRing().apply { push("rowA") } // одна строка БЕЗ \n
    val viewModel = loaded("* A\n* B\nbody\n* C\n", killRing = ring, narrowingSession = session)
    viewModel.yank(13) // point-max сужения [1,3)
    // контракт AC-2: конец = max(3 + 0, 4) = 4 — слипшаяся строка видна
    assertEquals(EditorWindow(1, 4), viewModel.narrowingState.value.window) // ФАКТ: [1,3)
    val slice = (viewModel.state.value as EditorState.Loaded)
        .buffer.windowText(viewModel.narrowingState.value.window!!)
    assertTrue(slice.contains("rowA")) // ФАКТ: срез "* B\nbody\n"
}
```

### D-2 | major | `EditorViewModel.kt:1809` (+ ветки `:1465–1470`, `:1420`) | вставка с завершающим `\n` на границе конца раздувает сужение/окно на одну НЕтронутую строку (следующий заголовок «проглатывается» в срез)

`editedEndLineExclusive = lineOfAbsoluteOffset(next, after) + 1`: когда вставка заканчивается `\n`, `after` указывает ровно на НАЧАЛО следующей строки файла, и `lineOfAbsoluteOffset` (условие `remaining <= length`) возвращает эту следующую строку; `+1` включает её целиком в сужение/окно. Следующая строка (например, соседний заголовок `* C`) правкой не тронута — её текст не изменился, она лишь сдвинулась. Это противоречит:
- докстрингу самого diff («exclusive NEW-buffer line past the last line the edit **touched**»);
- обоснованию контракта AC-2 («последняя строка вставки **слипается** со следующей строкой файла — тоже видна»): при завершающем `\n` слипания нет, incluir нечего;
- S-017 FR-3/FR-4 (редактируемая область = поддерево; остальной файл не показывается и не редактируется) и Emacs-семантике point-max, на которую ссылается контракт.

Последствие: соседний заголовок становится видимым и редактируемым внутри «сужения»; курсор после вставки стоит в его начале, и последующий набор меняет строку вне поддерева, пока пользователь уверен, что сузился.

Достижимо: `M-w` региона, заканчивающегося на границе строк (в редакторе `C-SPC C-n M-w` — копия целых строк с завершающим `\n`, `killRingSave` копирует точный текст региона), либо системный буфер с завершающим `\n` (interprogram-paste, T-324) → сужение → `M->` → `C-y`. Копия повестки (`regionText`, `joinToString("\n")` без хвостового `\n`) этот кейс не задевает — поэтому репро владельца его не поймал.

Пошаговая арифметика (тот же буфер/сужение, point = 13):
- ring head `"rowA\nrowB\nrowC\n"` → новый буфер `"* A\n* B\nbody\nrowA\nrowB\nrowC\n* C\n"`, lineCount 7, `delta = 3`;
- `after = 28` = начало строки 6 (`"* C"`), `lineOfAbsoluteOffset(next, 28) = 6`, `editedEndLineExclusive = 7`;
- новая ветка: `end = max(3 + 3, 7) = 7` → сужение `[1,7)` включает нетронутый `"* C"`;
- по контракту «конец правки» = exclusive-конец последней ТРОНУТОЙ строки (6): ожидалось `[1,6)`.

**Репродьюсер** (JVM, тот же паттерн; на новом коде падает):

```kotlin
@Test
fun `yank ending with newline at the narrowing end does not swallow the next line`() = runTest {
    val session = com.example.andromacs.feature.outline.NarrowingSession().apply {
        setFocus("todo.org", OutlineFocus(title = "B", level = 2, startLine = 1), 1..2)
    }
    val ring = KillRing().apply { push("rowA\nrowB\nrowC\n") } // копия целых строк
    val viewModel = loaded("* A\n* B\nbody\n* C\n", killRing = ring, narrowingSession = session)
    viewModel.yank(13)
    assertEquals(EditorWindow(1, 6), viewModel.narrowingState.value.window) // ФАКТ: [1,7)
    val slice = (viewModel.state.value as EditorState.Loaded)
        .buffer.windowText(viewModel.narrowingState.value.window!!)
    assertTrue(!slice.contains("* C")) // ФАКТ: "* C" внутри среза
}
```

### D-3 | minor | `SharedKillRingFlowTest.kt:334` | тавтологичный ассерт «процесс жив»

`assertTrue(afterSelection.start >= 0)` истинно для любого `TextRange` (start всегда ≥ 0) — ничего не проверяет. Реальное доказательство живости процесса — сам успешный `fetchSemanticsNode()`/`GetTextLayoutResult` выше; комментарий «не ANR, не краш» создаёт ложное впечатление отдельной проверки.

**Репродьюсер:** `assertTrue(TextRange.Zero.start >= 0)` проходит без приложения; заменить ассерт на содержательный, например `assertTrue(afterText.length > atEndText.length)` (поле выросло после 5 вставок) или проверку позиции курсора относительно конца вставки.

### D-4 | minor | `docs/STATE.md:37` + контракт «Проверки» | арифметика тестовой базы не сходится с diff

HEAD `STATE.md`: «unit 1264/0». Diff добавляет ровно 4 новых JVM `@Test` (1 в `EditorViewModelMarkTest` + 3 в `DiagnosticsViewModelTest`; удалений тестов нет). 1264 + 4 = 1268, но заявлено «1265/0» (и в контракте, и в новом STATE). Либо базовое число 1264 устарело, либо гейт посчитан неверно — одно из утверждений о прогоне недостоверно.

**Репродьюсер:** `. scripts/env.sh && ./gradlew :app:testDebugUnitTest` — сверить фактическое число тестов с заявленным 1265 и с базой HEAD; привести STATE/контракт в соответствие (ревьюер прогон не выполнял — shell-allowlist).

## Проверенные инварианты

1. **Координатные пространства не смешаны:** `editedLine` считается по СТАРОМУ буферу (`lineOfAbsoluteOffset(buffer, from)`), `editedEndLineExclusive` — по НОВОМУ (`lineOfAbsoluteOffset(next, after) + 1`); `delta` и клампы обеих новых веток — по `updated.lineCount` (новый буфер). Смешения нет (дефекты D-1/D-2 — семантика границ, не координаты).
2. **Конец сужения ≤ lineCount:** новая ветка клампится `coerceIn(start + 1, lineCount)`; при `delta > 0` всегда `lineCount ≥ end + 1 ≥ start + 2`, т.е. min ≤ max — `coerceIn` не бросает. `revalidateWindow` после роста сужение не роняет (`end ≤ lineCount`).
3. **Окно ⊆ сужения:** `controller.setOuterBounds(_narrowing.value.window)` вызывается ДО `setWindow`; `EditWindowController.setWindow` пересекает запрошенный диапазон с outer bounds (строки 245–260) — выход окна за сужение невозможен даже при расхождении формул.
4. **Удаление на границе:** сужение не двигается (ветка guarded `delta > 0`) — соответствует докстрингу. Оконная ветка guard'а `delta > 0` не имеет, но удаление с `editedLine == endExclusive` недостижимо через UI: регион, начинающийся ровно на point-max, пуст (⇒ вставка), курсор/выделение за пределы среза не выходят; M-x-команды целятся в заголовок под курсором (внутри среза). Дефекта с репродьюсером нет — отмечаю как defensive-асимметрию.
5. **Правка НАД диапазоном:** ветка `editedLine < startLine` (сдвиг обеих границ) не изменена.
6. **Undo/redo:** снапшот (`WindowSnapshot`) снимается ДО мутации сужения и содержит narrowing + editWindow + selection; `restoreHistory` симметричен для undo/redo; `applyRestoredWindow` валидирует восстановленный диапазон. JVM-тест проверяет undo (текст + сужение `[1,3)`); redo восстанавливает выросшее сужение из снапшота, симметрично. Рассогласования нет.
7. **Windowed без сужения:** рост окна на границе + `ensureVisible` после `replaceRange` — вставка видна; outer bounds null → клампов нет, поведение согласовано с контрактом («то же для видимого окна»).
8. **replaceRegion (yank с активным регионом, замена диапазона):** для достижимых регионов (`from` внутри среза, `to ≤ конец среза`) арифметика показывает `editedEndLineExclusive ≤ end + delta` — раздувания нет; `yankPop` после граничной вставки работает уже внутри выросшего сужения (ветка 2, `end + delta`) — хвост замены виден.
9. **Точка вставки в конце файла:** `lineOfAbsoluteOffset` клампится в последнюю строку; при сужении до EOF последняя строка внутри диапазона — слипание видно; рост клампится `lineCount`, «лишней» строки за EOF нет.
10. **IME-пути не затронуты:** `onTextChanged`/`onWindowTextChanged` имеют собственное следование окна/сужения (`replaceWindowEdit`, `keepNarrowingCoveringWindow`) и через `applyMxEdit` не ходят — регрессий от diff нет.
11. **Диагностика — проводка полна:** `AndromacsApplication.crashLogPath` (ставится в `installDiagnostics` до установки handler'а) → `MainActivity` → `AppRoot(diagnosticsCrashLogPath = null по умолчанию)` → `DiagnosticsRoute(crashLogPath = null)` → `factory(crashLogPath = null)` → VM. Дефолты прямых вызовов/тестов не сломаны.
12. **Диагностика — отказоустойчивость:** отсутствующий файл/нечитаемый путь → `IOException`/`SecurityException` → `null`, секция опускается (покрыто 2 тестами); пустой файл → `null`. Отчёт не падает.
13. **Диагностика — main-поток/размер:** `report()` вызывается из `onClick` (main), `readLines()` читает файл целиком ДО `takeLast(400)`. Размер файла ограничен ротацией `CrashLogHandler` (512 КБ + один отчёт, `appendBytes`/`rotate`) — чтение ≤ ~0.5 МБ на main-потоке приемлемо; кап строк ограничивает clipboard-payload. Патологического неограниченного роста нет. Замечание: кап применяется после полного чтения (не потоковый хвост) — при текущей ротации не дефект.
14. **Запреты контракта:** wire-контракт спек не менялся (файлы спек не тронуты); `diagnostics`-логгер/`CrashLogHandler` не тронут (в `AndromacsApplication` только публикация пути, поведение handler'а идентично); файлы вне заявленного списка не менялись (docs-реестры — штатное сопровождение).
15. **Тесты-дискриминаторы:** новый JVM-тест на старом коде падает на `assertEquals(EditorWindow(1, 6))` (старая ветка отсутствовала, сужение статично); route-репро на старом коде падает на видимости `Row A`/`Row C` (срез не меняется). Тавтологий в них нет, кроме D-3. Route-репро действительно повторяет алгоритм владельца: регион 3 строк → `M-w` → общий ring → EditorRoute с `NarrowingSession` (фокус поддерева, windowed-файл ~8115 строк, окно == сужению 115 строк < minLines 400) → `M->` → `C-y` ×5.

**Наблюдения (вне скоупа, не дефекты этого diff):**
- `mxInsertText`/query-replace на границе конца сужения с многострочным текстом вызывают `applyMxEdit` без точного конца (`editedEndLineExclusive = 0`): слипшийся хвост может остаться невидимым (рост только на `delta`). Пре-существующее поведение, контракт фиксирует только путь `replaceRange` — кандидат на follow-up, не блокирует T-335.
- Правило «вставка на границе конца растит диапазон (Emacs point-max)» не зафиксировано в тексте S-017 (FR-3/FR-4 описывают статический диапазон поддерева). Рекомендуется ред./amend S-017 после исправления D-1/D-2, чтобы семантика границ была в спеке, а не только в task-контракте.

## Вердикт

**Не закрывать до исправления D-1 и D-2 (major).** Blocker'ов нет.

Фикс закрывает ТОЧНЫЙ алгоритм владельца (копия 3 строк повестки без завершающего `\n`, `delta > 0`) и наблюдаемость краша (проводка краш-лога полна, отказоустойчива, ограничена ротацией). Однако граничная семантика, заявленная в AC-2 («конец = max(end + delta, конец правки)»), реализована неполно и с перебором:
- D-1: однострочная вставка на границе (`delta = 0`) всё ещё невидима — тот же корень M80, тривиальная вариация алгоритма владельца;
- D-2: вставка с завершающим `\n` включает в сужение нетронутую следующую строку — нарушение FR-3/FR-4 S-017 и собственного докстринга.

Оба дефекта — в двух точках (`delta == 0` early-return / guard `delta != 0` и формула `lineOf(after) + 1`), оба имеют JVM-репродьюсеры выше. D-3/D-4 (minor) — исправить попутно: содержательный ассерт живости и сверка числа тестов прогоном. После фикса — прогон JVM-сьюты + route-репро + новых репродьюсеров D-1/D-2 (они обязаны стать регресс-защитой), затем повторное ревью круга 2.
