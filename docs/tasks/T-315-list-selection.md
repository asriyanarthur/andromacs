# T-315: Выделение строк и движение в списках

- **ID:** T-315
- **Статус:** `done` (закрыт вместе с M80 — 2026-12-08: часть 1 — модель +
  повестка, сделана 2026-12-06; часть 2 — интеграция на четырёх поверхностях —
  влита в фазу B [P-006](../proposals/P-006-everything-is-a-buffer.md), как
  отдельная работа «умирает»)
- **Milestone:** M80
- **Связь со спецификацией:** [S-059](../specs/S-059-mark-copy-yank.md)
  FR-1…FR-4, FR-7
- **Движок:** `нативно`

## Цель

Общий `ListCursor` (из курсора повестки) даёт point в outline/`*Occur*`/
`*Clocktable*`/результатах поиска; `C-SPC` выделяет строки, движение
расширяет, `M-w` копирует видимый текст строк. В повестке — то же на
существующем курсоре.

## Найдено при старте (важно для порядка задач)

У outline, `*Occur*`, `*Clocktable*` и поиска **нет** ни focusable-корня, ни
IME-хоста, ни `onPreviewKeyEvent` — проверить: `grep -rn onPreviewKeyEvent
app/src/main` находит только редактор и повестку. Значит ни аппаратная, ни
экранная клавиатура туда **не доставляет события вообще**, и `C-SPC`/`M-w`
физически некуда повесить. Это ровно то, что строит [S-058](../specs/S-058-emacs-keys-all-modes.md)
FR-1/T-310 («общий клавиатурный слой и `M-x` во всех режимах»).

Поэтому T-315 разбит на две части:

- **часть 1 (сделана):** общая чистая модель `ui/list/ListCursor.kt`
  (`ListCursor` — позиция/шаги/страницы/границы/регион строк/текст региона;
  `ListKey` — единый маппинг клавиш всех списковых поверхностей) + полная
  интеграция на **повестке** (у неё клавиатурный слой уже есть с S-053):
  `C-SPC`, `n`/`p`, `C-v`/`M-v`, `M-<`/`M->`, `M-w`, `C-g`, подсветка фона,
  modeline «Mark · строк N», баннер «Mark is not set»;
- **часть 2 (заблокирована T-310):** курсор+регион на outline, `*Occur*`,
  `*Clocktable*`, результатах поиска. Сюда же — `M-w` через модель строк
  (ключи) и `C-y`/`M-y`-инертность. Контракт частей не меняется: экран
  получает `ListCursor` + `ListKey`, как повестка.

## Файлы (часть 1 — факт)

- `ui/list/ListCursor.kt` (новый) — `ListCursor` (`place`, `moveBy`,
  `moveByPage`, `start`/`end`, `indexOf`, `regionRows`, `regionText`,
  `deltaOf`) + `ListKey` (символьный и аппаратный маппинг, Emacs-имена);
- `ui/edit/KillRing.kt` — `Regions.rowRange` (переиспользован, T-314);
- `feature/agenda/AgendaViewModel.kt` — `AgendaUiState.markKey`, `setMark`,
  `clearMark`, `markActive`, `regionRowsOf`, `regionText(faces)` (текст из
  модели `AgendaWeekText`/`AgendaRowText`, не из Compose);
- `feature/agenda/AgendaScreen.kt` — диспетчер `runListKey`, IME-путь
  (`C-SPC`/`M-w`/`C-g` как коммиты), аппаратный путь, подсветка региона
  (`AgendaRowShell.inRegion`), modeline/banner, тап снимает регион;
- тесты: JVM `ListCursorTest` (23), `AgendaMarkRegionTest` (9);
  instrumented `AgendaScreenTest` +3 (`region_*`).

## Контракт (как реализовано в части 1)

1. Ключи строк: повестка — layout-ключ `AgendaLayout` (`<view/section>-…`);
   outline — `startLine`; occur — индекс; clocktable — ключ строки; поиск —
   `filePath:startLine` (последние четыре — при реализации части 2).
2. `C-SPC` ставит mark на строку под курсором (нет курсора — первая строка);
   повторный `C-SPC` при активном регионе **снимает** его (Emacs
   `deactivate-mark`); `n`/`p`/`C-n`/`C-p`/`C-v`/`M-v`/`M-<`/`M->` двигают и
   расширяют; `C-g`, тап снимают.
3. `M-w` собирает **отображаемый** текст диапазона из модели, строка на
   запись; повестка — её Emacs-формат строки. За пределами viewport тоже.
4. `C-y`/`M-y` в read-only инертны (списки не вставляют — команд в их
   диспетчерах нет).
5. Подсветка — `primaryContainer` (полупрозрачный под курсором); прокрутка
   к point — существующий автоскролл повестки (T-307) не тронут.
6. Журнал `ui.agenda.key command=<emacs-имя> source=hardware|ime`.

## AC — статус

- AC-1: JVM `ListCursorTest` 23/23 — переходы, границы без заворота,
  страницы, границы буфера, регион строк (кламп устаревших ключей), текст,
  маппинг клавиш обеих раскладок. **Выполнено.**
- AC-2: instrumented — выделение/копирование в **пяти** поверхностях.
  **Частично:** повестка (`AgendaScreenTest.region_*` 3/3 зелёные);
  outline/occur/clocktable/поиск — после T-310.
- AC-3: повестка — регион строк и текст копии совпадают с экраном.
  **Выполнено** (`AgendaMarkRegionTest.regionTextCopiesTheModelLinesNotTheViewport`,
  instrumented modeline-count).
- AC-4: наборы зелёные (`:app:testDebugUnitTest` целиком, `AgendaScreenTest`
  88/88); visual light/dark — выполнено; dogfood — ожидает.

## Проверки (факт)

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest          # зелёный
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=\
com.example.andromacs.feature.agenda.AgendaScreenTest   # 88/88, 0 failed
scripts/visual-sanity.sh                   # light/dark читаемо
```

## Запреты (соблюдены)

- Жесты короткого/длинного тапа не изменены (тап лишь дополнительно снимает
  регион перед `onOpen`).
- Автоскролл T-307 не тронут.

## История

| Дата | Что |
|---|---|
| 2026-12-06 | Создано по S-059 (решения владельца в P-004) |
| 2026-12-06 | Круг 2 (dogfood-вопрос владельца): повторный `C-SPC` в повестке снимает регион (Emacs `deactivate-mark`) — до этого регион «залипал». Тест `repeatedSetMarkDeactivatesTheRegion`. Круг: `дефект`. |
| 2026-12-06 | Круг 1, часть 1: `ListCursor`/`ListKey`, повестка (mark/region/`M-w`/подсветка/modeline/баннер), JVM 32 кейса + instrumented 3. Обнаружена зависимость: outline/occur/clocktable/поиск без клавиатурного слоя → часть 2 за T-310 (круги: 1, `спека` — порядок задач в спеке не учитывал отсутствие хоста ввода на четырёх экранах). |
| 2026-12-07 | Часть 2 — **не завершена** (primary, GLM-5.4). Хост ввода после T-310/T-316 готов (`surfaceKeys`), сделан прототип: общий `ui/list/ListSelection.kt` (`ListSelectionState`, `dispatchListKey`, `animateSelectionPage`) + курсор/регион на `*Occur*`. Продуктовая логика по диагностике работала (курсор, регион, копия), но instrumented-тест прототипа нестабилен (после чтения системного буфера обмена из теста `waitUntil`/`assertIsDisplayed` «не досыпают»; чувствительность к порядку тестов в классе) — пакет откачан, чтобы не оставить флейк и функцию без тестов. Прототип — в `git stash` (`stash@{0}`, «WIP T-315 ч.2»). Подводные камни для продолжения: (1) `ListCursor.regionRows` при `mark == null` возвращает строку курсора как «регион из одной строки» — обёртка обязана проверять mark (в VM повестки это делает `regionRowsOf`); (2) копию в instrumented-тесте нельзя проверять через системный буфер без потери стабильности последующих `waitUntil` — нужен внедряемый колбэк копии или отдельный тест-класс; (3) на экране поиска буквы `n`/`p` нельзя перехватывать, пока фокус в поле запроса (передавать фокус поля в `panelOpen` хоста); (4) `*Clocktable*` — один `Text`, а не `LazyColumn`: курсор по строкам таблицы считать по высоте строки, подсветку — спанами, тап — через `TextLayoutResult.getOffsetForPosition`; (5) `M-w` в повестке не снимает mark — [OQ-054](../OPEN-QUESTIONS.md). |
| 2026-12-09 | Статус в файле приведён к архиву: `done`, задача закрыта вместе с M80 (2026-12-08) |
