# Ревью R-REVIEW-IND — T-360: клавиатура возвращается после planning-picker

- **Дата:** 2026-12-10
- **Ревьюер:** независимый (свежий контекст), R-REVIEW-IND (docs/15).
- **Вход:** спека [S-062](../specs/S-062-agenda-keymap-parity.md) (FR-1/FR-5, §8),
  task-контракт [T-360](../tasks/T-360-agenda-picker-keyboard-restore.md),
  смежные контракты [T-357 § Dogfood](../tasks/T-357-m84-gate.md), Back-гейт T-328;
  `git diff` рабочего дерева (незакоммиченные правки). История реализации и
  объяснения автора НЕ использовались.
- **Диапазон diff:** `AgendaScreen.kt` (+23/−2), `AgendaScreenTest.kt` (+71),
  новый `docs/tasks/T-360-…md`. `git diff --stat` подтверждает: иных изменённых
  файлов нет.

## Итог

**0 blocker / 0 major / 2 minor.**

Правка корректно устраняет корень dogfood-дефекта и не нарушает Back-гейт T-328,
read-only-инвариант и смежные focus/IME-пути. Запреты контракта соблюдены.
Две minor-находки — покрытие AC-1 для `d` и асимметрия защиты первого вызова
`showKeyboard()`; обе не блокируют закрытие.

> **Ограничение верификации.** В сессии ревьюера shell-команды ограничены
> (доступны только `git diff`/`git log`; `echo`, `git status`, `./gradlew`,
> эмулятор — отклонены). Независимый прогон instrumented/Maestro и мутационный
> контроль «красный→зелёный» выполнить НЕ удалось. Верификация ниже —
> аналитическая (чтение кода + механика IME/окон). Пункты AC-2/AC-3, требующие
> зелёного прогона, подтверждены reasoning'ом, но должны быть закрыты primary
> через R-INSTR/R-RERUN перед коммитом.

## 1. Соответствие AC и спеке

### AC-1 — клавиатура возвращается после OK/Отмена; Back-гейт цел
- **Механизм фикса (подтверждён).** Restore-ветка `LaunchedEffect(dialogOpen)`
  (`AgendaScreen.kt:1104-1126`) теперь:
  1. `view.showKeyboard()` ДО `requestFocus()` — взводит `wantsSoftInput=true`
     (`KeyHostView.kt:49-52`). Это ключевое: при возврате фокуса IMM перевязывает
     хост и зовёт `onCreateInputConnection`; отложенный hide постится ТОЛЬКО при
     `!wantsSoftInput` (`KeyHostView.kt:132-136`). Взвод до фокуса → отложенный
     hide НЕ постится → подъём не гасится. Insets-наблюдатель KeyHost также
     гасит лишь НЕЗАПРОШЕННЫЕ подъёмы — `wantsSoftInput=true` защищает и от него.
  2. Ретраи `showKeyboard()` по результату (`repeat(6)`, `delay(120)`, стоп на
     первом `true`) — покрывают асинхронный возврат фокуса окна: picker —
     `DatePickerDialog` (`AgendaScreen.kt:1829`), отдельное окно, ранний
     `showSoftInput` отклоняется (`false`). Паттерн идентичен стартовому циклу
     T-328 (`AgendaScreen.kt:1061-1067`).
- **Back-гейт T-328 НЕ сломан.** `dialogOpen`-ветка (hide/clearFocus при
  открытии, `AgendaScreen.kt:1089-1102`) diff'ом НЕ тронута. Первый Back при
  открытом picker по-прежнему закрывает picker (IME-связь хоста погашена,
  Back доходит до диспетчера ADR-0019). Поведение открытия не менялось.
- **FR-5/§8 (отмена — no-op).** Тест `…Cancel` ассертит `writes==0` и
  неизменность буфера не проверяет напрямую, но `schedule_cancelIsNoOp`
  (существующий) покрывает no-op буфера; новый тест добавляет возврат клавиатуры.
  Read-only-инвариант (FR-3) не затронут — правка чисто в IME-слое.

### AC-2 — красный ДО, зелёный ПОСЛЕ (мутационный контроль)
- **Аналитически контроль ВАЛИДЕН и детерминирован** (не зависит от гонки фокуса
  окна). Старый код: `requestFocus()` → `onCreateInputConnection` при
  `wantsSoftInput=false` (hideKeyboard при открытии picker сбросил флаг) →
  постится отложенный hide → `showKeyboard()` взводит флаг и поднимает IME →
  отложенный hide (постится именно чтобы пережить установление сессии,
  `KeyHostView.kt:125-131`) принимается и гасит клавиатуру → `mInputShown=false`
  → тест КРАСНЫЙ. Новый код взводит флаг ДО фокуса → отложенный hide не
  постится → ЗЕЛЁНЫЙ. Ложно-зелёного пути нет: после OK клавиатуру поднимает
  ТОЛЬКО restore-ветка (picker-open её погасил), прочие эффекты
  (`state.groups`-эффект, `listVisible`-эффект) лишь `requestFocus`, не `show`.
- **Не подтверждено прогоном** (см. ограничение). Primary обязан прогнать оба
  теста на эмуляторе и зафиксировать red→green (мутация: вернуть старый порядок
  `requestFocus`→`showKeyboard` без взвода флага → тесты должны покраснеть).

### AC-3 — смежные focus/IME-тесты зелёные
- **Аналитически сохранены.** `AgendaFocusRestorationTest`
  (`focusReturnsAfterTheMxSheetCloses`, `focusReturnsAfterTheFilterPanelCloses`,
  `tagFilterKeepsTheKeyboardAfterClosingThePanel`) ассертят ФОКУС хоста после
  закрытия — restore по-прежнему зовёт `requestFocus()`. Подъём IME после
  закрытия панели не ломает ассерты (они про фокус, не про скрытость), `@After
  closeSoftKeyboard` гасит системный ресурс. `performImeText("f")` идёт через
  `offerCommit` напрямую — от видимости клавиатуры не зависит.
- **T-292 «не поднимать после ручного скрытия» — сохранён.** Цикл останавливается
  на ПЕРВОМ принятом запросе (`true`); после принятия повторных `show` нет →
  ручное скрытие после restore не перебивается. Пока `showSoftInput` возвращает
  `false` (отклонён), клавиатура НЕ показана — скрывать вручную нечего, цикл не
  может «поднять скрытое». Для filterPanel/mxSheet (окно уже в фокусе) первый
  `show` принимается сразу → цикл выходит на итерации 0, поведение ≈ прежнему
  одиночному запросу. Регресса нет.
- **Не подтверждено прогоном** (см. ограничение).

## 2. Регрессии смежных путей (restore-ветка ОБЩАЯ)

Restore-ветка общая для `mxSheet`/`filterPanel`/`planningTarget`/`fileDrawer`
(`dialogOpenNow`, `AgendaScreen.kt:1027-1029`). Анализ:
- **mxSheet / filterPanel / fileDrawer** — окно повестки уже в фокусе (панели в
  том же окне, не отдельные Dialog-окна), первый `showKeyboard()` принимается →
  цикл выходит сразу. Поведение эквивалентно прежнему одиночному `show`.
  `fileDrawer` (T-302) гасится при открытии `dialogOpen`-веткой (не тронута);
  restore поднимает после закрытия — как и прежде, плюс страховка ретраями.
- **isearch (`findPanelOpen`)** — restore-ветка требует `!findPanelOpen`
  (`AgendaScreen.kt:1104`); при открытой isearch-панели управление уходит в
  `findPanelOpen -> Unit` (фокус у поля панели, ревью D-5). Не затронуто.
- **Гонки/корректность:**
  - Guard `dialogOpenNow || findPanelNow` читает живые значения
    (`rememberUpdatedState`) перед каждой итерацией → повторное открытие
    диалога/панели во время ретраев останавливает цикл, фокус поля панели не
    отбирается. Первая безусловная пара `showKeyboard`+`requestFocus` исполняется
    только при `dialogOpen==false` (все панели закрыты) — поверх панели не
    поднимает.
  - **Утечки корутины при смене экрана НЕТ.** `LaunchedEffect` привязан к
    композиции; при уходе экрана он отменяется, `delay(120)` — cancellable.
    `DisposableEffect` KeyHost (`KeyHost.kt:307-318`) на dispose гасит фокус и
    обнуляет `controller.view`; захваченный локальный `view` при отцеплении
    `showSoftInput` вернёт `false` (обёрнут в `runCatching`) → цикл выйдет по
    отмене. Краша/утечки нет.
  - `return@LaunchedEffect` внутри inline `repeat` — нелокальный возврат из
    всего эффекта, корректно.

## 3. Тесты и helper

- **Покрытие OK и Отмена — есть** (`…AfterPickerConfirm`, `…AfterPickerCancel`).
  Оба взводят клавиатуру (`raiseHostKeyboard`), ассертят `mInputShown=true` ДО
  picker, открывают picker клавишей `s`, закрывают (OK/Отмена), ждут restore
  (`advanceTimeBy(2000)` покрывает 6×120=720мс ретраев + `sleep(1500)` на
  асинхронный системный показ) и ассертят `mInputShown=true`. Отмена дополнительно
  ассертит `writes==0`.
- **`imeShown()` корректен** — `dumpsys input_method`, первая строка
  `mInputShown=`, trim; fallback `mInputShown=<no line>` (ассерт упадёт с
  диагностикой, не false-green). Helper — дословная копия санкционированного
  паттерна `KeysReviewReproTest.kt:162-168`. `mInputShown` отражает IME текущего
  фокус-окна (после закрытия picker — хост повестки), поле валидное.
- **`raiseHostKeyboard()`** — `requestFocus`+`showKeyboard` с `check(true)`,
  паузы достаточные; `KeyHostRegistry.current()`/`.view` доступны (internal в
  том же модуле). Это setup-хелпер, не часть фикса.
- **Ложно-зелёного пути не выявлено** (см. AC-2): зелёный требует именно
  работающего restore.

## 4. Запреты контракта — соблюдены

- `KeyHostView.kt`, `KeyHost.kt`, Back-диспетчер, другие поверхности,
  seed-фикстуры, wire-контракты/спеки — diff'ом НЕ тронуты (`git diff --stat`:
  только `AgendaScreen.kt` + `AgendaScreenTest.kt`).
- `dialogOpen`-ветка (hide/clearFocus при открытии) не менялась — Back-гейт
  T-328 санкционирован и цел.
- Соседний код «заодно» не рефакторился (R-DISCIPLINE): правка локализована в
  restore-ветке; добавлены 2 теста + 2 helper'а в тест-файле.
- Seed-фикстуры и count-ожидания флоу не менялись.

## Находки

### m-1 (minor) — AC-1: нет регресс-теста возврата клавиатуры для `d` (DEADLINE)
AC-1 явно требует возврат клавиатуры «то же после `d`». Новые instrumented-тесты
покрывают только `s` (OK + Отмена). Restore-путь общий (`planningTarget`-picker
идентичен для SCHEDULED/DEADLINE), поэтому механизм покрыт, но прямого
регресс-теста для `d` нет; Maestro 81 (s/d) видимость IME не ассертит.
- **Класс:** minor (пробел покрытия AC, не дефект кода).
- **Тест-репродьюсер (добавить, ожидается зелёным — общий путь):**
  ```kotlin
  @Test
  fun deadline_keyD_keyboardReturnsAfterPickerConfirm() {
      var written = false
      setPlanningContent(onSetPlanning = { _, _, _, _ -> written = true })
      raiseHostKeyboard()
      assertTrue("до picker: ${imeShown()}", imeShown().endsWith("true"))
      performKeyInput(KeyCode.D)
      awaitPlanningPicker()
      composeRule.onNodeWithText("OK").performClick()
      composeRule.waitUntil(5_000) { written }
      composeRule.onNodeWithTag("agenda-mx-date-picker").assertDoesNotExist()
      composeRule.mainClock.advanceTimeBy(2_000)
      composeRule.waitForIdle()
      Thread.sleep(1_500)
      assertTrue("T-360 d: после OK клавиатура возвращается; ${imeShown()}",
          imeShown().endsWith("true"))
  }
  ```
- **Disposition:** добавить тест (или явно санкционировать покрытие общим путём
  в контракте). Не блокирует.

### m-2 (minor) — первый `showKeyboard()` вне `runCatching`, ретраи — внутри
`AgendaScreen.kt:1114` `view.showKeyboard()` не обёрнут в `runCatching`, тогда как
все ретраи (`:1121`) обёрнуты. Первый вызов теперь идёт ДО `requestFocus()`
(вид ещё не в фокусе/served). `InputMethodManager.showSoftInput` штатно возвращает
boolean и не бросает, а прежний код тоже звал `showKeyboard()` без обёртки —
риск низкий и по сути пред-существующий. Асимметрия защиты — minor-замечание
робастности/консистентности, не регресс.
- **Класс:** minor.
- **Тест-репродьюсер:** естественный краш не воспроизводится (`showSoftInput` не
  бросает на unfocused-виде). Для принудительного repro нужен mock IMM, бросающий
  на первом вызове: тогда эффект упадёт на `:1114`, а ретраи проглотили бы
  исключение. В instrumented-среде без подмены IMM тест невозможен — обоснование:
 путь не достижим штатным API. Рекомендация (не обязательна): обернуть первый
  вызов симметрично ретраям, `runCatching { view.showKeyboard() }`.
- **Disposition:** на усмотрение primary; не блокирует.

## Наблюдения (не counted)

- **`imeShown()` не закрывает `ParcelFileDescriptor`** —
  `AutoCloseInputStream(...).bufferedReader().readText()` не зовёт `close()`,
  FD утекает на вызов. Это дословная копия существующего паттерна
  `KeysReviewReproTest`, test-only, ~6 вызовов на прогон — пренебрежимо. Не
  дефект данной правки; при желании унифицировать через `.use { }` отдельной
  задачей.
- **AC-2/AC-3 требуют прогона.** Мутационный контроль и зелёность смежных классов
  подтверждены аналитически, но НЕ прогоном (shell ревьюера ограничен). Primary
  перед коммитом: R-INSTR (`AgendaScreenTest`, `AgendaFocusRestorationTest`,
  `AgendaCursorFocusTest`) + R-RERUN (`--only 00,81`) + visual-sanity, и
  зафиксировать red→green обоих новых тестов.

## Вердикт

Правка принимается по существу: корень устранён (взвод `wantsSoftInput` до
фокуса + ретраи по результату), Back-гейт/read-only/смежные пути целы, запреты
соблюдены. **0 blocker / 0 major / 2 minor** — minor не блокируют закрытие
S-фикса; m-1 (тест для `d`) рекомендуется добавить, m-2 — на усмотрение primary.
Обязательное условие закрытия: primary прогоняет затронутые классы/Maestro и
фиксирует мутационный контроль (AC-2/AC-3), т.к. ревьюер прогоном не подтвердил.