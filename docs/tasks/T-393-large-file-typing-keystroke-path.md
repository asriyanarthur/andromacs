# T-393: Печатание в большом файле — диагностика на устройстве и путь клавиши без O(строк файла)

- **ID:** T-393
- **Статус:** `in-progress` — заведена по команде владельца 2026-12-13 («заведи
  задачу»; журнал — **с телефона**), старт дан тем же днем («начинай»; порядок —
  сначала T-393, потом T-388). Круг 1 закрыт журналом телефона. Круг 2 реализован
  (`1cc762fc`), полный connected 708/708; **ревью круга 2, круг 1 — FAIL 0/1/4**
  ([отчёт](../reviews/T-393-keystroke-path-review-round1.md)). Работа остановлена
  по команде владельца 2026-12-14 («как получишь ревью — остановись»); исправление
  находок — с его команды.
- **Milestone:** M87 (дефект dogfood T-387; регрессия введена итерацией 3 — packed-хранилище)
- **Связь со спецификацией:** [S-029](../specs/S-029-windowed-editor.md),
  [ADR-0020](../adr/0020-windowed-editor.md) («keystroke пропорционален окну»),
  [ADR-0027](../adr/0027-editor-only-visible-projection.md),
  [ADR-0014](../adr/0014-performance-as-a-product-goal.md) (эмулятор — «где»,
  устройство — «сколько»), [docs/11](../11-performance.md) (NFR-08, гейт-базы, долг).
- **Обоснование выбора движка:** `не применимо` — внутреннее представление буфера и
  путь клавиши; Org-семантику и движок не затрагивает (R-ENGINE).

## Контекст

Жалоба владельца 2026-12-13 на сборку T-387 из [реестра](../history/deployments.md):
на телефоне в `home.org` (10 831 строка, 402 КиБ, без строки `#+TODO:`) «очень
тормозит печатание».

**Что доказано (R-EVIDENCE).** Журнал телефона локализует поверхность: редактор,
окно 400 строк / 17 319 байт, пересчёт подсветки 13–43 мс. Механизм он не показывает:
IME-ввод не пишется в журнал, `perf.editor.highlight` — 1 запись на 20 пересчётов.
Механизм найден на эмуляторе на той же сборке — это «где», не «сколько» на телефоне.

**Замеры эмулятора** (headless `andromacs_test`, host GPU, время кадров
`FrameMetrics` за 14 коммитов `performTextInput`; числа и метод —
[docs/11](../11-performance.md), гейт-базы):

| Файл | Поле | Мс на клавишу | Мусор на клавишу |
|---|---|---|---|
| мелкий, 360 строк × ~40 Б | 15,7 тыс. знаков | **52** | 8,5 МиБ |
| как `home.org`: 10,8 тыс. строк × ~40 Б | 17,3 тыс. знаков | **216** | 24 МиБ, 1 GC/клавишу |
| контроль, одно окно 65 КиБ: 1 000 / 2 300 / 10 000 строк | 65,5 тыс. знаков | 117 / 213 / 622 | 11 / 17 / 38 МиБ |

Клавиша стоит O(строк файла) при одном и том же окне: ~50 мкс и ~2,7 КиБ на строку. Около трёх четвертей этого —
регрессия T-387; четверть — старая база (переразметка поля окна, она же у мелкого
файла; вне задачи, строка долга в docs/11).

**Механизм.** `PackedLineList` (`EditorBuffer.kt`, порог 1024 строки) держит строки
одной строкой: `lines[i]` аллоцирует подстроку и сканирует до 8 `indexOf('\n')`.
Без аллокаций переведены только `isDirty`, `maxLineBytes` и сериализация. Путь
клавиши по-прежнему идёт обычными циклами по всему документу — один проход на
эмуляторе ≈ 15 мс + 1 МиБ на 10,8 тыс. строк:

| Проход | Где | Было (plain-список) → стало |
|---|---|---|
| `replaceRanges` + проверка конструктора | `EditorBuffer.kt:692–843`, `:70` | 2 мс → 50 мс, 6 МиБ |
| `lineStarts()` — пересборка индекса | `EditorWindowDocument.kt:76–89`, `:30`, `:32` | 0,16 мс → 15 мс |
| `lineOfAbsoluteOffset` ×2 | `EditorViewModel.kt:2260` (из `onProjectionEdit` `:964`) | ~0 → до 15 мс |
| `findLineStarts` | `EditorScreen.kt:1925` | ~0 → ~15 мс (не мерился отдельно) |
| `effectiveTodoKeywords` | `EditorScreen.kt:1189` | 10 → 26 мс (Default) |

JVM, реальный `home.org` (`EditorLargeFileProbeTest`, было → стало): `replaceLine`
0,2 → 2,3 мс; `history.record ×100` 60 → 372 мс; 40 снапшотов undo 3,4 → 41 МиБ.
Старый шов T-156 (`textBuildCount`) следит только за `text()` и это пропустил.

**Текущие сниппеты.**

```kotlin
// EditorBuffer.kt:996, 981 — PackedLineList
override fun get(index: Int): String = content.substring(contentStart(index), contentEnd(index))
fun contentStart(index: Int): Int { var result = checkpoints[index / CHECKPOINT_STRIDE]
    repeat(index % CHECKPOINT_STRIDE) { result = content.indexOf('\n', result) + 1 }; return result }
// :70 — на каждый новый буфер
require(this.lines.none { line -> line.contains('\n') })
// :709, :782, :812 — replaceRanges
for (index in lines.indices) { starts[index] = acc; acc += lines[index].length + 1 }
while (cursor < sl) { newTexts += lines[cursor]; sources += cursor; cursor++ }
while (cursor < lines.size) { newTexts += lines[cursor]; sources += cursor; cursor++ }
```

```kotlin
// EditorWindowDocument.kt:83, :30/:32
offset += buffer.lines[line].length + 1
override fun lineCharLength(line: Int): Int = buffer.lines[line].length
override fun lineByteLength(line: Int): Int = utf8Length(buffer.lines[line])
// EditorViewModel.kt:2262 — «O(lines) — M-x команды редки, не клавиши»; с T-387 — 2× на клавишу
for (index in 0 until buffer.lineCount) { val length = buffer[index].length; … }
// EditorScreen.kt:1190, :1928
for (index in 0 until buffer.lineCount) { val set = OrgTodoKeywords.keywordSetFromLine(buffer[index]); … }
val findLineStarts = remember(buffer) { IntArray(buffer.lineCount + 1).also { starts -> … acc += buffer[index].length + 1 … } }
```

## Описание работы

Задача идёт **двумя кругами**: жалоба с физического устройства, а журнал
механизм не локализует — по R-EVIDENCE фикс не начинается раньше доказательства.

### Круг 1 — диагностика на телефоне (до фикса)

1. `perf.editor.keystroke` — Timing-запись в `StateVisibleProjectionAdapter.sync()`
   для каждого 5-го наблюдения, применившего правку источника
   (`ProjectionEffect.ApplySourceEdit`). `duration` — весь sync; атрибуты: `lines`
   (строк в буфере после правки), `window_lines` (строк в тексте поля), `edit_ms`
   (время внутри `host.applySourceEdit`/`applyFanOut`), `composing` (правка
   завершила композицию). Попадает в сводку «Производительность» диагностики.
2. `perf.editor.compose` — то же для каждого 5-го наблюдения с композицией и без
   правки источника: `duration`, `lines`, `window_lines`.
3. `perf.editor.frames` — Event-запись в момент записи п.1 с кадрами с предыдущей
   такой записи: `frames`, `frame_ms` (сумма `TOTAL_DURATION`), `frame_max_ms`.
   Источник — `Window.OnFrameMetricsAvailableListener` (minSdk 26), живёт, пока
   открыт маршрут редактора; `FIRST_DRAW_FRAME` не считается. Период выборки —
   именованная константа (прецедент `HIGHLIGHT_MEASURE_EVERY`).
4. Деплой → журнал телефона по чек-листу круга 1 → числа в § «Замеры» и docs/11.
5. Решение о фокусе круга 2 записывается здесь: (a) `edit_ms`/`duration` растут с
   `lines` или составляют заметную долю кадра → круг 2 как описан; (b) доминируют
   кадры при малом sync → поле окна, фокус круга 2 пересматривается с владельцем.

   **Решение 2026-12-13 по журналу телефона — (a), вариант подтверждён (R-EVIDENCE):**
   буфер занимает 82–94 % sync, sync — 174–753 мс на клавишу, кадры между sync
   почти не успевают выйти (3–5 кадров на 5 клавиш). Круг 2 идёт по контракту —
   путь клавиши без проходов по документу. Телефон в этой дорожке в 2–3 раза
   медленнее эмулятора (216 мс/клавишу целиком там против 174–753 мс одного sync).
   **Наблюдение для круга 2:** цена клавиши растёт внутри сессии — после save и
   ~20 правок в истории буфер стоит 434–585 мс против 145–292 до save. Гипотеза:
   GC при растущем live heap — каждая правка держит свою копию документа
   (packed-хранилище T-387), после save — ещё копия `savedBytes` на каждый снапшот.
   Проверить зондом на 60+ клавиш с save; если рост останется после фикса — вопрос
   владельца о структурном разделении снапшотов (сейчас вне задачи, «Запреты»).

### Круг 2 — путь клавиши без проходов по всему документу

Рекомендация (не предписание; вариант хранения — за исполнителем при выполнении
AC и memory-guard'ов, сомнение в представлении буфера — R-ARCH):

1. `EditorBuffer`: доступ к строкам без материализации (длины, символ, UTF-8 длина,
   append), индекс начал строк одним линейным проходом по `content` с кэшем на
   экземпляре; тестовый шов-счётчик материализаций `PackedLineList.get`
   (прецедент `textBuildCount`, T-156).
2. `replaceRanges` (и `replaceRange` через того же строителя): нетронутые строки
   копируются диапазонами `content`, материализуется только отредактированный
   блок; проверка инварианта для packed-содержимого — без построчного `get`.
3. `BufferWindowDocument` (пересборка `lineStarts`, `lineCharLength`,
   `lineByteLength`) и `lineOfAbsoluteOffset` (двоичный поиск) — через п.1.
4. `findLineStarts` — через индекс п.1.
5. `effectiveTodoKeywords`: инкрементально — пересчитывается, только если правка
   затронула строку известной директивы или затронутые строки содержат директиву;
   семантика T-232 (первая `#+TODO:`/`#+SEQ_TODO:`/`#+TYP_TODO:` выигрывает)
   сохраняется.
6. `EditorStatus.lineOfOffset` (`EditorStatus.kt:44`) — та же замена
   (undo/redo/M-x: O(строк курсора)).

## Acceptance criteria

Круг 1:

- AC-1: Записи `perf.editor.keystroke`, `perf.editor.compose`, `perf.editor.frames`
  существуют с атрибутами из § «Круг 1»; не более одной записи keystroke/frames на
  5 правок и одной compose на 5 наблюдений с композицией.
- AC-2: Поведение не меняется: существующие JVM и instrumented тесты адаптера и
  real IME (`StateVisibleProjectionAdapterTest`, `EditorStateProjectionImeTest`)
  зелёные без правок ожиданий.
- AC-3: Тесты записей: JVM (`StateVisibleProjectionAdapterTest` + `FakeHost`) —
  5 синков с правкой → 1 запись с `lines`/`edit_ms`; sync только с композицией →
  `perf.editor.compose`; instrumented — после 20 `performTextInput` в
  `AppLog.log.recentRecords()` ≥ 3 `perf.editor.keystroke` и ≥ 1 `perf.editor.frames`.
- AC-4: Деплой; журнал телефона по чек-листу круга 1 записан в § «Замеры» и
  docs/11; решение о фокусе круга 2 записано.

Круг 2:

- AC-5: Сценарный страж (JVM, `:app`, реальный VM + `BufferWindowDocument` +
  `EditWindowController`, буфер ≥ 1024 строк): после загрузки — 20 клавиш (буква,
  Backspace, Enter, замена выделения), undo, redo, yank, движение курсора со сдвигом
  окна — не более 16 материализованных строк на команду (сегодня ≥ 54 000 на клавишу
  без учёта подсветки).
- AC-6: Стражи экрана: `effectiveTodoKeywords` после правки равен полному пересчёту
  и читает ≤ 16 строк — формы: директива выше/ниже/в месте правки, добавлена,
  удалена, `#+SEQ_TODO`, пустая директива, буфер без директивы; индекс
  `findLineStarts`/`lineOfOffset` — 0 материализаций.
- AC-7: Мутационный контроль AC-5/AC-6: возврат старого цикла в `replaceRanges`,
  в `lineStarts`, в `lineOfAbsoluteOffset`, полный перескан `effectiveTodoKeywords`
  — каждый даёт RED.
- AC-8: Аллокации (`ThreadMXBean`): одна `replaceRanges` (1 символ) на документе
  460 КиБ знаков ≤ 3 МиБ и не растёт с числом строк при том же объёме (1 100 строк
  × 420 Б против 10 800 × 43 Б — отношение ≤ 1,25). Сегодня 6 МиБ, из них ~3 МиБ —
  построчные объекты.
- AC-9: Байт-в-байт: все тесты `:core:editor` и `:app` JVM зелёные; новый
  дифференциальный тест — одна последовательность правок (буква, Backspace, Enter,
  вставка региона, замена, undo) на документе 1000 строк (plain-список) и на нём же
  с 100 строками-заполнителями (packed): общая часть `toBytes()` равна; формы —
  CRLF, смешанные окончания, BOM, без финальной LF, правка на виртуальном конце.
- AC-10: Гейт-проба (эмулятор, постоянный instrumented `EditorTypingPerfProbeTest`,
  `FrameMetrics`): home-подобный файл 10,8 тыс. строк ≤ 90 мс/клавишу (сегодня 216;
  мелкий файл — 52); в одном окне 65 КиБ 2 300 против 10 000 строк — различие
  ≤ 25 % (сейчас ×2,9). Числа — в docs/11, ассерты пробы — только корректность.
- AC-11: Memory-guard'ы T-387 (`EditorStateProjectionMemoryTest`: normal 400 КиБ и
  ≥ 1 МиБ PASS, leak-mutation RED) зелёные без послабления порогов. Снятие красного
  400k по PSS на базовой сборке — [T-394](T-394-memory-guard-400k-pss-noise.md)
  ([testing-flaky.md](../testing-flaky.md) п.50), до гейта круга 2.
- AC-12: docs/11: бюджет «набор текста» (проект: клавиша не зависит от размера
  файла; на устройстве — NFR-08 ≤ 100 мс; утверждает владелец), обновлённые
  гейт-базы, строка долга закрыта или остаток записан явно.
- AC-13: Телефон: набор в `home.org` не отличим от мелкого файла — чек-лист круга 2,
  журнал с `perf.editor.keystroke` в § «Замеры».

## Запреты

- Не менять публичный контракт `EditorBuffer` (`lines: List<String>`, `get`) и
  представление буферов < 1024 строк; меняются только горячие проходы.
- Не включать T-390/T-391 и folding/sparse T-388.
- Не рефакторить холодные проходы (перечисление класса ниже) и не оптимизировать
  поле окна (переразметка 400 строк на клавишу — отдельная задача по команде).
- Не менять структурное разделение снапшотов undo (41 МиБ на 40 снапшотов
  `home.org` — память T-387-guard пропускает; вопрос владельца, вне задачи).
- Семантика `replaceRanges` ADR-0025 §3 (разделители нетронутых строк, BOM, смешанные
  окончания, финальная LF — побайтно) и инварианты T-335 (layout covers offset)
  не трогаются. Смена представления с контрактом ADR-0020/0025 — только через R-ARCH.

**Класс «материализующий проход по документу» — все формы.** Горячие (закрыть):
`EditorBuffer.init` (`:70`), `replaceRanges`, `replaceRange`, `lineStarts`/
`lineCharLength`/`lineByteLength`, `lineOfAbsoluteOffset`, `findLineStarts`,
`effectiveTodoKeywords`, `EditorStatus.lineOfOffset`. Тёплые — осознанный остаток,
записать в docs/11 одной строкой: `OccurEditState.kt:290–306` (commit в
occur-edit), `EditorViewModel.replaceCorpus` (`:1806`, query-replace в сужении),
`EditorScreen.kt:1911/1920` (поиск в сужении). Холодные — разрешены: таблицы
(`OrgTable.kt`, `EditorViewModel.kt:1123–1213`), M-x по заголовкам
(`EditorViewModel.kt:1285–1580`, `effectiveMxKeywords` `:2271`), `ClockEngine.kt:154`,
`MirrorClockRepository.kt:126`, `shownRanges`/`lineStartOffset(buffer, …)`
(`EditorScreen.kt:1354`, `:4073` — поле без владельца), `withEditableText`/
`sameEditableText`, `range()`. Добавлено в круге 2 при обходе класса: window-API
буфера (`windowText`, `replaceWindowEdit`, `replaceWindowEditPreservingEndings`,
`insertAtBoundary`) — его вызывают только legacy-входы VM `onTextChanged`/
`onWindowTextChanged` без production-вызовов и `replaceCorpus` в сужении; их
материализующие циклы не на пути клавиши и оставлены.

**Формы класса, найденные в круге 2 (закрыты тем же кругом):** пересборка
префикса всех строк в `EditWindowController` после каждой правки (закрыто:
`WindowDocument.lineStartOffset` с реализацией по умолчанию, буфер отвечает сам);
построчные lookup'ы в `serializedSize`/`maxLineBytes` (закрыто: один проход по
packed-тексту); `buffer.editableText()` на каждый буфер в `findCorpus`
(закрыто: корпус строится, когда запросу он нужен); посимвольное чтение всего
окна через view буфера в `EditedSource.subSequence` — проверка кандидата на
каждую клавишу (закрыто: диапазон копируется кусками); медленная проверка
суррогатов в `utf8Length` (закрыто: сравнения int). Стражи класса — два шва:
`EditorBuffer.materializedLineReads` и `EditorBuffer.packedLineLookups`.

## Необходимые тесты

- `:core:editor`: `EditorBufferPackedKeystrokeTest` (шов-счётчик, AC-8,
  дифференциальный AC-9, порог 1024 — 1000/1100 строк), обновлённые числа
  `EditorLargeFileProbeTest` (в docs/11).
- `:app` JVM: `EditorViewModelPackedKeystrokeTest` (AC-5),
  `EffectiveTodoKeywordsTest` (AC-6, функция становится `internal`),
  расширение `StateVisibleProjectionAdapterTest` (AC-3), `EditorProjectionHostTest`.
- Instrumented: `EditorTypingPerfProbeTest` (AC-10), записи в
  `EditorStateProjectionImeTest` (real IME — composition), memory-guard'ы (AC-11).
- Мутационный контроль — AC-7.

## Проверка

```bash
. scripts/env.sh
./gradlew :core:editor:test
./gradlew :app:testDebugUnitTest --tests "com.example.andromacs.feature.editor.*"
scripts/avd.sh start
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.editor.EditorTypingPerfProbeTest,com.example.andromacs.feature.editor.EditorStateProjectionMemoryTest,com.example.andromacs.feature.editor.EditorStateProjectionImeTest
scripts/check.sh            # гейт
scripts/connected-shard.sh  # полный connected — на гейте круга 2
scripts/avd.sh stop
```

Независимое ревью (R-REVIEW-IND) — на закрытии круга 2; отчёт в `docs/reviews/`.

## Dogfood-чек-лист

Круг 1 (телефон, диагностическая сборка; ввод не меняется):

1. Открыть `home.org`, курсор в начало, набрать без пауз ~80 знаков обычным
   способом → поведение прежнее, в «Диагностике» есть `perf.editor.keystroke`.
2. Прокрутить примерно к середине файла, повторить ~80 знаков → записи есть;
   отметить, отличается ли отклик от п.1.
3. То же ~80 знаков в мелком файле → записи есть (база телефона).
4. «Скопировать диагностику» и прислать (AC-4).

Круг 2 (телефон, сборка фикса):

1. `home.org`: набрать подряд строку из 40+ знаков → каждый знак появляется сразу,
   ввод не «накапливается хвостом» (AC-10/AC-13).
2. То же в середине файла → так же, без задержки (AC-5).
3. То же в мелком файле → разницы с `home.org` нет (AC-10).
4. Backspace, Enter, undo, redo, yank → без задержек (AC-5).
5. `C-x C-s` → в истории версий меняются только строки, которые правили;
   окончания строк и BOM файла как были (AC-9).
6. Прислать диагностику с `perf.editor.keystroke` (AC-13).

## Риски

- Packed- и plain-пути расходятся у порога 1024 строк → дифференциальный тест AC-9.
- Копия `content` на клавишу — ~2 МиБ мусора на 460 КиБ знаков (в 3 раза меньше
  сегодняшнего, не зависит от строк); при более крупном файле растёт с объёмом →
  AC-8, числа — в docs/11.
- Инкрементальный `effectiveTodoKeywords` теряет директиву → AC-6 перечисляет
  формы, свойство «равен полному пересчёту».
- Круг 1 не подтвердит механизм на телефоне (например, доминируют кадры при
  композиции) → не латать: фокус круга 2 пересматривается с владельцем (п.5 круга 1).
- Memory-guard'ы T-387 чувствительны к retained heap → AC-11 без послабления.

## Зависимости

- От: T-387 (источник), T-156 (шов `textBuildCount`), T-150 (замеры), ADR-0020.
- На: рекомендуется **до T-388** — folding/sparse строится на тех же проходах
  (`visibleRanges`, смена буфера) и не должен добавлять новых; порядок — за владельцем.

## Оценка сложности

M (1–2 дня): круг 1 — полдня с деплоем; круг 2 — день с гейтом и ревью.

## Затронутые файлы

- `core/editor/src/main/java/com/example/andromacs/core/editor/EditorBuffer.kt`
- `app/src/main/java/com/example/andromacs/feature/editor/`: `EditorWindowDocument.kt`,
  `EditorViewModel.kt`, `EditorScreen.kt`, `EditorStatus.kt`,
  `StateVisibleProjectionAdapter.kt`
- тесты — по § «Необходимые тесты»; `docs/11-performance.md`, этот файл.

## Замеры

| Дата | Устройство | Что | Результат |
|---|---|---|---|
| 2026-12-13 | эмулятор, сборка T-387 (до фикса) | клавиша, `FrameMetrics`, 14 коммитов | мелкий 360 строк — 52 мс, 8,5 МиБ; home-подобный 10,8 тыс. — 216 мс, 24 МиБ; окно 65 КиБ: 1 000 / 2 300 / 10 000 строк — 117 / 213 / 622 мс |
| 2026-12-13 | эмулятор, тот же зонд | один проход, 10,8 тыс. строк | `replaceRanges` 50 мс / 6 МиБ; `lineStarts` 15 мс; `lineOfAbsoluteOffset`×2 15 мс; `effectiveTodoKeywords` 26 мс; plain-список — 2 / 0,16 / ~0 / 10 мс |
| 2026-12-13 | телефон владельца | журнал до фикса | клавиша не измерена (записи нет): окно 400 строк / 17 319 Б, подсветка 13–43 мс, `editor.load` 223 мс |
| 2026-12-13 | **телефон владельца**, диагностическая сборка (круг 1), `home.org` 11 219 строк, окно 401 строка | `perf.editor.keystroke`, 9 записей (1 из 5), `composing=false` (аппаратная клавиатура) | sync **174–753 мс** (сред. 380), из них буфер `edit_ms` **145–585 мс** = 82–94 % sync (один раз 58 %: 319 мс пауза вне буфера). Между записями — 3–5 кадров на 5 клавиш (UI голодал, пока шёл sync); самый длинный «чистый» кадр 89 мс. Сессия 1 (до save): edit_ms 145–292; сессия 2 (после save, ~20 правок в истории): 434–585. Подсветка 42/14 мс; save 149–178 → индекс 116–161 → `file/changed` 854–877 мс |
| — | эмулятор / телефон | после фикса (AC-10/AC-13) | ожидается |

## Самопроверка круга 1 (по AC)

- AC-1: `SyncSampler` (период 5, счёт правок и композиций раздельный) —
  `SyncSamplerTest` 3/3; запись и атрибуты — `EditorKeystrokeDiagnosticsTest` 4/4.
- AC-2: JVM 1406/1406 (было 1396, +10 — только новые тесты, ожидания не правились);
  editor instrumented 15 классов 151/151; real-IME 3 класса 41/41 — на финальном коде.
- AC-3: адаптер — `StateVisibleProjectionAdapterTest` +3 (выборка 1 из 5, выборка
  без правки, отказ/эхо не считаются); `EventLogTest` +1 (`recordTiming`);
  instrumented `EditorKeystrokeDiagnosticsTest` 2/2 (keystroke+frames, композиция).
- AC-4: деплой — в [реестре](../history/deployments.md); журнал телефона ожидается.
- Не по плану: `EditorStateProjectionMemoryTest` 400k красный по paired median PSS —
  на базовой сборке без правок задачи 2/2 изолированно (A/B); heap и leak-guard зелёные.
  Записано в testing-flaky п.50, заведена T-394.

## Самопроверка круга 2 (по AC)

- AC-5: `EditorViewModelPackedKeystrokeTest` — 21 команда (буква ×10, Backspace,
  Enter, замена, 4 перехода курсора со сдвигом окна, undo ×2, redo, прокрутка):
  **26 строк** (порог 16/команду) и 18 222 lookup'а строк (порог 3 000/команду;
  было ≥ 54 000 строк на клавишу). До `replaceRanges` + история + окно = ~70 000
  lookup'ов на клавишу (в мутациях ниже — 125–706 тыс. на сценарий).
- AC-6: `EffectiveTodoKeywordsTest` 6/6 — свойство «равен полному обходу» на всех
  формах и на случайных правках (20 раундов × 15 правок), для plain и packed;
  файл 10,8 тыс. строк без директивы — 0 материализаций.
- AC-7: семь мутаций RED — (a) проход по всем строкам в `replaceRanges`; (b)
  `lineCharLength` через `lines[line]`; (c) старый `lineOfAbsoluteOffset`; (d)
  полный обход `effectiveTodoKeywords`; (e) `BufferWindowDocument` без
  `lineStartOffset` — 706 166 lookup'ов; (f) `serializedSize` с lookup'ом на
  строку — 21 600 lookup'ов; (g) `EditedSource` посимвольно — 97 938 lookup'ов
  на команду. Все откачены, зелёный контроль восстановлен.
- AC-8: `replaceRanges(1 символ)` на 460 КиБ знаков — ≤ 3 МиБ (тест), 10 800
  против 1 100 строк при том же объёме — ≤ ×1,25 (тест зелёный).
- AC-9: дифференциальный тест — 6 форм (LF, CRLF, смешанные, BOM, без финальной
  LF, BOM+смешанные+без LF) × 10 правок (буква, Backspace, удаление через строки,
  Enter, многострочная вставка, текст с CRLF, пакет из двух правок, виртуальный
  конец, удаление финальной LF, два перевода на EOF) — байты, текст, число строк,
  `serializedSize`, `text()`, `editableText()`, `maxLineBytes` равны у plain и
  packed; переход порога 1023→1024→523 строк. Все 661 прежний тест `:core:editor`
  и 1406 прежних тестов `:app` JVM зелёные без правок ожиданий.
- AC-10 (эмулятор, `EditorTypingPerfProbeTest`, 60 разогревочных, 14 коммитов):

  | Вариант | До (круг 1) | После | sync до → после |
  |---|---|---|---|
  | мелкий, 360 строк, тёплый процесс | 69 мс/клавишу | 74–87 | 2 → 1 мс |
  | home-подобный, 10,8 тыс. строк | **216–254** | **94–101** | 120 → 7–8 мс (буфер 34 → 4) |
  | 2 300 × 177 Б, окно 65 КиБ | 213 | 125–137 | 33 → 13 мс |
  | 10 000 × 177 Б, то же окно | **622** | 134–152 | 115 → 25 мс |
  | home-подобный, 60 коммитов, save на 25-м | — | 94–97 | 7–8 мс ровно, роста нет |

  «До» для мелкого файла — A/B на том же зонде на сборке круга 1. Одно окно:
  10 000 против 2 300 строк — ×2,9 → ×1,1. home-подобный против мелкого: ×1,13
  (порог ≤ ×1,25); абсолютная цель ≤ 90 мс не достигнута на 4–11 мс — сама база
  мелкого файла в этом зонде 74–87, а не 52 (другой harness: 60 разогревочных и
  записи диагностики). Мусор: 24,4 → 12,3 МиБ/клавишу, GC 14 → 7.
- AC-11: memory-guard 400k по-прежнему красный по paired median PSS **и на
  базовой сборке** (1 523 712 > 1 227 711 при heap-дельте 770 208) — T-394.
- AC-12: docs/11 — бюджет «набор текста» (проект, NFR-08), гейт-база и долг
  обновлены в круге 2.
- AC-13: телефон — ждёт деплоя (чек-лист круга 2).

## Точка возобновления

**Состояние (2026-12-14, 00:10):** код круга 2 — `1cc762fc`, дерево чистое, HEAD —
docs-коммит handoff'а. JVM зелёный (core editor 662, app 1414, `check.sh` SUCCESS),
полный connected 708/708 (`build/connected-shard/20261213-235022/`), real-IME 41/41
в гейт-конфигурации. Деплоя круга 2 **нет** — его держит ревью. Эмуляторы и демоны
остановлены.

**Следующий шаг — закрыть находки ревью круга 1** (отчёт —
[reviews/T-393-keystroke-path-review-round1.md](../reviews/T-393-keystroke-path-review-round1.md);
репродьюсеры в нём **не запускались** — профиль ревьюера без shell):

1. **M-1 (major):** `yank`, `yankPop` и `applyReplacement` пишут через
   `EditorViewModel.replaceRange` → `EditorBuffer.withEditableText` — O(строк)
   материализаций; в страже AC-5 yank отсутствует, а контракт ошибочно относит
   `withEditableText`/`sameEditableText` к холодным. Сначала прогнать репродьюсер из
   отчёта (RED: «one C-y materialized ~5001 lines»), затем писать эти правки одним
   `RangeEdit` через `replaceRanges` + `applyMxEdit` (как `onProjectionEdit`).
   **Осторожно:** меняется семантика на краях — `withEditableText` нормализует
   смешанные окончания и снимает финальную LF при вставке в point-max,
   `replaceRanges` сохраняет; перепроверить `EditorViewModelNarrowingEndTest`
   (yank на EGV и point-max) и `EditorViewModelProjectionEditTest`. Добавить yank и
   yank-pop в страж AC-5, убрать `withEditableText` из холодных в «Запретах».
2. **m-1:** в packed-пути `firstLinePrefixed` сравнивать регистр как plain
   (`content.startsWith(prefix, at, ignoreCase = true)`); тест из отчёта.
3. **m-2:** ассерты стража AC-5 — на команду (в обёртке `command()`), 20 клавиш,
   ассерт оконного режима; в `EffectiveTodoKeywordsTest.check` — ≤ 16 материализаций
   на каждую форму.
4. **m-3:** `if (lineCount == 0) return 0` в `WindowDocument.lineStartOffset` по
   умолчанию; удалить мёртвый `documentLength()`.
5. **m-4 — решение владельца:** AC-10 по букве (≤ 90 мс/клавишу на эмуляторе) не
   выполнен — 94–101; относительный критерий (≤ ×1,25 к мелкому файлу) выполнен.
   Перебазировать AC-10 или потребовать дальнейшей оптимизации.
6. После исправлений: affected JVM + instrumented, `check.sh`, полный connected
   (`scripts/connected-shard.sh`, ожидаемое 708), ревью круга 2 (R-REVIEW-IND,
   лимит 5 кругов — израсходован 1), деплой с чек-листом круга 2 (R-DEPLOY),
   журнал телефона (AC-13).

**Открытые вопросы владельца:** m-4 (AC-10); старт T-394 (memory-guard 400k
красный вне гейта — [testing-flaky](../testing-flaky.md) п.50); утверждение бюджета
«набор текста» в docs/11 (AC-12); рост цены клавиши внутри сессии на телефоне
(145–292 → 434–585 мс после save) — на эмуляторе не воспроизводится, смотреть по
журналу после фикса.

**Осознанные остатки:** `text()` для смешанных окончаний — lookup на строку (только
`toBytes()`: save и same-size `isDirty`); тёплые формы (occur-edit commit, корпус
query-replace в сужении, поиск в сужении); швы `materializedLineReads`/
`packedLineLookups` публичные и process-wide (прецедент `textBuildCount` —
`internal`); тело `lazy { … }` в `EditorScreen.kt` (~1930) не сдвинуто на уровень
вложенности.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-13 | Создано по команде владельца («заведи задачу»); лог — с телефона |
| 2026-12-13 | Старт владельца («начинай», порядок: сначала T-393). Круг 1 реализован — `da8f6ad7`: записи `perf.editor.keystroke`/`compose`/`frames`, `EventLog.recordTiming`, шов `syncSampler` адаптера, `FrameMetrics`-слушатель окна. Проверки: `check.sh` SUCCESS, JVM 1406 (+10), editor instrumented 151/151, real-IME 41/41. Находка: memory-guard 400k красный по paired PSS и на baseline (A/B) → testing-flaky п.50, T-394. Круги: 1; модель основной сессии |
| 2026-12-13 | AC-4: журнал телефона (сборка круга 1) — sync 174–753 мс, буфер 82–94 %; решение о фокусе круга 2 — (a), подтверждено. Начат круг 2 |
| 2026-12-13 | Круг 2, реализация. `EditorBuffer`: доступ без материализации (`lineLength`, `lineByteLength`, `editableLength`, `lineStartOffset` — бинарный поиск по чекпойнтам, `lineOfOffset`, `firstLinePrefixed`), шов-счётчик `materializedLineReads`, `LinePlan` — нетронутые строки переносятся диапазонами (срез packed-содержимого), адрес правки — по требованию вместо прохода `starts`, проверка конструктора packed-списка без построчного `get`, `sources`/`newEndings` — точные примитивные массивы. `BufferWindowDocument` — делегирует буферу (без кэша). `lineOfAbsoluteOffset` и `EditorStatus.lineOfOffset` — бинарный поиск буфера. `findLineStarts` удалён (массив на каждый буфер), мёртвый `findLineOfOffset` — тоже. `effectiveTodoKeywords` — свой файл, `firstLinePrefixed` по трём префиксам директив. Стражи: core `EditorBufferPackedKeystrokeTest` 9, app `EffectiveTodoKeywordsTest` 6 + `EditorViewModelPackedKeystrokeTest` 1 (21 команда — 26 строк; порог 16/команду). JVM: core editor 661, app 1413, `check.sh` SUCCESS |
| 2026-12-13 | Мутационный контроль AC-7 — каждая мутация RED: (a) проход по всем строкам в `replaceRanges` — core 3/9 RED, VM-сценарий «21 команда материализовала 140 427 строк»; (b) `BufferWindowDocument.lineCharLength` через `lines[line]` — VM «172 830 строк»; (c) старый проход `lineOfAbsoluteOffset` — VM «125 055 строк»; (d) полный обход `effectiveTodoKeywords` — 1/6 RED. Все мутации откачены, зелёный контроль восстановлен |
| 2026-12-14 | Гейт круга 2: `check.sh` SUCCESS, полный connected 708/708 (0 фаз с падениями, memory-guard в гейте PASS), real-IME 41/41 в два шарда; `EXPECTED_TOTAL` скрипта — 708 (`ecf291cb`). **Ревью круга 2, круг 1 — FAIL 0/1/4** ([отчёт](../reviews/T-393-keystroke-path-review-round1.md)): M-1 — yank/yank-pop/query-replace пишут через `withEditableText`, страж AC-5 их не выполняет; m-1 — регистр в packed-пути `firstLinePrefixed`; m-2 — пороги стражей кумулятивные, 13 клавиш вместо 20, нет ассерта окна; m-3 — `lineStartOffset` по умолчанию для пустого double, мёртвый `documentLength()`; m-4 — AC-10 по букве не выполнен. Ревьюер — субагент `reviewer`, без shell: тесты и репродьюсеры не запускал. По команде владельца работа остановлена до исправления находок. Круги ревью: 1; причина дополнительного круга: `дефект` (пропущенная форма класса — запись всего текста через `withEditableText`) и `контракт` (та же форма перечислена как холодная) |
| 2026-12-13 | Круг 2 дополнен формами класса, найденными швами и зондом: `EditWindowController` пересобирал префикс всех строк после каждой правки (→ `WindowDocument.lineStartOffset`); `serializedSize`/`maxLineBytes` — lookup на строку (→ один проход); `findCorpus` — `editableText()` на каждый буфер (→ lazy); `EditedSource.subSequence` читал всё окно посимвольно через view буфера — 650 мс sync на окне 65 КиБ (→ кусками). Мутации (e)(f)(g) RED. Коммит `1cc762fc` |
