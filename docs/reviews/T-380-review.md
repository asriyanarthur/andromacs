# T-380 — независимое ревью (R-REVIEW-IND)

- **Дата:** 2026-12-11
- **Вход:** P-010, актуальный контракт T-380 и `build/review-t380/current.patch`; для контекста — связанные accepted-спеки S-043/S-036/S-020/S-019 и текущие файлы, затронутые diff.
- **Метод:** только статическое ревью. Тесты, сборка, эмулятор/устройство и Maestro не запускались. История реализации и объяснения автора не использовались.
- **Финальный срез:** проверены явные `Modifier.size(48.dp)` для ⌨/✎/⤢, Robolectric-ассерты размеров/contentDescription, фильтр drawer в `70_agenda_home` и финальная дельта закрытия m-1 с длинным basename и bounds всех трёх действий.

## Verdict

**PASS** — **0 blocker / 0 major / 0 minor**. Открытых дефектов нет.

Единственное ранее найденное замечание закрыто. По сообщению автора, профильные 105 JVM/Robolectric-тестов после правки зелёные; ревьюер этот прогон не повторял. Дальнейшее закрытие задачи остаётся за остальными штатными гейтами, visual sanity, деплоем и dogfood владельца.

## Закрытые замечания

### m-1 — **CLOSED**: проверка длинного basename добавлена

В первоначальном варианте `statusLine_longFileAndNarrowingDoNotHideActions` передавал длинные каталоги, но короткий basename `home.org`, который один попадал в status line через `substringAfterLast('/')`. Это не покрывало обязательный сценарий длинного имени файла.

Финальная дельта в `app/src/testDebug/java/com/example/andromacs/feature/outline/OutlineScreenRobolectricTest.kt:653–685` закрывает замечание:

- `relativePath` теперь равен `this-is-a-very-long-outline-file-name-that-must-be-ellipsized.org` (`:662`), поэтому длинный текст действительно проходит через проекцию basename в `OutlineScreen.kt:1486`;
- `outline-status-text` проверяется на displayed (`:669`);
- ⌨/✎/⤢ проверяются на displayed, затем bounds каждого действия сравниваются с bounds `outline-status` (`:671–684`): правая/левая границы и низ не выходят из полосы.

Исходный тест-репродьюсер (замена длинного пути на `home.org` без изменения проверяемого UI) к финальному варианту больше не относится: длинный basename стал непосредственным входом регрессионного сценария. Новых дефектов в дельте не найдено.

## Проверка acceptance criteria

| AC | Статический результат | Доказательства и оговорки |
|---|---|---|
| **AC-1 — верх** | **PASS** | `Scaffold`/`TopAppBar` и `OutlineActionRow` удалены; корень — `Surface` + `Column` (`OutlineScreen.kt:1534–1552`). Список находится в `Box(weight(1f))` после временных баннеров (`:1562–1698`). `outline-back`, outline-вариант `drawer-open`, `outline-action-row` и ресурс `outline_back` удалены; сохранённый `drawer_open` не затронут. Двойного `innerPadding` нет. |
| **AC-2 — status/insets/position** | **PASS** | Единый `systemBarsPadding().imePadding()` (`OutlineScreen.kt:1541–1551`) повторяет принятый паттерн редактора. `OutlineStatusLine` — последний элемент корневой `Column`, после контента/find-панели (`:1640–1725`, `:2044–2080`). Loading/Loaded/Error различены; Loading получает `загрузка… <file> (Outline)`, Error и пустой Loaded — без позиции, действия вне Loaded скрыты (`:1699–1725`, `:2166–2184`, `:2233–2264`). `OutlineStatus.percent` клампит индекс, использует округление `EditorStatus`, одну строку отображает как `Bot`; JVM-кейсы null/empty/first/middle/last/clamp/rounding присутствуют. Позиция вычисляется по `rowIndexOf(point)` и текущим `rows`, а не по scroll offset (`:1703–1705`). |
| **AC-3 — действия/a11y** | **PASS** | Порядок ⌨/✎/⤢ сохранён (`OutlineScreen.kt:2233–2264`). ⌨ вызывает `showKeyboardFromTap`; ✎ сначала `releaseFocusForNavigation`, затем прежний callback; ⤢ вызывает `onClearNarrowing` и зависит от `loaded && narrowing.isActive` (`:1710–1724`, `:2136`, `:2255–2263`). Сохранены testTag и contentDescription. В финальном patch каждый из трёх `IconButton` имеет явный `Modifier.size(48.dp)`; Robolectric проверяет ширину/высоту ≥48 dp у ⌨/✎ (`OutlineScreenRobolectricTest.kt:598–620`) и contentDescription у ⌨/✎/⤢ (`:535–543`, `:704–721`, `:2830–2843`). ✎ скрыта при `onEdit == null`; автоматического подъёма IME новый код не добавляет. |
| **AC-4 — сужение/mark** | **PASS** | Сужение, основной текст и mark — сегменты левой `Column(weight(1f))`; у всех трёх текстов `maxLines=1` + ellipsis (`OutlineScreen.kt:2197–2231`). Старый mark-overlay удалён из области списка, текст по-прежнему строится через `R.string.outline_mark_region`. `outline-no-mark` остался отдельным временным баннером (`:2028–2041`). Пустой результат сужения сохраняет `outline-narrow-empty-reset` (`:1909–1935`), а ⤢ находится вне этого списка и потому доступен также при пустых `rows`. Финальный Robolectric-кейс использует длинный basename и проверяет `outline-status-text` плюс bounds всех трёх действий (`OutlineScreenRobolectricTest.kt:653–685`). |
| **AC-5 — Back/drawer/регресс** | **PASS** | Удалён только визуальный `onBack` внутреннего `OutlineScreen`. `OutlineRoute.onBack` и `backGuard` сохранены; `backGuard.active/requestBack` по-прежнему обрабатывают pending command и сужение (`OutlineScreen.kt:185–191`, `:520–540`). Удалённый локальный `loggedBack` обслуживал визуальную кнопку; системный pop и событие `ui.outline.back` по-прежнему выполняет нетронутый `AppRoot` (`AppRoot.kt:632–680`), поэтому BackRouting не потерян. Свайп drawer сохранён (`OutlineScreen.kt:1488–1532`), M-x `list-buffers` диспетчеризуется в `onOpenDrawer` (`:988`). M-x FAB и `outline-no-mark` остаются в области списка выше status line (`:2023–2041`). Продуктовые жесты, folding, keymap, scroll и редактор diff не затрагивают. |
| **AC-6 — проверки** | **PASS; прогоны ревьюером не повторялись** | Добавлены JVM `OutlineStatusTest` и Robolectric-кейсы Loading/Error/bounds/point/long narrowing + long basename; прежние edit/widen/keyboard/mark/empty сценарии сохранены. Финальный patch фиксирует 48-dp bounds ⌨/✎, contentDescription всех трёх действий и нахождение ⌨/✎/⤢ внутри status line при длинном basename. `FileDrawerTest` переведён на Loaded + M-x, `BufferDrawerFlowTest` выбирает `outline-mx-fab`/`editor-mx-fab` по semantics и затем `list-buffers`. Все семь outline-вызовов ☰ в Maestro заменены детерминированным M-x путём; 37 использует два системных Back (widen → поиск), 30c проверяет status и действия при IME. В 70 второй файл детерминированно выбирается фильтром drawer; последующий переход «Agenda» от сохранённого фильтра не зависит. Точные ожидания имени в 36/37/40 изменены на `.*….*`; оставшиеся точные `demo.org`/`second.org` относятся к строкам drawer, а не к удалённому заголовку outline. D9 переименован в `d9_outline_afterPage_movesForwardWithoutSnapBack`, требование целой верхней строки удалено, продуктовый scroll не изменён. Сообщённые 105 JVM/Robolectric PASS приняты как результат автора, не независимый прогон; instrumented/Maestro и visual light/dark ревью не выполняло. |
| **AC-7 — dogfood** | **Вне статического verdict** | Подтверждение владельца в diff отсутствует и должно быть получено штатно после деплоя; это не классифицируется как дефект реализации на текущем `in-progress` срезе. |

## Побочные изменения

Запрещённых изменений `EditorScreen`/`EditorStatus`, AppRoot/BackRouting, folding/keymap/Org-репозиториев/save-pipeline, фикстур и сохранённых action-тегов не обнаружено. Новых зависимостей и ADR нет. Дополнительные правки в `100_buffers` и `70_agenda_home` (детерминированный выбор файлов фильтром drawer) и ожидания async-узлов в Robolectric ограничены тестовой проводкой и не меняют продуктовый код.
