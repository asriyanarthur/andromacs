# R-REVIEW-IND T-398 — круг 1

- **Дата:** 2026-12-16
- **Ветка:** `task/T-398`
- **Вердикт:** **FAIL**
- **Blocker / major / minor:** **0 / 3 / 0**

Проверен пакет `git diff c8fa0f33` вместе с незакоммичённым diff, включая
intent-to-add `EditorProjectionScrollTest.kt`. HANDOFF, project history и прежние
review-отчёты не использовались. Production и tests не изменялись; mutation и
connected не запускались.

## Находки

### M-1 — C-2: NEW-guard не проверяет `result.masterMark`

**Файлы:**

- `app/src/main/java/com/example/andromacs/feature/editor/EditorViewModel.kt:4171-4181`
  и `:4187` — `mcMove` проверяет master point и fake point/mark, после чего
  публикует непроверенный `result.masterMark`.
- Там же `:4582-4594` и `:4638-4646` — `applyMcEdit` повторяет то же упущение уже
  для NEW coordinates: `newVisibility` применяется к `result.masterPoint` и
  `result.cursors`, но не к `result.masterMark`, который затем становится активным
  регионом.
- `app/src/test/java/com/example/andromacs/feature/editor/EditorViewModelSparseTest.kt:262-321`
  — все три новых MC-сценария вызывают `mcKeyboardQuit()` на строках 272, 294 и 311;
  активный master mark во всех NEW-coordinate проверках снят. Assertions также
  проверяют fake marks, но не master mark.

Это прямой пробел относительно C-2/AC-2: результирующие **master/fake/mark** должны
проверяться по NEW visible runs. OLD-guard самой правки не заменяет проверку
публикуемого результата. Скрытая запись этим упущением отдельно не доказывается —
следующая region-правка должна быть остановлена OLD-guard; не выполняется обязательный
инвариант отсутствия hidden active targets.

**Тест-репродьюсер:** добавить guard-тесты `mcMoveRejectsHiddenMasterMark` и
`fanOutRejectsNewHiddenMasterMark`. На существующей sparse-фикстуре с двумя `Same`
создать MC с активным master region и **не** вызывать `mcKeyboardQuit`. На тестовом
сеam результата motion/fan-out установить `masterPoint` и fake targets в NEW visible
run, а `masterMark` — в скрытое `body one` либо на `newRun.endExclusive`, который
`isVisibleMcPoint` считает скрытым. До возврата команды требуется fail-closed:
source/history не меняются и MC завершается безопасным point, либо hidden mark не
публикуется. Текущий код принимает результат, поскольку все фактически проверяемые
координаты видимы, и публикует скрытый `masterMark`.

### M-2 — C-3: source-line lookup не принадлежит projection/text snapshot

**Файл:** `app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt`.

- `:3800-3809` сохраняет в `ScrollReportSample` projection и text, но не source buffer,
  его line index либо identity/editCount.
- `:3838` переводит offset сохранённого `sample.projection` через **текущий**
  `buffer::lineOfOffset`. При conflation/sample delay это может быть line index уже
  другого текста.
- Та же разнородная пара возможна у old-anchor `:2966`, `:2996`, обратного преобразования
  `:3010-3013` и residual `:3091-3095`: старый/новый projection комбинируется с текущим
  `buffer`, без проверки `editCount`/identity.

Таким образом добавленный `projectionSnapshot` сам по себе не обеспечивает требуемый
инвариант «mapping принадлежит той же projection/text snapshot». Изменение переводов
строк до mapped offset между capture и collect даёт неверный `topAbs`/anchor, после чего
window report и counter-scroll работают с чужой source-строкой. Проверка layout по
`sample.text` не detects этот случай: layout и projection могут остаться старыми вместе,
тогда как composable `buffer` уже новый.

**Тест-репродьюсер (детерминированная проверка координат):** в
`EditorProjectionScrollTest` создать old source `* Top\na\nb\nc\n` и whole projection.
Для visible logical line 3 её visible/source offset равен 10, а правильная old source
line — 3. Передать текущий line index нового source `* Top a\nb\nc\n` той же длины:

```kotlin
sourceLineAtVisibleLine(oldProjection, oldStarts, 3, newBuffer::lineOfOffset)
```

Текущий helper вернёт 2 вместо 3. Интеграционный вариант должен поставить в очередь
scroll sample, затем до collect применяет newline-changing edit; ожидание — либо report
использует source line index из sample, либо sample отбрасывается по несовпадению
identity/editCount. Нынешние тесты `visibleAndSourceLinesRoundTripAcrossArbitraryGaps`
и `residualAnchorMapsOldVisibleLineThroughSourceIntoNewProjection` всегда передают один
и тот же buffer, поэтому гонку не покрывают.

### M-3 — C-3: giant-fold drag работает только при `scrollState.maxValue == 0`

**Файлы:**

- `app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt:4323-4331` —
  touch-drag вызывает `reportExhaustedScroll` только при нулевом max. При ненулевом
  range на уже достигнутом краю BasicTextField потребляет ноль пикселей, но drag-ветка
  вообще не сообщает exhausted intent.
- `app/src/androidTest/java/com/example/andromacs/feature/editor/EditorWindowedScrollTest.kt:128-170`
  — оба новых real-field fold-теста используют только semantics `ScrollBy`; touch-drag
  для giant fold не проверяется. Короткий `* Top` создаёт именно нулевой range и не
  покрывает эту ветвь.

Семантический путь `:4152-4161` корректно распознаёт `consumed == 0f` независимо от max,
но аналогичного условия у drag нет. Следовательно, класс giant-fold exhausted drag не
закрыт целиком.

**Тест-репродьюсер:** instrumented-тест с >150 КиБ, 1000-line folded body и длинным
заголовком `* Top …`, который переносится минимум на две visual lines, так что
`scrollState.maxValue > 0`. После fold прокрутить это единственное видимое содержимое до
нижнего края, затем выполнить `performTouchInput { swipeUp() }`. Ожидание — окно
переходит к `* Next`/следующей genuinely visible source line, source/dirty/undo не
меняются. Текущее условие `maxValue == 0` запрещает вызов VM, и swipe на краю остаётся
без продвижения. Аналогично нужен обратный swipe на верхнем краю.

## Покрытие AC

| AC | Оценка | Основание |
|---|---|---|
| **AC-1 / C-1** | По инспекции общий guard закрывает пути; прямое покрытие частичное | Единый `rejectHiddenReplace` вызывается до записи из projection, `replaceRange`, yank, yank-pop и query-replace. Fold/sparse yank, visibility-change yank-pop и hidden-before-confirm query-replace имеют прямые JVM-тесты; rejected source/clean проверены. Не во всех rejected-сценариях явно сравниваются undo history и ring, а ordinary fold/sparse yank не имеет явного успешного retry в новом тесте. Дополнительного production-дефекта C-1 в заданном diff не найдено. |
| **AC-2 / C-2** | **Не закрыт — M-1** | OLD edits и NEW master point/fake point/fake mark используют общий guard; valid visible-line-end fan-out покрыт. NEW master mark не проверяется, active-master-region тесты отсутствуют. |
| **AC-3 / C-3** | **Не закрыт — M-2, M-3** | Есть visible↔source helper-тесты, residual mapping, forward/back giant-fold VM-тест и real-field fold/sparse EOF через semantics. Не обеспечен source snapshot для line lookup; exhausted touch-drag покрыт только реализацией частного случая max=0, без теста. |
| **AC-4** | Независимо подтверждён только точечный JVM-срез | Четыре затронутых JVM-класса ниже зелёные. Полный app/core JVM, instrumented, `check.sh` и полный connected reviewer не перезапускал; connected был явно запрещён входом. По этому разбору нельзя независимо подтвердить полный AC-4. |
| **AC-5** | **FAIL** | Настоящий независимый круг 1 имеет 3 major. |

## Проверки

```bash
source scripts/env.sh
./gradlew :app:testDebugUnitTest \
  --tests com.example.andromacs.feature.editor.EditorViewModelStructuralTest \
  --tests com.example.andromacs.feature.editor.EditorViewModelSparseTest \
  --tests com.example.andromacs.feature.editor.EditorProjectionScrollTest \
  --tests com.example.andromacs.feature.editor.EditorViewModelWindowScrollTest
```

Результат: **BUILD SUCCESSFUL**, `:app:testDebugUnitTest` выполнен. Эти классы включают
новые clean/undo assertions giant fold и существующие narrowing/window regressions.
Полные MC/narrowing/EGV/off-screen наборы, instrumented clean/status и undo/redo вне
этого среза отдельно reviewer не запускал.

## Compose single-flight и остаточные риски

У exhausted-пути `reportExhaustedScroll` (`EditorScreen.kt:3773-3793`) флаг
`scrollAwaitingAck` устанавливается до callback в VM; повторный вход также отсекается
при pending sync/caret/anchor, непустой очереди scroll commands и composition. Второй
очевидный exhausted flight в этом коде не найден. Однако M-2 остаётся snapshot-race в
обычном collector, а M-3 обходит exhausted reporting на touch-пути.

Остаточные риски после исправления находок: нужен real-field drag в обоих направлениях,
активный master region во всех NEW-coordinate MC-путях, смешанный old-projection/new-
buffer timing-тест и подтверждение полного AC-4 на разрешённом контуре. До этого PASS
невозможен.
