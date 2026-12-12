# T-385 VisibleProjection — независимое ревью, круг 2

Дата: 2026-12-12. Роль: R-REVIEW-IND.

## Вердикт

**NO-GO для текущего diff: найден воспроизводимый stale-callback путь, который удаляет скрытые байты (B-1). Одновременно общий результат T-385 остаётся `DECISION INCOMPLETE`: обязательные state+scroll и memory ворота ещё не выполнены (B-2, B-3).**

**Go, ADR и задачи этапов 3–5 запрещены.** B/C не подставлять, Outline не восстанавливать. NO-GO относится к текущему harness/diff; после исправления B-1 нужен новый прогон и новое независимое ревью. Открытые B-2/B-3 в любом случае не позволяют объявить итоговый Go.

| Severity | Количество |
|---|---:|
| blocker | 3 |
| major | 2 |
| minor | 2 |
| **Итого** | **7** |

## Вход и ограничение проверки

Использованы только S-066, task-контракт T-385 и `build/review-t385/review-fixes.patch` (включая код и отчёт, содержащиеся в этом diff). Предыдущие ревью и история реализации не использовались как основание выводов.

**Это статическое ревью.** Все три попытки запустить read-only shell-команды получили `Permission denied: shell`, поэтому тесты не запускались, а существование и содержимое внешних log/XML/AAR-артефактов не проверялись. Числа PASS из авторского отчёта ниже не считаются независимо воспроизведёнными.

---

## Blockers

### B-1. `projectionVersion` расходится с `projection.version`; stale callback после edit/reveal или cancel принимается и может удалить скрытый текст

**Severity: blocker. Нарушены S-066 FR-11/FR-12, §7 «скрытый ввод» и T-385 AC-3/AC-6.**

`compileEdit()` выдаёт `projection.version + 1`, но не продвигает отдельное поле `projectionVersion`:

- `VisibleProjectionSpikeHarness.kt:106` — независимый счётчик;
- `:269-275` — source edit меняет только `projection.version`;
- `:171-182` — `cancelComposition()` использует отставший `projectionVersion`;
- `:208-214`, `:302-322` — reveal/visibility также используют отставший счётчик.

После первой принятой правки `projection.version == 1`, но `projectionVersion == 0`. Последующий `revealAllForTest()` делает `projectionVersion++` и снова выдаёт версию 1 при неизменном `editCount`. Токен `(identity, editCount=1, version=1)`, выданный до reveal, поэтому проходит guard на `:134-139`. `cancelComposition()` после хотя бы одной принятой правки имеет ту же коллизию: отмена не меняет версию base projection.

Тест `lateCompositionCallbacksAfterCancelWithoutVisibilityChange_areRejected` (`VisibleProjectionSpikeTest.kt:380-402`) начинает с `editCount=0/version=0` и не покрывает последовательность «принятая правка → composition → cancel → late callback». Общий stale-тест на `:525-545` захватывает токен только **до** первой правки и тоже не обнаруживает повторное использование версии.

**Тест-репродьюсер A — фактическое удаление скрытого диапазона:**

```kotlin
@Test
fun stalePreRevealCallbackAfterAcceptedEdit_cannotDeleteHiddenSource() {
    val c = foldedController()
    c.selectVisible(TextRange(8))
    c.onFieldChange(
        TextFieldValue(c.field.text.replaceRange(8, 8, "A"), TextRange(9)),
    )
    // Теперь projection.version=1, editCount=1, но projectionVersion=0.
    val issued = c.projection
    val late = TextFieldValue(c.field.text, c.field.selection)
    val before = c.source // "* Head\nSECRET\nbAody\n* Tail\n"

    c.revealAllForTest() // Повторно выдаёт editCount=1, version=1.
    c.onVersionedFieldChange(
        issued.bufferIdentity, issued.editCount, issued.version, late,
    )

    assertEquals(1, c.staleCount)
    assertEquals(before, c.source)
}
```

На текущем коде stale-guard не срабатывает. Diff между полным revealed source и старой visible строкой сводится к удалению source range `[7,14)` внутри одного revealed run; joint-guard этого больше не запрещает. Фактический результат — `"* Head\nbAody\n* Tail\n"`: `SECRET\n` удалён, `editCount` и `undoCount` увеличены.

**Тест-репродьюсер B — непосредственно cancel после предшествующей правки:**

```kotlin
@Test
fun lateCallbackAfterCancelFollowingAcceptedEdit_isRejected() {
    val c = foldedController()
    c.selectVisible(TextRange(8))
    c.onFieldChange(
        TextFieldValue(c.field.text.replaceRange(8, 8, "A"), TextRange(9)),
    )
    val issued = c.projection
    val composing = TextFieldValue(
        c.field.text.replaceRange(9, 9, "X"),
        TextRange(10),
        TextRange(9, 10),
    )
    c.onVersionedFieldChange(
        issued.bufferIdentity, issued.editCount, issued.version, composing,
    )
    c.cancelComposition() // version остаётся равной issued.version
    val before = c.source

    c.onVersionedFieldChange(
        issued.bufferIdentity, issued.editCount, issued.version,
        TextFieldValue(composing.text, composing.selection),
    )

    assertEquals(before, c.source)
    assertEquals(1, c.staleCount)
    assertEquals(1, c.undoCount)
}
```

Сейчас поздний commit добавляет `X`, `staleCount` остаётся 0, а undo становится 2. До исправления нельзя утверждать ни stale safety, ни невозможность скрытого edit. Версии должны быть строго монотонными и едиными для edit/cancel/reveal/visibility; нужны оба регрессионных теста выше и вариант с deferred visibility.

### B-2. Обязательный public `TextFieldState` + `ScrollState` путь и chunk/anchor/handle сценарий не реализованы

**Severity: blocker для Go; состояние — `DECISION INCOMPLETE`, а не доказанный технический No-Go.**

Текущий Composable использует только legacy `BasicTextField(value = TextFieldValue)` (`VisibleProjectionSpikeHarness.kt:376-396`). В diff нет `TextFieldState`, переданного `scrollState`, читаемого chunk offset/anchor или теста `stateInternalScroll_chunkShiftThenRealHandleDrag_preservesProjectionAndAnchor`.

`SemanticsActions.ScrollBy` в `syntheticMegabyte...` (`VisibleProjectionSpikeTest.kt:702-708`) доказывает лишь наличие внутренней прокрутки. Он не проверяет сохранение абсолютного visual anchor при chunk shift. Отдельный handle-тест выполняется на маленьком поле и не связан с ≥1 МиБ/chunk threshold/composition. Это ровно оставляет открытым интеграционный риск ADR-0020, зафиксированный в §7 отчёта из diff.

**Тест-репродьюсер/обязательный недостающий гейт:** реализовать на public state overload сценарий ≥1 МиБ + giant fold + многоэкранный visible text:

1. выполнить реальные swipes через несколько chunk thresholds;
2. во время counter-scroll проверить single-flight и тот же абсолютный visual anchor;
3. после shift выполнить настоящий drag обеих selection handles и проверить точный canonical source selection;
4. повторить shift при активной composition и убедиться, что он deferred;
5. после каждого шага проверить неизменные source bytes/dirty/undo и отсутствие hidden semantics.

До фактического PASS этого теста и повторения IME/a11y-матрицы на том же overload текущие 45/45 legacy PASS не закрывают Go.

### B-3. Memory budget не является тестовым воротом; для 1 МиБ нет даже сопоставимого замера

**Severity: blocker для Go; состояние — `DECISION INCOMPLETE`.**

В `large400kFixture...` heap вычисляется на `VisibleProjectionSpikeTest.kt:633` и `:661`, но результат только печатается на `:662`. Тест пройдёт при любом положительном `heapDelta`. В `syntheticMegabyte...` (`:665-724`) heap/memory вообще не измеряется. Авторский отчёт прямо называет +3 519 344 байта «GC-noisy факт, не бюджет» и оставляет memory budget открытым.

Таким образом, обязательный S-066 §7/T-385 AC-5 memory-бюджет не имеет PASS/FAIL. Печать числа и отсутствие FATAL не равны зелёному бюджету.

**Тест-репродьюсер отсутствия ворот:** запустить оба large-file теста с дополнительным удерживаемым массивом, заведомо превышающим согласованный бюджет, перед конечным замером. Оба теста останутся зелёными: 400 КиБ лишь напечатает увеличенный delta, а 1 МиБ его не заметит. Нужен отдельный воспроизводимый тест со стабилизированной методикой замера и явными assertions для 400 КиБ и ≥1 МиБ, включая giant fold, серию правок, selection/scroll и save. Численный порог должен ссылаться на действующий бюджет, а не выбираться по одному удачному прогону.

---

## Majors

### M-1. Реальные Gboard/Unexpected проверяют direct commit, но не реальные composing update/cancel; cancel подменён ручным вызовом controller

**Severity: major; обязательная IME-строка не может быть отмечена полным PASS.**

В `RealImeProjectionSpikeTest.kt:242-300` системные клавиатуры действительно используются, но проверки последовательности прямо требуют отсутствие `composition=TextRange`. Это хорошее доказательство direct commit/delete, но не composing update/cancel.

Composing update/commit/cancel находятся в другом классе и идут через вручную созданный `InputConnection`. Особенно показателен `compositionCancel...`: `VisibleProjectionSpikeTest.kt:361-370` вызывает `connection.closeConnection()` и затем **напрямую** `controller.cancelComposition()`. Ни IME, ни Compose не вызывают этот test-only метод в проверяемом сценарии. Поэтому тест доказывает поведение вручную вызванной модели, а не фактический жизненный цикл отмены у Gboard/Unexpected.

**Тест-репродьюсер:** добавить `RealImeProjectionSpikeTest` сценарий, который:

1. через реальную клавиатуру входит в composition и падает, если `callbackLog` не содержит non-null composition (direct commit не засчитывается);
2. при активной composition запрашивает fold/window shift;
3. выполняет cancel средствами реальной IME и проверяет восстановление base selection/text без source/dirty/undo;
4. воспроизводит late commit/update выданной версии и требует stale reject.

Если на доступной клавиатуре невозможно получить composition, строка обязана быть `NOT-RUN` с `DECISION INCOMPLETE`; существующие direct-commit PASS не должны закрывать её в отчёте.

### M-2. Restart-loop PASS опирается на одно сравнение `mServedInputConnection` без positive control и без счётчика restart

**Severity: major; доказательство AC-3 не фальсифицируемо в текущем виде.**

`selectionStorm_realComposeInputDoesNotRestartServedConnection` (`RealImeProjectionSpikeTest.kt:302-316`) сравнивает строку `dumpsys input_method` до и после 20 selection updates. Нет доказательства, что выбранная строка обязана измениться при каждом `restartInput` на данном API/AVD, нет счётчика restart/start-input событий и нет контроля, который deliberately вызывает restart. `waitForIdle()` ожидает Compose, но не гарантирует завершение внешнего IME restart-цикла.

Следовательно, отчётная строка «restart/selection echo PASS» сильнее фактического наблюдения «одинаковый served-connection token на двух снимках».

**Тест-репродьюсер/контроль пробы:**

1. зафиксировать observable;
2. явно вызвать `InputMethodManager.restartInput()` для served view ровно один раз;
3. дождаться внешнего IME idle и доказать, что observable регистрирует этот restart;
4. затем выполнить selection storm и проверить нулевое число restart за весь интервал наблюдения, включая завершающую паузу.

Если явный restart не меняет `mServedInputConnection`, текущий тест воспроизводимо даёт ложный PASS и должен использовать другой публично наблюдаемый счётчик/лог. Positive control обязателен независимо от результата этой пробы.

---

## Minors

### m-1. Cut/paste exact assertion зависит от неинициализированного системного clipboard

**Severity: minor (надёжность обязательного доказательства).**

`copySelection...` предварительно записывает sentinel `EMPTY`, а `cutAcrossFoldJoint...` (`VisibleProjectionSpikeTest.kt:507-523`) — нет. Exact expected `"\nbody\n"` уже мог остаться в clipboard после copy-теста или другого прогона. Тогда отказ записи clipboard со стороны CutText может быть маскирован, а последующий paste всё равно получит ожидаемую строку.

**Тест-репродьюсер (mutation):** оставить в clipboard заранее `"\nbody\n"`, подавить только clipboard-write у CutText, сохранив delete/reject и paste. При благоприятном порядке текущие assertions могут остаться зелёными. В начале cut-теста нужно записать отличный sentinel и лишь затем выполнять CutText; итоговый exact clipboard assertion сохранить последним действием.

### m-2. Handwriting preview и последующий perform не разделены промежуточными reject/reveal assertions

**Severity: minor (точность обязательного доказательства).**

В `handwritingDeleteAtFoldJoint_previewThenRevealReject` после preview проверяются только source/`SECRET` (`RealImeProjectionSpikeTest.kt:384-388`). `rejectCount == 1` проверяется лишь после preview **и** perform (`:389-393`). Поэтому тест не различает ожидаемую последовательность «preview ничего не отклоняет, perform даёт один reveal+reject» и ошибочную «preview уже сделал reject, perform вернул SUCCESS как no-op». Dirty и projection/field baseline после preview также не зафиксированы.

**Тест-репродьюсер:** test-double, в котором preview вызывает reveal+reject, а perform завершается `HANDWRITING_GESTURE_RESULT_SUCCESS` без callback, проходит текущие итоговые source/reject/undo assertions. Сразу после preview нужны `rejectCount=0`, `revealCount=0`, `undoCount=0`, `dirty=false` и неизменная projection; после perform — ровно один reject/reveal при неизменных bytes/dirty/undo.

---

## Что в текущем diff подтверждено статически

Эти пункты не отменяют находки выше:

- **Canonical selection affinity:** есть точные forward/backward assertions на joint (`VisibleProjectionSpikeTest.kt:278-293`) и mapping `14..19`/`19..14` для selection, начинающегося на joint (`:260-275`). Non-collapsed mapping использует START для min и END для max (`VisibleProjectionSpikeHarness.kt:341-352`), не расширяя видимое выделение на скрытый диапазон.
- **Code points:** вызовы `deleteSurroundingTextInCodePoints` покрывают fold joint и удаление целого surrogate-pair emoji внутри run (`VisibleProjectionSpikeTest.kt:295-318`).
- **BEGV/EGV:** есть точные source assertions для внутренней правки и вставок на обеих границах с явной affinity (`:564-584`); outside-текст остаётся неизменным.
- **Copy/cut/paste:** добавлены точные строки clipboard и точный source после paste, а не только проверка `SECRET` (`:492-523`); остаётся изоляционный m-1.
- **Handwriting:** используются публичные gesture API, проверяется `HANDWRITING_GESTURE_RESULT_SUCCESS`, baseline source взят до preview; требуется уточнение m-2.
- **Save/bytes:** существует реальный `EditorViewModel.load → onTextChanged → save` с exact byte-array comparison для BOM+CRLF/no-final-newline, final newline, 400 КиБ и ≥1 МиБ (`:124-151`, `:601-623`, `:643-645`, `:721-723`). Это доказывает сериализацию через VM с capturing repository, но не закрывает memory/performance ворота B-3 и не является замером production disk/CAS save.
- **Скрытие от IME/semantics:** candidate A передаёт в field только visible text; есть `InputText`, `EditableText`, `FillableData`, before/after и visible layout assertions. Отдельный B-control воспроизводит raw hidden access и не предлагается как fallback.
- **Границы задачи:** production editor, feature-toggle, новый write-path, собственный InputConnection/LazyColumn и ADR в diff не добавлены.

## Артефакты и отчётность

Отчёт в diff содержит координаты/SHA-256 локальных Compose 1.10.2 AAR, имена javap-файлов, команды, пути log/XML, матрицу 45/45 и отдельный §7 с `DECISION INCOMPLETE`. Это необходимая трассировка, но из-за запрета shell в данном ревью файлы `build/T-385-*.log`, connected XML и javap/AAR-артефакты **не проверены**. Поэтому авторские 45/45, unit 481/481 + 1346/1346, guards 134/134, check.sh и Maestro PASS не подтверждаются этим ревью как свежие факты.

Кроме того, M-1/M-2 означают, что строки composing cancel и restart в матрице следует понизить до незакрытых даже при наличии зелёного XML. B-1 опровергает безусловный PASS stale/visibility safety самим кодом текущего diff.

## Минимальные условия следующего ревью

1. Исправить единый monotonic versioning и добавить оба B-1 регрессионных теста; доказать зелёный полный spike-набор.
2. Выполнить public `TextFieldState`+`ScrollState` blocking-сценарий и повторить обязательную матрицу на нём.
3. Добавить фактические memory-budget PASS/FAIL для 400 КиБ и ≥1 МиБ.
4. Закрыть реальную composition/cancel и restart positive-control evidence либо честно оставить `DECISION INCOMPLETE`.
5. Усилить clipboard/preview assertions и предоставить свежие log/XML для нового кода.
