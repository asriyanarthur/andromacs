# T-227: M-x жестами — полоса-ручка + свайп вверх (outline и agenda), левый свайп → меню «Найти»

- **ID:** T-227
- **Статус:** `done` (2026-11-17; **AC-13 подтверждён владельцем 2026-11-17**, M47 закрыт)
- **Milestone:** M47
- **Связь со спецификацией:** S-038 (поправка M47: FR-M1/M2 ред., §5.5 FR-G, AC-9…AC-13)
- **Исполнитель:** executor-pro (M: Compose UI/навигация/состояние, многофайловая правка — R-MODEL)

## Контекст

Решение владельца 2026-11-17 (запрос + 3 ответа в сессии): кнопку/полосу M-x
заменить панелью, открывающейся **свайпом снизу вверх**; панель работает и на
agenda, и в просмотре заметки/задачи. **Свайп справа налево** работает на
обоих экранах: на agenda — как сейчас (панель фильтров, S-039 FR-C4), на
заметке — новое **быстрое меню** с единственным пунктом «Найти» (другие
команды добавим позже). Выбранные варианты: (1) быстрое меню — отдельное,
только «Найти»; (2) свайп вверх — по тонкой полосе-ручке внизу (не ломает
вертикальный скролл); (3) палитра agenda — только применимые команды
(`org-capture`).

Текущее состояние:
- `feature/mx/MxBar.kt` — полоса 48 dp с кнопкой «M-x» (теги `outline-mx-bar`,
  `outline-mx-open`), рендерится в `OutlineScreen` при `Loaded && rows.isNotEmpty()`
  (строки ~844–853). Удалить.
- `feature/mx/MxPaletteSheet.kt` — ModalBottomSheet палитры (теги
  `outline-mx-sheet/input/empty/item-<id>`), автофокус поля, fuzzy через
  `MxCommands.filter`. Переименовать теги в `mx-*` (sheet общий для экранов).
- `feature/mx/MxCommands.kt` — реестр 16 команд (HEADING/FILE), `filter`, `byId`.
- `OutlineScreen.kt` — `mxSheetOpen`, `runMxCommand` (FILE/HEADING диспетчер,
  строки ~451–519), панель «Найти» внизу списка (FR-F1), ⋮-меню «Найти».
- `AgendaScreen.kt` — корневой Box с `detectHorizontalDragGestures` (порог
  56 dp, строки ~221–243): влево → `onOpenFilterPanel`, вправо → закрыть
  панель / `onOpenDrawer`. Поведение НЕ менять. Внизу Column — `AgendaModeline`.
- `AppRoot.kt` — `AgendaRoute` (~289–320) без capture-колбэка; `OutlineRoute`
  (~464–512) с `onOpenCapture` (push `Screen.Capture(captureSession)`).

## Описание работы

1. **`MxHandle`** (новый `feature/mx/MxHandle.kt`, `MxBar.kt` удалить):
   - `Row`/`Box`: `fillMaxWidth().height(28.dp)`, фон `surfaceVariant`,
     по центру текстовый глиф-ручка «⌃» (`bodySmall`, `onSurfaceVariant`;
     конвенция текстовых глифов ☰/⋮/⌕).
   - `pointerInput` + `detectVerticalDragGestures`: накопление `totalDrag`,
     `onDragEnd` при `totalDrag < -thresholdPx` (≈24.dp в px) → `onOpen()`.
   - Тап тоже открывает: `clickable(onClick = onOpen)` (fallback +
     accessibility; сосуществует с drag-детектором).
   - `semantics { contentDescription = stringResource(R.string.mx_handle_description) }`;
     параметр `testTag: String` (`outline-mx-handle` / `agenda-mx-handle`).
2. **OutlineScreen**:
   - Заменить `MxBar` на `MxHandle` в том же месте (Loaded && rows.isNotEmpty());
     `onOpen` = `mxSheetOpen = true` + `ui.mx.open` с атрибутом `screen=outline`.
   - Горизонтальный детектор (паттерн AgendaScreen, порог 56 dp): на корневом
     модификаторе Scaffold/Box — `totalDrag < -threshold` → `quickMenuOpen = true`
     + `ui.mx.quick_open` (`screen=outline`); `totalDrag > threshold` →
     `onOpenDrawer?.invoke()`. Вертикальный скролл/тапы строк не трогать
     (дочерние жесты консюмят vertical/тапы раньше; горизонталь не консюмят —
     комментарий T-222/T-223 в AgendaScreen). Ключ детектора — по идентичности
     `onOpenDrawer` (колбэк из AppRoot семантически стабилен).
   - **Быстрое меню**: `var quickMenuOpen by rememberSaveable`;
     `MxQuickMenuSheet(commands = MxCommands.QUICK_OUTLINE, onDismiss, onCommand)`;
     `onCommand` = закрыть + существующий `runMxCommand(command)` (FILE-ветка
     `isearch-forward` → `findOpen = true`, сброс pending, журнал `ui.mx.command`).
   - Панель «Найти» остаётся над полосой-ручкой (порядок не меняется).
3. **`MxQuickMenuSheet`** (новый `feature/mx/MxQuickMenuSheet.kt`):
   ModalBottomSheet (testTag `outline-quick-menu`), список пунктов без поля
   ввода; пункт — как в палитре (id моно `AppMono` + описание secondary,
   testTag `outline-quick-item-<id>`). Переиспользовать рендер пункта
   `MxPaletteItem` (вынести из private в общий доступ внутри пакета).
4. **`MxCommands`**: `fun forAgenda(captureAvailable: Boolean): List<MxCommand>`
   (только `org-capture` при `captureAvailable`, иначе пусто) и
   `val QUICK_OUTLINE: List<MxCommand>` (один `isearch-forward` из FILE).
   Чистые, JVM-тесты.
5. **AgendaScreen/AgendaRoute**: новый параметр `onOpenCapture: (() -> Unit)? = null`;
   `mxSheetOpen` (rememberSaveable) + `MxPaletteSheet(commands = MxCommands.forAgenda(onOpenCapture != null), …)`;
   `onCommand` = закрыть + `ui.mx.command` (`id`, `target=file`) + `onOpenCapture?.invoke()`;
   `MxHandle` под `AgendaModeline` (внутри `systemBarsPadding`, виден ВСЕГДА),
   `onOpen` = `mxSheetOpen = true` + `ui.mx.open` (`screen=agenda`).
   Горизонтальный детектор и RightDrawerHost — без изменений.
6. **AppRoot**: `AgendaRoute(onOpenCapture = { captureResult = 0; captureSession += 1; push(Screen.Capture(captureSession)) })`
   (паттерн `onOpenCapture` outline-роута).
7. **MxPaletteSheet**: теги `outline-mx-sheet/input/empty/item-<id>` →
   `mx-sheet/input/empty/item-<id>`; contentDescription поля не менять
   («Поле команды M-x» — по нему идут Maestro-флоу).
8. **Строки** (`values/strings.xml`): удалить `mx_bar_hint`; добавить
   `mx_handle_description` («Командная панель M-x — свайп вверх»).
9. **Тесты** (см. ниже) и **Maestro-флоу** 39a/39b + новый 39c.

## Acceptance criteria

- AC-1: `MxBar` удалён; внизу outline (Loaded, непустой) — `MxHandle`
  (`outline-mx-handle`); свайп вверх по полосе открывает `mx-sheet`; тап тоже
  открывает; в Loading/Error/пустом файле полосы нет; вертикальный скролл
  списка работает как раньше.
- AC-2: agenda — `agenda-mx-handle` под modeline, видна во всех состояниях;
  свайп вверх → `mx-sheet` с единственным пунктом `mx-item-org-capture`;
  тап по пункту → вызов `onOpenCapture` (навигация на Capture); горизонтальные
  свайпы agenda не изменились (существующие тесты зелёные без правок семантики).
- AC-3: outline — свайп справа налево открывает `outline-quick-menu` с пунктом
  `outline-quick-item-isearch-forward`; тап → меню закрыто, панель «Найти»
  открыта внизу; свайп слева направо → вызов `onOpenDrawer`.
- AC-4: журнал `ui.mx.open` с `screen`, `ui.mx.quick_open`, `ui.mx.command`;
  запросы не логируются.
- AC-5: JVM `:app:testDebugUnitTest` зелёный (включая новые `forAgenda`/
  `QUICK_OUTLINE`); instrumented затронутых классов зелёный; Maestro
  `--only 00,38,39a,39b,39c` зелёный; visual sanity light+dark выполнен.
- AC-6: сборка не сломана (`:app:assembleDebug`); документы обновляет primary.

## Необходимые тесты

- **JVM** (`MxCommandsTest`): `forAgenda(true)` = [org-capture],
  `forAgenda(false)` = []; `QUICK_OUTLINE` = [isearch-forward]; существующие
  тесты реестра не ломать (состав ALL = 16).
- **Instrumented** (правки в существующих классах):
  - `OutlineScreenTest`: тесты полосы (~560–870) — `outline-mx-handle` вместо
    bar/open; открытие свайпом (`performTouchInput { swipeUp() }` по полосе)
    И тапом; скрытие в Error/пустом; порядок «Найти»-панель ниже списка и
    выше полосы; новые: левый свайп → quick-menu → тап пункта → find-панель;
    правый свайп → счётчик вызовов `onOpenDrawer`.
  - `AgendaScreenTest`: новые — полоса видна; свайп вверх по полосе →
    `mx-sheet` + `mx-item-org-capture`; тап пункта → `onOpenCapture` вызван;
    существующие swipe-тесты фильтров не править (кроме импортов/тегов).
- **Maestro** (быстрый режим §4: обновить, сьют целиком НЕ гонять; точечный
  прогон обязателен по контракту):
  - `39a_mx_palette.yaml` / `39b_mx_schedule.yaml`: вместо `tapOn: "M-x"` —
    открытие палитры свайпом вверх по полосе (первое открытие в 39a —
    ОБЯЗАТЕЛЬНО реальный свайп; координаты подобрать по `uiautomator dump`
    из visual sanity; допустимы %-координаты `swipe`). Последующие открытия
    могут быть тапом по глифу «⌃». Комментарии/трассировку обновить (R-TRACE).
  - Новый `39c_mx_gestures.yaml`: agenda → свайп вверх по полосе → палитра →
    `org-capture` виден → закрыть (back/тап вне); открыть demo.org (через
    drawer, паттерн 39a) → свайп справа налево → `outline-quick-menu` → тап
    «isearch-forward» → панель «Искать в открытом файле» → ✕ → свайп слева
    направо → drawer виден. Трассировка состояния после каждого шага —
    комментариями (R-TRACE).
  - `38_outline_find.yaml` не меняется (вход через ⋮-меню сохранён).

## Проверки (команды исполнителя)

```bash
# JAVA_HOME/ANDROID_HOME как в AGENTS.md (openjdk@17, ~/Library/Android/sdk)
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
# R-INSTR — только затронутые классы:
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.outline.OutlineScreenTest,com.example.andromacs.feature.agenda.AgendaScreenTest
# Visual sanity (быстрый режим §2, ДО отчёта): установка APK на эмулятор,
# скриншоты light+dark (agenda + outline с полосой), uiautomator dump —
# bounds полосы ниже статус-бара/выше gesture-бара, свайп вверх открывает
# sheet, левый свайп открывает меню. В отчёте: пути скриншотов, memory_pressure -Q.
# Точечный Maestro (после visual sanity, APK уже собран):
.maestro/run.sh --device emulator-5554 --only 00,38,39a,39b,39c --no-build --keep-emulator
```

НЕ запускать: полный `check.sh`, полный connected-сьют, полный Maestro,
check-90, перф-гейт, lint (быстрый режим — DEFAULT).

## Риски

- Свайп вверх по полосе «не долистан» до детектора (палец уходит за пределы
  28 dp) → детектор продолжает получать события после захвата drag;
  проверяется instrumented-тестом `swipeUp()` и visual sanity.
- Горизонтальный детектор outline перехватит жесты строк → строки консюмят
  тапы/vertical раньше (Main-pass), горизонталь не консюмят — паттерн
  подтверждён agenda (T-222); проверить long-press/тап строки тестами.
- %-координаты свайпа в Maestro попадут в gesture-бар → подобрать по
  uiautomator dump (полоса выше навбара), трассировка обязательна.

## Зависимости

- От: S-038 (M45), S-039 (жесты agenda T-222/T-223); на: dogfood владельца M47.

## Оценка сложности

M (1–2 дня сжато в быстрый цикл; ~8 main-файлов + 3 тест-класса + 3 флоу).

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/mx/MxBar.kt` (удалить),
  `MxHandle.kt` (новый), `MxQuickMenuSheet.kt` (новый), `MxPaletteSheet.kt`,
  `MxCommands.kt`
- `app/src/main/java/com/example/andromacs/feature/outline/OutlineScreen.kt`
- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaScreen.kt`
- `app/src/main/java/com/example/andromacs/ui/AppRoot.kt`
- `app/src/main/res/values/strings.xml`
- `app/src/test/java/com/example/andromacs/feature/mx/MxCommandsTest.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/outline/OutlineScreenTest.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/agenda/AgendaScreenTest.kt`
- `.maestro/39a_mx_palette.yaml`, `.maestro/39b_mx_schedule.yaml`,
  `.maestro/39c_mx_gestures.yaml` (новый)
- Запрещено к правке: `EditorScreen.kt`, `:core:*`, `RightDrawerHost.kt`,
  `DrawerHost.kt`, fixtures, `run.sh`, docs/ (docs — primary).

## Запреты

- Не коммитить (коммит — primary после ревью).
- Не менять семантику горизонтальных жестов agenda и поведение строк
  (тап/long-press/pending).
- Не трогать редактор и `:core`-модули.
- Не останавливать Gradle/Kotlin-демоны и эмулятор (тёплый контур,
  RAM-политика AGENTS.md); `--keep-emulator` обязателен.
- Не логировать запросы палитры/поиска.
- Не запускать полный гейт/сьют (быстрый режим).

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-17 | Создано (поправка S-038 M47, решение владельца + 3 ответа в сессии) |
| 2026-11-17 | Реализовано (executor-pro qwen4-max-preview, Круги: 1). Проверки: `:app:testDebugUnitTest` 540/0 (MxCommandsTest 13, +3); `:app:assembleDebug` PASS; R-INSTR OutlineScreenTest+AgendaScreenTest 90/0 (+10 новых тестов, включая регресс верт-скролла и тапа строки); Maestro `--only 00,38,39a,39b,39c` 5/0 (39a/39b: первое открытие — реальный свайп 50%/96%→50%/79%, далее тап «⌃»; 39c новый с трассировкой). Visual sanity light+dark: `T/opencode/t227-visual/` (agenda/outline + palette/quickmenu/find/drawer); uiautomator: полоса [0,2263][1080,2337] на обоих экранах, выше gesture-бара; журнал AC-4 подтверждён по diagnostics.log (`ui.mx.open screen=…`, `ui.mx.quick_open`, `ui.mx.command`), запросы не логируются. Отклонения: instrumented-свайп явными координатами вместо `swipeUp()` (полоса 28 dp короче дефолтного хода) — обосновано; +регресс-тест верт-скролла (усиление AC-1). Память free 75→74%, тёплый контур сохранён. Ревью primary: diff по контракту, запрещённые файлы не тронуты, dark-скриншоты проверены. Деплой — реестр |