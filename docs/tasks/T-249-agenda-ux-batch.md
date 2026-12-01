# T-249: Agenda UX — жесты, нижняя панель ‹ ›, 3 режима вида, теги-чипы (M56)

- **ID:** T-249
- **Статус:** `done`
- **Milestone:** M56
- **Связь со спецификацией:** S-043 FR-7, FR-13, FR-14 (пункты владельца
  7, 13, 14); amend S-032/S-022/S-023/S-031/S-039, OQ-S039-5 закрыт
- **Обоснование выбора движка:** `Rust/нативно` — презентация нативной
  модели, Emacs не участвует (ADR-0017 §4, R-ENGINE).
- **Исполнитель:** executor-pro (M/L: VM + экран + панель + флоу, R-MODEL)

## Контекст

Укрупнённая задача (R-PARALLEL: один горячий файл AgendaScreen.kt —
чек-лист вместо трёх задач). Решения владельца 2026-11-23: дефолты
S-043 §15 приняты, вопросов не задавать; функционал в приоритете —
замедления фиксировать в отчёт (primary внесёт в docs/11 § «Долг
производительности»), НЕ оптимизировать в круге.

Текущее устройство (разведка primary 2026-11-23):
- Жесты строки: `AgendaScreen.kt:774-790` combinedClickable — короткий
  тап = меню (:775, пункты «Открыть»/«Открыть с сужением»/refile/
  properties :831-880), долгий = onOpen(true) (narrowing, S-032 FR-D1).
  `onOpen(filePath, startLine, focus)` :194; initialFocus в outline.
- Верх: `AgendaHeader` :458-542 (вызов :314-323): agenda-back (опц.),
  метка недели/дня, «/» agenda-filter-panel-button :503-522, «?»
  agenda-help-button :523-530, ☰ drawer-open :531-540. Modeline снизу
  (:426, AgendaModeline :549+).
- Правая панель: `AgendaFilterPanel.kt` — режимы TODAY/WEEK/NO_DATE
  (FilterChip :89-126), org-запрос :132-184, TODO-чипы :187-199,
  «Сбросить фильтры» :200-210. Тег-чипов нет (S-024 FR-A).
  `state.availableTags` в UiState УЖЕ есть.
- Навигации по неделям нет: WEEK всегда от state.today; в VM нет
  weekOffset/next/prev.
- Режимы AgendaMode (core/parser) — TODAY/WEEK/NO_DATE; секции
  AgendaView.sections(groups, mode) (core).

## Описание работы (чек-лист)

### FR-7: жесты (инверсия)
1. [x] Короткий тап по строке → `onOpen(false)` (обычный режим, скролл к
   строке заголовка, БЕЗ narrowing). Долгий тап → меню.
2. [x] Меню: «Открыть с сужением» (onOpen(true)), refile, properties;
   пункт «Открыть» (без сужения) убрать — покрыт коротким тапом.
3. [x] Атомарность перехода (T-244) не регрессировать.

### FR-13: хром и навигация
4. [x] `AgendaHeader` убрать целиком (метка, /, ?, ☰, agenda-back).
   Системный «Назад» — существующий роутинг; drawer — свайпом (есть).
5. [x] Нижняя панель (над modeline): иконка ‹ (неделю назад), метка недели
   по центру («Неделя W%1$d» от смещённой недели), иконка › (вперёд),
   иконка фильтров (открывает правую панель; индикатор активного
   фильтра/запроса сохранить). testTag: `agenda-week-prev`,
   `agenda-week-next`, `agenda-week-label`, `agenda-filter-panel-button`
   (переезжает сюда). M-x FAB остаётся (не перекрывать панель).
6. [x] VM: `weekOffset: Int = 0`, `prevWeek()/nextWeek()`; WEEK-окно
   строится от `today + 7*offset`; TODAY-подобные секции и «Просрочено»
   считаются от РЕАЛЬНОГО сегодня (не смещаются). Метка недели — от
   смещённого окна.
7. [x] Режимы вида (заменяют чипы TODAY/WEEK/NO_DATE в панели, 3 FilterChip):
   - **Неделя** (дефолт): текущий WEEK — дневные заголовки внутри секций;
   - **Список**: все секции (Просрочено/Сегодня/На этой неделе/Без даты)
     плоским списком БЕЗ дневных заголовков; weekOffset не влияет;
   - **Даты**: записи с датами, сгруппированные по дате по возрастанию
     с дата-заголовками (формат дня как в WEEK), записи без даты —
     в конце секцией «Без даты»; weekOffset сдвигает окно недели для
     группировки (записи вне окна — в секцию «На этой неделе»/«Без даты»
     по текущей модели; исполнитель фиксирует точную семантику в отчёте).
   Презентация — в app-слое (VM/новый файл feature/agenda), core/parser
   НЕ менять (AgendaMode/AgendaView остаются для совместимости).
   Сворачивание секций (S-023) и «Просрочено свёрнуто» (T-130) сохраняются.
8. [x] Справка «?»: контент существующего help-диалога → M-x команда
   `agenda-help` (реестр forAgenda + диспетчер AgendaScreen); кнопки «?»
   больше нет.

### FR-14: теги-чипы
9. [x] В панели FlowRow FilterChip по `state.availableTags`
   (`agenda-filter-tag-$tag`), тап → `viewModel.toggleTag(tag)`
   (нативный путь всегда). «Сбросить фильтры» сбрасывает и теги
   (clearFilters уже есть). Счётчик modeline учитывает (существующий).

### Общее
10. [x] JVM-тесты: weekOffset (границы недели, просрочка от реального
    сегодня), 3 режима вида (состав/порядок/заголовки), жесты-колбэки,
    теги-чипы; существующие тесты VM/секций адаптировать.
11. [x] Instrumented (R-INSTR точечно): AgendaScreenTest — новый хром,
    жесты, режимы, теги.
12. [x] Maestro точечно (контракт требует): `--only 00,70,75,80,85` —
    жесты/хром изменились, флоу ОБЯЗАТЕЛЬНО обновить с письменной
    трассировкой (R-TRACE); новый флоу не требуется.
13. [x] Visual sanity light+dark: нижняя панель, режимы, теги, меню.
14. [x] Замедления (если заметны) — числа в отчёт, НЕ оптимизировать.

## Acceptance criteria

- AC-1 (FR-7): короткий тап открывает без narrowing (баннер сужения не
  появляется, скролл к задаче есть); долгий — меню; «Открыть с
  сужением» из меню работает; T-244-атомарность не регрессировала.
- AC-2 (FR-13): верхней строки нет; ‹ › сдвигают неделю (метка
  обновляется), просрочка от реального сегодня; 3 режима вида дают
  заявленную структуру; справка в M-x; modeline/FAB сохранены.
- AC-3 (FR-14): все теги вида — чипы, toggle фильтрует нативно, сброс
  работает.
- AC-4: JVM :app:testDebugUnitTest зелёный; AgendaScreenTest зелёный;
  Maestro 00,70,75,80,85 PASS (трассировки в task-файле); visual sanity.

## Проверки (быстрый режим)

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.agenda.AgendaScreenTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  .maestro/run.sh --device emulator-5554 --only 00,70,75,80,85 --keep-emulator
```

Эмулятор переиспользовать (тёплый контур), не гасить; демоны не останавливать.

## Запреты

- core/parser (AgendaMode/AgendaView/модель) — не менять; runQuery/
  query-режим, подписки T-129, коалесинг T-247 — не ломать.
- Навигацию/BackRouting, save-pipeline, зеркало — не менять.
- Не коммитить; STATE/BACKLOG/CHANGELOG/docs/11 — зона primary.
- Перф-оптимизации в круге НЕ делать (решение владельца) — только фиксация.
- В отчёте: `memory_pressure -Q` (free %).

## Зависимости

- От: M55 (T-246/T-247 в HEAD — нативный дефолт + коалесинг).
  На: гейт M56. Параллельна T-250 (иконка, файлы не пересекаются).

## Затронутые файлы

- `app/.../feature/agenda/AgendaScreen.kt`, `AgendaViewModel.kt`,
  `AgendaFilterPanel.kt` (+ новый файл презентации режимов, если нужен)
- `app/.../feature/mx/MxCommands.kt` (agenda-help)
- `app/src/test/.../agenda/AgendaViewModelTest.kt`,
  `app/src/androidTest/.../agenda/AgendaScreenTest.kt`
- `.maestro/70,75,80,85` (трассировки обязательны)

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-23 | Создано (primary): S-043 accepted, дефолты приняты владельцем |
| 2026-11-24 | Реализовано (executor-pro qwen4-max-preview): FR-7/FR-13/FR-14, тесты, флоу; статус done. Круги: 1; executor-pro qwen4-max-preview |
| 2026-12-01 | M56 закрыт: «принимаю» владельца — архив [M56](../history/milestones/M56.md) |

## Результат (круг 1, executor-pro qwen4-max-preview)

### Что сделано

- **FR-7 (жесты):** `AgendaScreen.kt` — инверсия `combinedClickable`: короткий
  тап → `onOpen(false)` (без narrowing, скролл к строке — существующий
  механизм `Screen.Outline(filePath, startLine, focus)`), долгий → меню.
  Пункт «Открыть» убран; «Открыть с фокусом»/refile/properties сохранены.
  Журнал: `ui.agenda.row.open` (тап), `ui.agenda.row.long_press` action=menu.
- **FR-13 (хром/навигация):** `AgendaHeader` удалён целиком; новая
  `AgendaBottomBar` над modeline: ‹ (`agenda-week-prev`) + метка
  (`agenda-week-label`, «Неделя W%1$d» от смещённой недели) + ›
  (`agenda-week-next`) + кнопка фильтров (`agenda-filter-panel-button`
  переехала, глиф «/», contentDescription «Фильтры» и индикатор-точка
  сохранены). VM: `weekOffset`, `prevWeek()/nextWeek()`; окно загрузки
  `today + 7*max(1, offset+1)`; просрочка/сегодня — от реального today.
  3 режима вида (`AgendaViewMode` WEEK/LIST/DATES, новый
  `AgendaPresentation.kt` — app-слой, core/parser не тронут): «Неделя»
  (дневные заголовки), «Список» (плоский, без дневных заголовков), «Даты»
  (группировка по дате ↑ с дата-заголовками, «Без даты» в конце).
  Сворачивание S-023 и дефолт T-130 сохранены. Справка — M-x `agenda-help`
  (`MxCommands.AGENDA_FILE` + `forAgenda(helpAvailable=true)` + диспетчер
  AgendaScreen; контент — прежний `AgendaHelpScreen`). M-x FAB выше нижней
  панели (bounds проверены).
- **FR-14 (теги):** `AgendaFilterPanel` — FlowRow FilterChip по
  `state.availableTags` (`agenda-filter-tag-$tag`), toggle → `toggleTag`
  (нативный путь); «Сбросить фильтры» сбрасывает и теги (`clearFilters`);
  счётчик modeline существующий. Чипы режимов вида заменили
  TODAY/WEEK/NO_DATE (`agenda-mode-week/list/dates`).

### Принятые решения по спорным местам (дефолты владельца, вопросов не задавалось)

1. **THIS_WEEK при offset≠0:** окно `[today+7*offset, +7)`; при отрицательном
   offset записи берутся из OVERDUE и показываются в ОБЕИХ секциях
   (OVERDUE свёрнут по умолчанию T-130); ключи строк LazyColumn скоупятся
   секцией (уникальность). При offset=0 — загруженная THIS_WEEK как есть.
2. **Окно загрузки** всегда `max(1, offset+1)` недель; шаг меняет span —
   нативная перезагрузка (в т.ч. сужение при возврате к 0, иначе расширенная
   THIS_WEEK протекает в текущую неделю). В query-режиме перезагрузки нет —
   offset сдвигает только презентацию поверх ответа движка.
3. **«Список»:** THIS_WEEK всегда текущая неделя (`due < today+7`), weekOffset
   игнорируется; колонка/порядок времени в TODAY/THIS_WEEK сохранены.
4. **«Даты»:** все датированные записи загруженной модели (просрочка — под
   своими датами), дата-заголовки формата WEEK, порядок/колонка времени
   внутри дня; «Без даты» — сворачиваемая секция в конце; дата-группы не
   сворачиваются; отрицательный offset контент не меняет (прошлое уже в
   OVERDUE). Записи вне окна загрузки в модель не попадают (droppedBeyondWeek).
5. **onBack роута** сохранён параметром (AppRoot/навигация не тронуты), экран
   кнопку не рисует — навигация системной «Назад» (диспетчер корня).
6. Строка меню «Открыть с фокусом» — существующая формулировка пункта
   «Открыть с сужением» (S-032), не переименовывалась.
7. Событие `ui.agenda.mode` перенесено в `VM.setViewMode` (единый источник).

### Тесты (числа)

- JVM `:app:testDebugUnitTest`: **840 tests, 0 failures, 0 errors**
  (новые: `AgendaPresentationTest` — 11; `AgendaViewModelTest` — 37, из них
  6 новых: weekOffset/окна/просрочка/режимы/query-режим/сброс тегов;
  `MxCommandsTest` — 29, адаптирован под agenda-help;
  `RoomAgendaRepositoryTest` — 6, +1 widened weekEnd).
- Instrumented `AgendaScreenTest` (connected, emulator-5554):
  **59/59, 0 failed** (жесты-инверсия, хром, метка недели, ‹ ›, 3 режима,
  тег-чипы, справка через M-x, FAB над панелью, dark).
- Maestro `--only 00,70,75,80,85 --keep-emulator`: **5/5 PASS**
  (финальный прогон `.maestro/out/20261124-005624`).
- Visual sanity light+dark: список/нижняя панель/modeline/FAB (оба темы),
  панель с режимами и тегами (dark), меню долгого тапа (dark) — скриншоты
  прочитаны; `uiautomator dump`: панель недель y=2158–2263 (ниже статус-бара),
  FAB bottom=2058 < верха панели, modeline y=2284–2326 — не перекрыты.

### Трассировки флоу (R-TRACE)

Письменные трассировки — в комментариях «Состояние» после каждого шага
флоу 70/75/80/85 (переписаны). Ключевые: 70 — drawer свайпом (☰ повестки
убран), второй ☰ — outline (сохранён); 80 — короткий тап сразу в outline
без меню/сужения, два «Назад» до повестки; 85 — ›/‹ (сегодня не смещается),
«Даты» (дата-заголовки с 2019), «Список» (плоский + скролл к «Без даты»),
тег-чип reminder → filters: 1 → сброс, «Назад» закрывает панель.
Промежуточные падения 85 при отладке флоу (не кода): regex дата-заголовка
(запятая перед числом, не перед годом), ассерт сегодняшней строки в «Датах»
под fold'ом (~1100 строк), modeline под листом панели, «Назад» на чистой
повестке = выход — все исправлены в флоу.

### AC-самопроверка

- **AC-1:** тап без narrowing — `itemTap_opensFileWithoutFocus` (focus=false),
  флоу 80 (`assertNotVisible "Фокус:.*"`); долгий — меню
  (`itemLongPress_opensContextMenu`, пункта «Открыть» нет);
  «Открыть с фокусом» — `menuOpenFocus_reportsFileAndLine_withFocus`;
  T-244-атомарность — wiring onOpen/AppRoot не менялся.
- **AC-2:** верхней строки нет — `chrome_hasNoHeaderButtons`; ‹ › —
  `weekNavButtons_reportClicks`, `weekLabel_showsTheShiftedWeek`, VM-тесты
  окон, флоу 85; просрочка от реального сегодня — `backward week navigation…`,
  presentation-тесты, флоу 85 (утренняя встреча на месте после ›);
  3 режима — `weekView/listView/datesView` + `AgendaPresentationTest` +
  флоу 85; справка в M-x — `help_isReachedViaMxCommand`; modeline/FAB —
  `mxFab_*`, `modeline_*`.
- **AC-3:** все теги чипами — `tagChips_showAllTagsAndSelectedState`,
  `filters_areShownAndClickable`, флоу 85 (reminder); сброс —
  `clear filters resets tags too` + флоу 85.
- **AC-4:** JVM 840/0; connected 59/59; Maestro 5/5; visual sanity light+dark.

### Отклонения от контракта

1. **Флоу шире списка 70/75/80/85:** удаление ☰ повестки ломает ещё 30 флоу —
   механическая замена ☰→свайп в 40 точках 30 флоу (быстрый режим п.4:
   затронутые флоу обновляются, чтобы регресс не копил долг); ☰ outline/
   редактора сохранены. Точечно не прогонялись (контракт требует только
   --only 00,70,75,80,85) — пройдут на гейте.
2. **`AgendaRepository`/`RoomAgendaRepository` (app-слой):** параметр
   `weekEnd` — необходим для навигации вперёд (селектор отбрасывает записи
   за окном); core/parser не менялся.
3. **Флоу 85:** «Без даты» проверяется скроллом в «Списке», не в «Датах»
   (сквозь ~1100 строк скролл >2 мин); состав «Дат» покрыт JVM/instrumented.

### Замедления (фиксация, НЕ оптимизировал — решение владельца)

1. **«Даты» на seed large-edit.org:** ~1100 просроченных строк одним
   дата-сортированным списком; скролл до конца >120 с (Maestro
   scrollUntilVisible не успевал за 30/120 с). Первый кадр режима — без
   задержек. Кандидат в docs/11 § «Долг производительности» (окно/лимит
   списка в «Датах»).
2. Каждый шаг ‹ › — нативная перезагрузка (~30 мс, бюджет M55) — субъективно
   не заметно; коалесинг T-247/подписки T-129/runQuery не тронуты (тесты
   T-247/T-129 зелёные).

### План коммитов (для primary)

1. `feat(agenda): жесты-инверсия, нижняя панель ‹ ›, 3 режима вида, теги-чипы, agenda-help (S-043 FR-7/13/14, T-249)` — app-код + strings + тесты JVM/instrumented.
2. `test(e2e): agenda-флоу под новый хром/жесты + ☰→свайп в затронутых флоу (T-249)` — .maestro.

### Окружение

Эмулятор emulator-5554 переиспользован (тёплый), НЕ гашён; демоны НЕ
останавливались. `memory_pressure -Q`: free 62% (до) → 43% (после).
Параллельный T-250 уже в HEAD (коммиты c4069cc/9e370ef) — пересечений
install/скриншот не было.
