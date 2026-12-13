# T-393 — независимое ревью круга 2 (round 1)

- **Вердикт: FAIL** — 0 blocker / **1 major** / 4 minor.
- **Диапазон кода:** `git diff 37c86013..1cc762fc` (14 файлов, +1465/−260).
- **Вход:** task-контракт T-393 (AC-5…AC-13, «Запреты», формы класса, самопроверка),
  S-029, ADR-0020/0025/0027. История реализации, HANDOFF, lessons и прежние отчёты
  не читались.
- **Условия ревью.** Профиль ревьюера (`.opencode/agents/reviewer.md`) даёт только
  чтение и `git diff/log/show`; запись — только `docs/reviews/**`. Поэтому **ни один
  тест не запускался**, временных файлов нет. Репродьюсеры ниже — код + команда +
  результат, выведенный из кода; первому исполнителю нужно их прогнать. «Проверено»
  здесь означает «проверено чтением кода», если не сказано иное.
- `git status --short` профилю недоступен; `git diff --stat HEAD` пуст.

## Таблица находок

| # | Класс | Где | Суть |
|---|---|---|---|
| M-1 | major | `EditorViewModel.kt:2532-2546, 2553-2560, 2577-2595`; `EditorViewModelPackedKeystrokeTest.kt:96-120` | AC-5 называет yank; C-y и M-y пишут через `withEditableText` — O(строк) материализаций; страж yank не выполняет |
| m-1 | minor | `EditorBuffer.kt:355-361` против `:334` | packed-путь `firstLinePrefixed` сворачивает регистр иначе, чем plain-путь: расхождение представлений для U+017F |
| m-2 | minor | `EditorViewModelPackedKeystrokeTest.kt:90-94, 123-135`; `EffectiveTodoKeywordsTest.kt:139-150` | пороги стражей кумулятивные на сценарий, а не на команду; 13 клавиш вместо 20; нет ассерта оконного режима |
| m-3 | minor | `EditWindowController.kt:35-39, 469` | реализация `lineStartOffset` по умолчанию не отвечает 0 для пустого документа; `documentLength()` стал мёртвым |
| m-4 | minor | контракт AC-10 (стр. 185-189) против самопроверки (стр. 369-383) | абсолютное число ≤ 90 мс не достигнуто (94–101) — нужно явное решение |

## M-1 (major) — AC-5 «yank» не закрыт, и страж его не проверяет

**Где.** `EditorViewModel.yank` (`:2532-2546`), `yankPop` (`:2553-2560`) → private
`replaceRange` (`:2577-2595`) → `buffer.withEditableText(...)`. C-y приходит из
`EditorScreen.kt:516, 2327, 3037`. В сценарии стража yank отсутствует.

**Что.** `withEditableText` (`EditorBuffer.kt:400-434`, вне diff) на packed-буфере:

1. `split('\n')` строит новую строку на каждую строку документа (шов это не считает);
2. `sameEditableText` сравнивает `parsed.lines == lines` поэлементно и материализует
   строки packed-списка до первой разницы (`PackedLineList.get`, `:1361-1365`);
3. `PackedLineList.of(plainList)` собирает текст посимвольно.

C-y на 5000-й строке `home.org` — порядка 5 000 материализаций, 10,8 тыс. новых
String и 6–7 полных копий текста: по порядку величины цена прежнего прохода
`replaceRanges` (50 мс / 6 МиБ на эмуляторе — таблица задачи; сам не измерял).
AC-5 требует ≤ 16 строк на команду и называет yank. Контракт одновременно относит
`withEditableText`/`sameEditableText` к холодным («Запреты», стр. 224) — противоречие
внутри контракта, код идёт по второй записи.

**Формы класса «запись всего текста через `withEditableText`».**

| Форма | Где | На пути | Статус |
|---|---|---|---|
| `yank` (C-y) | `EditorViewModel.kt:2532` | клавиша, палитра | проверено: материализует |
| `yankPop` (M-y) | `:2553` | клавиша, палитра | проверено: тот же путь |
| `applyReplacement` (query-replace) | `:1864-1896` | тёплая; в контракте записан только `replaceCorpus` | проверено: тот же путь |
| `mxInsertText` | `:1407-1444` | production-вызовов не найдено (grep по репозиторию) | проверено: вне пути |
| `onTextChanged`, `onWindowTextChanged` | `:745`, `:827` | legacy, production-вызовов не найдено | проверено: вне пути |

**Репродьюсер** (не запускался):

```kotlin
// app/src/test/java/com/example/andromacs/feature/editor/TmpReviewT393YankTest.kt
// Обвязка (диспетчеры, FakeEditorRepository, FakeSaveRepository, loaded, largeText) —
// копия EditorViewModelPackedKeystrokeTest без изменений.
@Test
fun `C-y on a large document materializes the lines before the caret`() = runTest {
    val viewModel = loaded(largeText())
    val document = (viewModel.state.value as EditorState.Loaded).buffer
    val caret = document.lineStartOffset(5_000) + 7
    val before = EditorBuffer.materializedLineReads.get()
    val inserted = viewModel.yank(caret, "yanked")   // interprogram-paste: ring наполняется сам
    advanceUntilIdle()
    val reads = EditorBuffer.materializedLineReads.get() - before
    assertNotNull(inserted)
    assertTrue("one C-y materialized $reads lines (AC-5: <= 16)", reads <= 16)
}
```

```bash
. scripts/env.sh && ./gradlew :app:testDebugUnitTest --tests "com.example.andromacs.feature.editor.TmpReviewT393YankTest"
```

Ожидаемый фактический результат: RED, `one C-y materialized 5001 lines`. Ожидаемый
по AC-5: ≤ 16.

**Исправление.** Писать yank, yank-pop и замену одним `RangeEdit` через
`buffer.replaceRanges` с публикацией через `applyMxEdit`, как делает
`onProjectionEdit` (`:964-988`). Это меняет семантику на краях: `withEditableText`
нормализует смешанные окончания и снимает финальную LF при вставке в point-max,
`replaceRanges` сохраняет и то и другое. Перепроверить `EditorViewModelNarrowingEndTest`
(yank на EGV и point-max, стр. 121-480) и `EditorViewModelProjectionEditTest.merged`.
Затем добавить yank и yank-pop в страж AC-5 с ассертом на команду и убрать
`withEditableText`/`sameEditableText` из списка холодных в контракте.

## m-1 (minor) — регистр в `firstLinePrefixed`: plain и packed расходятся

**Где.** `EditorBuffer.kt:334` (plain: `trimStart().startsWith(prefix, ignoreCase = true)`)
против `:355-361` (packed: `lowercaseChar()` с обеих сторон). Парсер решает через
`Regex(…, IGNORE_CASE)` (`OrgParseConfig.kt:45-48`).

**Что.** Kotlin `ignoreCase` считает символы равными, если совпадает верхний **или**
нижний регистр; packed-путь смотрит только нижний. `ſ` (U+017F): верхний — `S`,
нижний — сам `ſ`. Строка `#+ſEQ_TODO: ONE | TWO` — кандидат в plain-списке и не
кандидат в packed. Один документ получает разные `firstLinePrefixed` (а на устройстве —
разные `effectiveTodoKeywords`) в зависимости от числа строк. На ART `java.util.regex`
основан на ICU со свёрткой регистра Unicode, то есть старое правило T-232 (проход с
парсером) такую строку принимал, а packed-путь теряет директиву. Влияние на практике
ничтожно, но это расхождение представлений того же класса, что страхует AC-9. На
устройстве не проверялось.

**Формы класса «способ сравнения регистра»:** U+017F вместо `S` — расходится
(проверено); `ı` (U+0131, верхний `I`), K (U+212A), Å (U+212B) — не применимо, этих
букв в префиксах нет (проверено); прочие формы — не проверено.

**Репродьюсер** (не запускался):

```kotlin
// core/editor/src/test/java/com/example/andromacs/core/editor/TmpReviewT393PrefixCaseTest.kt
@Test
fun `a directive found in a plain buffer is found in a packed one`() {
    val body = "* heading\n#+\u017FEQ_TODO: ONE | TWO\nbody\n"
    val found = "#+\u017FEQ_TODO: ONE | TWO"
    val filler = (0 until 1_100).joinToString("") { "filler %04d\n".format(it) }
    assertEquals(found, EditorBuffer.fromText(body).firstLinePrefixed("#+SEQ_TODO:") { _, line -> line })
    assertEquals(found, EditorBuffer.fromText(filler + body).firstLinePrefixed("#+SEQ_TODO:") { _, line -> line })
}
```

```bash
. scripts/env.sh && ./gradlew :core:editor:test --tests "com.example.andromacs.core.editor.TmpReviewT393PrefixCaseTest"
```

Ожидаемый результат: первый ассерт зелёный, второй — `expected:<#+ſEQ_TODO: ONE | TWO> but was:<null>`.

**Исправление.** В packed-пути сравнивать тем же предикатом, что и plain:
`content.startsWith(prefix, at, ignoreCase = true)` (строка уже ограничена `lineEnd`).

## m-2 (minor) — стражи слабее, чем заявлено в AC-5/AC-6

**Где.** `EditorViewModelPackedKeystrokeTest.kt:90-94, 123-135`.

- Пороги `reads <= 16 * commands` и `lookups <= 3_000 * commands` — на весь сценарий
  (21 команда → 336). Сценарий тратит 26, поэтому одна команда может материализовать
  до 310 строк и остаться зелёной. C-y на 300-й строке внутри сценария даст
  26 + 301 = 327 ≤ 336 — то есть дефект M-1 страж не поймал бы и при добавлении yank.
- AC-5 пишет «20 клавиш»; в сценарии 13 (10 букв, Backspace, Enter, замена).
- Нет ассерта, что включён оконный режим (`viewModel.windowState.value.window != null`):
  он включён по размеру документа, но при смене порога страж молча перестанет
  покрывать контроллер.
- AC-6 «читает ≤ 16 строк» проверяется только для формы «буфер без директивы»
  (`EffectiveTodoKeywordsTest.kt:139-150`); в остальных формах — только равенство.

**Исправление.** Ассерт `reads`/`lookups` в обёртке `command()` (на команду); 20 клавиш;
ассерт окна; в `EffectiveTodoKeywordsTest.check` — обёртка `materialized { }` с ≤ 16.

## m-3 (minor) — `WindowDocument.lineStartOffset` по умолчанию и мёртвый код

**Где.** `EditWindowController.kt:35-39, 469`.

Прежний `documentLength()` для `lineCount == 0` возвращал 0 безусловно. Реализация по
умолчанию в этом случае даёт `(0 − 1).coerceAtLeast(0) + endsWithNewline`, то есть 1
для double с нулём строк и `endsWithNewline = true`; тогда `toLocalOffset(0)` даёт
`null` вместо `0`. Реальные буферы не затронуты (пустой `EditorBuffer` всегда без
финальной LF), оба существующих double корректны (`EditWindowControllerTest.kt:188`).
`documentLength()` после правки не имеет вызовов.

**Репродьюсер** (не запускался): `object : WindowDocument { lineCount = 0;
endsWithNewline = true; … }.lineStartOffset(0)` — фактически 1, ожидается 0.

**Исправление.** `if (lineCount == 0) return 0` в реализации по умолчанию; удалить
`documentLength()`.

## m-4 (minor) — AC-10 по букве не выполнен

Самопроверка задачи (стр. 379-383): home-подобный файл — 94–101 мс/клавишу при
критерии ≤ 90; относительный критерий (≤ +25 %) выполнен (×1,13). Объяснение — другая
harness и база мелкого файла 74–87 вместо 52 — разумное, но критерий как написан не
выполнен. Нужно решение владельца (перебазировать AC-10 или принять остаток), а не
молчаливый допуск. Числа не проверял: instrumented-прогоны ревьюеру запрещены.

## Статус остальных AC

- AC-11: guard 400k красный на базовой сборке (T-394) — условие закрытия круга, вне diff.
- AC-12 (docs/11), AC-13 (телефон): не ревьюились / ждут деплоя.

## Что проверено (чтением кода)

- **`replaceRanges`/`replaceRange` и `LinePlan`.** Массив `sources` и план добавляются
  парами, счётчики совпадают на всех ветках (виртуальный конец, правка до EOF, merging
  соседних правок); разделителей ровно `size − 1`; чекпойнты `ofContent` корректны при
  любом `size`. Формы: одиночная правка, пакет, composite-правка одной строки,
  виртуальный конец, удаление финальной LF, два перевода на EOF, phantom-форма, порог
  1023→1024→523 и обратно — проверено; запуском — нет.
- **Служебные проходы.** `serializedSize`, `maxLineBytes`, `editableText()`, `text()`,
  `utf8Length` (`EditorBuffer.kt:171-206, 234-249, 722-823`): LF-uniform и CRLF-uniform
  — один проход; смешанные окончания — `text()` по-прежнему делает lookup на строку
  (только при `toBytes()`: save и same-size `isDirty`). Суррогатные пары и одиночные
  суррогаты эквивалентны прежней построчной формуле; теста на не-ASCII в diff нет.
- **`lineStartOffset`/`lineOfOffset`/`lineLength`/`lineByteLength`** — plain и packed,
  пустой документ, с финальной LF и без, отрицательные и запредельные аргументы:
  равны прежнему проходу. `lineOfAbsoluteOffset` и `EditorStatus.lineOfOffset`
  эквивалентны прежнему walk на всех смещениях — инварианты T-335 не сдвинуты.
- **`WindowDocument.lineStartOffset`.** `BufferWindowDocument` равен прежнему
  префикс-кэшу и контроллера, и документа; для double — как в m-3.
- **`EditedSource.subSequence`.** Диапазоны до, внутри, после замены, через начало,
  через конец, через всё, пустые на каждой границе, чистая вставка, чистое удаление,
  цепочка `Workspace.apply` (`ProjectedEditSession.kt:60-62`) — все дают текст
  посимвольного `get`. Единственное изменение поведения — `startIndex > endIndex`
  теперь бросает IOOBE вместо пустой строки; таких вызовов нет.
- **`effectiveTodoKeywords`.** Регистр ASCII, ведущие пробелы и табы, пустая директива,
  не-директива с `#+`, отклонённый первый кандидат — равны правилу T-232; кроме m-1.
- **Потокобезопасность.** `plainStartsCache` публикуется через `volatile` готовым;
  счётчики-швы атомарны (нужны: `effectiveTodoKeywords` вызывается на `Dispatchers.Default`,
  `EditorScreen.kt:1775`); `lazy(NONE)` читается только в композиции (`:1961, 1969`).
- **Запреты.** Публичный контракт `EditorBuffer` только расширен; `lines`/`get` не
  менялись; буферы < 1024 строк в прежнем представлении (добавлен ленивый `IntArray`
  до 4 КиБ на буфер); T-390/T-391 и ADR не затронуты; холодные проходы не рефакторены.
- **Проба `EditorTypingPerfProbeTest`.** Ассерты — только корректность; разогрев до
  слушателя `FrameMetrics`; журнал сбрасывается до замера. Влияния на собственные
  числа не вижу.

## Что не проверено

- Любой запуск тестов: AC-7 (мутации a–g), AC-9 («всё зелёное»), репродьюсеры M-1…m-3.
  Статически каждая из семи мутаций соответствует стражу, который должен покраснеть.
- Instrumented: AC-10, AC-11, влияние пробы на memory-guard'ы (порядок классов в
  процессе) — запрещено условиями.
- Поведение m-1 на устройстве; docs/11.

## Наблюдения без дефекта

- Швы `materializedLineReads`/`packedLineLookups` публичные и process-wide; прецедент
  `textBuildCount` — `internal`. Цена — атомарный инкремент на lookup.
- `firstLinePrefixed` стоит пропорционально числу `#` в документе; вне пути клавиши.
- `EditorScreen.kt:1930-1939`: тело `lazy { … }` не сдвинуто на уровень вложенности.
