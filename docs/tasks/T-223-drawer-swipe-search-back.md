# T-223: Левый drawer свайпом + «Назад» из поиска в agenda (dogfood-фиксы)

- **ID:** T-223
- **Статус:** `done` (2026-11-17, executor-pro qwen4-max-preview; часть 1 —
  фикс, часть 2 — не воспроизведено, журналы ниже; коммит и dogfood — за
  primary/владельцем)
- **Milestone:** M46 (dogfood, быстрый режим)
- **Связь со спецификацией:** S-039 FR-C4 (жесты), S-020 (левый drawer), S-026 (back)
- **Исполнитель:** executor-pro (Compose UI/навигация)

## Контекст

Dogfood владельца (сборка 2014d8d, T-222):
1. **«Панель слева пропала»** — левый файловый drawer больше не открывается
   свайпом слева направо. Root-cause (гипотеза с высокой уверенностью):
   горизонтальный детектор T-222 на корневом Box повестки консюмит
   left-to-right свайп раньше, чем anchoredDraggable ModalNavigationDrawer
   (дочерние жесты приоритетнее); ветки «открыть левый drawer» в детекторе
   нет. Кнопка «☰» предположительно работает — проверить.
2. **«Назад» после поиска выходит из приложения** вместо возврата в
   agenda. Статически путь корректен: drawer «Поиск» → `push(Search)` →
   стек [Agenda, Search] → BackRouting.Pop → Agenda. Нужна ЭМПИРИЧЕСКАЯ
   репродукция с журналами `nav.*`/`ui.*.back` (AppLog), не угадывать.

## Описание работы

### Часть 1 — левый drawer свайпом (фикс)

В `AgendaScreen.kt` детектор T-222 (`onDragEnd`): добавить ветку —
суммарный сдвиг > +ПОРОГ и панель ЗАКРЫТА → `onOpenDrawer?.invoke()`
(левый файловый drawer; на широких экранах onOpenDrawer=null — no-op).
Порядок веток: панель открыта + сдвиг вправо → закрыть панель; панель
закрыта + сдвиг вправо → открыть левый drawer; панель закрыта + сдвиг
влево → открыть правую панель (существующее). Порог тот же ≈56.dp.
Проверить: «☰» открывает drawer (dump), свайп 200→800 открывает drawer,
свайп 800→200 открывает правую панель, вертикальный скролл/тапы целы.

### Часть 2 — «Назад» из поиска (репродукция → фикс по evidence)

Репро-матрица на эмуляторе (adb input tap/swipe/keyevent 4 + logcat
`AppLog`/`nav.`):
- a. agenda → «☰» → «Поиск» (drawer-search) → back → ожидание: agenda;
- b. agenda → тап строки → «Открыть» → outline → «Поиск» → back → back →
     ожидание: agenda;
- c. agenda → свайп → правая панель → org-запрос → «Запуск» → back →
     ожидание: панель закрылась, приложение живо;
- d. agenda → «☰» → «Поиск» → тап результата → back → back → back.
Зафиксировать последовательности `nav.*` и момент ExitApp (если есть).
Смотреть: BackRouting/signals в момент нажатия, стек (nav-события),
MainActivity (enableEdgeToEdge/predictive back), не сбрасывает ли что-то
стек (openFileFromDrawer/onChooseFolder/openAgenda). Фикс — ТОЛЬКО по
найденному root-cause. Если ни один сценарий не воспроизводит выход —
отчёт с журналами (primary запросит точные шаги у владельца), НЕ
угадывать фикс.

### Тесты и проверки

- `AgendaScreenTest`: +свайп слева направо вызывает onOpenDrawer (callback
  флаг), существующие свайп-тесты T-222 не сломаны; при фиксе части 2 —
  JVM-тесты затронутых transition/routing + instrumented по месту.
- `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew :app:testDebugUnitTest :app:assembleDebug`
- adb install -r; connected затронутые классы (правило 8); после —
  переустановить APK.
- Gesture sanity на эмуляторе (часть 1) + репро-матрица (часть 2) с
  журналами в отчёте.
- НЕ запускать: Maestro, полный connected, check.sh, lint, check-90.

## Acceptance criteria

- AC-1: свайп слева направо по повестке открывает левый drawer; «☰»
  работает; правая панель свайпом/кнопкой — как в T-222; скролл/тапы целы.
- AC-2: «Назад» из поиска возвращает в agenda (или доказанный root-cause
  иного поведения + фикс; при невоспроизводимости — журналы и отчёт).
- AC-3: unit зелёные; затронутые connected-классы зелёные.
- AC-4: ViewModel/Room/Rust не тронуты; зависимостей нет.

## Definition of done

- AC выполнены; STATE/BACKLOG/этот файл обновлены (primary коммитит).
- Круги и модель в истории.

## Риски

- Детектор консюмит свайп у ModalNavigationDrawer → явный вызов
  onOpenDrawer компенсирует (часть 1).
- Часть 2 без репродукции → не угадывать, журналы в отчёт.

## Зависимости

- От: T-222 (2014d8d). На: dogfood владельца.

## Оценка сложности

M (быстрый режим)

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaScreen.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/agenda/AgendaScreenTest.kt`
- при части 2: `ui/AppRoot.kt` / `ui/navigation/*` / `feature/search/*` —
  только по найденному root-cause.

## Запреты

- Не коммитить; не менять Room/Rust; не добавлять зависимости; testTags
  не трогать; эмулятор/демоны не гасить; Maestro/полный гейт не запускать.

## Результат (2026-11-17, executor-pro qwen4-max-preview)

### Часть 1 — фикс

`AgendaScreen.kt` `onDragEnd`: ветка «сдвиг > +порог» разделена по состоянию
панели — открыта → `onCloseFilterPanel()`, закрыта → `onOpenDrawer?.invoke()`.
Ветка «влево при закрытой панели → правая панель» сохранена. Ключ
`pointerInput(filterPanelOpen)` не менялся; `onOpenDrawer` семантически
стабилен (drawerState/scope — remember в AppRoot), перезапуск по его
идентичности не нужен.

### Часть 2 — репро-матрица на эмуляторе (сборка 2014d8d, org-e2e)

Журналы `AndromacsEvent` (logcat), последовательности `nav.*`/`ui.*`:

- **a.** ☰ → Поиск → back: `ui.drawer.open → ui.drawer.close →
  ui.drawer.search → nav.search → [back] → ui.search.back → nav.agenda`.
  Фокус остаётся на MainActivity, экран — agenda. **Выхода нет.**
- **b.** строка → «Открыть» → outline → ⌕ → back → back:
  `ui.agenda.row.open → nav.outline → nav.search → [back] → ui.search.back →
  nav.outline → [back] → ui.outline.back → nav.agenda`. **Выхода нет.**
- **c.** свайп → панель → org-запрос → «Выполнить» → back ×2:
  `ui.agenda.filter_panel.open → ui.agenda.query → [back#1: IME закрылся,
  панель открыта] → [back#2] → ui.agenda.filter_panel.close`. Приложение
  живо, agenda на месте, стек не тронут (nav-событий нет). **Выхода нет.**
- **d.** ☰ → Поиск → запрос «Task» → тап результата → back ×3:
  `nav.search → ui.search.open → nav.outline → [back] → ui.outline.back →
  nav.search → [back] → ui.search.back → nav.agenda → [back] → выход`.
  Выход — ТОЛЬКО на третьем back из корневой agenda (штатно, S-022).
- **e.** (доп.) поиск → ☰ → тап файла: `ui.drawer.file_open → nav.outline`,
  стек сброшен `openFileFromDrawer` до [Agenda, Outline] — поиск отброшен
  (дизайн «новая ветка»); back → agenda, back → выход.
- **k.** (доп.) поиск → ☰ → «Agenda»: `ui.drawer.agenda → nav.agenda`
  (`openAgenda` снимает поиск), back из корня → выход (штатно).
- **m.** (доп.) двойной быстрый back из поиска: один `ui.search.back →
  nav.agenda`, второй back — выход из корня (гонки нет, `pop()` на корне —
  no-op).
- **f.** (доп.) ☰ → «Папка» → Поиск → back: `nav.files → ui.files.search →
  nav.search → [back] → ui.search.back → nav.files` — возврат на «Файлы»,
  не в agenda (стек [Agenda, Files, Search]).

**Вывод: ни один сценарий не воспроизводит выход одним back с экрана
поиска.** Стек всегда содержит домашний экран под Search; BackRouting/
NavigationBackHandler статически и эмпирически корректны; predictive back
в манифесте не включён (legacy-путь OnBackPressedDispatcher). Фикс НЕ
делался (контракт: только по найденному root-cause). Правдоподобные
объяснения опыта владельца для уточнения шагов: (m) два back подряд
(поиск→agenda→выход из корня), (e) файл из drawer поверх поиска сбрасывает
стек, (k) «Agenda» из drawer поверх поиска, (f) поиск с экрана файлов
возвращает на файлы. Primary запросит точные шаги у владельца.

### Проверки

- `:app:testDebugUnitTest :app:assembleDebug` — BUILD SUCCESSFUL,
  unit **530/0** (0 errors, 0 skipped).
- `adb install -r`; connected `AgendaScreenTest` — **43/43** (41 прежний +
  2 новых: `swipeRight_opensLeftDrawer_whenPanelClosed`,
  `swipeRight_withOpenPanel_closesPanel_notDrawer`), 0 failed.
- После connected — переустановка APK; gesture sanity на новой сборке:
  свайп 200→800 открывает левый drawer (`ui.drawer.open`), back закрывает;
  свайп 800→200 открывает правую панель; панель открыта + свайп вправо →
  панель закрылась, drawer НЕ открылся; «☰» открывает drawer (dump);
  вертикальный скролл и тап строки (меню 4 пункта) целы; регресс сценария
  (a) на новой сборке — корректен. Скриншоты light/dark прочитаны: фон/
  читаемость в порядке, шапка ниже статус-бара, modeline над жест-баром.
- **Средовой побочный эффект:** connected-прогон стёр данные приложения
  (выбор SAF-папки живёт только в данных — аналог testing-flaky п.9);
  org-e2e восстановлен через штатный picker (USE THIS FOLDER → ALLOW).
  Кандидат в реестр testing-flaky (вносит primary).
- Maestro/полный connected/check.sh/lint/check-90 НЕ запускались (быстрый
  режим). Эмулятор и демоны не гашены; memory free 65%.

### Самопроверка по AC

- **AC-1 ✓:** свайп слева направо открывает левый drawer (sanity s1 +
  instrumented-тест); «☰» работает (dump s4); правая панель свайпом/
  кнопкой — как в T-222 (s2, connected 43/43); скролл/тапы целы (s5/s6,
  `verticalScroll_notBrokenBySwipeDetector`, `rowTap_opensMenu_afterSwipeGestures`).
- **AC-2 ✓ (ветка невоспроизводимости):** матрица a–d + доп. e/k/m/f
  прогнаны, журналы зафиксированы выше; выход одним back из поиска не
  воспроизведён; фиксов наугад нет.
- **AC-3 ✓:** unit 530/0; затронутый connected-класс 43/43.
- **AC-4 ✓:** diff только `AgendaScreen.kt` (+15/−4) и `AgendaScreenTest.kt`
  (+39); ViewModel/Room/Rust не тронуты, зависимостей нет, testTags не
  менялись.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-17 | Создано (dogfood: левый drawer свайпом + back из поиска) |
| 2026-11-17 | Реализовано. Круги: 1; executor-pro qwen4-max-preview. Часть 1: ветка onOpenDrawer в onDragEnd + 2 instrumented-теста. Часть 2: репро-матрица a–d (+e/k/m/f) на 2014d8d — не воспроизведено, журналы в «Результат», фикс не делался. Unit 530/0, connected AgendaScreenTest 43/43, gesture sanity + light/dark ✓. Connected стёр выбор папки — org-e2e восстановлен через picker. |
