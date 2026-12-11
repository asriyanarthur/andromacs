# Независимое ревью T-378 — Outline: кнопка свёртки строки + кнопка клавиатуры

> **Круг 2 (дельта):** владелец отменил шевроны строк (FR-G1) — вместо них
> кнопка Tab (FR-G6). Дельта-ревью — раздел «Круг 2 (дельта)» ниже.
> Вердикт круга 2: **PASS** (blocker 0 / major 0 / minor 2); minor круга 1 закрыты.
>
> **Круг 3 (дельта, итог):** владелец принял круг 2 с отменой лишнего — экранная
> кнопка Tab и свайп-свёртка (FR-G4) убраны; остаются «⌨» + аппаратный Tab.
> Раздел «Круг 3 (дельта)» в конце файла. Вердикт круга 3: **FAIL**
> (blocker 0 / major 1 / minor 1) — продукт корректен, но правка флоу
> fold_persist B1 детерминированно ломает следующий флоу подсети (108).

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

---

# Круг 2 (дельта) — отмена шевронов, кнопка Tab (FR-G6)

- **Событие:** dogfood владельцем сборки круга 1 (`2417796`): шевроны «▸/▾» и
  слот 32 dp отменены («визуальный шум», «отступы появляются», «сделай как в
  Emacs, ничего лишнего, кнопка tab сворачивает/разворачивает»). FR-G1 отменён,
  FR-G6 добавлен (S-036 §17); FR-G3 (⌨) и FR-G4 (quick panel) сохранены.
- **Вход:** обновлённые S-036 §17 / S-032 / контракт T-378; состояние рабочего
  дерева против `2417796` (docs круга 1) и `7aa954f` (до T-378).
- **Ограничения:** shell по-прежнему запрещён (`permission denied`) — `git diff`,
  gradle, Maestro не запускались. Дельта проверена статически по текущему
  состоянию файлов. **Байт-в-байт идентичность OutlineRow с `7aa954f` не
  подтверждена literally** (нет git); проверена структурная идентичность
  до-T-378 виду (см. ниже). Заявленные автором прогоны круга 2 не верифицированы.

## Вердикт круга 2: **PASS**

- **blocker: 0 · major: 0 · minor: 2** (новые, круга 2) + наблюдения.
- **Minor круга 1 закрыты:** minor-1 (IME-гонка 30c шаг 5) — исправлен
  (inputText + hideKeyboard); minor-2 (пропуск MxCommandsTest.kt в контракте) —
  исправлен (файл добавлен в «Затронутые файлы», строки 136–137).
- Откат OutlineRow к до-T-378 виду корректен; FR-G6 (кнопка Tab + аппаратный Tab =
  org-cycle на point) реализован по спеке; FR-G3/G4 и регрессии не сломаны.

## Матрица проверки круга 2

| Требование / фокус | Статус | Доказательство (file:line) |
|---|---|---|
| **FR-G1 отменён** — шевронов/слота 32 dp нет, FR-A1 действует | ✅ | OutlineRow: `Box { Column(fillMaxWidth…) }` без Row-обёртки/кнопки/Spacer-слота (2431–2494); комментарий FR-A1 восстановлен (2499–2500); `grep width(32\|outline-fold-<line>)` в main — только `outline-fold-menu` (меню, pre-existing); тест `rowHasNoChevron` восстановлен (488–498, `outline-fold-0` assertDoesNotExist) |
| **OutlineRow ≈ до-T-378 (7aa954f)** | ✅ структурно / ⚠️ байт-в-байт не верифицировано | все дельты круга 1 внутри OutlineRow (Row-обёртка, слот, шеврон, реиндентация, комментарий) откачены; жесты/ellipsis/truncate/меню идентичны до-T-378 структуре. Байт-идентичность требует git (недоступен) |
| **FR-G6 кнопка Tab** — testTag `outline-tab-action`, CD «Свернуть/развернуть поддерево», тап = org-cycle на point, лист no-op, point не двигается | ✅ | OutlineActionRow:2253–2262 (IconButton, testTag:2257, CD:2258, Text «Tab»); вызов `onFoldAtPoint={foldAtPoint()}` (1704); `foldAtPoint` (1318–1322): `rowIndexOf(point)`→`rows.getOrNull`→`if(hasChildren) onToggleFolding`; строка `outline_key_tab` (strings.xml:117) |
| **FR-G6 аппаратный Tab** — KeyCode.TAB → org-cycle, диспетчер хоста | ✅ | outlineKeymap:3261 `bind(Chord(KeyCode.TAB), Binding.Command("org-cycle"))`; onHostCommand:1427 `"org-cycle" -> if(!dialogOpenNow) foldAtPoint()`; AndroidKeys:54 KEYCODE_TAB→KeyCode.TAB; тест `hardwareTab_togglesFoldingOfRowUnderPoint` (2688–2695, инъекция HARDWARE через KeyHostRegistry) |
| **Keymap += Tab без конфликтов** | ✅ | `grep KeyCode.TAB` по app/main + core/keys — единственная привязка outline:3261; root()/префиксы/PANEL/прочие режимы TAB не binds; Shift+Tab (иной хорд) не привязан → no-op (org-shifttab вне скоупа) |
| **foldAtPoint: stale captures** | ✅ | `point` — live state-делегат (читается на момент вызова); `rows`+`currentRowStarts` обновляются в одной композиции; кнопковый lambda пересоздаётся per-recomposition; KeyHost.onCommand через `rememberUpdatedState`+SideEffect (KeyHost.kt:324/331) → свежий; смешение поколений (rows N + starts N+1) недостижимо. Паттерн идентичен `openMenuAtPoint` |
| **foldAtPoint: пустой буфер / Loading** | ✅ | `rowIndexOf` возвращает null при пустых starts (1275); `rows.getOrNull` null-safe (1320); кнопка только в Loaded (1688); аппаратный Tab в Loading/пустом → rows пусты → no-op |
| **foldAtPoint: point после свёртки предка (S-061 §8 кламп)** | ✅ | `LaunchedEffect(buffer)` клампит point/снимает mark/закрывает меню (1249–1265, pre-existing, не тронут); foldAtPoint point не двигает; при point за концом rowIndexOf клампит к последней строке (без краха) |
| **foldAtPoint: no-op на листе** | ✅ | `if(entry.hasChildren)` (1321) — иначе ничего; тест `tabButton_onLeafRow_isNoOp` (2669–2685, toggled==null + point не сдвинут) |
| **FR-G3 (⌨) сохранён** | ✅ | OutlineActionRow:2265–2274 (без изменений); вызов 1702; тест `keyboardButton_raisesKeyboardViaHost` (2721); gap-tap S-058 intact (1746/2001) |
| **FR-G4 (quick panel) сохранён** | ✅ | QUICK_OUTLINE=3 (MxCommands.kt:755–759, не изменился); тест `quickPanel_hasFoldAllCommands` (2738) |
| **Стражи MxCommandsTest (QUICK_OUTLINE=3) не изменились в круге 2** | ✅ | те же строки/содержимое, что круг 1 (438/455–456/538/864–865/1199); состав isearch→show-suball→hide-suball |
| **Регрессии: жесты/ellipsis/truncate/меню/персистентность** | ✅ | OutlineRow откачен к до-T-378 → жесты (тап=point/двойной=меню/долгий=narrowing), ellipsis-арифметика, truncate horizontalScroll, DropdownMenu-якорь, toggleFolding→foldingStore — без изменений круга 2 |
| **Спеки/контракт согласованы с кругом 2** | ✅ | S-036 шапка (30–34) + §17 FR-G1 ОТМЕНЁН/FR-G6 (312–336); S-032 правка (18–22, кнопка Tab); контракт (круг 2, FR-G6,禁令 «НЕ возвращать шевроны») |
| **Maestro 30c переписан на point+Tab, финал развёрнут (для 111)** | ✅ (финал) / ⚠️ (детерминизм, minor-3) | шаг 3–4 point+Tab (73–85); шаг 6 expandAll → demo.org развёрнут (125–128); R-TRACE присутствует |
| **AC-6 / AC-7** | ⚠️ не верифицировано | shell недоступен; исполнение/догфуд — за primary/владельцем |

## Фокус-проверки круга 2 (по заданию)

- **foldAtPoint stale captures.** Разобрано выше: кнопка и аппаратный путь читают
  живые `point` (state) и согласованные `rows`/`currentRowStarts` одной композиции;
  KeyHost держит `onCommand` свежим через rememberUpdatedState+SideEffect. До
  рекомпозиции после toggleFolding проекция согласованно «старая», point не
  двигается свёрткой → повторный Tab в окне переключает тот же headline (net
  эквивалентен свежему). Дефекта нет.
- **Keymap Tab конфликты.** TAB не привязан нигде кроме outline (root/префиксы/
  PANEL/другие режимы чисты). IME-путь: `imeKeymap` outline = null → inject
  резолвит по outlineKm и для IME-source → экранный Tab тоже org-cycle. При
  findOpen panelOwned→PANEL (TAB нет) → org-cycle не срабатывает в поиске.
  `dialogOpenNow`-страж на месте (1427).
- **Аппаратный Tab через KeyHostView (доставка).** `onKeyDown` консюмит TAB
  (`consumes()` = всё кроме BACK/HOME, KeyHostView:100–101) → при фокусе на хосте
  фокус-траверсал не перехватывает. Наблюдение N6 ниже.
- **Maestro 30c детерминизм.** Шаг 3 `tapOn ".*Задача два.*"` → `tapOn "Tab"`:
  point ставится отложенным onClick (double-tap timeout) — гонка, minor-3 ниже.
  Шаг 5 (⌨) переработан корректно (inputText «x» no-op + hideKeyboard) — закрывает
  minor-1 круга 1. Финал развёрнут — безопасно для 111.
- **a11y/testTag.** CD кнопки Tab «Свернуть/развернуть поддерево» ≠ строки меню
  «Свернуть/Развернуть поддерево»; Maestro полносовпадающий regex → коллизии с
  флоу 35/fold_persist нет. Проблема дублирования CD кнопки-шеврона (круг 1 N1)
  снята отменой шеврона.

## Дефекты круга 2

### Minor 3 — Maestro 30c шаг 3: гонка отложенного onClick строки (double-tap timeout) и тапа «Tab»

- **Где:** `.maestro/30c_outline_fold_button.yaml:73–78` (`tapOn ".*Задача два.*"`
  → `tapOn "Tab"` без settle между ними).
- **Суть:** строка — `combinedClickable` с `onDoubleClick`, поэтому одиночный
  `onClick` (установка point) fires с задержкой до `doubleTapTimeoutMillis`
  (~300 мс) после tap-up. Следующий `tapOn: "Tab"` резолвится через hierarchy
  dump; если его латентность < 300 мс, клик Tab обработается ДО установки point →
  `foldAtPoint` видит point=0 (лист «Заголовок один») → no-op →
  `extendedWaitUntil notVisible ".*Подзаголовок.*"` таймаутится → **ложное
  падение** шага 3. Между тапами нет ожидания/синхронизации.
- **Класс:** minor (флаки-риск детерминизма флоу, не корректность продукта:
  продукт «тап→point, Tab→org-cycle» верен; гонка даёт ложное падение, не
  ложный «зелёный»). Прецедент: флоу 35 (`tapOn строка` → `pressKey ENTER`,
  35_outline_narrow_tap.yaml:105–112) — тот же паттерн, эмпирически стабилен
  (латентность Maestro обычно > 300 мс), риск латентный.
- **Тест-репродьюсер:** прогон 30c при быстрой hierarchy-dump латентности
  (< 300 мс между тапом строки и кликом Tab) — шаг 3 падает по таймауту
  «Подзаголовок». **Обоснование невозможности исполнения ревьюером:** shell и
  эмулятор недоступны (`permission denied`).
- **Рекомендация (не блокирует):** добавить settle после тапа строки (например,
  `extendedWaitUntil` на уже видимый элемент / `waitForAnimationToEnd` — лишний
  hierarchy-round-trip обычно > 300 мс), либо ставить point детерминированно
  клавишей (DOWN/P) вместо тапа. Мониторить как известный minor-флаки.

### Minor 4 — Maestro 30c шаг 2: устаревший R-TRACE-комментарий круга 1 (кнопка «▾»)

- **Где:** `.maestro/30c_outline_fold_button.yaml:52–53`.
- **Суть:** комментарий состояния после шага 2 гласит «у „Задача два“ кнопка
  „▾“ (contentDescription „Свернуть поддерево“)» — это UI круга 1. В круге 2
  шеврон-кнопки НЕТ (FR-G1 отменён); свёртка — кнопка Tab на point. R-TRACE
  должен описывать фактическое состояние. Сам шаг (expandAll-нормализация)
  корректен — дефект только в комментарии.
- **Класс:** minor (документация/трассировка внутри флоу; на поведение не влияет).
- **Тест-репродьюсер:** не требуется (документационный). Статическая сверка:
  строки 52–53 описывают отсутствующий узел `outline-fold-<line>`/«▾».
- **Рекомендация:** переписать комментарий под круг 2 («поддеревья развёрнуты,
  „Подзаголовок“ виден; свёртка — кнопкой Tab на point, шевронов нет»).

## Наблюдения круга 2 (не дефекты)

- **N6 — доставка аппаратного Tab (фокус-траверсал).** Известное ограничение
  KeyHost-подхода: аппаратный Tab доходит до `org-cycle`, только когда Android-фокус
  у KeyHostView (тогда `onKeyDown` консюмит TAB, траверсал не перехватывает). Если
  фокус у Compose-узла (поле поиска) — Tab траверсит Compose-фокус; IME может
  перехватывать аппаратный Tab. Тест `hardwareTab_…` инъектирует на уровне
  контроллера (KeyHostRegistry, HARDWARE), минуя View/нормализатор → Android-доставка
  авто-тестом не покрыта. Это не регресс T-378 (общее свойство S-060); dogfood-п.6
  проверяет вручную. Экранная кнопка Tab — надёжный путь. Фиксируется как
  наблюдение по заданию.
- **N7 — покрытие граничных случаев Tab.** Нет авто-теста «Tab после свёртки
  предка с клампом point (S-061 §8)» и «Tab в Loading/пустом документе (no-op)».
  Структурно безопасно (rowIndexOf null / getOrNull null / кламп pre-existing),
  но рекомендуется добавить для полноты AC-1. Не блокирует.
- **N8 — AC-3 «клавиши после ⌨» покрыто косвенно** (наблюдение N3 круга 1
  сохраняется): шаг 5 inputText «x» доказывает подъём IME и доставку ввода, но
  «x» не привязан (намеренный no-op) — работу командных клавиш после ⌨ авто-тест
  не ассертит. Механизм общий с S-058 gap-tap; dogfood-п.3 вручную. Рекомендация
  круга 1 (C-v после ⌨) остаётся опциональной.
- **N9 — pre-existing комментарий меню** «шеврон на экране мелкий»
  (OutlineScreen.kt:2601) — до-T-378, вне скоупа круга 2 (байт-идентичность
  OutlineRow требует его сохранить); теперь также устарел относительно FR-G6.
  Не дефект T-378; может быть подчищен отдельной задачей.

## Итог круга 2

Откат шевронов/слота (FR-G1 отменён) выполнен корректно — OutlineRow структурно
возвращён к до-T-378 виду, жесты/ellipsis/truncate/меню/персистентность не
сломаны. FR-G6 (кнопка Tab + аппаратный Tab = org-cycle на point, лист no-op,
point не двигается) реализован по спеке; keymap += Tab без конфликтов; foldAtPoint
без stale-captures, безопасен на пустом буфере/Loading. FR-G3 (⌨) и FR-G4
(quick panel) сохранены; стражи MxCommandsTest (QUICK_OUTLINE=3) не изменились.
Minor круга 1 закрыты. Два новых minor (флаки-гонка 30c шаг 3; устаревший
R-TRACE-комментарий 30c шаг 2) не блокируют приёмку.

**Вердикт круга 2: PASS** (blocker 0 / major 0 / minor 2). До закрытия —
подтвердить AC-6 (зелёные прогоны, включая 30c) и AC-7 (dogfood владельца);
рекомендации по minor 3/4 — к исполнению по усмотрению primary. Байт-в-байт
идентичность OutlineRow с `7aa954f` рекомендуется подтвердить primary через
`git diff 7aa954f -- …/OutlineScreen.kt` (ревьюеру git недоступен).

---

# Круг 3 (дельта, итог) — отмена кнопки Tab и свайп-свёртки

- **Событие:** владелец принял круг 2 («принимаю») С ОТМЕНОЙ лишнего: «свайпы не
  работают на сворачивание, т.к. они другие задачи выполняют; пока свайпы не нужны
  для сворачивания; кнопка tab тоже лишняя». Круг 3 — удаления: экранная кнопка
  Tab убрана, пара глобальной свёртки из быстрой панели убрана. СОХРАНЕНЫ: «⌨» и
  аппаратный Tab (keymap TAB → org-cycle → foldAtPoint). FR-G4 и кнопка Tab в
  FR-G6 ОТМЕНЕНЫ (S-036 §17 ред. круга 3).
- **Вход:** S-036 §17 (ред. круга 3) / S-032 / контракт T-378 (круг 3); diff
  рабочего дерева против `95929fb` (handoff круга 2) и против `7aa954f` (до T-378);
  новый `.maestro/30c_outline_keyboard.yaml` (заменяет удалённый
  `30c_outline_fold_button.yaml`); правка `fold_persist.yaml` B1 (фильтр drawer).
- **Ограничения:** shell частично доступен — `git diff`/`git log` исполнены
  (буквальная верификация diff), но `gradlew`/`adb`/`git status` запрещены
  (`permission denied`). Тесты (JVM/Maestro) ревьюером **не исполнялись**;
  вердикт по AC-4 — на стороне primary. Байт-идентичность OutlineRow и
  comment-only MxCommands **подтверждены literally** через `git diff 7aa954f`.

## Вердикт круга 3: **FAIL**

- **blocker: 0 · major: 1 · minor: 1** (+ наблюдения).
- **Продукт круга 3 корректен и полон**: удаления чистые, сохранённое не сломано,
  OutlineRow байт-в-байт исходный, MxCommands/MxQuickPanel/MxCommandsTest возвращены
  к исходным. FAIL обусловлен **дефектом флоу** в правке `fold_persist.yaml` B1
  (входит в ревьюируемый diff): утечка фильтра drawer детерминированно ломает
  следующий флоу подсети (108) → AC-4 (подсеть зелёная) недостижим без фикса.
- Minor круга 2 закрыты (minor-3 гонка point/Tab — перестановкой шагов, testing-flaky
  п.42; minor-4 — комментарий; оба релевантны удалённому 30c круга 2).

## Матрица проверки круга 3

| Фокус / требование | Статус | Доказательство |
|---|---|---|
| **Полнота удаления: outline-tab-action / outline_key_tab / onFoldAtPoint / tabLabel** | ✅ | `grep` по app/ (*.{kt,xml,yaml}) — 0 совпадений; `git diff 95929fb -- OutlineScreen.kt` удаляет параметр `onFoldAtPoint`, `tabLabel`, IconButton «Tab», вызов; strings.xml: `outline_key_tab` удалён (`git diff 7aa954f` — только `outline_keyboard` добавлен) |
| **foldAtPoint остался только для keymap-пути** | ✅ | OutlineScreen.kt:1319–1323 (тело не изменилось); единственный вызов — диспетчер `onHostCommand`:1428 `"org-cycle" -> if(!dialogOpenNow) foldAtPoint()`; кнопкового вызова нет |
| **Сохранён keymap TAB** | ✅ | outlineKeymap:3246 `bind(Chord(KeyCode.TAB), Binding.Command("org-cycle"))`; остальной keymap без изменений (`git diff 7aa954f` — только +Tab); конфликтов нет (TAB не привязан elsewhere) |
| **Сохранена кнопка «⌨» (FR-G3)** | ✅ | OutlineActionRow:2250–2259 (IconButton, testTag `outline-keyboard-action`, CD «Клавиатура», глиф «⌨»); вызов 1703 `showKeyboardFromTap`; gap-tap S-058 intact |
| **Быстрая панель — только isearch (FR-G4 отменён)** | ✅ | MxCommands.kt:755 `QUICK_OUTLINE = listOfNotNull(byId(ISEARCH_FORWARD))`; `git diff 7aa954f -- MxCommands.kt` — **только комментарий** (748–754); MxQuickPanel.kt — **без diff** (байт-в-байт исходный) |
| **Стражи MxCommandsTest исходные** | ✅ | `git diff 7aa954f -- MxCommandsTest.kt` — **без diff** (байт-в-байт); QUICK_OUTLINE=1 (427–438, 499–520, 829–835, 1166) |
| **OutlineRow байт-в-байт как 7aa954f** | ✅ **подтверждено literally** | `git diff 7aa954f -- OutlineScreen.kt` — ни одного hunk в блоке OutlineRow (~2280–2680); изменения только: foldAtPoint, диспетчер org-cycle, OutlineActionRow (⌨), keymap Tab. Жесты/ellipsis/truncate/меню/персистентность не тронуты |
| **Тесты круга 3 (контрактный список)** | ✅ | `git diff 95929fb -- …RobolectricTest.kt`: `tabButton_*`→`hardwareTab_*` (3: toggles/leaf-noop/roundTrip, инъекция HARDWARE через KeyHostRegistry); `quickPanel_hasFoldAllCommands`→`quickPanel_staysIsearchOnly` (isearch displayed + пара assertDoesNotExist); `keyboardButton_raisesKeyboardViaHost`, `rowHasNoChevron` сохранены |
| **30c_outline_keyboard.yaml — только клавиатура, без мутаций свёртки** | ✅ | нет quick-panel/Tab/row-тапов; `inputText "x"` (не привязан → no-op) + `hideKeyboard` (п.25); свёртка demo.org не меняется; R-TRACE; финал — outline, IME погашен. Старый `30c_outline_fold_button.yaml` удалён (diff −142 строки) |
| **Спеки/контракт согласованы (круг 3)** | ✅ | S-036 шапка (30–37) + §17 FR-G4 ОТМЕНЁН / FR-G6 ред.3 / AC-9…12; S-032 (18–22); контракт (итог: ⌨ + аппаратный Tab, запреты «НЕ возвращать Tab/свайп-свёртку») |
| **fold_persist B1 через фильтр — детерминированность / IME-гигиена** | ⚠️ **major** | фильтр решает исходный scroll-дефект (п.43) и IME-гигиена соблюдена (inputText→hideKeyboard, п.25), **НО фильтр не очищается в конце флоу** → утечка в 108 (см. Major 5) |
| **AC-4 (тесты зелёные) / AC-5 (dogfood)** | ⚠️ не верифицировано | gradle/adb запрещены; исполнение — за primary; AC-4 блокируется Major 5 |

## Дефекты круга 3

### Major 5 — fold_persist B1: фильтр drawer не очищается → утечка в флоу 108 (детерминированный FAIL подсети)

- **Где:** `.maestro/fold_persist.yaml:154–160` (B1: `tapOn "Фильтр по имени или
  пути"` → `inputText "fold-persist-fresh"` → `hideKeyboard` → tapOn файла);
  очистка фильтра в конце флоу ОТСУТСТВУЕТ (флоу заканчивается в outline
  fold-persist-fresh.org, строки 165–170).
- **Суть:** фильтр drawer — `rememberSaveable` (FileDrawerContent.kt:106
  `var query by rememberSaveable { mutableStateOf("") }`), переживает закрытие
  drawer и границу флоу в одном процессе. `run.sh` между флоу **не перезапускает
  приложение** (цикл 422–437: только `seed_device reseed` + sleep 2; `pm clear` —
  однократный initial). Следующий флоу подсети — **108_truncate_lines** (порядок
  контракта `…,39a,fold_persist,108`): открывает drawer и делает
  `scrollUntilVisible DOWN text:"truncate\.org"` (108:45–49) **без очистки фильтра**.
  Утёкший query «fold-persist-fresh» сужает список до одного файла →
  truncate.org отфильтрован → скролл никогда его не находит → таймаут 20 с →
  **108 FAIL**. Это прямое нарушение документированного канона: testing-flaky
  **п.37** (гейт T-354) — «фильтр очищать в конце флоу (rememberSaveable — течёт
  в следующие флоу)»; флоу 30b соблюдает (30b:147–166, eraseText в конце), B1 — нет.
- **Класс:** **major** — детерминированно ломает обязательный регресс-флоу подсети
  (108), блокирует AC-4. Дефект флоу/харнесса (продукт корректен), но входит в
  ревьюируемый diff круга 3 и воспроизводится при прогоне подсети по контракту.
- **Тест-репродьюсер:** `.maestro/run.sh --device emulator-5554 --no-build --only
  00,30,30b,30c,35,36,38,39,39a,fold_persist,108` → 108 падает на
  `scrollUntilVisible truncate.org` (список отфильтрован утёкшим «fold-persist-fresh»).
  Минимально: `--only 00,fold_persist,108`. **Обоснование невозможности исполнения
  ревьюером:** `adb`/`gradlew`/`maestro` запрещены (`permission denied`); вердикт
  основан на коде (rememberSaveable + run.sh no-restart + 108 adjacent + отсутствие
  очистки) и документированном каноне п.37 (эмпирический опыт T-354).
- **Рекомендация (фикс тривиален):** очищать фильтр в конце fold_persist по канону
  30b/п.37 — открыть drawer → `tapOn id:drawer-filter` → `eraseText N` (или
  `drawer-filter-reset`, FileDrawerContent:489) → закрыть; ЛИБО (альтернатива)
  108 сам очищает фильтр перед скроллом. Предпочтительно — самоочистка fold_persist
  (как 30b), чтобы не течь и в последующие drawer-флоу полного сьюта.

### Minor 6 — Документация: п.43 не содержит правила очистки фильтра; комментарий B1 ссылается на неверный канон

- **Где:** `docs/testing-flaky.md:449–457` (новый п.43) и
  `.maestro/fold_persist.yaml:153` (комментарий «канон 00/testing-flaky п.42…»).
- **Суть:** (а) новый п.43 описывает scroll-дефект и обход фильтром, но **опускает
  обязательное правило очистки фильтра** (п.37:379–380 «фильтр очищать в конце
  флоу») — именно этот пропуск привёл к Major 5. (б) Комментарий B1 ссылается на
  «канон 00» — но флоу 00 **снял** фильтр-обход (T-302, 00:79–80 «СНЯТ; маркер
  снова „Обновить список“»); и на «п.42» — но п.42 о `selected`/containsDescendants
  семантике Compose-строк, не о drawer. Корректные ссылки: п.43 (дефект) + п.37
  (канон фильтра с очисткой) / 30b.
- **Класс:** minor (документация; косвенно способствовала Major 5).
- **Тест-репродьюсер:** не требуется (документационный). Статическая сверка:
  п.43 без пункта об очистке; 00:79–80 (фильтр снят); п.42:436–448 (selected-семантика).
- **Рекомендация:** дополнить п.43 правилом «фильтр очищать в конце флоу (п.37)»;
  исправить комментарий B1 на «канон 30b / testing-flaky п.37+п.43».

## Наблюдения круга 3 (не дефекты)

- **N10 — нет deletion-guard теста на отсутствие кнопки Tab.** `rowHasNoChevron`
  guards шеврон (`outline-fold-0`), `quickPanel_staysIsearchOnly` guards панель;
  симметричного ассерта `outline-tab-action` assertDoesNotExist нет. Удаление
  подтверждено grep/diff, но регресс-страж на возврат кнопки Tab отсутствует.
  Рекомендуется добавить (не блокирует; контрактный список тестов выполнен).
- **N11 — 30c шаг 1 retains `scrollUntilVisible DOWN demo.org`** (30c:37–41) — тот
  же класс, что п.43/п.37. В текущей подсети безопасно: предшествующий 30b
  заканчивает с очищенным фильтром → список у верха → demo.org видим. Латентная
  кросс-флоу зависимость (сломается при смене порядка/30b). Рекомендуется
  фильтр-паттерн для робастности (канон п.37). Не дефект текущей конфигурации.
- **N6/N7/N8 (круг 2) сохраняются:** доставка аппаратного Tab (фокус-траверсал
  KeyHost; тест инъектирует на уровне контроллера, минуя View — Android-доставка
  покрыта только dogfood п.3); граничные случаи Tab (Loading/пустой/кламп предка)
  без авто-теста; AC-1 «клавиши после ⌨» покрыто косвенно (inputText «x» — no-op).
  Всё не блокирует; механизм общий с протестированным S-058/S-060.
- **Байт-идентичность подтверждена** (улучшение против круга 2): `git diff 7aa954f`
  literally показал OutlineRow без изменений, MxCommands — comment-only,
  MxQuickPanel/MxCommandsTest — без diff. Оговорка круга 2 снята.

## Итог круга 3

Продуктовая часть круга 3 выполнена корректно и полно: экранная кнопка Tab и
пара глобальной свёртки удалены чисто (код/строки/тесты/флоу), «⌨» и аппаратный
Tab (keymap TAB → org-cycle → foldAtPoint) сохранены, OutlineRow байт-в-байт
исходный, MxCommands/MxQuickPanel/MxCommandsTest возвращены к исходным, жесты/
меню/ellipsis/персистентность/быстрая панель (только isearch) не сломаны. Тесты
круга 3 соответствуют контрактному списку и достаточны для продуктовых AC.

**Однако правка флоу fold_persist B1 (в составе diff) вносит Major 5:** фильтр
drawer не очищается → утечка (rememberSaveable, п.37) детерминированно ломает
флоу 108 подсети → AC-4 недостижим. Плюс Minor 6 (документация п.43/комментарий B1).

**Вердикт круга 3: FAIL** (blocker 0 / major 1 / minor 1). Для приёмки: исправить
Major 5 (очистка фильтра в конце fold_persist по канону 30b/п.37), рекомендуется
Minor 6; затем primary подтверждает AC-4 (зелёная подсеть, включая 108) и AC-5
(dogfood). Продуктовый код правок не требует — фикс только во флоу/документации.
