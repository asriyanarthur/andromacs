# T-199: Outline UI — без шеврона, «…», подсветка, панель ↑/↓/Tab, аппаратные клавиши

- **ID:** T-199
- **Статус:** `done` (2026-11-15)
- **Milestone:** M43
- **Связь со спецификацией:** S-036 (FR-A, FR-B4/B6, FR-C4/C5, FR-D, FR-E, TC-4, TC-7…TC-9)

## Контекст

T-197/T-198 готовы: в `:core:parser` — `OutlineSelection`,
`FoldingState.allParentsCollapsed`; в `OutlineViewModel` —
`rows`/`selection`/`moveSelection(delta, source)`/`cycleFoldingSelected(source)`/
`cycleGlobalFolding(source)`. Остался UI: убрать шеврон (18 dp), добавить
«…» у свёрнутых заголовков, подсветку выбранной строки, экранную панель
↑/↓/Tab и обработку аппаратных клавиш.

Файлы: `app/src/main/java/com/example/andromacs/feature/outline/OutlineScreen.kt`,
`OutlineFaceText.kt`, новые `OutlineKeyBar.kt` (в той же папке),
`app/src/main/res/values/strings.xml`,
`app/src/test/java/com/example/andromacs/feature/outline/OutlineFaceTextTest.kt`,
`app/src/androidTest/java/com/example/andromacs/feature/outline/OutlineScreenTest.kt`,
новый `.maestro/38_outline_tab_fold.yaml`.

## Описание работы

1. **OutlineScreen → rows из VM.** `OutlineRoute`: собрать
   `val rows by viewModel.rows.collectAsState()`, `val selection by viewModel.selection.collectAsState()`;
   передать в `OutlineScreen` новыми параметрами `rows: List<OutlineEntry>`,
   `selection: Int?`, `onMoveSelection: (Int) -> Unit`,
   `onCycleSelected: () -> Unit`, `onCycleGlobal: () -> Unit`
   (в роуте — лямбды на методы VM с `source="hardware"`; для кнопок панели —
   `source="keybar"`, поэтому панель получает свои лямбды). В `OutlineContent`
   удалить remember-блоки `narrowedRoots`/`entries` — использовать `rows`
   (метрики уже в VM, T-198); `rawLines`, `focusedLine`, scroll-логика — как были.
2. **Убрать шеврон (FR-A).** В `OutlineRow` удалить блок
   `if (entry.hasChildren) { Text("▸"/"▾" ... width(18.dp) ... testTag("outline-fold-...")) } else { Spacer(Modifier.width(18.dp)) }`
   (строки ~854–874) — `Text(rawRow)` занимает всю ширину `Row`. У
   `clockTotal`-строки убрать `padding(start = 18.dp)` (→ `top = 4.dp` только).
   Параметр `foldDescription`/импорт `clickable` вычистить, если больше не нужны.
3. **«…» (FR-D).** `OutlineFaceText.rawRow` — новые параметры
   `collapsedEllipsis: Boolean = false`, `ellipsisStyle: SpanStyle? = null`:
   при `collapsedEllipsis && slice.isNotEmpty()` вставить `"…"` в конец ПЕРВОЙ
   строки (`offset = slice[0].length`); все face-спанов и ссылки с
   `end > offset` → `end += 1`, со `start >= offset` → `start += 1`
   (заголовочная грань накрывает «…»), на «…» наложить `ellipsisStyle`.
   В `OutlineRow` передавать `collapsedEllipsis = isCollapsed && entry.hasChildren`,
   `ellipsisStyle = SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)`.
4. **Подсветка и скролл (FR-B4/B6).** `OutlineRow`: новый параметр
   `isSelected: Boolean` → `Modifier.background(MaterialTheme.colorScheme.surfaceVariant)`
   на Column строки (до `combinedClickable`, чтобы тап-индикация не перекрывалась).
   В `OutlineContent`: `LaunchedEffect(selection)` → индекс `rows.indexOfFirst {
   it.headline.startLine == selection }` → `listState.scrollToItem(index)` (если найден).
5. **Панель (FR-E).** Новый `OutlineKeyBar.kt` в `feature/outline`: `Row`
   высотой 56 dp, фон `surfaceVariant`, моноширинные кнопки `↑`, `↓`, `Tab`
   (образец — `feature/editor/KeyBar.kt`; можно сделать `KeyBarButton` там
   `internal` и переиспользовать, либо локальный аналог — на усмотрение,
   стиль AppMono обязателен). TestTag: `outline-keybar`, `outline-keybar-up`,
   `outline-keybar-down`, `outline-keybar-tab`; contentDescription —
   строки `outline_key_up` («Строка выше»), `outline_key_down` («Строка ниже»),
   `outline_key_tab` («Свернуть/развернуть поддерево») в `values/strings.xml`
   (рядом с `outline_*`). Показывать в `OutlineScreen` под контентом
   (`Column` Scaffold-контента, после `Box(weight(1f))`) только когда
   `state is Loaded && rows.isNotEmpty()`.
6. **Аппаратные клавиши (FR-C4/C5).** Корневой `Column` контента Scaffold
   (строка ~515): `Modifier.focusRequester(focusRequester).onPreviewKeyEvent { event -> ... }
   .focusable()`; внутри: `Key.Tab` (+`event.isShiftPressed` → `onCycleGlobal()`,
   иначе `onCycleSelected()`), `Key.DirectionUp` → `onMoveSelection(-1)`,
   `Key.DirectionDown` → `onMoveSelection(+1)` — все при `KeyEvent.type == KeyDown`
   возвращают `true`, остальные `false`. `LaunchedEffect(state)`: при `Loaded` —
   `focusRequester.requestFocus()`; проверить, что фокус возвращается после
   закрытия диалогов (refile/properties/narrow/engine/ссылка) — при потере
   добавить requestFocus по их dismiss.
7. **Instrumented-тесты.** `OutlineScreenTest.kt`: тесты
   `tappingParent_foldsItsSubtree` и `tappingChevron_foldsTheSubtreeWithoutNarrowing`
   кликают удалённый `outline-fold-0` — переписать: свёртка через
   `outline-keybar-tab` (первая строка выбрана по FR-B2) и через меню
   (`outline-row-0` → `outline-fold-menu-0`); добавить кейсы TC-7
   (кнопка ↓ перемещает выделение; Tab сворачивает выбранную). Во ВСЕ вызовы
   `OutlineScreen(...)` в тестах добавить новые параметры
   (`rows = OutlineTree.flatten(document.roots, folding.collapsed)` внутри
   remember, `selection`, колбэки). **Не запускать на эмуляторе** — только
   компиляция (`:app:compileDebugAndroidTestKotlin`).
8. **Maestro-флоу.** Новый `.maestro/38_outline_tab_fold.yaml` по образцу
   `30_outline.yaml`/`35_outline_narrow_tap.yaml` (та же фикстура): открыть
   файл → assertVisible заголовок потомка → тап `outline-keybar-tab` →
   assertNotVisible потомок → assertVisible «…» (или tag-строка) → повторный
   тап → потомок снова виден. **Не запускать** — запустит tester в T-200.

## Acceptance criteria

- AC-1: шеврона и `Spacer(18.dp)` нет; тело строки начинается с отступа уровня;
  «Время: …» без 18 dp смещения (FR-A).
- AC-2: `rawRow(collapsedEllipsis=true)` — «…» в конце первой строки; ссылки
  после вставки кликабельны (офсеты сдвинуты); `false` — текст не изменился
  (TC-4, JVM-тесты в OutlineFaceTextTest).
- AC-3: выбранная строка подсвечена `surfaceVariant`; при ↑/↓/Tab список
  докручивается к выделению.
- AC-4: панель `outline-keybar` видна в Loaded с непустыми rows и скрыта в
  Loading/Error/пустом списке; кнопки вызывают те же методы VM.
- AC-5: аппаратные Tab/Shift+Tab/↑/↓ перехватываются и не уходят в фокус-
  навигацию/скролл; остальные клавиши не трогаются.
- AC-6: `:app:testDebugUnitTest` и `:app:compileDebugAndroidTestKotlin` зелёные.

## Definition of done

- AC выполнены; обновлены этот файл, CHANGELOG.md (Unreleased).
- Коммит: `feat(outline): строки без шеврона, «…», выделение и Tab-панель (S-036, T-199)`.

## Необходимые тесты

- JVM: OutlineFaceTextTest — ≥4 кейса «…» (вставка, сдвиг ссылок, сдвиг граней,
  выключенный флаг).
- Instrumented: обновлённый OutlineScreenTest (компиляция здесь, прогон — T-200).
- Maestro: новый флоу 38 (написание здесь, прогон — T-200).

## Риски

- Аппаратный фокус в Compose (FR-C5): если `requestFocus` не срабатывает без
  touch mode — задокументировать в отчёте, проверить вручную на эмуляторе
  должен tester в T-200.
- Клик по `outline-keybar-tab` до загрузки — панель скрыта, риска нет.
- Обновление ~15 вызовов `OutlineScreen(...)` в тестах — механическое.

## Зависимости

- От: T-197, T-198; на: T-200.

## Оценка сложности

L

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/outline/OutlineScreen.kt`
- `app/src/main/java/com/example/andromacs/feature/outline/OutlineFaceText.kt`
- `app/src/main/java/com/example/andromacs/feature/outline/OutlineKeyBar.kt` (новый)
- `app/src/main/res/values/strings.xml`
- `app/src/test/java/com/example/andromacs/feature/outline/OutlineFaceTextTest.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/outline/OutlineScreenTest.kt`
- `.maestro/38_outline_tab_fold.yaml` (новый)

## Запреты

- Не менять `OutlineViewModel` (кроме импортов, если роут требует) и `:core:parser`.
- Не запускать instrumented-тесты, Maestro, эмулятор, `assembleDebug` — это T-200.
- Не удалять существующие Maestro-флоу и их теги (`outline-row-*`,
  `outline-body-*`, `outline-fold-menu-*` и т.д.).
- Демоны Gradle после прогона остановить.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-15 | Создано (primary) |
| 2026-11-15 | Реализовано (executor). `OutlineScreen`: `rows`/`selection` из VM (remember-блоки narrow/flatten и `PERF_OUTLINE_*` удалены — метрики уже в VM, T-198); шеврон и `Spacer(18.dp)` удалены (у `clockTotal` — только `top = 4.dp`); подсветка выбранной строки `surfaceVariant`; `LaunchedEffect(selection, rows)` → `scrollToItem`; `onPreviewKeyEvent` (Tab/Shift+Tab/↑/↓, `KeyDown` → `true`) + `FocusRequester`/`focusable` на колонке контента, `requestFocus` при `Loaded` и после закрытия меню/диалогов. Новый `OutlineKeyBar.kt` (56 dp, `surfaceVariant`, `AppMono`, `↑ ↓ Tab`, testTag `outline-keybar*`, contentDescription `outline_key_*`); панель под `Box(weight(1f))` только в `Loaded` с непустыми `rows`. `OutlineFaceText.rawRow` — `collapsedEllipsis`/`ellipsisStyle`: «…» в конце первой строки со сдвигом офсетов граней/ссылок (+6 JVM-кейсов, TC-4). `source` различает ввод: роут передаёт `hardware` (клавиши) и `keybar` (кнопки панели). Instrumented `OutlineScreenTest` переписан на новые параметры (шеврон → keybar/menu; TC-7 ↓+Tab, «…»; TC-8 отсутствие `outline-fold-*`); новый Maestro-флоу `38_outline_tab_fold.yaml`; шевронный шаг `35_outline_narrow_tap.yaml` заменён на Tab панели. Проверки: `:app:testDebugUnitTest` (495 тестов, 0 падений), `:app:compileDebugAndroidTestKotlin`, `:app:lintDebug` — зелёные. Статус → `done`. Прогон instrumented/Maestro — T-200. |
