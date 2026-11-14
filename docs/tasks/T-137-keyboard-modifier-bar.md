# T-137: Клавиатурная панель модификаторов в редакторе

- **ID:** T-137
- **Спека:** S-024 (FR-E)
- **Статус:** done

## Суть

Над системной клавиатурой в редакторе — горизонтальная панель с кнопками `Esc`, `Ctrl`, `Alt`, `Shift`, `Tab`. Модификаторы залипающие. Shift+свайп вверх/вниз на области редактора меняет дату под курсором (Emacs-стиль: день/месяц/год/время).

## Что сделать

### 1. `KeyBar` — composable панели
Новый файл `app/.../feature/editor/KeyBar.kt`.

- Компактная горизонтальная панель (40–48 dp): кнопки `Esc`, `Ctrl`, `Alt`, `Shift`, `Tab`.
- Кнопки-модификаторы — залипающие: тап включает/выключает. Активный → filled/primary, неактивный → outlined/default.
- `Tab` — не залипает, вставляет `\t` при тапе.
- `Esc` — снимает все модификаторы.
- Состояние: `Set<ModKey>` (enum: Esc, Ctrl, Alt, Shift, Tab).

### 2. Интеграция в редактор
В `EditorScreen.kt`:
- `KeyBar` рендерится над клавиатурой (в `Scaffold` `bottomBar` или `imePadding()`).
- Панель видна только когда клавиатура открыта (редактирование).
- `Tab`-тап вставляет символ в текущую позицию курсора (через `onTextChanged`).
- `Shift`+свайп вверх/вниз на области редактора двигает дату.

### 3. Date-manipulation при Shift+свайп
Правила (Emacs-стиль, `S-<up>` / `S-<down>`):
- Если курсор внутри timestamp `<YYYY-MM-DD Day HH:MM>`:
  - Курсор на годе → +/- 1 год.
  - Курсор на месяце → +/- 1 месяц.
  - Курсор на числе → +/- 1 день.
  - Курсор на часе → +/- 1 час.
  - Курсор на минуте → +/- 1 минута.
- Иначе → ничего не происходит.
- Свайп вверх → +1 единица, свайп вниз → -1 единица.
- После изменения — замена текста (штатный `onTextChanged`), курсор остаётся на месте.

Логику можно вынести в `core/editor/.../PlanningDate.kt` (рядом с уже добавленным в T-136).

### 4. Журнал
- `ui.editor.keybar.modifier` с атрибутами `key` и `state` (on/off).

### 5. Строки (если нужны)
ContentDescription для accessibility: `Esc`, `Ctrl`, `Alt`, `Shift`, `Tab`.

## Дизайн панели
```
[Esc] [Ctrl] [Alt] [Shift]  [Tab]
 40dp  48dp   44dp   48dp     44dp
```
- Моноширинный шрифт.
- Активный модификатор: `FilledTonalButton` с primary-фоном.
- Неактивный: `OutlinedButton`.
- `Esc` — всегда `OutlinedButton` (не залипает).
- `Tab` — `FilledTonalButton` с secondary-фоном (не залипает).
- Между модификаторами и Tab — `Spacer(Modifier.weight(1f))`.

## Не делать
- Полный Emacs-подобный клавиатурный слой (`C-n`/`C-p` и т.д.).
- Ctrl/Alt поведение — только залипание, без жестов.
- Аппаратную клавиатуру — панель видна только при софт-клавиатуре.

## Ключевые файлы
- `app/.../feature/editor/KeyBar.kt` — новый
- `app/.../feature/editor/EditorScreen.kt` — интеграция
- `core/editor/.../PlanningDate.kt` — date-manipulation logic (существующий из T-136)

Запустить `scripts/check.sh` и unit-тесты. Instrumented/E2E не запускать.

## Что сделано

- **`KeyBar.kt` (новый).** `enum class ModKey` (`ESC`, `CTRL`, `ALT`, `SHIFT`,
  `TAB`, с `label`/`logValue`) и composable `KeyBar(active, onKey)`:
  ряд `[Esc] [Ctrl] [Alt] [Shift] …… [Tab]` высотой 44 dp на `surfaceVariant`.
  `Esc` всегда `OutlinedButton` (не залипает), `Ctrl/Alt/Shift` — `FilledTonalButton`
  с primary-фоном в активном состоянии, `Tab` — filled `secondaryContainer`.
  Моноширинный шрифт, ширины 40/48/44/48/44 dp, `contentDescription` = подпись,
  testTags `keybar-esc/ctrl/alt/shift/tab`, `editor-keybar`.
- **`PlanningDate.adjustTimestampAt(line, offset, delta)`.** Находит timestamp
  `<...>` под offset (не обязательно planning-строку), определяет единицу
  (год/месяц/день/час/минута) по позиции курсора, сдвигает её на `delta`,
  пересчитывает день недели; время-диапазон двигается целиком, repeater
  сохраняется. Возвращает `null` для дня недели, разделителей, repeater и вне
  timestamp. Переполнение часа/минуты переносит дату (LocalDateTime).
- **`EditorScreen.kt`.** `KeyBar` рендерится внизу `EditorContent` и виден только
  при открытой IME (`WindowInsets.ime`); `Column` получил `imePadding()`, чтобы
  панель и текст не уходили под клавиатуру. `Tab` вставляет `\t` в позицию
  курсора/заменяет выделение через `onTextChanged`; `Esc` снимает модификаторы и
  закрывает date picker. При активном `Shift` вертикальный свайп (>touchSlop,
  |dy|>|dx|) двигает timestamp под курсором (+1 вверх, −1 вниз).
- **Журнал.** `ui.editor.keybar.modifier` с `key` (esc/ctrl/alt/shift) и
  `state` (on/off). `Tab` не логируется (не модификатор).

## Тесты

- `:core:editor:test` — `PlanningDateTest` расширен 9 кейсами shift-логики:
  год/месяц/день (вперёд и назад), переполнение часа и минуты, диапазон времени,
  игнор дня недели/разделителей/repeater, вне timestamp, две метки на строке.
  Все зелёные (22 теста в классе).
- `scripts/check.sh` (ANDROID_HOME задан): `gradlew tasks`, `test`, `lint`,
  `assembleDebug`, cargo-тесты — `Result: SUCCESS`.
- Instrumented/E2E не запускались.

## Отклонения / заметки

- `KeyBar` не появляется при hardware-клавиатуре: условие — ненулевая высота
  `WindowInsets.ime`, аппаратная клавиатура IME не поднимает (FR-E6).
- `Ctrl`/`Alt` только залипают (задача прямо запрещает жесты для них).
- Для диапазона времени `HH:MM-HH:MM` час/минута двигают обе границы (длительность
  сохраняется).
- Новых модулей/зависимостей/ADR нет.

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/editor/KeyBar.kt` (новый)
- `app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt`
- `core/editor/src/main/java/com/example/andromacs/core/editor/PlanningDate.kt`
- `core/editor/src/test/java/com/example/andromacs/core/editor/PlanningDateTest.kt`
- `CHANGELOG.md`, этот файл

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-14 | Создано |
| 2026-11-14 | Выполнено: `KeyBar`, интеграция в редактор, shift-сдвиг timestamp, тесты, документация; статус `done` |