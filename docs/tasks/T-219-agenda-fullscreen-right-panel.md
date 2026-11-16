# T-219: Полноэкранная agenda — правая панель фильтров, шапка/modeline, колонка времени

- **ID:** T-219
- **Статус:** `todo`
- **Milestone:** M46
- **Связь со спецификацией:** S-039 FR-B, FR-C, FR-D
- **Исполнитель:** executor-pro (M/L: Compose UI/навигация/состояние)

## Контекст

S-039 accepted. Сейчас `AgendaScreen.kt` (строки 163–386) держит TopAppBar,
чипы режимов, org-запрос, TODO-чипы и строки статуса над списком. Нужно:
список на весь экран, фильтры в правой выдвижной панели, время дня в
TODAY/THIS_WEEK. Модель времени готова в T-218 (`AgendaEntry.startTime/
endTime`, `AgendaTimeOrder.orderDay`).

## Описание работы

1. **Layout (`AgendaScreen.kt`).** Убрать TopAppBar и все управляющие ряды.
   Оставить: тонкая шапка (FR-B2) → `LazyColumn` (`agenda-list`) на всё
   пространство → тонкая строка состояния внизу (FR-B3). Строка состояния
   рендерится **всегда** (loading/empty/error тоже) и содержит источник
   (`agenda-source`, строки `Agenda: нативная`/… — по ним Maestro ждёт
   текст «Agenda» на домашнем экране).
2. **Шапка.** Monospace-заголовок режима: TODAY — `AgendaDays.header(today,
   Locale.getDefault())`; WEEK — «Неделя W##» (ISO-неделя today); NO_DATE —
   «Список» (новые строки `strings.xml`). Кнопки справа: панель фильтров
   (видимый глиф `/`, contentDescription «Фильтры» — строка в strings.xml;
   testTag `agenda-filter-panel-button`; маркер активности при
   `filter.isActive || queryActive`), «?» (`agenda-help-button`), «☰»
   (`drawer-open`, только при `onOpenDrawer != null`). При `onBack != null` —
   текстовая «Назад» слева (testTag `agenda-back`).
3. **Правая панель.** Новые файлы: `AgendaFilterPanel.kt` (содержимое:
   заголовок «Фильтры», чипы режимов `agenda-mode-today/week/no_date`,
   org-запрос `agenda-query-input`/`agenda-query-run`/`agenda-query-clear`/
   `agenda-query-message` + ссылка на справку, TODO-чипы
   `agenda-filter-todo-<keyword>` + `agenda-filter-clear`) и
   `RightDrawerHost.kt` (overlay-Box: ширина `min(320.dp, screenWidthDp −
   48.dp)`, slide-offset ~250 мс, scrim с тапом-закрытием; без новых
   зависимостей). Выбор режима закрывает панель; запуск запроса/фильтры —
   нет. Состояние открытости hoisted в `AppRoot` (новые параметры
   `AgendaRoute`/`AgendaScreen`: `filterPanelOpen`, `onOpenFilterPanel`,
   `onCloseFilterPanel` — с дефолтами, чтобы существующие вызовы compiling).
4. **Назад и два drawer.** `BackSignals` + поле `filterPanelOpen`;
   `BackRouting.route`: новый исход `CloseFilterPanel` **перед**
   `CloseDrawer`; `NavigationBackHandler` + параметр `onCloseFilterPanel`;
   `AppRoot` wiring. Открытие левого drawer закрывает панель и наоборот
   (одновременно открыт только один). Обновить матрицу `BackRoutingTest`.
5. **Колонка времени (FR-D).** К дневным группам TODAY и THIS_WEEK применять
   `AgendaTimeOrder.orderDay`; timed-строки — колонка времени + строка S-031
   (`AgendaRowText.row` не менять): формат `H:MM` (час без ведущего нуля),
   диапазон `H:MM-H:MM`; monospace, выравнивание вправо, ширина = максимум
   длине формата в группе; untimed — пустая колонка той же ширины; нет
   timed в группе — колонки нет. OVERDUE и NO_DATE — без колонки, порядок
   как сейчас. Колонка — часть строки (единый `combinedClickable`),
   testTag `agenda-row-<path>-<line>` и жесты S-032 сохраняются, мемоизация
   `remember(entry, …)` сохраняется.
6. **Тесты.** Обновить `AgendaScreenTest`: все взаимодействия с переехавшими
   контролами — сначала открыть панель (`agenda-filter-panel-button`);
   добавить: открытие/закрытие панели, выбор режима закрывает панель,
   колонка времени (порядок timed→untimed, пустая колонка у untimed),
   строка состояния видна в loading/empty. Обновить `BackRoutingTest`
   (приоритет панели над drawer).

## Acceptance criteria

- AC-1: главный экран без TopAppBar/чипов/поля запроса; список на весь
  экран; шапка и строка состояния по FR-B (скриншоты light/dark — гейт).
- AC-2: панель выезжает справа, закрывается scrim/кнопкой/«Назад»;
  «Назад» при открытой панели не выходит из приложения; два drawer не
  открыты одновременно (instrumented).
- AC-3: все testTags из FR-B/FR-C сохранены; строка состояния всегда
  содержит текст источника («Agenda: …»).
- AC-4: TODAY/THIS_WEEK — timed по времени с колонкой, untimed под ними;
  OVERDUE/NO_DATE без колонки (instrumented + скриншоты).
- AC-5: `:app:testDebugUnitTest` зелёный (включая BackRoutingTest);
  `AgendaScreenTest` (connected, затронутый класс) зелёный.
- AC-6: ViewModel/Room/Rust не тронуты; новых зависимостей нет.

## Definition of done

- AC выполнены; тесты зелёные; `:app:assembleDebug` собирается.
- Обновлены: STATE.md, BACKLOG.md, этот файл (primary ревьюит и коммитит).
- Круги и модель фиксируются в истории.

## Необходимые тесты

- JVM: `BackRoutingTest` — матрица с `filterPanelOpen` (панель > drawer >
  экран > pop > exit).
- Instrumented `AgendaScreenTest` — п.6 выше; прогнать ЗАТРОНУТЫЙ класс
  до отчёта (правило 8):
  `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.agenda.AgendaScreenTest`

## Риски

- Maestro ждёт текст «Agenda» сразу после запуска → строка состояния с
  источником рендерится всегда (mitigation в п.1).
- Maestro тапает по text/contentDescription (testTagsAsResourceId НЕ
  включён) → кнопка панели с contentDescription «Фильтры» (п.2).
- Регресс жестов строк → не трогать `combinedClickable`/DropdownMenu.

## Зависимости

- От: T-218 (поля времени + `AgendaTimeOrder`). На: T-220 (флоу), T-221 (гейт).

## Оценка сложности

M/L (1–2 дня)

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaScreen.kt`
- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaFilterPanel.kt` (новый)
- `app/src/main/java/com/example/andromacs/feature/agenda/RightDrawerHost.kt` (новый)
- `app/src/main/java/com/example/andromacs/ui/AppRoot.kt`
- `app/src/main/java/com/example/andromacs/ui/navigation/BackRouting.kt`
- `app/src/main/java/com/example/andromacs/ui/navigation/BackDispatcher.kt`
- `app/src/main/res/values/strings.xml`
- `app/src/test/java/com/example/andromacs/ui/navigation/BackRoutingTest.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/agenda/AgendaScreenTest.kt`

## Проверки

- `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew :app:testDebugUnitTest :app:assembleDebug`
- connected затронутого класса (см. выше) на эмуляторе.
- НЕ запускать: полный Maestro-сьют, полный connected-сьют, check-90.

## Запреты

- Не коммитить; не менять `AgendaViewModel` (логика фильтров/запроса),
  Room, Rust, `AgendaRowText`, `AgendaDays`; не добавлять зависимости;
  не включать testTagsAsResourceId; не делать swipe от правого края
  (OQ-S039-1); чипы тегов не возвращать (OQ-S039-5 = нет).

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-16 | Создано (S-039 accepted) |
