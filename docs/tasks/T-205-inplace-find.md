# T-205: Inplace-поиск в outline — панель «Найти» + подсветка совпадений

- **ID:** T-205
- **Статус:** `done` (2026-11-15 — реализовано, проверки зелёные; коммит за primary)
- **Milestone:** M44
- **Связь со спецификацией:** S-037 (FR-S1…FR-S6, TC-5, TC-6 частично, TC-8)

## Контекст

T-203 дал `TextFind.matches(text, query)` (:core:parser). T-202/T-204
привели `OutlineScreen.kt` к финальной форме M44 (без выделения; меню с
TODO/DONE). Нужен поиск «на месте» по видимым строкам открытого/суженного
outline: панель над списком, живая подсветка, навигация ‹ › со счётчиком.
Видимые строки — `rows` из VM (narrowing/folding соблюдаются автоматически);
текст строки — `OutlineFaceText.rawSlice(rawLines, headline)` (уже в `OutlineRow`).

## Описание работы

1. **Панель (FR-S1).** Новый composable (файл `OutlineFindPanel.kt` в
   feature/outline или приватный в OutlineScreen — на усмотрение):
   `Row` ~48–56 dp: `TextField`/`BasicTextField` (моно AppMono, hint —
   `outline_find_hint` «Искать в открытом файле», singleLine, imeAction=Next),
   счётчик `outline_find_count` «%1$d/%2$d» (testTag `outline-find-count`),
   кнопки ‹ › (testTag `outline-find-prev`/`outline-find-next`, enabled при
   total>0) и ✕ (`outline-find-close`); testTag панели `outline-find-bar`.
   Разместить в `OutlineContent` над `LazyColumn` (под `NarrowingBanner`).
2. **Вход.** Пункт «Найти» (`outline_find`) в ⋮-меню top bar, testTag
   `outline-find-open`, enabled как `canNarrow` (Loaded + непустой документ);
   клик → `findOpen = true` + `AppLog.event("ui.outline.find_open")`.
   Состояние: `var findOpen by rememberSaveable { mutableStateOf(false) }`,
   `var findQuery by rememberSaveable { mutableStateOf("") }` — в
   `OutlineScreen`/`OutlineContent`. Закрытие (✕) → `findOpen=false`,
   `findQuery=""`, `ui.outline.find_close`; подсветка исчезает;
   файл/narrowing/folding/скролл не меняются (FR-S5).
3. **Совпадения (FR-S2/S-4).** В `OutlineContent`:
   ```kotlin
   // Плоский список совпадений по видимым строкам в порядке строк.
   val findMatches: List<FindMatch> = remember(rows, rawText, findQuery) { ... }
   // FindMatch(rowIndex: Int, startLine: Int, range: IntRange) — range в
   // координатах joined slice (как rawRow строит текст).
   ```
   на `TextFind.matches(slice.joinToString("\n"), findQuery)` для каждой
   строки (`rawSlice`). Пустой/blank запрос → пустой список.
   `var currentIndex by remember(findMatches) { mutableStateOf(0) }` — сброс
   на 0 при изменении совпадений (Edge case S-037 §8). ‹ ›: `currentIndex =
   (currentIndex ± 1 + size) mod size`; журнал `ui.outline.find_next` /
   `find_prev` с атрибутом `matches` (запрос НЕ логировать, FR-S6).
   `LaunchedEffect(currentIndex)` → `listState.scrollToItem(rowIndex)`.
   Счётчик: `(if total==0) 0/0 else currentIndex+1/total`.
4. **Подсветка (FR-S3).** `OutlineFaceText.rawRow` — новые параметры
   `highlights: List<IntRange> = emptyList()`, `currentHighlight: IntRange? = null`,
   `highlightStyle: SpanStyle? = null`, `currentHighlightStyle: SpanStyle? = null`
   (или один data-holder `RowFindHighlight` — на усмотрение, но контракт:
   диапазоны в КООРДИНАТАХ СРЕЗА (до вставки «…»), rawRow сдвигает их при
   `collapsedEllipsis` так же, как faces/links). `addStyle(background…)` —
   слой поверх граней; ссылки остаются кликабельными. В `OutlineRow` передать
   диапазоны строки из `findMatches` и current (если строка — текущая).
   Цвета: все совпадения `MaterialTheme.colorScheme.primaryContainer`,
   текущее `tertiaryContainer`.
5. **Строки ресурсов:** `outline_find` («Найти»), `outline_find_hint`,
   `outline_find_count` («%1$d/%2$d»), contentDescription кнопок:
   `outline_find_prev` («Предыдущее совпадение»), `outline_find_next`
   («Следующее совпадение»), `outline_find_close` («Закрыть поиск»).
6. **Тесты:**
   - JVM `OutlineFaceTextTest`: ≥4 кейса TC-5 — фон на диапазонах; current —
     отдельный стиль поверх; «…»+highlights — офсеты согласованы (совпадение
     после первой строки сдвинуто); ссылки при подсветке кликабельны.
   - Instrumented `OutlineScreenTest`: ⋮ → «Найти» → панель видна; ввод →
     счётчик «1/N»; › → «2/N»; ✕ → панели нет (только компиляция
     `:app:compileDebugAndroidTestKotlin`, прогон — T-206).
   - Maestro `.maestro/38_outline_find.yaml` (новый, заменяет удалённый
     38-й): demo.org → ⋮ → «Найти» → `inputText` подстроки из тела →
     счётчик >0 → тап › → счётчик изменился → ✕ → панель скрыта. НЕ запускать.
7. **CHANGELOG** (Unreleased): пункт про inplace-поиск.

## Acceptance criteria

- AC-1: TC-5 зелёный; `:app:testDebugUnitTest` зелёный.
- AC-2: панель открывается/закрывается из ⋮/✕; подсветка живая при вводе;
  ‹ › циклически, счётчик корректен («0/0» при пустом запросе/без совпадений);
  список докручивается к текущему совпадению.
- AC-3: поиск только по ВИДИМЫМ строкам (свёрнутые потомки и narrowing-скрытые
  не участвуют); файл/narrowing/folding не изменяются.
- AC-4: события `ui.outline.find_open/find_next/find_prev/find_close` в
  журнале, текст запроса — НЕТ (приватность, FR-S6).
- AC-5: `:app:compileDebugAndroidTestKotlin` + `:app:lintDebug` зелёные.

## Definition of done

- AC выполнены; обновлены этот файл, CHANGELOG; коммит primary:
  `feat(outline): inplace-поиск с подсветкой совпадений (S-037, T-205)`.

## Необходимые тесты

- JVM: FaceText ≥4 (+TextFind из T-203 покрывает ядро); instrumented ≥3
  (прогон T-206); Maestro флоу 38 (прогон T-206).

## Риски

- Производительность на большом файле (home.org ~1200 строк): расчёт только
  в `remember(rows, rawText, query)` по видимым строкам LazyColumn — NFR-1;
  при вводе каждый символ пересчитывает — приемлемо (подстрочный поиск O(n)).
- Пересечение «…»/ссылок/подсветки — явные тесты (TC-5).
- rememberSaveable для String — стандартно; для currentIndex — обычный remember.

## Зависимости

- От: T-203 (TextFind), T-204 (финальный вид OutlineScreen.kt — строго после);
  на: T-206.

## Оценка сложности

M

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/outline/{OutlineScreen.kt, OutlineFaceText.kt, OutlineFindPanel.kt(новый?)}`
- `app/src/main/res/values/strings.xml`
- `app/src/test/.../OutlineFaceTextTest.kt`
- `app/src/androidTest/.../OutlineScreenTest.kt`
- `.maestro/38_outline_find.yaml` (новый)
- `CHANGELOG.md`

## Запреты

- Не трогать `:core:*`, VM-логику rows (готова), TODO/DONE-слой T-204 (только
  сосуществование в OutlineScreen.kt).
- Не делать regex/фильтрацию строк (occur) — только подсветка (решение владельца).
- Не запускать эмулятор/instrumented/Maestro; НЕ коммитить; демоны остановить.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-15 | Создано (primary) |
| 2026-11-15 | Реализовано (executor): `OutlineFindPanel.kt` (новый, +`FindMatch`), пункт «Найти» в ⋮ (testTag `outline-find-open`, enabled = canNarrow), состояние `findOpen`/`findQuery` — `rememberSaveable` в `OutlineScreen`, совпадения `remember(rows, rawText, query)` по `rawSlice` видимых строк, циклические ‹ › с докруткой списка и счётчиком «0/0», подсветка в `OutlineFaceText.rawRow` (`highlights`/`currentHighlight`/`highlightStyle`/`currentHighlightStyle`, диапазоны в координатах среза, сдвиг «…» той же механикой, ссылки кликабельны), 6 строк ресурсов. Тесты: JVM `OutlineFaceTextTest` +5 (38 в классе, всего 501, 0 failures); instrumented `OutlineScreenTest` +4 (только компиляция); Maestro `.maestro/38_outline_find.yaml` (запрос «текст», 2 вхождения). `:app:lintDebug` зелёный. |
