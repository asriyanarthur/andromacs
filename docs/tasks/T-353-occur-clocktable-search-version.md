# T-353: Occur, clocktable, поиск, версия — тот же буферный контракт

- **ID:** T-353
- **Статус:** `done` (коммит `48cbef9`; круг 2 закрыл ревью round 1: 0 blocker/0 major/7 minor — D-1/D-2/D-5/D-6/D-7 исправлены, D-3/D-4 отложены на dogfood M83 с обоснованием; JVM зелёные, instrumented 90/90 (3 класса), Maestro 00,99,37 — 3/3, ранее 6/6 с 101/105/95; visual light+dark PASS. Деплой `48cbef9` — [реестр](../history/deployments.md); полный гейт M83 — T-354)
- **Milestone / связь:** M83 / [S-061](../specs/S-061-buffer-lists.md) FR-2, FR-5, FR-6
- **Движок (R-ENGINE):** `нативно`

## Цель

Остальные списковые поверхности на `ListBuffer`: point/mark/регион, спаны,
тап→point; clocktable (один Text) — скролл к point по высоте строки;
поиск — фокус поля не перехватывает буквы; версия — read-only буфер.

## Файлы

- `app/.../feature/occur/OccurScreen.kt` (буфер/point/mark hoisted, keymap,
  строки-спаны/тап, баннеры); `OccurViewModel.kt` — без правок (снапшот в VM);
- `app/.../feature/clocktable/ClocktableScreen.kt` (буфер из `table.lines()`,
  спаны по всему тексту, скролл к point по высоте строки, тап→point);
- `app/.../feature/search/SearchScreen.kt` (буфер отображаемого списка
  результатов, движения после ухода фокуса из поля, тап→point+фокус хосту);
- `app/.../feature/versions/FileVersionsScreen.kt` — **проверка паритета**
  (контракт буфера уже реализован T-316: `VersionCursor`+`ListMotionDocument`,
  тап→point, M-w→kill-ring+point в конце копии; см. «Решения» ниже);
- `app/.../ui/AppRoot.kt` — `killRing = container.killRing` в Occur/Clocktable/
  Search роуты; `app/src/main/res/values/strings.xml` — баннеры региона;
- `core/editor/.../ListBuffer.kt` — кламп `lineLength` пустого буфера
  (наблюдение ревью T-352) + JVM-страж;
- тесты: instrumented `OccurScreenTest`, `ClocktableScreenTest`,
  `SearchScreenTest`, `VersionViewScreenTest` (прогон); Maestro `99`, `37`
  (миграция тап→point+ENTER);
- запрещено: isearch-reveal T-333 (сохранить), save-pipeline, testTags строк,
  KeyHost/Keymap API (S-060), журнал `ui.<screen>.key` (пишет хост).

## Карта правок (разведка 2026-12-09)

- **Occur** (`OccurScreen.kt`, 863 стр.): `OccurScreen` L205; LazyColumn
  L646–689 (`itemsIndexed(matches, key=line)`), строка `OccurMatchRow` L772
  (Row `occur-match-N`, clickable→jump, номер 56.dp + текст maxLines=2);
  `onHostCommand` L398 (MX/isearch/C-g/страницы `animateScrollPage`);
  `occurKeymap` L860 (только Absorb M-s). Буфер = `matches.map { it.text }`
  (1 строка снапшота = 1 строка буфера; номер строки — вне буфера, как колонка
  времени повестки). Point/mark/goalColumn hoisted (паттерн outline T-352);
  тап→point (`tapColumn`+`TextLayoutResult`), двойной/RET→jump; страницы —
  кламп point к видимой строке (PageScroll, урок круга 3 T-352: SCROLL_UP/DOWN
  исключить из резолва движений).
- **Clocktable** (`ClocktableScreen.kt`, 657 стр.): один `Text` L610 (softWrap=
  false, AppMono, verticalScroll+horizontalScroll, `onTextLayout`→tableLayout);
  isearch-reveal T-333 L263–287 — СОХРАНИТЬ; `onHostCommand` L302; keymap L654.
  Буфер = `table.lines()`; спаны point/региона по offset-ам всего текста
  (поверх find-спанов); скролл к point — по `getLineTop/Bottom` (минимальный,
  как reveal); тап по Text→`getOffsetForPosition`→point (+подъём клавиатуры,
  S-058 FR-2); RET не привязан (открывать нечего).
- **Search** (`SearchScreen.kt`, 802 стр.): поле `search-input` L300
  (`queryFocused`), KeyHost L291 (`panelOwned = queryFocused || mxSheetOpen`
  — буквы при фокусе поля резолвятся картой PANEL = Unbound, FR-6 уже
  структурно защищён — страж TC-5); два списка: файловый L416
  (`SearchResultRow` L673: todo-колонка 64.dp + headline + позиция) и
  контентный L578 (`ContentResultRow` L612: hit.text + позиция). Буфер =
  отображаемый список (`headline` / `hit.text`; позиция — вне буфера).
  Тап→point + фокус хосту (иначе ENTER при фокусе поля уходит в IME);
  двойной/RET→open. `onHostCommand` L193, keymap L799.
- **Version** (`FileVersionsScreen.kt` L372+): `VersionCursor` (point/mark/
  afterCopy), `ListMotionDocument(text.lines(), endsWith("\n"))`, визуальные
  C-n/C-p (паритет редактора T-273), тап→point L879–898, M-w→clipboard+
  killRing L617–637, C-g снимает mark. Контракт S-061 выполнен — правок нет.
- **Общее**: `ui/list/BufferRowVisuals.kt` (`withPointRegionSpans`/`tapColumn`),
  `EmacsMotion`/`ListBuffer` (`:core:editor`), `PageScroll`, `KillRing`
  (`ui/edit`), баннеры — паттерн outline (`outline-mark-modeline`/
  `outline-no-mark`, `editor_no_mark`).
- **Maestro**: `99_occur.yaml` — тап по тексту матча открывает строку →
  миграция `tapOn`+`pressKey ENTER` (doubleTapOn не работает с
  combinedClickable, урок T-352); `37_drawer_search.yaml` — тап по результату
  → то же. `101/105/95/97/39a` — проверить на тапы строк.

## AC

- AC-1 (TC-5): поиск — буквы в поле запроса не двигают point; clocktable —
  скролл к point; occur/версия — регион и `M-w`.
- AC-2: уроки T-315 ч.2 учтены (копия в instrumented — внедряемый колбэк, не
  системный буфер; clocktable — не LazyColumn).
- AC-3: затронутые тесты зелёные; Maestro occur/clocktable/поиска точечно.

## Проверки

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest :core:editor:test
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=<затронутые>
.maestro/run.sh --only 00,<флоу> --keep-emulator --device emulator-5554
```

## Решения/интерпретации круга 1 (для ревью)

- **Версия — без правок кода.** Контракт буфера S-061 (символьный point/mark,
  регион, `M-w`→kill-ring+point в конце копии, тап→point, движения, страницы,
  `C-g`) уже реализован T-316 (`VersionCursor` + `ListMotionDocument`):
  AC-1 «occur/версия — регион и M-w» проверяется существующими тестами
  `VersionViewScreenTest` (зелёные в прогоне круга 1). Миграция на `ListBuffer`
  НЕ делается: (а) `ListBuffer` по FR-1 не несёт завершающий `\n`, а снимок
  версии — файловый текст с ним (`endsWithNewline` — семантика редактора); (б) C-n/C-p
  версии — визуальные строки (паритет редактора T-273, BasicTextField
  переносит), `EmacsMotion` над `ListBuffer` — логические. Перенос сломал бы
  санкционированное поведение T-316/T-273 (R-DISCIPLINE). Расхождение с буквой
  FR-2 («каждая поверхность строит ListBuffer») — осознанное: семантика
  контракта выполнена, модель другая; флаг для пакетного ревью M83.
- **Текст буфера occur** = `match.text` (строка источника); номер строки —
  вне буфера (как колонка времени повестки): тап по номеру клампится в 0.
- **Текст буфера поиска** = headline (файловый список) / hit.text (контентный);
  строка позиции «файл·строка» — вне буфера (тап по ней клампится в конец).
  Буфер — ОТОБРАЖАЕМЫЙ список: смена scope пересобирает буфер, point клампится,
  mark снимается (S-061 §8).
- **Clocktable**: буфер = `table.lines()` (без завершающего `\n`); display-текст
  остаётся `snapshot.table` (reveal T-333 и find-спаны не тронуты). Расхождение
  offset-ов возможно только в самом конце текста с завершающим `\n` (point
  клампится `buffer.length`). Скролл к point — минимальный (строка целиком
  видна — не трогаем), паттерн reveal; страницы клампят point к первой/последней
  ЦЕЛИКОМ видимой строке (начало строки, как версия/Emacs).
- **Поиск, фокус (FR-6)**: защита структурная — `panelOwned = queryFocused ||
  mxSheetOpen` резолвит буквы картой PANEL (Unbound), аппаратный ввод при фокусе
  поля идёт в TextField. Тап по строке результата возвращает фокус хосту
  (иначе ENTER при фокусе поля ушёл бы в IME, а не в `ret`); `C-g` при фокусе
  поля тоже уводит фокус к хосту (комментарий T-310 «C-g снимает фокус/клавиатуру»
  теперь соответствует коду). Страж TC-5: `queryFocus_lettersDoNotMovePoint`.
- **copyRegionCommand — живые mark/point** (не remember-проекция): серия
  инъекций/быстрых клавиш может обогнать рекомпозицию; дефект найден своими
  тестами круга 1 (2 падения), исправлен до ревью. В outline T-352 тот же
  remember-паттерн — там стражи идут с waitForIdle между клавишами; наблюдение
  для пакетного ревью (не правил outline — R-DISCIPLINE).
- **Двойной тап открывает СВОЮ строку** (occur/search): при двойном тапе
  onClick не срабатывает (point мог остаться на другой строке) — onOpen
  передаёт match/result строки напрямую; RET открывает строку под point.
- **Деплой/полный гейт M83 — на T-354** (план спеки §12, прецедент T-352);
  точечные проверки круга 1 — по контракту задачи.

## Dogfood (R-DEPLOY; полный чек-лист M83 — на T-354)

1. **Occur тап/открытие**: M-x occur → список; одиночный тап по строке —
   курсор-спан на символе под тапом, строка НЕ открывается; двойной тап или
   RET — прыжок в файл, «Назад» возвращает список.
2. **Occur регион**: C-SPC (или C-2) на строке, n/n — регион через строки,
   баннер «Mark · регион N» (СИМВОЛЫ); M-w — копия фрагмента (вставить в
   редакторе C-y), mark снят, point в конце копии.
3. **Clocktable**: M-x org-clocktable → отчёт; C-n/C-p/C-f/C-b двигают
   каретку-спан; на длинном отчёте окно скроллится к point; C-SPC+C-e+M-w —
   копия строки отчёта; isearch (C-s) по-прежнему подсвечивает и скроллит к
   матчу (T-333 не сломан).
4. **Поиск, фокус поля**: открыть поиск, набрать запрос — буквы попадают в
   поле, point не двигается; C-g — фокус уходит из поля, n/p двигают point
   по результатам; тап по результату ставит point (не открывает), RET/двойной
   открывает файл.
5. **Поиск, регион**: C-SPC + C-f×k + M-w — копируется фрагмент текста
   результата (не вся строка), баннер в символах.
6. **Версия**: просмотр версии — тап ставит point, C-SPC+движение+M-w —
   копия фрагмента (регрессии нет, поведение T-316).
7. **Тёмная тема**: спаны point/региона и баннеры читаемы в dark на всех
   трёх поверхностях.

## Ревью round 1 (R-REVIEW-IND) и фиксы круга 2

Отчёт: [T-353-round1-review.md](../reviews/T-353-round1-review.md) —
0 blocker / 0 major / 7 minor. Вердикт: буферный контракт реализован верно
(проекция offset-ов clocktable точна для LF включая leading/trailing `\n`;
FR-6 структурно защищён; стражи не вакуумные; запреты соблюдены).

| ID | Severity | Решение круга 2 |
|---|---|---|
| D-1 | minor | ИСПРАВЛЕНО в продукте: возврат фокуса хосту по тапу по результату — на ТАП-DOWN (Initial-pass), не в отложенном onClick; ENTER сразу после тапа резолвится в ret. Страж: `resultTap…` + `assertHostFocused` сразу после performClick (waitForIdle = один кадр, раньше double-tap timeout). Трассировка 37 обновлена. |
| D-2 | minor | ИСПРАВЛЕНО: `rememberUpdatedState(buffer)` в pageCursor ×3 (класс D-4 T-352) — кламп после анимации читает свежую проекцию. |
| D-3 | minor | ОТЛОЖЕН на dogfood M83/T-354: point/регион за ellipsis maxLines=2 невидимы — предел рендера «полная строка в буфере, 2 строки на экране» (класс D-8 T-352); арифметика тапа/копии верна. Фикс (раскрытие строки под point) — UX-решение по dogfood. |
| D-4 | minor | ОТЛОЖЕН на dogfood M83: каретка невидима при point==length/пустой строке — санкционированный предел спан-каретки (D-8 T-352). |
| D-5 | minor | ИСПРАВЛЕНО: blank-таблица clocktable → `emptyList()` буфер (§8: mark не ставится, движения inert). Страж `blankTable_markIsInert_emptyBuffer`. |
| D-6 | minor | ИСПРАВЛЕНО: стражи клампа point страницами ×3 (occur/search — копия региона от сохранённой колонки после C-v×2 + отсутствие строки 0 за viewport; clocktable — копия целиком видимой строки после M-v×2 с конца); tap→focus поиска (assertHostFocused сразу после тапа); reverse-copy ×2 (search/clocktable); occur C-a/C-e доказываются копией всей строки. |
| D-7 | minor | ИСПРАВЛЕНО: после M-w окно следует за point (occur/search — animateScrollToItem строки конца копии, clocktable — scrollPointIntoView), ×3. |

Наблюдения ревью: (2) тап по результату не гасит IME поля — UX-нюанс dogfood;
(3) ИСПРАВЛЕНО паритет: C-g clocktable гасит mx-палитру (как occur);
(6) substring-ассерты баннеров компенсированы точными ring.head() — усиление
на гейте по желанию. Находки ВНЕ diff переданы в T-354: **F-1** (agenda/outline
копируют пустой регион, против S-059 §8; предложен major), **F-2** (outline
copyRegionCommand читает stale remember-проекцию; major-кандидат), **F-3**
(выровнять формулировку S-061 FR-2 об исключении версии).

## История

| Дата | Что |
|---|---|
| 2026-12-09 | Создано по S-061 (R-TASK). Круги: 0. |
| 2026-12-09 | Контракт уточнен картой кода (разведка explore + primary). Кламп `ListBuffer.lineLength` пустого буфера исправлен + JVM-страж (зелёный). Круги: 1 (начат). |
| 2026-12-09 | **Круг 1 (primary, qwen4max): реализация occur/clocktable/search + тесты.** Occur: буфер из текстов снапшота, point/mark/goalColumn hoisted, движения/C-SPC/M-w/RET в keymap+onHostCommand (SCROLL_UP/DOWN исключены → pageCursor с клампом point), тап→point/двойной→jump (`tapColumn`+combinedClickable), спаны поверх occur/find-спанов, баннеры `occur-mark-modeline`/`occur-no-mark`, killRing через AppRoot. Clocktable: буфер из `table.lines()`, спаны point/региона по offset-ам всего текста поверх find-спанов, скролл к point по высоте строки (минимальный, паттерн reveal T-333 — reveal СОХРАНЁН), тап по Text→point (+подъём клавиатуры), страницы с клампом point к целиком видимой строке, RET не привязан. Search: буфер отображаемого списка (headline/hit.text), тап→point+фокус хосту, двойной/RET→open, C-g уводит фокус из поля (FR-6: panelOwned→PANEL-карта, буквы не перехватываются), баннеры. Version: контракт уже выполнен T-316 (VersionCursor+ListMotionDocument, тап→point, M-w→ring+afterCopy) — правок нет, тесты прогнаны. **Дефект круга 1 (исправлен):** copyRegionCommand читал `regionBounds` из remember(mark,point) — серия инъекций обгоняла рекомпозицию → копии не было; фикс — живое чтение mark/point (паттерн повестки), стражи reverseRegionCopy (occur) и contentScope_copy (search). **Дефект круга 1 №2 (исправлен):** пустой регион (mark==point) копировал «» — против S-059 §8; фикс — no-op+баннер (канон версии T-316), стражи emptyRegion_mwIsNoOp ×3. НАБЛЮДЕНИЕ для пакетного ревью: agenda/outline T-352 копируют пустой регион (regionText не null при mark==point) — то же расхождение с S-059 §8, вне объёма T-353 (R-DISCIPLINE). Тесты: JVM app+editor+keys зелёные (18 с); instrumented 6 классов 121 тест (2 падения → фикс → точечно 58/58), после стражей §8/leading-newline — 84/84 точечно (occur/clocktable/search); Maestro 99/37 мигрированы на tapOn+ENTER (трассировка обновлена), 101/105/95/97/39a — тапов строк нет, не тронуты; точечный прогон 00,99,37,101,105,95 — **6/6 PASS**. Visual sanity light+dark occur/clocktable/search — **PASS** (баннеры в символах 36/30/4, регион через строки/по строке отчёта/внутри строки результата, M-w→clipboard подтверждён подсказкой Gboard, no-mark баннер; временные zz-флоу удалены). Уроки visual: (а) реальный org-clocktable начинает таблицу с `\n` — строка 0 буфера пустая, C-e на ней инертен, каретка на `\n` невидима (предел D-8) — страж leadingBlankLine; (б) тап по центру короткой строки клампится в её конец — C-f там инертен (Emacs), жесты visual начинать с C-a/C-n; (в) повторный C-2 при активном mark СНИМАЕТ его (toggle) — последовательности жестов учитывать toggle. |
| 2026-12-09 | **Круг 2 (primary, qwen4max): фиксы независимого ревью round 1** (0 blocker/0 major/7 minor): D-1 (мгновенный возврат фокуса хосту на тап-down — гонка ENTER во флоу 37 устранена в продукте), D-2 (rememberUpdatedState buffer в pageCursor ×3), D-5 (blank-table → пустой буфер), D-6 (стражи: page-кламп ×3, tap→focus, reverse-copy ×2, C-a/C-e occur), D-7 (скролл к концу копии ×3) + паритет C-g clocktable (наблюдение 3). D-3/D-4 отложены на dogfood M83 (пределы спан-каретки, класс D-8 T-352). Находки F-1/F-2/F-3 переданы в T-354. Прогоны: JVM app зелёные; instrumented 3 класса **90/90** (2 падения page-стражей круга 2 — assertIsNotSelected на узле за viewport → assertDoesNotExist, сильнее); Maestro 00,99,37 — **3/3** (ранее 6/6 с 101/105/95). Круги: 2 (причина доп. круга — ревью). |

## Точка возобновления

> T-353 закрыт (код+docs — коммит пакета T-353; хеш в HANDOFF/STATE).
> Следующая задача — **T-354** (гейт M83): вход пакетного ревью — F-1/F-2/F-3
> (§ «Вход пакетного ревью» T-354); перф до/после + память 400k (D-3 T-352),
> visual, Maestro 43/43 шардингом, check-90, деплой + dogfood (чек-лист
> § Dogfood этой задачи + T-354), пакетное ревью R-REVIEW-IND диапазона M83.
> Мониторинг D-7 T-352 и отложенных D-3/D-4 T-353 на гейте/dogfood.
