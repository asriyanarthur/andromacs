# R-REVIEW-IND — T-385 VisibleProjection, круг 7

- **Verdict: NO-GO.**
- **Счётчик: 2 blocker / 2 major / 0 minor.**
- **Режим: static-only.** Тесты, Gradle, adb и Maestro не запускались по условию задания. Заявленные PASS в комментариях/task-файле не использовались как доказательство.
- Вход ограничен ровно S-066, T-385 и `review-round7.patch`.

NO-GO является техническим, а не только следствием отсутствующих логов: в полном State-адаптере возможна запись в source по stale projection version с последующим post-mutation `check`, а State+ScrollState теряет selection при window shift. Это прямо попадает под S-066 §7 (`stale versions не пишут`, `composition/selection не теряются`). Дополнительно остаются decision-incomplete гейты.

## Дефекты

### B-1 — blocker: pending State transformation принимается после смены projection version; source меняется до аварийного post-guard

**Место:**

- `StateVisibleProjectionSpikeHarness.kt`, `inputTransformation` (patch lines 2522–2537): pending item получает `currentToken`.
- `replaceVisibility` (patch lines 2830–2874): увеличивает `projectionVersion` и переиздаёт field.
- `observeWithoutComposition` (patch lines 2649–2674): проверяет только `item.base`/текст, но не `item.issued`.
- `compileVisibleEdit` (patch lines 2677–2755): параметр `issued` попадает только в trace; сравнения `issued != currentToken` нет. `source = newSource` выполняется на patch line 2737, а согласованность проверяется лишь на lines 2667–2670/2748.
- `deliverPrecomputed` (patch lines 2561–2565) всегда возвращает `RejectStale` без разбора token. Поэтому тесты `stateStaleCandidateAfterAcceptedEditAndReveal_cannotWriteHiddenSource`, `statePrecomputedCandidate_afterNoNetFinish_isRejected` и real-IME late-candidate assertions не проверяют реальный pending-Transformation путь.

**Механизм.** В одном UI-batch `commitText` ставит pending transformation с token N. До `syncPublicState` view-only reissue поднимает version до N+1 и возвращает field к base. Если runs/visible text те же, проверки base проходят, stale transformation компилируется и мутирует `source`. Затем `check(observed.text == projection.visibleText)` падает, потому что observed относится к переизданному base, а projection уже к candidate. То есть post-guard обнаруживает рассинхронизацию **после** записи, что запрещено T-385 «Риски/запреты».

**Нарушение:** S-066 FR-11, AC-5 и T-385 AC-3/AC-6: stale version обязан быть отвергнут до source mutation.

**Тест-репродьюсер для `StateVisibleProjectionSpikeTest`:**

```kotlin
@Test
fun statePendingCommit_beforeObserver_thenProjectionReissue_isRejectedBeforeMutation() {
    show()
    select(TextRange(8))
    val connection = inputConnection()
    val before = controller.source
    var failure: Throwable? = null

    composeRule.runOnUiThread {
        assertTrue(connection.commitText("A", 1)) // pending token N, observer ещё не вызван
        controller.requestVisibility(listOf(0 to 7, 14 to 26)) // token N+1, тот же visible text
        failure = runCatching { controller.syncPublicState() }.exceptionOrNull()
    }

    // Текущий код: source уже содержит A; обычно failure != null из-за
    // "Accepted State value diverged from projection".
    assertEquals("postFailure=$failure", before, controller.source)
    assertNull(failure)
    assertEquals(0, controller.editCount)
    assertEquals(0, controller.undoCount)
    assertFalse(controller.dirty)
    assertEquals(1, controller.staleCount)
}
```

UI-thread batching исключает промежуточный `snapshotFlow` collect между commit и reissue. Существующий unconditionally-rejecting `deliverPrecomputed` этот сценарий не воспроизводит.

### B-2 — blocker: State internal window shift безусловно стирает caret/selection

**Место:** `StateScrollProjectionSpikeTest.kt`, `StateScrollProjectionSpikeController.beginShift`, patch lines 1698–1710:

```kotlin
tokenController.reissueVisibleWindow(
    ranges = listOf(lineStarts[targetStart] to lineStarts[targetEnd]),
    selection = TextRange.Zero,
)
```

Каждый forward/backward chunk shift, включая deferred resume, заменяет selection на `0,0`, хотя source/dirty/undo остаются неизменными. Тест `stateInternalScroll_chunkShiftThenRealHandleDrag_preservesProjectionAndAnchor` маскирует дефект: после positive-control handle drag он сам ставит `selection = TextRange.Zero` на patch lines 1902–1905 и далее проверяет только anchor/source/dirty/undo. Handle drag повторяется лишь после всех shifts.

**Нарушение:** S-066 §7 Go (`composition/selection не теряются`), FR-14, T-385 AC-3/AC-4. View-only window shift не должен молча заменять пользовательскую selection нулевым caret, особенно когда source range сохраняется в overlap старого и нового окна.

**Тест-репродьюсер для `StateScrollProjectionSpikeTest`:**

```kotlin
@Test
fun stateChunkShift_preservesSelectionWhoseSourceRunIsRetained() {
    show()
    inputConnection()
    val start = controller.visibleOffsetNearViewport(6) // строка остаётся после shift на 6 строк

    composeRule.runOnUiThread {
        controller.state.edit { selection = TextRange(start, start + 2) }
        controller.syncPublicState()
    }
    scrollBy(10_000f)
    val before = controller.tokenController.absoluteSelection
    assertFalse(before.collapsed)

    assertTrue(tryShiftAndAssertAnchor())

    // Текущий код даёт collapsed selection у source offset нового visible offset 0.
    assertEquals(before, controller.tokenController.absoluteSelection)
}
```

Для backward/deferred shift нужен тот же oracle по canonical absolute selection и направлению selection, а не только по pixel anchor.

### M-1 — major: обязательная connected-команда контракта не запускает ни одного State test class

**Место:** `T-385-visible-projection-spike.md`, lines 120–121. Фильтр `android.testInstrumentationRunnerArguments.class` содержит только:

- `SelectionHandleProjectionSpikeTest`
- `VisibleProjectionSpikeTest`
- `ProjectionFalsificationSpikeTest`
- `RealImeProjectionSpikeTest`

В него не входят `StateTokenFeasibilitySpikeTest`, `StateScrollProjectionSpikeTest`, `StateVisibleProjectionSpikeTest`, `StateRealImeProjectionSpikeTest` и `StateProjectionMemorySpikeTest`. Следовательно, документированный обязательный прогон проверяет legacy A/B, но не кандидат A на public State: same-frame, State safe-edit, real Korean composing/cancel, State scroll и memory остаются вне этой команды.

**Нарушение:** T-385 AC-6/AC-7 (воспроизводимая полная матрица и фактические обязательные зелёные результаты).

**Тест-репродьюсер:** выполнить ровно connected-команду из контракта, затем проверить XML:

```bash
grep -R -E 'State(Token|Scroll|Visible|RealIme|ProjectionMemory).*SpikeTest' \
  app/build/outputs/androidTest-results/connected
```

Для закрытия гейта XML всех пяти State classes обязаны существовать и иметь `failures=0`, `errors=0`, `skipped=0`; фильтр текущей команды их не порождает.

### M-2 — major: числовой memory-budget пропускает неограниченный PSS growth и не измеряет peak

**Место:** `StateProjectionMemorySpikeTest.kt`:

- `StateMemorySample` (patch lines 725–731) берёт `min()` из пяти post-GC samples, а не peak/high-water mark.
- `assertMemoryBudget` (patch lines 799–814) вычисляет и печатает `pssDeltaKb`, но assert существует только для `heapDelta in 0..3 * sourceBytes`.
- Открытие/fold/scroll/save измеряются лишь последующим settled sample; промежуточные heap/PSS peaks не проверяются. Сравнения порога 3× и 300 ms с действующими docs/11/ADR-0020 бюджетами в supplied diff нет.

Таким образом, произвольный native/graphics/PSS рост совместим с PASS, а кратковременное превышение heap исчезает до post-GC минимума. Это не доказывает T-385 AC-5 memory-бюджет.

**Тест-репродьюсер внутри `StateProjectionMemorySpikeTest`:**

```kotlin
@Test
fun stateMemoryBudget_rejectsPssRegression() {
    val baseline = StateMemorySample(
        retainedHeapSamples = listOf(1_000),
        pssSamplesKb = listOf(100_000),
    )
    val large = StateMemorySample(
        retainedHeapSamples = listOf(1_000), // heapDelta = 0, в пределах 3 * 1024
        pssSamplesKb = listOf(900_000),      // +800 MiB PSS
    )

    assertThrows(AssertionError::class.java) {
        assertMemoryBudget("pss-repro", 1024, baseline, large)
    }
}
```

Текущая реализация не бросает `AssertionError`: PSS только логируется. Для peak-oracle аналогично нужен сценарий, где промежуточный sample превышает budget, а post-GC settled samples равны baseline.

## Обязательные гейты: что закрыто и что остаётся

### Статически подтверждено по diff

1. **Test-only containment:** все изменения находятся в `app/src/androidTest`; production editor, feature-toggle и production fallback не добавлены. Candidate B изолирован в отдельном falsification-control harness.
2. **Public API поверхность:** в State harness используются `BasicTextField(state=…)`, public `TextFieldState`, `InputTransformation` и параметр `scrollState`; внешний scroll modifier/captured Compose lambda для State-протокола не используются. Reflection/private Compose API в supplied diff не найдены.
3. **Нет нового production write-path:** large/exact-save проверки вызывают существующий `EditorViewModel.save()` с test fake repository; production save-pipeline не изменён.
4. **Содержательный код real-composing проверок добавлен:** Gboard Korean тесты проверяют промежуточные `바`/`박`, отсутствие source/undo во время composing, deferred visibility, commit/cancel и следующий live key. Это не вакуумные assertions, но без результата прогона гейт не закрыт.
5. Узкий `StateTokenProjectionSpikeController` имеет явную token/base проверку в `decide`; однако эта защита не перенесена в полный `StateVisibleProjectionSpikeController` — см. B-1.

**Фактически закрытых обязательных runtime-гейтов по supplied inputs нет:** patch не содержит XML/log/артефактов PASS, а независимый круг выполнен static-only.

### Оставшиеся NOT-RUN/недоказанные пробелы

1. **T-385 AC-1:** в supplied diff нет разбора именно локальных Compose 1.10.2 AAR/classes.jar, путей/hashes и фактических `javap` сигнатур/ограничений для InputConnection/semantics. Использование public imports не заменяет этот обязательный artifact gate.
2. **T-385 AC-2:** нет accepted replacement **forward selection целиком внутри одного run** на State. `stateCollapsedForwardBackwardSelectionAndUnicode_stayInsideSourceRun` проверяет collapsed insert и backward `(13,10)` replacement; forward selections в других тестах идут на joint и reject. Нужен, например, `TextRange(10,13) -> "R"` с exact source/hidden/undo assertions.
3. **T-385 AC-3:** реальные composing update/commit/cancel реализованы только для Gboard Korean; Unexpected Keyboard имеет real commit, но не real composing update/cancel. Фактические результаты обеих клавиатур в diff отсутствуют.
4. **T-385 AC-5:** отсутствуют проверяемые latency/autofill/memory logs и сравнение с действующими docs/11/ADR-0020 бюджетами. Название `noBinderOverflow` само по себе не является большим real-autofill/accessibility binder-тестом. Memory oracle дополнительно дефектен (M-2).
5. **T-385 AC-6:** отсутствует полный reproducible PASS/FAIL matrix artifact; B-1/B-2 уже дают FAIL независимо от остальных строк.
6. **T-385 AC-7:** в supplied inputs нет фактических зелёных XML/log для build, `:core:editor:test`, `:app:testDebugUnitTest`, editor guards, `check.sh`, Maestro `00,90` и `check-90`. Connected State-гейт к тому же исключён документированной командой (M-1).
7. Dogfood APK не требуется для test-only T-385 и не counted as gap; финальный owner dogfood S-066 AC-7 относится к последующему интеграционному гейту.

## Решение по этапам 3–5

**ADR, DECISIONS и задачи этапов 3–5 запрещены.** Для изменения вердикта необходимы регрессии B-1/B-2, исправление воспроизводимых команд и memory oracle, затем фактические полные зелёные State/IME/a11y/large-save/editor-guard результаты и новое независимое ревью. B/C не подставляются автоматически; Outline/второй UI не восстанавливаются.
