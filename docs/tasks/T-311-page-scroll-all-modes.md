# T-311: `C-v`/`M-v` — страницы во всех режимах

- **ID:** T-311
- **Статус:** `done` (2026-12-07 — «ок» владельца по dogfood, закрытие M79)
- **Milestone:** M79
- **Связь со спецификацией:** [S-058](../specs/S-058-emacs-keys-all-modes.md)
  FR-1/FR-3
- **Движок:** `нативно` — прокрутка

## Цель

`C-v`/`M-v` листают страницу в повестке, outline, `*Occur*`, `*Clocktable*`,
результатах поиска и просмотре версии. В повестке курсор остаётся, пока
виден; уехал за край — прижимается к крайней видимой строке.

## Найдено при старте

1. **Outline без клавиатурного слоя (дефект T-310).** В `OutlineScreen` не был
   вставлен скрытый IME-хост (`emacsHost.imeField()`): в composition нет ни
   слушателя клавиш, ни цели фокуса — весь экранный слой outline (`Alt+x`,
   `C-v`, `C-s`) был мёртв, хотя задача T-310 значилась реализованной
   (инструментенного теста на outline не было). Исправлено здесь — без хоста
   страницы outline неоткуда принять.
2. **Спор S-058 FR-3 ↔ S-059 FR-3 о `C-v`/`M-v`.** S-059 перечисляет страницы
   среди движений списка (T-315 ч.1 двигала курсор на страницу), S-058
   требует «едет окно, курсор остаётся». Решение владельца — P-003 §2.1(2):
   «страница строго как в Emacs: едет окно, курсор остаётся, пока виден».
   Реализовано так; регион при активном mark следует за курсором (курсор
   двигается только при уходе за край) — обе спеки выполнены.
3. **Просмотр версии** — это `VersionViewScreen` (снимок файла), а не список
   версий (список — не-цель, P-003 §7). Хост VERSION в T-310 повешен на
   список; страницы/поиск/point-mark просмотра версии делаются в T-316/T-312
   вместе с хостом на самом снимке.

## Файлы (факт)

- `ui/keys/PageScroll.kt` (новый) — `pageRows` (`visible − 2`, минимум 1),
  `distancePx`/`rowsDistancePx` (смещение окна), `textDistancePx`,
  `clampIndex` (клампинг курсора), `visibleRowIndices`; suspend-расширения
  `LazyListState.animateScrollPage` / `ScrollState.animateScrollPage` с
  доводкой верхнего края до целой строки;
- `feature/agenda/AgendaScreen.kt` — `pageCursor`: анимация окна + прижатие
  курсора к видимой строке (вверх — только к целиком видимой) мимо
  автоскролла T-307;
- `feature/outline/OutlineScreen.kt` — `emacsHost.imeField()` (дефект T-310),
  страницы;
- `feature/occur/OccurScreen.kt`, `feature/search/SearchScreen.kt`
  (общий `LazyListState` двух списков результатов, тап по пустому месту
  списка — клавиатура), `feature/clocktable/ClocktableScreen.kt`
  (`ScrollState`, высота viewport/строки из разметки) — страницы;
- `ui/keys/EmacsKeyboardHost.kt`, `EmacsScreenKey.kt` — журнал исполненных
  экранных команд `ui.<screen>.key` (M-x журналируется экраном, без дубля);
- тесты: JVM `PageScrollTest` (13); instrumented `OccurScreenTest`,
  `OutlineScreenTest`, `SearchScreenTest`, `ClocktableScreenTest` (+1
  страница в каждом), `AgendaCursorFocusTest` (+2 `page_*`), общий помощник
  `androidTest/.../ui/keys/ScreenKeyTestSupport.kt`.

## Контракт (как реализовано)

1. `PageScroll.pageRows(visible) = max(1, visible − 2)` — чистая; перекрытие
   2 строки.
2. Списки: смещение = `(visible − 2) × средняя высота видимой строки` —
   заголовки дней/часовые линии повестки не крадут перекрытие; для текста —
   `viewport − 2 × высота строки`. Клампинг на границах — сам скролл; окно,
   не сдвинувшееся на краю, не доводится (M-v у начала не «подталкивает»
   список). Без пересборки списка.
3. Emacs листает целыми строками: после пиксельной прокрутки верхний край
   доводится до границы первой видимой строки (несколько px, вторая короткая
   анимация); нижняя строка может остаться срезанной — как в Emacs.
4. Повестка: после анимации курсор остаётся на строке, пока она видна;
   уехал за viewport — `onCursorMove` на первую (вниз) / последнюю ЦЕЛИКОМ
   видимую (вверх) строку; `previousKey` обновляется сразу — автоскролл
   «следуй за курсором» (T-307) не срабатывает второй раз. Без курсора
   страница лишь катит окно (курсор не появляется сам). В конце списка окно
   останавливается, курсор не прыгает к последней строке (Emacs,
   `scroll-error-top-bottom` = nil).
5. Редактор — без изменений (S-047). `C-v` в полях ввода — системная вставка
   (панель владеет клавиатурой, FR-7).
6. Журнал `ui.<screen>.key command=scroll-up-command|scroll-down-command
   source=hardware|ime` (S-058 NFR; в повестке — `ui.agenda.key`).

## AC — статус

- AC-1: JVM `PageScrollTest` — `pageRows` (мало строк → 1), смещения,
  клампинг — 13/13. **Выполнено.**
- AC-2: instrumented — страница на каждой поверхности, клампинг на границах:
  `occurCtrlV_*`, `ctrlV_scrollsAPage_*` (outline, перекрытие проверено по
  `firstVisibleItemIndex`), `ctrlV_scrollsTheResultsPage_*`,
  `ctrlV_scrollsTheReportPage_*`; версия —
  `VersionViewScreenTest.ctrlV_scrollsAPage_altVBack_andThePointStaysVisible`
  (T-316). **Выполнено.**
- AC-3: повестка — `AgendaCursorFocusTest.page_ctrlV_*` (курсор виден после
  каждой из 60 страниц, прижатие к первой/последней видимой, M-v не двигает
  видимый курсор, журнал), `page_withoutCursor_*`. **Выполнено.**
- AC-4: `:app:testDebugUnitTest` зелёный; затронутые instrumented классы:
  occur 35, outline 79, search 9, clocktable 14, `AgendaScreenTest` 88/88,
  `AgendaCursorFocusTest` 17/17, `AgendaFocusRestorationTest` — зелёные
  (один экаунт-флейк — testing-flaky п.23, на повторе 88/88); `check.sh` —
  на гейте; visual — на деплое пакета; dogfood — ожидает.

## Проверки (факт)

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest --tests "*PageScroll*"
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=<FQCN>
```

## Dogfood (R-DEPLOY)

1. Повестка: `n` (курсор на строке) → `Ctrl+v` → список проехал почти на
   экран; строка курсора остаётся видимой (уехала — курсор на первой видимой).
2. Повестка: `Alt+v` → страница назад; курсор на месте, пока строка видна.
3. Outline → тап по списку (клавиатура) → `Ctrl+v`/`Alt+v`: окно едет с
   перекрытием в две строки, верхняя строка всегда целая.
4. `*Occur*` / результаты поиска: то же; у последней строки `Ctrl+v` ничего
   не делает.
5. `*Clocktable*`: `Ctrl+v` листает отчёт на две строки меньше экрана.
6. В поле поиска/фильтра `Ctrl+v` — вставка, а не страница.

## Запреты (соблюдены)

- `C-v` в редакторе и системная вставка в полях не тронуты.
- Автоскролл «следуй за курсором» (T-307) не изменён.

## История

| Дата | Что |
|---|---|
| 2026-12-06 | Создано по S-058 (решения владельца в P-003) |
| 2026-12-07 | Страницы просмотра версии — в T-316 круг 1 (`VersionCursor`/`VersionViewport`, прижатие point к видимой строке); хост: слушатель на корне, `originPx` доводки. |
| 2026-12-06 | Круг 1: `PageScroll`, повестка (окно + клампинг), outline/occur/поиск/clocktable, журнал, JVM 13 + instrumented 6. Найден и закрыт дефект T-310 (IME-хост outline не был в composition). Круги: 1; правки тестов по ходу — пиксельная ось скролла в семантике, IME меняет viewport между нажатиями, тег строки повестки. Модель: primary (GLM-5.4). |
| 2026-12-07 | Круг 2 — независимое ревью ([отчёт](../reviews/M79-M80-keys-isearch-review.md)): D-12 исправлен (`pageCursor` читает список после анимации); D-9 признан ложным положительным (доводка идёт до `viewportStartOffset` — верхнего видимого края; инвариант теста поправлен). Круги: 2. |
| 2026-12-07 | Закрыто с M79: dogfood владельца «ок»; архив — [M79](../history/milestones/M79.md). |
