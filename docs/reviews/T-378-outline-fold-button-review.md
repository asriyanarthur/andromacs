# Независимое ревью T-378 — Outline: кнопка свёртки строки + кнопка клавиатуры

- **Тип:** R-REVIEW-IND (docs/15-agent-workflow.md), свежий контекст.
- **Вход:** спека S-036 §17 (FR-G1…G5, AC-9…AC-12) + шапка правки; S-032 правка
  FR-C3; S-061 FR-4 (жесты строк); task-контракт T-378 (AC-1…AC-7, запреты,
  затронутые файлы, необходимые тесты); состояние рабочего дерева (HEAD=7aa954f).
- **Ревьюер:** субагент (независимый), код не правился.
- **Дата:** 2026-12-11.

## Вердикт: **PASS**

- **blocker: 0 · major: 0 · minor: 2** (+ наблюдения без дефектов).
- Реализация соответствует FR-G1…FR-G5 и контрактным запретам; необходимые
  Robolectric-тесты (+7) и стражи MxCommandsTest присутствуют и согласованы с
  кодом; Maestro-флоу 30c трассирован (R-TRACE) и детерминирован.
- Оговорка о верификации — ниже (§ «Ограничения ревью»): исполнение тестов
  ревьюером не выполнялось, вердикт основан на статическом анализе.

## Ограничения ревью (честно)

1. **Shell недоступен** в сессии ревьюера (`permission denied: shell` на любую
   команду, включая `echo`). Поэтому **не выполнены**: `git diff HEAD` /
   `git diff -w`, `./gradlew :app:testDebugUnitTest …`, `.maestro/run.sh …`.
   Ревью проведено по **текущему состоянию файлов рабочего дерева** в скоупе
   контракта (OutlineScreen.kt, MxCommands.kt, strings.xml,
   OutlineScreenRobolectricTest.kt, MxCommandsTest.kt, 30c_outline_fold_button.yaml,
   S-036/S-032) — оно совпадает с изменениями, описанными в контракте. Литеральный
   diff против HEAD не снимался; «переиндентация Column» проверена по смысловым
   блокам (OutlineRow/OutlineActionRow/вызовы), а не построчно.
2. **Заявленные автором прогоны не верифицированы ревьюером:** Robolectric
   96/96 (+7), MxCommandsTest 44/44, instrumented OutlineScreenTest +
   FoldingPersistenceInstrumentedTest зелёные, Maestro-подсеть 11/11. Статически
   тесты согласованы с кодом (см. матрицу), но факт «зелёного» исполнения —
   на стороне primary. **AC-6 (тесты зелёные) и AC-7 (dogfood владельца)**
   требуют подтверждения primary/владельцем до закрытия задачи.

## Матрица проверки требований

| Требование | Статус | Доказательство (file:line) |
|---|---|---|
| **FR-G1** кнопка у родителей, глиф ▸/▾, слот 32 dp у всех, testTag `outline-fold-<line>`, CD = строки меню, тап → `toggleFolding` (журнал `ui.outline.fold`) | ✅ | OutlineScreen.kt:2407–2437 (Row + Box width(32.dp).clickable{onToggle}, Spacer width(32.dp) у листьев, testTag:2424, CD:2425, глиф:2429); VM:884–891 (`ui.outline.fold` + scheduleWrite) |
| **FR-G2** тап кнопки не ставит point / не открывает меню / не сужает; жесты текстовой Column не меняются | ✅ | кнопка — sibling текстовой Column, `clickable` только `onToggle`; пассивный захват и `combinedClickable` на Column (2446–2493): onClick→point, onDoubleClick→меню, onLongClick→narrowing; тест `foldButton_clickDoesNotMovePointOrOpenMenu` (2701–2716) |
| **FR-G3** «⌨» в OutlineActionRow (Loaded), CD «Клавиатура», testTag `outline-keyboard-action`, тап → `showKeyboardFromTap` (P-003) | ✅ | OutlineScreen.kt:1676–1691 (ряд только в Loaded, onShowKeyboard=showKeyboardFromTap); 2235–2244 (IconButton, testTag:2239, CD:2240, глиф «⌨» FontFamily.Default); KeyHost.kt:239–245 (requestFocus+showKeyboard, keyboardShownByTap=true); строка `outline_keyboard`=«Клавиатура» (strings.xml:115) |
| **FR-G4** QUICK_OUTLINE += org-show-suball / outline-hide-suball | ✅ | MxCommands.kt:755–759 (3 пункта); диспетчеры mxFileCommand:979–980 (onCollapseAll/onExpandAll); MxQuickPanel.kt:74 (testTag `outline-quick-item-<id>`); описания «Развернуть/Свернуть все поддеревья» (strings.xml:215–216) |
| **FR-G5** не меняются «…», пункт меню свёртки, персистентность, STARTUP, сужение, keymap, редактор/повестка | ✅ | ellipsis-арифметика 2344–2400 не тронута; меню-пункт `outline-fold-menu-<line>` 2607–2627 сохранён; toggleFolding/collapseAll/expandAll пишут foldingStore (VM:890/899/907); жесты/персистентность/keymap без правок |
| **AC-1** кнопка видна у родителей, нет у листьев, слот 32 dp единообразно | ✅ | тесты `foldButton_visibleForParentOnly` (2652), `rowHasNoChevronForLeafRows` (489); Box/Spacer оба width(32.dp) |
| **AC-2** тап кнопки не point/меню/narrowing | ✅ | структурно (sibling + только onToggle) + тест 2701 |
| **AC-3** «⌨» поднимает IME, клавиши без доп. тапов | ✅ (механизм) / ⚠️ (покрытие) | showKeyboardFromTap делает requestFocus хоста → клавиши в keymap; тест `keyboardButton_raisesKeyboardViaHost` (2719) проверяет флаг; **авто-проверки «клавиши работают после ⌨» нет** — см. Наблюдение N3 |
| **AC-4** быстрая панель: expandAll/collapseAll работают | ✅ | тест `quickPanel_hasFoldAllCommands` (2736); стражи MxCommandsTest (427–457, 533–546, 855–868, 1199); Maestro 30c шаг 6 |
| **AC-5** регрессия: «…», меню (двойной), narrowing (долгий), point (одиночный), персистентность | ✅ | тесты `foldMenu_togglesTheEllipsis…` (431), `singleTap_doesNotOpenMenu_doubleTapOpens` (2494), `singleTap_movesPoint…` (2507), `longTappingRow_narrows…` (501); сдвиг 32 dp поглощается window-координатами (см. N4) |
| **AC-6** тесты зелёные | ⚠️ не верифицировано | shell недоступен; статически тесты согласованы; факт исполнения — за primary |
| **AC-7** dogfood владельца | ⚠️ не верифицировано | вне ревьюера; чек-лист в контракте |
| **Запреты** (жесты текста / редактор / повестка / keymap / персистентность / STARTUP / IME при входе / зависимости / рефакторинг соседей) | ✅ | P-003: KeyHost фокус на входе без showKeyboard; новых зависимостей нет (clickable/Row/Spacer/width — уже импортированы); переиндентация Column — обёртка в Row, необходимая для фичи |

## Фокус-проверки (по заданию)

- **FR-G2 / пассивный захват / tapColumn после сдвига.** Пассивный захват тапа
  (`pointerInput` Initial-pass, `requireUnconsumed=false`) и `combinedClickable`
  висят на **текстовой Column** (2446–2493), кнопка свёртки — её **sibling** по
  Row. Тап по кнопке не попадает в hit-test Column → `tapPos` не обновляется,
  `onClick`/`onDoubleClick`/`onLongClick` Column не срабатывают. List-level
  `detectTapGestures(onTap=onShowKeyboard)` (1986–1988) не срабатывает на кнопке:
  `clickable` консюмит down/up раньше Main-pass родителя. ✅
- **«…» и offset-ы (S-061/S-036 FR-D).** Ellipsis-арифметика (прямой/обратный
  сдвиг +1, 2382–2474) не тронута; кнопка не влияет на slice-координаты. ✅
- **Truncate-режим.** `horizontalScroll` + Initial-pass drag-детектор остались на
  Text внутри Column (2510–2562); слот 32 dp — новая «зазорная» зона, где экранный
  свайп работает как раньше. ✅
- **DropdownMenu-якорь.** Меню по-прежнему внутри внешнего `Box`, якорь = Box
  (теперь обёртка Row) — позиция не изменилась. ✅
- **Персистентность folding.** toggleFolding/collapseAll/expandAll пишут
  foldingStore (VM:890/899/907); кнопка использует тот же VM-путь. ✅
- **Quick panel.** Состав QUICK_OUTLINE=3 и стражи MxCommandsTest обновлены
  согласованно (порядок isearch → show-suball → hide-suball; kind=FILE; объекты
  реестра; подмножество диспетчеров). ✅
- **Клавиатура: P-003 / фокус-гигиена / imePadding.** IME не поднимается при входе
  (KeyHost фокус без showKeyboard); `releaseFocusForNavigation` при ✎ сохранён
  (1685); `imePadding()` на контент-Column (1581). ✅
- **Maestro 30c: R-TRACE / детерминированность / финал для 111.** Трассировка
  «Состояние» после каждого шага присутствует; шаг 2 нормализует наследованную из
  .el-стора свёртку через «Развернуть все поддеревья» → далее ассерты
  детерминированы; финал — demo.org развёрнут, панели/drawer закрыты, IME погашен
  (безопасно для 111, тела demo.org видимы; 111 reseed'ит фикстуру per-flow). ✅
- **a11y/testTag: CD кнопки == текст пункта меню.** Проверено — коллизии матчеров
  нет (см. N1). ✅

## Дефекты

### Minor 1 — Maestro 30c шаг 5: нет ожидания подъёма IME между тапом «⌨» и `pressKey: BACK`

- **Где:** `.maestro/30c_outline_fold_button.yaml:91–96`.
- **Суть:** шаг доказывает подъём IME тем, что системный Back гасит клавиатуру и
  не доходит до приложения (outline остаётся). Между `tapOn: "Клавиатура"` и
  `pressKey: BACK` нет явного ожидания/синхронизации по факту подъёма IME.
  `showKeyboardFromTap` → IMM.showSoftInput асинхронен; при «холодном» IME
  (первый запуск после `pm clear`, Gboard не прогрет) Back может быть инжектирован
  до появления IME-окна → уходит в приложение → диспетчер «Назад» покидает outline
  (нет сужения/pending) → `extendedWaitUntil visible ".*Заголовок один.*"`
  таймаутится → **ложное падение** флоу.
- **Класс:** minor (робастность/флаки-риск, не корректность: при неподнятом IME
  флоу падает корректно, ложного «зелёного» не даёт). Авторский прогон 11/11
  зелёный — риск не проявился.
- **Тест-репродьюсер:** прогон 30c на холодном IME (свежий `pm clear` + первый
  подъём клавиатуры в сессии) — шаг 5 может упасть по таймауту ожидания
  «Заголовок один». **Обоснование невозможности исполнения ревьюером:** shell и
  доступ к эмулятору в сессии ревьюера запрещены (`permission denied`), запустить
  Maestro нельзя.
- **Рекомендация (не блокирует):** добавить settle перед Back (например,
  повторный `assertVisible: "Клавиатура"` / короткая пауза для синхронизации
  hierarchy после IME-анимации) либо прогревать IME в флоу 00; либо принять как
  известный minor-флаки и мониторить. Альтернатива — более явный признак подъёма
  IME (усечение viewport через imePadding), но это усложняет флоу.

### Minor 2 — Контракт: «Затронутые файлы» не включает изменённый `MxCommandsTest.kt`

- **Где:** `docs/tasks/T-378-outline-fold-button-keyboard.md:133–140` (список
  затронутых файлов) против фактически изменённого
  `app/src/test/java/com/example/andromacs/feature/mx/MxCommandsTest.kt`.
- **Суть:** стражи QUICK_OUTLINE в MxCommandsTest обновлены под состав=3
  (строки 427–457, 533–546, 855–868, 1199), т.е. файл изменён задачей, но в
  контрактном списке «Затронутые файлы» отсутствует (перечислены только
  OutlineScreen.kt, MxCommands.kt, strings.xml, OutlineScreenRobolectricTest.kt,
  30c.yaml, S-036, S-032). Это гигиена контракта (R-CONTRACT): список должен
  отражать реальный скоуп правок.
- **Класс:** minor (документация; на код/поведение не влияет).
- **Тест-репродьюсер:** не требуется (документационный дефект). Статическая
  сверка: `grep QUICK_OUTLINE MxCommandsTest.kt` показывает обновлённые стражи
  (3 пункта), а контрактный список файлов их не упоминает.
- **Рекомендация:** дополнить «Затронутые файлы» контракта строкой
  `app/src/test/java/com/example/andromacs/feature/mx/MxCommandsTest.kt`.

## Наблюдения (не дефекты)

- **N1 — a11y: CD кнопки свёртки совпадает с текстом пункта меню при открытом
  меню.** Проверено, коллизии матчеров нет:
  - Compose DropdownMenu — focusable popup → отдельное **активное окно**;
    Maestro (`rootInActiveWindow`) при открытом меню видит только пункты меню,
    кнопка за.popup в hierarchy не попадает → `tapOn: "Свернуть/Развернуть
    поддерево"` (флоу 35:112, fold_persist:70) однозначен.
  - В Compose-тестах `onNodeWithText` матчит **текст** пункта меню, а CD кнопки —
    отдельное свойство (`SemanticsProperties.ContentDescription`); пересечения
    нет. Тестов с `onNodeWithContentDescription("…поддерево")` при открытом меню
    в файле нет.
  - Даже если бы матчер увидел оба узла, оба действия вызывают один
    `onToggle(headline)` → наблюдаемый результат идентичен (флоу не ломается).
  - Переиспользование строк меню для CD кнопки — **явное требование FR-G1**.
  Действий не требуется.
- **N2 — тач-таргет кнопки 32 dp (< 48 dp рекомендации Material).** Слот 32 dp
  задан спекой FR-G1 и принят владельцем (риск сужения org-текста отмечен в
  контракте). Высота кликабельной области ≈ глиф + 16 dp padding ≈ 40 dp. Не
  дефект против спеки; visual sanity (AC-6) проверяет читаемость/тап.
- **N3 — AC-3 «клавиши работают без доп. тапов» покрыто косвенно.** Авто-проверки
  «после ⌨ клавиша outline отвечает» нет: Robolectric проверяет только флаг
  `keyboardShownByTap`, Maestro 30c шаг 5 — только факт подъёма IME (через Back).
  Механизм общий с протестированным S-058 gap-tap (`showKeyboardFromTap` делает
  `requestFocus` хоста → клавиши идут в keymap), dogfood-чек-лист п.3 проверяет
  C-v/M-v/C-s вручную. Контрактные «необходимые тесты» выполнены (тест флага
  присутствует). Рекомендация (не блокирует): при желании усилить — добавить в
  30c нажатие C-v после ⌨ с ассертом сдвига point/скролла.
- **N4 — сдвиг текста на 32 dp корректно поглощается.** `shellOrigin`
  (boundsInWindow Column) и `textBounds` (boundsInWindow Text) измеряются в
  window-координатах после layout; `tapColumn` (BufferRowVisuals.kt:58–74)
  поднимает `tapPos` в window через `shellOrigin` и мапит через `textBounds` →
  разрешение offset не зависит от сдвига. S-061-тесты point/selected
  (2507, 2701) и свайп-тесты (1383–1510, 1593) используют узел `outline-row-<line>`
  (теперь на текстовой Column) — центр/свайпы остаются на тексте, жесты не
  сломаны. Maestro-флоу тапают строки по тексту (центр узла) — сдвиг не влияет.
- **N5 — глиф «⌨» / emoji-рендер.** Риск отмечен в контракте; используется
  `FontFamily.Default` (как у ←/☰/✎). Фактический рендер — на visual sanity
  (AC-6), ревьюером не проверялся (нет устройства).

## Итог

Реализация T-378 соответствует спеке S-036 §17 (FR-G1…G5) и контрактным запретам;
жесты текстовой части строки, ellipsis, offset-ы, truncate, DropdownMenu-якорь,
персистентность folding и quick panel не сломаны; необходимые тесты присутствуют
и согласованы с кодом. Дефектов уровня blocker/major нет. Два minor (флаки-риск
Maestro 30c шаг 5; пропуск MxCommandsTest.kt в списке затронутых файлов контракта)
не блокируют приёмку.

**Вердикт: PASS.** До закрытия задачи primary должен подтвердить AC-6 (зелёные
прогоны Robolectric/MxCommandsTest/instrumented/Maestro-подсети) и AC-7 (dogfood
владельца), поскольку ревьюер не имел возможности исполнить тесты (shell
запрещён). Рекомендации по minor — к исполнению по усмотрению primary.
