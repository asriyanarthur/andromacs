# T-387 — независимое ревью, круг 1

**Verdict: FAIL.**  
**Blocker: 0 · Major: 4 · Minor: 1.**

Входы: только S-066, ADR-0027, извлечённый контракт T-387 и
`build/review-t387/round1.diff` (`d46b9e86..54b8b3ff`). Код, тесты, Gradle,
adb и сборку не запускал; production/test не редактировал. Репродьюсеры ниже —
тесты, которые нужно добавить/выполнить после исправления; в этом круге они не
запускались.

## Major

### M-1. Same-frame `consumed → ordinary/commit` теряет команду; RET в MC может не выйти из режима и fan-out'ить следующий символ

**Файлы/строки:**

- `app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt:702-706`
  (`DeferredCommand` хранит ровно один `action`; diff 2937-2941);
- `EditorScreen.kt:3108-3128`: каждый transformation **перезаписывает**
  `consumedInput.action`, включая запись `null` для обычного текста, а observer
  исполняет только последнее значение (diff 4432-4453);
- `EditorScreen.kt:3060-3100`: решение `mcActive`/prefix принимается до того,
  как отложенная команда предыдущего transformation изменила состояние
  (diff 4384-4424).

`InputTransformation` допускает несколько команд до одного conflated
`snapshotFlow`-наблюдения. Но, в отличие от очереди `ProjectedEditSession`,
`DeferredCommand` очередью не является:

1. consumed RET ставит `{ mc?.toggleMode() }`;
2. следующий обычный `commitText("x")` в том же UI-batch видит всё ещё
   `mcActive == true`, записывает `consumedInput.action = null` и принимается
   session;
3. observer делает fan-out `x`, поскольку MC ещё активен, а `take()` возвращает
   `null` — выход из MC потерян.

Это нарушает T-387 AC-2/AC-5 и observer-timing требование ADR-0027 §§3-4.
Два consumed-commit подряд также оставляют только последний. Более того,
resolve второй prefix-dependent команды происходит до исполнения первой.

**Тест-репродьюсер (instrumented, существующий `EditorMultiCursorTest` либо
новый State route guard):**

1. Открыть реальный `EditorRoute` на `* A\n* B\nbody\n* C\n`, поставить master
   на `body` и активировать второй курсор существующим `mcMarkNextLines` путём.
2. Получить настоящий `InputConnection` сфокусированного State-поля.
3. Выполнить в **одном** `runOnUiThread`, без промежуточного observer:

   ```kotlin
   connection.beginBatchEdit()
   connection.commitText("\n", 1) // IME RET: выйти из MC без newline
   connection.commitText("x", 1)  // следующий live direct commit
   connection.endBatchEdit()
   ```

4. После `waitForIdle()` требовать: MC неактивен, newline не вставлен, `x`
   вставлен только у бывшего master, ровно один обычный undo-шаг для `x`.

Текущий код даёт `mcActive == true`, не выполняет отложенный RET и fan-out'ит
`x` на оба курсора.

**Формы класса:** `consumed → ordinary` — проверено по коду, primary repro;
`consumed → consumed` — проверено по коду (last-write-wins), отдельно не
запускалось; `ordinary → consumed` и prefix-after-prefix — не проверено и должны
быть закрыты paired same-frame тестами вместе с primary.

---

### M-2. Deferred visibility + explicit selection использует visible offsets старой проекции после commit/reissue

**Файл:** `app/src/main/java/com/example/andromacs/feature/editor/StateVisibleProjectionAdapter.kt:281-302`
(diff 5860-5881).

В `syncVm(selection)` порядок такой:

```kotlin
val shown = session.requestVisibility(...) // при composition откладывается
apply(shown, previous)
val visible = session.projection.toVisibleSelection(selection, START) // СТАРАЯ projection
...
finishComposition() // commit + deferred visibility могут сменить projection
...
apply(session.select(visible), shown) // visible уже от СТАРОЙ projection
```

То есть `visible` вычисляется до `finishComposition()`. Если terminal commit
автоматически применяет отложенное окно (что прямо закреплено новым
`aVisibilityRequestDuringAComposition_waitsForItAndIsAppliedOnce`), старый
visible offset применяется уже к новому окну. Следующий ввод идёт в неверную,
но видимую source-позицию. Это нарушает ADR-0027 §§4/6 и T-387 AC-2/AC-4;
наличие отдельного теста deferred visibility без explicit selection этот путь не
покрывает.

**Тест-репродьюсер (добавить в `EditorStateProjectionTest`, настоящий
`InputConnection` + production adapter):**

1. Source: `ab\ncd\nef\ngh\n`; начальное окно `[0,7)` (`ab\ncd\n`), caret=4.
2. Начать `setComposingText("X", 1)` на caret=4 и синхронно вызвать
   `adapter.sync()`; source пока неизменён.
3. До terminal observer запросить новое окно `[3,12)` и одновременно explicit
   canonical selection `point(1)`:

   ```kotlin
   host.window = listOf(SourceRange(3, 12))
   adapter.syncVm(point(1))
   ```

   `point(1)` видим в старом окне, поэтому ветка `toVisibleSelection` обязательно
   выполняется. Commit `X` находится внутри нового окна, поэтому результат не
   зависит от reveal/clamped-caret особого случая.
4. После завершения требовать `adapter.absoluteSelection == point(1)`.
   Текущий код вызывает `select(visible=1)` уже на новом окне и ставит caret в
   source offset 4.
5. Для проверки последствия сделать `commitText("Q", 1)` + `sync()` и требовать
   source `aQb\ncXd\nef\ngh\n`. Текущий путь даёт `ab\ncQXd\nef\ngh\n`.

**Формы класса:** deferred window + explicit collapsed selection — проверено,
primary repro; deferred window + non-collapsed/reversed selection — не проверено;
deferred visibility без explicit selection — имеющийся instrumented guard
покрывает, дефект этой ветки не приписывается.

---

### M-3. Обе ветки M-w переводят selection через `origin + visibleOffset`, а не через двусторонний mapping; copy через fold joint возвращает не canonical bytes

**Файл:** `app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt`:

- M-x ветка `:2254-2262` (diff 3826-3835);
- hardware/keymap ветка `:2956-2964` (diff 4340-4349).

Обе ветки для non-collapsed selection делают:

```kotlin
origin + selection.min to origin + selection.max
```

Это верно только для одного contiguous run. У `VisibleProjection` с несколькими
runs visible coordinate не равна `source - origin`: между ними находятся hidden
bytes. При этом адаптер уже имеет правильный `field.absoluteSelection`, а
контракт требует canonical source range / `projection.canonicalText`. Ни одного
нового canonical copy/kill guard или вызова `canonicalText` в diff нет.

**Тест-репродьюсер (instrumented `EditorScreen` с test `StateProjectionHost`,
два прогона: M-x и hardware M-w):**

1. Source: `* Head\nSECRET\nbody\n* Tail\n`; visible ranges:
   `[0,7)` и `[14,26)`. Поле показывает `* Head\nbody\n* Tail\n`.
2. Установить visible selection `[6,9)` — от newline заголовка через joint до
   конца `bo`.
3. В `onKillRingSave` возвращать именно
   `source.subSequence(start, end).toString()` и дополнительно записывать
   полученный range. Выполнить M-w.
4. Требовать canonical range `[6,16)` и clipboard `\nSECRET\nbo`; source,
   selection и folds не меняются.

Текущий код передаёт `[6,9)` и копирует `\nSE`: скрытое содержимое не
возвращается canonical-диапазоном, а конечный point затем вычисляется из уже
неверного range. Это прямое нарушение ADR-0027 §5 и T-387 AC-3.

**Формы класса:** M-x M-w и hardware M-w — проверено, одинаковый дефект;
non-mutating copy через reversed selection — не проверено; ordinary kill/cut и
retry-after-reveal в изменённых hunks не показаны, их нельзя считать закрытыми
этим diff — нужны отдельные exact source/clipboard/point repro guards, как
требует AC-3.

---

### M-4. Memory gate не обнаруживает линейную утечку с постоянным paired delta

**Файл:** `app/src/androidTest/java/com/example/andromacs/feature/editor/EditorStateProjectionMemoryTest.kt:335-348`
(diff 1555-1568).

Единственные leak assertions:

```kotlin
assertFalse(finalDeltas.zipWithNext().all { (a, b) -> b > a })
```

для heap и PSS. Они отклоняют только строго возрастающую последовательность
**paired deltas**, но не рост retained heap между циклами. При утечке одного
large-буфера на каждый measured cycle delta `large - baseline` обычно остаётся
постоянной: предыдущие утечки уже входят в heap обеих сторон следующей пары.

Например, серия final heap deltas `[1 MiB, 1 MiB, 1 MiB, 1 MiB, 1 MiB]`
одновременно:

- проходит median budget `<= 3 × file`;
- даёт `zipWithNext().all { b > a } == false`, поэтому leak assertion PASS;
- соответствует пяти дополнительно удержанным MiB после пяти циклов.

Это не выполняет обязательные leak assertions T-387 AC-6 / ADR-0027 §8.

**Тест-репродьюсер (mutation control memory suite):**

1. В test-only large-ветке каждого measured cycle удерживать в статическом
   списке ещё один `EditorBuffer` с полным large source; baseline не удерживать.
2. Прогнать существующий paired protocol. При paired deltas около одного file
   size на каждом cycle текущие median и monotonic assertions остаются зелёными,
   хотя retained heap large-side растёт на один файл за цикл.
3. Исправленный guard обязан сделать этот mutation control красным по абсолютному
   settled retained росту серии (отдельно от median per-stage budget), сохранив
   signed raw PSS/heap samples.

**Формы класса:** constant linear leak — primary repro; строго растущий leak —
текущий predicate ловит; плато/ступенчатый и утечка только в промежуточном stage
— не проверено текущими final-only assertions.

## Minor

### m-1. Предустановленный Unexpected Keyboard любой версии принимается за pinned 2.2.1

**Файл:** `scripts/connected-shard.sh:89-99` (diff 8201-8211).

SHA-256 официального APK проверяется только внутри ветки «package отсутствует».
Если `pm path juloo.keyboard2` уже успешен, версия и происхождение пакета вообще
не проверяются; затем `ime enable`/`ime list` пропускают его в обязательный
real-IME suite. Это противоречит комментарию «Use only the pinned official
2.2.1 release» и делает connected-результат невоспроизводимым на нечистом AVD.

**Тест-репродьюсер:**

1. Предустановить на оба тестовых AVD Unexpected Keyboard версии, отличной от
   2.2.1 (тот же package/id), не предоставлять pinned APK.
2. Запустить provisioning `connected-shard.sh` и затем проверить
   `dumpsys package juloo.keyboard2` / `versionName`.

Текущий скрипт не падает и не переустанавливает пакет: обязательные UK tests
выполняются на непinned версии. Provisioning обязан проверять версию/подпись
пакета также при уже установленном package и при несовпадении устанавливать
проверенный APK либо fail-closed.

## Итог

PASS невозможен: воспроизводимо нарушены same-frame command semantics,
selection после deferred reissue, canonical copy через hidden joint и
обязательная leak-проверка memory protocol. Для следующего круга primary должен
закрыть перечисленные формы классов, а не только четыре primary-примера.
