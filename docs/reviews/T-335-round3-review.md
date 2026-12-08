# Ревью T-335 круг 3 (дельта) — закрытие N-1 и регрессии формулы maxOf

- **Роль:** независимый ревьюер (R-REVIEW-IND), свежий контекст.
- **Дата:** 2026-12-08.
- **Объект:** незакоммиченный diff рабочего дерева к HEAD `4e4f51d` (13 файлов, +514/−25) + untracked `docs/tasks/T-335-yank-narrowed-crash.md`.
- **Вход:** отчёт круга 2 (`T-335-round2-review.md`, N-1 major + два репродьюсера), контракт T-335 (AC-2), S-017 FR-4 c амендом T-335, S-059 FR-5/FR-6, сам `git diff`. История реализации не запрашивалась.
- **Объём:** только дельта круга 3 — ветка 2 `shiftNarrowingForMxEdit`, два новых регресс-теста, уточнение аменда S-017, счёт тестовой базы. Остальное проверено кругами 1/2.

## Метод

1. Diff снят `git diff` / `git diff --numstat` (shell ревьюера ограничен `git diff*`/`git log*`/`git show*`; прогонов нет — read-only).
2. Окружающий код прочитан (не менялся): `EditorViewModel` (`applyMxEdit`, `shiftNarrowingForMxEdit`, `replaceRange`, `yank`/`yankPop`/`setMark`, `lineOfAbsoluteOffset`, `revalidateWindow`, `resolveNarrowing`/`windowFor`, `undo`/`restoreHistory`), `EditorBuffer` (`parseEditedText` — финальный `\n` не добавляет пустую строку; `editableText`, `windowText` c `require(end ≤ lines.size)`), `KillRing` (`push`/`head`/`older` — `olderIndex`).
3. Оба репродьюсера круга 2 пересчитаны вручную по строкам/смещениям (LF-пространство) и сверены с новыми тестами; дискриминативность проверена пересчётом на коде ДО фикса N-1 (состояние круга 2 восстановлено по отчёту круга 2 — вход сверки, не история реализации).
4. Числа гейтов приняты как заявленные, сверены арифметически по diff.

Дельта круга 3 локализована: ветка 2 (`EditorViewModel.kt:1465–1476`) + комментарий, 2 новых `@Test` в `EditorViewModelMarkTest`, уточнение аменда S-017, docs-реестры (STATE/BACKLOG/CHANGELOG/task). Диагностика (`DiagnosticsViewModel`, `AndromacsApplication`) идентична проверенной кругами 1/2 (кап 400 строк, `IOException`/`SecurityException` → null, только публикация пути; конструкция `CrashLogHandler` не тронута). Запреты контракта соблюдены: S-059/S-029 не менялись, файлов вне заявленного списка нет.

## N-1 (major) — ЗАКРЫТ

Ветка 2 (`editedLine < current.endExclusive`, правка ВНУТРИ диапазона) теперь симметрична граничной ветке и окну (`EditorViewModel.kt:1474–1475`):

```kotlin
maxOf(current.endExclusive + delta, editedEndLineExclusive)
    .coerceAtLeast(current.startLine + 1),
```

Кламп `coerceAtLeast(start + 1)` сохранён; guard `delta == 0 && editedEnd <= 0` (`:1460`), граничная ветка (`:1477–1483`) и оконная ветка (`:1418–1424`) не изменены относительно проверенного состояния круга 2.

### Репродьюсер A — `M-y` после вставки целых строк с `\n` (пересчёт)

Буфер `"* A\n* B\nbody\n* C\n"`: строки 0–3, lineCount 4, сужение `[1,3)`; смещения: строка 0 — 0–3, строка 1 — 4–7, строка 2 — 8–12, строка 3 — 13–16, длина 17. Ring: `push("rowA")`, `push("rowA\nrowB\nrowC\n")` → items = [trailing, rowA], `olderIndex = 0`; `head()` = trailing, `older()` → индекс 1 = `"rowA"` (KillRing.kt:49–53 — подтверждено).

1. `yank(13)` → `replaceRange(13, 13, "rowA\nrowB\nrowC\n")` (15 симв.): next = `"* A\n* B\nbody\nrowA\nrowB\nrowC\n* C\n"`, lineCount 7, `delta = +3`; `after = 28`, `after − 1 = 27` — `\n` строки 5 (`"rowC"`, смещения 23–27) → `editedEnd = 6`; `editedLine = lineOf(old, 13) = 3 == endExclusive` → граничная ветка: `max(3 + 3, 6) = 6`, `coerceIn(2, 7) = 6` → `[1,6)`. `lastYank = [13, 28)`.
2. `yankPop()` → `replaceRange(13, 28, "rowA")`: next = `"* A\n* B\nbody\nrowA* C\n"`, строки 0–3 (`"rowA* C"` — строка 3, смещения 13–20), lineCount 4, `delta = −3`; `after = 17`, `after − 1 = 16` — символ `'A'` строки 3 → `editedEnd = 4`; `editedLine = lineOf(7-строчного буфера, 13) = 3 < 6` → **ветка 2**: `max(6 − 3, 4) = 4`, `coerceAtLeast(2) = 4` → **`[1,4)`**. `revalidateWindow`: 4 ≤ 4 — сужение живо.
3. Срез `windowText([1,4))` = строки 1–3 = `"* B\nbody\nrowA* C\n"` — слипшийся хвост `rowA` ВИДЕН. Полный текст `"* A\n* B\nbody\nrowA* C\n"`.

**На коде ДО фикса N-1:** ветка 2 = `(6 − 3).coerceAtLeast(2) = 3` → `[1,3)`, срез `"* B\nbody\n"` — `rowA` невидим. Тест `yankPop after trailing-newline yank keeps the replacement tail visible` падает на `assertEquals(EditorWindow(1, 4))` (факт `[1,3)`) и на ассерте среза — **точный дискриминатор** ✓.

Сверка с тестом: ассерты `EditorWindow(1, 6)` после yank, `EditorWindow(1, 4)` после yankPop, срез `"* B\nbody\nrowA* C\n"`, текст `"* A\n* B\nbody\nrowA* C\n"` — совпадают с пересчётом посимвольно; тест СТРОЖЕ репродьюсера круга 2 (точный срез + полный текст вместо `contains`). ✓

### Репродьюсер B — `C-y` с регионом до point-max (пересчёт)

Тот же буфер/сужение `[1,3)`, ring `push("rowA")`.

1. `setMark(8)` — mark = 8 (начало `"body"`, строка 2 внутри среза).
2. `yank(13)` → `replaceRange(8, 13, "rowA")`: next = `"* A\n* B\nrowA* C\n"`, строки 0–2 (`"rowA* C"` — строка 2, смещения 8–15), lineCount 3, `delta = −1`; `after = 12`, `after − 1 = 11` — символ `'A'` строки 2 → `editedEnd = 3`; `editedLine = lineOf(old, 8) = 2 < 3` → **ветка 2**: `max(3 − 1, 3) = 3`, `coerceAtLeast(2) = 3` → **`[1,3)`**.
3. Срез `windowText([1,3))` = `"* B\nrowA* C\n"` — вставка видна; текст `"* A\n* B\nrowA* C\n"`.

**На коде ДО фикса N-1:** `(3 − 1).coerceAtLeast(2) = 2` → `[1,2)`, срез `"* B\n"` — вставка целиком невидима. Тест `region yank ending at point-max keeps the merged tail visible` падает на `assertEquals(EditorWindow(1, 3))` (факт `[1,2)`) и на ассерте среза — **точный дискриминатор** ✓.

Сверка с тестом: `EditorWindow(1, 3)`, срез `"* B\nrowA* C\n"`, текст `"* A\n* B\nrowA* C\n"` — совпадают с пересчётом; тест строже репродьюсера круга 2. ✓

Оба теста — JVM, паттерн `EditorViewModelMarkTest` (`loaded(...)` c `narrowingSession`; начальное сужение `[1,3)` подтверждается `resolveNarrowing`/`windowFor`: range `1..2` → `EditorWindow(1, 3)`, `looksLikeFocusHeadline` — строка 1 `"* B"` ✓; `windowController` в JVM-тестах null — оконная ветка не участвует, потребитель только сужение).

## Регрессии формулы maxOf в ветке 2 — проверено, нет

1. **Чистая вставка внутрь — no-op.** `L = editedLine ≤ end − 1` (ветка 2), `k` = число `\n` вставки = `delta`. Последний вставленный символ — строка `L + k` нового буфера → `editedEnd = L + k + 1 ≤ (end − 1) + k + 1 = end + delta`. С завершающим `\n`: `editedEnd = L + k ≤ end + delta − 1`. `maxOf` не меняет результат ✓.
2. **Удаление / пустая замена — прежнее поведение.** `text == ""` → `after == from` → `editedEnd = 0` (`replaceRange:1826–1830`). `maxOf(end + delta, 0)` + `coerceAtLeast(start + 1)` тождественны старой формуле `(end + delta).coerceAtLeast(start + 1)` при любом `delta ≤ 0` (отрицательный `end + delta`(old) клампится в `start + 1`; новый `maxOf` даёт 0 → тот же кламп) ✓.
3. **Замена внутри, НЕ достающая до границы — no-op; рост ровно на 1 только в целевом кейсе.** `T = lineOf(old, to)`: без завершающего `\n` `editedEnd = T + delta + 1`, с ним — `T + delta`. При `T ≤ end − 1` оба ≤ `end + delta` (no-op). При `T == end` (регион до point-max) без `\n`: `editedEnd = end + delta + 1` — рост ровно до слипшейся тронутой строки, симметрично граничной ветке; нетронутые строки за `editedEnd` не включаются. Перебора нет ✓.
4. **Правка НАД диапазоном:** ветка 1 (`editedLine < startLine`, сдвиг обеих границ на `delta`) не тронута дельтой круга 3 ✓.
5. **Границы клампов.** Сверху: `editedEnd = lineOf(next, after − 1) + 1 ≤ lineCount` всегда (`lineOfAbsoluteOffset` возвращает ≤ `lineCount − 1`; `after − 1 ≤ length − 1` гарантировано `after ≤ length` и `after > from ≥ 0`); `end + delta ≤ oldLineCount + delta = lineCount` (инвариант `end ≤ oldLineCount`: `windowFor` проверяет при установке, все ветки сохраняют). Значит `maxOf ≤ lineCount` — `require` в `windowText` не сработает. Снизу: `coerceAtLeast(start + 1)` сохранён. Экстремальный кейс `start + 1 > lineCount` (массивное удаление до EOF изнутри сужения) — поведение ДО фикса идентично (`maxOf` с `editedEnd ≤ lineCount` не меняет кламп), `revalidateWindow` роняет сужение (`focusLost`), краша нет; вызов `windowText` всегда после revalidate ✓.
6. **Undo/redo-снапшоты:** `previousSnapshot` снимается ДО мутации (`:1396`), `restoreHistory` не тронут; граничный тест ассертит возврат текста и сужения `[1,3)` после undo — арифметика сошлась. Фикс N-1 механизм снапшотов не меняет ✓.
7. **Вызывающие с `editedEnd = 0`** (`mxInsertText`, query-replace): ветка 2 ≡ `end + delta` c клампом — идентично состоянию круга 2; граничная/оконная ветки при `editedEnd = 0` не изменены дельтой круга 3 (поведение проверено кругом 2, п. 6) ✓.
8. **Координаты:** `editedLine` — СТАРЫЙ буфер, `editedEnd` — НОВЫЙ; `EditHistory.record` возвращает тот же instance (круг 2, п. 2) — смешения пространств нет; дельта круга 3 проводку не меняла ✓.

## Аменд S-017 FR-4 — соответствует коду

Новая формулировка (diff S-017, +11 строк) сверена поклаузально:

1. «вставка ТОЧНО на границе конца … конец растёт до exclusive-конца последней ТРОНУТОЙ строки» — граничная ветка: для вставки на границе `editedEnd ≥ end + delta` всегда (`end + k + 1` без `\n`, `end + k` с ним) → `maxOf` = `editedEnd` ✓.
2. «завершающий `\n` вставки НЕ включает нетронутую следующую строку» — конец по `after − 1` (D-2, не изменён) ✓.
3. **«то же — для замены, заканчивающейся на границе конца (`C-y` с регионом до point-max, `M-y`)»** — НОВАЯ клауза круга 3, покрывается веткой 2 `maxOf` (репродьюсеры A/B: рост до `end + delta + 1` — слипшаяся строка видна); замена, якоренная НА границе (`editedLine == end`), покрывается граничной веткой (`delta > 0 || editedEnd > end`) ✓.
4. «вставка выше диапазона сдвигает обе границы» — ветка 1 ✓.
5. «удаление на границе конца (**правка, только удаляющая содержимое**) диапазон не двигает» — `editedLine == end`, `text == ""` → `editedEnd = 0`, `delta < 0` → условие граничной ветки false → `else -> return` ✓. Неоднозначность круга 2 («правка» читалась как любая, включая замену-вставку) устранена уточнением в скобках ✓.

Наблюдение (не дефект): удаление региона, НАЧИНАЮЩЕГОСЯ внутри и заканчивающегося на границе (kill региона до point-max), сжимает конец на `delta` через ветку 2 (`editedEnd = 0`) — это «диапазон следует правкам» (удалённое содержимое было внутри), а не «удаление на границе» клаузы 5 (та — про правку, якоренную на границе, `from == boundary`). Наблюдаемого расхождения аменда с кодом нет.

## Счёт тестовой базы — сходится (арифметически)

- База HEAD: старая сторона diff `docs/STATE.md` — «unit 1264/0» ✓.
- Новые `@Test` в diff (подсчёт по полному diff тестовых файлов):
  - `EditorViewModelMarkTest` (+151/−0): **5** — «граница» multi-line (`yank at the narrowing end boundary…`), D-1 (`single-line yank…`), D-2 (`yank ending with newline…`), **N-1-A** (`yankPop after trailing-newline yank…`), **N-1-B** (`region yank ending at point-max…`) ✓;
  - `DiagnosticsViewModelTest` (+56/−0): **3** (хвост краш-лога в отчёте; отсутствие файла; нечитаемый путь) ✓;
  - `SharedKillRingFlowTest` (+135/−0): +1 — **androidTest** (connected), в unit-счёт правильно не входит; «репро (2/2)» = 1 существующий + 1 новый ✓.
- `git diff --numstat`: во всех трёх тестовых файлах **0 удалений** → удалённых `@Test` нет; прочие файлы diff — main-исходники/docs, `@Test` не содержат.
- Итого: 1264 + 5 + 3 = **1272** = заявлено в контракте («1272/0», состав «граница, D-1, D-2, N-1×2, 3 диагностики» — точно совпадает с diff) и новом STATE («unit 1272/0»). ✓ (Прогон не выполнялся — read-only; число принимается как заявленное.)

## Гейты

- JVM чистый прогон **1272/0** — заявлен в контракте/STATE, арифметика сходится (выше). Регресс-тесты N-1-A/B присутствуют в diff и входят в заявленный счёт.
- Connected (репро `SharedKillRingFlowTest` 2/2 + `EditorScreenTest` 89) — по истории задачи круг 3 «**в прогоне**». Закрытие T-335 требует завершённого connected-гейта (R-REVIEW-IND не подменяет прогон).
- Dogfood новой сборки (AC-3, краш-фактор устройства) — наблюдение владельца по чек-листу задачи, не ревью-гейт.

## Дефекты

**Новых дефектов в дельте круга 3 нет: 0 blocker / 0 major / 0 minor.** N-1 закрыт корректно, регрессий формулы `maxOf` не найдено (проверки 1–8 выше), аменд соответствует коду, счёт сходится.

## Вердикт

**T-335 можно закрывать** при выполнении обязательных условий:

1. **Гейты завершены:** connected-прогон (репро 2/2 + `EditorScreenTest` 89) зелёный — сейчас «в прогоне» по истории задачи; заявленный чистый unit 1272/0 подтверждён владельцем/исполнителем как завершённый.
2. **Регресс-тесты в сюите:** N-1-A (`yankPop after trailing-newline yank…`) и N-1-B (`region yank ending at point-max…`) остаются в `EditorViewModelMarkTest` (присутствуют в diff, дискриминативность подтверждена пересчётом) — вместе с граничными тестами круга 2 и route-репро.

После закрытия — dogfood новой сборки по чек-листу задачи (краш-фактор AC-3); при повторении краша отчёт диагностики теперь прикладывает стек (наблюдаемость закрыта).

## Выжимка

- N-1 (major): **закрыт** — ветка 2 = `maxOf(end + delta, editedEnd).coerceAtLeast(start + 1)`; репро A: `[1,6)`→`[1,4)`, срез `"* B\nbody\nrowA* C\n"`; репро B: `[1,3)`, срез `"* B\nrowA* C\n"` — арифметика сошлась посимвольно.
- Тесты N-1-A/B — точные дискриминаторы: на коде ДО фикса падают на `assertEquals(EditorWindow(1,4))` (факт `[1,3)`) и `assertEquals(EditorWindow(1,3))` (факт `[1,2)`).
- Регрессии maxOf: нет — чистая вставка/удаление inside no-op (`editedEnd ≤ end + delta` / `editedEnd = 0`), ветка 1/граница/окно не тронуты, `editedEnd ≤ lineCount` доказано, undo-снапшоты до мутации.
- Аменд S-017: соответствует коду; «замена на границе — растит» покрыта веткой 2 + граничной; неоднозначность «удаление/правка» устранена.
- Счёт: 1264 + 5 (MarkTest) + 3 (Diagnostics) = **1272** ✓; androidTest +1 в unit не входит; удалений @Test нет.
- Новые дефекты: **0 blocker / 0 major / 0 minor**.
- Вердикт: **T-335 можно закрывать** — условия: завершённые гейты (connected «в прогоне») + регресс-тесты A/B в сюите (присутствуют).
