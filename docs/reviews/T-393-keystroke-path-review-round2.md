# T-393 — независимое ревью круга 2 (round 2)

- **Вердикт: FAIL** — 0 blocker / **1 major** / 3 minor. Major — не в production-коде
  дельты (он блокеров/major не содержит), а в instrumented-пробе: варианты «`C-y`»
  меряют печатание, а не `C-y`; записанные как измерение `C-y` числа — не измерение
  `C-y` (R-EVIDENCE, гейт-база docs/11).
- **Диапазон кода:** `git show b0135f8c` (код и тесты), `git show 65673545`
  (документы); контекст — `git diff 37c86013..HEAD -- app core scripts`.
- **Вход:** task-контракт T-393 (AC-5…AC-13, «Запреты», § самопроверки после круга
  ревью 1), отчёт круга 1 (M-1, m-1…m-4), S-029, ADR-0020/0025/0027, S-059. История
  реализации, HANDOFF, lessons не читались.
- **Условия ревью.** В этом кругу профиль ревьюера — **без shell**: недоступны ни
  `git diff/show`, ни запуск тестов. Diff не просматривался: дельта восстановлена по
  ссылкам отчёта круга 1 и § самопроверки task-файла, код читался на HEAD (65673545).
  Все репродьюсеры ниже — код + команда + результат, **выведенный из кода**; ни один
  не запускался. «Проверено» = «проверено чтением кода».

## Таблица новых находок

| # | Класс | Где | Суть |
|---|---|---|---|
| N-1 | **major** | `EditorTypingPerfProbeTest.kt:135, 157, 182-195, 243-265`; docs/11:587; task:357, 516 | измеряемый цикл пробы всегда печатает буквы: `commit` (`C-y`) выполняется только в разогреве. Варианты g/h «14 × C-y» меряют 14 букв после 14 `C-y`; числа записаны в гейт-базу как цена `C-y` |
| N-2 | minor | `EditorViewModel.kt:2657-2658` против `EditorBuffer.kt:91, 925-930` | правило финальной LF решает по представлению (`endsWithNewline`), а не по рендеру: для фантомной формы `["a",""]`+`[LF,null]` (рендер `"a\n"`) вставка в point-max текста без `\n` **сохраняет** LF — расходится с эталоном и с той же командой на завершённой форме (T-386) |
| N-3 | minor | task:241-243; `EditorScreen.kt:534, 1063, 2271`; `EditorViewModelPackedKeystrokeTest.kt:166-185` | «`mxInsertText` — production-вызовов нет» неверно: M-x `org-time-stamp` (S-043 FR-12). Форма переведена, но вне сценария AC-5 — у единственной формы класса на пути палитры нет стража счётчика |
| N-4 | minor | `EditorBuffer.kt:341` против `:334` | packed-путь `firstLinePrefixed` ищет первый символ префикса **с учётом регистра** (`indexOf(prefix[0])`), plain — без; для префикса с буквой в начале один документ отвечает по-разному в plain и packed. Класс m-1 («способ сравнения регистра») закрыт не целиком |

## Статус находок круга 1

| # | Статус | Доказательство (чтением) |
|---|---|---|
| M-1 | **закрыта** | `yank` (`:2534`), `yankPop` (`:2551`) → `replaceRange` (`:2572`) → `replaceTextRange` (`:2588` → `:2654-2665`) → `buffer.replaceRanges` + `applyMxEdit` (`:2600`); `applyReplacement` (`:1878`) и `mxInsertText` (`:1419`) — та же функция. `withEditableText` в production остался один вызов — `onTextChanged:785` (legacy). Сценарий AC-5 выполняет `C-y`, `M-y`, `C-y` по региону, query-replace (`EditorViewModelPackedKeystrokeTest.kt:166-185`) с порогом на команду. Остатки — новые minor N-2, N-3 (не названные в M-1 формы) |
| m-1 | **частично** | Названная форма закрыта: `content.startsWith(prefix, at, ignoreCase = true)` (`:358`), тот же предикат, что plain (`:334`); репродьюсер + форма `ſ` в свойстве (`EditorBufferPackedKeystrokeTest.kt:359-399`). Но класс «способ сравнения регистра» закрыт не целиком: регистр **первого** символа префикса packed-путь не сворачивает — N-4 |
| m-2 | **закрыта** | Пороги в обёртке `command()` — после каждого блока (`EditorViewModelPackedKeystrokeTest.kt:117-134`); `assertEquals(20, keys)` (`:163`: 12+3+2+2+1); ассерт окна (`:108`); `EffectiveTodoKeywordsTest.check` — бюджет `reads <= atMost` на каждую форму, `byWalk` считается до снимка счётчика (`:38-46`) |
| m-3 | **закрыта** | `if (lineCount == 0) return 0` (`EditWindowController.kt:37`); `documentLength()` в контроллере удалён (grep по файлу пуст); тест на double с LF и без (`EditWindowControllerTest.kt:201-210`) |
| m-4 | **открыта — решение владельца, записано явно** | Task `:449-456` («m-4 — открыт, решение владельца»: 94–101 (гейт) / 98 (один AVD) при ≤ 90; относительный критерий ×1,13 в гейте выполнен, ×1,34–1,42 на одном AVD — нет; остаток ≈ +19 мс не локализован), `:489-495` (вопрос владельца с вариантами a/b), строка статуса `:10-11`. AC-10 (`:195-198`) не переписан — молчаливого допуска нет. Не пересматривалось. Одно следствие N-1: формулировка варианта (a) «sync клавиши **и `C-y`** не зависят от размера файла» опирается на числа, которые `C-y` не измеряют |

## N-1 (major) — проба «`C-y` ×14» меряет печатание букв

**Где.** `EditorTypingPerfProbeTest.probe` (`:129-216`). Параметр `commit` (`:135`)
используется в функции ровно один раз — в разогреве (`:157`: `repeat(warm) { commit(it) }`).
Измеряемый цикл (`:182-185`) жёстко печатает:

```kotlin
for (index in 0 until typed) {
    if (saveAfter == index) saveWithEmacsKeys()
    type(('a' + index % 26))          // не commit(index)
}
```

Слушатель `FrameMetrics` ставится после разогрева (`:160-175`), журнал очищается после
него (`:178-179`), счётчики мусора снимаются после него (`:180-181`). То есть для g/h
(`:243-265`: `warm = 14`, `commit = { yankWithEmacsKeys() }`) в окно измерения попадают
**14 букв** `a…n` после 14 разогревочных `C-y`. KDoc самой пробы (`:122-128`) говорит
иное: «[typed] коммитов [commit] после разогрева (60 букв, и ещё [warm] тех же коммитов
впустую)»; метка варианта — «14 x C-y».

**Что неверно записано.** docs/11:587 (таблица гейт-баз): «`C-y` в редакторе … home-подобный
файл — 85 мс/команду, sync 7–9 мс (буфер 4–6), 13,6 МиБ мусора, самый длинный кадр
34 мс; мелкий файл — 90 мс, sync 1 мс»; task:357 (Замеры), task:516 (история), и на них
опирается вопрос m-4 (`:491-492`). Все это — цена **буквы** на документе, выросшем на
28 строк вставок. Instrumented-доказательство цены `C-y` (класс M-1, «Необходимые
тесты»: «варианты `C-y` — home-подобный и мелкий файл») отсутствует, пока записано
как измеренное. JVM-страж materialизации для `C-y` при этом настоящий (N-1 его не
касается).

**Формы класса «вариант пробы с нестандартным `commit`»:**

| Форма | Статус |
|---|---|
| g `g_yankOnHomeLike` (home-подобный) | проверено: меряет буквы |
| h `h_yankOnSmallFile` (мелкий) | проверено: меряет буквы |
| a…f (`commit` по умолчанию = `type(...)`, `warm = 0`) | проверено: не затронуты, разогрев и цикл прежние, числа сравнимы с гейт-базой |

**Репродьюсер** (instrumented, не запускался) — ожидание, которое проба обязана
выдать по собственному KDoc: 14 разогревочных + 14 измеряемых `C-y`:

```kotlin
// app/src/androidTest/java/com/example/andromacs/feature/editor/EditorTypingPerfProbeTest.kt
@Test
fun g_yankOnHomeLike() {
    setClipboard(yanked)
    probe(
        "U-yank  home-like 10.8k lines, 14 x C-y",
        homeLike(1_800),
        warm = 14,
        commit = { yankWithEmacsKeys() },
        expected = yanked.repeat(28),   // было repeat(14): подтверждает только разогрев
    )
}
```

```bash
. scripts/env.sh && scripts/avd.sh start && ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.editor.EditorTypingPerfProbeTest
```

Ожидаемый фактический результат: RED на `:195` (`assertTextContains`) — в поле
`yanked×14` + `abcdefghijklmn`, а не `yanked×28`. Ожидаемый после исправления
(`commit(index)` в цикле `:184`): GREEN, PROBE-строка `U-yank` — цена `C-y`.

**Исправление (классом).** В измеряемом цикле вызывать `commit(index)`; для a…f это
тот же `type(('a' + index % 26))`, числа не сдвинутся. Перепрогнать пробу на
эмуляторе, переписать docs/11:587, task:357 и task:516 по новым числам (или снять
строку `C-y` из гейт-базы до замера), перепроверить формулировку m-4 (a). Попутно:
KDoc класса (`:48-50`, «`T2` последним») и метка `f` («last in the warm process»)
устарели — после f идут g/h.

## N-2 (minor) — правило финальной LF решает по представлению, а не по рендеру

**Где.** `EditorViewModel.replaceTextRange:2657-2658`:
`from == to && to == buffer.editableLength && buffer.endsWithNewline && !replacement.endsWith('\n')`.
`EditorBuffer.endsWithNewline` (`:91`) — свойство представления (`endings.last() != null`),
а не рендера. T-386 (`:919-930`, тест `EditorBufferReplaceRangesTest:256-287`)
закрепляет форму `["a", ""]` + `[LF, null]`: рендер `"a\n"`, `endsWithNewline == false`;
line-API может её оставить. Для неё special-case не срабатывает, а `replaceRanges`
нормализует форму к завершённой и **сохраняет** финальную LF (правка её не покрывает).

**Что.** Тот же рендер `"a\n"` — разные байты после той же команды:

| форма буфера | `C-y` «x» в point-max | эталон `withEditableText("a\n" + "x")` |
|---|---|---|
| `["a"]`+`[LF]` (завершённая) | `"a\nx"` (`:2660` → замена LF на себя + текст) | `"a\nx"` |
| `["a",""]`+`[LF,null]` (фантом) | `"a\nx\n"` (LF сохранена) | `"a\nx"` |

Нарушает и заявленное в контракте «байт-в-байт» (task:244-248), и принцип T-386
«результат не зависит от того, как текст сюда попал». Достижимость: только через
line-API (`replaceLine/insertLine/deleteLine/replaceRange`) на документе без финальной
LF; конкретный production-сценарий не найден (движки вставляют непустые строки,
`RefileEngine.extract` отбрасывает хвостовые пустые) — форма латентная, вес как у m-1
круга 1.

**Формы класса «решение в `replaceTextRange` по представлению»:**

| Форма | Статус |
|---|---|
| фантом + вставка в point-max текста без `\n` (`C-y`, вставка палитры) | проверено: расходится |
| фантом + вставка в point-max текста с `\n` | проверено: эквивалентен |
| фантом + замена региона, конец == point-max | проверено: эквивалентен |
| фантом + no-op запись | проверено: тот же экземпляр у обоих |
| фантом + query-replace | проверено: неприменимо (пустой матч не предлагается, `from < to`) |
| завершённая форма — все места | проверено: эквивалентен, покрыт `EditorViewModelRangeWriteTest` |

**Репродьюсер** (не запускался):

```kotlin
// app/src/test/java/com/example/andromacs/feature/editor/EditorViewModelRangeWriteTest.kt
@Test
fun `a yank at point-max of a document with an empty unterminated last line gives the bytes of the whole-text write`() = runTest {
    val phantom = EditorBuffer.fromText("a").insertLine(1, "")   // T-386: рендер "a\n"
    val viewModel = EditorViewModel(
        relativePath = "todo.org",
        repository = object : EditorDocumentRepository {
            override suspend fun load(relativePath: String) = EditorLoadResult.Loaded(phantom)
        },
        saveRepository = FakeSaveRepository(),
        narrowingSession = NarrowingSession(),
        killRing = KillRing().apply { push("x") },
        ioDispatcher = UnconfinedTestDispatcher(testScheduler),
    )
    viewModel.load()
    advanceUntilIdle()
    val buffer = viewModel.buffer()
    assertEquals("a\n", buffer.editableText())

    requireNotNull(viewModel.yank(2))   // point-max

    assertArrayEquals(wholeTextWrite(buffer, 2, 2, "x").toBytes(), viewModel.buffer().toBytes())
}
```

```bash
. scripts/env.sh && ./gradlew :app:testDebugUnitTest --tests "com.example.andromacs.feature.editor.EditorViewModelRangeWriteTest"
```

Ожидаемый фактический результат: RED, `expected:<[97, 10, 120]> but was:<[97, 10, 120, 10]>`.

**Исправление.** Решать по рендеру: `buffer.endsWithNewline ||
(buffer.lineCount > 1 && buffer.lineLength(buffer.lineCount - 1) == 0)`. По трассировке
фантом тогда идёт через `RangeEdit(to - 1, to, "\n$text")` → T-386-нормализация →
`"a\nx"`, как эталон.

## N-3 (minor) — `mxInsertText` на production-пути; в контракте «вызовов нет»

Контракт (task:241-243): «`mxInsertText` (production-вызовов нет, закрыта как форма
класса)». Неверно: `EditorScreen.kt:534` (`onMxInsertText = viewModel::mxInsertText`)
→ `:1063` → `:2271` (`MxCommands.ORG_TIME_STAMP -> onMxInsertText(…)`, S-043 FR-12,
T-255). Ошибка круга 1 (grep по имени метода не видит вызов через лямбду) перешла в
контракт. Код верен: форма идёт через общий `replaceTextRange` и покрыта дифференциалом
(`EditorViewModelRangeWriteTest:236-252`, а также `:271-273` на смешанных окончаниях).

Последствие — в стражах: это единственная форма класса на пути пользователя, которой
нет в сценарии AC-5 (`EditorViewModelPackedKeystrokeTest.kt:166-185` — `C-y`, `M-y`,
регион, query-replace). Дифференциал её по счётчику не страхует: его эталон — та
самая запись всего текста. Мутант, проходящий всё (выведено из кода): в `mxInsertText`
перед `:1419` пересобрать индекс начал строк, как прежний `findLineStarts`:

```kotlin
val starts = IntArray(buffer.lineCount + 1).also { s ->
    var acc = 0
    for (i in 0 until buffer.lineCount) { s[i] = acc; acc += buffer[i].length + 1 }   // 10 800 материализаций
}
```

```bash
. scripts/env.sh && ./gradlew :app:testDebugUnitTest --tests "com.example.andromacs.feature.editor.*"
```

Ожидаемый по контракту («класс закрыт, стражи»): RED. Ожидаемый фактический: GREEN —
ни один тест не считает чтения строк для `mxInsertText` (все его тесты — на мелких
документах). Мутант «через `withEditableText`» в этой же точке ловится тестом
окончаний (`:271-273`) — по байтам, не по счётчику.

**Исправление.** В сценарий AC-5 добавить `command("M-x org-time-stamp") {
assertTrue(viewModel.mxInsertText(point, "<2026-12-14 Mon>")); point += 16 }`;
в контракте заменить «production-вызовов нет» на «M-x `org-time-stamp`».

## N-4 (minor) — `firstLinePrefixed`: регистр первого символа префикса

**Где.** Packed-путь ищет кандидата регистрозависимо — `content.indexOf(prefix[0], from)`
(`EditorBuffer.kt:341`), затем сверяет остаток без регистра (`:358`). Plain (`:334`) —
`line.trimStart().startsWith(prefix, ignoreCase = true)` целиком. Для префикса,
начинающегося с буквы, один документ отвечает по-разному в plain и packed — то же
расхождение представлений, что m-1, в форме, которую исправление круга 2 не закрыло.
Production-префиксы (`#+TODO:`, `#+SEQ_TODO:`, `#+TYP_TODO:`) начинаются с `#` — на
устройстве не проявляется; расхождение в публичном контракте метода («case-insensitive»).

**Формы класса «способ сравнения регистра»:**

| Форма | Статус |
|---|---|
| U+017F (`ſ`) в середине префикса | проверено: закрыта (`:358`, тесты `:386-399`) |
| регистр **первого** символа префикса (буква) | проверено: расходится, теста нет — N-4 |
| `ı`, K, Å в середине | проверено: тот же предикат `regionMatches(ignoreCase)`, что plain |
| ведущие пробелы/табы, кандидат не в начале строки, несколько кандидатов в строке, последняя строка без LF, пустой документ | проверено: эквивалентны |
| прочие | не проверено |

**Репродьюсер** (не запускался):

```kotlin
// core/editor/src/test/java/com/example/andromacs/core/editor/EditorBufferPackedKeystrokeTest.kt
@Test
fun `a letter-initial prefix is matched without case in a packed document too`() {
    val filler = (0 until 1_100).joinToString("") { "filler %04d\n".format(it) }
    val line = "TODO: ONE | TWO"
    fun first(buffer: EditorBuffer) = buffer.firstLinePrefixed("todo") { _, text -> text }
    assertEquals(line, first(EditorBuffer.fromText("* h\n$line\nbody\n")))
    assertEquals(line, first(EditorBuffer.fromText(filler + "* h\n$line\nbody\n")))
}
```

```bash
. scripts/env.sh && ./gradlew :core:editor:test --tests "com.example.andromacs.core.editor.EditorBufferPackedKeystrokeTest"
```

Ожидаемый фактический результат: первый ассерт зелёный, второй —
`expected:<TODO: ONE | TWO> but was:<null>`.

**Исправление.** Первый символ искать тем же правилом, что `regionMatches(ignoreCase)`
(верхний **или** нижний регистр равны), либо задокументировать ограничение и
`require` на «префикс начинается с символа без регистра».

## Запреты контракта

- **Публичный контракт `EditorBuffer` (`lines`/`get`)** — не тронут (`:37`, `:162`).
  Порог 1024 (`PackedLineList.of`, `:1400-1402`) прежний — буферы < 1024 строк в
  прежнем представлении.
- **Семантика `replaceRanges` (ADR-0025 §3)** — по расположению кода (`:913-1070`)
  не менялась; T-386-ветка и `trailingPhantom` на месте. Точно подтвердить без diff
  нельзя (см. «Что не проверено»).
- **T-390/T-391/T-388** — в прочитанной дельте кода folding/sparse/projection нет.
- **Холодные проходы** — не рефакторены; правки класса M-1 — четыре вызова одного
  `replaceTextRange`, `firstLinePrefixed` (одна строка), `WindowDocument` (ветка +
  удаление мёртвого метода).

## Что проверено (чтением кода)

- **Эквивалентность `replaceTextRange` записи всего текста** — трассировкой обоих
  путей для каждой формы; эталон — `withEditableText(editableText[0,from) + text + editableText[to))`
  (выражение из `wholeTextWrite`, `EditorViewModelRangeWriteTest:121-122`):

| Форма | Вывод |
|---|---|
| пустой документ (X пустой / с LF / без) | эквивалентен; покрыт тестом |
| последняя строка пустая, завершённая (`"a\n\n"`) | эквивалентен; покрыт |
| последняя строка пустая, незавершённая (фантом) | **расходится** — N-2 |
| без финальной LF, вставка текста с `\n` в point-max | эквивалентен: `trailingPhantom` (`:1063-1066`) снимает хвостовую пустую строку вместе с её `null`-окончанием, LF появляется — как у эталона; покрыт |
| с финальной LF, вставка без `\n` в point-max; текст ровно `"\n"`; регион до point-max | эквивалентен; покрыт |
| CRLF (в т.ч. последний разделитель) | эквивалентен; покрыт |
| BOM | `withState` несёт `hadBom`/стиль/`savedBytes` в обоих путях; покрыт |
| текст с `\r\n`; текст из одних `\n`; не-ASCII | эквивалентен (`lfText` = `normalizeNewlines`); покрыт |
| текст с одиночным `\r` | эквивалентен; в тесте не покрыт |
| документ с одиночным `\r` вне правки | расходится в рамках заявленного отличия (эталон разрывает строку по `\r`); не покрыт |
| сужение partial, EGV < point-max | кламп даёт те же `from/to`, что у эталона; в дифференциале не покрыт |
| сужение partial, EGV == point-max | сводится к форме point-max без сужения |
| `M-y` после `C-y` с регионом | эквивалентен; в тесте не покрыт (`M-y` проверен только после вставки без региона) |
| `M-y` после `C-y` в point-max (special-case) | эквивалентен; покрыт |
| матч query-replace, покрывающий финальную LF; матч на конце без LF; пустая замена | эквивалентен; покрыт (`:204-212`) |
| замена, равная матчу | no-op → тот же экземпляр, без undo-шага и счётчика; `EditorViewModelReplaceTest:300-310` |
| тот же экземпляр | условия совпадают: у новой записи `lf(text) == T[from,to)`, у эталона `T' == T`; обратный случай (новый экземпляр с теми же байтами) не построен |
| смешанные окончания вне правки | заявленное отличие; тест с контролем (`:254-279`) |

- **Полнота класса «запись всего текста».** По `app/src/main`: `withEditableText` —
  только `onTextChanged:785`; `onTextChanged`/`onWindowTextChanged` вызовов в
  production нет (только тесты JVM/androidTest и `CaptureViewModel` — другой VM);
  window-API (`replaceWindowEdit*`) — только эти legacy-входы; `windowText` —
  `replaceCorpus` и корпус поиска в сужении. `replaceCorpus` — на пути M-x
  query-replace (по шагу), тёплый. Утверждение про `mxInsertText` — неверно (N-3).
- **Страж AC-5.** Порог на команду, 20 клавиш, окно, `C-y`/`M-y`/регион/query-replace —
  всё на месте; ассерт «документ остался packed» в конце сценария (`:200`) не даёт
  счётчикам замолчать. Проход **по строкам** команда не пройдёт: любая выборка через
  `lines[i]` или `contentStart` видна (16 / 3 000 на команду; `C-y` на 5000-й строке
  по самопроверке задачи — 5003 строки и 10 010 lookup'ов, не запускалось). Невидимы
  для швов: проход **по символам** (`editableText()`,
  `text()`, `toBytes()`, regex, `indexOf`) — в сценарии его делают
  `startQueryReplace`/`confirmReplace` (корпус + regex ×2 на шаг, `replaceCorpus:1816`);
  итерация по `endings` (`PackedLineEndings.of`, `:1211`); поиск через `lineAt()`.
- **`EffectiveTodoKeywordsTest.check`.** ≤ 16 на форму — да. Граница 3 × 55 случайных
  раундов обоснована: 40 строк + не более 15 вставок = 55 строк-кандидатов, три
  префикса; полный обход читал бы ≥ 1 155 (филлер — 1 100 строк без `#`).
- **`EditorViewModelRangeWriteTest`.** Reference — запись целого текста в форме,
  описанной кругом 1; утверждения всегда-истинных не содержит (в тесте отличий есть
  контроль: эталон даёт другие байты, `:265-269`). Покрытие — только plain-документы
  (≤ 4 строк): packed-ветка пути покрыта косвенно дифференциалом AC-9.
- **Мутационный контроль (5 мутантов круга).** (1) возврат `withEditableText` →
  сценарий AC-5, `C-y` (`:166-168`): ~5 003 строки > 16 — RED; (2) снятие правила
  финальной LF → `RangeWriteTest`: `yank`, `yank over a region`, `a palette insertion`
  (документы с LF × текст без `\n` × point-max) — 3 теста, как заявлено; `yank-pop`
  не затронут (`from < to`); (3) снятие no-op → `EditorViewModelReplaceTest:300-310`
  (undo-шаг, счётчик, dirty) — RED; (4) `lowercaseChar` → репродьюсер m-1 и свойство
  с формой `ſ` — RED; (5) без ветки пустого документа → `EditWindowControllerTest:201-210`
  (`1` вместо `0` при `endsWithNewline = true`) — RED.
- **`WindowDocument.lineStartOffset` по умолчанию** (`EditWindowController.kt:36-41`):
  `line` в `[0, n)` — сумма длин; `line ≥ n` — длина LF-текста; `line < 0` — 0;
  `n == 0` — 0. Совпадает с ответами буфера (`EditorBuffer.kt:296-303`) во всех формах.
- **Проба.** Ассерты — только корректность (`:195`); разогрев и цикл a…f не изменены
  (`warm = 0`, `commit` по умолчанию совпадает с циклом). Чтение буфера обмена верно
  (`setClipboard` → `clipboard.getText()?.text`, `EditorScreen.kt:3037`; повторный
  `C-y` не дублирует голову, `EditorViewModel.kt:2528`). Но `expected = yanked.repeat(14)`
  подтверждает только разогрев — N-1.

## Что не проверено

- **Diff дельты** (`b0135f8c`, `65673545`): git в профиле нет. Какие именно строки
  менялись — восстановлено, а не увидено; дословный вид прежнего `replaceRange` не
  видел — эталон взят по описанию круга 1 и `wholeTextWrite`.
- Любой запуск: JVM (`check.sh`, 664/1420), instrumented (710/710, AC-10), все
  репродьюсеры N-1…N-4; числа самопроверки («2 строки, 48 lookup'ов на `C-y`», «5
  тестов MarkTest RED» и т.п.).
- Что прежние тесты зелёные без правки ожиданий — в частности `EditorViewModelNarrowingEndTest`
  (yank на EGV/point-max): по чтению кламп (`:2581-2587`) и span для сдвига EGV
  (`:2608`) передаются те же, что раньше.
- AC-12 (утверждение бюджета docs/11:27), AC-13 (телефон).

## Наблюдения без дефекта

- Заявленное отличие шире своей формулировки («к стилю документа»): (а) одиночный
  `\r` вне правки больше не превращается в перевод строки; (б) когда правка покрывает
  финальную LF и текст кончается `\n`, стиль последнего разделителя сохраняется
  (`endings.lastOrNull() ?: lineEndingStyle`, `:1054`), а эталон даёт стиль документа.
  Обе формы согласованы с ADR-0025 §3 (как набор текста), тестом не покрыты.
- `replaceCorpus` вне сужения — `editableText()` + regex дважды на `startQueryReplace`
  и на каждый `confirmReplace`; O(знаков), не материализация; в перечне тёплых
  назван только суженный случай (task:227-228, docs/11:627).
- `setMark:2455` и `killRingSave:2487` строят `editableText()` ради длины/региона
  (`editableLength`/`editableTextView` дешевле); MC `C-y`/`M-y`/`M-w` —
  `applyMcEdit:3377` сравнивает два `editableText()` на команду. O(знаков), кэш на
  экземпляр, вне дельты и вне перечня AC-5.
- Сценарий AC-5 не содержит правки равной длины: `isDirty` при совпадении размера
  идёт в `toBytes()` (известный остаток, task:504-505) — этот путь страж не проходит.
- В `EffectiveTodoKeywordsTest` бюджет `reads <= atMost` для plain-половины всегда
  истинен (шов считает только packed) — по построению, не дефект утверждения.
- `findCorpusOrigin` (`EditorScreen.kt:1942-1950`) и суженный `replaceCorpus` (`:1808`)
  суммируют строки до начала сужения; теперь есть `buffer.lineStartOffset(startLine)`
  за O(log n) — тёплый остаток по контракту, вне дельты.
