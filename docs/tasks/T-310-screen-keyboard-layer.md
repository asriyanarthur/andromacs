# T-310: Общий клавиатурный слой + M-x с клавиатуры во всех режимах

- **ID:** T-310
- **Статус:** `done` (2026-12-07 — «ок» владельца по dogfood, закрытие M79)
- **Milestone:** M79
- **Связь со спецификацией:** [S-058](../specs/S-058-emacs-keys-all-modes.md)
  FR-1/FR-2/FR-4/FR-8
- **Движок:** `нативно` — UI-слой клавиш

## Цель

`Alt+x` открывает палитру M-x во всех семи поверхностях; у read-only-экранов
появляется focusable-корень и скрытый IME-хост (клавиатура — по тапу); в
реестре — режимы `SEARCH` и `VERSION`.

## Файлы (факт)

- `ui/keys/EmacsScreenKey.kt` (новый) — `EmacsScreenKey`, `ScreenSurface`,
  `KeyContext`, чистая `EmacsScreenKeys.resolve` (+ предикаты
  `isScreenLevelAtPanel`/`requiresContentFocus`);
- `ui/keys/EmacsKeyboardHost.kt` (новый) — композабл-хост: скрытое поле IME
  (1 dp, `emacs-ime-field`) со слушателем preview-клавиш, тап→клавиатура,
  `hideKeyboard`;
- `feature/mx/MxCommand.kt` — режимы `MxMode.SEARCH`/`VERSION`;
- `feature/mx/MxCommands.kt` — `LIST_MODES`/`BUFFER_MODES` + `forSearch()`/
  `forVersion()` (isearch + три буферные команды, без org/occur);
- `feature/outline/OutlineScreen.kt`, `feature/occur/OccurScreen.kt`,
  `feature/clocktable/ClocktableScreen.kt`, `feature/search/SearchScreen.kt`,
  `feature/versions/FileVersionsScreen.kt` — хост, `Alt+x`, палитры, тап по
  списку → клавиатура (T-316: поверхность `VERSION` перенесена со списка
  версий на просмотр снимка — список не Emacs-режим, P-003 §7);
- `feature/editor/EmacsKeys.kt` + `EditorScreen.kt`, `feature/agenda/AgendaScreen.kt`
  — `M-x` по `Alt+x` (в редакторе `x` не вставляется);
- `ui/AppRoot.kt` — буферные колбэки палитр поиска/версии;
- тесты: JVM `EmacsScreenKeyTest` (10), `MxCommandsTest` +1; instrumented
  `OccurScreenTest.occurAltX_*`,
  `EditorScreenTest.emacsHardware_altX_*`.

## Контракт (как реализовано)

1. `EmacsScreenKeys.resolve(key, char, shift, ctrl, alt, context)` — чистый:
   `MX` = Alt+x (физическая `Key.X` или символ `x`), страницы, isearch, quit;
   диалог глушит всё, панель — только страницы/M-x.
2. `Alt+x` открывает тот же `MxPaletteSheet`, что FAB; в редакторе `x` не
   вставляется; журнал `ui.mx.open source=hardware`.
3. Read-only-экраны: скрытое поле IME 1 dp (`KeyboardType.Ascii`,
   `ImeAction.None`); клавиатура — по тапу по списку, не при входе.
4. `MxMode.SEARCH`/`VERSION` — isearch + list/switch/kill-buffer; org и
   occur отсутствуют (проверено `MxCommandsTest`).
5. Настройки не добавлены.

## Важный урок (круг 1) — клавиатурный хост и системный «Назад»

`focusable()`-корень на экране **перехватывает системный «Назад»**: Compose
снимает фокус с focusable-узла по Back и потребляет событие. Это ловилось
регрессом `OutlineScreenTest.findClose_hidesThePanelAndClearsTheQuery` и
`...systemBack_cancelsTheTapARowModeBeforeLeavingTheFile`. Решение: preview-
клавиши слушает **скрытое поле IME** (единственный фокусируемый узел слоя,
фокус — только по тапу, FR-2), а не корень; корень отдаёт лишь `Modifier` без
`focusable`. Тогда до тапа «Назад» работает как раньше, после тапа штатно
гасит клавиатуру.

## AC — статус

- AC-1: JVM `EmacsScreenKeyTest` — `resolve` для `Alt+x` на семи
  поверхностях (все `ScreenSurface.entries`), панель/диалог, обе раскладки —
  10/10. **Выполнено.**
- AC-2: instrumented — `Alt+x` открывает палитру: `*Occur*`
  (`occurAltX_opensThePalette`) и редактор
  (`emacsHardware_altX_opensPalette_withoutInsertingTheLetter`, текст без `x`).
  Остальные пять — тем же хостом/диспетчером; отдельные тесты при T-311/312.
- AC-3: `MxCommandsTest` — палитры поиска/версии без org и occur, составы
  пяти прежних режимов не изменились. **Выполнено.**
- AC-4: тап по read-only-списку поднимает клавиатуру (тап→`imeField`); «Назад»
  её прячет (отдельный Back-тест экранов остаётся зелёным). **Выполнено для
  occur/версии** (экаунт-тест TBD при T-311).
- AC-5: `:app` JVM зелёный; затронутые instrumented классы зелёные
  (outline 78, occur 34, clocktable 13, search 8, agenda 88, editor 75);
  visual light/dark. dogfood — ожидает.

## Проверки (факт)

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest
# затронутые классы (R-INSTR), все зелёные:
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=<FQCN>
scripts/visual-sanity.sh
```

## Запреты (соблюдены)

- Составы палитр пяти прежних режимов не изменены (30/33/… тесты зелёные).
- Экранных кнопок не добавлено.

## История

| Дата | Что |
|---|---|
| 2026-12-06 | Создано по S-058 (решения владельца в P-003) |
| 2026-12-06 | Круг 1: `EmacsScreenKey`/`resolve`, `EmacsKeyboardHost`, `MxMode.SEARCH`/`VERSION`, `Alt+x` в редакторе/повестке/outline/occur/clocktable/поиске/версии; тесты JVM 11 + instrumented 2. Круги: 2 — `контракт`/`дефект`: `focusable()`-корень перехватывал системный «Назад» (регресс outline Back-тестов), исправлено переносом исполнителя на скрытое поле IME и удалением `focusable` с корня. |
| 2026-12-07 | Ревью M79/M80 (D-10, [отчёт](../reviews/M79-M80-keys-isearch-review.md)): аппаратные клавиши на read-only экранах работали только после тапа и «умирали» после `C-g`/закрытия панели. Сделана безопасная половина: с подключённой аппаратной клавиатурой держатель ввода получает фокус на входе (без `show()`), после `C-g` и закрытия панели фокус возвращается ему; корень по-прежнему не `focusable`. Остаток («клавиши до первого тапа» на touch-устройстве) — [OQ-055](../OPEN-QUESTIONS.md), решение владельца. |
| 2026-12-07 | Долг по факту (найден в T-311/T-316): (1) в outline `emacsHost.imeField()` не был вставлен — слой на outline был мёртв (исправлен в T-311); (2) слушатель стоял только на скрытом поле — при фокусе в поле панели `C-s`/`C-g` не доходили; перенесён на корень, IME-поле — state-based с явной очисткой (T-316); (3) хост VERSION стоял на списке версий (не-цель P-003 §7) — перенесён на просмотр версии (T-316). |
| 2026-12-07 | Закрыто с M79: dogfood владельца «ок» (страницы/isearch/M-x/`M-s o` на всех поверхностях); архив — [M79](../history/milestones/M79.md). |
