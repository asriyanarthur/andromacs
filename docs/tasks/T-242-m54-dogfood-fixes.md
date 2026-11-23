# T-242: Dogfood-фиксы M54 — паритет *Occur*, фильтр буферов, прыжок без narrowing

- **ID:** T-242
- **Статус:** `in-progress`
- **Milestone:** M54
- **Связь со спецификацией:** [S-041](../specs/S-041-occur-and-buffer-list.md)
  ред. M54 dogfood (FR-O9, FR-B2/B3 ред., FR-O4 ред.; AC-13…AC-16)
- **Обоснование выбора движка:** `Rust/нативно` — UI/навигация/фильтр,
  Emacs не участвует (ADR-0017 §4, R-ENGINE).

## Контекст

Dogfood владельца 2026-11-23 (сборка `5836325`), три замечания:

1. «Сделай чтобы буфер occur имел те же опции что и обычный буфер: кнопку
   M-x, панель слева и панель справа».
2. «Сделай чтобы поиск в панели слева учитывал и буферы тоже».
3. «Открыл occur, из него тапнул на найденное — суженая заметка открылась в
   два шага (автоматически сузилась и это было заметно глазу). И назад тоже
   дважды пришлось нажимать чтобы вернуться к occur. Сделай чтобы в один
   шаг работало. Для этого убери сужение при тапе на заметку из occur».

Решения зафиксированы в S-041 (ред. M54 dogfood, §18 п.9). Код-точки
(разведка T-238…T-240):

- `AppRoot.kt`: `showDrawer` (~:217, Outline/Agenda/Search/Editor — добавить
  Occur); `quickPanelOpen` hoisted (~:214); сигнал
  `outlineQuickPanelOpen = quickPanelOpen && top is Screen.Outline`
  (расширить на Occur); `drawerContent` передаёт `currentPath =
  currentFilePath` (для Occur — `BufferListModel.OCCUR_PATH`);
  `bufferSheetOpen`/`onSheetBufferClick`/`killBuffer` готовы; wiring
  правой панели outline — образец для Occur.
- `OccurScreen.kt`: `OccurRoute(registry, repository, onBack, onJump)` —
  добавить колбэки панелей/FAB; жесты — образец `OutlineScreen`
  (горизонтальный детектор консюмит раньше anchoredDraggable, S-038
  FR-G3/G4).
- `MxCommands.kt`: ALL=22, forEditor=12, forAgenda=3, QUICK_OUTLINE=1;
  `MxPaletteSheet`/`MxFab`/`MxQuickPanel`/`RightDrawerHost` — готовы.
- `FileDrawerContent.kt`: фильтр `drawer-filter` сейчас ВНУТРИ DrawerFiles
  (:~305, rememberSaveable :270) и буферы не фильтрует; секция DrawerBuffers
  выше (:~295).
- `OccurNavigation.jumpTarget`: `initialFocus = true` → **false**.
- `BufferNavigation.switchTo`: replace только на Outline/Editor → добавить
  Occur.
- Флоу 99: ассерт «Фокус: Задача два» и обход через кнопку «Назад» шапки —
  убрать/заменить (один системный back). Флоу 37/100 используют фильтр
  панели (текстовые матчеры) — проверить после переноса поля.

## Описание работы

1. **Прыжок без narrowing (FR-O4 ред., замечание 3).**
   `OccurNavigation.jumpTarget`: outline-цель `initialFocus = false`
   (scroll-only, прецедент S-032 FR-B2). KDoc/тесты обновить. Системная
   «Назад» с экрана-прыжка → сразу `*Occur*` (сужения нет — диспетчер pop).
   Флоу 99: убрать ассерт фокуса, «Назад» — ОДИН системный back; трассировка
   обновить (R-TRACE). OccurScreenTest: прыжок без сужения + один back.
2. **Паритет `*Occur*` (FR-O9, замечание 1).**
   - `MxCommands.forOccur()` = 3 (kill-buffer, list-buffers,
     switch-to-buffer, по id); `QUICK_OCCUR` = тот же состав; JVM-тест
     (ALL/forEditor/forAgenda/QUICK_OUTLINE НЕ меняются).
   - `OccurScreen`: FAB `MxFab(testTag="occur-mx-fab")` overlay в области
     списка → `MxPaletteSheet` с forOccur(); диспетчер: kill-buffer →
     kill `*Occur*` (AppRoot killBuffer, afterKill pop), list-buffers →
     onOpenDrawer, switch-to-buffer → onSwitchToBuffer (hoisted sheet).
   - Левая панель: `showDrawer` + Occur; ☰ в шапке Occur (паттерн
     OutlineScreen, тег `drawer-open`); свайп слева направо → onOpenDrawer;
     строка `*Occur*` в секции буферов выделена (currentPath = OCCUR_PATH).
   - Правая панель: свайп справа налево → `RightDrawerHost` + `MxQuickPanel`
     с QUICK_OCCUR (параметризовать состав, если сейчас захардкожен);
     открытость hoisted в AppRoot (тот же quickPanelOpen, сигнал расширить
     на Occur); scrim/✕/«Назад» — существующий паттерн FR-G3; приоритеты
     BackOutcome НЕ менять.
   - `BufferNavigation.switchTo`: вершина Occur → replace (снапшот живёт в
     реестре); JVM-тест.
3. **Фильтр панели — обе секции (FR-B2 ред., замечание 2).**
   Поле фильтра (`drawer-filter`, contentDescription «Фильтр по имени или
   пути») hoisted на уровень FileDrawerContent и рендерится НАД обеими
   секциями (под DrawerHeader); query rememberSaveable на этом уровне.
   Буферы фильтруются тем же предикатом, что файлы (имя ИЛИ путь,
   регистр не важен — `FileListFilter`/общая чистая функция); `*Occur*`
   матчится «occur». Нет совпадений в буферах — секция скрыта. Поведение
   секции файлов (фильтр/сброс/пусто) — БЕЗ изменений. Теги буферов
   сохраняются. FileDrawerTest/BufferDrawerFlowTest: фильтр буферов +
   перенос поля; флоу 37/100 проверить (при необходимости править с
   трассировкой).
4. **Docs/журнал.** Журнал: `ui.mx.open` screen=occur, `ui.mx.command`
   (target=file/buffer), `ui.occur.quick_open`/закрытие правой панели —
   паттерн FR-G6 S-038 (без запросов). Строки: описания команд уже есть;
   новых строк минимум (contentDescription FAB — существующий
   `mx_fab_description`). Amend-баннер S-038 не нужен (составы outline/
   editor/agenda не меняются; forOccur — новый, S-041). Этот файл:
   трассировки, числа, отклонения.

## Acceptance criteria

- AC-13…AC-16 — по [S-041 §13 ред. M54 dogfood](../specs/S-041-occur-and-buffer-list.md).

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: STATE.md, BACKLOG.md, этот файл, CHANGELOG.md (≤3 строк).
- «Круги: N; модель каждого круга» — в истории.
- Коммиты — Conventional Commits (исполняет primary после ревью).

## Необходимые тесты

- JVM: MxCommandsTest (forOccur=3/QUICK_OCCUR, составы 22/12/3/1 не
  изменились), BufferNavigationTest (replace с Occur), OccurNavigationTest
  (initialFocus=false), предикат фильтра буферов (имя/путь/регистр/occur).
- Instrumented (R-INSTR, точечно): OccurScreenTest (FAB→палитра 3,
  левая панель/☰, правая панель/свайп, «Назад» панели первой, прыжок без
  сужения + один back), FileDrawerTest/BufferDrawerFlowTest (фильтр обеих
  секций, поле над секциями), OutlineScreenTest/EditorScreenTest —
  регресс затронутых (если правки их задели).
- Maestro: 99 обновлён (трассировка), одноразовый прогон автором
  `--only 00,99,100` + регресс `--only 00,37` (фильтр); полный сьют НЕ гонять.
- Visual sanity light+dark: Occur с FAB/панелями, панель с фильтром над
  секциями; скриншоты прочитать; uiautomator dump в connected НЕ делать
  (testing-flaky п.19).

## Команды проверки (быстрый режим)

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=<затронутые FQCN>
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  .maestro/run.sh --device emulator-5554 --only 00,99,100 --keep-emulator
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  .maestro/run.sh --device emulator-5554 --only 00,37 --keep-emulator
```

Эмулятор поднят (тёплый контур) — переиспользовать, не гасить.

## Риски

- Жесты Occur vs вертикальный скролл списка: детектор консюмит горизонталь
  раньше drawer (паттерн OutlineScreen FR-G4) — проверить скролл списка.
- Перенос поля фильтра меняет layout панели: флоу 37 (eraseText+back при
  фокусе фильтра) и 100 (фильтр «second») могут потребовать правок —
  трассировка обязательна (R-TRACE).
- VM-key outline при initialFocus=false отличается от focus-прыжка T-239:
  кэш буфера (T-238) keyed by path — восстановление свёртки не должно
  сломаться; проверить сценарий «occur → прыжок → Назад → occur → Назад →
  исходный outline со свёрткой».

## Запреты

- Приоритеты BackOutcome, MxPaletteSheet/MxFab internals, save-pipeline,
  зеркало/индекс, пользовательские данные — не менять.
- Составы ALL/forEditor/forAgenda/QUICK_OUTLINE — не менять (новый только
  forOccur/QUICK_OCCUR).
- Не коммитить; не останавливать демоны/эмулятор.
- В отчёте: `memory_pressure -Q` (free %).

## Зависимости

- От: T-238/T-239/T-240 (готовы). На: закрытие M54 (dogfood владельца).

## Оценка сложности

M/L (навигация/hoisted-состояние/жесты — executor-pro, R-MODEL)

## Затронутые файлы

- `app/.../feature/occur/{OccurScreen,OccurNavigation}.kt` (+тесты)
- `app/.../feature/mx/MxCommands.kt` (+тест), `MxQuickPanel.kt`
  (параметризация состава, если нужна)
- `app/.../feature/buffer/BufferNavigation.kt` (+тест)
- `app/.../feature/files/FileDrawerContent.kt` (+instrumented)
- `app/.../ui/AppRoot.kt` (showDrawer/сигнал/currentPath/wiring панелей)
- `.maestro/99_occur.yaml` (+37/100 при необходимости)
- docs: этот файл; STATE/BACKLOG/CHANGELOG — primary

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-23 | Создано (primary): dogfood владельца, 3 замечания → S-041 ред. M54 dogfood |
