# T-140: Стрелки всегда видны — кластер в два ряда (перевёрнутая T)

- **ID:** T-140
- **Спека:** S-024 (FR-E9/E12, 2-я редакция 2026-11-14)
- **Статус:** done

## Суть

Пользователю неудобно переключать слои панели (T-139): стрелки `← ↑ ↓ →`
должны быть видны **всегда**, расположенные **в два ряда** — классический
кластер «перевёрнутая T»: `↑` по центру сверху, под ним `←`, `↓`, `→`.
Слои и кнопка toggle удаляются. Панель остаётся в одну «полосу» (~64 dp):
слева модификаторы, справа кластер стрелок; всё должно помещаться в ширину
360 dp без обрезки.

## Что сделать

### 1. `KeyBar.kt` — удалить слои, добавить кластер стрелок

Файл: `app/src/main/java/com/example/andromacs/feature/editor/KeyBar.kt`.

Текущее состояние (после T-139): есть `enum class KeyBarLayer`,
`enum class ArrowKey`, `KeyBar(active, layer, onKey, onArrow, onToggleLayer, modifier)`,
крайняя левая кнопка toggle (`keybar-layer-toggle`), ряд высотой 44 dp,
`KeyBarButton` с фиксированной высотой 34 dp.

Изменения:

- **Удалить** `enum class KeyBarLayer`, параметры `layer`/`onToggleLayer`,
  кнопку toggle и весь `when (layer)` — слои отменены (FR-E9, 2-я редакция).
- **Удалить** `Spacer(Modifier.weight(1f))` между Shift и Tab в том виде, как
  сейчас; новая сигнатура:

```kotlin
@Composable
fun KeyBar(
    active: Set<ModKey>,
    onKey: (ModKey) -> Unit,
    onArrow: (ArrowKey) -> Unit,
    modifier: Modifier = Modifier,
)
```

- **Раскладка ряда** (высота контейнера 44 dp → **64 dp**, фон `surfaceVariant`,
  `Arrangement.spacedBy(4.dp)`, `verticalAlignment = CenterVertically`,
  горизонтальный padding 8 dp, testTag контейнера `editor-keybar` — сохранить):

```
[Esc 36] [Ctrl 44] [Alt 38] [Shift 44]  …Spacer(weight(1f))…  [Tab 38] [кластер стрелок]
```

  Все кнопки модификаторов — высота 34 dp (как сейчас), `KeyBarButton`
  расширяется параметром `height: Dp = 34.dp`.
- **Кластер стрелок** — приватный composable `ArrowCluster` (или инлайн):

```
Column(horizontalAlignment = Alignment.CenterHorizontally,
       verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Row { [↑] }                       // верхний ряд — одна кнопка по центру
    Row(spacedBy(2.dp)) { [←] [↓] [→] } // нижний ряд
}
```

  Кнопки стрелок: ширина 34 dp, высота 28 dp, `OutlinedButton` (filled = false),
  моноширинный шрифт как у остальных, `contentDescription` = подпись
  (`ArrowKey.label`), testTags **сохранить**: `keybar-left`, `keybar-up`,
  `keybar-down`, `keybar-right`. `↑` должна оказаться строго над `↓` —
  это даёт `CenterHorizontally` у Column.
- Итоговая ширина контента: 36+44+38+44+38 = 200 dp (кнопки) + 5×4 dp
  (spacedBy, включая отступ до кластера) + 3×34+2×2 = 106 dp (кластер)
  ≈ 326 dp + padding 16 dp = **342 dp ≤ 360 dp** — помещается в узкий экран.
  Ширина `Spacer(weight)` на узком экране схлопнется в 0 — это норма;
  уменьшать кнопки сильнее не нужно.
- KDoc `KeyBar` обновить: панель в одну полосу, стрелки всегда видны
  (FR-E9, 2-я редакция), sticky-модификаторы и `Tab`/`Esc` без изменений.

### 2. `EditorScreen.kt` — убрать состояние слоя

Файл: `app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt`
(`EditorContent`, ~строка 326 и вызов `KeyBar` ~строка 480).

- Удалить `var keyBarLayer by remember { mutableStateOf(KeyBarLayer.MODIFIERS) }`.
- В вызове `KeyBar` убрать аргументы `layer` и `onToggleLayer` вместе с
  событием журнала `ui.editor.keybar.layer` (отменено, FR-E12 2-я редакция).
- `onArrow` с событием `ui.editor.keybar.arrow` (`key` = `ArrowKey.logValue`),
  `moveCursorHorizontal`/`moveCursorVertical` (T-139) — **не менять**.
- Обработчик `onKey` (Esc/Tab/sticky-логика + `ui.editor.keybar.modifier`) —
  **не менять**. `verticalScroll` из T-139 — не трогать.

### 3. Документация

- `CHANGELOG.md`: в `## [Unreleased]` → `### Added` добавить пункт
  «Стрелки на клавиатурной панели видны всегда (T-140, S-024 FR-E9 2-я
  редакция)»: кластер в два ряда у правого края (`↑` над `← ↓ →`), слои и
  кнопка переключения удалены, панель 64 dp и помещается в 360 dp, событие
  `ui.editor.keybar.layer` отменено. Пункт T-139 оставить как есть (история).
- Этот task-файл: статус `done`, разделы «Что сделано», «Тесты»,
  «Отклонения / заметки», «Затронутые файлы», строка в «Истории изменений».

## Acceptance Criteria (проверяемые)

1. `KeyBarLayer` и toggle-кнопка (`keybar-layer-toggle`) в коде отсутствуют;
   `KeyBar(active, onKey, onArrow, modifier)`.
2. Стрелки `← ↑ ↓ →` рендерятся всегда: `↑` отдельным верхним рядом по центру,
   `← ↓ →` нижним рядом; testTags `keybar-left/up/down/right` сохранены.
3. Модификаторы и Tab ведут себя как раньше (sticky, Esc-сброс, Tab вставляет
   `\t`); поведение стрелок (T-139) не изменилось.
4. Суммарная фиксированная ширина кнопок + отступов ≤ 344 dp (контент панели
   на экране 360 dp без горизонтального скролла/обрезки).
5. Журнал: `ui.editor.keybar.arrow` на нажатие стрелки; `ui.editor.keybar.layer`
   больше нигде не пишется.
6. `scripts/check.sh` — SUCCESS.

## Команды проверки

```bash
cd /Users/asriyanarthur/andromacs &&
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" ./scripts/check.sh
```

Instrumented-тесты и E2E/Maestro **не запускать**, эмулятор не стартовать.

## Не делать

- Не менять поведение стрелок/модификаторов/DatePicker/Shift+свайп.
- Не добавлять long-press-повтор стрелок, Home/End/PgUp/PgDn, комбинации
  модификатор+стрелка.
- Не трогать `core/`-модули, Rust, `verticalScroll`.
- Не коммитить (git commit — не твоя задача).
- Не останавливать и не запускать вручную демоны Gradle.

## Ключевые файлы

- `app/src/main/java/com/example/andromacs/feature/editor/KeyBar.kt`
- `app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt`
- `CHANGELOG.md`, этот файл

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/editor/KeyBar.kt` —
  удалены `KeyBarLayer` и toggle-кнопка, новая сигнатура `KeyBar(active,
  onKey, onArrow, modifier)`, панель 64 dp, ширины `Esc 36 / Ctrl 44 / Alt 38 /
  Shift 44 / Tab 38`, приватные `ArrowCluster`/`ArrowButton` (34×28 dp,
  «перевёрнутая T»), `KeyBarButton` получил параметр `height: Dp = 34.dp`.
- `app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt` —
  удалены `keyBarLayer` и аргументы `layer`/`onToggleLayer` у `KeyBar` вместе
  с событием `ui.editor.keybar.layer`; `moveCursorHorizontal`/
  `moveCursorVertical`, `onArrow` (`ui.editor.keybar.arrow`), `onKey`,
  `verticalScroll` не изменялись.
- `CHANGELOG.md` — новый пункт под `[Unreleased] → Added` (T-140); пункт
  T-139 оставлен как история.
- `docs/tasks/T-140-keybar-always-visible-arrows.md` — этот файл.

## Что сделано

1. `KeyBar.kt`: `enum class KeyBarLayer` и кнопка `keybar-layer-toggle`
   удалены, `when (layer)` убран. Новый контейнер — один `Row` высотой
   **64 dp**, `fillMaxWidth`, фон `surfaceVariant`, горизонтальный padding
   8 dp, `horizontalArrangement = Arrangement.spacedBy(4.dp)`,
   `verticalAlignment = CenterVertically`, testTag `editor-keybar`. Порядок:
   `Esc(36)` `Ctrl(44)` `Alt(38)` `Shift(44)` `Spacer(weight(1f))` `Tab(38)`
   и кластер стрелок. Модификаторы (все высотой 34 dp) и `Tab` сохранили
   прежнюю логику: `Esc` — outlined, `Ctrl`/`Alt`/`Shift` — filled при
   активности, `Tab` — filled `secondaryContainer`.
2. Кластер стрелок: приватный `ArrowCluster` — `Column(CenterHorizontally,
   spacedBy(2.dp))`, верхний `Row` с одной `↑`, нижний `Row(spacedBy(2.dp))`
   с `← ↓ →`; кнопки через `ArrowButton` → `KeyBarButton(width = 34.dp,
   height = 28.dp, filled = false)`; testTags `keybar-left/up/down/right`
   сохранены, `contentDescription` = подпись `ArrowKey.label`.
3. `KeyBarButton` расширен параметром `height: Dp = 34.dp`; вызовы стрелок
   передают 28 dp, остальные остаются на дефолте.
4. `EditorScreen.kt` (`EditorContent`): удалено состояние
   `var keyBarLayer by remember { … }`; вызов `KeyBar(active = …,
   onArrow = …, onKey = …)` — без `layer`/`onToggleLayer`, блок с
   `AppLog.event("ui.editor.keybar.layer")` удалён. Логика стрелок
   (`moveCursorHorizontal`/`moveCursorVertical`), событие
   `ui.editor.keybar.arrow`, обработчик `onKey` и `verticalScroll` не
   тронуты.
5. KDoc `KeyBar` переписан: одна полоса, стрелки всегда видны (FR-E9,
   2-я редакция), модификаторы/`Tab`/`Esc` без изменений.

## Тесты

```
cd /Users/asriyanarthur/andromacs &&
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" ./scripts/check.sh
```

Результат: `Result: SUCCESS` (cargo build/test, `./gradlew test`, lint,
`assembleDebug` — все шаги [ OK ]). JUnit XML: app 546, core/io 243,
core/parser 218, core/editor 142, core/emacs 99, core/logging 26 — итого
1274 теста, 0 failures/errors. Instrumented/E2E/Maestro не запускались,
эмулятор не стартовал.

## Отклонения / заметки

- Отклонений от постановки нет: сигнатура, раскладка, размеры и testTags —
  буквально из задачи.
- Арифметика ширины: в задаче сумма посчитана как «5×4 dp» межэлементных
  отступов, фактически в `Row(spacedBy(4.dp))` с нулевым `Spacer(weight)`
  отступов шесть (Esc|Ctrl|Alt|Shift|Spacer|Tab|кластер), т.е. фиксированная
  часть = 200 (кнопки) + 106 (кластер) + 24 (6×4 dp) + 16 (padding) =
  **346 dp** вместо 342 dp. Это по-прежнему ≤ 360 dp с запасом 14 dp, панель
  не скроллируется и не обрезается; раскладку/ширины не подгонял.
- Compose-тестов на `KeyBar`/`EditorContent` в `app/src/test` нет, поэтому
  AC про всегда видимые стрелки проверяется визуально/в E2E (вне рамок
  задачи, instrumented не запускались).

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-14 | Создано (2-я ревизия S-024 FR-E по запросу пользователя: стрелки всегда видны, в два ряда) |
| 2026-11-14 | Реализовано: слои и toggle удалены, кластер «перевёрнутая T» у правого края, панель 64 dp; `check.sh` SUCCESS |
