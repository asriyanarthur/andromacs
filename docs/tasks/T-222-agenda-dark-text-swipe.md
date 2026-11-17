# T-222: Dark-текст повестки (LocalContentColor) + свайп справа налево открывает панель

- **ID:** T-222
- **Статус:** `done` (2026-11-17, executor-pro; коммит и dogfood — за primary/владельцем)
- **Milestone:** M46 (догфид-фиксы, быстрый режим)
- **Связь со спецификацией:** S-039 (FR-C4 правка: свайп; §7 UX: контент-цвет)
- **Исполнитель:** executor-pro (Compose UI, M-задача, один горячий файл)

## Контекст

Dogfood владельца на устройстве (сборка f0d39b0): (1) в dark-теме текст
повестки ЧЁРНЫЙ на тёмном фоне — не видно; (2) панель не открывается
свайпом справа налево (ожидалось владельцем).

**Root-cause (1):** T-219 убрал Scaffold; корневой Box получил
`.background(colorScheme.background)` (круг 3), но НЕ предоставляет
`LocalContentColor`. Text без явного color падает в дефолт
`LocalContentColor = Color.Black`: заголовок шапки, title строк без
inline-лиц (AgendaRowText красит только category/keyword/суффикс/inline),
колонка времени, хвосты пробелов. В light это совпадало с ожидаемым, в
dark — чёрное на тёмном. Эмуляторная проверка гейта это пропустила
(цветные keyword/category читались, title — нет).

**Root-cause (2):** свайп не реализован сознательно (OQ-S039-1: правый
край занят системным жестом «Назад»). Владелец 2026-11-17 запросил свайп;
решение: свайп ПО СОДЕРЖИМОМУ (не от края) — конфликта нет.

## Описание работы

1. **Surface вместо background.** `AgendaScreen.kt`: корневой Box остаётся
   (overlay панели сверху), но контент оборачивается в
   `Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background)`
   → Column(systemBarsPadding) внутри Surface. Surface предоставляет
   `LocalContentColor = contentColorFor(background)` (onBackground) —
   семантика Scaffold восстановлена; `.background(...)` с Box убрать.
   RightDrawerHost не трогать (его Surface уже даёт контент-цвет панели).
2. **Свайп.** На корневом Box `Modifier.pointerInput(filterPanelOpen)` с
   `detectHorizontalDragGestures`: накапливать dragAmount; onDragEnd —
   если суммарный сдвиг < −ПОРОГ и панель закрыта → `onOpenFilterPanel()`;
   если > +ПОРОГ и открыта → `onCloseFilterPanel()`; onDragCancel — сброс.
   ПОРОГ ≈ 56.dp (в px через LocalDensity). Горизонтальный детектор не
   мешает вертикальному скроллу LazyColumn и тапам/long-press строк
   (combinedClickable); вертикальный скролл панели (verticalScroll) тоже
   не затрагивается. Свайп работает и по scrim/листу открытой панели
   (дочерние узлы не консюмят горизонталь). Кнопка «/» сохраняется.
   От самого правого края свайп может перехватывать системный жест
   «Назад» — это ожидаемо (свайп по содержимому).
3. **Тесты.** `AgendaScreenTest`: +свайп слева направо/справа налево
   (`performTouchInput { swipeLeft()/swipeRight() }` по `agenda-list`):
   swipeLeft открывает панель (`agenda-filter-panel` exists), swipeRight
   закрывает; тап по строке после свайп-детектора всё ещё открывает меню
   (регресс жестов S-032). +тёмная тема: setContent в
   `AndromacsTheme(darkTheme = true)` — заголовок шапки отображается
   (цветовые ассерты не обязательны, визуал — sanity ниже).
4. **Visual sanity (ОБЯЗАТЕЛЬНО, быстрый режим):** установка APK;
   `cmd uimode night yes` + force-stop/start → скриншот повестки →
   ПРОЧИТАТЬ: title строк и заголовок шапки СВЕТЛЫЕ на тёмном фоне (не
   только keyword); `night no` → скрин light (регресса нет);
   `adb shell input swipe 800 1200 200 1200 300` → панель открылась
   (uiautomator dump: `agenda-filter-panel`/заголовок «Фильтры» виден);
   обратный свайп → закрылась; тап по строке → меню открылось. Вернуть
   night no.

## Acceptance criteria

- AC-1: dark — все тексты повестки читаемы (скриншот прочитан); light без
  регресса.
- AC-2: свайп справа налево по содержимому открывает панель, слева
  направо закрывает; кнопка «/» работает; тапы/long-press строк и
  вертикальный скролл не сломаны (instrumented).
- AC-3: `:app:testDebugUnitTest` зелёный; connected `AgendaScreenTest`
  зелёный (затронутый класс, правило 8).
- AC-4: ViewModel/Room/Rust/теги не тронуты; новых зависимостей нет.

## Definition of done

- AC выполнены; обновлены STATE/BACKLOG/этот файл (primary коммитит).
- Круги и модель в истории.

## Необходимые тесты

- Instrumented `AgendaScreenTest` (свайпы, dark-рендер, регресс тапов).
- JVM `:app:testDebugUnitTest` (страховка).

## Риски

- Горизонтальный детектор консюмит тапы → mitigation: тест тапа после
  свайпа; детектор срабатывает только на горизонтальном slop.
- Свайп по полю запроса в панели двигает курсор → допустимо (панель
  закрывается свайпом по scrim/списку).

## Зависимости

- От: T-219 (коммиты 7617a11/8b489e3/eefd9d2). На: dogfood владельца.

## Оценка сложности

M (в рамках быстрого режима: ~20–30 мин)

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaScreen.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/agenda/AgendaScreenTest.kt`

## Проверки

- `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew :app:testDebugUnitTest :app:assembleDebug`
- `adb -s emulator-5554 install -r app/build/outputs/apk/debug/andromacs-app-debug-arm64-v8a.apk` (эмулятор поднят? если нет — поднять один раз)
- `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.agenda.AgendaScreenTest` (после — переустановить APK, Gradle удаляет пакет)
- visual sanity п.4.
- НЕ запускать: Maestro, полный connected, check.sh, lint, check-90 (быстрый режим).

## Запреты

- Не коммитить; не менять ViewModel/AgendaRowText/тему/Room/Rust; не
  добавлять зависимости; не трогать testTags; эмулятор/демоны не гасить.

## Самопроверка по AC (executor-pro, 2026-11-17)

- **AC-1 (dark читаем, light без регресса):** скриншоты прочитаны —
  `…/T/opencode/t222/agenda-dark.png`: заголовок шапки, title строк
  («Task 11.6», «счетчики»), колонка времени «20:00» — светлые на тёмном;
  `agenda-light.png`: тёмный текст на светлом, как до фикса. Продуктовый
  фикс: `Surface(color = background)` вокруг Column в `AgendaScreen.kt`
  (LocalContentColor = onBackground), `.background` с Box убран.
- **AC-2 (свайп/жесты):** instrumented `swipeLeft_opensFilterPanel_swipeRight_closesIt`,
  `rowTap_opensMenu_afterSwipeGestures`, `verticalScroll_notBrokenBySwipeDetector`
  + существующие тап/long-press тесты — зелёные. На эмуляторе:
  `input swipe 800 1200 200 1200 300` → dump: «Фильтры» виден; обратный свайп →
  панель закрылась, список вернулся; тап по строке → меню («Открыть»);
  вертикальный свайп → список скроллится; кнопка «/» открывает панель.
- **AC-3 (тесты):** `:app:testDebugUnitTest` — 530/0; connected
  `AgendaScreenTest` — 41/41 (первый прогон 40/41: матчер dark-теста ловил
  ещё и дневные заголовки с той же датой — исправлен на
  `onAllNodesWithText(...).onFirst()` в том же круге).
- **AC-4 (запреты):** diff только `AgendaScreen.kt` + `AgendaScreenTest.kt`
  (+CHANGELOG/этот файл); ViewModel/AgendaRowText/Theme.kt/Room/Rust/testTags
  не тронуты; зависимостей нет. RightDrawerHost не менялся.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-17 | Создано (dogfood владельца: dark-текст + свайп; быстрый режим) |
| 2026-11-17 | Реализовано (Круги: 1; executor-pro qwen4-max-preview): Surface вместо `.background` (контент-цвет Scaffold), свайп-детектор `detectHorizontalDragGestures` на корневом Box (ключ `filterPanelOpen`, порог 56.dp в px), +4 instrumented-теста. Проверки: unit 530/0, connected 41/41, assembleDebug ✓, visual sanity dark/light + свайпы/тап/скролл/«/» на эмуляторе (night возвращён в no). Эмулятор и демоны оставлены (тёплый контур). |
