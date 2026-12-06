# Ревью M79–M80 — клавиатурный слой: страницы, isearch, `M-s o`, point/mark версии

**Итог: 1 blocker / 7 major / 6 minor.**

- **Дата:** 2026-12-07
- **Предмет:** диапазон `7bde79b..7adec54` (HEAD `7adec54`, дерево чистое) —
  4 коммита: `64ec408` T-311 (страницы), `b820725` T-316 (point/mark версии),
  `39803f9` T-312 (isearch), `7adec54` T-313 (`M-s o`).
- **Вход ревьюера (только это):** спеки
  [S-058](../specs/S-058-emacs-keys-all-modes.md),
  [S-059](../specs/S-059-mark-copy-yank.md); контракты задач
  [T-311](../tasks/T-311-page-scroll-all-modes.md),
  [T-316](../tasks/T-316-version-point-mark.md),
  [T-312](../tasks/T-312-isearch-all-modes.md),
  [T-313](../tasks/T-313-meta-s-occur.md); `git diff 7bde79b..7adec54`.
  История реализации автором не передавалась.
- **Ревьюер:** независимый субагент (R-REVIEW-IND), свежий контекст.
- **Метод:** статический разбор diff против FR/контрактов/запретов; для
  каждого дефекта — instrumented-репродюсер, утверждающий поведение **по
  спеке** (красный = дефект воспроизведён, зелёный после правки = закрыт).
  Тесты: `app/src/androidTest/java/com/example/andromacs/feature/review/KeysReviewReproTest.kt`.
- **Прогоны (эмулятор `emulator-5554`, AVD «andromacs_test», Android 15):**

  | Что | Команда | Результат |
  |---|---|---|
  | Репродюсеры | `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.review.KeysReviewReproTest` | **19 тестов: 16 падений (репродюсеры D-1…D-14), 3 зелёных** (`control_*` — опорные точки, проверка самого метода измерения) |
  | JVM диапазона | `./gradlew :app:testDebugUnitTest --tests "*MetaPrefix*" --tests "*PageScroll*" --tests "*VersionCursor*" --tests "*AgendaRowSearch*" --tests "*EmacsScreenKey*" --tests "*MxCommands*"` | 91/91 зелёные (7 + 13 + 14 + 4 + 10 + 43) |

  «Зелёные» классы автора (`VersionViewScreenTest`, `OccurScreenTest`,
  `AgendaCursorFocusTest`) не перегонялись — взяты как опорные. Продуктовый
  код не менялся; правок в `.maestro` нет.

## Что проверено и претензий не имеет

| Вопрос | Результат |
|---|---|
| Приватность (S-058 §9, S-059 §9) | В diff добавлены только `ui.<screen>.key command/source`, `ui.mx.open`, `ui.mx.command id/target`, `ui.*.find_close/search_close`. Ни запроса поиска, ни текста снимка/строк в журнал не попадает (вычитаны все `AppLog.event` диапазона). |
| Урок T-310 (`focusable()`-корень) | В диапазоне `focusable(` не добавлен ни на одном read-only экране; экранного `BackHandler` нет. |
| Системный «Назад» (новые панели) | `findPanelOpen` скоуплен в `BackSignals` на `Agenda`/`VersionView` (`AppRoot.kt:644-646`), `CloseFindPanel` идёт раньше `HandledByScreen`; смена `top` закрывает панель (`AppRoot.kt:413`). По коду корректно; instrumented Back-теста на новые панели в диапазоне нет (см. замечания). |
| `MetaPrefix` (T-313) | Переходы None→MetaS→вторая клавиша, поглощение «undefined key», таймаут 2 с (граница включительно), перевзвод — логика корректна; в хосте префикс сбрасывается открытием панели/диалога. |
| `PageScroll` (чистая арифметика) | `pageRows` (min 1), `rowsDistancePx` (заголовки не крадут перекрытие), `textDistancePx`, `clampIndex` — соответствуют контракту T-311 п.1–2, п.4. ScrollState-путь (`originPx`) держит верхний край на целой строке — `control_version_afterPage_theTopLineIsWhole` (срез ≤ 1 px на 5 страницах). |
| Stale captures в диспетчере клавиш | Хост читает `onKey`/`surfaceKeys`/`onMetaSOccur`/`panel`/`dialog` через `rememberUpdatedState` — устаревших захватов в обработчиках клавиш нет. (Исключение — корутина `pageCursor`, см. D-12.) |
| Версия: смена снимка | `cursor`/`touchSelection` ключованы по `text` (`FileVersionsScreen.kt:385-387`) — регион не переживает смену снимка (S-059 §6). |
| Версия: read-only | `C-y`/`M-y` инертны с баннером, текст не меняется (S-059 FR-5/FR-7); `C-SPC`/`M-w`/движение — как в редакторе; пустой регион не копируется (§8). |
| Палитры SEARCH/VERSION | Только isearch + буферные команды, без org/`occur` (`MxCommands.forSearch/forVersion`); `Alt+x` не вставляет `x`. |
| `resolve` | Чистый O(1), физическая клавиша + символьный fallback; страницы/M-x глушатся при открытой панели, `C-s`/`C-r`/`C-g` — экранные (FR-7). |

## Таблица дефектов

| ID | Класс | Где | Что не так | Ожидание | Репродюсер → прогон | Рекомендация |
|---|---|---|---|---|---|---|
| **D-8** | **blocker** | `feature/versions/FileVersionsScreen.kt:828-893` (`readOnly = true`), `:750` | Тап по снимку не поднимает экранную клавиатуру: read-only поле её не запрашивает, `emacsHost.showKeyboard()` на экране не вызывается нигде; скрытый IME-держатель — 1 dp, тапом недостижим | S-058 FR-2 («клавиатура в read-only показывается по тапу по контенту»), §7; T-316 dogfood 2–6 | `d8_version_tapOnTheSnapshot_raisesTheOnScreenKeyboard` → **FAIL** (`mInputShown=false`); опорный `control_version_hiddenImeField_raisesTheOnScreenKeyboard` → PASS | Тап по снимку → `emacsHost.showKeyboard()` (жест на Initial-pass поверх поля либо ветка тапа в `onValueChange`); после `C-g`/закрытия панели возвращать фокус держателю |
| **D-1** | major | `FileVersionsScreen.kt:933-937` | `M-x isearch-forward` в палитре версии — мёртвая команда: `when (command.id)` обрабатывает только три буферные, панель не открывается (журнал `ui.mx.command` пишется) | T-316 п.6 («палитра версии: isearch + буферные команды»); S-058 FR-8 | `d1_version_mxIsearchForward_opensTheFindPanel` → **FAIL** (панель не открылась) | `MxCommands.ISEARCH_FORWARD -> onOpenFindPanel()` |
| **D-2** | major | `feature/outline/OutlineScreen.kt:1150-1157` | `C-s`/`C-r` при открытой панели «Найти» только вызывают `onOpenFindPanel()` — матчи не листаются (в `*Occur*`/`*Clocktable*` stepping есть) | S-058 FR-5, §8; T-312 п.1, AC-2, dogfood 6 | `d2_outline_ctrlS_withOpenFindPanel_stepsToTheNextMatch_ctrlR_back` → **FAIL** (после повторного `C-s` счётчик остался `1/2`) | Поднять индекс текущего матча из `OutlineContent` в `OutlineScreen` и stepper по образцу `OccurScreen.kt:381-392` |
| **D-3** | major | `feature/search/SearchScreen.kt:171` (`panelOpen = false`), `:197-207`; `ui/keys/EmacsKeyboardHost.kt:181-194` | Слой слушает корень (T-316) — `C-v`/`M-v` при фокусе в поле запроса перехватываются как страница: список едет, вставка глотается. Регрессия T-316 (до неё слушатель стоял на скрытом поле) | S-058 FR-7, §8 («`C-v` в поле запроса — системная вставка»); T-311 п.5, dogfood 6 | `d3_search_ctrlV_inTheQueryField_isPaste_notPage` → **FAIL** (список 3521 → 7521 px, вставки нет); опорный `control_outline_ctrlV_inFindInput_pastes` → PASS (вставка в тестовом хосте работает) | `panelOpen` = «фокус в поле запроса» (`onFocusChanged`); убрать устаревший комментарий `SearchScreen.kt:197-199` |
| **D-4** | major | `feature/agenda/AgendaScreen.kt:1291-1298` (`dialogOpenNow` `:829-831` без `findPanelOpen`) | На аппаратной клавиатуре `f`/`b` в поле isearch листают неделю (проверка `NEXT_WEEK` стоит раньше `keysBlocked`), буква в запрос не попадает | S-058 FR-7; цель §2 (одинаковая семантика с аппаратной клавиатурой) | `d4_agenda_isearch_hardwareLetter_inTheSearchField_typesInsteadOfSwitchingWeeks` → **FAIL** (в поле `''`, nextWeek=1, prevWeek=1) | `keysBlocked`/`findPanelOpen` — до веток недели |
| **D-9** | major | `ui/keys/PageScroll.kt:147-152` | `snapPageEdge` доводит первую строку до `viewportStartOffset = −contentPadding.top`, т.е. ставит её верх на 8 dp **выше** видимого края: после каждой страницы первая строка срезана на contentPadding | T-311 п.3 («доводится до границы первой видимой строки»), dogfood 3; S-058 FR-3 | `d9_outline_afterPage_theTopRowIsNotCut` → **FAIL** (на всех 6 страницах `offset = −21 px`, `firstVisibleItemScrollOffset = 21 px`) | Доводить до края списка: `cut = -first.offset` (а не `viewportStartOffset - offset`) |
| **D-10** | major | `ui/keys/EmacsKeyboardHost.kt:170-194`, `:117-120` | Аппаратные клавиши на read-only экранах работают только после тапа (корень не focusable, слушатель — вдоль пути фокуса) и снова умирают после `C-g` (`clearFocus`) и закрытия панели — до следующего тапа | S-058 FR-2 («каждая из семи поверхностей имеет focusable-корень»), цель §2, AC-5 (dogfood на физической) | `d10_outline_hardwareCtrlV_beforeAnyTap_scrollsTheList` → **FAIL** (`firstVisibleItemIndex=0`); `d10_outline_hardwareCtrlS_afterCtrlG_reopensThePanel` → **FAIL** | Требует решения владельца: либо правка FR-2, либо фокус скрытого IME-поля при аппаратной клавиатуре без `show()` (паттерн повестки `hardwareKeyboard`) + возврат фокуса держателю после `C-g`/закрытия панели — без `focusable()`-корня |
| **D-14** | major | `OutlineScreen.kt:1150-1157`, `feature/clocktable/ClocktableScreen.kt:249-260`, `feature/occur/OccurScreen.kt:381-392` | После `C-s` фокус остаётся в скрытом IME-держателе: набранный сразу запрос (IME-коммит или аппаратная буква) поглощается и пропадает, пока пользователь не тапнет поле панели. В повестке и на версии фокус полю отдаётся | S-058 §4.2, FR-5; T-312 п.1, dogfood 6 | `d14_outline_ctrlS_typingRightAfterGoesIntoTheFindQuery` → **FAIL** (фокус в скрытом поле, счётчик `0/0`); `d14_clocktable_ctrlS_typingRightAfterGoesIntoTheFindQuery` → **FAIL** (запрос пуст). `*Occur*` — тот же код (`FocusRequester` в файле нет), отдельно не гонялся | `FocusRequester` поля панели + `requestFocus()`/`show()` при открытии по клавише (как `AgendaScreen.kt:1042-1049`) |
| D-5 | minor | `AgendaScreen.kt:1272-1281`, `:889-906` | `Alt+x` при открытой панели isearch открывает палитру; после её закрытия фокус получает скрытый IME-держатель, а не поле поиска | S-058 FR-4 («при открытой панели инертен»), FR-7 | `d5_agenda_isearch_altX_isInert_andTheSearchFieldKeepsFocus` → **FAIL** | Инертность по `findPanelOpen`; эффект возврата фокуса не должен отдавать его держателю поверх открытой панели |
| D-6 | minor | `feature/editor/EditorScreen.kt:2408-2428` (раньше владения панелью `:2443-2448`) | Префикс `M-s` разбирается до проверки «фокус у поля редактора»: в поле панели «Найти» `M-s o` открывает occur поверх панели, прочий символ глотается; открытие панели префикс не сбрасывает | T-313 п.3–4 и «Запреты»: «`M-s` в полях ввода панелей не перехватывается» | `d6_editor_metaS_isNotInterceptedInTheFindPanelField` → **FAIL** (диалог occur открыт из поля панели) | Разбирать префикс только при `editorFieldFocused`; `metaPrefix.reset()` при открытии панели/диалога |
| D-7 | minor | `AgendaScreen.kt:999-1008`, `:1036` | `C-r`, открывший панель, журналируется как `isearch-forward`; у M-x-входа `source=mx` вне объявленного набора | S-058 NFR (`command=<имя>`, `source=hardware\|ime\|key`); T-312 п.4 | `d7_agenda_isearch_ctrlR_atClosedPanel_isJournalledAsBackward` → **FAIL** (`isearch-[for]ward`) | Передать `forward` в `openIsearch`; для M-x — установленный source |
| D-11 | minor | `AgendaScreen.kt:857-871` vs `:1042-1049` | Стартовый цикл подъёма клавиатуры (6 × 120 мс) не знает о панели: `C-s` в первые ~0.7 с после входа открывает панель, а цикл перебивает фокус поля поиска скрытым держателем | T-312 п.1 («панель принимает запрос»), п.2 | `d11_agenda_isearch_ctrlSRightAfterEntry_keepsFocusInTheSearchField` → **FAIL** (фокус в скрытом IME-поле) | `if (dialogOpenNow \|\| findPanelOpen) return@LaunchedEffect` в цикле |
| D-12 | minor | `AgendaScreen.kt:1081-1099` | Корутина `pageCursor` захватывает `items = currentLayoutItems` **до** анимации; комментарий обещает чтение «на момент конца анимации». Если список перезагрузился во время страницы, прижатие идёт по старым ординалам — курсор прыгает на число вставленных строк ниже первой видимой | R-DISCIPLINE (лямбды/корутины без устаревшего состояния); T-311 п.4 | `d12_agenda_page_listReloadedDuringThePageAnimation_clampsAgainstTheNewList` → **FAIL** (ожидалась строка 47, факт 77 — ровно +30 вставленных) | Читать `currentLayoutItems` после `animateScrollPage` |
| D-13 | minor | `AgendaScreen.kt:969-982`, `AgendaViewModel.kt:638-643` | Прыжок isearch (`setCursor`) не снимает mark: активный регион растягивается до матча и остаётся активным после Enter | S-059 FR-2 («тап/набор… снимают»); Emacs деактивирует mark по завершении isearch | `d13_agenda_isearch_deactivatesTheMarkWhenAccepted` → **FAIL** (mark остался на первой строке, курсор — на матче) | `onClearMark()` при открытии isearch/прыжке |

## Blocker

### D-8. Тап по снимку версии не поднимает экранную клавиатуру — клавиши снимка на телефоне недостижимы

- **Где:** `FileVersionsScreen.kt:828-893` — снимок это `BasicTextField(readOnly = true)`;
  `emacsHost.showKeyboard()` в файле не вызывается ни разу (grep по `app/src/main`:
  callers только в outline/occur/clocktable/поиске); скрытый держатель `emacs-ime-field`
  — 1 dp (`:750`), жеста «тап → клавиатура» на экране нет.
- **Что не так:** Compose read-only поле не открывает input-сессию и не запрашивает IME.
  Тап по тексту двигает point и всё. На устройстве без физической клавиатуры нет способа
  вызвать клавиатуру → `C-SPC`/`M-w`/`C-v`/`Alt+x` на снимке набрать нечем. Тесты T-316
  зелёные только потому, что `focusScreenKeys()` фокусирует 1 dp-поле напрямую.
- **Почему блокер:** весь смысл T-316 (S-059 FR-8) — клавиатура на снимке; dogfood 3–6
  на телефоне невыполнимы. Нарушен прямой пункт FR-2.
- **Репро/доказательство:** `d8_version_tapOnTheSnapshot_raisesTheOnScreenKeyboard` —
  `dumpsys input_method` после тапа по `version-view`: `mInputShown=false`. Опорный
  тест `control_version_hiddenImeField_raisesTheOnScreenKeyboard` (фокус скрытого поля
  через `focusScreenKeys()`) даёт `mInputShown=true` — метод измерения верен.
- **Исправление:** жест на Initial-pass поверх поля (или ветка «тап» в `onValueChange`)
  → `emacsHost.showKeyboard()`; после `C-g`/закрытия мини-панели возвращать фокус
  держателю. Проверка: тест D-8 зелёный.

## Major — пояснения

### D-9. Страница списка срезает первую строку на contentPadding

- `snapPageEdge`: `cut = viewportStartOffset - first.offset`. У `LazyList`
  `viewportStartOffset = -contentPadding.top` (outline: −21 px при 420 dpi = 8 dp), значит
  доводка останавливается, когда первая строка начинается на 8 dp **выше** верхнего края
  списка (список клипует по своим границам). Измерено: `first=#9 offset=-21px …` на всех
  шести страницах; `firstVisibleItemScrollOffset = 21 px`.
- Эффект: у строки outline верхний отступ 8 dp — текст прилипает к кромке, линия
  разделителя пропадает; в списках с меньшим отступом режутся глифы. Та же функция
  обслуживает `*Occur*`, поиск и повестку.
- Честно о повестке: детерминированный репродюсер построить не удалось. При строках
  равной высоты (одна строка, шаг 52,5 px) и заголовке 31 px приземление само оказывается
  выровненным (срез 0); срез появляется, когда приземление уходит ниже −8 dp (после
  тач-прокрутки, при иной высоте заголовка, в виде «Даты» на часовых линиях). Код
  доводки общий — правка одна на все списки.
- Fix: доводить до края списка (`first.offset == 0`), тест D-9 (outline) станет зелёным.

### D-10. Аппаратная клавиатура на read-only экранах: только после тапа и до первого `C-g`

- Следствие урока T-310: корень не `focusable()`, слушатель — вдоль пути фокуса.
  До тапа ни один узел экрана не в фокусе → событий нет; после `C-g`
  (`hideKeyboard()` = `clearFocus`) и после закрытия панели — снова нет.
- Для устройства с физической клавиатурой это значит: все `C-v`/`C-s`/`Alt+x` мертвы,
  пока не тапнешь по списку (а тап поднимает ещё и экранную клавиатуру — `showKeyboard()`
  вызывает `show()` безусловно), и умирают снова после каждого `C-g`.
- Спека (FR-2) требует focusable-корень; урок T-310 его запрещает. Нужно решение
  владельца: (а) поправить FR-2 («аппаратные клавиши — после тапа»), или (б) чинить без
  регрессии «Назад»: при `hardKeyboardHidden == NO` фокусировать скрытое IME-поле на
  входе без `show()` (так повестка делает с `hardwareKeyboard`) и возвращать ему фокус
  после `C-g`/закрытия панели. Вариант (б) закрывает и половину D-8.

### D-14. После `C-s` набранный запрос пропадает (outline, `*Occur*`, `*Clocktable*`)

- `onOpenFindPanel()` открывает панель, но фокус остаётся в скрытом IME-держателе;
  его коммиты очищаются и раскидываются в `handle()`, где при открытой панели всё
  глушится. На аппаратной клавиатуре буквы уходят туда же. Существующие тесты класса
  (`performTextInput` по тегу поля) фокус не требуют — поэтому зелёные.
- В повестке и на версии автор это сделал явно (`LaunchedEffect(findPanelOpen) {
  searchFocus.requestFocus(); keyboard?.show() }`) — здесь нужен тот же паттерн.
- Вне диапазона, того же класса: в редакторе `C-s` тоже не фокусирует поле «Найти»
  (S-047/T-254) — в замечаниях ниже.

## Minor — пояснения

- **D-5.** `Alt+x` проверяет только `dialogOpenNow` (без `findPanelOpen`), палитра
  открывается поверх isearch. После её закрытия `LaunchedEffect(dialogOpen)` отдаёт
  фокус `imeFocus` — скрытому держателю команд повестки; поле поиска фокус теряет
  (тест: `фокус у поля поиска=false, у скрытого IME-поля=true`).
- **D-6.** Блок `M-s` стоит до `allowed = editorFieldFocused || …`: в поле панели
  `M-s o` вызывает `onOccur()` (диалог поверх панели), `M-s x` глотает символ. Прямое
  нарушение «Запреты (соблюдены)» T-313.
- **D-7.** `openIsearch(source)` всегда пишет `isearch-forward`, в т.ч. для `C-r`;
  `source=mx` не входит в набор NFR.
- **D-11.** Воспроизводится на эмуляторе детерминированно: `C-s` сразу после входа →
  после цикла подъёма фокус у `agenda-ime-field`, набранный запрос уходит в команды
  повестки, а не в поле.
- **D-12.** В тесте список перезагружается на 120-м мс анимации (пауза тестовых часов):
  курсор должен прижаться к первой видимой строке нового списка (47), фактически — 77
  (+30 строк, ровно число вставленных). В жизни окно — `t` → refresh → сразу `C-v`.
- **D-13.** `C-SPC` на первой строке → isearch → Enter: mark остаётся активным, регион
  подсвечен до матча; `M-w` после этого скопирует чужой диапазон.

## Замечания без дефекта (стиль/долг)

1. `SearchScreen.kt:197-199` — комментарий «клавиши слушает скрытый IME-хост, а не
   поле» ложен с T-316 (слушатель на корне); убрать вместе с D-3.
2. `ui/keys/EmacsScreenKey.kt:151-169` — `isScreenLevelAtPanel`/`requiresContentFocus`
   используются только тестами; докстринг `resolve` обещает «`C-s`/`C-r`/`C-g` остаются
   экранными при диалоге», код возвращает `null` при `dialogOpen` (на практике
   диалоги — отдельные окна, не проявляется).
3. `LaunchedEffect(emacsHost) { emacsHostRef = emacsHost }` (четыре экрана)
   перезапускается на каждой рекомпозиции — хост не `remember`-ится. Дёшево, но шумно.
4. Дубли: `versionCellAdvance` (`FileVersionsScreen.kt:1063-1070`) = `cellAdvance`
   редактора; импорты `mutableIntStateOf` ×2 (`EditorScreen.kt:46-47`),
   `HorizontalDivider` ×2 (`FileVersionsScreen.kt:27,30`).
5. Панель «Найти» `*Clocktable*` не hoisted — системный «Назад» её не закрывает
   (унаследовано от S-052/T-243; «единый диспетчер» не единый).
6. Instrumented Back-теста на новые панели (повестка, версия) в диапазоне нет —
   «Найдено при старте» п.2 T-312 подкреплено только проводкой.
7. Версия: `findMatches` пересчитывается по всему снимку на каждый ввод символа в
   главном потоке (`remember(text, findQuery)`), бюджета нет; после `C-g`/Enter point не
   переходит на матч, окно остаётся у матча — курсор-блок может быть за экраном.
8. P-003 §3.4 для версии: «`C-g` — закрыть панель, **вернуть позицию**»; контракт T-312
   п.3 и код позицию не возвращают, S-058 FR-5 это не оговаривает — сверить
   предложение, контракт и код.
9. Редактор: `C-s` тоже не фокусирует поле «Найти» (до диапазона, S-047/T-254) —
   тот же класс, что D-14.
10. Повестка `runSearch`: корпус берётся из VM (`rowTexts`), а ключи строк — из
    композиции (`currentLayoutItems`); на кадр ординалы могут разойтись (`getOrNull`
    страхует от падения, не от прыжка на соседнюю строку).
11. Заявления в task-файлах, которые перестанут быть верными до исправлений:
    T-312 AC-2 («повтор листает … outline»), T-313 «Запреты (соблюдены)», T-316 п.6
    (isearch в палитре версии) — после правок обновить статусы.
12. Среда: `connectedDebugAndroidTest` стирает пакет на эмуляторе
    (testing-flaky п.14) — после прогонов ревью на `emulator-5554` выбор SAF-папки
    сброшен; перед Maestro нужен `00_setup_folder`/пикер. Эмулятор и gradle-демоны
    не останавливались (free ≈ 53 %).

## Вердикт

**Закрывать пакет без исправлений нельзя.**

Блокирует:

- **D-8 (blocker)** — на телефоне клавиатура на снимке версии недостижима: T-316
  фактически не работает без физической клавиатуры.
- **D-1, D-2, D-3, D-4, D-9, D-10, D-14 (major)** — мёртвая команда палитры версии;
  isearch в outline не листает и не принимает запрос; `C-v` в поле поиска глотает
  вставку; `f`/`b` в поле isearch повестки листают неделю; первая строка после
  страницы срезана; аппаратная клавиатура на read-only экранах мертва без тапа.

Порядок после правок: прогнать `KeysReviewReproTest` (все 19 зелёные), затем классы
автора (`VersionViewScreenTest`, `OccurScreenTest`, `AgendaCursorFocusTest`,
`OutlineScreenTest`, `SearchScreenTest`, `ClocktableScreenTest`, `EditorScreenTest`) и
снять dogfood на Unexpected Keyboard и физической клавиатуре. По D-10 нужно решение
владельца до начала круга. Прецедент по форме отчёта — [T-317-review.md](T-317-review.md).

## Разбор дефектов (primary, 2026-12-07)

Все исправления — коммит `fix(keys)` круга 2; репродюсеры остаются в сьюте
(`KeysReviewReproTest`: 18 зелёных + 1 выключен до решения OQ-055).

| ID | Статус | Что сделано |
|---|---|---|
| D-8 | **исправлен** | Тап по снимку ставит point и поднимает экранную клавиатуру (фокус — скрытому держателю); после закрытия мини-панели фокус возвращается держателю. |
| D-1 | **исправлен** | `M-x isearch-forward` палитры версии открывает мини-панель. |
| D-2 | **исправлен** | Индекс текущего матча outline поднят в экран: `C-s`/`C-r` при открытой панели листают матчи с заворотом. Форма двух ассертов теста поправлена (`assertTextEquals` принимает только ожидаемые тексты). |
| D-3 | **исправлен** | Экран поиска: `panelOpen` хоста = «фокус в поле запроса» — `C-v`/`M-v` в поле снова системная вставка; устаревший комментарий убран. |
| D-4 | **исправлен** | Панель isearch повестки владеет клавиатурой наравне с диалогом: `f`/`b` и `Alt+x` инертны, пока она открыта. |
| D-5 | **исправлен** | `Alt+x` при открытой панели инертен; закрытие палитры не отбирает фокус у поля поиска. |
| D-6 | **исправлен** | Префикс `M-s` в редакторе разбирается только при фокусе у поля редактора; открытие панели сбрасывает префикс. |
| D-7 | **исправлен** | `C-r`, открывший панель, журналируется `isearch-backward`; вход M-x — `source=key`. |
| D-9 | **не дефект** (ложный положительный) | Верхний видимый край `LazyColumn` — `viewportStartOffset` (он равен `−contentPadding.top`: контент в зоне верхнего отступа остаётся видимым — документация `LazyListLayoutInfo`). Исходная доводка ставила первую строку точно на этот край, то есть строка была целой; «срез 21 px» в отчёте — измерение от `offset 0` (позиция первой строки списка у начала, а не край). Попытка доводить до `offset 0` проверена и откачена: она оставляет над первой целой строкой 8 dp «хвоста» предыдущей. Инвариант теста исправлен на `first.offset ≥ viewportStartOffset`. |
| D-10 | **исправлен частично — ждёт решения владельца ([OQ-055](../OPEN-QUESTIONS.md))** | С подключённой аппаратной клавиатурой скрытый держатель получает фокус на входе (без `show()`); после `C-g` и закрытия панели фокус возвращается ему — клавиши больше не «умирают». Осталось: клавиши до первого тапа на устройстве без аппаратной клавиатуры — конфликт FR-2 («focusable-корень») с уроком T-310 (корень перехватывает системный «Назад»); без решения владельца не делается, тест выключен с пометкой OQ-055. |
| D-11 | **исправлен** | Стартовый цикл подъёма клавиатуры читает актуальное значение `findPanelOpen` (`rememberUpdatedState`) и останавливается при открытой панели. |
| D-12 | **исправлен** | `pageCursor` читает список после анимации, прижатие — по новым ординалам. |
| D-13 | **исправлен** | Переход isearch снимает mark (как тап). |
| D-14 | **исправлен** | `C-s`/`C-r` на outline, `*Occur*`, `*Clocktable*` отдают фокус полю панели — набранный сразу запрос попадает в него. Открытие тапом (M-x, правая панель) фокус не навязывает — прежнее поведение без экранной клавиатуры сохранено. |

Прогон после правок: `KeysReviewReproTest` 18/18 (+1 `@Ignore` OQ-055);
затронутые классы зелёные — `EditorScreenTest`, `OutlineScreenTest`,
`OccurScreenTest`, `ClocktableScreenTest`, `SearchScreenTest`,
`VersionViewScreenTest`, `BufferDrawerFlowTest`, `AgendaScreenTest`,
`AgendaCursorFocusTest`, `AgendaFocusRestorationTest`; unit `:app` 1269/0.

