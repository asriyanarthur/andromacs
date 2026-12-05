# T-310: Общий клавиатурный слой + M-x с клавиатуры во всех режимах

- **ID:** T-310
- **Статус:** `in-progress`
- **Milestone:** M79
- **Связь со спецификацией:** [S-058](../specs/S-058-emacs-keys-all-modes.md)
  FR-1/FR-2/FR-4/FR-8
- **Движок:** `нативно` — UI-слой клавиш

## Цель

`Alt+x` открывает палитру M-x во всех семи поверхностях; у read-only-экранов
появляется focusable-корень и скрытый IME-хост (клавиатура — по тапу); в
реестре — режимы `SEARCH` и `VERSION`.

## Файлы

- `app/src/main/java/com/example/andromacs/ui/keys/EmacsScreenKey.kt` (новый) —
  enum + `KeyContext` + чистая `resolve`;
- `app/src/main/java/com/example/andromacs/feature/mx/MxCommand.kt` — режимы
  `SEARCH`, `VERSION`;
- `app/src/main/java/com/example/andromacs/feature/mx/MxCommands.kt` — составы
  палитр для новых режимов;
- `app/src/main/java/com/example/andromacs/feature/outline/OutlineScreen.kt`,
  `feature/occur/OccurScreen.kt`, `feature/clocktable/ClocktableScreen.kt`,
  `feature/agenda/AgendaScreen.kt`, `feature/search/SearchScreen.kt`,
  `feature/versions/FileVersionsScreen.kt` — focusable-корень/IME-хост,
  обработка `EmacsScreenKey.MX`;
- `app/src/test/java/com/example/andromacs/ui/keys/EmacsScreenKeyTest.kt`.

## Контракт

1. `resolve(key, char, shift, ctrl, alt, context)` — чистый; `MX` = Alt+x
   (физическая `Key.X` или символ `x`), `PAGE_*`/isearch — только при фокусе
   контента и закрытой панели.
2. `Alt+x` открывает тот же `MxPaletteSheet`, что FAB; в редакторе `x` не
   вставляется; журнал `ui.mx.open source=key`.
3. Read-only-экраны: `focusRequester` на корне + скрытый `BasicTextField`
   (1 dp, `KeyboardType.Ascii`, `ImeAction.None`); клавиатура — по тапу по
   контенту, не при входе.
4. `MxMode.SEARCH` — буферные команды + помощь; `MxMode.VERSION` — list/
   switch/kill + помощь; org/occur скрыты.
5. Настройки не добавляются.

## AC

- AC-1: JVM — `resolve` для `Alt+x` на семи поверхностях, при открытой панели
  `MX` не срабатывает.
- AC-2: instrumented — `Alt+x` открывает палитру на каждой поверхности; в
  редакторе текст не меняется.
- AC-3: палитры поиска/версии не содержат org-команд и occur.
- AC-4: тап по read-only-списку показывает клавиатуру; «Назад» её прячет.
- AC-5: `:app` unit + instrumented зелёные; `check.sh`, `docs-lint`; visual.

## Проверки

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest --tests "*EmacsScreenKey*"
./gradlew :app:connectedDebugAndroidTest
```

## Запреты

- Не менять существующие составы палитр пяти режимов.
- Не добавлять экранные кнопки.

## История

| Дата | Что |
|---|---|
| 2026-12-06 | Создано по S-058 (решения владельца в P-003) |
