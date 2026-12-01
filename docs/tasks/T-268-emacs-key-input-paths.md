# T-268: Пути ввода Emacs-клавиш — KeyBar + hardware (S-047 FR-2/FR-3)

- **ID:** T-268
- **Статус:** `done` (2026-12-01)
- **Milestone / связь:** M62 / [S-047](../specs/S-047-emacs-cursor-keys.md) FR-1 (C-s/C-r/C-g)/FR-2/FR-3/FR-6
- **Движок:** нативно

## Цель

Оба пути ввода Emacs-комбинаций в редакторе: залипший `Ctrl`/`Alt` KeyBar +
однобуквенная вставка IME (перехват `onValueChange`) и аппаратные
Ctrl/Alt(Meta)+клавиша (`onPreviewKeyEvent`). Экранная команда `C-s`/`C-r`
ведёт в существующую панель поиска, `C-g` — отмена.

## Файлы

- новый `app/src/main/java/com/example/andromacs/feature/editor/EmacsKeys.kt`
  (чистый маппинг символ+модификаторы → команда; unit-тестируемый)
- `app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/editor/EditorScreenTest.kt`
- новый `.maestro/106_emacs_keys.yaml`
- unit: новый `app/src/test/java/com/example/andromacs/feature/editor/EmacsKeysTest.kt`
- запрещены: `EditorViewModel.kt` (контракт T-267 готов), `KeyBar.kt`
  (визуально не меняется), core-модули, существующие флоу Maestro.

## Контракт

### EmacsKeys.kt

```kotlin
/** 15 команд S-047 FR-1: 12 motion + 3 экранные. */
enum class EmacsKey(val logName: String, val motion: EmacsMotion.Command?) {
    FORWARD_CHAR("forward-char", EmacsMotion.Command.FORWARD_CHAR), …,
    ISEARCH_FORWARD("isearch-forward", null),
    ISEARCH_BACKWARD("isearch-backward", null),
    KEYBOARD_QUIT("keyboard-quit", null);
    companion object {
        /** Ctrl → C-<char>, Alt → M-<char>; регистр не важен; null = не забиндено. */
        fun forChar(char: Char, ctrl: Boolean, alt: Boolean): EmacsKey?
    }
}
```

Маппинг: ctrl: f/b/n/p/a/e/v/s/r/g; alt: f/b/v/`<`/`>`. Оба активны — ctrl
приоритетнее (потребляется только ctrl).

### EditorScreen / EditorContent

- Новый prop `onEmacsMotion: (EmacsMotion.Command, Int, Int, String) -> Boolean`
  (дефолт `{ _, _, _, _ -> false }`); `EditorRoute` wires `viewModel::movePoint`.
- `viewportLines()`: `scrollState.viewportSize / lineHeightPx` (если
  `lineHeightPx > 0`), иначе 40; page-команды получают его.
- **KeyBar-путь (FR-2):** в `onValueChange` ДО обычной обработки:
  `tryEmacsKeybarCombo(value): Boolean` —
  - условия: активен CTRL или ALT; `value.composition == null` и
    `fieldValue.composition == null`; выделение схлопнуто;
    `value.text.length == fieldValue.text.length + 1`; префикс/суффикс
    совпадают (`regionMatches`, без аллокаций); вставленный символ =
    `value.text[at]`.
  - команда найдена и исполнена (`runEmacsKey`) → `true`: текст НЕ
    submitting, `fieldValue` не перезаписывается вставкой (VM
    selectionRequest синхронизирует курсор), потреблённый модификатор
    удаляется из `activeModifiers`.
  - команда не найдена → модификаторы CTRL/ALT сбрасываются, `false`
    (символ вставляется обычным путём).
  - `runEmacsKey` вернул `false` (буфер не Loaded) → `false` (обычный ввод).
- **Hardware-путь (FR-3):** существующий `onPreviewKeyEvent` на Column:
  после replace-перехвата (приоритет, без изменений), `KeyDown` +
  `isCtrlPressed`/`isAltPressed`/`isMetaPressed` → `EmacsKey.forChar(
  event.utf16CodePoint.toChar(), ctrl, alt||meta)`; motion-команды — только
  при фокусе поля редактора (`editorFieldFocused`, новый
  `Modifier.onFocusChanged` на BasicTextField); экранные (C-s/C-r/C-g) —
  также при `findOpen || replaceSession != null`. Исполнено → `true`.
- **Диспетчер `runEmacsKey(key, source): Boolean`:**
  - motion → `onEmacsMotion(key.motion, absoluteCursorOffset(),
    viewportLines(), source)`;
  - ISEARCH_FORWARD: `findOpen && findMatches.isNotEmpty()` → `findNext()`;
    иначе `onReplaceStop(); onOpenFindPanel()` (паттерн M-x isearch);
  - ISEARCH_BACKWARD: аналогично `findPrev()`;
  - KEYBOARD_QUIT: `replaceSession != null` → `onProjectStop()` если
    `projectReplace != null` иначе `onReplaceStop()`; `findOpen` →
    `onCloseFindPanel()`; иначе `activeModifiers = emptySet();
    pendingDatePick = null`.
  - журнал `ui.editor.emacs_key` (command/source) для ЭКРАННЫХ команд
    (motion логирует VM, T-267).
- `findNext()`/`findPrev()` — извлечь тела существующих лямбд
  `EditorFindPanel.onNext/onPrevious` в локальные функции (поведение 1:1,
  включая журнал `ui.editor.find_next/prev`).
- Стрелки KeyBar, Shift-свайп, Alt+стрелки таблиц, Tab, Esc — без изменений
  (FR-2c). Тап модификатора не пересобирает текст (FR-2d, S-028 AC-2).

### Maestro 106_emacs_keys.yaml

Паттерн 102: drawer → demo.org → outline-edit-action → редактор whole-file →
тап по `editor-text` (фокус + IME + KeyBar) → тап `keybar-ctrl` → `inputText`
"f" → assert текст не изменился (полносовпадающий regex последней строки,
docs/testing-flaky п.17) → 3×(тап `keybar-ctrl` + `inputText` "n") →
скриншот → тап `keybar-esc`. Трассировка R-TRACE — комментарий «Состояние»
после каждого шага. Одноразовый точечный прогон автором:
`run.sh --device emulator-5554 --only 00,106` (docs/15 § «Режимы» п.4).

## AC

- AC-1: instrumented: sticky Ctrl + `performTextInput("f")` → вызван
  `onEmacsMotion(FORWARD_CHAR, …, "keybar")`, текст поля без «f», Ctrl
  погашен; multi-char ("abc") и composition не перехватываются;
  не-забинденный символ вставляется.
- AC-2: instrumented: `performKeyPress` Ctrl+F / Alt+F / Alt+Shift+, →
  команды с source="hardware"; replace-перехват приоритетнее (буква «y»
  при активной сессии — не Emacs-команда).
- AC-3: C-s/C-r открывают/листают панель (существующие лямбды ‹ › работают
  1:1); C-g гасит модификаторы / закрывает панель / останавливает обход.
- AC-4: unit `EmacsKeysTest`: маппинг всех 15 команд, регистр, не-забинденные.
- AC-5: Maestro 106 PASS (точечный прогон с 00); `:app:testDebugUnitTest`
  зелёный; KeyBar визуально не меняется.

## Проверки

- `./gradlew :app:testDebugUnitTest`
- `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.editor.EditorScreenTest`
- `.maestro/run.sh --device emulator-5554 --only 00,106`
- НЕ запускать: полный connected-сьют, полный Maestro, check.sh (T-270).

## Запреты

- Не менять `KeyBar.kt`, VM, core; не менять существующие флоу.
- Не перехватывать ввод поля запроса панели поиска и M-x-палитры (FR-2b).
- Не ломать replace-перехват (S-044 FR-R1).

## История

| Дата | Что |
|---|---|
| 2026-12-01 | Создано (S-047 accepted) |
| 2026-12-01 | Реализовано: `EmacsKeys.kt` (forChar/forHardwareKey/insertedChar), перехват onValueChange, onPreviewKeyEvent (физические Key — utf16CodePoint при Ctrl = 0, уточнение FR-3a в спеке), onFocusChanged, runEmacsKey/tryEmacsKeybarCombo/findNext/findPrev (лямбды ‹ › извлечены 1:1), C-g в обходе replace. Проверки: EmacsKeysTest 10/0 + :app:testDebugUnitTest зелёный; EditorScreenTest 51/0 + точечный ctrlS-тест 1/0 (эмулятор); Maestro 00,106 — 2/2 PASS (круг 2 флоу: одиночные assertNotVisible по буквам матчили клавиши IME → полносовпадающий regex строки 0). Круги: 1 (код), флоу 106 — 2 прогона; qwen4-max (primary) |
