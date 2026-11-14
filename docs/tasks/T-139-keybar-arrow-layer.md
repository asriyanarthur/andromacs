# T-139: Двухслойная клавиатурная панель со стрелками (Termux-стиль)

- **ID:** T-139
- **Спека:** S-024 (FR-E9…FR-E12, ревизия 2026-11-14)
- **Статус:** done

## Суть

Панель над клавиатурой (T-137) сейчас содержит только `Esc`, `Ctrl`, `Alt`,
`Shift`, `Tab` — стрелок нет. Сделать панель двухслойной, как extra-keys в
Termux: слой 1 — текущие модификаторы, слой 2 — стрелки `← ↑ ↓ →` для
перемещения курсора. Кнопка переключения слоя — у левого края панели. Плюс
починить прокрутку редактора (`verticalScroll`), чтобы ↑/↓ были реально полезны
на длинных документах.

## Что сделать

### 1. `KeyBar.kt` — второй слой

Файл: `app/src/main/java/com/example/andromacs/feature/editor/KeyBar.kt`.

Текущая сигнатура (не ломать смысл слоя модификаторов):

```kotlin
enum class ModKey(val label: String, val logValue: String) {
    ESC("Esc", "esc"), CTRL("Ctrl", "ctrl"), ALT("Alt", "alt"),
    SHIFT("Shift", "shift"), TAB("Tab", "tab"),
}

@Composable
fun KeyBar(
    active: Set<ModKey>,
    onKey: (ModKey) -> Unit,
    modifier: Modifier = Modifier,
)
```

Добавить:

```kotlin
/** Which row of keys the bar shows (S-024 FR-E9, T-139). */
enum class KeyBarLayer { MODIFIERS, ARROWS }

/** Cursor-movement arrow keys of the second bar layer (FR-E10). */
enum class ArrowKey(val label: String, val logValue: String) {
    LEFT("←", "left"), UP("↑", "up"), DOWN("↓", "down"), RIGHT("→", "right"),
}
```

Новая сигнатура `KeyBar` (stateless — слой хранит вызывающий):

```kotlin
@Composable
fun KeyBar(
    active: Set<ModKey>,
    layer: KeyBarLayer,
    onKey: (ModKey) -> Unit,
    onArrow: (ArrowKey) -> Unit,
    onToggleLayer: () -> Unit,
    modifier: Modifier = Modifier,
)
```

Раскладка (высота ряда 44 dp не меняется, `surfaceVariant`, моноширинный шрифт):

- **Слой MODIFIERS:** `[⌨ toggle 48dp] [Esc] [Ctrl] [Alt] [Shift] …spacer… [Tab]`
  — кнопки как сейчас, toggle добавлен слева.
- **Слой ARROWS:** `[⌨ toggle 48dp] [←] [↑] [↓] [→] …spacer…`
  — порядок слева направо строго `← ↑ ↓ →` (↑ и ↓ соседние — так удобно
  жать вверх/вниз большим пальцем). Стрелки — `OutlinedButton` шириной 44 dp
  (переиспользовать `KeyBarButton`), не залипают, в `active` не участвуют.
- **Кнопка toggle** — крайняя левая на обоих слоях, `OutlinedButton` 48 dp:
  - на слое MODIFIERS показывает `←→` (куда переключит),
  - на слое ARROWS показывает `Ctrl` (обратно к модификаторам),
  - `contentDescription` = той же подписи (по прецеденту T-137),
  - testTag `keybar-layer-toggle`.
- testTags стрелок: `keybar-left`, `keybar-up`, `keybar-down`, `keybar-right`;
  контейнер — прежний `editor-keybar`.
- Глифы `←↑↓→` (U+2190…U+2193) входят в Roboto — новых шрифтов/иконок не нужно.

### 2. `EditorScreen.kt` — перемещение курсора и прокрутка

Файл: `app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt`.
Контекст: `EditorContent` (строка ~304), состояние `fieldValue: TextFieldValue`,
`layout: TextLayoutResult?`, вызов `KeyBar` под `if (imeVisible)` (~446).

- Состояние слоя: `var keyBarLayer by remember { mutableStateOf(KeyBarLayer.MODIFIERS) }`.
- Локальные функции рядом с `insertTab()`/`shiftTimestamp()`:

```kotlin
/** ←/→ (FR-E10): collapse the selection, else move the cursor by one char. */
fun moveCursorHorizontal(delta: Int) {
    val selection = fieldValue.selection
    val newOffset = if (!selection.collapsed) {
        if (delta < 0) selection.min else selection.max
    } else {
        (selection.start + delta).coerceIn(0, fieldValue.text.length)
    }
    fieldValue = fieldValue.copy(selection = TextRange(newOffset))
}

/** ↑/↓ (FR-E10): one visual line, keeping the horizontal position. */
fun moveCursorVertical(delta: Int) {
    val textLayout = layout ?: return
    val offset = fieldValue.selection.start.coerceIn(0, fieldValue.text.length)
    val line = textLayout.getLineForOffset(offset)
    val target = line + delta
    if (target < 0 || target >= textLayout.lineCount) return
    val box = textLayout.getBoundingBox(offset)
    val x = box.center.x
    val y = (textLayout.getLineTop(target) + textLayout.getLineBottom(target)) / 2f
    val newOffset = textLayout.getOffsetForPosition(Offset(x, y))
        .coerceIn(0, fieldValue.text.length)
    fieldValue = fieldValue.copy(selection = TextRange(newOffset))
}
```

  (`getBoundingBox` на конце строки может дать `Rect.Zero` — для no-op-случаев
  достаточно clamp; идеального «desired column» между сериями нажатий не
  требуем.) Только `selection` меняется — `onTextChanged` НЕ вызывать.
- В вызов `KeyBar` передать `layer`, `onToggleLayer` и `onArrow`:
  стрелка → соответствующий `moveCursor…` + событие журнала (п. 3);
  toggle → смена слоя + событие журнала. Обработчик `onKey` не менять.
- **Прокрутка (FR-E11):** у `BasicTextField` сейчас нет скролла — добавить
  `val scrollState = rememberScrollState()` и в цепочку модификаторов
  `Modifier.fillMaxWidth().weight(1f)` вставить `.verticalScroll(scrollState)`
  **перед** `.padding(16.dp)` (порядок: вес ограничивает высоту, padding
  остаётся внутри скроллируемого контента). Курсор к краю доскролливается
  штатным bring-into-view внутри `BasicTextField` при наличии scroll-контейнера.
  Жестовый `pointerInput` не трогать (он наблюдает в Initial pass без
  потребления — скроллу не мешает).

### 3. Журнал (FR-E12)

- `ui.editor.keybar.layer`, атрибут `layer` = `modifiers` | `arrows`
  (слой, который стал активен после переключения).
- `ui.editor.keybar.arrow`, атрибут `key` = `left|up|down|right`
  (`ArrowKey.logValue`), на каждое нажатие.
- `ui.editor.keybar.modifier` не менять.

### 4. Документация

- `CHANGELOG.md`: под `## [Unreleased]` → `### Added` добавить пункт
  «Двухслойная клавиатурная панель…(T-139, S-024 FR-E9…FR-E12)» по образцу
  пункта T-137; упомянуть стрелки, toggle, прокрутку редактора, события журнала.
- Этот task-файл: статус `done`, разделы «Что сделано», «Тесты»,
  «Отклонения / заметки», «Затронутые файлы», строка в «Истории изменений».

## Acceptance Criteria (проверяемые)

1. `KeyBar` принимает `layer`/`onArrow`/`onToggleLayer`; слой MODIFIERS
   визуально тот же + toggle слева; слой ARROWS — `[toggle][←][↑][↓][→]`.
2. `←`/`→` двигают курсор на символ, схлопывают выделение; `↑`/`↓` — на
   визуальную строку с сохранением x; на краях документа — no-op; текст и
   undo-стек не меняются (`onTextChanged` не вызывается).
3. Залипшие модификаторы не сбрасываются при переключении слоя.
4. `BasicTextField` редактора имеет `verticalScroll`.
5. События журнала `ui.editor.keybar.layer` / `ui.editor.keybar.arrow`.
6. `scripts/check.sh` — SUCCESS.

## Команды проверки

```bash
cd /Users/asriyanarthur/andromacs &&
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" ./scripts/check.sh
```

Instrumented-тесты и E2E/Maestro **не запускать**, эмулятор не стартовать.

## Не делать

- Не добавлять комбинации модификатор+стрелка, long-press-повтор, `Home`/`End`/`PgUp`/`PgDn`.
- Не менять поведение `Shift`+свайп (FR-E3) и DatePicker (T-136).
- Не трогать `core/`-модули, Rust, парсер.
- Не коммитить (git commit — не твоя задача).
- Не останавливать/не запускать демоны Gradle (это сделает деплой-шаг).

## Ключевые файлы

- `app/src/main/java/com/example/andromacs/feature/editor/KeyBar.kt`
- `app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt`
- `CHANGELOG.md`, этот файл

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/editor/KeyBar.kt` —
  `KeyBarLayer`/`ArrowKey`, новая сигнатура `KeyBar`, toggle 48 dp слева,
  слой стрелок `[←][↑][↓][→]` 44 dp, testTags `keybar-layer-toggle`,
  `keybar-left|up|down|right`.
- `app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt` —
  состояние `keyBarLayer`, `moveCursorHorizontal`/`moveCursorVertical`,
  `verticalScroll(scrollState)` у `BasicTextField`, новые аргументы `KeyBar`,
  события журнала `ui.editor.keybar.layer` / `ui.editor.keybar.arrow`.
- `CHANGELOG.md` — пункт под `[Unreleased] → Added`.

## Что сделано

1. `KeyBar.kt`: добавлены `enum class KeyBarLayer { MODIFIERS, ARROWS }` и
   `enum class ArrowKey(val label, val logValue)` (`LEFT("←","left")`,
   `UP("↑","up")`, `DOWN("↓","down")`, `RIGHT("→","right")`). `KeyBar` стал
   stateless: `active`, `layer`, `onKey`, `onArrow`, `onToggleLayer`,
   `modifier`. Toggle — крайняя левая кнопка обоих слоёв (48 dp,
   `OutlinedButton` через `KeyBarButton`): на слое модификаторов подпись `←→`,
   на слое стрелок — `Ctrl`; `contentDescription` = подписи, testTag
   `keybar-layer-toggle`. Слой модификаторов визуально прежний (toggle +
   `Esc`/`Ctrl`/`Alt`/`Shift` … spacer … `Tab`). Слой стрелок: toggle +
   `← ↑ ↓ →` (порядок `ArrowKey.entries`) 44 dp, не залипают, в `active` не
   участвуют; контейнер по-прежнему `editor-keybar`, высота 44 dp,
   `surfaceVariant`, моноширинный шрифт.
2. `EditorScreen.kt` (`EditorContent`): добавлено
   `var keyBarLayer by remember { mutableStateOf(KeyBarLayer.MODIFIERS) }` и
   `val scrollState = rememberScrollState()`. Локальные `moveCursorHorizontal`
   и `moveCursorVertical` реализованы ровно как в задаче (меняют только
   `fieldValue.selection`, `onTextChanged` не вызывается). `KeyBar` получает
   `layer`, `onToggleLayer` (переключение + `ui.editor.keybar.layer` с
   `layer=modifiers|arrows` после смены) и `onArrow` (соответствующий
   `moveCursor…` + `ui.editor.keybar.arrow` с `key=left|up|down|right`).
   Обработчик `onKey` не изменён; залипшие модификаторы при смене слоя
   сохраняются (состояние `activeModifiers` не трогается). В цепочку
   модификаторов `BasicTextField` добавлен `.verticalScroll(scrollState)`
   между `.weight(1f)` и `.padding(16.dp)`.

## Тесты

```
cd /Users/asriyanarthur/andromacs &&
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" ./scripts/check.sh
```

Результат: `Result: SUCCESS` (gradle tasks, `test`, `lint`, `assembleDebug`,
cargo build/test — все шаги [ OK ]). JUnit XML: app 546, core/io 243,
core/parser 218, core/editor 142, core/emacs 99, core/logging 26 — 0 failures,
0 errors, 0 skipped. Instrumented/E2E/Maestro не запускались, эмулятор не
стартовал (как и требовалось).

## Отклонения / заметки

- Отклонений от задачи нет; реализация повторяет сниппеты и раскладку из
  постановки.
- AC-2 (поведение стрелок) проверяется вручную/при E2E: новых unit-тестов на
  Compose-логику в рамках задачи не требовалось (в `app/src/test` нет
  Compose-тестов KeyBar/EditorContent). Логика `moveCursor…` прямолинейна и
  покрывается acceptance при ручной проверке.
- Слой стрелок использует `ArrowKey.entries`, поэтому порядок кнопок
  гарантированно `← ↑ ↓ →`.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-14 | Создано (ревизия S-024 FR-E по запросу пользователя: стрелки как в Termux, два слоя) |
| 2026-11-14 | Реализовано: двухслойная панель, стрелки курсора, `verticalScroll`, события журнала; `check.sh` SUCCESS |
