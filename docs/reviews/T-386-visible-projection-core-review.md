# T-386 — независимое ревью (R-REVIEW-IND)

- **Дата:** 2026-12-12
- **Объект:** T-386 «Чистая VisibleProjection и projected-edit compiler» (milestone M87), диапазон
  `5831028a..ea3ccd38`: `13eb4b82 fix(editor): make replaceRanges exact at the end of the document`
  и `ea3ccd38 feat(editor): add pure VisibleProjection and projected-edit compiler`.
- **Входы:** `build/review-t386/contract.md`;
  [S-066](../specs/S-066-editor-only-org-buffer.md) (§5, §8, §11);
  [ADR-0027](../adr/0027-editor-only-visible-projection.md); патчи 01–06.
- **Правило:** R-REVIEW-IND ([docs/15](../15-agent-workflow.md)). Код не правился; в репозитории
  изменён только этот файл.

## Вердикт: **NO-GO**

| Blocker | Major | Minor |
|---|---|---|
| 0 | 3 | 6 |

- NO-GO — до исправления MAJ-1…MAJ-3 (R-REVIEW-IND: blocker/major исправляются до закрытия).
- **Blocker'ов нет.** Статически не найдено последовательности публичного API, при которой
  скомпилированная правка меняет скрытые байты источника (аргумент — §3-B). Найденное относится
  к другому классу: потеря, перенаправление и смещение правки пользователя и дефекты
  состояния сессии.
- Сильные стороны diff: компилятор структурно не может выйти за пределы одного run'а; план
  валидируется до публикации эффектов; свойства сравниваются с реальным `EditorBuffer`;
  мутационный контроль добротный (20/22, оба выживших обоснованны).

### Сводка дефектов

| ID | Класс | Суть | Место |
|---|---|---|---|
| MAJ-1 | major | Composition, завершённая без live-команды, отклоняется как «непроецированный текст»: commit теряется, сессия остаётся «открытой» | `ProjectedEditSession.kt:298-300`, `533-557` |
| MAJ-2 | major | Guard `CARET_CLAMPED` снимается любой live-командой, в том числе не переместившей caret (echo / no-op `setSelection`) | `ProjectedEditSession.kt:636-639` |
| MAJ-3 | major | Вставка на стыке при невырожденном выделении идёт по affinity сессии, а не по стороне выделения (ADR §5: affinity — только для collapsed) | `VisibleProjectionEditCompiler.kt:203-211` |
| MIN-1 | minor | Selection-only live-команда внутри одного кадра рвёт цепочку: следующая текстовая команда — stale, ввод теряется | `ProjectedEditSession.kt:636-639`, `576` |
| MIN-2 | minor | Отложенная видимость утекает: `recover` её не сбрасывает; она откладывается без открытой сессии и срабатывает в конце чужой composition | `ProjectedEditSession.kt:365-366`, `814-822` |
| MIN-3 | minor | Модель `LfSourceEdit` — функция текста, а `replaceRanges` для «фантомной» формы буфера теряет финальный перевод строки | `EditorBuffer.kt:723-724`, `790-794`; `VisibleProjectionEditCompiler.kt:319-322` |
| MIN-4 | minor | В состоянии composition текст, порождённый без live-команды, принимается как tentative и затем коммитится в источник | `ProjectedEditSession.kt:292-300`, `475-482` |
| MIN-5 | minor | Вакуумный assert `textBuildCount` в тесте 400 KiB | `VisibleProjectionEditCompilerTest.kt:1408` |
| MIN-6 | minor | Стражи без доказательства сверх заявленных M09/M15; отсутствующие сценарии | см. MIN-6 |

## 1. Входы и границы ревью

**Прочитано полностью:**

- `build/review-t386/contract.md`
- `docs/specs/S-066-editor-only-org-buffer.md`
- `docs/adr/0027-editor-only-visible-projection.md`
- `docs/15-agent-workflow.md` (правило R-REVIEW-IND)
- `build/review-t386/01-editor-buffer-replaceRanges.patch`
- `build/review-t386/02-VisibleProjection.patch`
- `build/review-t386/03-VisibleProjectionEditCompiler.patch`
- `build/review-t386/04-ProjectedEditSession.patch`
- `build/review-t386/05-test-VisibleProjectionTest.patch`
- `build/review-t386/06-test-VisibleProjectionEditCompilerTest.patch` (целиком, 1734 строки, тремя частями)
- `core/editor/src/main/java/com/example/andromacs/core/editor/EditorBuffer.kt`,
  `EditWindowController.kt` (контекст)
- `app/src/androidTest/java/com/example/andromacs/feature/editor/spike/StateVisibleProjectionSpikeHarness.kt`
  (поведенческий oracle)
- `build/mutation-t386/summary.log`, `build/mutation-t386/mutate.py`

**Прочитано фрагментарно (контекст, не объект ревью):** реальные файлы
`ProjectedEditSession.kt`, `VisibleProjectionEditCompiler.kt` (сверка с патчами — совпадают),
`EditorBufferReplaceRangesTest.kt` (включая неизменённую часть), `EditorBufferCachingTest.kt:100-139`,
`MultiCursorState.kt:120-229`, `EditorViewModel.kt` (фрагменты 740-879, 1045-1104, 1940-2014,
3105-3154, 3990-4039), `RefileEngine.kt:70-149`, `core/editor/build.gradle.kts`; grep по
вызовам `replaceRanges` и построчного API в репозитории; заголовки
`core/editor/build/test-results/test/TEST-…VisibleProjection*.xml`; grep по `build/mutation-t386/M*.log`
(счётчики failed/BUILD).

**Не читалось (по правилу):** `docs/tasks/T-386*`, HANDOFF, отчёты автора, другие ревью,
итоги спайка.

**Оговорки:**

- **Прогонов не было: shell у ревьюера отсутствует, ревью статическое.** Ни один тест не
  запускался; «фактически» в воспроизводителях получено трассировкой кода. Первому
  исполнителю нужно запустить тесты-репродьюсеры.
- Заявления о прогонах сверены только статически: артефакты XML показывают 77 + 30 = 107
  тестов новых классов с 0 падений; счётчики в 22 логах мутантов совпадают с `summary.log`
  (M09 и M15 — BUILD SUCCESSFUL, остальные FAILED с указанным числом красных).
- Попытка посмотреть исходники Compose (`EditProcessor`) не удалась (404/403). Достижимость
  MAJ-1 на Compose 1.10.2 через `finishComposingText()` поэтому **не подтверждена и не
  опровергнута** — вынесена в вопросы к T-387.

Ссылки на строки ниже — реальные файлы `core/editor/src/main/java/com/example/andromacs/core/editor/…`
и `core/editor/src/test/java/com/example/andromacs/core/editor/…`.

## 2. Acceptance criteria

| AC | Статус | Доказательство в diff |
|---|---|---|
| AC-1 mapping | выполнен | `VisibleProjection.kt:203-355` (`runAtVisible`, `visibleToSource`, `sourceToVisible`, `toAbsoluteSelection`, `toVisibleSelection`, `nearestBoundary`); тесты 05: `every run boundary round-trips…`, `a joint has two source positions and one visible position`, `round trip of every selection the field can show`, `absolute to visible keeps the direction`, `an empty document is one empty run`, `a fully hidden document keeps one caret position…`, `without hidden bytes the mapping is the one of EditWindowController`, `property - mapping is total…`; BOM/CRLF/final newline — тесты 06 `BOM CRLF and a missing final newline round-trip…`, `a final newline survives an edit`, `typed CRLF is stored the way the buffer stores it…`. Не покрыт одинокий `\r` внутри строк (наблюдение O-8). |
| AC-2 edits | **выполнен частично** | Вставка с affinity: 06 `insert on a fold joint uses the explicit START affinity` / `…END…`; непустой diff в одном run: `VisibleProjectionEditCompiler.kt:212-238`, 06 `forward selection inside one run replaces the exact visible source range`, `hardware Backspace/forward delete inside a run…`; RevealReject до RangeEdit: `replace across a fold joint…`, `Backspace/Delete on a fold joint…`, `an edit after a visibility clamp reveals…`, `each guard names its reason`. Отклонения: **MAJ-2** (кламп снимается no-op командой), **MAJ-3** (вставка на стыке при невырожденном выделении — не reveal и не сторона выделения). |
| AC-3 versions | выполнен | `ProjectionToken`, `ProjectedEditPlan.init` (`VisibleProjectionEditCompiler.kt:66-97`); 05 `changing the version is a new projection…`; 06 `an externally delivered candidate is always stale`, `a stale candidate after an accepted edit and a reveal…`, `a pending commit followed by a reissue is rejected before mutation`, `commands queued around a view-only reissue are stale together`, `fold unfold window shift and hidden reveal are view-only`, `rebase adopts a change made outside the field…`. Оговорка: `editCount` — собственный счётчик сессии, синхронизируется только через `rebase` (O-11). |
| AC-4 composition | **выполнен частично** | 06 `a direct prefix before an observed composition…`, `a direct prefix survives the cancel…`, `observer timing does not change the edits`, `a same-frame composition with an empty commit…`, `composition cancel restores…`, `composition defers source and visibility until the commit`, `the generation does not move while a composing session is open`. Отклонения: **MAJ-1** (тайминг «конец без терминальной команды» даёт 0 правок вместо 1 — «результат не зависит от scheduling observer» не выполняется), MIN-2, MIN-4. |
| AC-5 mutation order | выполнен | Все проверки внутри `compile` завершаются до `work.effects += ApplySourceEdit` (`ProjectedEditSession.kt:641-646`, `VisibleProjectionEditCompiler.kt:253-271`); состояние заменяется одним присваиванием; 06 `an exception leaves the state exactly as it was`, `a plan cannot be built inconsistently`, `a source of another length is refused before anything is compiled`, `a source that changed behind the session recovers without a mutation`. Оговорка: MIN-4 (какие кандидаты считаются «проверенными» в состоянии composition). |
| AC-6 tests | **выполнен частично** | Прогонов не было; артефакты согласованы (107/0). Мутационный контроль: 20/22, выжившие M09/M15 обоснованы (§3-G). Запреты соблюдены, UI не подключён. Дефекты покрытия: MIN-5, MIN-6; сценариев MAJ-1…MAJ-3 в тестах нет. |

## 3. Выводы по пунктам A–H

### B. Безопасность данных

**Скрытые байты.** Статически путь повреждения скрытых байтов скомпилированной правкой отсутствует,
по четырем независимым причинам: (1) диапазон правки всегда лежит в одном run — вставка через
`runAtVisible`/`visibleToSource` (`VisibleProjectionEditCompiler.kt:203-211`), непустой diff через
`containingRun` и арифметику run'а с проверкой длины (`:215-230`); (2) план требует неизменного
`hiddenLength` (`:94-96`); (3) проекция после правки сверяется с текстом кандидата (`:268-271`);
(4) перед первой командой наблюдения весь видимый текст источника сравнивается с опубликованной
проекцией (`ProjectedEditSession.kt:292-293`). Свойства 06 дополнительно сравнивают скрытый текст
до/после.

| Сценарий | Вывод | Место |
|---|---|---|
| Неоднозначный diff (повторяющиеся символы вокруг стыка) | Безопасно: неоднозначность меняет только позицию внутри run'а; `expectedField` по построению равен тексту кандидата | `VisibleProjectionEditCompiler.kt:192-198`, `268` |
| Серии команд в одном кадре | Цепочка base→candidate; reissue делает пакет stale; частичные правки не публикуются. Дефект MIN-1; нормализация (CRLF/EOF) в середине кадра рвёт цепочку (fail-closed) | `ProjectedEditSession.kt:571-595` |
| Composition update/commit/cancel, «observer видит только конец» | ≤1 правка на сессию, cancel/empty = 0 — да. Дефекты MAJ-1, MIN-2, MIN-4 | `ProjectedEditSession.kt:449-557` |
| Selection поверх скрытых байтов | `SELECTION_CROSSES_HIDDEN` → reveal; восстановленный регион клампится к point, следующий ввод раскрывает | `VisibleProjectionEditCompiler.kt:186-190`, `ProjectedEditSession.kt:739-753` |
| Backspace/Delete на стыке | `CARET_AT_JOINT` → reveal | `VisibleProjectionEditCompiler.kt:217-219` |
| Paste с CRLF | `\r\n`/`\r` → `\n`, поле переписывается, caret ремапится | `VisibleProjectionEditCompiler.kt:198`, `287-300`, `311-312` |
| Ввод в виртуальном конце | Финальный перевод сохраняется (после патча 01). Исключение — «фантомная» форма буфера (MIN-3) | `VisibleProjectionEditCompiler.kt:240-244`, `319-322` |
| Пустой / полностью скрытый документ | Один пустой run, вставка в его source-offset | `VisibleProjection.kt:498-509` |
| Reveal при активном выделении | Canonical selection сохраняется и показывается | `ProjectedEditSession.kt:782-802` |
| Расхождение источника | Иная длина → `recover` до компиляции; та же длина — только при следующем observe с pending/composition; `requestVisibility`/`cancelComposition` замечают лишь длину; `rebase` доверяет вызывающему | `ProjectedEditSession.kt:288`, `292-293`, `824-828` |
| Reveal-политика | Политика, скрывающая selection, переопределяется на ALL. Дефолт `ALL` опасен для оконного редактора (O-4) | `VisibleProjectionEditCompiler.kt:380-388` |
| Кламп caret | Guard есть, но снимается no-op live-командой (**MAJ-2**) | `VisibleProjectionEditCompiler.kt:182-185`, `ProjectedEditSession.kt:636-639` |

### C. Порядок mutation

Выполнено. `compile` полностью завершает проверки до того, как `applyLive` отдаёт
`ApplySourceEdit`; `ApplySourceEdit` не возвращается раньше полной проверки ни на одном пути.
Исключение в середине кадра отбрасывает весь список эффектов (частичная правка не доходит до
владельца), состояние не меняется. Замечание O-15: после такого исключения `pendingTransformations`
остаётся в состоянии, и следующий `observe` повторит исключение — приемлемо для инвариантов
«cannot happen», но адаптеру нужен перехват с `rebase`.

### D. Отображение source↔visible

Взаимно однозначно при явной affinity: каждой visible-позиции — ровно один run на affinity
(`VisibleProjection.kt:203-212`), round trip всех selection подтверждён тестом. Стык: две
source-позиции (конец gap — только END, начало следующего run — любой affinity), одна visible.
Reversed: anchor → END, caret → START (`:320-325`), направление сохраняется в обе стороны.
Кламп — `nearestBoundary`; EOF последнего run видим с любой affinity (`:292`). Замечания по
affinity — O-6, O-7.

### E. Composition

≤1 правка на логическую сессию, прямой prefix отдельными правками, cancel/empty commit = 0,
отложенная видимость один раз — для таймингов «observer внутри composition» и «конец в том же
кадре» — да. Дефекты: MAJ-1, MIN-2, MIN-4; UX-вопрос — O-3.

### F. Правка `EditorBuffer.replaceRanges` (патч 01)

- Байты: `trailingPhantom` (`EditorBuffer.kt:790-794`) отбрасывает только пустую последнюю
  строку без ending — байты идентичны. Изменение для пустого документа (`:723`) намеренное и
  обязательное: без него прогноз компилятора расходится с буфером (`\n` на пустом документе
  проглатывался).
- Закреплённое прежними тестами поведение не меняется: существующие тесты
  `EditorBufferReplaceRangesTest.kt` не правились, добавлены три.
- Побочный эффект представления для других вызывающих (MC, occur, narrowing): для случая
  «документ без финального перевода + правка до EOF с заменой, кончающейся переводом строки»
  результат становится каноническим (`lineCount` на 1 меньше, `endsWithNewline == true`), как
  после загрузки с диска. Тестов-пинов в этих модулях нет (O-14).
- MIN-3: канонизируется только выход функции, но не её вход.

### G. Тесты и мутационный контроль

Сильные стороны: точные source-строки и `RangeEdit`, свойства против реального буфера
(exhaustive и random, с BOM/CRLF), точные байты. Мутационный контроль: 22 мутанта, 20 убито,
логи согласованы с summary, исходники восстановлены. Оба выживших **обоснованно** объявлены
defense in depth: M09 недостижим по публичному API (каждый путь, двигающий поколение, закрывает
сессию: `ProjectedEditSession.kt:365-366`, `407-416`, `435-439`, `786-789`, `817-818`, а `select`
запрещён `:324-326`); M15 — чистое утверждение, которое при корректном remap само по себе
не наблюдаемо, и M22 показывает его избыточность относительно свойств. Слабости — MIN-5, MIN-6;
отдельно: M05 убит единственным тестом (перечисление reason), поведенческого сценария нет.

### H. Запреты контракта

Соблюдены. В трёх новых production-файлах нет ни одного `import` (grep) — только Kotlin;
`:core:editor` — pure-JVM модуль (`core/editor/build.gradle.kts`). Второго write-path нет:
сессия возвращает эффекты и не владеет ни буфером, ни полем; правка — только через
`EditorBuffer.replaceRanges`. Ссылок на новые классы вне `core/editor` нет (grep) — UI не
подключён, feature-toggle и копий harness в `app/src/main` нет. Патчи не выходят за список
файлов контракта.

## 4. Дефекты

Все репродьюсеры — методы класса `VisibleProjectionEditCompilerTest` (используют его приватный
двой `Editor` и хелперы `foldedEditor`, `shown`, `secret`, `point`, `range`, `accept/reveal/stale`).
**Не запускались**: «ожидание» — по ADR/спеке/контракту, «фактически» — по трассировке кода.

### MAJ-1 (major) — composition, завершённая без live-команды, теряет commit и оставляет сессию «открытой»

**Что не так.** `refusal()` (`ProjectedEditSession.kt:298-300`) отбрасывает любое наблюдение с
`pending.isEmpty() && !composing && observed.text != projectedText` как «text nobody projected»,
не проверяя `compositionBase`. Между тем при открытой composition сессии поле по определению
показывает tentative-текст ≠ `projectedText`. Если composition заканчивается без новой
live-команды (`finishComposingText()`, сброс composition при потере фокуса, адаптер, не
вызывающий `requestLive` для команд без изменения текста), commit отклоняется. Ветвь
`base != null` в `observeWithoutComposition` (`:533-557`), которая должна компилировать
`base.value → observed` одной правкой, для этого тайминга недостижима.

**Почему важно.** (1) Скоммитанный IME текст молча выбрасывается — «теряется правка
пользователя». (2) Нарушен AC-4 «observer-timing варианты дают одинаковые edits» и ADR §4
«результат не зависит от scheduling observer»: oracle для этого тайминга коммитит
(`StateVisibleProjectionSpikeHarness.kt:151-162`, `240-268`). (3) После отказа `compositionBase`
остаётся открытым при `composing == false`: `select()` бросает `IllegalArgumentException`
(`:324-326` — тап приводит к исключению в адаптере), `requestVisibility` откладывает всё
до следующей текстовой команды (`:365-366`).

```kotlin
@Test
fun `R-MAJ1 - a composition finished without a new command commits its text`() {
    val editor = foldedEditor()
    editor.select(point(8))
    // Наблюдатель видел сессию активной.
    assertEquals(accept, editor.propose(shown.replaceRange(8, 8, "가"), point(9), composingAfter = true))
    assertTrue(editor.session.hasCompositionBase)
    assertEquals(secret, editor.source)

    // IME завершает сессию (finishComposingText): новой live-команды нет, текст тот же.
    editor.composing = false
    editor.sync()

    // Ожидание: одна правка, сессия закрыта.
    assertEquals("* Head\nSECRET\n가ody\n* Tail\n", editor.source)
    assertEquals(listOf(EditorBuffer.RangeEdit(15, 15, "가")), editor.applied)
    assertEquals("* Head\n가ody\n* Tail\n", editor.field.text)
    assertEquals(point(9), editor.field.selection)
    assertFalse(editor.session.hasCompositionBase)
    assertEquals(0, editor.session.staleCount)
    editor.apply(editor.session.select(point(3)))   // тап после commit
    assertEquals(point(3), editor.field.selection)
}
```

Фактически: `source == secret`, `applied` пуст, поле `(shown, point(8))`, `staleCount == 1`,
`hasCompositionBase == true`, `select(point(3))` бросает `IllegalArgumentException`.

**Вопрос достижимости.** Если Compose 1.10.2 проводит `finishComposingText()` через
`InputTransformation`, на устройстве приходит терминальная selection-only команда и путь не
возникает. Проверить в T-387 (O-1). Публичный контракт сессии нарушен независимо от этого.

### MAJ-2 (major) — guard `CARET_CLAMPED` снимается live-командой, не переместившей caret

**Что не так.** В `applyLive` ветка `SelectionOnly` безусловно пишет `caretClamped = false`
(`ProjectedEditSession.kt:636-639`). Путь observation без pending делает это только при
реально сдвинувшемся выделении (`:559-568`, `caretClamped = after.caretClamped && !moved`).
Любая допущенная live-команда с тем же текстом и тем же выделением (echo после `restartInput`,
`setSelection` в ту же позицию) снимает кламп. Тот же результат даёт composition, открытая и
закрытая на клампнутом caret без net-изменения текста: на commit `compile` возвращает
`SelectionOnly` раньше проверки клампа (`VisibleProjectionEditCompiler.kt:175-185`).

**Почему важно.** ADR §5: «edit после visibility-clamped caret выполняют reveal+reject до source
mutation»; AC-2: clamped-caret ambiguity возвращает `RevealReject`. После снятия клампа следующий
символ вставляется на границу свёрнутого диапазона — позицию, которую пользователь не выбирал,
— без reveal. Это ровно тот редирект ввода, ради которого guard существует. M04 (наличие guard)
и M18 (`select()`) этого не ловят. Oracle тоже снимает кламп на selection-only команду
(`StateVisibleProjectionSpikeHarness.kt:341-344`), но observation-путь production-сессии намеренно
сохраняет его, если выделение не сдвинулось, — внутренняя несогласованность плюс нарушение ADR §5.

```kotlin
@Test
fun `R-MAJ2 - a live command that does not move the caret keeps the clamp`() {
    val editor = foldedEditor()
    editor.select(point(8))
    assertEquals(accept, editor.type("A"))
    val accepted = editor.source
    editor.visibility(SourceRange(0, 7))
    assertEquals(point(7), editor.field.selection)
    assertTrue(editor.session.caretClamped)

    // Команда IME, ничего не меняющая: setSelection туда же / echo после restartInput.
    assertEquals(accept, editor.queue(editor.field.text, point(7)))
    editor.sync()
    assertTrue(editor.session.caretClamped, "позицию никто не выбирал")

    assertEquals(reveal, editor.type("B"))
    assertEquals(accepted, editor.source)
    assertEquals(1, editor.applied.size)
    assertEquals(1, editor.session.revealRejectCount)
}
```

Фактически: после `sync()` `caretClamped == false`; `type("B")` → `ACCEPT`; источник
`"* Head\nBSECRET\nbody\n* Tail\n"`, `applied.size == 2`, `revealRejectCount == 0`.

### MAJ-3 (major) — вставка на стыке при невырожденном выделении идёт не на ту сторону скрытого диапазона

**Что не так.** Для вставки (`oldStart == oldEnd`) сторона стыка выбирается affinity сессии
безусловно (`VisibleProjectionEditCompiler.kt:203-211`); проверки для невырожденного выделения
(`DIFF_TOUCHES_JOINT`, `SELECTION_CROSSES_HIDDEN`) живут только в ветке непустого diff
(`:220-224`). Когда выделение примыкает к стыку, а набранный текст содержит выделенный как
префикс (или суффикс), общий diff вырождается в чистую вставку точно на стыке — и уходит по
стороне affinity, а не выделения.

**Почему важно.** ADR §5: «Только collapsed insertion на joint использует explicit START/END
affinity»; «replace … на неоднозначном joint … выполняют reveal+reject». Здесь сторона
однозначна — canonical selection лежит в одном run'е. Видимый текст совпадает с кандидатом,
поэтому пользователь не замечает, что текст ушёл после свёрнутого поддерева вместо позиции
под заголовком (обнаружится только после unfold или в сохранённом файле).

```kotlin
@Test
fun `R-MAJ3 - a replaced selection on a fold joint inserts on the side of the selection`() {
    // Выделение "Head\n" целиком в первом run'е, заканчивается на стыке (visible 7).
    val editor = foldedEditor()
    editor.select(range(2, 7))
    assertEquals(range(2, 7), editor.session.absoluteSelection)
    assertEquals(accept, editor.type("Head\n- item\n"))
    // Ожидание: новая строка под заголовком, до свёрнутого тела.
    assertEquals("* Head\n- item\nSECRET\nbody\n* Tail\n", editor.source)

    // Зеркально: выделение "body\n" целиком во втором run'е, начинается на стыке; affinity END.
    val mirrored = foldedEditor()
    mirrored.select(range(7, 12), ProjectionAffinity.END)
    assertEquals(ProjectionSelection(14, 19), mirrored.session.absoluteSelection)
    assertEquals(accept, mirrored.type("Xbody\n"))
    assertEquals("* Head\nSECRET\nXbody\n* Tail\n", mirrored.source)
}
```

Фактически: `"* Head\nSECRET\n- item\nbody\n* Tail\n"` (`RangeEdit(14, 14, "- item\n")`);
во втором случае `"* Head\nXSECRET\nbody\n* Tail\n"` (`RangeEdit(7, 7, "X")`).
Приемлемо и другое решение — `REVEAL_REJECT` в обоих случаях.

**Оговорки.** Частота низкая (нужно выделение, точно примыкающее к стыку, плюс повтор
выделенного текста с добавлением). Oracle ведёт себя так же (`StateVisibleProjectionSpikeHarness.kt:376-382`).
Класс major — из-за прямого расхождения с ADR §5 и молчаливого смещения текста в файле;
альтернатива — явно поправить ADR §5 решением владельца.

### MIN-1 (minor) — selection-only live-команда внутри кадра рвёт цепочку

`applyLive` для `SelectionOnly` не обновляет `publicValue` (`ProjectedEditSession.kt:636-639`);
следующая команда кадра не проходит `item.base != after.publicValue` (`:576`) и получает
`REJECT_STALE`: набранный текст отбрасывается, поле возвращается. Fail-closed, но ввод теряется.
Пакет IME «setSelection → commitText» в одном кадре правдоподобен. Oracle ведёт себя так же.

```kotlin
@Test
fun `R-MIN1 - a selection-only command inside one frame does not cut the chain`() {
    val editor = foldedEditor()
    editor.select(point(8))
    // Один пакет IME: setSelection, затем commitText.
    assertEquals(accept, editor.queue(shown, point(9)))
    assertEquals(accept, editor.queue(shown.replaceRange(9, 9, "Z"), point(10)))
    editor.sync()
    assertEquals("* Head\nSECRET\nboZdy\n* Tail\n", editor.source)
    assertEquals(1, editor.applied.size)
    assertEquals(0, editor.session.staleCount)
}
```

Фактически: `source == secret`, `applied` пуст, поле `(shown, point(9))`, `staleCount == 1`.

### MIN-2 (minor) — утечка отложенной видимости

Три проявления. (1) `recover()` сбрасывает `compositionBase` и pending, но не
`pendingVisibility` (`:814-822`), хотя KDoc `rebase` относит отложенную видимость к
«принадлежащей прежнему содержимому». (2) `requestVisibility` откладывает запрос при
`composing == true` даже без открытой сессии (`:365-366`); не-composition пути `observe` её
никогда не применяют, `cancelComposition` при `base == null` — тоже (`:403-406`). (3)
Не-отложенный `applyVisibility` не заменяет старый отложенный запрос. Итог — отложенная
видимость либо застревает, либо срабатывает в конце позднейшей чужой composition.
Только view-only, скрытые байты не затрагивает; AC-4 «применяется один раз» — нарушен в этих
путях.

```kotlin
@Test
fun `R-MIN2 - a deferred visibility is dropped with the session it was deferred for`() {
    val editor = foldedEditor()
    editor.select(point(8))
    assertEquals(accept, editor.propose(shown.replaceRange(8, 8, "e"), point(9), composingAfter = true))
    editor.visibility(SourceRange(0, 7))                 // отложена за composition
    assertNotNull(editor.session.pendingVisibility)

    // Буфер изменился извне без rebase: composing-сессия сброшена через recover.
    editor.buffer = editor.buffer.replaceRanges(listOf(EditorBuffer.RangeEdit(26, 26, "!")))
    editor.composing = false
    editor.sync()
    assertEquals(secret + "!\n", editor.source)
    assertFalse(editor.session.hasCompositionBase)
    assertNull(editor.session.pendingVisibility)

    // Заканчивается посторонняя composition — устаревший запрос не должен сработать.
    assertEquals(accept, editor.propose(shown.replaceRange(8, 8, "가"), point(9), composingAfter = true))
    assertEquals(accept, editor.propose("* Head\n가ody\n* Tail\n", point(9), composingAfter = false))
    assertEquals("* Head\n가ody\n* Tail\n", editor.field.text)
}
```

Фактически: после `sync()` `pendingVisibility == [(0,7)]` (ожидалось `null`); в конце поле равно
`"* Head\n"` с клампнутым caret, хотя источник — `"* Head\nSECRET\n가ody\n* Tail\n!\n"`: видимость
прыгнула на устаревший запрос в конце посторонней composition.

### MIN-3 (minor) — модель `LfSourceEdit` расходится с буфером в «фантомной» форме

Патч 01 канонизирует выход `replaceRanges`, но не вход. Форма `["a", ""]` + `[LF, null]`
рендерится как `"a\n"` при `endsWithNewline == false` и закреплена как допустимая
(`EditorBufferCachingTest.kt:107-115`); она получается построчным API (`insertLine`,
`replaceRange`), которым пользуются Org-команды. Для неё вставка в виртуальный конец
удаляет финальный перевод строки документа, а компилятор по тексту предсказывает его
сохранение (OQ-S066-1). В сессии — расхождение длин и `recover` на следующем observe; в
файле — потеря финального перевода от ввода в конце. Свойство
`replaceRanges is the LF model the compiler assumes` строит буферы только канонически,
поэтому этого не видит.

```kotlin
@Test
fun `R-MIN3 - inserting at the virtual end keeps the final line break whatever the buffer form`() {
    val phantom = EditorBuffer.fromText("a").insertLine(1, "")
    assertEquals("a\n", phantom.editableText())
    val canonical = EditorBuffer.fromText("a\n")

    assertEquals("a\nX\n", canonical.replaceRanges(listOf(EditorBuffer.RangeEdit(2, 2, "X"))).editableText())
    assertEquals("a\nX\n", phantom.replaceRanges(listOf(EditorBuffer.RangeEdit(2, 2, "X"))).editableText())

    var buffer = phantom
    val source = buffer.editableText()
    val session = ProjectedEditSession("buf", source, listOf(SourceRange(0, source.length)))
    var field = session.fieldValue
    fun apply(effects: List<ProjectionEffect>) {
        for (effect in effects) {
            when (effect) {
                is ProjectionEffect.ApplySourceEdit -> buffer = buffer.replaceRanges(listOf(effect.edit))
                is ProjectionEffect.RewriteField -> field = ProjectedValue(effect.text, effect.selection)
                is ProjectionEffect.MoveSelection -> field = ProjectedValue(field.text, effect.selection)
            }
        }
    }
    val typed = ProjectedValue("a\nX", point(3))
    assertEquals(ProjectionDecision.ACCEPT, session.requestLive(field, typed, false))
    field = typed
    apply(session.observe(field, false, source))
    assertEquals("a\nX\n", buffer.editableText())
    apply(session.observe(session.fieldValue, false, buffer.editableText()))
    assertEquals("a\nX\n", field.text)
}
```

Фактически: `phantom.replaceRanges(…)` → `"a\nX"`; после первого `observe` буфер `"a\nX"` при
`session.projection.sourceLength == 4`; второй `observe` делает `recover` и переписывает поле
в `"a\nX"`.

### MIN-4 (minor) — в состоянии composition непроецированный текст принимается и коммитится

`refusal()` сравнивает observed-текст с очередью только при `pending.isNotEmpty()`
(`ProjectedEditSession.kt:296`); при `composing == true` и пустом pending `observeComposition`
просто записывает observed как tentative (`:475-482`, `:460`). ADR §3: «непроецированный
public text отклоняется до любых source/dirty/undo mutations». Вне composition такой текст
отклоняется (тест `text nobody projected is refused and the field is restored`).

```kotlin
@Test
fun `R-MIN4 - text that no live command produced is refused during a composition too`() {
    val editor = foldedEditor()
    editor.select(point(8))
    assertEquals(accept, editor.propose(shown.replaceRange(8, 8, "e"), point(9), composingAfter = true))
    // Поле показывает значение, не созданное ни одной допущенной командой.
    editor.field = ProjectedValue(shown.replaceRange(8, 8, "ZZZ"), point(11))
    assertEquals(stale, editor.decisionOf { editor.sync() })
    assertEquals(shown, editor.field.text)
    assertFalse(editor.session.hasCompositionBase)
}
```

Фактически: `decisionOf` возвращает `ACCEPT`, поле сохраняет `"* Head\nbZZZody\n* Tail\n"`,
`hasCompositionBase == true`. Если сессию затем завершить live-командой с тем же текстом
(`propose("* Head\nbZZZody\n* Tail\n", point(11), composingAfter = false)`), источник получит
`"* Head\nSECRET\nbZZZody\n* Tail\n"`, `applied.size == 1`.
Для срабатывания нужна запись в поле вне `InputTransformation` во время composition —
defense in depth, oracle ведёт себя так же (`StateVisibleProjectionSpikeHarness.kt:166-175`).

### MIN-5 (minor) — вакуумный assert в тесте 400 KiB

`VisibleProjectionEditCompilerTest.kt:1408`: `assertEquals(0, editor.buffer.textBuildCount, …)`.
`editor.buffer` — экземпляр, который `replaceRanges` только что вернул; его счётчик нулевой,
даже если `replaceRanges` вызвал `text()` на старом экземпляре. До этой строки на новом
экземпляре `text()`/`toBytes()`/`isDirty` не вызывались. Assert ничего не говорит о
сериализации документа. Счётчик нужно проверять на экземпляре-аргументе:

```kotlin
@Test
fun `R-MIN5 - replaceRanges does not serialize the document it is called on`() {
    val text = "line of text that is long enough to matter\n".repeat(20_000)
    val before = EditorBuffer.fromText(text)
    val after = before.replaceRanges(listOf(EditorBuffer.RangeEdit(500_100, 500_100, "X")))
    assertEquals(0, before.textBuildCount, "edited instance was serialized")
    assertEquals(0, after.textBuildCount)
}
```

### MIN-6 (minor) — стражи без доказательства и отсутствующие сценарии

Сверх M09/M15 в коде есть guard'ы, для которых нет ни мутанта, ни теста (в `mutate.py` не
заявлены как defense in depth):

- `VisibleProjectionEditCompiler.kt:169-172` — `require(source.length …)`, `check(candidate.selection.fits…)`;
- `:205-208`, `:228-230` — три ветки `Reveal(UNMAPPED)`; `ProjectionRevealReason.UNMAPPED` не asserted ни разу;
- `:234-238` — сверка поле↔источник в диапазоне правки;
- `ProjectedEditSession.kt:290` — observed selection вне текста;
- `:296` — «public text is not what the admitted commands produced»;
- `:364`, `:401` — `recoverIfSourceChanged` в `requestVisibility`/`cancelComposition` (M17 мутирует только `observe`);
- `:459`, `:502`, `:509`, `:623` — проверки поколения/цепочки/базы в composition-путях.

Отсутствующие сценарии: commit composition → `REVEAL_REJECT`; отложенная видимость с границами
после правки; `select()`/`requestVisibility()` между `requestLive` и `observe`. Три пина
(сейчас должны проходить; первый убивает мутант `:296` → `false`):

```kotlin
@Test
fun `R-MIN6a - the field does not show what the admitted commands produced`() {
    val editor = foldedEditor()
    editor.select(point(8))
    assertEquals(accept, editor.queue(shown.replaceRange(8, 8, "A"), point(9)))
    // В том же кадре поле изменено не через live-трансформацию.
    editor.field = ProjectedValue(shown.replaceRange(8, 8, "B"), point(9))
    assertEquals(stale, editor.decisionOf { editor.sync() })
    assertEquals(secret, editor.source)
    assertEquals(shown, editor.field.text)
    editor.assertConsistent()
}

@Test
fun `R-MIN6b - an observed selection outside the text is refused`() {
    val editor = foldedEditor()
    editor.field = ProjectedValue(shown, point(shown.length + 5))
    assertEquals(stale, editor.decisionOf { editor.sync() })
    assertEquals(point(0), editor.field.selection)
    editor.assertConsistent()
}

@Test
fun `R-MIN6c - a composition committed on a clamped caret reveals without an edit`() {
    val editor = foldedEditor()
    editor.select(point(8))
    assertEquals(accept, editor.type("A"))
    val accepted = editor.source
    editor.visibility(SourceRange(0, 7))
    assertTrue(editor.session.caretClamped)
    assertEquals(accept, editor.propose("* Head\nword", point(11), composingAfter = true))
    assertTrue(editor.session.hasCompositionBase)
    assertEquals(reveal, editor.propose("* Head\nword", point(11), composingAfter = false))
    assertEquals(accepted, editor.source)
    assertEquals(1, editor.applied.size)
    assertFalse(editor.session.hasCompositionBase)
    assertEquals(secret, editor.field.text)
}
```

## 5. Наблюдения и вопросы (без класса дефекта)

- **O-1 (T-387, устройство).** Проходит ли `finishComposingText()` и сброс composition при
  потере фокуса через `InputTransformation` на Compose 1.10.2. От этого зависит достижимость
  MAJ-1. Проверить на Gboard Korean: commit тапом мимо, стрелками, потерей фокуса.
- **O-2 (T-387, устройство).** Приходит ли после `RewriteField` selection-only команда IME с тем
  же выделением (MAJ-2), и через что она идет — `requestLive` или observation.
- **O-3.** В Gboard Latin каждое слово — Android composition. Сессия, anchored на клампнутом
  caret, не отвергается на старте: reveal происходит только на commit, и всё слово исчезает.
  ADR §5 формально соблюден; стоит решить, не проверять ли однозначность на старте сессии.
- **O-4.** `ProjectionRevealPolicy.ALL` — параметр конструктора по умолчанию: reveal отдаёт
  полю весь источник (1 МиБ). Для оконного редактора это нарушит лимит ADR-0020/S-066 §8.
  Возможно, стоит сделать политику обязательным параметром.
- **O-5.** Любой `requestVisibility` поднимает поколение, даже с теми же диапазонами, и
  `applyVisibility` всегда испускает `RewriteField`. Допущенная, но не наблюдённая команда
  становится stale — символ исчезает. Адаптер не должен делать reissue в одном кадре с live-командами
  (в том числе по асинхронному parse). FR-14: echo/restartInput не должны замыкать цикл.
- **O-6.** `caretAffinity` — одно значение на сессию, меняется только в `select()`. После правок и
  смен видимости caret может оказаться на стыке с устаревшей affinity. `init` считает canonical
  клампнутого caret иначе, чем `applyVisibility` (14 против 7 для одной ситуации). Canonical
  клампнутого caret меняет сторону при selection-only observe (7 → 14 при START).
- **O-7.** Fold при point в конце заголовка (после `\n`) даёт кламп при START affinity: первый
  символ раскрывает всё (FR-13 «point на видимом заголовке»). Подтвердить приемлемость на dogfood.
- **O-8.** Одинокий `\r` внутри строк: `editableText` хранит его как символ, проекция покажет
  его в поле, тогда как `windowText` нормализует в `\n`. AC-1 это не покрывает.
- **O-9.** На каждый ввод символа видимый текст строится дважды (pre-guard и сверка кандидата
  через посимвольный `EditedSource`); KDoc сессии говорит «once». O(visible), измерить на 1 МиБ.
- **O-10.** Контракт просил переиспользовать `EditWindowController` и не создавать второй window
  model. Проекция имеет собственное отображение; эквивалентность доказана тестом, повторного
  использования кода нет. В T-387 полем должен питаться ровно один из двух.
- **O-11.** `editCount` токена — собственный счётчик сессии от нуля; реальный счётчик буфера
  читается только в `rebase`. Адаптер обязан звать `rebase` после каждой внешней правки.
- **O-12.** `select()` и `requestVisibility()` между `requestLive` и `observe` отбрасывают
  допущенные команды (ввод теряется, fail-closed). Для `requestVisibility` это описано тестами,
  для `select()` — нет.
- **O-13.** `decisionOf` в тестовом дубле возвращает `ACCEPT`, если не изменился ни один счётчик —
  может замаскировать молча проигнорированную команду.
- **O-14.** Изменение представления после патча 01 (каноническая форма для MC/occur/narrowing) не
  закреплено тестами в этих модулях. Стоит добавить пин: MC Enter в EOF документа без финального
  перевода → `endsWithNewline == true`.
- **O-15.** См. §3-C про исключение в середине кадра.
- **O-16.** Правила reveal консервативны: любое выделение, примыкающее к стыку, Backspace/Delete
  на стыке разворачивают документ целиком. Подтвердить на dogfood.
- **O-17 (вопрос к контракту).** AC-2 сформулирован как «Insert использует explicit joint
  affinity» без слова «collapsed», ADR §5 — «Только collapsed». Стоит привести контракт к ADR.

## 6. Итог

Blocker'ов нет; скрытые байты при статическом анализе защищены. Три major (MAJ-1 — потеря
commit'а composition и «залипшая» сессия; MAJ-2 — обход guard'а клампнутого caret; MAJ-3 —
вставка не на ту сторону стыка при невырожденном выделении) нужно исправить до закрытия T-386
и до того, как T-387 начнет строиться на этих примитивах. Шесть minor — по усмотрению
исполнителя, но MIN-1…MIN-4 желательно закрыть в том же круге: все они воспроизводятся через
публичный API сессии.
