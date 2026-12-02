# T-262: Поиск — КАЖДЫЙ матч на 10% от верха (не только первый) (M60)

- **ID:** T-262
- **Статус:** `done` (2026-12-02; AC подтверждён владельцем «подтверждаю», M60 закрыт)
- **Milestone / связь:** M60 dogfood / S-043 FR-5 ред. (пункт 5, dogfood
  владельца 2026-11-24)
- **Исполнитель:** executor (S: ≤3 файла + тесты, жёсткий контракт)
- **Движок:** `не применимо` (UI-скролл).

## Цель

Dogfood владельца: «10% верха работает только при первом вхождении,
остальные матчи по кнопкам непонятно где». Каждый переход ‹ › (и смена
матча любым путём) ВСЕГДА ставит строку матча на ~10% высоты viewport
сверху.

## Root-cause (разведка primary)

`OutlineScreen.kt:1420-1428` и `OccurScreen.kt:~245-251`:
`listState.scrollToItem(rowIndex, -viewport*0.1)` — Compose
`scrollToItem` применяет offset только когда строка НЕ видна; уже
видимая строка остаётся на месте (минимальное движение). Первый матч
обычно вне экрана → позиционируется; соседние следующие — уже видны →
не двигаются. Editor (`EditorScreen.kt:~1189-1211`) использует
абсолютный `scrollState.scrollTo(targetPx)` — там позиционирование
каждого матча работает (проверить, не трогать если ок).

## Файлы

- `app/.../feature/outline/OutlineScreen.kt`,
  `app/.../feature/occur/OccurScreen.kt` — принудительное
  позиционирование: если целевая строка видна в
  `listState.layoutInfo.visibleItemsInfo` → `scrollBy { item.offset -
  targetGap }` (targetGap = viewport*0.1); иначе `scrollToItem(index,
  -targetGap)`. Вынести общий helper (напр. в ui/ или feature-пакет)
  чтобы не дублировать; LaunchedEffect(currentIndex, matches) сохраняется.
- JVM/Robolectric-тест helper если чисто вынесен; instrumented
  OutlineScreenTest/OccurScreenTest — тест «второй/третий матч тоже на
  10%» (bounds строки ≈ viewport*0.1 после next).
- Запрещено: editor-find (абсолютный скролл уже работает — проверить и
  зафиксировать), семантику поиска/BackRouting, main-код других экранов.

## AC

- AC-1: в outline и occur КАЖДЫЙ матч (первый, следующий, предыдущий,
  wrap) позиционируется на ~10% от верха (instrumented bounds-тест).
- AC-2: editor-find проверен — каждый матч на 10% (если уже так —
  зафиксировать в отчёте, не менять).
- AC-3: затронутые тесты зелёные; Maestro --only 00,38,101 PASS;
  visual sanity (скриншот 2-3 матча на одной высоте).

## Проверки

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.outline.OutlineScreenTest,com.example.andromacs.feature.occur.OccurScreenTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  .maestro/run.sh --device emulator-5554 --only 00,38,101 --keep-emulator
```

Эмулятор тёплый, не гасить. Параллельно T-263 (AgendaScreen — файлы не
пересекаются); install/pm clear конфликт — environmental, повтор.

## Запреты

- Не коммитить; STATE/BACKLOG/CHANGELOG — primary; демоны не гасить.
- В отчёте: memory_pressure -Q (free %).

## Результат (круг 1, executor flash)

### Сделано

- **Новый общий helper** `app/.../ui/scroll/MatchScrollPosition.kt`:
  - `MatchScrollPosition` — чистая математика: `topGap(viewport)` (10% высоты,
    округление), `visibleScrollDelta(visibleOffsets, index, topGap)` (дельта для
    ВИДИМОЙ строки, `null` если строки нет среди видимых);
  - `LazyListState.scrollRowToTopGap(index)` — видимая строка →
    `scrollBy(item.offset - gap)`, невидимая → `scrollToItem(index, -gap)`.
- **OutlineScreen.kt**, **OccurScreen.kt**: `LaunchedEffect(currentIndex,
  findMatches)` сохранён, тело — `listState.scrollRowToTopGap(match.rowIndex)`;
  мёртвый `kotlin.math.roundToInt` убран. Для bounds-теста у LazyColumn outline
  добавлен `testTag("outline-list")` (симметрично `occur-list`).
- **Editor-find (AC-2) — проверен, НЕ менялся**: `EditorScreen.kt` на каждый
  `currentIndex` делает абсолютный `scrollState.scrollTo(lineTop - gap)` →
  каждый матч позиционируется (у конца документа отступ клампится по
  `maxValue` — как у любого списка; отдельного фикса не требует).

### Тесты и проверки

| Проверка | Результат |
|---|---|
| JVM `MatchScrollPositionTest` (новый) | 6/6 |
| `:app:testDebugUnitTest` | 967 тестов, 0 failures |
| connected `OutlineScreenTest`, `OccurScreenTest` (102 теста, 701 s) | 102/102, 0 failures |
| новые: `OutlineScreenTest#findNext_positionsEveryMatchNearTheTop`, `OccurScreenTest#findNext_positionsEveryMatchNearTheTop` | PASS (матчи 1/2/3: top строки = 10% ± 3% высоты списка; матч 3 vs 2 — ±1 px) |
| Maestro `--only 00,38,101 --keep-emulator` | 00 PASS, 101 PASS; 38 FAIL на шаге «Agenda: .*» после `launchApp` (install-гонка, testing-flaky п.15) → ретрай `--only 00,38` PASS |
| Visual sanity на устройстве (large-edit.org, запрос «TODO Task», 1310 матчей) | матчи 3/4/5 подряд: top строки ровно **y = 668 px** (uiautomator dump), счётчик 3/1310 → 4/1310 → 5/1310; скриншоты 1-го/2-го/3-го матча — одна высота |

### AC

- **AC-1 — выполнено**: instrumented bounds-тест (outline + occur: первый,
  следующий, следующий) + измерение на устройстве (3 матча подряд на одной
  высоте).
- **AC-2 — выполнено**: editor-find прочитан и зафиксирован, код не менялся.
- **AC-3 — выполнено**: затронутые классы зелёные, Maestro 00/38/101 PASS,
  visual sanity сделан.

### Отклонения и находки (primary — учесть)

1. **Probe: harness не отличает старое поведение от нового.** Временно
   вернув прежнюю логику (всегда `scrollToItem(index, -gap)`), оба новых
   instrumented-теста ПРОХОДЯТ (Compose 1.10.2 `scrollToItem` сдвигает и уже
   видимую строку). Фикс реализован по контракту (scrollBy гарантирует отступ
   для видимой строки), поведение на устройстве проверено, но dogfood-баг в
   тестах НЕ воспроизведён — если у владельца останется, вероятная причина
   другая: **клампинг у конца списка** (матч у последних строк физически не
   может встать на 10%: в первом прогоне occur-теста матч на позиции 30/40
   встал на 47% высоты) — это отдельная задача (bottom content padding /
   центрирование), вне T-262.
2. **Environmental**: `pm clear`/install параллельного прогона (T-263) оборвал
   connected-батч («Process crashed», пустое тело failure) — повтор чистый, код
   не правился (testing-flaky п.15/20). Первый Maestro-прогон флоу 38 упал на
   шаге «Agenda» — ретрай PASS (R-RERUN).
3. **CHANGELOG**: добавлены 2 строки (требование роли исполнителя); при
   дублировании в коммите primary — удалить лишнюю.
4. `AgendaScreen.kt` в рабочем дереве — работа параллельного executor'а (T-263),
   не трогал.
5. Память: `memory_pressure -Q` → free **79%** (в течение работы 79–82%);
   эмулятор/демоны не гасились.

## Результат (круг 2, executor flash)

### Сделано

- **Клампинг у КОНЦА списка/документа (находка круга 1) закрыт**:
  `MatchScrollPosition.bottomPadding(viewportHeight, findOpen)` = `viewport − gap`
  (px → dp). Пока панель поиска открыта:
  - `OutlineScreen.kt` — `contentPadding(bottom = 8.dp + pad)` у LazyColumn;
  - `OccurScreen.kt` — `contentPadding(bottom = pad)`;
  - `EditorScreen.kt` — нижний `padding` поля `16.dp + pad` (внутри
    `verticalScroll`).
  Высота viewport — `listState.layoutInfo` / `scrollState.viewportSize` через
  `derivedStateOf` (первый кадр 0 → пересчёт после меры). Панель закрыта →
  отступа нет, обычный просмотр не меняется.
- **EditorScreen: доводка скролла** — цель клампилась СТАРЫМ `maxValue`
  (нижний отступ применяется на следующем measure). Эффект получил ключ
  `scrollState.maxValue`; `pendingFindScroll` снимается только при достижении
  цели (повтор после measure). Без этого матч у последней строки оставался
  внизу (см. пробу ниже).
- **Тесты**: `MatchScrollPositionTest` +3 (`bottomPadding`) = 9;
  новые `OutlineScreenTest#findLastMatch_positionsItNearTheTop`,
  `OccurScreenTest#findLastMatch_positionsItNearTheTop`,
  `EditorScreenTest#editorFind_lastMatchInTheDocumentSitsNearTheTop`.

### Тесты и проверки (круг 2)

| Проверка | Результат |
|---|---|
| JVM `MatchScrollPositionTest` | 9/9 |
| `:app:testDebugUnitTest` | **970 тестов, 0 failures** |
| connected `OutlineScreenTest`, `OccurScreenTest`, `EditorScreenTest` | **147/147, 0 failures** (1016 s) |
| Maestro `--only 00,38,101 --keep-emulator` | **PASS=3 FAIL=0** (без ретраев) |
| Probe: нижний отступ выключен (`bottomPadding(..., false)`) | editor-тест КРАСНЫЙ (`scroll == maxValue`, клампинг) — тест ловит дефект |
| Visual: матч у КОНЦА списка (large-edit.org, «219.2.1», 1/1) | список y 452…2190 (vh 1738); строка матча top **647** → 195 px от верха списка = 10% (174) + 8 dp contentPadding; `screenshots` 06 |
| Visual: 2-й/3-й/4-й матчи («2026-11-12 Thu 12:00», 1310 матчей) | строки 17/24/31 — все на **y = 647** (одна высота), счётчик 2/1310 → 3/1310 → 4/1310 |

### AC (круг 2)

- **AC-1 — выполнено**: позиционирование каждого матча на ~10% (bounds-тесты
  outline+occur для первого/следующего/последнего + измерение на устройстве).
- **AC-2 — выполнено**: editor-find теперь тоже доводит матч у КОНЦА
  документа (нижний отступ + повтор по `maxValue`), инвариант закреплён
  тестом.
- **AC-3 — выполнено**: затронутые классы 147/147, Maestro 00/38/101 PASS,
  visual sanity (2 скриншота + uiautomator-замеры).

### Отклонения и находки (круг 2, primary — учесть)

1. **IME/adjustPan — главная находка.** Пока клавиатура открыта, система
   панорамирует окно (в замере `root.boundsInWindow` = `(0,-820)…(1080,1580)`
   при экране 1080×2400): строка на 10% верха **списка** оказывается у верхней
   кромки экрана или выше неё (скриншот 05 — матч обрезан на самом верху, ниже
   пустое поле от нижнего отступа). Панель поиска и список IME не учитывают
   (`imePadding` есть только в редакторе). Возможное решение — `imePadding()`
   в outline/occur (тогда viewport = видимая область и 10% видно) — **вне
   контракта T-262**, задевает ~100 instrumented-тестов, поэтому не делал:
   нужно решение primary/владельца.
2. **Legacy-тесты, чувствительные к IME** (правки только в assert-логике):
   - `OccurScreenTest#findNext_scrollsTheListToTheCurrentMatch` —
     `assertIsDisplayed` заменён на позиционный assert (при открытом IME строка
     физически выше видимой области окна, геометрия списка при этом верна);
   - `OutlineScreenTest#findRegexError_shownInPanel_counterZero` — перед
     проверкой строки гасится IME (`Espresso.closeSoftKeyboard`), проверка не
     про IME.
3. **`EditorScreenTest#editorFind_lastMatchInTheDocumentSitsNearTheTop`**:
   геометрия поля в тесте нестабильна (IME/панорамирование, `boundsInRoot`
   обрезан) — проверяются инварианты «скролл не клампится `maxValue`» +
   «строка матча в видимой части поля»; точные 10% для редактора меряются в
   outline/occur-тестах.
4. **Environmental**: (a) первая попытка connected — «Process crashed» из-за
   install/`pm clear` параллельной T-263 (testing-flaky п.15/19); (b) один
   прогон оборвался падением Gradle-демона после 79/147; (c)
   `OutlineScreenTest#systemBack_cancelsTheTapARowModeBeforeLeavingTheFile`
   упал в одном прогоне, в изоляции PASS (flake); (d) Maestro 38 в круге 1
   падал, в круге 2 — без ретраев.
5. Память: `memory_pressure -Q` → free **73–81%**; эмулятор/демоны не
   гасились.

## Результат (круг 3, executor flash — решение primary «чиним IME»)

### Сделано

1. **`imePadding()` в OutlineScreen и OccurScreen** (паттерн EditorScreen —
   на контейнер контента, внутри `Scaffold`: `fillMaxSize().padding(insets)
   .imePadding()`): при открытой клавиатуре контент ужимается НАД IME, панель
   поиска и FAB остаются над клавиатурой.
2. **Gap 10% — от ТЕКУЩЕГО viewport**: `viewportHeight` (`derivedStateOf` по
   `layoutInfo.viewportSize.height`) поднят в composition и стал ключом
   `LaunchedEffect(currentIndex, findMatches, viewportHeight)`. Пока идёт
   анимация IME, viewport меняется ступенями — скролл доводится к 10% новой
   ВИДИМОЙ области (иначе строка оставалась по старому gap: 207 против 98).
3. **`AndroidManifest.xml`: `android:windowSoftInputMode="adjustResize"`** у
   MainActivity. Корень проблемы: при `enableEdgeToEdge()` без явного режима
   платформа выбирала `adjust=pan` (`mAttrs sim={adjust=pan}`) и панорамировала
   ВСЁ окно вверх — app bar уезжал за экран, и «10% верха списка» физически
   оказывалась у кромки экрана. Теперь `sim={adjust=resize}`: инсеты приходят
   в Compose, раскладку делает `imePadding()`.

### Тесты и проверки (круг 3)

| Проверка | Результат |
|---|---|
| connected `OutlineScreenTest`, `OccurScreenTest`, `EditorScreenTest` | **147/147, 0 failures** (1072.8 s) |
| connected смежные IME-классы: `AgendaScreenTest`, `BufferDrawerFlowTest`, `FileDrawerTest`, `MxBufferSheetTest`, `MxVisualTest`, `OccurVisualTest`, `SearchScreenTest` | **115/115, 0 failures** (631.6 s) |
| `:app:testDebugUnitTest` | **970/0** |
| Maestro `--only 00,38,101 --keep-emulator` | 00 PASS, 101 PASS; 38 FAIL на шаге «Обновить список» (drawer-свайп, testing-flaky п.20) → ретрай `--only 00,38` **PASS** |
| Visual (клавиатура ОТКРЫТА, large-edit.org) | список `[0,452]…[1080,1307]` (viewport 855), find bar `1307…1454` **над клавиатурой**, app bar на месте (панорамирования нет) |
| — матчи 1/2/3 («2026-11-12 Thu 12:00») | строки 10/17/24 — все на **y = 559** = 452 + 8 dp (21) + 10% (85.5) от viewport → 10% ВИДИМОЙ области |
| — матч у КОНЦА списка («219.2.1», 1/1) | тоже **y = 559** (скриншот 14) |

### AC (круг 3)

- **AC-1 — выполнено**: матч (любой, включая конец списка) стоит на ~10%
  ВИДИМОЙ области над клавиатурой; подтверждено instrumented-тестами (147+115)
  и замером на устройстве при открытом IME.
- **AC-2 — выполнено** (редактор не менялся в круге 3; `imePadding` там уже был).
- **AC-3 — выполнено**: тесты зелёные, Maestro 00/38/101 PASS (38 после ретра),
  visual sanity с открытой клавиатурой.

### Отклонения и находки (круг 3)

1. **Одного `imePadding()` не хватило** — понадобился `adjustResize` в
   манифесте (платформа иначе панорамирует окно). Изменение app-wide, поэтому
   дополнительно прогнаны ВСЕ instrumented-классы с вводом текста (115/115).
2. **Flow 38** упал на шаге открытия drawer («Обновить список» не появился) —
   известный флейк (testing-flaky п.20), ретрай PASS (R-RERUN); код не правился.
3. **Поведение**: `LaunchedEffect` теперь перезапускается при изменении
   viewport — при открытии/закрытии клавиатуры список доводит текущий матч к
   10% (это и есть контракт FR-5); на обычном просмотре (панель закрыта,
   матчей нет) эффект не делает ничего.
4. Память: free **72–81%**; эмулятор/демоны не гасились.

## История

| Дата | Что |
|---|---|
| 2026-11-24 | Создано (primary): dogfood владельца, root-cause scrollToItem |
| 2026-11-24 | Круги: 1; executor flash. Helper `ui/scroll/MatchScrollPosition` (scrollBy для видимой строки), применён в outline+occur; JVM 6/6, `:app:testDebugUnitTest` 967/0, connected 102/102, Maestro 00/38/101 PASS (38 после ретра), устройство: 3 матча подряд на y=668 px. Находка: harness не различает старое/новое (Compose 1.10.2), см. «Отклонения» п.1. |
| 2026-11-25 | Круги: 2; executor flash. Нижний отступ панели поиска (outline/occur/editor) закрывает клампинг у конца; доводка скролла редактора по `maxValue`. JVM 970/0, connected 147/147, Maestro 3/3, на устройстве: матч у конца списка на ~10% (y=647), 2-й/3-й/4-й матчи на одной высоте. Находка: при открытой клавиатуре adjustPan прячет верх списка (см. «Отклонения» п.1). |
| 2026-11-25 | Круги: 3; executor flash (решение primary «чиним IME»). `imePadding()` в outline/occur + `adjustResize` в манифесте (было adjust=pan → окно панорамировалось), gap 10% считается от текущего viewport (ключ `viewportHeight`). connected 147/147 + смежные IME-классы 115/115, JVM 970/0, Maestro 3/3 (38 после ретра). Visual с ОТКРЫТОЙ клавиатурой: app bar на месте, панель над IME, матчи 1/2/3 и матч у конца списка — все на y=559 (10% видимой области 855 px). |
| 2026-12-02 | M60 закрыт: «подтверждаю» владельца — AC подтверждён, архив [M60](../history/milestones/M60.md) |
