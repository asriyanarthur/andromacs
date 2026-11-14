# T-142: Починить три предсуществующих падения instrumented-теста OutlineScreenTest

- **ID:** T-142
- **Статус:** `done` (2026-11-14 — три раунда; верифицировано tester'ом на
  эмуляторе arm64: `OutlineScreenTest` 16/16, `SettingsScreenTest` 6/6,
  полный connected-сьют — 97 тестов, 0 failures, 1 skipped (легитимный
  assume `RustParserInstrumentedTest`))
- **Milestone:** M30
- **Связь со спецификацией:** нет (багфикс тестов/экрана; docs/15 §1 — не
  крупная функциональность). Источник: STATE.md M21 — «три предсуществующих
  падения в этом классе… падают и на предыдущем коммите» (2026-11-12).
- **Обоснование выбора движка (ADR-0017 §4):** не применимо — Org-семантика не
  меняется; Emacs не участвует.

## Контекст

Сломанные instrumented-тесты обесценивают гейт: класс `OutlineScreenTest`
(app/src/androidTest) имеет 3 хронических падения, которые все обходят. Tester
воспроизводит падения и собирает стектрейсы (отчёт прикладывается к задаче при
диспетчеризации); эта задача — починить.

## Описание работы

1. По отчёту tester'а классифицировать каждое падение: тест-сторона (тайминги,
   ассерты на layout) или продуктовый баг.
2. Тест-сторона: починить тесты (ожидания/idle/теги) без ослабления смысла.
3. Продуктовый баг: минимальный фикс + описание в истории задачи; если fixing
   меняет поведение — согласовать с primary до правки.
4. Локально: `:app:compileDebugAndroidTestKotlin` + целевой прогон класса —
   0 failures (полный connected-сьют и эмулятор — tester в T-144/отдельно).

## Отчёт tester'а (2026-11-14, репродукция на AVD `andromacs_test`, API 35)

Класс: `com.example.andromacs.feature.outline.OutlineScreenTest` — 16 тестов,
**3 падают детерминированно** (два прогона), 13 PASS. Отчёт:
`app/build/reports/androidTests/connected/debug/index.html`.

1. **`tappingParent_foldsItsSubtree`** (`OutlineScreenTest.kt:243`) —
   **тест-сторона**: после S-019/M20 тап по строке (`outline-row-0`) =
   сужение (`onToggleFocus`), свёртка — только шеврон `outline-fold-0`/меню;
   тест кликает строку → no-op. **Решение primary:** перенацелить тест на
   шеврон, ассерты свёртки сохранить без ослабления.
2. **`clockTotal_isShownInTheRow`** (`OutlineScreenTest.kt:104`) —
   **продуктовый баг**: `clockTotal` прокидывается в `OutlineRow`, но **нигде
   не рендерится** (тега `outline-clock-<n>` в UI нет;
   `outline-clock-in-<line>` — пункт меню; строка `outline_clock_total` не
   используется). Индикатор «Время: …» из T-052 потерян при переработках
   строки (предположительно M19/M20 — проверить по истории). **Решение
   primary: продуктовый фикс санкционирован** — минимально вернуть отрисовку
   `clockTotal` в строку с тегом и форматом, которых ждёт тест
   (`outline-clock-0`, ресурс `outline_clock_total`); причину потери записать
   в историю задачи.
3. **`aLongBody_canBeExpandedInPlace`** (`OutlineScreenTest.kt:188`) —
   **тест-сторона**: `onNodeWithText` (exact) не находит узел — тело один
   `Text` с `"line one\n…\nline four"`. **Решение primary:** матчер через
   `substring = true` или тег `outline-body-0` + полный текст; семантику
   «раскрылось на месте» сохранить.

## Раунд 2 (2026-11-14, по итогам полного гейта tester'а)

Первый раунд (коммит `c840891`) починил fold-тест, но два других падают снова;
полный connected-сьют (97 тестов) вскрыл ещё 3 хронических падения вне outline.
Объем задачи расширен primary: **цель — 0 failures во всём connected-сьйте**.

1. **`clockTotal_isShownInTheRow`** — продукт корректен (clockTotal
   рендерится), но тег `outline-clock-0` лежит внутри `Column` под
   `combinedClickable` (merge descendants) → в merged-дереве не виден.
   **Решение:** в тесте `onNodeWithTag(..., useUnmergedTree = true)`.
2. **`aLongBody_canBeExpandedInPlace`** — тот же root-cause («unmerged tree
   contains 1 node»). **Решение:** `useUnmergedTree = true` для
   `outline-body-<startLine>`.
3. **`SettingsScreenTest::availableEngine_showsVersionsAndSave` и
   `::appVersion_isShown`** — «29.1» / «9.9.9 (42)» ниже фолда скролла.
   **Решение:** `performScrollTo()` (или scroll-к секции) перед ассертом;
   ассерты не ослаблять.
4. **`FolderSetupScreenTest::mirrorStatus_showsExternalChangeDetails`** —
   два узла «inbox.org» (файл-лист + external-changes), неоднозначность.
   **Решение:** дизамбигуация на стороне теста (тег секции/индекс/предок),
   семантику ассерта сохранить.

Если любой из пп. 3–4 окажется продуктовым багом (не тест-сторона) —
остановиться и описать в отчёте, продукт без санкции primary не менять.
Продуктовый код outline (clockTotal) НЕ трогать — он подтверждён гейтом
(E2E 30/30a/35 PASS).

## Acceptance criteria

- AC-1: `OutlineScreenTest` — 0 failures (проверка tester'ом на эмуляторе).
- AC-2: root-cause каждого из 3 падений записан в «Истории изменений» этого файла.
- AC-3: продуктовое поведение не изменено, кроме задокументированных багфиксов.
- AC-4: остальные instrumented-тесты не сломаны (компиляция androidTest чиста).

## Definition of done

- AC выполнены; `scripts/check.sh` зелёный (проверяет tester).
- Обновлён только этот файл задачи (STATE/BACKLOG/CHANGELOG консолидирует
  primary — задача идёт параллельно с T-141/T-143).
- Коммиты — не делать.

## Необходимые тесты

- Существующие instrumented-тесты класса (починенные); при продуктовом фиксе —
  новый unit/instrumented тест на регресс.

## Риски

- Падения могут оказаться симптомом продукта (outline-экран) → митигация:
  классификация до правки, продуктовые изменения — через primary.
- Хрупкость Compose-тестов (тайминги) → idle-ожидания вместо sleep.

## Зависимости

- От: отчёт tester'а (воспроизведение); на: T-146 (миграция навигации опирается
  на зелёные back-тесты outline).

## Оценка сложности

S–M (зависит от root-cause)

## Затронутые файлы

- `app/src/androidTest/java/com/example/andromacs/feature/outline/OutlineScreenTest.kt`
- при продуктовом баге: `app/src/main/.../feature/outline/*` (минимально)

## Запреты

- НЕ запускать Maestro/полный E2E; НЕ удалять и не «скипать» тесты вместо починки;
  НЕ править STATE/BACKLOG/CHANGELOG; НЕ коммитить.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-14 | Создано (план архитектурного оздоровления) |
| 2026-11-14 | Реализовано. **root-cause падения 1** (`tappingParent_foldsItsSubtree`): тест кликал `outline-row-0`; после S-019 (ba795a5, T-109) тап по строке = `onToggleFocus` (сужение), свёртка живёт на шевроне `outline-fold-<line>` (`clickable { onToggle(headline) }`). Тест перенацелен на `outline-fold-0`; ассерты `Measure the screw size` (был показан → скрыт) сохранены как были. |
| 2026-11-14 | **root-cause падения 2** (`clockTotal_isShownInTheRow`) — продуктовый баг, но **не «потеря при рефакторинге»**: `git log -S'outline_clock_total' -- OutlineScreen.kt` пуст, а параметр `clockTotal` живёт в `OutlineRow` с самого коммита `176e918` (T-052, «clock in/out and time totals»), где одновременно добавлен и тест. В том же коммите `clockTotal` прокинут `OutlineScreen → OutlineContent → OutlineRow`, но **ни разу не отрендерен**: `outline_clock_total` в `strings.xml` и тег `outline-clock-<line>` не использовались (единственный `outline-clock-*` был `-in-…`/`-out`/`-error`). То есть индикатор «Время: …» не был потерян в M19/M20 — он не был реализован изначально; падение теста было предсуществующим с момента его добавления. **Фикс:** в `OutlineRow` (после `PlanningSummary`, перед телом) добавлен `Text` с `stringResource(R.string.outline_clock_total, ClockEngine.formatDuration(total))`, `testTag("outline-clock-${headline.startLine}")`; рендерится только при `clockTotal != null && !isZero` (нулевые суммы не показываем — иначе строка «Время: 0m» появилась бы у всех строк и зашумила бы UI/E2E). |
| 2026-11-14 | **root-cause падения 3** (`aLongBody_canBeExpandedInPlace`): тело — один `Text` с полным текстом (включая `\n`), `onNodeWithText("line four")` (exact) не матчит подстроку многострочного текста. Матчер заменён на `onNodeWithTag("outline-body-0").assertTextContains("line four").assertIsDisplayed()`; клик по «Показать целиком» и семантика «раскрылось на месте» сохранены. |
| 2026-11-14 | Проверено: `:app:compileDebugAndroidTestKotlin` + `:app:assembleDebug` — BUILD SUCCESSFUL; `:app:testDebugUnitTest` — 273 теста, 0 failures/0 errors. Connected-тесты не запускались (эмулятор — зона tester, AC-1). |
| 2026-11-14 | **Раунд 2 — фиксы тестовой стороны (продукт не тронут).** (1) `clockTotal_isShownInTheRow`: тег `outline-clock-<line>` ищется с `useUnmergedTree = true` — он лежит в `Column` под `combinedClickable`-строкой и в merged-дереве не виден (продукт корректен). Ассерт текста «Время: 1h 30m» в merged-дереве сохранён. |
| 2026-11-14 | (2) `aLongBody_canBeExpandedInPlace`: тот же root-cause (unmerged tree) — `onNodeWithTag("outline-body-<line>", useUnmergedTree = true)`, `assertTextContains("line four")` и `assertIsDisplayed()` сохранены. |
| 2026-11-14 | (3) `SettingsScreenTest::availableEngine_showsVersionsAndSave` и `::appVersion_isShown`: «29.1» / «9.9.9 (42)» / «abc1234, выпускная» ниже фолда `verticalScroll`-колонки — добавлен `performScrollTo()` перед `assertIsDisplayed()`; ассерты не ослаблены. Это тест-сторона, не продуктовый баг. |
| 2026-11-14 | (4) `FolderSetupScreenTest::mirrorStatus_showsExternalChangeDetails`: «inbox.org» есть и в файл-листе (внутри строки с тегом `file:inbox.org`), и в external-changes. Дизамбигуация: `onNode(hasText("inbox.org") and hasTestTag("file:inbox.org").not())` — проверяется именно external-change-узел; продуктовый код не менялся (MirrorStatusSection без тега, обошлись предком). |
| 2026-11-14 | **Проверка раунда 2:** `:app:compileDebugAndroidTestKotlin` — BUILD SUCCESSFUL; `:app:testDebugUnitTest` — 286 тестов, 0 failures/0 errors. Connected-тесты/эмулятор не запускались (верификация — tester, AC-1). |
| 2026-11-14 | **Раунд 3 (2 последних падения connected-сьюта, тест-сторона).** (1) `aLongBody_canBeExpandedInPlace`: `assertTextContains("line four")` без `substring` требует точного равенства, а текст узла — `"line one\nline two\nline three\nline four"` → `assertTextContains("line four", substring = true)`; `useUnmergedTree = true` сохранён. |
| 2026-11-14 | (2) `SettingsScreenTest::appVersion_isShown`: реальный текст из `strings.xml` — «Версия: 9.9.9 (42)» / «Сборка: abc1234, выпускная», `onNodeWithText` (exact) не матчил → оба матчера переведены на `substring = true`; `performScrollTo()` и тег `app-version` без изменений. Проверка: `:app:compileDebugAndroidTestKotlin` — BUILD SUCCESSFUL (connected/эмулятор — tester). |
