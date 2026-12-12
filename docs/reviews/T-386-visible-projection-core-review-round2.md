# T-386 — независимое ревью, круг 2 (R-REVIEW-IND)

- **Дата:** 2026-12-12
- **Роль:** R-REVIEW-IND (docs/15-agent-workflow.md), ревьюер со свежим контекстом
- **Объект:** дельта исправлений по отчёту круга 1, диапазон `ea3ccd38..e907254f`, один коммит
  `e907254f fix(editor): close the T-386 review round — composition protocol, clamped caret,
  joint insertion`; патчи `build/review-t386/r2-01…r2-04`.
- **Правило:** код не правился; в репозитории изменён только этот файл. Прогонов не было
  (shell у ревьюера отсутствует) — «фактически» в репродьюсерах получено трассировкой кода.

## Вердикт: **PASS**

| Blocker | Major | Minor |
|---|---|---|
| 0 | 0 | 5 |

- Все девять находок круга 1 закрыты (MAJ-1…MAJ-3, MIN-1…MIN-6); у восьми исправлений кода есть
  тест-страж, подтверждённый мутантом (M27, M34/M35, M37, M39…M45); MIN-5 — исправление теста,
  мутанта на него нет (счётчик теперь читается на экземпляре-аргументе `replaceRanges`).
- Blocker'ов и major в дельте не найдено. Пять minor: один дефект самой дельты в вырожденной
  проекции «ничего не видно» (m-1), остаток класса MIN-4 на конце сессии (m-2), один вакуумный
  тест (m-3), устаревшие/широкие KDoc (m-4) и один перенесённый из круга 1 сценарий вне хунков
  дельты (m-5). Ни один не влияет на скрытые байты и не блокирует T-386.
- Скрытые байты: путей, при которых скомпилированная правка меняет скрытые байты, пишет по
  устаревшему токену или публикует частичную правку, статически не найдено (§3).

### Сводка новых находок

| ID | Класс | Суть | Место |
|---|---|---|---|
| m-1 | minor (регрессия дельты) | Непосредственный `requestVisibility` прогоняет диапазоны через `union`: маркер позиции caret «ничего не видно» теряется, а «избыточный» запрос для такой проекции не распознаётся и создаёт новое поколение | `ProjectedEditSession.kt:427-433`; `VisibleProjection.kt:533` |
| m-2 | minor | На конце открытой сессии (`composing == false`, pending пуст) текст, которого не создала ни одна команда, коммитится — во время composition такой текст теперь отклоняется | `ProjectedEditSession.kt:346-350, 612-636` |
| m-3 | minor (тест) | «MAJ-1 … with a selection change»: выделение в тесте не меняется, сценарий в имени не выполняется | `r2-04`, тест `MAJ-1 the end of a composition with a selection change…` |
| m-4 | minor (docs/API) | KDoc обещают больше, чем делает код; счётчик `reissueCount`; имя `INSERTION_AWAY_FROM_SELECTION` нигде не asserted | `ProjectedEditSession.kt:397-435`, `VisibleProjectionEditCompiler.kt:34, 391-395` |
| m-5 | minor (вне дельты, перенесено) | Команда того же кадра после нормализующей — stale; «нормализация + старт composition» в одном кадре теряет composition. Зависит от тайминга наблюдателя (AC-4). Код круга 1, не регрессия | `ProjectedEditSession.kt:579-586, 646-663` |

## 1. Входы и границы ревью

**Прочитано полностью:**

- `build/review-t386/round2-contract.md`, `build/review-t386/contract.md`
- `docs/reviews/T-386-visible-projection-core-review.md` (отчёт круга 1)
- `docs/adr/0027-editor-only-visible-projection.md`; `docs/specs/S-066-editor-only-org-buffer.md`
  (целиком; проверялись §5, §8, §11)
- патчи дельты: `r2-01-EditorBuffer-phantom-form.patch`, `r2-02-VisibleProjectionEditCompiler.patch`,
  `r2-03-ProjectedEditSession.patch`, `r2-04-test-VisibleProjectionEditCompilerTest.patch`
- итоговые файлы: `final-01-EditorBuffer.patch`, `final-02-VisibleProjection.patch`,
  `final-03-VisibleProjectionEditCompiler.patch`, `final-04-ProjectedEditSession.patch`,
  `final-06-test-VisibleProjectionEditCompilerTest.patch` (целиком)
- поведенческий oracle `app/src/androidTest/java/…/spike/StateVisibleProjectionSpikeHarness.kt`
- `build/mutation-t386/mutate.py`, `build/mutation-t386/summary-round2.log`

**Прочитано фрагментарно (статическая сверка фактов прогонов):** `final-05-test-VisibleProjectionTest.patch`
(grep: тесты маркера «ничего не видно» и `union`); `build/T-386-round2-profile-9.log` (grep `PASSED`/`FAILED`:
164 `PASSED`, 0 `FAILED`, `BUILD SUCCESSFUL`); `build/T-386-round2-check.log` (grep: cargo test OK,
`:core:editor:test` без `FAILED`, `BUILD SUCCESSFUL` для JVM, lint, `assembleDebug`); 48 логов мутантов
(grep `BUILD SUCCESSFUL|FAILED` и ` FAILED$`).

**Не читалось (по правилу):** `docs/HANDOFF.md`, `docs/STATE.md`, `docs/BACKLOG.md`, файл задачи
`docs/tasks/T-386-*`, другие файлы `docs/reviews/`, история коммитов, исходники в дереве
`core/editor/src/...`, отчёты автора.

**Оговорки:**

- Тесты не запускались. «Ожидание» в репродьюсерах — по ADR/спеке/контракту/KDoc, «фактически» — по
  трассировке. Первому исполнителю нужно запустить тесты-репродьюсеры m-1…m-5.
- Тело `EditorBuffer.replaceRanges` целиком не видно (в patch только хунки). Предположения: смещения
  правок валидируются в рекурсивном вызове; `withState(lines, endings)` сохраняет всё, кроме строк.
- Поведение Compose (попадает ли каждая правка текста поля в `InputTransformation`, снимает ли
  перезапись поля composition) не проверялось — вопросы Q-1, Q-2.
- Ссылки на строки: для `final-02/03/04/06` — строки файла (строка патча минус 6), для
  `EditorBuffer.kt` — строки файла (хунк `@@ -656,6 +656,15 @@`: добавленные строки 659-667).
- `build/mutation-t386/summary-round2-new.log` — более ранний частичный прогон (5/5 мутантов, 113
  тестов, другие имена тестов); итоговый — `summary-round2.log` (164 теста), он и сверялся.

## 2. Закрытие находок круга 1

| Круг 1 | Статус | Место в патче | Тест-страж (падает без исправления) |
|---|---|---|---|
| MAJ-1 — composition без live-команды теряла commit | **закрыта** | `refusal()`: условие «text nobody projected» теперь требует `compositionBase == null` (`ProjectedEditSession.kt:346-350`); открытая сессия при `composing == false` идёт в `observeWithoutComposition`, ветка `base != null` компилирует `base.value → observed` одной правкой (`:612-636`); `published()` (`:315-316`) не оставляет сессию «залипшей» после перезаписи поля | `MAJ-1 a composition finished without a new live command commits its text`; `a composition the field ended without a command is committed…`; M27 (4 red) |
| MAJ-2 — guard `CARET_CLAMPED` снимался no-op командой | **закрыта** | `followSelection()` (`:686-696`): кламп снимается только если выделение сдвинулось; вызывается из live-`SelectionOnly` (`:739-743`) и из наблюдения без pending (`:638-644`); `canonical()` (`:704-706`) держит каноническую точку клампнутого caret; `init` ставит её как `applyVisibility` (`:142-148`) | `MAJ-2 a live command that does not move the caret keeps the clamp`; `…a composition without a net change keeps the clamp`; `…a no-op observation keeps the clamp and the canonical point`; `…a moved selection ends the clamp…`; M37 (5 red), M04, M12, M38 |
| MAJ-3 — вставка на стыке при выделении шла по affinity | **закрыта** | `VisibleProjectionEditCompiler.kt:190-224`: `selectionRun = containingRun(min, max)`; на внутреннем стыке вставка уходит в run выделения; стык, к которому выделение не примыкает, — `Reveal(INSERTION_AWAY_FROM_SELECTION)` | `MAJ-3 a replaced selection on a fold joint inserts on the side of the selection`; `MAJ-3 an insertion on a joint takes the side of the run the selection lies in`; M34, M35 |
| MIN-1 — selection-only команда рвала цепочку в кадре | **закрыта** | `SelectionOnly`-шаг публикует `publicValue = candidate` (`:739-743`) — следующая команда кадра проходит `item.base == after.publicValue` | `MIN-1 a selection-only command inside one frame does not cut the chain`; M39 |
| MIN-2 — утечка отложенной видимости | **закрыта** | `recover()` сбрасывает `pendingVisibility` (`:919-927`); `observeInto` применяет отложенное, когда `compositionBase == null` (`:301-304`); `requestVisibility` не откладывает после recover (`composing && !work.rewroteField`, `:422`) и заменяет старый отложенный запрос (`:427-433`) | `MIN-2 a visibility deferred by the composing flag alone is applied when composing ends`; `MIN-2 an immediate visibility request replaces a deferred one`; `a deferred visibility is dropped with a session lost to a changed source…`; `a deferred visibility is applied when the composition is refused…`; `a visibility request is not deferred for a composition the rewritten field no longer has`; M25, M26, M41 |
| MIN-3 — «фантомная» форма буфера | **закрыта** | `EditorBuffer.kt:659-667`: форма `["a", ""]` + `[LF, null]` канонизируется на входе `replaceRanges` (на выходе канонизировалась уже патчем 01 круга 1); identity-правка по-прежнему возвращает `this` | `EditorBufferReplaceRangesTest`: `a trailing empty line without an ending edits like the terminated form`; `MIN-3 inserting at the virtual end keeps the final line break whatever the buffer form`; property `replaceRanges is the LF model the compiler assumes` (добавлены фантомные буферы); M42 (3 red) |
| MIN-4 — непроецированный текст принимался как tentative | **закрыта** (остаток того же класса — m-2) | `refusal()`: `pending.isEmpty() && composing && observed.text != queuedValue.text` (`:341-344`) | `MIN-4 text that no live command produced is refused during a composition too`; M40 |
| MIN-5 — вакуумный `textBuildCount` | **закрыта** | `Editor.serializedByEdits` читает счётчик на экземпляре-аргументе `replaceRanges`; отдельный тест в `EditorBufferReplaceRangesTest` | `replaceRanges does not serialize the buffer it is called on`; `400 KiB fixture…` (assert теперь содержательный) |
| MIN-6 — стражи без доказательства, отсутствующие сценарии | **закрыта** | Инварианты компилятора: M31-M36; session-гарды: M28, M29, M30, M45; M46/M47 объявлены defense in depth; сценарии «commit → REVEAL_REJECT», «отложенная видимость после правки», «`select()` между `requestLive` и `observe`» добавлены | `MIN-6 the compiler refuses inputs that break its own contract`; `MIN-6 visibility and cancel recover from a source of another length`; `MIN-6a/b/c`; `a programmatic selection between a live command and the observer drops the command`; `a programmatic selection inside a composition batch drops the commands`; `a deferred visibility follows an edit and is applied once` |

Отчёт круга 1 в мутационном контроле описывал 20/22; в круге 2 — 43/48 при 48 мутантах, все 22
старых мутанта сохранили статус (убиты те же классы guard'ов).

## 3. Acceptance criteria и безопасность данных

| AC | Статус | Доказательство |
|---|---|---|
| AC-1 mapping | выполнен | `VisibleProjection.kt` дельтой не тронут; тесты 05 без изменений |
| AC-2 edits | выполнен | MAJ-2 и MAJ-3 закрыты (§2); M02-M06, M34-M36, M37, M04. Замечание m-4: имя причины `INSERTION_AWAY_FROM_SELECTION` нигде не asserted |
| AC-3 versions | выполнен | stale/external — тесты круга 1, перебазированные с «избыточного» запроса на реальную смену видимости; новый `a redundant visibility request changes nothing` (M43). Исключение — проекция «ничего не видно» (m-1) |
| AC-4 composition | выполнен; остатки minor | MAJ-1, MIN-1, MIN-2, MIN-4 закрыты; M23-M27, M39-M41; тайминги перечислены в §7. Остатки: m-2 (конец сессии доверяет полю), m-5 (нормализация в кадре — вне дельты) |
| AC-5 mutation order | выполнен | `Reveal(UNMAPPED)` заменены инвариантами, которые срабатывают до первого эффекта (M31-M36); `cancelComposition` наблюдает до отмены; исключение в любом пути выбрасывается до `state = …` |
| AC-6 tests | выполнен | 164/0 в профильном логе (grep), `check` SUCCESS, 43/48 мутантов, выжившие обоснованы (§5). Дефекты покрытия: m-1, m-3 |

**Скрытые байты.** Новая логика вставки (`VisibleProjectionEditCompiler.kt:208-224`) даёт ровно три
исхода: run по affinity (collapsed), единственный run позиции (не стык), run выделения — его
`sourceStart` или `sourceEnd`, то есть граница своего run'а, а не скрытый диапазон; всё остальное —
`Reveal`. `ProjectedEditPlan.init` требует `edit.start in run.sourceStart..run.sourceEnd`. Ветка
«стык не при выделении» проверена и для reversed selection (сторона от направления не зависит), и для
выделения, целиком покрывающего run между двумя стыками. `checkNotNull(run)` через сессию недостижим:
`applyLive` не пускает базу с `baseValue.text != projectedText`, `requestLive` — кандидата с
selection вне текста.

**Устаревший токен.** Все точки компиляции сохранили проверки поколения. Новая точка входа
(`cancelComposition` → `observeInto`) проходит те же `refusal()`, `prepareCompositionBase()` и цикл
pending: трассировка «команда в очереди → реальная смена видимости → `cancelComposition`» даёт
`REJECT_STALE` при любом флаге `composing`, источник не меняется. Поколение под открытой сессией
по-прежнему не двигается ни одним путём (см. M09 в §5).

**Частичная правка, потеря и дублирование.** На логическую сессию — не более одного
`ApplySourceEdit`; отмена с прямым prefix'ом коммитит prefix один раз; повторный `cancelComposition`
или `observe` после commit'а — no-op (`compositionBase == null`). Эффекты `dirty` без правки нет.

## 4. Решения круга, расходящиеся с oracle

| Решение круга 2 | Oracle (`StateVisibleProjectionSpikeHarness.kt`) | Оценка |
|---|---|---|
| `cancelComposition(observed, composing, source)` сначала наблюдает поле | `cancelComposition()` (`:484-503`) отменяет любую anchored-сессию; commit, который наблюдатель ещё не видел, выбрасывается — результат зависит от тайминга | **Принимаю.** Устраняет ту же потерю commit'а, что MAJ-1, и выполняет ADR §4 («результат не зависит от scheduling observer»). Предусловие — свежие `observed`/`composing` и вызов до `finishComposingText` — записано в KDoc |
| Непроецированный текст отклоняется и во время composition | `observeComposition` (`:166-175`) принимает любой текст как tentative | **Принимаю** (ADR §3 строже oracle). Остаток на конце сессии — m-2 |
| После `RewriteField` сессия не считает поле composing | `reissueCurrentProjection()` (`:562-588`) сбрасывает только `previousComposition`, `compositionBase` может остаться открытой | **Принимаю** при условии, что владелец поля действительно заканчивает composition при перезаписи (обязательство записано в KDoc эффекта; вопросы Q-1, Q-2) |
| Запрос уже опубликованной видимости ничего не меняет | Любой `requestVisibility` поднимает поколение и переписывает поле | **Принимаю по смыслу** (FR-14, O-5 круга 1). В реализации не распознана проекция «ничего не видно» — m-1 |
| Каноническая точка клампнутого caret не перемапливается | `replaceVisibility` пересчитывает её по affinity (7 → 14 при START) | **Принимаю**: `init`, `applyVisibility`, `canonical()` и reveal теперь дают одну точку — ближайшую границу |
| `ProjectionRevealPolicy` — обязательный аргумент | Oracle всегда раскрывает всё | **Принимаю** (закрывает O-4 круга 1). Устаревший KDoc — m-4; переопределение на ALL осталось (Q-8) |
| `Reveal(UNMAPPED)` заменены инвариантами | `revealAndReject` | **Принимаю**: через сессию недостижимо, при прямом misuse компилятора — исключение до эффектов (M31-M36) |

## 5. Выжившие мутанты

Статическая сверка: 48 логов; у пяти выживших `BUILD SUCCESSFUL` при выполненном
`:core:editor:test` (без `UP-TO-DATE` и `FAILED`), у остальных `BUILD FAILED` с именами упавших тестов,
совпадающими с `summary-round2.log` (например M43 — `164 tests completed, 1 failed`; M23 — три имени
из summary); `unchanged … : True` для всех четырёх файлов.

| Мутант | Что отключает | Почему неотличим от живого стража через публичный API | Вывод |
|---|---|---|---|
| M09-terminal-token | проверку токена на конце сессии (`requireCurrentToken = true`) | Поколение двигают только `applyLive` → `Edited` и `applyVisibility`/`withVersions`. Первые вызываются лишь при `compositionBase == null` (цикл pending, ветка `base != null` после очистки, loop в `prepareCompositionBase` до якоря); вторые — в путях, которые либо требуют `compositionBase == null`, либо сами его сбрасывают (`recover`, `revealAndReject`, `rebase`, cancel, no-net finish). `select()` под сессией запрещён | обоснованно |
| M46-anchored-token | повторную проверку токена якоря в `observeComposition` | Якорь всегда создаётся с текущим токеном (`current.projection.token`, `after.projection.token`); плюс аргумент M09 | обоснованно |
| M47-session-base-chain | сверку `sessionBase` с `pending[sessionStart].base` | `requestLive` допускает команду только при `original == queuedValue` и ставит `queuedValue = candidate`, поэтому соседние элементы pending удовлетворяют равенству по построению; при `sessionStart == 0` сравнивается значение с самим собой | обоснованно |
| M48-run-range-length | `check(sourceEnd - sourceStart == oldEnd - oldStart)` | Оба offset'а вычислены как `run.sourceStart + (x - run.visibleStart)` — арифметическое тождество | обоснованно |
| M15-candidate-consistency-check | сверку проекции после правки с текстом кандидата | Комбинация M22 (M15+M14) убита пятью тестами: без проверки дефект remap'а ловят свойства | обоснованно |

Замечание без класса: список «defence in depth» в шапке `mutate.py` и `EXPECTED_TO_SURVIVE` совпадают
с итогом; незаявленных выживших нет.

## 6. Новые дефекты

Репродьюсеры — методы класса `VisibleProjectionEditCompilerTest` (двой `Editor`, хелперы
`foldedEditor`, `shown`, `secret`, `point`, `accept`, `reveal`, `stale`). Не запускались.

### m-1 (minor, регрессия дельты) — `requestVisibility` теряет маркер позиции caret проекции «ничего не видно»

**Место.** `ProjectedEditSession.kt:427-433` (r2-03, строки 195-202 патча); `VisibleProjection.kt:533`.

**Что не так.** В круге 1 непосредственный путь передавал в `applyVisibility` исходный список
диапазонов, и `VisibleProjection.of` сохранял пустой диапазон — маркер единственной позиции caret для
проекции, которая ничего не показывает (`VisibleProjection.kt:498-509`; закреплено тестом 05
`a fully hidden document keeps one caret position where it is put`). В дельте этот путь прогоняет
диапазоны через `union`, а `union` отбрасывает пустые. Два последствия:

1. Для полностью скрытого документа с маркером в `c != 0` любой непосредственный запрос, оставляющий
   документ скрытым, переносит позицию caret на `0` и помечает её clamped; следующая правка вместо
   вставки в `c` раскрывает весь документ и отбрасывается.
2. Короткое замыкание «уже опубликованная видимость» сравнивает `[]` с `[SourceRange(c, c)]`, поэтому
   для пустого документа избыточный запрос по-прежнему создаёт новое поколение и `RewriteField` —
   вопреки KDoc («no new generation, no rewrite») и имени теста `a redundant visibility request
   changes nothing`. Команда в очереди при этом становится stale.

**Почему minor.** Скрытые байты не затронуты, исход fail-closed и виден пользователю (reveal, caret
на границе). Folding, narrowing и окно, насколько видно из ADR и спеки, не создают проекцию «ничего не
видно» у непустого документа (свёрнутый заголовок виден сам, окно непусто), реалистичен пустой
документ — там эффект исчерпывается лишним поколением, как в круге 1. Но пункт 1 — регрессия, и именно
на это обещание T-387 будет опираться (FR-14). **Не исключено:** если в продукте возможен пустой narrow
(например, суженный регион удалён целиком) и адаптер передаёт его как пустый диапазон, пункт 1 лежит на
реальном пути и его стоит поднять до major (Q-10) — по S-017 проверить не мог, входы ограничены.

```kotlin
@Test
fun `R2-m1 - a projection that shows nothing survives a visibility request`() {
    // (1) Everything is hidden; the one caret position is at source 3.
    val baseline = Editor("SECRET", listOf(SourceRange.point(3)), initialSelection = point(3))
    assertEquals(accept, baseline.type("X"))
    assertEquals("SECXRET", baseline.source)

    val requested = Editor("SECRET", listOf(SourceRange.point(3)), initialSelection = point(3))
    val version = requested.session.token.projectionVersion
    requested.apply(
        requested.session.requestVisibility(requested.session.projection.visibleRanges(), requested.source),
    )
    assertEquals(version, requested.session.token.projectionVersion)                  // фактическое: version + 1
    assertEquals(ProjectionSelection.point(3), requested.session.absoluteSelection)  // фактическое: point(0)
    assertFalse(requested.session.caretClamped)                                       // фактическое: true
    assertEquals(accept, requested.type("X"))                                         // фактическое: REVEAL_REJECT
    assertEquals("SECXRET", requested.source)                                         // фактическое: "SECRET", поле показывает весь текст

    // (2) An empty document: a redundant request must not stale a queued command.
    val empty = Editor("", listOf(SourceRange.point(0)))
    assertEquals(accept, empty.queue("X", point(1)))
    empty.visibility(SourceRange.point(0))
    empty.sync()
    assertEquals("X", empty.source)                 // фактическое: "" — команда стала stale
    assertEquals(0, empty.session.reissueCount)     // фактическое: 1
}
```

Ожидание — по KDoc `requestVisibility` («changes nothing») и контракту `VisibleProjection.of`
(«typing there inserts at exactly that source offset»). В круге 1 пункт (1) давал `RangeEdit(3, 3, "X")`
и после запроса. Направление исправления: сравнивать канонические формы (`VisibleProjection.of` от
новых диапазонов с текущими runs, без сверки версий) и не прогонять через `union` запрос, после
которого ничего не видно.

### m-2 (minor) — на конце открытой сессии коммитится текст, которого не создала ни одна команда

**Место.** `ProjectedEditSession.kt:346-350` (условие `refusal`), `:612-636` (ветка `base != null`).

**Что не так.** MIN-4 закрыт для состояния composition: при `composing == true` текст, отличный от
`queuedValue.text`, отклоняется (`:341-344`). Но как только поле перестаёт быть composing, та же
открытая сессия принимает любой текст: предохранитель «text nobody projected» отключён условием
`compositionBase == null`, а ветка `base != null` компилирует `base.value → observed` без проверки
`observed.text == queuedValue.text`. ADR §3: непроецированный public text отклоняется до любых
source/dirty/undo mutations. Для срабатывания нужна запись в поле мимо `InputTransformation` либо
неотменённая отклонённая команда — как и у исходного MIN-4, defense in depth; oracle ведёт себя так же.
Отличие от MAJ-1: там наблюдаемый текст равен tentative (`queuedValue.text`), строгая сверка его не
затронула бы.

```kotlin
@Test
fun `R2-m2 - text that no live command produced is not committed at the end of a session`() {
    val editor = foldedEditor()
    editor.select(point(8))
    assertEquals(accept, editor.propose(shown.replaceRange(8, 8, "e"), point(9), composingAfter = true))
    assertTrue(editor.session.hasCompositionBase)
    editor.composing = false
    editor.field = ProjectedValue(shown.replaceRange(8, 8, "ZZZ"), point(11))   // no admitted command made this
    editor.sync()
    assertEquals(secret, editor.source)                               // фактическое: "* Head\nSECRET\nbZZZody\n* Tail\n"
    assertEquals(shown, editor.field.text)                            // фактическое: "* Head\nbZZZody\n* Tail\n"
    assertEquals(1, editor.session.staleCount)                        // фактическое: 0
}
```

Тот же сценарий с `composing == true` теперь даёт `stale` (тест MIN-4). Направление: на конце сессии
при пустом pending требовать `observed.text == queuedValue.text`, иначе `reissueCurrent`.

### m-3 (minor, тест) — «MAJ-1 … with a selection change»: выделение не меняется

**Место.** r2-04, тест `MAJ-1 the end of a composition with a selection change and no text command`.

**Что не так.** После `propose(shown.replaceRange(8, 8, "가"), point(9), …)` поле уже показывает
`point(9)`; строка `editor.field = ProjectedValue(editor.field.text, point(9))` ничего не меняет.
Тест сводится к `MAJ-1 a composition finished without a new live command commits its text` без части
assert'ов. Сценарий в имени — конец сессии, при котором выделение отличается и от tentative, и от базы,
— не выполнен; регрессия, при которой canonical selection берётся из базы, а не из наблюдаемого значения,
не будет замечена. Исправление:

```kotlin
editor.composing = false
editor.field = ProjectedValue(editor.field.text, point(8))   // `finishComposingText`, caret after `b`, left of `가`
editor.sync()
assertEquals("* Head\nSECRET\nb가ody\n* Tail\n", editor.source)
assertEquals(1, editor.applied.size)
assertEquals(ProjectionSelection.point(15), editor.session.absoluteSelection)
```

### m-4 (minor, docs/API) — KDoc и счётчики расходятся с кодом

**Место.** `ProjectedEditSession.kt:397-435`, `:206-207`; `VisibleProjectionEditCompiler.kt:34`, `:391-395`.

- `ProjectionRevealPolicy` (компилятор `:391-395`): «The default unfolds everything» — дельта убрала
  значение по умолчанию (конструктор сессии теперь требует политику).
- `requestVisibility` (`:397-414`): «A request for the visibility that is already published changes
  nothing… a redundant request must not make commands in flight stale» — верно только при трёх
  условиях сразу: нет открытой сессии и `composing == false` (иначе запрос откладывается и позже
  применяется как настоящий reissue с новым поколением), в этом вызове не было `recover`, и
  `union(ranges)` совпадает с `visibleRanges()` буква в букву (незаклампленные диапазоны за EOF и
  проекция «ничего не видно» не совпадают — m-1). Интегратор, полагающийся на KDoc, получит stale.
- `reissueCount` («Number of view-only rewrites of the field»): после `recover` внутри
  `requestVisibility` выполняются два `applyVisibility` на одну инструкцию полю (второй `rewrite()`
  заменяет первый эффект) — счётчик `+2`, эффект один.
- `INSERTION_AWAY_FROM_SELECTION` не asserted ни одним тестом: `each guard names its reason` не
  дополнен, в `MAJ-3 an insertion on a joint takes the side of the run the selection lies in`
  проверяется только решение. Тест пройдёт, если ветка вернёт любую другую причину reveal.
- `ProjectionDecision.REVEAL_REJECT` (`:34`): «everything is revealed» — при собственной политике
  раскрывается только то, что она назвала (вне дельты).

```kotlin
@Test
fun `R2-m4 - a visibility request after a recovery is one reissue`() {
    val editor = foldedEditor()
    editor.select(point(8))
    editor.propose(shown.replaceRange(8, 8, "draft"), point(13), composingAfter = true)
    editor.visibility(SourceRange(0, 7))
    editor.buffer = editor.buffer.replaceRanges(listOf(EditorBuffer.RangeEdit(26, 26, "!")))
    editor.visibility(SourceRange(14, 26))
    assertEquals(1, editor.rewrites.size)
    assertEquals(1, editor.session.reissueCount)     // фактическое: 2
}

// в `each guard names its reason`, на проекции из трёх run'ов "aaaa\nHIDDEN\nbbbb\nHIDDEN\ncccc\n":
assertEquals(ProjectionRevealReason.INSERTION_AWAY_FROM_SELECTION, reason(range(2, 4), "aaaa\nbbbb\nXcccc\n"))
```

### m-5 (minor; вне дельты, перенесено из круга 1) — нормализующая команда рвёт цепочку кадра

**Место.** `ProjectedEditSession.kt:579-586` (loop прямого prefix в `prepareCompositionBase`), `:646-663`
(цикл pending). Эти строки дельтой не изменялись; отчёт круга 1 упоминал поведение в таблице B
(«нормализация (CRLF/EOF) в середине кадра рвёт цепочку (fail-closed)») без класса. Привожу с
сценарием, потому что новая `published()` опирается именно на `rewroteField` от нормализации, и потому
что это прямое расхождение с AC-4 («observer-timing варианты дают одинаковые edits»). Не регрессия:
в круге 1 итог был тем же (composition теряется на конце сессии через `REJECT_STALE`).

**Что не так.** После принятой правки с нормализацией (`keepsFinalNewline` — любая вставка в виртуальный
EOF документа с финальным переводом; CRLF) `publicValue` содержит нормализованный текст, а следующая
команда кадра законно основана на ненормализованном кандидате: `item.base != after.publicValue` →
`REJECT_STALE`, набранный текст отбрасывается. Если следующая команда начинает composition, сессия
якорится на ненормализованном значении и тут же закрывается `published()` — tentative-текст
исчезает из поля, `session.fieldValue` до следующего наблюдения содержит текст, которого в поле нет,
следующая команда IME отклоняется в `requestLive`. При наблюдателе между командами оба сценария дают
другой результат.

```kotlin
@Test
fun `R2-m5 - two direct commands of one frame at the virtual end keep both`() {
    // The observer runs between the commands: two edits.
    val split = Editor("a\n", listOf(SourceRange(0, 2)))
    split.select(point(2))
    assertEquals(accept, split.queue("a\nX", point(3)))
    split.sync()
    assertEquals(accept, split.queue("a\nX\nY", point(4)))
    split.sync()
    assertEquals("a\nX\nY\n", split.source)

    // The same keystrokes in one frame.
    val oneFrame = Editor("a\n", listOf(SourceRange(0, 2)))
    oneFrame.select(point(2))
    assertEquals(accept, oneFrame.queue("a\nX", point(3)))
    assertEquals(accept, oneFrame.queue("a\nXY", point(4)))
    oneFrame.sync()
    assertEquals("a\nX\nY\n", oneFrame.source)     // фактическое: "a\nX\n", staleCount == 1 — `Y` потерян
}

@Test
fun `R2-m5b - a composition that starts right after a normalizing command survives`() {
    // The observer runs in between: the direct edit and the composition are both kept.
    val split = Editor("a\n", listOf(SourceRange(0, 2)))
    split.select(point(2))
    assertEquals(accept, split.queue("a\nX", point(3)))
    split.sync()
    assertEquals(accept, split.queue("a\nX\n가", point(4), composingAfter = true))
    assertEquals(accept, split.queue("a\nX\n가나", point(5), composingAfter = false))
    split.sync()
    assertEquals("a\nX\n가나\n", split.source)

    // One frame: the direct command and the first composing command.
    val oneFrame = Editor("a\n", listOf(SourceRange(0, 2)))
    oneFrame.select(point(2))
    assertEquals(accept, oneFrame.queue("a\nX", point(3)))
    assertEquals(accept, oneFrame.queue("a\nX가", point(4), composingAfter = true))
    oneFrame.sync()
    // Ожидание: как при наблюдателе между командами — две правки, "a\nX\n가\n".
    // Фактическое: одна правка ("a\nX\n"), hasCompositionBase == false, session.composing == false,
    // поле ("a\nX\n", point(3)) без "가"; session.fieldValue всё ещё содержит "가";
    // следующая команда IME от реального поля — REJECT_STALE в requestLive.
}
```

**Почему minor, а не major.** Класс тот же, что у MIN-1 круга 1 (команда кадра отброшена, fail-closed,
без потери закоммиченного текста); нужен пакет из двух и более команд между наблюдениями, где первая
требует нормализации. Достижимость пакета зависит от того, как T-387 подключит наблюдатель (при
`snapshotFlow` все команды одного кадра сливаются). Если владелец считает это major — вердикт меняется
на FAIL по одному этому пункту; решение за ним (Q-10). Направление: цепочку команд вести в координатах
IME (`item.base == предыдущий candidate`), а нормализованное значение публиковать отдельно.

## 7. Проверено — замечаний нет

- **Скрытые байты при вставке на стыке.** Collapsed — по affinity; выделение, примыкающее к стыку
  концом (`range(2, 7)`) или началом (`range(7, 12)` при END), — на сторону run'а выделения; reversed —
  та же сторона; выделение из трёх run'ов и стык вне выделения — `Reveal`; выделение поверх скрытых
  байтов — `SELECTION_CROSSES_HIDDEN` до diff'а. Property-тесты 06 сравнивают скрытый текст до/после.
- **Кламп caret.** Снимается только сдвинувшимся выделением (наблюдение, live-команда), `select()`,
  правкой или recover/reveal; no-op live-команда, no-op наблюдение, composition без net-изменения и
  cancel на клампнутом caret его сохраняют вместе с канонической точкой.
- **Composition и тайминги наблюдателя.** Наблюдатель внутри; начало и конец между наблюдениями;
  прямой prefix до composition (наблюдатель внутри и только в конце); prefix переживает cancel;
  cancel до первого наблюдения (с prefix и без); cancel после того, как поле перестало composing
  (коммит не отбрасывается); пустой commit; composition на клампнутом caret; composition, запущенная
  до первой команды без якоря (отклоняется, как в oracle); отложенная видимость применяется один раз
  (в том числе после remap правкой commit'а), сбрасывается `recover`/`rebase`/reveal, не откладывается
  после recover, не переносится в чужую сессию.
- **Поколение.** Не двигается под открытой сессией; late/external кандидат всегда stale; пакет вокруг
  реальной reissue stale целиком, включая прямой prefix; `select()` между `requestLive` и `observe`
  рвёт пакет (fail-closed, закреплено).
- **`cancelComposition`.** Новый вход не добавил пути к stale-записи, дублю или потере prefix; при
  `recover`, отказе, reveal ведёт себя как наблюдение.
- **«Фантомная» форма буфера.** Канонизация на входе: рекурсия не глубже одного уровня (после
  `dropLast` последний ending не `null`), identity возвращает `this`, длины обеих форм совпадают,
  CRLF/BOM/dirty — в тесте `EditorBufferReplaceRangesTest`; побочного изменения представления для
  других вызывающих нет — в круге 1 выход уже канонизировался для любой правки, кроме EOF.
- **Тесты дельты.** Изменённые тесты перебазированы честно: `reissue()` — две реальные смены
  видимости вместо ставшего no-op запроса, `assertEquals(2L, projectionVersion)`,
  `a composing command queued before a reissue is stale at once` теперь меняет видимость по-настоящему.
  `serializedByEdits` и `replaceRanges does not serialize…` читают счётчик на правильном экземпляре.
  Property `replaceRanges is the LF model…` с фантомными буферами может упасть (M42 убит тремя тестами).
  Мутант на каждое исправление круга 1 падает на заявленном тесте (сверка `summary-round2.log` с логами).

## 8. Вопросы и предположения

- **Q-1 (T-387, не проверял).** В Compose каждая правка текста поля проходит через тот же
  `InputTransformation`. Применение владельцем собственного `RewriteField`/`MoveSelection` не должно
  попадать в `requestLive`, иначе `original != queuedValue` и перезапись будет отменена как stale.
  Предусловие для адаптера нигде не записано.
- **Q-2 (T-387, не проверял).** Сессия считает, что перезапись поля заканчивает composition. Снимает ли
  `state.edit { replace(0, length, …) }` composition само по себе, неизвестно; если нет, адаптер обязан
  закончить её явно, иначе дальнейшие команды IME отклоняются как stale (fail-closed).
- **Q-3.** У конца сессии без команды (новый путь MAJ-1) нет пред-guard'а «видимый текст источника
  равен `projectedText`», который есть у путей с pending и с `composing`. При внешней правке той же
  длины без `rebase` commit компилируется по устаревшей проекции: вставка попадает в верный offset,
  замена по изменённым символам выбрасывает `IllegalStateException` из `observe` (класс O-15 круга 1).
  Адаптер обязан звать `rebase` после каждой внешней правки (O-11) — тогда недостижимо.
- **Q-4.** Если наблюдение при `composing == true` отклонено без перезаписи (например, selection вне
  текста — только `MoveSelection`), а отложенная видимость была, `applyPendingVisibility` переписывает
  поле уже после того, как `published()` вычислен, и `session.composing` остаётся `true`. Следующее
  наблюдение лечит; путь редкий.
- **Q-5 (вне дельты).** Инвертированный диапазон в запросе, отложенном во время composition,
  сохраняется без проверки (`union` её не делает) и бросает `IllegalArgumentException` при later
  применении внутри `observe`.
- **Q-6.** Ветка короткого замыкания «избыточный запрос заменяет старый отложенный»
  (`if (current.pendingVisibility != null) publish(…)`) не покрыта тестом: существующий
  `MIN-2 an immediate visibility request replaces a deferred one` идёт через `applyVisibility`.
- **Q-7 (вне дельты, как O-6/O-7 круга 1).** Кламп снимается любой сменой видимости, после которой
  каноническая точка видима; открытие сессии с caret в конце заголовка (source-offset перед свёрнутым
  телом) при START affinity даёт кламп, и первый символ раскрывает всё.
- **Q-8 (остаток O-4 круга 1).** Политика, которая скрыла бы выделение, подменяется на ALL — для
  оконного редактора это может отдать полю весь источник.
- **Q-9 (T-387).** `select()` бросает исключение при открытой сессии. Тап во время composition —
  обычное действие; адаптер должен закончить composition раньше, чем звать `select()`.
- **Q-10 (оценки).** MIN-4 посчитан закрытым, остаток вынесен в m-2; m-5 — minor по калибру MIN-1
  круга 1; m-1 — minor при условии, что пустой narrow в продукте невозможен или не передаётся
  маркером. Если владелец оценивает m-1 или m-5 как major, вердикт круга — FAIL.
- **Q-11 (предположение).** Тело `EditorBuffer.replaceRanges` вне хунков не видно: предполагается,
  что смещения правок валидируются внутри рекурсивного вызова и `withState` сохраняет состояние, кроме
  строк и ending'ов.

## 9. Итог

Дельта закрывает все девять находок круга 1, каждое исправление закреплено тестом и мутантом.
Регрессия безопасности данных не найдена: скрытые байты, устаревшие токены и атомарность правок
защищены теми же механизмами, что и в круге 1, а новый вход `cancelComposition` проходит те же
проверки. Найдены пять minor; из них к дельте относятся m-1 (вырожденная проекция в
`requestVisibility`), m-2, m-3, m-4. Рекомендуется закрыть m-1 и m-3 до начала T-387: оба дёшевы и
лежат на пути, на который адаптер будет опираться.

