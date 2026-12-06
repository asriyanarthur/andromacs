# Ревью T-317 — единая строка статуса редактора

**Итог: 1 blocker / 3 major / 12 minor.**

- **Дата:** 2026-12-06
- **Предмет:** `456590b` (feat(editor): единая строка статуса над клавиатурой,
  верхняя панель убрана)
- **Вход:** контракт [T-317](../tasks/T-317-editor-status-line.md); S-059 §7
  (ред. T-317) и S-017 §7 (ред. T-317); diff `456590b`; S-017 FR-7/FR-9,
  S-041 FR-B7/FR-N2, S-029 (окно), S-056 (monospace), урок T-310 (docs/15).
- **Ревьюер:** независимая сессия (R-REVIEW-IND); история реализации не
  передавалась.
- **Примечание о дереве:** на момент ревью в рабочем дереве уже лежит
  незакоммиченная правка `.background(MaterialTheme.colorScheme.background)`
  в корне `EditorScreen` («круг 2»). В предмет (`456590b`) она **не входит**;
  D-1 оценивается по коммиту, про достаточность правки — D-3.

## Что проверено и претензий не имеет

| Вопрос | Результат |
|---|---|
| Insets (статус-бар / gesture bar / IME) | Корень: `.fillMaxSize().systemBarsPadding().imePadding()`. Скриншоты light/dark: текст начинается ниже статус-бара (136 px), строка статуса стоит выше gesture-бара. |
| Двойной `imePadding` | `grep imePadding` → только корневая строка 798; внутренний `Column` `EditorContent` больше его не применяет. Суммирования на одном узле нет (Compose считает `UnionInsetsConsumingModifierNode` + `ancestorConsumedInsets`); тот же паттерн, что `AgendaScreen` (T-219/T-222). |
| Строка **над** клавиатурой | Подтверждено эмпирически: флоу `90_editor_large_typing` тапает `editor-save` по id при поднятой IME — проходит (`.maestro/out/20261206-173401`). |
| Диспетчер «Назад» | Экранного `BackHandler` нет, `focusable()` на корне нет — системный «Назад» остаётся единственным в `AppRoot` (`NavigationBackHandler`), урок T-310 не нарушен. `ui.editor.back` пишет `AppRoot.onPop`. |
| Find/replace-панели | Остаются нижними элементами `EditorContent`, выше строки статуса; их `weight(1f)`-родитель не изменился. |
| Undo/redo/save | Правила сохранены дословно: `canUndo && !saving`, `canRedo && !saving`, `dirty && !saving` (`EditorScreen.kt:3221-3260`). `dirty` по-прежнему `knownDirty ?: buffer.isDirty`. |
| Тапы по иконкам не «конфлят» с widen | Проверено по байткоду `foundation`: `ClickableNode.onPointerEvent` на Main-pass вызывает `PointerInputChange.consume()` **до** проверки `enabled`, а `detectTapAndPress` берёт `awaitFirstDown(requireUnconsumed = true)`. Значит down, съеденный `IconButton` (в т.ч. **disabled**), до кликабельной `Row` не доходит. Тап по ↶/↷/дискете widen не вызывает — дефекта нет. |
| Тач-таргеты | `IconButton` даёт 126 px при плотности 420 dpi = **48 dp** (M3 `minimumInteractiveComponentSize`); `editor-status` в hierarchy — `126 px` = 48 dp. Норма соблюдена. |
| Сегменты/теги S-017/S-059 | `editor-narrow-banner`, `editor-mark-modeline`, `editor-status`, `editor-status-flags`, `editor-status-text` на месте; «Mark · регион N» — сегмент (S-059 §7), «Сужено: …» — сегмент (S-017 §7); «Mark is not set» (`editor-no-mark`) и `NarrowFocusLostBanner` (`editor-narrow-focus-lost`) сохранены. |
| Widen-действие и M-x | Тап по строке → `onShowWholeFile` + `ui.editor.widen source=status`; M-x `widen` не тронут. Исключение — `focusLost`, см. D-2. |
| Проценты: whole-file / narrowed / windowed | `line/(accessible-1)` с клампами; `cursorLine` публикуется в документных координатах, `startLine` сужения вычитается ровно один раз; windowed считает от всего документа (как требует контракт п.2). Off-by-one нет. |
| Мёртвый код хелперов | `EditorStatus.flags/percent/lineOfOffset`, `FLAGS`, `NarrowFocusLostBanner` — используются. Неиспользуемых импортов нет (проверено скриптом по всем `import`). |

## Blocker

### D-1. После удаления `Scaffold` у экрана нет фона — в тёмной теме текст документа не читается

- **Где:** `app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt:794-798`
  — корневой `Column`: `fillMaxSize().systemBarsPadding().imePadding()`, фона нет.
- **Что не так:** `Scaffold` рисовал `Surface(color = containerColor)`
  (= `colorScheme.background`) и закрывал окно. Панель удалена целиком вместе
  с этим `Surface`, замены нет. `Theme.Andromacs` —
  `android:Theme.Material.Light.NoActionBar`, каталога `values-night` нет,
  `enableEdgeToEdge()` фон окна не меняет. В тёмной теме Compose рисует текст
  цветом `onSurface` (светлый) **на светлом фоне окна**.
- **Почему блокер:** редактор в тёмной теме непригоден. Это ровно класс дефекта
  T-219 круг 3 / T-222 (docs/15 § «Режимы разработки» п.2 — visual light+dark
  обязателен до коммита), а AC-6 утверждает «visual light/dark — status-строка
  читаема».
- **Репро/доказательство:** «тёмный» артефакт из самого task-файла
  (`/tmp/vs_editor_dark2.png`, 12:24) — фон `(250,250,250)` при faces тёмной
  темы; гистограмма строки тела: только `#EBE7EE` (`onSurface` тёмной темы) на
  `#FAFAFA` → контраст ≈1.05:1. Визуально тело заметки почти не видно, видны
  лишь org-faces с явными цветами (`#79A8FF`, `#FF6C6C`).
  На устройстве: `adb shell cmd uimode night yes` → открыть редактор.
- **Исправление:** корень обернуть в
  `Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background)`
  (паттерн `AgendaScreen.kt:1170`), а не только `.background(...)` — см. D-3.
  Проверка: UI-тест `captureToImage()` корня под `AndromacsTheme(darkTheme =
  true)`: цвет пикселя фона == `colorScheme.background` (в `EditorScreenTest`
  уже есть `captureToImage/toPixelMap`, образец — строки 1702/1770).

## Major

### D-2. В состоянии «фокус потерян» тап по строке ничего не делает, но журнал пишет widen

- **Где:** `EditorScreen.kt:3131` (`narrowed = narrowedLabel != null ||
  narrowing.focusLost`) и `:3159-3168` (`clickable { AppLog.event("ui.editor.widen",
  source=status); onShowWholeFile() }`); `EditorViewModel.kt:1874-1875`
  (`fun showWholeFile() { if (_narrowing.value.window == null) return ... }`).
- **Что не так:** в `focusLost` (`window == null`, `focusLost == true` —
  `EditorViewModel.kt:1998/2347/2417`) `showWholeFile()` выходит на первой
  строке: ни состояние сессии, ни флаг не снимаются, баннер «фокус сброшен…»
  остаётся до повторного открытия файла. При этом экран **уже** записал
  `ui.editor.widen source=status` — журнал лжёт.
- **Почему major:** прямой пункт контракта T-317 п.5 — «при сужении без сегмента
  (потерянный фокус) тап также снимает состояние сессии»; событие журнала —
  единственный след widen (S-013), по нему диагностируют поведение.
- **Репро:** редактор сужён → заголовок переименован снаружи → перезагрузка
  буфера (`KEEP_THEIRS`/повтор) → в строке нет «Сужено», виден
  `editor-narrow-focus-lost` → тап по `editor-status`: в событийном логе
  `ui.editor.widen`, баннер и состояние на месте. Тестом не покрыто (D-4).
- **Исправление:** сначала обрабатывать `focusLost` и писать журнал **после**
  успешного изменения — расширить VM:
  `fun showWholeFile() { val s = _narrowing.value; if (s.window == null &&
  !s.focusLost) return; ... }`. Проверка — тест из D-4.

### D-3. Тексты loading/error полагаются на `LocalContentColor`, который давал `Scaffold`

- **Где:** `EditorScreen.kt:3347` (`Text(text = stringResource(R.string.editor_loading))`),
  `:3359-3363` (заголовок ошибки), `:3387-3388` (кнопка «Повторить») — без
  `color =`.
- **Что не так:** раньше `LocalContentColor` приходил от `Scaffold`'s `Surface`
  (`onBackground`). Теперь провайдера нет; значение по умолчанию —
  `Color.Black` (проверено по артефакту material3:
  `ContentColorKt$LocalContentColor$1.invoke` → `Color.Black`; `MaterialTheme`
  его не выставляет, `MaterialThemeKt` обращений к `LocalContentColor` не
  содержит).
- **Почему major:** дефект латентный, но **проявляется сразу после любого
  корректного фикса D-1** — в т.ч. от уже лежащей в дереве правки
  `.background(background)`: чёрный текст на `#121212`, невидимые «Загрузка…»,
  «Не удалось открыть файл» и подпись кнопки. Это дословно урок T-222,
  записанный в `AgendaScreen.kt:568-572`.
- **Репро:** `AndromacsTheme(darkTheme = true)` + фон `background` на корне →
  `EditorScreen(state = EditorState.Loading)`: пиксель глифа `#000000` на
  `#121212`.
- **Исправление:** тот же `Surface(color = background)` из D-1 (он же даёт
  `LocalContentColor = onBackground`) либо явные `color =
  MaterialTheme.colorScheme.onSurface` в этих `Text`. Тест — `toPixelMap` в
  dark для Loading и Error.

### D-4. Покрытие контракта: «без баннера» стал вакуумным, нет тестов на `focusLost`, на вывод процента и на журнал widen

- **Где:** `EditorScreenTest.kt:247-260` (`notNarrowed_hasNoBanner`),
  `:222-244` (`narrowed_showsTheSegmentInTheStatusLine_andTapWidens`).
- **Что не так:**
  1. `notNarrowed_hasNoBanner` больше **не проверяет отсутствие сегмента**:
     тело стало `assertTextContains("todo.org (Org)")` — дубль
     `loaded_shows…`. Тест зелёный, даже если `editor-narrow-banner`
     отрендерится всегда. AC-3 («без сужения сегмента нет») не покрыт.
  2. Нет теста на тап в `focusLost` → поэтому D-2 не поймали ни unit, ни
     instrumented, ни Maestro.
  3. Ни один тест не проверяет **вывод** позиции: `"N%"` и переход в `"Bot"`
     (`EditorScreen.kt:3147`). AC-4 закрыт только чистой `EditorStatusTest`;
     ветка композабла (`percent >= 100`, подавление в loading) — нет.
  4. Не проверено обещанное контрактом п.5 событие
     `ui.editor.widen source=status` (grep по `app/src/test` и
     `app/src/androidTest` — 0 совпадений).
- **Почему major:** этот пробел скрыл реальный дефект D-2 (прецедент R-REVIEW-IND
  S-053).
- **Фикс:** `notNarrowed_hasNoBanner` →
  `onNodeWithTag("editor-narrow-banner", useUnmergedTree = true).assertDoesNotExist()`;
  `focusLost_rowTapClearsTheState` (см. D-2); `statusText_showsPercentAndBot`
  (11-строчный буфер, курсор в строке 5 и 10 → `50%` / `Bot`); проверка
  `ui.editor.widen` по образцу существующих тестов журнала.

## Minor

### D-5. Подсчёт строки под курсором — O(длина текста) на каждое движение каретки

- **Где:** `EditorScreen.kt:2042-2054` (цикл `for (index in 0 until offset)`).
- **Почему плохо:** эффект перезапускается на `fieldValue.selection`/`text`,
  т.е. на каждое нажатие. В whole-file режиме поле держит весь документ: 100 КБ
  → ~100 тыс. итераций на нажатие в главном потоке (в оконном режиме —
  ~400 строк, не страшно).
- **Фикс:** считать добавочно (сдвиг каретки + счётчик `\n` в дельте) или
  переиспользовать `EditorStatus.lineOfOffset` по абсолютному смещению
  (O(строк), не O(байт)). Проверка: JVM-тест хелпера на 100 КБ с бюджетом
  либо `perf.editor.*` вокруг эффекта.

### D-6. Два независимых писателя `cursorLine` (неявный приоритет)

- **Где:** `EditorScreen.kt:2042-2054` (по тексту поля) и `:2055-2060`
  (по `selectionRequest`).
- **Почему плохо:** оба пишут одно состояние. При отложенном сдвиге окна
  (IME composing, ADR-0020 §4) первый может отдать устаревшую строку, второй —
  верную. Сейчас «побеждает» второй лишь из-за порядка объявления эффектов.
- **Фикс:** один источник — публиковать строку из `selectionRequest`-эффекта
  и из `onValueChange` (там уже известен локальный офсет); либо явно
  задокументировать приоритет и покрыть тестом на composing.

### D-7. `EditorStatus.lineOfOffset` дублирует `EditorViewModel.lineOfAbsoluteOffset`

- **Где:** `EditorStatus.kt:44-52` vs `EditorViewModel.kt:1446-1456` — тела
  идентичны.
- **Почему плохо:** два источника истины для «документная строка по
  LF-смещению»; разойдутся при смене модели (BOM/CRLF) — процент и M-x-команды
  начнут считать по-разному.
- **Фикс:** одна функция (в `core:editor` или `EditorStatus`), VM вызывает её;
  JVM-тест уже есть (`EditorStatusTest.lineOfOffset_*`).

### D-8. В состоянии Error строка показывает `(Org)` и «Bot» для незагруженного файла

- **Где:** `EditorScreen.kt:779-787` (`?: 100` при `loadedBuffer == null`) +
  `:3145-3148` (`if (!loading)`; для Error `loading == false`).
- **Почему плохо:** контракт п.7 требует скрывать позицию только в loading;
  для Error выходит «файл (Org) Bot» — ложная позиция при ошибке загрузки.
- **Фикс:** передавать `percent: Int?` (`null` — позицию не показывать) для
  `Loading` и `Error`. Тест: `editor-status-text` в `EditorState.Error` без
  `Bot`/`%`.

### D-9. `mx_desc_widen` меняет подпись M-x и в outline; спека утверждает обратное

- **Где:** `app/src/main/res/values/strings.xml:196` («Снять сужение») —
  строка общая для OUTLINE и EDITOR (`MxCommands.kt:403-407`), поэтому
  изменилась и палитра outline (флоу `97_mx_editor` пришлось править);
  правка этого же коммита `docs/specs/S-017-narrowing-in-editor.md:168-170`
  утверждает: «`outline_narrow_show_all` … остаётся у outline и у M-x-подписи
  widen».
- **Почему плохо:** (а) контракт «не менять экраны вне редактора» нарушен —
  подпись в outline изменилась; (б) спека и код противоречат друг другу.
- **Фикс:** отдельная строка для редактора (как и планировалось в контракте —
  `editor_status_show_whole_file`), либо синхронизировать S-017 §7 с
  фактическим текстом.

### D-10. Task-файл перечисляет 5 новых строк, добавлены 2; `editor_unsaved_marker` осиротела

- **Где:** `docs/tasks/T-317-editor-status-line.md:39-42` (заявлены
  `editor_status_flags`, `editor_status_save_action`,
  `editor_status_show_whole_file`), `strings.xml:341-342` (только
  `editor_status_mode`, `editor_status_loading`), `strings.xml:339`
  (`editor_unsaved_marker` «●» больше не используется в коде; остался только
  комментарий в `.maestro/98_id_create.yaml:192`).
- **Почему плохо:** контракт (R-CONTRACT) описывает не то, что сделано;
  мёртвый ресурс остаётся.
- **Фикс:** убрать несуществующие строки из task-файла (или добавить их, если
  нужны), удалить `editor_unsaved_marker`.

### D-11. `closeDrawerWithBack()` на `Thread.sleep`; после M-x клавиатура остаётся под панелью

- **Где:** `BufferDrawerFlowTest.kt:398-406` (`repeat(3) { ... Thread.sleep(150) }`),
  `:420-428` (`Espresso.closeSoftKeyboard()` после M-x).
- **Почему плохо:** (а) sleep в цикле — флейк-риск (`testing-flaky.md`);
  (б) `return` внутри `repeat` обходит финальный `waitUntil`; (в) helper
  маскирует регресс: после M-x `list-buffers` клавиатура остаётся поднятой и
  перекрывает низ панели, поэтому первый «Назад» гасит IME, а не панель
  (флоу `102_editor_find` пришлось добавить `hideKeyboard`). У прежней ☰
  фокуса в поле не было — регресс внесён этой задачей.
- **Фикс:** `waitUntil` вместо sleep; в `AppRoot.openDrawer` (или в редакторском
  пути `list-buffers`) гасить IME — как T-302 для повестки
  (`fileDrawerOpen`). Тогда и helper, и `hideKeyboard` во флоу не нужны.

### D-12. Доступность строки: флаги читаются как «-UUU:----F1», у widen в `focusLost` нет подписи

- **Где:** `EditorScreen.kt:3156-3219`.
- **Почему плохо:** (а) `editor-status-flags` отдаёт TalkBack служебный токен;
  (б) в `focusLost` строка кликабельна, но `contentDescription` есть только у
  сегмента «Сужено: …», которого в этом состоянии нет → действие без подписи;
  (в) `clickable` на `Row` включает `mergeDescendants`, поэтому текст сегмента
  попадает и как `text`, и как `contentDescription` — возможная двойная
  озвучка.
- **Фикс:** `contentDescription` на строку в обоих состояниях («Изменено /
  не изменено, <файл>, <позиция>, показать весь файл»); у флагов —
  `clearAndSetSemantics` или осмысленное описание; описание сегмента оставить
  одно.

### D-13. Процент на границах: пустой и однострочный буфер всегда «Bot»

- **Где:** `EditorStatus.kt:33-34` (`accessibleLines <= 1 → 100`),
  `EditorScreen.kt:3147` (`percent >= 100 → "Bot"`).
- **Почему плохо:** курсор в начале однострочного/пустого буфера
  неотличим от «конца», а строка показывает «Bot». `EditorStatusTest`
  закрепляет `percent(0, 0) == 100`.
- **Фикс:** для `accessibleLines == 0` вернуть 0 (или отдельный маркер),
  поправить кейс `percent_singleLineBufferIsBot`.

### D-14. Устаревший `narrowing.window` используется для процента и для сегмента

- **Где:** `EditorScreen.kt:778-786` (`narrowing.window` напрямую) и `:3124`
  (`narrowing.window != null` для «Сужено: …») vs `:1110`
  (`narrowing.window?.takeIf { endExclusive <= lineCount }`) в `EditorContent`.
- **Почему плохо:** если диапазон устарел (правка/внешняя перезагрузка ещё не
  пере-валидированы VM), поле уже показывает весь файл, а процент считается по
  завышенному `accessible`, и сегмент «Сужено» врёт.
- **Фикс:** тот же `takeIf` в обоих местах. Тест: `window` с
  `endExclusive > lineCount` → процент от всего буфера, сегмента нет.

### D-15. Мёртвый параметр `onBackRequested` и, вероятно, лишний `@OptIn`

- **Где:** `EditorScreen.kt:592` (`onBackRequested: () -> Unit = {}` — в теле
  0 обращений, `EditorRoute` его больше не передаёт); `:582`
  (`@OptIn(ExperimentalMaterial3Api::class)` — экспериментальных API в самом
  `EditorScreen` не осталось, DatePicker'ы имеют свой `@OptIn` на 2947/3013);
  33 вызова в `EditorScreenTest` передают `onBackRequested = {}`.
- **Почему плохо:** параметр выглядит как рабочий «Назад», но ни на что не
  влияет — ловушка для следующего правщика.
- **Фикс:** удалить параметр и 33 аргумента (компилятор поймает пропуски),
  снять `@OptIn`.

### D-16. Визуальный край строки: нет `end`-отступа, `surfaceVariant` не доходит до gesture-бара

- **Где:** `EditorScreen.kt:3151-3155` (`background(surfaceVariant)`,
  `padding(start = 8.dp)`), корень — `systemBarsPadding()`.
- **Почему плохо:** дискета упирается в правый край экрана (x = 1080) при
  `start = 8.dp` слева; под строкой остаётся полоса фона корня
  (`2338…2400 px`), которая сейчас просвечивает окном (часть D-1).
- **Фикс:** `padding(horizontal = 8.dp)`; после D-1 полоса станет
  `colorScheme.background` — приемлемо, но проверить снимком light/dark.

## Рекомендация

D-1/D-3 решаются одной правкой (`Surface(color = background)` на корне) и одним
dark-снимком; D-2 — три строки в VM плюс тест; D-4 — три теста. После них
пакет можно закрывать: остальные замечания dogfood не блокируют.
