# T-385 — независимое ревью R-REVIEW-IND, круг 10

**Вердикт: NO-GO — 1 blocker / 0 major / 0 minor.**

ADR, DECISIONS и задачи этапов 3–5 запрещены. Причина — воспроизводимый статически скрытый source-edit при Backspace сразу после внутреннего fold joint, если у caret сохранилась `END`-affinity. Это прямой No-Go по S-066 §7 и T-385 AC-6, независимо от заявленных зелёных прогонов.

## Входы и пределы проверки

Прочитаны ровно три разрешённых входа:

1. `docs/specs/S-066-editor-only-org-buffer.md`;
2. `docs/tasks/T-385-visible-projection-spike.md`;
3. `build/review-t385/review-round10.patch`.

Проверены статически весь diff (5 887 строк patch) и T-385 AC-1…AC-7. Тесты, Gradle, adb и IME не запускались. Заявленные в task-контракте `120/120`, `49/49`, JVM/check/Maestro и real-IME/memory PASS являются результатами автора, а **не моим запуском**. HANDOFF, авторский отчёт, прошлые ревью, XML/log и другие файлы не читались.

## Blocker

### B-1. `END`-affinity перенаправляет Backspace из начала второго visible run в скрытый диапазон; source мутирует до исключения

**Места:**

- `app/src/androidTest/java/com/example/andromacs/feature/editor/spike/StateVisibleProjectionSpikeHarness.kt`, `compileVisibleEdit`, примерно строки 356–403 нового файла; особенно patch 3262–3281 и 3292–3303;
- тот же дефект продублирован в legacy `VisibleProjectionSpikeHarness.kt`, `compileEdit`, patch 4893–4935.

Для непустого diff компилятор сначала доказывает только **visible** условие `crossesRuns == false`, но затем вычисляет `sourceStart` через глобальный `jointAffinity`:

```kotlin
val sourceStart = base.visibleToSource(oldStart, jointAffinity)
...
val editedRun = base.sourceRunAtVisible(oldStart, jointAffinity)
```

Это корректно для выбора стороны **вставки** непосредственно на joint, но некорректно для удаления внутри уже выбранного run. Если Backspace начинается на visible joint, а caret находится на один символ правее него, `END` отображает начало удаления в конец предыдущего source-run, хотя конец удаления остаётся во втором run.

**Тест-репродьюсер:** добавить в `StateVisibleProjectionSpikeTest` (существующие private helpers класса используются намеренно):

```kotlin
@Test
fun stateBackspaceAtSecondRunStart_afterEndAffinity_doesNotDeleteHiddenSource() {
    show()
    val connection = inputConnection()
    var failure: Throwable? = null

    composeRule.runOnUiThread {
        // Сохраняем END после работы на visible joint 7.
        controller.selectVisible(TextRange(7), SpikeAffinity.END)
        assertTrue(connection.setSelection(8, 8)) // после 'b', уже не на joint
        controller.syncPublicState()

        assertTrue(connection.deleteSurroundingText(1, 0))
        failure = runCatching { controller.syncPublicState() }.exceptionOrNull()
    }
    composeRule.waitForIdle()

    assertEquals("* Head\nSECRET\nody\n* Tail\n", controller.source)
    assertNull(failure)
    assertEquals(1, controller.undoCount)
}
```

Статический путь дефекта на исходном source `* Head\nSECRET\nbody\n* Tail\n` и runs `[0,7)`, `[14,26)`:

1. Видимый текст — `* Head\nbody\n* Tail\n`; visible joint — 7.
2. Caret 8 не является joint. Backspace создаёт ровно visible diff `[7,8)` = `b`.
3. `crossesRuns == false`: второй run содержит `[7,8)`; `collapsedAtJoint == false`, поскольку caret равен 8, а не 7. Следовательно, `revealAndReject` не вызывается.
4. `visibleToSource(7, END)` возвращает source 7 (конец первого run), а `visibleToSource(8, END)` — source 15.
5. `source.replaceRange(7, 15, "")` удаляет **`SECRET\nb`**, а не только `b`. Фактический source до дальнейших проверок — `* Head\nody\n* Tail\n`.
6. `editedRun` при той же `END`-affinity ошибочно выбирает первый run. Новые runs становятся `[0,6)` и `[13,25)` при длине нового source 18; `projectionFor` бросает `require(range.second <= text.length)` **после** присваивания `source`, увеличения `editCount`, установки `dirty` и увеличения `undoCount`.

То есть это не только потенциально неверный mapping: скрытые байты уже удалены и счётчики правки изменены до пост-guard/исключения. Такой post-guard не может считаться защитой по прямому риску T-385.

Существующие тесты не закрывают этот путь: joint-delete проверяется при caret ровно 7 и обычной `START`-affinity, а `stateHardwareBackspace_insideRunPreservesHiddenBytes` также использует `START`. Нет комбинации «`END` на joint → selection-only переход внутрь следующего run → Backspace».

**Что нужно для снятия:** для непустого удаления/замены вычислять source boundaries по фактически содержащему diff run, без использования insertion-only `jointAffinity` на внутреннем joint (либо reject до mutation); добавить положительный exact-byte reproducer и аналогичный guard для legacy control. Затем повторить профильный State full и полную connected-команду.

## Специально запрошенные проверки круга 10

### `prepareCompositionBase`, direct prefix и cancel

Для покрытых diff-последовательностей исправление статически делает требуемое:

- `observeComposition` и terminal `observeWithoutComposition` используют общий `prepareCompositionBase`;
- при `firstComposingOriginal > 0` команды до `sessionStart` компилируются отдельно, а composition base фиксируется уже после prefix;
- при terminal conflation итоговый candidate компилируется относительно этого base, поэтому direct prefix и composing commit дают две правки;
- `cancelComposition` восстанавливает `compositionBaseValue`, уже включающее committed prefix, и не откатывает его `source/editCount`.

Новые тесты имеют невакуумные oracle: exact source, `editCount`, `undoCount`, следующий live key и сохранение `SECRET`. Дополнительного дефекта в этих конкретных observer-inside-composition и commit-terminal-conflation путях не найдено. Это не снимает B-1.

### Stale `reissueCurrentProjection`

`reissueCurrentProjection` теперь выбирает affinities по направлению selection: для reversed selection start использует `END`, end — `START`; forward использует `START`/`END`. После reissue направление `TextRange(start,end)` сохраняется. Тесты на non-last run end проверяют одновременно visible selection, absolute selection и равенство выделенного source/visible текста, поэтому прежнее схлопывание reversed selection этими oracle действительно обнаруживалось бы.

### Остальные guards и memory protocol

- Same-frame очередь сверяет base/queued value; stale candidate не пишет source; no-net terminal bump при уже установленном composition base сохраняется.
- State chunk-shift сохраняет forward/reversed absolute selection, fail-closed отклоняет selection вне следующего chunk и содержит exact real-handle source/visible assertions.
- Visibility/reveal paths не создают source edit в проверенных обычных случаях; clamped caret получает reveal+reject перед следующей правкой.
- Memory harness выполняет cold warmup (`cycle=0`) и пять measured baseline→large циклов, хранит before/peak/immediately-after/settled, печатает все signed PSS deltas, проверяет paired median heap/PSS и отдельное воспроизводимое 5/5 или 4/5 PSS-превышение. Отдельный transient peak limit не введён, как и требует уточнение владельца.
- B-1 — оставшийся run-boundary guard defect; общее заявление о безопасности run boundaries поэтому неверно.

## AC-1…AC-7

| AC | Статический результат |
|---|---|
| **AC-1 — artifacts** | В разрешённом diff используются public `BasicTextField(TextFieldState)`, `InputTransformation`, `ScrollState`, semantics и Android `InputConnection`; private/internal Compose API или reflection не добавлены. Локальные 1.10.2 javap/AAR результаты заявлены в task-контракте; сами артефакты не входили в три разрешённых входа и не переисполнялись. |
| **AC-2 — safe edits** | **FAIL / B-1:** существует IME Backspace, удаляющий скрытый `SECRET\n` вместо одного видимого `b`, с mutation до исключения. |
| **AC-3 — IME/selection** | **FAIL / B-1** для selection/IME safety. Запрошенные direct-prefix/commit/cancel и directional stale-reissue исправления для своих сценариев подтверждаются статически; real Gboard/UK PASS не перезапускались. |
| **AC-4 — visibility/bytes** | Fold/reveal/window-only тесты содержат source/dirty/undo assertions, deferred commit/cancel пути сохраняются. Дополнительных отдельных находок нет; B-1 нарушает byte safety при редактировании. |
| **AC-5 — large/perf** | 400 КиБ/≥1 МиБ, giant fold, exact save, semantics/FillableData и stage-paired memory-бюджеты представлены в diff. Численные заявленные PASS не являются моим запуском. |
| **AC-6 — decision** | Обязательный технический **No-Go**: S-066 §7 прямо объявляет No-Go при возможном скрытом вводе. Существующая матрица не содержит B-1 reproducer. |
| **AC-7 — build/guards/review** | Полная connected-команда task-контракта включает все 9 test classes из diff и статически соответствует 120 тестам (legacy 49 + State 71). Заявленные 120/120 и остальные гейты не оспариваются как чужие прогоны, но не покрывают B-1 и потому не могут дать Go. |

## Containment и public API

Нарушений containment не найдено: все добавления находятся под `app/src/androidTest/.../spike/`; production editor, feature-toggle, зависимости и новый write-path в diff не меняются. Кандидат B изолирован в `ProjectionFalsificationSpikeTest` и явно демонстрирует unsafe raw semantics/IME, а не подставляется как fallback. Сохранение в large/byte тестах идёт через существующий `EditorViewModel`/save repository.

## Итог и следующий обязательный шаг

**NO-GO.** До следующего ревью необходимо исправить B-1, добавить точечный regression с `END`-affinity и Backspace на начале второго run, затем повторить профильный State full 49 (+ новый тест), общий connected matrix, editor guards и остальные обязательные команды T-385. До нового независимого ревью без скрытого source-edit ADR и этапы 3–5 не начинать.
