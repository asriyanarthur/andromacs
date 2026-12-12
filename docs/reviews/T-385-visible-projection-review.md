# T-385 VisibleProjection — независимое ревью (R-REVIEW-IND)

Дата: 2026-12-12. Ревьюер: Kimi K3.1 Pro, независимый контекст.

## Вердикт

**NO-GO для представленной ревизии кандидата A. Go не обоснован; ADR и задачи этапов 3–5 запрещены.**

Основание технического No-Go — воспроизводимый по supplied code stale callback после отмены composition: старый IME callback сохраняет действующие identity/editCount/projection version и выполняет отложенную правку (B-1). Это нарушает S-066 FR-11 и T-385 AC-3/AC-6. Независимо от исправления B-1 решение также остаётся **decision incomplete** до фактического PASS всех пропущенных обязательных проверок и бюджетов, перечисленных ниже.

Кандидат B корректно выполняет роль falsification-control: его собственные тесты показывают чтение скрытого raw-текста IME, скрытый composing edit и hardware Delete по скрытому символу. B небезопасен и не может заменять A. Этот вердикт не является основанием восстанавливать Outline или второй UI.

| Severity | Count |
|---|---:|
| blocker | 1 |
| major | 5 |
| minor | 0 |

## Область и метод

Использованы только:

1. `docs/specs/S-066-editor-only-org-buffer.md`;
2. `docs/tasks/T-385-visible-projection-spike.md`;
3. `build/review-t385/spike.patch`.

**Это статическое ревью. Gradle, adb, connected-тесты, реальные IME/TalkBack/handwriting и check-90 независимо не перезапускались.** Указанные в авторском отчёте логи, XML, AAR/javap и screenshots не входили в разрешённые входы и поэтому не проверялись. Утверждения о PASS рассматривались как авторские заявления, а не как воспроизведённые ревьюером факты. B-1 и M-1 ниже получены детерминированным разбором переходов состояния в поставленном Kotlin-коде, а не из истории реализации.

## Что подтверждает diff

- Изменения ограничены `app/src/androidTest/.../spike/` и документацией. **Production-изменения, production feature-toggle, новый write-path, зависимости и ADR в patch отсутствуют.**
- A действительно передаёт в `BasicTextField` строку видимой проекции; decoration рисуется отдельно и не добавляется в field text.
- B намеренно использует raw `TextFieldValue` плюс non-identity `VisualTransformation`; тесты B фиксируют unsafe raw/IME semantics, а не отсутствие crash.
- В diff есть код реальных Gboard/Unexpected Keyboard key-тестов, bound TalkBack с `ACTION_SET_TEXT` и public handwriting gesture API. Их достаточность для Go оценена отдельно ниже.

## Findings

### B-1 — blocker: отмена composition без pending visibility не инвалидирует IME callback

**Место:** `VisibleProjectionSpikeHarness.kt`, `VisibleProjectionSpikeController.cancelComposition()` и `onVersionedFieldChange()`; patch lines 733–791.

`cancelComposition()` восстанавливает `projection = base` и прежние `source/editCount`, но не увеличивает `projectionVersion`. Если `pendingVisibility == null`, `applyPendingVisibility()` ничего не делает, поэтому projection version остаётся прежней. Поздний callback, захвативший identity/editCount/version до cancel, проходит stale-check и применяется к source.

Существующий `compositionCancel_restoresBaseAndAppliesDeferredVisibilityWithoutEdit()` маскирует дефект: в нём всегда есть pending visibility, которая после cancel увеличивает version, а поздний callback вообще не посылается.

**Тест-репродьюсер** (добавить в `VisibleProjectionSpikeTest`; ожидается FAIL на supplied code):

```kotlin
@Test
fun lateCommitAfterCompositionCancelWithoutVisibilityChange_isRejected() {
    val c = foldedController()
    c.selectVisible(TextRange(8))
    val issued = c.projection
    val composing = TextFieldValue(
        c.field.text.replaceRange(8, 8, "X"),
        TextRange(9),
        TextRange(8, 9),
    )

    c.onVersionedFieldChange(
        issued.bufferIdentity, issued.editCount, issued.version, composing,
    )
    c.cancelComposition() // pendingVisibility == null
    val before = c.source

    // Поздний commit из отменённой IME-сессии; composition уже null.
    c.onVersionedFieldChange(
        issued.bufferIdentity,
        issued.editCount,
        issued.version,
        TextFieldValue(composing.text, composing.selection),
    )

    assertEquals(before, c.source)
    assertEquals(1, c.staleCount)
    assertEquals(0, c.undoCount)
}
```

По текущему коду вместо этого получается `source == "* Head\nSECRET\nbXody\n* Tail\n"`, `staleCount == 0`, `undoCount == 1`. Cancel должен инвалидировать выданную IME-сессию независимо от наличия pending visibility; затем нужен повторный real-InputConnection прогон, включая поздний commit и поздний composing update.

### M-1 — major: canonical absolute selection и visible copy расходятся на fold joint из-за одного affinity для обоих концов

**Место:** `VisibleProjectionSpikeHarness.kt`, `toAbsoluteSelection()`; patch lines 934–948. Тесты selection/copy не покрывают этот случай.

`toAbsoluteSelection()` применяет один `jointAffinity` и к start, и к end. Для folded fixture visible selection `[0,7)` заканчивается ровно на joint. С default `START` end отображается не в конец первого source-run (`7`), а в начало второго (`14`). Поэтому absolute range включает скрытые `SECRET\n`, хотя выделенный и копируемый Compose-visible текст — только `* Head\n`.

Это надо явно разрешить до Go: FR-13 требует canonical source range для region/kill/copy и тестово определённого включения скрытого текста. Сейчас absolute selection уже содержит hidden range, а `copySelection_clipboardContainsOnlyVisibleText` одновременно утверждает visible-only copy; согласованность и последующий hidden-edit guard не доказаны.

**Тест-репродьюсер:**

```kotlin
@Test
fun visibleSelectionEndingAtJoint_hasDefinedCanonicalSourceRange() {
    val c = foldedController()
    c.selectVisible(TextRange(0, 7), SpikeAffinity.START)

    // Для visible-only canonical range:
    assertEquals(TextRange(0, 7), c.absoluteSelection)
    assertEquals(
        c.field.text.substring(0, 7),
        c.source.substring(c.absoluteSelection.min, c.absoluteSelection.max),
    )
}
```

Фактический `absoluteSelection` на supplied code — `TextRange(0,14)`, а source substring — `"* Head\nSECRET\n"`. Если продуктовое решение намеренно включает hidden subtree, тест должен вместо этого зафиксировать такой canonical range и доказать одинаково явную семантику copy/kill/cut/reveal для forward и backward selection при обоих affinity. Текущий набор не фиксирует ни безопасный вариант.

### M-2 — major: обязательная IME/visibility-матрица реализована не полностью

**Место:** все spike-тесты; особенно `VisibleProjectionSpikeTest` и `RealImeProjectionSpikeTest`.

1. В patch нет ни одного вызова `deleteSurroundingTextInCodePoints`, хотя S-066 §7 прямо включает его в минимальную матрицу. Обычный `deleteSurroundingText` и hardware keys не заменяют code-point API на surrogate boundary.
2. Gboard и Unexpected Keyboard проверяются только одной реальной клавишей `q`. Composing update/commit/cancel выполняются вручную через полученный `InputConnection`, а не реальными клавиатурными сессиями. Таким образом риск поведения двух обязательных реальных IME при composition остаётся NOT-RUN.
3. `staleCallbackAndSelectionEcho_cannotWriteOrRestartContent()` напрямую вызывает controller. `contentReissueCount` увеличивается только самим controller после source edit и не считает `InputMethodManager.restartInput`; тест не может обнаружить реальный restart/echo loop в Compose.
4. Narrowing проверен одной вставкой внутри диапазона. Нет правок на BEGV/EGV и выбора affinity на границах. `foldUnfoldWindowShiftAndHiddenReveal_areViewOnly()` вызывает общий `revealAllForTest()`, но не навигацию к конкретному hidden match с последующим точным reveal.

**Минимальный тест-репродьюсер пробелов для code-point/joint** (обязательный новый PASS, а не подмена остальных строк):

```kotlin
@Test
fun deleteInCodePointsAtFoldJoint_revealsAndRejects() {
    val source = "* Head\nSECRET\n😀body\n"
    val secondRun = source.indexOf("😀")
    show(VisibleProjectionSpikeController(
        source,
        listOf(0 to 7, secondRun to source.length),
    ))
    select(TextRange(7))
    val connection = inputConnection()

    composeRule.runOnUiThread {
        connection.deleteSurroundingTextInCodePoints(0, 1)
    }

    assertRejected(source)
}
```

Также нужен complementary inside-run test: caret после `😀`, `deleteSurroundingTextInCodePoints(1,0)` удаляет ровно один emoji, сохраняет скрытые байты и не оставляет broken surrogate. Для закрытия finding обязательны реальные Gboard/Unexpected composing update/commit/cancel, наблюдаемый bounded restart/selection echo через настоящий Compose input path, BEGV/EGV boundary edits и targeted hidden-match reveal. До их фактических PASS это `decision incomplete` по T-385 AC-6.

### M-3 — major: часть safety-тестов даёт ложный PASS и не является guard

**Место:** `copySelection_clipboardContainsOnlyVisibleText()` и `handwritingDeleteAtFoldJoint_previewThenRevealReject()`.

#### Copy

Тест предзаполняет clipboard значением `"EMPTY"`, а после Copy проверяет только non-null и отсутствие `SECRET`.

**Мутационный репродьюсер:** полностью убрать/сломать dispatch `SemanticsActions.CopyText`, оставив assertions без изменения. Clipboard останется `"EMPTY"`; оба assertions пройдут, хотя copy не произошёл. Для исходного selection `[6,12)` обязательна проверка:

```kotlin
assertEquals("\nbody\n", copied)
```

Для cut/paste аналогично нужен точный expected source и exact clipboard, а не только `contains("body")`, `contains("SECRET")` и счётчик undo.

#### Handwriting preview

`before` присваивается только **после** `previewHandwritingGesture()`. Если preview уже изменил source, последующее `assertEquals(before, controller.source)` примет изменённое состояние за эталон.

**Мутационный репродьюсер:** в test-only preview path удалить скрытый символ до текущего `before = controller.source`, а perform оставить reject без правки. Текущие assertions на равенство source, `rejectCount == 1` и `undoCount == 0` могут пройти несмотря на скрытую preview-правку. Эталон надо захватывать до preview и отдельно проверять:

```kotlin
val initial = controller.source
composeRule.runOnUiThread {
    assertTrue(connection.previewHandwritingGesture(gesture, CancellationSignal()))
}
assertEquals(initial, controller.source) // сразу после preview
assertTrue(controller.source.contains("SECRET"))
// Затем perform и повторная проверка initial.
```

Поскольку эти строки используются как доказательства copy/handwriting hidden-safety, их текущие PASS не закрывают соответствующие AC.

### M-4 — major: large-file, byte-exact save и бюджеты не проверены acceptance-тестами

**Место:** `large400kFixture_giantFoldedSubtree_hasSmallFieldAndEditableSource()`, `syntheticMegabyte_giantFoldedSubtree_noBinderOverflowAndNoHiddenSemantics()`, `bomCrlfEofEmptyAndAllHidden_keepExactSourceOutsideEdit()` и раздел 6 авторского отчёта.

- «Save» в обоих large-тестах представлен только `controller.source.toByteArray()`. Ни существующий EditorBuffer/save-pipeline, ни запись во временную fixture-копию, ни CAS/conflict/recovery не вызываются. Это не доказывает T-385 AC-5 «save» и S-066 byte-exact сохранение.
- BOM/CRLF/final-newline тест сравнивает Kotlin `String` и её новую UTF-8 сериализацию в памяти. Он полезен для pure mapping, но не проверяет bytes после реального save.
- Latency и heap только печатаются; threshold/assertion отсутствует. Авторский отчёт прямо называет heap delta «GC-noisy факт, не бюджет», а сравнение с существующим perf guard откладывает до вердикта. Следовательно, latency/memory budgets не имеют PASS.
- Нет large-file autofill binder transaction; проверка `InputText`/`FillableData` на маленьком harness не эквивалентна обязательному large autofill риску. «Opening» также заменено чтением всего файла и конструированием controller, а не существующим editor open path.

**Тест-репродьюсер/обязательный acceptance:** для 400 КиБ и ≥1 МиБ giant-folded fixture на временных копиях выполнить существующие open → fold/unfold → type/selection/scroll → **save-buffer**; затем сравнить полный expected byte array (отдельно BOM + CRLF, LF, final/no-final newline) с прочитанным файлом. Latency p95/warm/cold, ANR, autofill binder и memory должны иметь assertions против действующих бюджетов docs/11/ADR-0020, а не только `println`. Любой отсутствующий бюджет остаётся NOT-RUN и запрещает Go.

### M-5 — major: отчёт не содержит завершённого AC-6/AC-7 decision artifact

**Место:** `docs/reviews/T-385-visible-projection-spike-report.md` в patch.

- В шапке прямо указано «Вердикт пока не вынесен»; однозначного Go/No-Go отчёт не формулирует.
- Раздел 3 всё ещё говорит «Остальная матрица будет добавлена после фактических прогонов», а раздел 6 — что perf comparison «выполняется … до вердикта Go». Это незавершённые условия, а не PASS.
- Матрица раздела 5 содержит имена тестов, но не обязательный явный PASS/FAIL статус каждой строки и не число tests/failures/skips из XML.
- Для AC-7 cited facts включают `check.sh`, spike XML/log и perf log, но не содержат ссылок/результатов для `:core:editor:test`, `:app:testDebugUnitTest`, отдельного connected-прогона существующих editor guards и `.maestro/check-90.sh`.

**Воспроизводимая проверка gate:** из supplied report невозможно сопоставить каждую обязательную команду T-385 с фактическим зелёным XML/log и нулём обязательных SKIP. До закрытия finding нужно выполнить и приложить результаты как минимум:

```bash
./gradlew :core:editor:test :app:testDebugUnitTest
ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class="$SPIKE_EDITOR_GUARDS"
.maestro/check-90.sh
```

А также полный spike connected-набор после исправлений B-1/M-1/M-3. Для каждой обязательной строки следует записать фактический PASS/FAIL, test counts и artifact. Отсутствие результата трактуется строго как decision incomplete, не как Go.

## Итоговая оценка рисков

| Область | Оценка supplied diff |
|---|---|
| Production isolation | PASS по diff: production code/toggle/write-path отсутствуют |
| B falsification | PASS как контроль; B технически unsafe и не fallback |
| A hidden-joint guard | Частично реализован, но безопасность не подтверждена из-за B-1, M-1 и M-3 |
| Mapping/affinity | Не закрыто: canonical range/copy на joint расходятся (M-1) |
| IME/composition/selection/stale | FAIL по stale-after-cancel (B-1); обязательные real-IME строки неполны (M-2) |
| Unicode/CRLF/BOM/EOF/narrowing | Есть pure-String smoke; code-point API, boundary cases и реальный byte save не закрыты |
| Large files/perf/autofill | Есть нагрузочные probes и числа, но нет обязательных budget/save PASS (M-4) |
| Реальные Gboard/Unexpected/TalkBack/handwriting | Код probes есть; composition, restart loop и ряд assertions недостаточны (M-2/M-3) |
| Go/ADR/этапы 3–5 | **Запрещены** |

После исправлений требуется новый полный фактический контур и повторное независимое ревью. Авторские зелёные заявления без перечисленных исправлений и обязательных фактических PASS не могут превращаться в Go.
