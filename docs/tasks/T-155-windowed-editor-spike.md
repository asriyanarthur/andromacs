# T-155: Спайк оконного редактора — выбор подхода для S-029 (без продуктивного кода)

- **ID:** T-155
- **Статус:** `done` (2026-11-14 — спайк завершён: матрица, байткод-факт,
  рекомендация, черновик ADR-0020 и декомпозиция T-156…T-161 ниже; ожидает
  ревью/переноса ADR primary)
- **Milestone:** M36
- **Связь со спецификацией:** [S-029](../specs/S-029-windowed-editor.md)
  (accepted) — FR-1
- **Обоснование выбора движка (ADR-0017 §4):** не применимо — редактор; Emacs
  не участвует.

## Контекст

Корень проблемы (T-150/T-151): весь документ в одном `BasicTextField(String)`
→ autofill-binder-краш (409 388 Б, 2/2, точечные фиксы не работают), ANR
раскладки ~1.4 с/символ, PSS ~90× файла. S-029 требует окно (видимый диапазон
± запас). Нужен обоснованный выбор подхода до реализации.

## Описание работы (только анализ и дизайн — продуктивный код НЕ писать)

1. **Кандидаты** (минимум эти четыре, можно добавить):
   a. **Окно в существующем `BasicTextField(String)`**: поле держит N строк
      вокруг вьюпорта, скролл-синхронизация (ленивый пересчёт окна при
      приближении курсора/скролла к границе), сохранение через
      `EditorWindow.replaceWindow` (прецедент S-017 — байты вне окна целы);
   b. **Собственная ленивая отрисовка**: `LazyColumn` по строкам + свой
      курсор/выделение/IME-взаимодействие (оценка стоимости честно);
   c. **Миграция на `TextFieldState`** (новый `BasicTextField(state)`) —
      проверить в артефактах Compose BOM 2026.01.01, даёт ли он ленивость или
      только state-handling (ожидание: ленивости нет — проверить);
   d. Внешняя библиотека-редактор (если есть жизнеспособная под лицензией
      Apache-2.0 — оценка; скорее всего отклонится).
2. **По каждому кандидату:** autofill-посылка (размер), раскладка на keystroke,
   память, курсор/выделение/IME (включая keybar S-024 и стрелки), undo/redo
   через границу окна, сужённый режим (S-017), `initialStartLine`-скролл
   (S-012 FR-9), byte-exact round-trip (BOM/CRLF), оценка трудоёмкости (задачи),
   риски. Метод: чтение кода/байткода артефактов Compose в gradle-кэше
   (javap/исходники), кода репо (`EditorScreen`, `EditorBuffer`, `EditorWindow`),
   документация/веб-поиск если доступны.
3. **Рекомендация** + черновик **ADR-0020** (контекст/решение/альтернативы/
   последствия) + **декомпозиция реализации** (задачи T-156… с файлами, AC,
   оценками) + план финального гейта (новый E2E-флоу «набор в large-400k.org»,
   замеры docs/11, порог guard'а T-154 после внедрения).

## Acceptance criteria

- AC-1: все ≥ 4 кандидата разобраны по единой матрице (таблица в файле задачи).
- AC-2: рекомендация однозначна, с обоснованием по каждому риску S-029 §8.
- AC-3: черновик ADR-0020 готов к переносу в docs/adr (primary переносит после
  ревью).
- AC-4: декомпозиция T-156… — задачи с файлами/AC/оценками (S/M/L).
- AC-5: продуктивный код НЕ изменён (git status чист кроме этого файла задачи).

## Definition of done

- AC-1…AC-5; отчёт в этом файле; коммит — primary.

## Необходимые тесты

- Нет (спайк); допустимы одноразовые прототип-скетчи ВНЕ репо, если нужны
  (в репо не коммитятся).

## Риски

- Спайк затянется → ограничение: анализ, не перфекционизм; решение «достаточно
  хорошее для ADR» принимается по матрице.

## Зависимости

- От: S-029, данные T-150/T-151; на: ADR-0020, T-156…, порог guard'а T-154.

## Оценка сложности

M

## Затронутые файлы

- `docs/tasks/T-155-windowed-editor-spike.md` (этот файл — отчёт)

## Запреты

- НЕ менять продуктивный код и тесты; НЕ запускать gradle-сборки репо (можно
  javap/unzip по артефактам в ~/.gradle/caches); НЕ коммитить; НЕ править
  STATE/BACKLOG/CHANGELOG/другие task-файлы; ADR-0020 в docs/adr НЕ создавать
  (черновик — в этом файле, переносит primary).

## Отчёт спайка (2026-11-14)

### 0. Метод и фактическая база

- **Артефакты (read-only, без сборок репо):**
  `~/.gradle/caches/modules-2/files-2.1/` +
  `androidx.compose.foundation/foundation-android/1.10.2/…/foundation.aar`,
  `androidx.compose.ui/ui-android/1.10.2/…/ui.aar`, `ui-text-android/1.10.2`;
  разбор `unzip` + `javap -p -c` (JDK 17).
- **Фактические версии Compose BOM 2026.01.01:** `compose-ui`,
  `compose-foundation`, `compose-ui-text` — **1.10.2**; `material3` — **1.4.0**.
- **Код репо:** `EditorScreen.kt`, `EditorViewModel.kt`, `EditorState.kt`,
  `EditorBuffer.kt`, `EditorWindow.kt`, `EditHistory.kt`,
  `LargeFileEditPolicy.kt` (T-154).
- **Состояние дерева:** на момент спайка HEAD `a718258` — параллельная T-154
  уже реализована и закоммичена (guard >150 КиБ). Это учтено в рекомендации;
  спайк продуктивный код не менял.
- Gradle-сборки репо **не запускались** (запрет задачи; параллельный
  code-executor T-154).

### 1. Ключевой факт: autofill посылает ВЕСЬ текст поля

Цепочка по байткоду Compose 1.10.2:

1. `AndroidAutofillManager.onSemanticsChanged` (класс
   `androidx.compose.ui.autofill.AndroidAutofillManager`) читает **старый и
   новый** `SemanticsProperties.InputText` (`AnnotatedString`), при изменении
   собирает `AutofillValue` через
   `AutofillApi26Helper.getAutofillTextValue(newText)` и вызывает
   `PlatformAutofillManager.notifyValueChanged(view, semanticsId, value)`.
2. Вызов происходит для любого узла, где `isAutofillable` = есть
   `SemanticsActions.OnAutofillText` **или** `OnFillData`
   (`AndroidAutofillManager_androidKt.isAutofillable`).
3. **Legacy-путь (его и использует приложение: `BasicTextField(TextFieldValue)`
   → `CoreTextField`)** — `CoreTextFieldSemanticsModifierNode.applySemantics`
   публикует:
   - `InputText = value.annotatedString` (**весь текст поля**),
   - `EditableText = transformedText.text`,
   - `ContentDataType.Text`,
   - `FillableData.createFromText(value.annotatedString)` (**весь текст ещё раз**),
   - `onFillData`.
4. **Новый путь** `TextFieldDecoratorModifierNode.applySemantics` публикует
   `InputText = untransformedText.toString()` и `FillableData` из output-текста —
   тоже весь текст поля.
5. `PlatformAutofillManagerImpl.notifyValueChanged` — одна строка:
   `platformAndroidManager.notifyValueChanged(view, id, value)`. Никакого
   ограничения размера/фильтра в Compose нет; лимит — binder на стороне
   платформы.

**Вывод:** посылка = **весь текст, который держит поле**, не выделение и не
гранула. Публичного opt-out в 1.10.2 нет (что и подтвердили раунды T-151).
Единственный рычаг — **уменьшить текст поля**, т.е. окно. `PopulateViewStructure`
несёт тот же текст в структуре autofill-сессии — окно ограничивает и его.

**`TextFieldState` (кандидат c):** overload `BasicTextField(state, …)`
существует, но `TextFieldState` хранит один `TextFieldCharSequence` /
`TextFieldBuffer` (PartialGapBuffer), а
`TextLayoutState.layoutWithNewMeasureInputs` строит **один `TextLayoutResult`
на весь текст**.
Ленивости/окон в `foundation` 1.10.2 нет (Lazy-классы относятся к спискам).
Это только state-handling (change list, внутренний `TextUndoManager`).

### 2. Матрица кандидатов

| Критерий | (a) Окно в существующем `BasicTextField` | (b) Своя ленивая отрисовка | (c) `TextFieldState` | (d) Внешняя библиотека |
|---|---|---|---|---|
| **Autofill-посылка** | Текст окна: 400 строк фикстуры ≈ **14.9 КиБ UTF-8** (≈30 КиБ в parcel UTF-16; максимум 400 подряд идущих строк ≈ **15.3 КиБ**) против опасных **409 388 Б**; при лимите окна ≈64 КиБ (≈128 КиБ parcel) краш невозможен, кроме одной патологически длинной строки | Зависит от дизайна: скрытое IME-поле можно держать по строке/абзацу → минимум; но autofill/semantics скрытого поля надо глушить или тоже ограничивать окном — своя реализация | **Без изменений:** `InputText` = весь текст поля → краш 1:1 | Зависит; AndroidView/EditText позволяет отключить autofill на уровне View (там точечный фикс сработает), но Compose-поле — нет; у чужих редакторов не гарантировано |
| **Раскладка / keystroke** | Раскладывается только окно (≈3.7–9% документа при 400–1000 строках) → десятки мс вместо ~1.4 с/символ; цена сдвига окна амортизируется | Только видимые визуальные строки; теоретически лучший результат, но нужна своя раскладка/перенос/каретка | Весь текст одним `TextLayoutResult` → ANR набора сохраняется | EditText/StaticLayout раскладывает весь текст → ANR сохраняется; невиртуализированные библиотеки не решают |
| **Память** | Буфер 3.2× файла (JVM) + копия окна (~15–40 КиБ); PSS в основном baseline UI | Минимум удерживаемого текста, но свои объекты строк/измерений | Как сейчас (полные копии строки/AnnotatedString) | Зависит; чужая модель + AAR/нативные части |
| **Курсор/выделение/IME + keybar S-024** | Compose IME, selection, ручки, magnifier, clipboard, a11y сохраняются; keybar/стрелки/T-136/Shift+swipe требуют перевода window-local ↔ absolute и расширения окна при выходе за границу | Всё своё: `InputConnection`, composing, selection handles, magnifier, context menu, a11y, hardware keys, keybar — максимальный риск и объём | Как сейчас (плюс публичный `ScrollState`), но миграция | Чужой UX/модель; keybar, date picker, dirty-guard интегрировать заново |
| **Undo/redo через границу окна** | Снапшоты буфера остаются документными; в снимок добавляем окно/курсор/якорь скролла — через границу работает | Своя история либо переиспользование `EditHistory`; viewport/selection восстанавливать вручную | Внутренний `TextUndoManager` конфликтует с документной `EditHistory`; всё равно нужна своя | История библиотеки + мост к `EditHistory` — риск |
| **Сужённый режим S-017** | Окно = подокно narrowing-window; правка через `replaceWindowEdit`; пересчёт границ при росте/сжатии | Своя интеграция | Ортогонально, не решает | Своя интеграция |
| **`initialStartLine`-скролл (S-012 FR-9)** | `Screen.Editor(path, initialStartLine)` + окно вокруг строки и стартовый скролл — S/M | Свой viewport — аналогично | Ортогонально | Своя интеграция |
| **Byte-exact round-trip (BOM/CRLF/нет final newline)** | Нужен additive-путь «preserve endings»: текущий `replaceWindow` нормализует концы **всех** строк окна (тест `mixed endings outside…` это фиксирует), а `windowText` сейчас делает `text()` всего файла; без правок mixed-endings внутри окна перепишутся | Через `replaceWindow` — те же требования | Не меняет | Зависит от библиотеки |
| **Трудоёмкость** | **M–L**: ядро M, UI L, VM M, guard/perf S, гейт M — 5–6 задач | **XL**: 6–10 задач, переписывание текстового стека | **S–M** (1–2 задачи), но цель не достигается | M–L + ADR/лицензия + интеграция; вероятно reject |
| **Риски** | IME-composing на сдвиге окна; непрерывность скролла; ошибки offset-маппинга; одна патологически длинная строка; O(строк) копия списка на правку | Регрессии IME/a11y/selection; долгий срок; дублирование Compose | Миграция без выигрыша, регрессии | Лицензия (Apache-2.0-совместимость), AndroidView-мост, поддержка, размер APK |

Дополнительно по (d): в Gradle-кэше внешних редакторов нет; по известным
проектам — Sora Editor (LGPL-2.1, AndroidView), Compose Rich Editor
(Apache-2.0, но `BasicTextField` с полным текстом), EditText-based редакторы
(StaticLayout на весь текст). Ни один не даёт оконной раскладки «из коробки»;
нужен отдельный ADR на зависимость. Оценка требует веб-проверки, если primary
захочет рассматривать вариант всерьёз — по текущим данным **reject**.

### 3. Как окно ложится на текущий код

- **`EditorBuffer`**: строки + исходные разделители, иммутабельность,
  `windowText`/`replaceWindowEdit` (S-017) — готовый инвариант «байты вне окна
  целы». Но `windowText` = `text().substring(...)` (O(документа), ~400 КиБ
  аллокаций на каждый сдвиг окна), а `replaceWindow` нормализует концы строк
  внутри окна. Для оконного редактора нужны: O(window)-чтение и additive
  `replaceWindow…PreservingEndings` (старый API не меняем — S-017-тесты
  остаются).
- **`EditorViewModel`**: `onTextChanged(text)` либо `withEditableText` (весь
  файл), либо `replaceWindowEdit(narrowing.window, text)`. Для окна нужен
  вход `onWindowTextChanged(window, text)`; `undoWindows`/`redoWindows` уже
  хранят окно на снимок — расширить до edit-window + курсор/якорь.
- **`EditorScreen`**: один `TextFieldValue` с полным/сужённым текстом,
  `verticalScroll` на поле, `onTextLayout`; T-136 тап, Shift+swipe, DatePicker
  и keybar работают в **локальных** offset'ах/selection. При окне все они
  становятся window-local: нужен слой перевода в absolute (строка, offset) и
  обратно; сдвиг окна не должен терять selection.
- **`initialStartLine`**: сейчас есть только у `Screen.Outline`; `Screen.Editor`
  строки не принимает. S-029 US «открытие по строке» требует расширения
  навигации (T-159).
- **Guard T-154**: диалог сейчас не даёт скомпоновать поле >150 КиБ. После
  окна он не нужен для оконных файлов; судьба порога — в ADR-0020/T-160.

### 4. Рекомендация (однозначно)

**Кандидат (a): окно в существующем `BasicTextField(TextFieldValue)` /
`CoreTextField`, включаемое только для документов > 150 КиБ.** Ниже порога —
текущий whole-file путь без изменений (S-029 FR-6).

Почему:

1. Это единственный вариант, который **напрямую** устраняет обе причины:
   autofill-посылка и раскладка пропорциональны тексту поля (доказано
   байткодом §1), а не документу.
2. Сохраняется весь нативный текстовый стек Compose (IME, selection, ручки,
   a11y, clipboard), т.е. keybar/T-136/date-picker требуют адаптации offset'ов,
   а не переписывания.
3. Прецедент оконной правки уже есть и покрыт побайтовыми тестами (S-017).
4. Минимальный риск для E2E: ниже порога путь буквально прежний.
5. `TextFieldState` не даёт ленивости (проверено), собственная отрисовка —
   XL и дублирование Compose, внешние библиотеки — лицензии/невиртуализированы.

Обязательные условия рекомендации (входят в декомпозицию): O(window)
`windowText`, additive «preserve endings»-правка, контроллер окна с
absolute↔local маппингом, отложенный сдвиг во время IME-composing, метрика
размера окна, новый E2E-флоу.

### 5. Черновик ADR-0020 (переносит primary)

```markdown
# ADR-0020: Оконный редактор — виртуализация текста поля (S-029)

- **Status:** proposed (draft T-155; перенос в docs/adr — primary)
- **Date:** 2026-11-14
- **Спека:** [S-029](../specs/S-029-windowed-editor.md) (accepted)
- **Связано:** ADR-0014 (производительность — цель №1), ADR-0009 (чистые
  JVM-модули), ADR-0017 §4 (Emacs не участвует — не применимо), S-017
  (`EditorWindow`/`replaceWindow`), S-024 (keybar), S-012 FR-9
  (`initialStartLine`)

## Context

Редактор держит весь документ в одном `BasicTextField`. Это даёт три
независимых дефекта (T-150/T-151, эмулятор arm64 API 35, `large-400k.org`
399 КиБ / 10 831 строка):

1. Compose autofill публикует в semantics **весь текст поля**
   (`SemanticsProperties.InputText`, `FillableData`) и на каждое изменение
   отправляет его в binder (`AndroidAutofillManager.onSemanticsChanged` →
   `PlatformAutofillManagerImpl.notifyValueChanged`). Посылка 409 388 Б →
   `TransactionTooLargeException` → SIG 9. Точечные фиксы (View
   `importantForAutofill`, `AutofillManager.disableAutofillServices`) Compose-
   путь не отключают.
2. Раскладка всех 10 831 строки синхронно на каждый keystroke ~1.4 с/символ
   → ANR (`Input dispatching timed out`).
3. PSS ~90× файла против бюджета «≤ 3× файла».

Compile-time проверка Compose 1.10.2 (BOM 2026.01.01): `TextFieldState` не
виртуализирует раскладку (единый `TextLayoutResult`), ленивого текстового поля
в `foundation` нет; `PlatformAutofillManagerImpl` лишь пересылает значение.
Прецедент оконной правки — `EditorWindow`/`replaceWindow` (S-017): байты вне
окна не меняются.

## Decision

1. **Поле держит окно документа**, а не весь файл. Окно — диапазон строк
   `[startLine, endExclusive)` ≈ видимая область + запас; целевой размер
   `max(4 × видимых строк, 400)` строк и жёсткий предел ≈64 КиБ текста окна
   (конкретные константы калибруются на гейте T-161).
2. **Оконный режим включается только для документов > 150 КиБ** (порог
   `LargeFileEditPolicy.EDITOR_SIZE_WARNING_BYTES`). Меньшие файлы идут
   прежним whole-file путём — регрессий нет (S-029 FR-6).
3. **Буфер — единственный источник истины.** Правка окна идёт через
   `EditorBuffer.replaceWindowEdit`-производный путь, который сохраняет
   побайтово всё вне окна **и исходные разделители строк неизменённых строк
   внутри окна** (additive API; старый `replaceWindow` не меняется). BOM,
   CRLF/LF, отсутствие финального newline сохраняются.
4. **Скролл и каретка управляют окном.** Окно сдвигается чанками при
   приближении видимой области/курсора к границе; пиксельный offset
   пересчитывается по `TextLayoutResult` строк, поэтому визуально скролл
   непрерывен. Во время активного IME-composing
   (`TextFieldValue.composition != null`) сдвиг откладывается до коммита.
5. **Undo/redo остаются документными** (`EditHistory`, лимиты 100/16 МиБ без
   изменений). В снапшот дополнительно входит окно/курсор/якорь скролла,
   чтобы undo через границу окна показывал восстановленное место.
6. **Сужённый режим:** `narrowing.window` — внешняя граница; edit-window ⊆
   narrowing-window. Правка принимается как `(window, text)`, а не как весь
   текст сужения; границы пересчитываются при росте/сжатии.
7. **`initialStartLine`:** `Screen.Editor` получает необязательную строку;
   стартовое окно центрируется на ней, скролл — к ней.
8. **Autofill:** остаётся отключённым на уровне платформы (T-151, defense in
   depth); размер посылки ограничен окном. Публичного opt-out в Compose
   1.10.2 нет — это и есть причина, почему окно обязательно.
9. **Guard T-154** сохраняется до зелёного гейта T-161. После него диалог
   снимается для оконных файлов; остаётся только для патологии «одна строка
   > 96 КиБ», где окно по строкам не может ограничить binder-посылку
   (предикат меняется с размера файла на максимальную длину строки).
10. **Никаких новых зависимостей**; `TextFieldState`-миграция не входит в
    S-029 (возможна отдельной задачей не связана с окном); Emacs не
    участвует.

## Alternatives considered

- **(b) Собственная ленивая отрисовка (`LazyColumn` по строкам + свой
  курсор/IME).** Отклонено: требует переписать IME `InputConnection`,
  selection handles/magnifier/clipboard, a11y, измерение переносов и keybar;
  XL-объём и высокий риск регрессий; выигрыша над окном для 400 КиБ нет.
- **(c) Миграция на `TextFieldState`/`BasicTextField(state)`.**
  Отклонено как решение: по байткоду 1.10.2 раскладка и semantics остаются на
  весь текст; ленивости нет. Может быть отдельным рефакторингом позже.
- **(d) Внешняя библиотека.** Отклонено: Apache-2.0-совместимых кандидатов с
  настоящей виртуализацией под Compose нет; известные — LGPL (Sora) или
  full-text (Compose Rich Editor, EditText-based). Плюс новый ADR на
  зависимость и интеграционный риск.
- **Точечные фиксы autofill (T-151).** Отклонены эмпирически: Compose-путь
  минует View-флаги, публичного opt-out нет.

## Consequences

- **Плюсы:** binder-посылка ≤ окна (на фикстуре ~15 КиБ при 400 строках);
  раскладка/keystroke пропорциональны окну, ANR набора устраняется; память
  редактора ограничена буфером + окном; нативный IME/selection/a11y
  сохраняются; файлы ≤150 КиБ не затронуты.
- **Минусы/цена:** новый контроллер окна и offset-маппинг (T-157/T-158);
  сложность скролла и IME-composing у границы; additive API сохранения
  концов строк; правки VM/навигации; guard-порог меняет смысл.
- **Остаточные риски:** одна строка > ~96 КиБ всё ещё может превысить binder —
  закрывается guard'ом; `EditorBuffer` копирует список строк O(документа) на
  правку (для 10k строк ~0.8 мс JVM — приемлемо, для 1M строк нет);
  PSS-бюджет S-029 AC-6 в буквальном виде («PSS ≤3× файла = 1.2 МиБ»)
  недостижим из-за baseline Android/Compose (~90 МиБ) — измерять
  editor-attributable delta/retained heap, формулировку AC уточнить в S-029.
```

### 6. Декомпозиция реализации (T-156…T-161)

Порядок: T-156 → T-157 → T-158 → T-159 → T-160 → T-161. T-156 и T-157 не
пересекаются по файлам и могут идти параллельно; T-158 зависит от обоих.

**T-156 (M) — Оконные примитивы `EditorBuffer`: O(window) чтение и правка с
сохранением концов строк.**
- Файлы: `core/editor/src/main/java/.../EditorBuffer.kt` (+KDoc
  `EditorWindow.kt`), `core/editor/src/test/.../EditorWindowTest.kt`, новый
  `WindowEditingTest.kt`, при необходимости `EditorBufferTest.kt`.
- Работа: `windowText` собирает строку только диапазона (без `text()`);
  новый `replaceWindowEditPreservingEndings` (имя уточнить) — парсит новый
  текст, сохраняет исходные разделители неизменённых строк (prefix/suffix на
  уровне строк), изменённым/новым строкам — `lineEndingStyle`; правила
  EOF/финального newline как у `replaceWindow`; empty-range — вставка по
  списку строк без `text()`. Старый `replaceWindow` не меняется.
- AC: (1) `windowText` эквивалентен старому на 11 фикстурах для всех/сэмпла
  окон; (2) mixed-endings: неизменённые строки внутри окна сохраняют точные
  байты, изменённые — стиль документа, вне окна — байт-в-байт; (3)
  BOM/CRLF/no-final-newline/insert/delete/empty-at-EOF покрыты тестами; (4)
  `:core:editor:test` и S-017-тесты зелёные, проба не меняется; (5) вставка в
  границу больше не строит `text()`.
- Не делать: UI/VM, изменение семантики `replaceWindow`, новые зависимости.

**T-157 (M) — Чистый контроллер окна (`:core:editor`, JVM).**
- Файлы: новый `EditWindowController.kt` + тест.
- Работа: политика окна (видимые строки, margin, chunk, byte-cap, минимум,
  центрирование по `startLine`, клампы у краёв); absolute↔local offset/строки
  по LF-тексту; `ensureVisible(lineRange)`, `onScroll(deltaLines)`,
  `onDocumentChanged(old, new)`; без Android-зависимостей.
- AC: сдвиги у границ/в конце файла, курсор за границей, рост/сжатие
  документа, one-line/empty, сужённый диапазон, детерминизм; ≥10 JVM-тестов.
- Зависит: T-156 (семантика offset'ов), но может стартовать параллельно.

**T-158 (L) — UI: `BasicTextField` в окне (`EditorContent`).**
- Файлы: `app/src/main/java/.../EditorScreen.kt`, новый
  `WindowedEditorField.kt` (если выделяется), `EditorScreenTest.kt`.
- Работа: для `serializedSize > 150 КиБ` — поле показывает
  `buffer.windowText(editWindow)`; контейнер со скроллом окна; сдвиг окна при
  подходе к границе, пересчёт пиксельного offset по `TextLayoutResult`;
  сохранить bring-into-view/FR-E11; откладывать сдвиг при активном
  composing; перевести T-136-тап, Shift+swipe, DatePicker и стрелки keybar в
  absolute-координаты; selection сохраняется при сдвиге.
- AC: набор ≥20 символов в начале/середине/конце без ANR; сдвиг окна не
  теряет курсор/выделение; тап/date-picker/keybar на границе окна; autofill-
  payload ≤ окна (метрика); файл ≤150 КиБ ведёт себя как раньше; UI-тесты
  зелёные.
- Не делать: менять контракты `EditorBuffer`/`EditHistory`; трогать
  save-pipeline.

**T-159 (M) — ViewModel/навигация: оконная правка, narrowing, undo,
`initialStartLine`.**
- Файлы: `EditorViewModel.kt`, `EditorScreen.kt` (route), `Screen.kt`,
  `AppRoot.kt`, `EditorViewModelTest.kt`, тесты навигации.
- Работа: `onWindowTextChanged(window, text)` через preserve-endings-API;
  dirty/history; поиск окна после правки; undo/redo хранит edit-window,
  курсор и якорь; окно внутри narrowing и пересчёт границ; `Screen.Editor`
  получает `initialStartLine`, стартовое окно центрируется.
- AC: байты вне окна целы; undo/redo через границу окна; сужённый режим +
  окно; `initialStartLine` в середине/конце файла; VM-/navigation-тесты.
- Зависит: T-156, T-157; интерфейс — с T-158.

**T-160 (S) — Guard, метрики, docs/11.**
- Файлы: `LargeFileEditPolicy.kt` + тест, `EditorRoute` (вызов политики),
  `AppLog`-событие, `docs/11-performance.md`.
- Работа: до гейта guard остаётся; добавить `perf.editor.window` (строки/байты
  окна, число сдвигов); после T-161 — предикат «max line > 96 КиБ» вместо
  размера файла (или удаление политики — решение primary).
- AC: метрика видна в диагностике; тесты границ; таблица docs/11 готова.
- Зависит: T-158/T-159; финальное переключение — после T-161.

**T-161 (M) — Финальный гейт S-029.**
- Файлы: `.maestro/90_editor_large_typing.yaml`, `.maestro/run.sh`
  (проверки crash/ANR/файла), `docs/11-performance.md`; при снятии guard —
  T-154/T-160.
- Работа: E2E «набор в large-400k.org» (см. §7), 15/15 + новый флоу,
  connected, полный `check.sh`, таблица «до/после», снятие guard.
- AC: S-029 AC-1…AC-7 (с учётом уточнения AC-6); байтовая проверка файла;
  журнал без FATAL/ANR; существующие флоу без правок.
- Зависит: T-156…T-160. Верификация — tester; APK — deployer.

### 7. План финального гейта

1. **JVM:** `:core:editor:test` — новые тесты окна/контроллера + расширенная
   `EditorLargeFileProbeTest` (добавить замер оконного пути: чтение окна,
   правка окна, размер окна/посылки); `:core:io`/`:core:parser`/`:core:editor`/
   `:core:emacs` — полный JVM-набор; затем `./scripts/check.sh`.
2. **Android:** `:app:testDebugUnitTest`, `connectedDebugAndroidTest`
   (EditorScreen-окно), `assembleDebug`, `lint`.
3. **E2E (новый флоу `90_editor_large_typing.yaml`):** runner кладёт копию
   `test-fixtures/org/large-400k.org` в `org-e2e/large-edit.org`; флоу:
   launch → «☰» → `large-edit.org` → «Редактировать» → (до снятия guard —
   «Всё равно редактировать») → тап по `editor-text` → `inputText` 20–24
   символа (в т.ч. в середине/конце окна) → «Сохранить» → back.
   Runner после флоу проверяет:
   - файл на устройстве отличается от исходного **только** вставленным
     маркером (diff/размер, байтовое сравнение хвоста);
   - `adb logcat -d -b crash` и `logcat` не содержат FATAL
     `TransactionTooLargeException`/`AndroidRuntime` для app;
   - `adb shell dumpsys activity lastanr` не упоминает app; процесс жив
     (`pidof com.example.andromacs`);
   - в `diagnostics.logcat` есть `perf.editor.*` (+`perf.editor.window`) и
     `ui.editor.save`;
   - PSS: `dumpsys meminfo` large-edit против baseline demo.org (delta, а не
     абсолют — см. AC-6).
4. **Порог guard'а T-154:** до гейта — без изменений. После зелёного:
   убрать диалог для оконных документов; сохранить предупреждение только при
   `maxLineBytes > 96 КиБ` (окно по строкам не ограничивает binder-посылку).
   Порог `150 КиБ` перестаёт быть «размером файла» и становится порогом
   включения оконного режима (T-160); обновить T-154/AC-5 и S-029.
5. **docs/11:** таблица «до/после» — открытие, первый/двадцатый keystroke,
   время сдвига окна, размер окна (строки/КиБ), размер autofill-посылки,
   PSS delta; отдельно пометить, что эмулятор — не эталон (ADR-0014).

### 8. Открытые риски и решения, требующие primary

1. **IME-composing на границе окна.** Смена текста поля при сдвиге может
   сбросить composing/autocorrect. Митигация: откладывать сдвиг при
   `composition != null`, чанк ≥ несколько экранов, тест на эмуляторе в T-158/
   T-161. Если сброс окажется систематическим — увеличить окно/маржу, не
   менять архитектуру.
2. **Непрерывность скролла.** Пиксельный offset пересчитывается по
   `TextLayoutResult`; ошибка в высотах строк даст рывок. Тест: скролл через
   границу вверх/вниз на 400 КиБ.
3. **Offset/selection-баги** (T-136, keybar, DatePicker) — основная зона
   регрессий; закрывать unit/UI-тестами на границе окна, не «на глаз».
4. **Byte-exact внутри окна** (mixed endings) — закрывается T-156; без него
   S-029 §8 «round-trip» формально нарушается на mixed-ending файлах.
5. **Одна строка > ~96 КиБ** — окно по строкам не спасает; остаётся guard
   (T-160). Для реальных org-файлов не встречается, но инвариант должен быть.
6. **PSS AC-6** в буквальной формулировке недостижим (baseline ~90 МиБ);
   предлагаю primary переформулировать в editor-attributable delta/retained
   heap до реализации T-158, иначе гейт будет ложно красным.
7. **`initialStartLine` для редактора** в S-029 §4 есть, а в `Screen.Editor`
   параметра нет — T-159 добавляет; если primary считает, что сценарий идёт
   только через outline-фокус, объём T-159 уменьшается.
8. **O(строк) копирование списка** в `EditorBuffer` на каждую правку остаётся
   (10k строк ≈80 КиБ ссылок, ~0.8 мс JVM); для 400 КиБ приемлемо, для
   мегафайлов — отдельная задача (не входит в S-029).
9. **Внешние библиотеки** проверены только по известным проектам (без
   веб-поиска); если primary захочет вариант (d) — нужен отдельный спайк и
   ADR на зависимость.

### 9. Выполнение AC

- **AC-1:** матрица §2 — 4 кандидата, 10 критериев. ✅
- **AC-2:** рекомендация §4 + риски S-029 §8 в §2/§8. ✅
- **AC-3:** черновик ADR-0020 §5 готов к переносу. ✅
- **AC-4:** декомпозиция T-156…T-161 §6 (файлы/AC/оценки/зависимости). ✅
- **AC-5:** продуктивный код не менялся; изменён только этот файл задачи;
  Gradle-сборки не запускались (запрет). ✅

### 10. Верификация спайка

```bash
# Артефакты (read-only, не сборка репо):
unzip -p ~/.gradle/caches/modules-2/files-2.1/androidx.compose.ui/ui-android/1.10.2/*/ui.aar classes.jar > /tmp/ui.jar
javap -p -c -classpath /tmp/ui.jar androidx.compose.ui.autofill.AndroidAutofillManager
javap -p -c -classpath /tmp/ui.jar androidx.compose.ui.autofill.PlatformAutofillManagerImpl
unzip -p ~/.gradle/caches/modules-2/files-2.1/androidx.compose.foundation/foundation-android/1.10.2/*/foundation.aar classes.jar > /tmp/foundation.jar
javap -p -c -classpath /tmp/foundation.jar androidx.compose.foundation.text.input.internal.CoreTextFieldSemanticsModifierNode
javap -p -c -classpath /tmp/foundation.jar androidx.compose.foundation.text.input.internal.TextFieldDecoratorModifierNode
javap -p -classpath /tmp/foundation.jar androidx.compose.foundation.text.input.TextFieldState
```

Тесты не запускались: спайк аналитический, продуктивного кода нет, сборки репо
запрещены задачей (параллельно работает T-154). Проверка AC-5 — `git status`
(изменён только этот файл).

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-14 | Создано (S-029 accepted, решение пользователя) |
| 2026-11-14 | Спайк завершён: байткод-факт autofill, матрица 4 кандидатов, рекомендация (a), черновик ADR-0020, декомпозиция T-156…T-161, план гейта |
