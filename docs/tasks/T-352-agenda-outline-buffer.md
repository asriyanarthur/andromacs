# T-352: Повестка и outline на буфере — point/mark, тап, спаны

- **ID:** T-352
- **Статус:** `done` (коммит `a126627`, 2026-12-09; круг 5 закрыл ревью round 1: 3 major + 5 minor исправлены, D-7/D-8 отложены с обоснованием; JVM 1348/0, outline Robolectric 85/85, instrumented 140/140, Maestro 11/11 точечно, visual sanity light/dark + WEEK PASS. Деплой/полный гейт — T-354 (M83), пакетное ревью — там же)
- **Milestone / связь:** M83 / [S-061](../specs/S-061-buffer-lists.md) FR-2…FR-5, FR-7
- **Движок (R-ENGINE):** `нативно`

## Цель

Повестка и outline используют `ListBuffer` (T-351): символьный point/mark,
регион и `M-w` по тексту, тап ставит point, открытие — RET/двойной тап;
строковые курсоры этих поверхностей удалены.

## Файлы

- `app/.../feature/agenda/AgendaViewModel.kt`, `AgendaScreen.kt`, `AgendaLayout.kt`
  (AgendaCursor — удалить после миграции), `AgendaRowText.kt` (проекция строк);
- `app/.../feature/outline/OutlineViewModel.kt`, `OutlineScreen.kt`;
- `app/.../ui/list/ListCursor.kt` — удалить, если потребителей не осталось;
- тесты: JVM议程/outline VM + instrumented `AgendaScreenTest`,
  `OutlineScreenTest`/Robolectric-класс (миграция на хук инъекции);
- запрещено: save-pipeline, KeyHost/Keymap API (S-060), testTags строк, журнал.

## AC

- AC-1 (TC-3): символьный регион и `M-w` копии фрагмента в общий kill-ring;
  баннер региона — в символах.
- AC-2 (TC-4): одиночный тап ставит point (не открывает), двойной/RET открывает.
- AC-3 (AC-6 S-061): `AgendaCursor`/`ListCursor` не используются повесткой/outline;
  журнал и testTags сохранены.
- AC-4: затронутые unit/instrumented зелёные; Maestro повестки/outline точечно.

## Карта правок (разведка 2026-12-09)

- Повестка: `AgendaViewModel.kt` — `cursorKey/markKey` (~108–113), движение
  (~596–624), `setCursor/clearCursor` (~636–646), mark/region/regionText
  (~648–715), `rowTexts/rowTextOf` (~723–745); `AgendaLayout.kt` — items/types
  (~23–110), `AgendaCursor` (~423–530, удалить после миграции);
  `AgendaScreen.kt` — `inRegion/onHostCommand` (~1189–1246), рендер строк
  (~1411–1429), `AgendaRowShell` (~2004–2057, спаны point/региона сюда);
  тексты строк — `AgendaRowText.row` / `AgendaWeekText.row` (чистые JVM).
- Outline: `OutlineScreen.kt` — LazyColumn (~1727–1736), теги строк (~2042),
  KeyHost (~1363); курсора строк сейчас нет.
- Буфер: `ListBuffer` (`:core/editor`, T-351 готов). Тексты заголовков
  дней/секций/сетки extracting в чистые билдеры — часть задачи.
- **Жесты-исключения:** тап по заголовку секции = свёртка (S-023, флоу 75/85) —
  сохранить; свайпы/long-press меню не трогать (P-006 §8).
- **Maestro-миграция:** одиночный тап по строке больше не открывает → флоу,
  тапающие строки повестки/outline, переводить на двойной тап/RET. Список
  снять в начале задачи: `grep -n 'tapOn' .maestro/*.yaml` по текстам строк
  (известные: 80 «Задача из прошлого», 35/36 outline-строки; заголовки
  секций 75/85 НЕ трогать). Точечный прогон затронутых флоу обязателен.
- **Тесты:** JVM VM-тесты курсора/региона + instrumented `AgendaScreenTest`,
  `OutlineScreenTest`/Robolectric-класс; копия региона в instrumented —
  внедряемый колбэк, не системный буфер (урок T-315 ч.2).

## Проверки

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=<затронутые>
.maestro/run.sh --only 00,<флоу повестки/outline> --keep-emulator --device emulator-5554
```

## История

| Дата | Что |
|---|---|
| 2026-12-09 | Создано по S-061 (R-TASK). Круги: 0. |
| 2026-12-09 | **Круг 1 (primary, qwen4max): буферная модель повестки реализована, JVM зелёные.** См. «Точка возобновления» ниже. Instrumented-миграция повестки частично, outline/Maestro не начаты. Круги: 1 (не завершён). |
| 2026-12-09 | **Круг 2 (primary, qwen4max): instrumented-миграция повестки ЗАВЕРШЕНА, androidTest компилируется, 134/136 зелёные.** Мигрированы `AgendaScreenTest` (курсор/регион/recenter/ime/week + `itemTap`→doubleClick + `mxHeadingCommand`→waitUntil), `AgendaFocusRestorationTest`, `KeysReviewReproTest` (harness/lineOf/d13), `SharedKillRingFlowTest` (символьный регион: +1 `n` на каждый ассерт строки). ОСТАЛИСЬ 2 page-теста (дефекты миграции круга 1, см. ниже). Outline/Maestro не начаты. Круги: 2 (не завершён; причина доп. круга — дефект). |
| 2026-12-09 | **Круг 3 (primary, qwen4max): 2 page-дефекта ИСПРАВЛЕНЫ, повестка 136/136 зелёная.** Корень: ветка резолва движений в `AgendaScreen.onHostCommand` перехватывала C-v/M-v как `EmacsMotion.SCROLL_UP/DOWN` ( point на pageLines=1), минуя `pageCursor` (скролл окна + кламп + журнал, S-058 FR-3) — реальный дефект, не флаки. Фикс main: исключить SCROLL_UP/DOWN из резолва движений. Фикс теста d12: harness reanchor-ит point по identity при reload (зеркало VM). `page_ctrlV…` усилен стражем «страница ≥ половины окна» + «M-v сохраняет point». Прогон: точечно 2/2, полный R-INSTR 5 классов **136/136** (2 м 04 с), JVM `:app`+`:core:editor` зелёные (15 с). Outline/Maestro не начаты. Круги: 3 (не завершён; причина доп. круга — дефект). |
| 2026-12-09 | **Круг 5 (primary, qwen4max): фиксы независимого ревью round 1** (0 blocker / 3 major / 7 minor): D-1/D-2/D-3 (major) + D-4/D-5/D-6/D-9/D-10 исправлены, D-7/D-8 отложены (мониторинг гейта T-354 / dogfood M83). Новые стражи: reverse-M-w (instrumented), спаны заголовков секций (instrumented WEEK), `OutlinePageClampTest` (JVM, 3), `updateLocale` (JVM), меню-identity (Robolectric), восстановленные edge-блоки page-теста. Тест-онли уроки круга: harness `setRegionContent` без `onSetPoint` не видел движения point; exact-матчер заголовка → substring (ведущий пробел title-Text); merged-семантика склеивает region+foldDescription → unmerged-ассерт; старый edge-ассерт «строка перед курсором за экраном» был вакуумным (неверный формат тега) — честный страж сравнивает с контент-краем (listTop+padTop) и стоит СРАЗУ после C-v (после M-v окно уже вернулось). Прогоны: JVM 1348/0 (20 с), Robolectric 85/85 (11 с), instrumented 6 классов **140/140** (2 м 14 с), Maestro 11 флоу (00,35,39,39a,39b,75,80,85,87,98,fold_persist). Круги: 5 (причина доп. круга — ревью). |
| 2026-12-09 | **Закрытие (primary, qwen4max): visual sanity PASS** (повестка+outline light/dark, спаны point/региона, баннеры в символах, M-w→clipboard, тап→point/ENTER→файл; overlay-баннер — существующий паттерн T-315). Пре-проверка R-PRE-REV пройдена (пути/testTags/журнал/запретные зоны). Независимое ревью R-REVIEW-IND запущено (вход: S-061 + T-352 + diff рабочего дерева). Урок среды: adb C-SPC ест Gboard → C-2 (testing-flaky п.35). |
| 2026-12-09 | **Круг 4 (primary, qwen4max): OUTLINE + Maestro РЕАЛИЗОВАНЫ, всё зелёное.** Outline: буфер из flatten raw-slices (`ListBuffer`), point/mark/goalColumn/меню hoisted в `OutlineScreen`, движения + C-SPC/M-w/RET в `onHostCommand` (SCROLL_UP/DOWN исключены из резолва → `pageCursor`, урок круга 3), тап→point / двойной→меню, спаны point/региона со сдвигом «…», баннер региона в символах, `killRing` проведён через `OutlineRoute`→AppRoot. `withPointRegionSpans`/`tapColumn` вынесены в `ui/list/BufferRowVisuals.kt` (общие с повесткой). Maestro: `doubleTapOn` НЕ распознаётся Compose `combinedClickable` (тайминг между тапами) → миграция на **одиночный `tapOn` (ставит point) + `pressKey: ENTER`** (RET открывает меню/файл; план это санкционирует). Pending/long-press/occur/заголовки секций не тронуты. Прогоны: outline Robolectric **84/84** (+5 новых буферных тестов, 6 меню-тапов→doubleClick, pending→waitUntil), JVM повестки зелёные, instrumented **138/138** (повестка 136 + outline 2 IME, 2 м 14 с), Maestro **9/9** точечно (00,35,39,39a,39b,80,87,98,fold_persist). Код НЕ закоммичен (visual sanity + ревью впереди). Круги: 4 (не завершён; причина доп. круга — объём: outline/Maestro — отдельные этапы плана). |

## Точка возобновления (2026-12-09, ЗАКРЫТО коммитом a126627)

> T-352 закрыт: код+docs в коммите `a126627`, дерево чистое. Проверки круга 5:
> JVM 1348/0, outline Robolectric 85/85, instrumented 140/140 (6 классов),
> Maestro 11/11 точечно, visual sanity light/dark + WEEK-спаны заголовков PASS.
> Ревью round 1 — [отчёт](../reviews/T-352-round1-review.md), карта фиксов —
> «Ревью round 1 и фиксы круга 5» выше. Worktree нет.
>
> **Следующие шаги:** (1) **T-353** (occur/clocktable/поиск/версия на том же
> контракте; clocktable — один Text: спаны + скролл по высоте строки; поиск:
> фокус поля не перехватывает буквы; Maestro-миграция occur-строк флоу `99` —
> паттерн `tapOn`+`pressKey ENTER`; кламп `ListBuffer.lineLength` на пустом
> буфере — наблюдение ревью); (2) **T-354** гейт M83 (перф до/после + замер
> памяти 400k по D-3, visual, Maestro 43/43, деплой, dogfood, пакетное ревью
> R-REVIEW-IND; мониторинг D-7); (3) T-355/T-356 → T-357 (M84).
> Уроки Maestro: `doubleTapOn` не работает с Compose `combinedClickable` →
> `tapOn` + `pressKey ENTER`; text-regex Maestro — FULL-match (п.36).

### Готово и проверено ✅

- **`core/editor/.../ListBuffer.kt`**: реализует `MotionDocument` (переиспользует
  `EmacsMotion` S-047); `text` — `by lazy`, `length` — арифметический getter
  (NFR-1 для outline 400k). `:core:editor:test` зелёный.
- **`feature/agenda/AgendaBufferText.kt`** (НОВЫЙ): `lines(items, state, locale,
  sectionTitleOf)` — строка буфера на каждый `AgendaLayoutItem` (заголовки
  дней/секций/сетка/now + строки задач); `rowText(row, state)`; `rowLineIndices`;
  `shouldFollow(prevLine, curLine, prevRowOrdinal, curRowOrdinal)` — правило
  автоскролла T-307 в проекции offset→строка; `defaultSectionTitle` (ru-константы).
- **`AgendaViewModel.kt`**: `AgendaUiState.cursorKey/markKey` → `point: Int = 0` /
  `mark: Int? = null`. Кэш layout+буфера (`LayoutKey`, пересборка только при смене
  данных/раскладки). `move(command: EmacsMotion.Command, source, pageLines)`;
  `setPoint(offset)`; `setMark/clearMark/markActive`; `regionBounds(): Pair<Int,Int>?`;
  `regionText(): String?` (без faces); `rowTexts(): List<String>` (без faces);
  `cursorEntryOf` через проекцию; `placePointForTodo(source)`; `layoutOf/bufferOf/
  rowLineIndicesOf` (публичные, мемоизированные). Reanchor по identity записи в
  offset-ах (`reanchorPoint`), mark снимается при пересборке. Конструктор:
  `locale`, `sectionTitleOf` (factory тоже).
- **`AgendaScreen.kt`**: буфер строится в экране (remember) + VM (кэш) — идентичны
  по построению. Спаны point/региона внутри строк (`withPointRegionSpans`);
  `AgendaRowShell` — одиночный тап ставит point (`tapColumn` через
  `TextLayoutResult.getOffsetForPosition`, пассивный захват позиции Initial-pass +
  window-координаты), двойной открывает, long-press меню; заголовки дня/сетки/now —
  тап→point (`detectTapGestures`), секции — свёртка. Баннер региона в символах
  (`agenda_mark_region` = «Mark · регион %1$d»). Keymap: `C-f/b`=forward/backward-char,
  `n/p/C-n/C-p`=next/previous-line, `C-a/e`, `M-f/b`; `f/b`=неделя. `onHostCommand`
  резолвит движения по `EmacsMotion.Command.logName`. Колбэки экрана:
  `onMove(Command, String)`, `onSetPoint(Int)`, `regionText: () -> String?`,
  `rowTexts: () -> List<String>`; УДАЛЕНЫ `onCursorMove/onCursorTo/regionRows`.
  Автоскролл: `previousPoint`/`previousLayout` + `shouldFollow`. Страницы —
  `pageCursor` клампит point к видимой строке (колонка сохраняется).
- **УДАЛЕНЫ**: `AgendaCursor` (из `AgendaLayout.kt`), `ui/list/ListCursor.kt`,
  `ListCursorTest.kt`.
- **JVM-тесты мигрированы и зелёные** (`:app:testDebugUnitTest` + `:core:editor:test`
  = 0 падений): `AgendaViewModelTest`, `AgendaCursorContractTest`,
  `AgendaMarkRegionTest`, `AgendaKeymapTest`, `AgendaLayoutTest`.
- **`AgendaCursorFocusTest.kt`** (instrumented) мигрирован полностью (буферный
  харнесс: `bufferOf/pointRowKey/firstRowPoint/movePoint/cursoredState`).

### Готово в круге 2 ✅ (instrumented-миграция повестки)

- **`AgendaScreenTest.kt`** мигрирован ПОЛНОСТЬЮ: курсор/регион/recenter/ime/week
  тесты → offset-модель (`onMove`/`pointRowKey`/`movePoint`/`rowOffset`);
  `setRegionContent` — символьный регион (mark=point, `buffer.text(from,to)`),
  modeline-ассерт считает СИМВОЛЫ (`rowOffset(s,2)-rowOffset(s,0)`), копия M-w —
  `buffer.text(rowOffset0,rowOffset1)`. **`itemTap_opensFileWithoutFocus` →
  `performTouchInput { doubleClick() }`** (одиночный тап больше не открывает).
  **`mxHeadingCommand_usesPendingRowAndRunsOnRowTap` → `waitUntil { cycled != null }`**
  перед ассертом: `combinedClickable` с `onDoubleClick` ОТКЛАДЫВАЕТ `onClick` на
  double-tap timeout — `runOnIdle` проверял слишком рано (урок: тап-тесты с
  `performClick`+мгновенным ассертом ломаются, нужен `waitUntil`/doubleClick).
  Семантика `n/p`: point стартует на первой строке задачи (`firstRowPoint`),
  `n` идёт по строкам буфера ВКЛЮЧАЯ заголовки — число `n` в тестах уменьшено на 1
  там, где раньше первый `n` ставил курсор с null.
- **`AgendaFocusRestorationTest.kt`**, **`KeysReviewReproTest.kt`** (harness
  `applyMark`=mark=point, `bufferOf`/`pointRowKey`/`lineOf(state)`, `rowTextsOf`=
  буфер, `regionText`, убраны `AgendaCursor`/`ListCursor`/`regionRows`),
  **`SharedKillRingFlowTest.kt`** (символьный регион `[mark,point)`: +1 `n` на
  каждый ассерт строки — 2 строки=2×n, 3 строки=3×n до конца последней) мигрированы.
- androidTest КОМПИЛИРУЕТСЯ. Прогон 5 классов: **134/136 зелёные**.

### Осталось ⏳ (порядок)

0. **2 page-теста — ИСПРАВЛЕНЫ кругом 3 (корневой дефект миграции, НЕ флаки):**
   - **Корень (общий для обоих):** `EmacsMotion.Command` содержит `SCROLL_UP`
     («scroll-up-command») / `SCROLL_DOWN` («scroll-down-command») — в РЕДАКТОРЕ
     страницы двигают point на `pageLines` (S-047). Миграция добавила в начало
     `AgendaScreen.onHostCommand` ветку резолва движений
     `EmacsMotion.Command.entries.firstOrNull { it.logName == name }` — она
     ПЕРЕХВАТЫВАЛА C-v/M-v как движения → `onMove` (point на `pageLines=1`), МИМУЯ
     `pageCursor` (скролл ОКНА + кламп point + журнал, S-058 FR-3). В реальном
     приложении C-v/M-v повестки двигали бы point на 1 строку вместо страницы.
     Диагностика (logcat `T352DIAG`, снята): `onHostCommand name=scroll-up-command
     keysBlocked=false` есть, `pageCursor enter` НЕТ → ветка движений съедает команду.
   - **Фикс (main, `AgendaScreen.onHostCommand`):** исключить `SCROLL_UP`/`SCROLL_DOWN`
     из резолва движений (`it != SCROLL_UP && it != SCROLL_DOWN`) — они принадлежат
     повестке через `when` → `pageCursor`. Остальные движения (next-line/forward-char/…)
     rezолвятся как прежде.
   - **`page_ctrlV…`**: тест усилен регрессионным стражем «страница не короче половины
     окна» (`clampedLine >= (visibleBefore-2)/2`) + «M-v: point остаётся, пока строка
     видна» (`assertEquals(beforeBack, state.point)`) — ловит именно этот дефект.
   - **`d12…`**: harness `KeysReviewReproTest` хранил point как OFFSET и не reanchor-ил
     при reload. Фикс (тест): `AgendaHarness.update` теперь reanchor-ит point по identity
     записи + снимает mark (зеркало `AgendaViewModel.reanchored`); добавлен хелпер
     `reanchorPoint(previous, next)` (полная копия логики VM: тот же ключ → то же место;
     identity → следуем; исчезла → ordinal-кламп; заголовок → offset-кламп).
   - **Проверено:** точечный прогон обоих — 2/2 зелёные. Полный R-INSTR затронутых
     классов — см. историю круга 3. **Урок для OUTLINE:** его `onHostCommand` (план п.4)
     тоже НЕ должен резолвить SCROLL_UP/DOWN как движения — у outline свой `pageCursor`
     (OutlineScreen ~1194); повторить исключение, иначе тот же дефект.
6. **Outline — РЕАЛИЗОВАН кругом 4 ✅** (main + `OutlineScreenRobolectricTest`):
   буфер из flatten raw-slices (`ListBuffer`, БЕЗ ellipsis), point/mark/goalColumn/
   меню hoisted в `OutlineScreen`; `outlineKeymap` + движения/C-SPC/M-w/RET;
   `onHostCommand` резолвит движения (SCROLL_UP/DOWN исключены → `pageCursor`);
   тап→point, двойной→меню, long-press/pending не тронуты; спаны point/региона
   со сдвигом «…» (прямой/обратный); баннер региона в символах; `killRing` проведён.
   `withPointRegionSpans`/`tapColumn` → `ui/list/BufferRowVisuals.kt` (общие).
   Тесты: 6 меню-тапов→`doubleClick`, pending→`waitUntil`, +5 новых буферных
   (тап→point/RET/двойной→меню/M-w→killRing/баннер/no-mark). **84/84 зелёные.**
7. **Maestro — РЕАЛИЗОВАН кругом 4 ✅, 9/9 точечно.** УРОК: `doubleTapOn`
   (Maestro 2.10.0) НЕ распознаётся Compose `combinedClickable` — интервал между
   тапами вне double-tap window, меню/файл не открываются. Робастная миграция
   (план санкционирует RET): **одиночный `tapOn` (ставит point) + `pressKey: ENTER`**
   (RET открывает меню строки / файл повестки). Флоу: `35`/`39`/`fold_persist`/`98`
   (outline→меню), `80` (повестка→файл). Pending-тапы (`39a`/`39b`/`87`/`98` после
   pending-команды) — одиночный тап СОХРАНЁН (extendedWaitUntil покрывает задержку
   onClick). Long-press (`36`/`50`/`107`), occur-строки (`99`, T-353 не мигрирован),
   заголовки секций `75`/`85` — НЕ тронуты. Прогон `--only 00,35,39,39a,39b,80,87,98,fold_persist`.
8. **ОСТАЛОСЬ перед закрытием T-352:** (а) visual sanity — **ПРОЙДЕН 2026-12-09
   20:13** (артефакты `build/visual-sanity/t352-agenda/`, `t352-outline-*.png`):
   повестка light/dark без регрессий; тап ставит point (не открывает), `n/n`
   двигают по строкам буфера, C-2+n/n → спан региона через строки + баннер
   «Mark · регион 82» (СИМВОЛЫ), M-w снимает mark и кладёт копию в системный
   буфер (подтверждено clipboard-подсказками Gboard); ENTER открывает файл.
   Outline light/dark без регрессий: point-спан на первой строке, тап→point,
   регион внутри многострочного slice + баннер «Mark · регион 141».
   Overlay-баннер TopCenter перекрывает первую строку контента — СУЩЕСТВУЮЩИЙ
   паттерн T-315 (повестка), outline повторяет санкционированный паттерн
   (план п.6); не регресс T-352, отдельная задача при жалобе владельца.
   Урок среды: adb C-SPC перехватывается Gboard → C-2 (testing-flaky п.35).
   (б) независимое ревью (R-REVIEW-IND) — L-задача; вход ревьюеру: спека S-061 +
   контракт T-352 + `git diff` рабочего дерева (код НЕ закоммичен);
   (в) коммит КОДА (только зелёным — уже зелёное) + docs. Деплой/полный гейт —
   на T-354 (M83).
9. Независимое ревью пакета M83 (R-REVIEW-IND) перед закрытием milestone (T-354).

### Ревью round 1 (R-REVIEW-IND) и фиксы круга 5

Отчёт: [T-352-round1-review.md](../reviews/T-352-round1-review.md) —
0 blocker / 3 major / 7 minor. Вердикт: каркас буферной модели корректен
(проекция, ellipsis-сдвиги, reanchor, SCROLL_UP/DOWN, NFR-1 keystroke, запреты).

| ID | Severity | Решение круга 5 |
|---|---|---|
| D-1 | major | ИСПРАВЛЕНО: `copyRegionCommand` повестки ставит point в конец копии (`bounds.second` до снятия mark) — паритет с outline. Страж: `AgendaScreenTest.region_altW_reverseSelection_leavesPointAtCopyEnd`. |
| D-2 | major | ИСПРАВЛЕНО: `AgendaSectionHeader` получает pointCol/regionCols; спаны на шевроне (col 0) и title-Text (сдвиг −1, пробел ведёт title-Text — регион без дыры); семантика selected/region как у shell. DISPLAY: шеврон+пробел — ОДИН Text (cols 0–1), title-Text остаётся "$title ($count)" (сдвиг −2): точные матчеры тестов и Maestro-regex (full-match!) не ломаются — первая редакция с ведущим пробелом title уронила 75/80/85 («Просрочено.*» anchored). Страж: `AgendaScreenTest.region_spansCoverSectionHeaders` (WEEK; contentDescription-ассерт на unmerged-дереве — merged склеивает region с foldDescription шеврона). |
| D-3 | major | ИСПРАВЛЕНО: один split `rawText` на экран — `bufferRawLines` проброшен в `OutlineContent` параметром `rawLines` (второй `remember(rawText){lines()}` удалён). Замер памяти 400k — на гейте T-354. |
| D-4 | minor | ИСПРАВЛЕНО: `rememberUpdatedState(buffer/rowStartOffsets)` в outline (паттерн повестки, урок D-12); `rowIndexOf/sliceLengthOf` читают свежую проекцию. Тест-репродьюсер (reload посреди анимации) не добавлен — гонка тайминга в harness; фикс статически зеркалит защищённую повестку. |
| D-5 | minor | ИСПРАВЛЕНО: кламп страницы сохраняет local-offset ВНУТРИ slice; чистая `pageClampedOffset` + JVM-страж `OutlinePageClampTest` (3 теста). |
| D-6 | minor | ИСПРАВЛЕНО: `AgendaViewModel.updateLocale` (locale/sectionTitleOf — var, кэш сбрасывается, point reanchor по той же строке с клампом колонки, mark снимается); Route синхронизирует `LaunchedEffect(bufferLocale, sectionTitles)`. Страж: `AgendaMarkRegionTest.updateLocale_rebuildsBufferAndReanchorsPoint`. |
| D-7 | minor | ОТЛОЖЕН до гейта T-354 с мониторингом: Maestro 2.10 не имеет sleep-команды; детерминированный страж требует semantics-маркера point в приложении (правка вне объёма круга). 9/9 зелёные дважды; при флейке на гейте — маркер + extendedWaitUntil. |
| D-8 | minor | ОТЛОЖЕН (предел спан-каретки, санкционирован спекой): конец строки == последний символ, пустая строка без каретки. Проверить на dogfood M83; при жалобе — отдельная задача (визуал каретки). |
| D-9 | minor | ИСПРАВЛЕНО: восстановлены edge-блоки page-теста (кламп не «слишком рано», второй M-v к началу → последние целиком видимые, 60 страниц до конца + инертность у края, M-v с конца). `page_withoutPoint…` ПЕРЕИМЕНОВАН в `page_initialPointOnHeader_scrollsTheWindow_andClampsPoint`: в буферной модели point=0 — существующий point (null-курсора S-058 §8 нет), страница клампит его к видимой строке (FR-3), ассерты «прижат вперёд / не прыгнул в конец». Harness `setRegionContent` получил `onSetPoint` (без него D-1-страж не видел движения point). |
| D-10 | minor | ИСПРАВЛЕНО: identity владельца меню — содержимое slice на момент открытия (`menuRowSignature`); при пересборке меню закрывается, если строка с прежним startLine исчезла ИЛИ её slice изменился. Страж: `OutlineScreenRobolectricTest.rowMenu_closesWhenOwnerRowShiftsOnReload`. |

Наблюдения ревью вне дефектов: `ListBuffer.lineLength` на пустом буфере
(код T-351) — кламп в T-353; harness `KeysReviewReproTest.onMove` без
goalColumn — синхронизировать при усилении покрытия; outline point/mark не
переживают выход с экрана (санкционировано hoisting-решением круга 4);
автоскролл outline ставит начало slice к верху viewport — проверить на
dogfood M83.

### Паттерны миграции тестов (установлены в круге 1)

- Буферные хелперы (см. `AgendaCursorFocusTest`/`AgendaScreenTest`):
  `bufferOf(state) = ListBuffer(AgendaBufferText.lines(AgendaLayout.items(state), state))`;
  `pointRowKey(state)` = ключ item на `buffer.rowOf(point)`;
  `firstRowPoint(state)` = offset первой строки задачи; `rowOffset(state, startLine)`;
  `movePoint(state, cmd) = EmacsMotion.move(bufferOf(state), state.point, cmd).offset`.
- Stateless-экран НЕ ставит point сам (это делает VM): в тестах начальное состояние
  `point = firstRowPoint(base)` / `stateOnRow(N)`, иначе point=0 на заголовке.
- Колбэки: `onMove = { cmd, _ -> state = state.copy(point = movePoint(state, cmd)) }`;
  `onSetPoint = { offset -> state = state.copy(point = offset) }` (тап/поиск/страница).
- Семантика: `n/p` ходят по строкам буфера (ВКЛЮЧАЯ заголовки), `C-f/b` — по символам.
  Начальный point (VM) — первая строка задачи. Reanchor по identity сохранён
  (S-053 FR-8), mark снимается при пересборке (S-061 §8).

### Решения/интерпретации круга 1 (для ревью)

- Reanchor по identity записи в offset-ах СОХРАНЁН (публичное поведение S-053 FR-8),
  хотя edge §8 спеки говорит «clamp»: это супerset (clamp — fallback при исчезновении
  записи). Mark снимается при пересборке — строго по §8.
- Текст буфера строки WEEK/LIST = `AgendaRowText.row(...).text` (БЕЗ колонки времени
  и хвоста тегов — как прежний `regionText`/isearch-корпус). Тап по колонке времени/
  тегам клампится в начало/конец строки.
- `regionText`/`rowTexts` больше не принимают faces (текст буфера palette-independent).

### Решения/интерпретации круга 4 — outline (для ревью)

- **point/mark/буфер/меню hoisted в `OutlineScreen`** (не в VM): экран владеет
  `rows`/`rawText`/`listState`, поэтому буфер (`ListBuffer` из flatten raw-slices)
  и проекция `rowStartOffsets` строятся там; `OutlineContent`/`OutlineRow` получают
  их параметрами. Пересборка только при смене `rows`/`rawText` (NFR-1). Reanchor
  при пересборке — clamp point + mark снять (S-061 §8; identity-reanchor повестки
  не переносится — у outline нет строкового курсора-предшественника).
- **M-w: point = конец копии** (`bounds.second`) — строго S-059 FR-4 / S-061 FR-3.
  **Нюанс для ревью:** region = `[mark, point]`, point всегда один из концов. При
  прямом выделении (mark < point) point УЖЕ конец копии — движение не нужно; при
  обратном (mark > point) конец = mark. Outline явно ставит `point = max` (верно
  для обоих). `AgendaScreen.copyRegionCommand` (круги 1–3) point НЕ двигает —
  корректно для прямого выделения (тесты `SharedKillRingFlowTest` идут прямо),
  обратный случай не покрыт. Расхождение минорное; проверить в ревью пакета
  (outline реализован по спеке, повестку не трогали — R-DISCIPLINE).
- **Текст буфера outline — БЕЗ ellipsis** (`slice.joinToString("\n")`); «…» только
  в display (`rawRow`). Спаны point/региона: slice→display ПРЯМОЙ сдвиг (+1 после
  `slice[0].length`), тап→offset ОБРАТНЫЙ (−1). Регион: start по `shiftStart`
  (>= offset), end по `shiftEnd` (> offset) — как faces/links в `rawRow`.
- **Меню hoisted** (`menuRowLine: Int?`): RET и двойной тап открывают меню строки
  под point; `DropdownMenu` остаётся в `OutlineRow` (якорь строки), expanded по
  совпадению startLine. При смене данных меню исчезнувшей строки закрывается.
- **Журнал outline пишет KeyHost** (`journalCommands=true`, `ui.outline.key`) —
  в отличие от повестки (journalCommands=false, ручной журнал). Новые команды
  (движения/set-mark/kill-ring-save/ret) журналируются хостом автоматически;
  ручной журнал в `onHostCommand` outline НЕ добавлен (без дублей).
- **Maestro:** `doubleTapOn` не работает с Compose `combinedClickable` →
  `tapOn`+`pressKey ENTER` (см. «Осталось» п.7). Это НЕ дефект реализации outline
  (Compose-тест `doubleClick()` зелёный 84/84) — ограничение тайминга Maestro.

### ПЛАН OUTLINE (разведка круга 2 — РЕАЛИЗОВАН кругом 4; оставлен как карта кода)

> Карта кода проверена кругом 2. Строка outline — МНОГОСТРОЧНЫЙ raw-slice
> (заголовок + planning + drawers + body + таблицы), не одна строка как в повестке.
> Буфер = flatten raw-slices видимых строк. Это главный источник сложности.

**Карта кода (`app/.../feature/outline/OutlineScreen.kt`):**
- Публичный `OutlineScreen` (стр. 696) → внутренний `OutlineContent` (стр. 1550)
  рендерит. В `OutlineContent`: `rawLines = remember(rawText){rawText.lines()}`
  (1607), `focusedLine` (1612), `findComputation`/`matchesByRow` (1623–1666),
  LazyColumn (1727) `itemsIndexed(rows, key=startLine)` → `OutlineRow` (1743).
- `OutlineRow` (1964): `slice = OutlineFaceText.rawSlice(rawLines, headline)` (2001);
  `collapsedEllipsis = isCollapsed && entry.hasChildren` (2003); `rawRow =
  OutlineFaceText.rawRow(slice, …, collapsedEllipsis, …)` (2014–2037); локальный
  `refileMenuOpen` (1995); `combinedClickable(onClick = { pending!=null ?
  onPendingTap(entry) : refileMenuOpen=true }, onLongClick = { onToggleFocus })`
  (2047–2069); Text `outline-body-<startLine>` (2137), row `outline-row-<startLine>`
  (2042); truncate-режим — `horizontalScroll(rowScrollState)` (2097) + Initial-pass
  драг (2105). Меню — DropdownMenu (2159+).
- `OutlineFaceText.rawSlice` = `rawLines.subList(startLine, min(firstChild.startLine,
  endLine))` (многострочный). `rawRow`: `base = slice.joinToString("\n")`; при
  collapsedEllipsis вставляет `…` на offset `slice[0].length`, сдвиг faces/links/
  highlights +1 после offset. **Текст буфера — БЕЗ ellipsis** (`base`).
- `outlineKeymap(occurAvailable)` (2800) = `Keymaps.mode(OUTLINE)` + absorb M-s.
  `onHostCommand` (1185): MX/isearch/keyboard-quit/scroll-up-down/occur. Движений/
  mark/kill-ring/ret НЕТ — добавить.
- **Тесты:** androidTest `OutlineScreenTest.kt` = только 2 IME-теста (org-query,
  occur) — тапов строк НЕТ, не трогать. Канон тапов — JVM-Robolectric
  `app/src/testDebug/.../OutlineScreenRobolectricTest.kt` (2428 строк). Меню-тапы
  `outline-row-*.performClick()` на стр. **427, 435, 459, 631, 640, 1241, 1307,
  1489, 1898, 1926, 1951** → `performTouchInput { doubleClick() }` (импорт
  `androidx.compose.ui.test.doubleClick`). Swipe/longClick (493, 1359, 1426, 1451,
  1479, 1486, 1569) НЕ трогать. Pending-тапы (где `pendingCommandId` задан) —
  одиночный тап СОХРАНИТЬ (проверить контекст каждого performClick).

**Референс-паттерны повестки (переиспользовать):** `withPointRegionSpans(text,
pointCol, regionCols, pointColor, regionColor)` (AgendaScreen 2328); `tapColumn(
tapPos, shellOrigin, textBounds, layout, lineLength)` (2356); `AgendaRowShell`
(2060): пассивный Initial-pass `awaitFirstDown`→tapPos + `onGloballyPositioned`→
shellOrigin + `combinedClickable(onClick/onDoubleClick/onLongClick)`.

**Шаги реализации:**
1. **Буфер** в `OutlineContent`: `remember(rows, rawLines, folding) { ListBuffer(
   rows.flatMap { OutlineFaceText.rawSlice(rawLines, it.headline) }) }` + проекция
   row↔offset: кумулятивные размеры slices → `rowStartOffset[i]`, `rowOf(offset)`,
   `localOffset = offset - rowStartOffset[i]`. Пересборка только при смене данных/
   фолдинга (NFR-1).
2. **point/mark hoisted в экране** (`remember`/`mutableIntStateOf`), reanchor при
   смене rows/folding: clamp point, mark снять (S-061 §8). Начальный point=0.
3. **outlineKeymap**: добавить движения (n/p/C-n/C-p/C-f/C-b/C-a/C-e/M-f/M-b/
   M-< /M->), `set-mark-command` (C-SPC), `kill-ring-save` (M-w), `ret` (ENTER) —
   зеркало `agendaKeymap` (2509).
4. **onHostCommand**: резолв движений по `EmacsMotion.Command.logName` → move point
   (**ИСКЛЮЧИТЬ `SCROLL_UP`/`SCROLL_DOWN`** — страницы outline катят окно через свой
   `pageCursor` ~1194, как повестка; иначе дефект круга 3 повторится: C-v двигает point
   на 1 вместо страницы, журнал пуст);
   set-mark → mark=point (повторный снимает); kill-ring-save → `buffer.text(min,max)`
   → clipboard + `killRing?.push`, mark снять, point в конец копии (S-059 FR-4);
   ret → открыть меню строки под point; C-g → снять mark. **Добавить `killRing:
   KillRing?` параметр** в OutlineScreen/OutlineContent (роут передаёт
   `container.killRing`, как повестка).
5. **OutlineRow**: одиночный тап → point (тап→offset: пассивный захват позиции +
   `TextLayoutResult.getOffsetForPosition` → display-offset → ОБРАТНЫЙ сдвиг
   ellipsis (`> slice[0].length` → −1) → `+ rowStartOffset[i]` → onSetPoint).
   Двойной тап → меню. Long-press → сужение (не трогать). Pending → команда
   (не трогать). **Меню hoisted** (`menuRowLine: Int?` в экране) — чтобы RET
   открывал меню строки под point; double-tap ставит его же. Спаны point/региона:
   buffer-offset → local slice → ПРЯМОЙ сдвиг ellipsis (+1 после `slice[0].length`)
   → paint на rawRow. **truncate-режим**: тап x += `rowScrollState.value`.
6. **Баннер региона** (символы) `outline-mark-modeline` + no-mark `outline-no-mark`
   (строки в strings.xml, паттерн повестки `agenda_mark_region`/`editor_no_mark`).
7. **Тесты Robolectric**: мигрировать ~11 меню-тапов → doubleClick; добавить
   tap→point (одиночный НЕ открывает меню), double→меню, RET→меню, C-SPC+движение+
   M-w → символьный фрагмент в **внедрённый killRing** (не системный буфер — урок
   T-315 ч.2), баннер в символах.

**Риски:** многострочный тап→offset в wrap/truncate; сдвиг ellipsis в обе стороны;
кумулятивная проекция row↔offset; hoisting меню для RET; killRing-проводка.
Перф NFR-1 (outline 400k): буфер строить один раз на данные, спаны — 1–2 строки
на keystroke, не пересобирать список.
