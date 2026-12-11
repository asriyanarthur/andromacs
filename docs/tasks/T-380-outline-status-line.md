# T-380: Outline без верхней панели — нижняя status line с ⌨/✎/⤢

- **ID:** T-380
- **Статус:** `done` — 2026-12-11, владелец «принимаю» (AC-7)
- **Milestone:** вне milestone (P-010, UI-задача владельца)
- **Связь со спецификацией:** [P-010](../proposals/P-010-outline-editor-chrome.md)
  (`accepted`, «ок» владельца 2026-12-11), [S-043 FR-9](../specs/S-043-dogfood-batch-2026-11-23.md),
  [S-036 §17 FR-G3](../specs/S-036-outline-tab-folding.md),
  [S-020 FR-A2](../specs/S-020-file-drawer-and-regex-search.md),
  [S-019 FR-7](../specs/S-019-narrowing-on-tap.md)
- **Обоснование выбора движка:** `не применимо` — только Compose-компоновка и
  чистое вычисление позиции; Org-семантика и движки не меняются.
- **Старт:** по отдельной команде владельца на реализацию. «Ок» 2026-12-11
  принимает P-010 и разрешает подготовку спек/этого контракта, не код.

## Контекст

Владелец: в outline много места занимают верхняя кнопка клавиатуры и
редактирование; нужен вид редактора — контент сверху, статус и кнопки снизу.
Эталон уже принят в T-317: у редактора нет `TopAppBar`, `EditorStatusLine`
находится последним элементом корневой `Column(systemBarsPadding().imePadding())`.

Текущий код `OutlineScreen.kt` (HEAD кода не менялся с P-010):

```kotlin
Scaffold(
    modifier = Modifier.fillMaxSize(),
    topBar = {
        TopAppBar(
            title = { Text(text = fileName, /* … */) },
            navigationIcon = { IconButton(onClick = onBack, /* outline-back */) { /* … */ } },
            actions = { /* drawer-open */ },
        )
    },
) { innerPadding ->
    Column(Modifier.fillMaxSize().padding(innerPadding).imePadding()) {
        // баннеры; OutlineActionRow; Box(weight(1f)) с OutlineContent
    }
}
```

`OutlineActionRow` (`:2187–2281`) строит текст сужения и содержит
`outline-keyboard-action`, `outline-edit-action`, `outline-narrow-show-all`.
`OutlineContent` дополнительно рисует `outline-mark-modeline` поверх верхней
части списка (`:2070–2083`). Эти две постоянные верхние зоны удаляются.

## Цель и инварианты

Обычный outline начинается списком сразу под системным inset. Внизу всегда
находится `OutlineStatusLine`: `<file> (Outline) <position>`, справа ⌨/✎ и
условная ⤢; сужение и mark — дополнительные сегменты этой же полосы.

Не меняются: жесты строк, point/mark/копирование, folding и аппаратный Tab,
narrowing, restore scroll, C-v/M-v, isearch/occur/M-x, callbacks и BackRouting.
Шевроны, кнопка Tab, дополнительные отступы и свайп-свёртка НЕ возвращаются.
Редактор, `EditorStatusLine`/`EditorStatus` и остальные экраны не трогаем.

## Описание работы (контракт)

### 1. Чистая позиция `OutlineStatus`

Новый Android-free объект `feature/outline/OutlineStatus.kt`:

```kotlin
internal object OutlineStatus {
    /** null — позиции нет; иначе 0…100 по аналогии с EditorStatus.percent. */
    fun percent(rowIndex: Int?, rowCount: Int): Int?
}
```

- `rowIndex == null` или `rowCount <= 0` → `null`; одна строка → `100`.
- Индекс клампится в `0 until rowCount`; формула и округление — как
  `EditorStatus.percent`: `index * 100 / (rowCount - 1)`, `roundToInt`.
- UI получает индекс через существующий `rowIndexOf(point)` и `rows.size`;
  `>=100` рисует `Bot`, иначе `$percent%`. Пустой/Loading/Error — без позиции.
  Позиция следует за point, а не за первым видимым элементом при fling.
- Не переносить и не делать общим `EditorStatus`: отдельный маленький helper
  не трогает редактор и покрывается собственными JVM-тестами.

### 2. Корневой layout вместо Scaffold/TopAppBar

Внутри существующего корневого `Box` (его horizontal-swipe detector сохранить):

```kotlin
Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        // KeyHost и существующие временные баннеры — как сейчас.
        Box(Modifier.fillMaxWidth().weight(1f)) {
            // Loading / Loaded(OutlineContent) / Error — без OutlineActionRow.
        }
        OutlineStatusLine(/* состояние, point/rows, narrowing, regionChars, callbacks */)
    }
}
// RightDrawerHost остаётся снаружи Surface, как сейчас снаружи Scaffold.
```

- `Surface` обязателен: фон и `LocalContentColor` light/dark — урок T-317.
- `innerPadding`/Scaffold удалить; не оставлять двойные system/IME-insets.
- Панель поиска остаётся внутри `OutlineContent` и потому выше status line.
  M-x FAB остаётся overlay области списка, а не status line.
- Убрать визуальные `outline-back` и outline-вариант `drawer-open`, неиспользуемые
  импорты `Scaffold`/`TopAppBar` и ресурс `outline_back`, если grep подтверждает
  отсутствие других использований. `drawer_open` используется другими экранами —
  НЕ удалять.
- Из внутреннего `OutlineScreen` удалить ставший мёртвым параметр `onBack` и
  обновить preview/прямые вызовы тестов. **Из `OutlineRoute` `onBack` не
  удалять:** его `BackHandler`/`backGuard` и `loggedBack` остаются прежними.
- `onOpenDrawer` сохранить: он нужен свайпу и M-x `LIST_BUFFERS`.

### 3. `OutlineStatusLine`

Перенести логику `OutlineActionRow` в новый приватный composable и удалить старый:

- `Row` с фоном `surfaceVariant`, `testTag("outline-status")`; monospace
  `bodySmall` для текста, цвета — по образцу `EditorStatusLine`.
- Слева `Column(weight(1f))`: необязательный существующий текст сужения
  (`outline-narrow-banner`), основной `outline-status-text`, необязательный
  `outline-mark-modeline`. Тексты сужения/число символов региона — без изменений.
  Каждый текст `maxLines=1`, `TextOverflow.Ellipsis`.
- Основной текст: в Loading `загрузка… <file> (Outline)`; Loaded непустой —
  `<file> (Outline) <N%|Bot>`; Error/пустой — `<file> (Outline)`. Новый ресурс
  `outline_status_mode=(Outline)`; `editor_status_loading` можно переиспользовать.
- Справа прежние `IconButton` с 48-dp target и contentDescription:
  1. `outline-keyboard-action` («⌨») → `hostController.showKeyboardFromTap()`;
  2. `outline-edit-action` («✎») → сначала `releaseFocusForNavigation()`, затем
     прежний `onEdit`;
  3. `outline-narrow-show-all` («⤢») → `onClearNarrowing`, только
     `narrowing.isActive`.
- Кнопки 1–2 только в Loaded (как старый row), ⤢ — в Loaded при активном
  сужении, включая пустой результат. Если `onEdit == null`, ✎ скрыта как сейчас.
- Сам status line виден во всех состояниях. Никаких dirty-флагов и нового
  clickable по всей строке: widen остаётся явной ⤢, случайного действия нет.
- Из `OutlineContent` удалить параметр `regionChars` и старый mark-overlay;
  `point`/`mark` для спанов региона оставить. `onShowKeyboard` для тапов по
  зазорам списка не удалять. `outline-no-mark` остаётся временным баннером.
- Сохранить testTag `outline-edit-action`, `outline-keyboard-action`,
  `outline-narrow-show-all`, `outline-narrow-banner`, `outline-mark-modeline`;
  `outline-action-row` удаляется вместе с узлом.

### 4. Тестовая проводка навигации

- `FileDrawerTest`: переименовать сценарий `hamburger_…` в
  `mxListBuffers_opensDrawer_currentFileSelected_tapOpensFile`. Использовать
  Loaded-документ с одним заголовком (Rust parser + `OutlineTree.flatten`, как
  `OutlineScreenTest`), открыть `outline-mx-fab` → `list-buffers`; Loading не
  использовать, потому что M-x FAB там отсутствует. Остальные ассерты панели и
  открытия файла сохранить.
- `BufferDrawerFlowTest.openDrawer()`: fallback без `drawer-open` должен выбрать
  `outline-mx-fab` на outline и `editor-mx-fab` в редакторе (по существующим
  semantics nodes), затем M-x `list-buffers`. Текущий hardcode
  `openMxCommand("editor-mx-fab", …)` без правки сломается на outline.
- `KeysReviewReproTest`, `OutlineScreenTest` и остальные прямые вызовы —
  удаление `onBack` из внутреннего API; сценарии не менять. Исключение —
  `d9_outline_afterPage_theTopRowIsNotCut`: страж противоречит уже принятому
  T-379 (snap удалён, верхняя строка может быть срезана). Обновить его до
  `d9_outline_afterPage_movesForwardWithoutSnapBack`: монотонность серии C-v,
  без требования выравнивания offset. Продуктовый scroll этим не менять.
- В `OutlineScreenRobolectricTest` старый `topBar_hasOnlyBackAndDrawerIcons`
  заменить стражем отсутствия шапки и нижней полосы; существующие edit/widen/
  keyboard/mark сценарии сохранить и при необходимости уточнить их bounds.

### 5. Maestro и письменная трассировка (R-TRACE)

Все семь текстовых вызовов «☰» именно из outline заменить детерминированным
путём `M-x → ввод list-buffers → пункт list-buffers`; общий FAB имеет текст
«M-x», поле — «Поле команды M-x». Свайп-открытие остаётся продуктовым путём, но
в этих флоу ранее уже был выбран детерминированный ☰, поэтому не заменять его
снова нестабильным свайпом.

| Флоу | Обязательная трассировка |
|---|---|
| `37_drawer_search` | Три ☰ (:69/:94/:120) → M-x drawer. После перехода к результату second.org сужение активно: вместо `outline-back` — системный Back №1 снимает сужение и оставляет second.org; Back №2 возвращает в поиск «Все файлы». Комментарии/ожидания обновить по этим двум состояниям. |
| `36_outline_back_cancels_narrowing` | После widen точный `demo.org` заменён на `.*demo.org.*`: имя теперь часть status line, а не отдельный заголовок. |
| `40_perf_home_org` | После выбора home.org ожидание точного `home.org` заменено на `.*home.org.*` по той же причине; перф-операции не меняются. |
| `70_agenda_home` | second.org в outline → M-x `list-buffers` → drawer открыт → «Agenda» → повестка. |
| `87_emacs_refile` | demo.org в outline после записи → M-x `list-buffers` → фильтр second → second.org в outline, перенесённый заголовок виден. |
| `100_buffers` | Оба ☰ (:95/:121) → M-x drawer; состояния MRU/фильтра/буферов сохранить. Последующий editor-fallback без изменения семантики. |
| `30c_outline_keyboard` | После «⌨» и фактического открытия IME добавить ассерт `outline-status` (и кнопки действия) visible: полоса находится над IME. Далее прежние C-v/M-v/C-s. |

Флоу, использующие `outline-edit-action`/`outline-keyboard-action`, массово не
переписывать — теги сохраняются. Fixture-файлы и их count-ожидания не менять.

## Acceptance criteria

- **AC-1 (верх).** `TopAppBar`, `OutlineActionRow`, `outline-back` и outline
  `drawer-open` отсутствуют. Список/пустое состояние начинается под системным
  inset (либо временным баннером), без наложения и двойного padding.
- **AC-2 (status/insets).** `outline-status` виден в Loading/Loaded/Error снизу,
  ниже списка/find-панели и выше system navigation; при открытой IME остаётся
  непосредственно над ней. `outline-status-text` соответствует §3; процент
  следует за point (`0%`, промежуточный, `Bot`), пустой/loading/error — без него.
- **AC-3 (действия/a11y).** ⌨/✎/⤢ находятся в нижней полосе и выполняют прежние
  callbacks; теги/contentDescription и 48-dp targets сохранены. IME сама при
  входе не открывается; ✎ гасит фокус до навигации; ⤢ только при сужении.
- **AC-4 (сужение/mark).** Сужение и mark находятся внизу, старого mark-overlay
  над списком нет. Длинные имя/фильтр имеют ellipsis и не вытесняют кнопки.
  Пустой результат сужения сохраняет прежний reset.
- **AC-5 (навигация/регресс).** Системная «Назад» сохраняет порядок панель →
  сужение → выход; drawer открывается свайпом и M-x `list-buffers`. M-x FAB,
  `outline-no-mark`, жесты, C-v/M-v, аппаратный Tab и folding не сломаны.
- **AC-6 (проверки).** Все тесты §«Необходимые тесты» зелёные; visual sanity
  light/dark для обычного, суженного, mark и IME; затронутые Maestro-флоу PASS.
- **AC-7 (dogfood).** Владелец подтвердил пункты Dogfood ниже.

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: STATE.md, BACKLOG.md, этот файл, CHANGELOG.md (≤3 строк).
- Деплой debug-APK владельцу после коммита, с Dogfood-чек-листом (R-DEPLOY).
- Независимое ревью M-задачи до закрытия (R-REVIEW-IND, отчёт docs/reviews/).
- В истории: круги, модель каждого круга; при N>1 — причина по R-MODEL.
- Коммиты Conventional Commits; сборка для деплоя — на чистом HEAD.

## Dogfood-чек-лист

1. Открыть `home.org` → сверху сразу заголовки, без ←/☰/⌨/✎; внизу
   `<file> (Outline) <позиция>` и ⌨/✎. (AC-1/2)
2. Тап ⌨ → клавиатура открылась, status line осталась над ней; C-v/M-v/C-s
   работают сразу. (AC-2/3/5)
3. Тап ✎ → открылся редактор того же файла; системная «Назад» вернула outline.
   (AC-3/5)
4. Сделать долгий тап → сужение → описание и ⤢ появились внизу; ⤢ показывает
   весь файл. Повторить сужение: системный Back №1 снимает его, №2 выходит.
   (AC-4/5)
5. `C-SPC`, движение → `Mark · регион N` внизу, не поверх первой строки;
   `M-w` копирует прежний регион. (AC-4/5)
6. M-x → `list-buffers` → drawer открылся; выбрать другой файл → он открылся;
   системная «Назад» при открытом drawer закрывает только drawer. (AC-5)
7. Проверить тёмную тему и длинное имя/фильтр → текст читаем, кнопки видны и
   не перекрыты; M-x FAB и панель поиска доступны. (AC-2/4/6)

## Необходимые тесты

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest \
  --tests 'com.example.andromacs.feature.outline.OutlineStatusTest' \
  --tests 'com.example.andromacs.feature.outline.OutlineScreenRobolectricTest'
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.outline.OutlineScreenTest,com.example.andromacs.feature.files.FileDrawerTest,com.example.andromacs.feature.buffer.BufferDrawerFlowTest,com.example.andromacs.feature.review.KeysReviewReproTest
./scripts/check.sh
```

- JVM `OutlineStatusTest`: null/empty, одна строка, first/middle/last, clamp
  отрицательного/слишком большого индекса, округление.
- Robolectric `OutlineScreenRobolectricTest`:
  - `noTopChrome_statusLineShowsFileModeAndActions` (нет back/drawer/action-row;
    status + ⌨/✎; основной текст);
  - `statusLine_loadingHasNoPositionOrActions` и
    `statusLine_errorHasNoPositionOrActions`;
  - `statusLine_isBelowList_andActionBoundsStayInsideIt` (bounds);
  - `statusPosition_followsPoint_firstMiddleAndBot`;
  - прежние `editAction_*`, `widenAction_*`, `keyboardButton_*`,
    `markRegionCopy_*` + mark внизу, empty-document/narrow-empty reset;
  - длинное имя/сужение: одна строка, действия displayed.
- Instrumented — четыре класса из команды выше (R-INSTR), включая новый M-x
  drawer-путь в `FileDrawerTest` и outline/editor FAB в `BufferDrawerFlowTest`.
- Maestro: `--only 00,30c,36,37,40,70,87,100`; затем точечно `30,30b,35,38,39,39a,
  50,108,fold_persist` как регресс жестов/сужения/редактора. Новые/изменённые
  флоу прогнать автором, с трассировкой §5.
- Visual: `scripts/visual-sanity.sh` + снимки состояний AC-6; bounds контролов
  не под статус-баром, status line над nav/IME, читаемость light/dark.

## Проверки (факт)

- `./scripts/check.sh` — **SUCCESS** на финальном дереве (полный JVM-сьют,
  lint, assembleDebug). Профильные `OutlineStatusTest` +
  `OutlineScreenRobolectricTest` — **105/105** после закрытия minor ревью.
- Instrumented (один эмулятор): первый набор 49 — 48 PASS + один устаревший
  D9; D9 приведён к принятому T-379 и `KeysReviewReproTest` повторно **19/19**.
  Итого все четыре затронутых класса зелёные (48 + 19, без пропущенных тестов).
- Maestro: общий набор 17 различных флоу — 16 PASS + 70 (viewport drawer);
  после фильтра `second.org` повтор `--only 00,70,30c` — **3/3**. Итого все 17
  различных флоу PASS; `30c` также повторён после явных 48-dp действий.
- Visual на реальном экране (`build/visual-sanity/T-380-outline/`): light/dark
  без верхнего chrome, сужение с ⤢ и IME с status line над клавиатурой — PASS.
  Bounds списка/status/действий проверены по hierarchy XML. Mark проверен
  Robolectric внутри нижней полосы; отдельный adb-screenshot mark не получен
  (keycombination не доставил C-SPC как команду приложения — не продуктовый FAIL).
- Независимое ревью: первый проход 0 blocker / 0 major / 1 minor (длинный
  basename в тесте); дельта исправлена и принята. Итог
  [T-380-review](../reviews/T-380-review.md): **PASS 0/0/0**.
- **Dogfood:** владелец подтвердил AC-7 — «принимаю» (2026-12-11). Задача
  закрыта; новая сборка не требовалась, проверенный APK уже был у владельца.

## Риски

- **Потеря drawer при удалении ☰** → M-x путь проверяется instrumented и четырьмя
  Maestro-флоу; `onOpenDrawer` и свайп сохранены.
- **IME уходит поверх status line / двойные insets** → единый корневой
  `systemBarsPadding().imePadding()`, bounds + 30c + visual на реальном IME.
- **Тёмная тема/прозрачный корень** → `Surface(background)`, урок T-317.
- **Переполнение узкой строки** → left `weight(1f)`, maxLines/ellipsis, кнопки
  без weight; отдельные Robolectric/visual-кейсы.
- **Скрытые дрейфы E2E** → сохранены action-tags; инвентаризированы все 7 ☰ из
  outline (37/70/87/100), hardcoded editor-FAB в BufferDrawerFlowTest и точные
  текстовые ожидания имени файла (36/37/40).
- **Изменение viewport ломает 10%-gap поиска и C-v** → регресс 38/30/30b/30c;
  логику прокрутки не менять, проверить новый viewport без magic constants.

## Зависимости

- От: P-010 accepted; T-317 (эталон), T-378 (⌨/Tab), S-061 (point/mark).
- На: независимое ревью, деплой и dogfood владельца. Других задач нет.

## Оценка сложности

M (1–2 дня): один основной экран + чистый helper, но insets/IME, a11y,
четыре instrumented-класса и семь изменённых Maestro-флоу.

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/outline/OutlineScreen.kt`
- `app/src/main/java/com/example/andromacs/feature/outline/OutlineStatus.kt` (новый)
- `app/src/main/res/values/strings.xml`
- `app/src/test/java/com/example/andromacs/feature/outline/OutlineStatusTest.kt` (новый)
- `app/src/testDebug/java/com/example/andromacs/feature/outline/OutlineScreenRobolectricTest.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/outline/OutlineScreenTest.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/files/FileDrawerTest.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/buffer/BufferDrawerFlowTest.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/review/KeysReviewReproTest.kt`
- `.maestro/30c_outline_keyboard.yaml`, `36_outline_back_cancels_narrowing.yaml`,
  `37_drawer_search.yaml`, `40_perf_home_org.yaml`, `70_agenda_home.yaml`,
  `87_emacs_refile.yaml`, `100_buffers.yaml`
- Документы закрытия: `docs/STATE.md`, `docs/BACKLOG.md`, `CHANGELOG.md`, этот
  файл, handoff/review/deployment по правилам.

**Запрещено:** менять `EditorScreen`/`EditorStatus`, AppRoot/BackRouting,
folding/keymap/Org-репозитории/save-pipeline, теги сохранённых действий,
фикстуры; добавлять зависимости/ADR; возвращать шевроны/кнопку Tab или делать
общий status-компонент для двух экранов.

## Точка возобновления

- **2026-12-11:** задача **закрыта** — владелец подтвердил AC-7 «принимаю».
  Реализация, ревью и деплой зелёные; активных шагов нет. Новая работа — только
  по следующему слову владельца.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-11 | Создано после «ок» владельца на P-010. Контракт: удалить TopAppBar/action row, нижняя OutlineStatusLine с позицией/сужением/mark и ⌨/✎/⤢; системная «Назад», drawer свайп/M-x. Инвентаризированы 4 instrumented-класса и 7 вызовов ☰ из outline в флоу 37/70/87/100 + IME-страж 30c. |
| 2026-12-11 | **Круг 1 (primary Kimi K3.1 Pro):** реализация P-010. Убраны TopAppBar/action row/mark-overlay; Surface + нижняя OutlineStatusLine с позицией point, сужением/mark и ⌨/✎/⤢ (явные 48 dp); чистый OutlineStatus + 105 профильных JVM/Robolectric. M-x drawer-пути в instrumented/Maestro, точные filename-матчеры обновлены; D9 приведён к принятому T-379. check.sh SUCCESS, instrumented 48+19, 17 различных Maestro-флоу PASS после точечных фиксов, visual light/dark/narrow/IME. |
| 2026-12-11 | **Круг 2 (primary Kimi K3.1 Pro; причина: дефект тестового покрытия):** независимое ревью m-1 — длинные каталоги вместо basename. Тест переведён на длинный basename + bounds трёх действий; 105/105 и check.sh повторно SUCCESS. Дельта-ревью: **PASS 0/0/0**, открытых дефектов нет. Коммит и деплой завершены. |
| 2026-12-11 | **ЗАКРЫТО:** владелец подтвердил AC-7 «принимаю» после dogfood по чек-листу. Новая сборка не нужна — проверенный APK уже у владельца. BACKLOG/STATE/handoff обновлены, R-DEBT = 0. |
