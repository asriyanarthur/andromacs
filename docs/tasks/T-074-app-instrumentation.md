# T-074: Инструментация приложения: переходы, кнопки, тайминги

- **ID:** T-074
- **Статус:** `done`
- **Milestone:** M13
- **Связь со спецификацией:** S-013 (FR-7, FR-8, AC-4)

## Контекст

T-073 даёт `AppLog` и экран «Диагностика», но данных пока нет. Нужно расставить
инструментацию по приложению:

- **события** — переходы между экранами и нажатия кнопок;
- **тайминги** — длительности ключевых операций (где тормозит).

Имена операций фиксированы (S-013 FR-8): `snake_case`, префикс домена, без
русских текстов и без содержимого заметок.

## Описание работы

### 1. Переходы между экранами (`MainActivity`)

В `MainActivity` вычисляется текущий экран (`files`, `outline`, `editor`,
`search`, `agenda`, `capture`, `capture_templates`, `refile`, `properties`,
`settings`, `diagnostics`). При смене экрана — один раз:

```kotlin
AppLog.event("nav.$screen", EventKind.NAVIGATION)
```

Реализация: `remember`/`LaunchedEffect` на текущем имени экрана, чтобы запись
не дублировалась на каждой рекомпозиции.

### 2. Кнопки (`ui.*`)

Каждое пользовательское нажатие — событие `ui.<экран>.<действие>` с видом
`USER_ACTION`. Обязательный минимум (по экранам):

| Экран | События |
|---|---|
| files | `ui.files.refresh`, `ui.files.pick_folder`, `ui.files.choose_another`, `ui.files.open`, `ui.files.search`, `ui.files.agenda`, `ui.files.settings`, `ui.files.capture`, `ui.files.toggle_sync` |
| drawer (панель файлов) | `ui.drawer.open`, `ui.drawer.close`, `ui.drawer.file_open` (атрибут `file`), `ui.drawer.refresh`, `ui.drawer.folder`, `ui.drawer.search`, `ui.drawer.agenda`, `ui.drawer.settings` (T-123, S-022) |
| outline | `ui.outline.back`, `ui.outline.edit`, `ui.outline.fold`, `ui.outline.collapse_all`, `ui.outline.expand_all`, `ui.outline.narrow`, `ui.outline.focus`, `ui.outline.narrow_cancel`, `ui.outline.refile`, `ui.outline.properties`, `ui.outline.clock_in`, `ui.outline.clock_out`, `ui.outline.query_run`, `ui.outline.link_open` |
| editor | `ui.editor.back`, `ui.editor.save`, `ui.editor.undo`, `ui.editor.redo`, `ui.editor.conflict_mine`, `ui.editor.conflict_theirs`, `ui.editor.conflict_copy` |
| search | `ui.search.back`, `ui.search.query`, `ui.search.open`, `ui.search.reindex`, `ui.search.retry` |
| agenda | `ui.agenda.back`, `ui.agenda.refresh`, `ui.agenda.query`, `ui.agenda.toggle_todo`, `ui.agenda.toggle_tag`, `ui.agenda.clear_filters`, `ui.agenda.open`, `ui.agenda.mode`, `ui.agenda.toggle_section` (T-126, S-023) |
| capture | `ui.capture.back`, `ui.capture.save`, `ui.capture.template_select` |
| capture templates | `ui.capture_templates.back`, `ui.capture_templates.create`, `ui.capture_templates.edit`, `ui.capture_templates.save`, `ui.capture_templates.delete` |
| refile | `ui.refile.back`, `ui.refile.confirm`, `ui.refile.cancel` |
| properties | `ui.properties.back`, `ui.properties.save` |
| settings | `ui.settings.back`, `ui.settings.save`, `ui.settings.retry`, `ui.settings.shutdown`, `ui.settings.open_capture_templates`, `ui.settings.open_diagnostics` |
| diagnostics | `ui.diagnostics.back`, `ui.diagnostics.refresh`, `ui.diagnostics.copy`, `ui.diagnostics.clear` |

Атрибуты — только технические: относительный путь файла (`file=notes/a.org`),
номер строки (`line=42`), идентификатор тега (`tag=work`), режим (`mode=native`).
Содержимое заметок, заголовки и текст запросов **не** пишутся.

### 3. Тайминги (`perf.*`)

Оборачиваем существующие операции в `AppLog.measureSuspend` / `AppLog.measure`
(внутри ViewModel — до вызова репозитория, чтобы мерить «пользовательское»
время):

| Имя | Где |
|---|---|
| `perf.folder.scan` | `FolderSetupViewModel` — сканирование папки |
| `perf.folder.sync` | `FolderSetupViewModel` — синк зеркала после скана |
| `perf.mirror.sync` | `SafMirrorSyncEngine.sync` (фоновый и ручной) |
| `perf.index.pass` | `SafOrgIndexer` — проход индексации |
| `perf.outline.load` | `OutlineViewModel.load` — чтение + разбор |
| `perf.outline.query` | `OutlineViewModel.runEngineQuery` — запрос к движку |
| `perf.editor.load` | `EditorViewModel.load` |
| `perf.editor.save` | `EditorViewModel.save` |
| `perf.capture.save` | `CaptureViewModel.save` |
| `perf.capture.template.save` | `CaptureTemplatesViewModel.save` |
| `perf.refile.move` | `RefileViewModel` — перенос |
| `perf.properties.save` | `PropertiesViewModel` — сохранение свойств |
| `perf.search.query` | `SearchViewModel` — запрос по индексу |
| `perf.agenda.query` | `AgendaViewModel` — agenda (движок или нативно) |

Правила:

- измеряется только «полезная» работа; ожидание UI (debounce, анимации) — вне
  измерения;
- `measureSuspend` не ломает отмену (`CancellationException` пробрасывается);
- атрибуты — технические (`file=`, `lines=`, `count=`, `source=native|engine`).

### 4. События жизненного цикла

- `lifecycle.app.start` — в `AndromacsApplication.onCreate`;
- `lifecycle.app.background` / `lifecycle.app.foreground` — `MainActivity.onStop` /
  `onStart` (вид `LIFECYCLE`);
- ошибки — вид `ERROR`: например, падение операции (`outcome=failure` у тайминга
  уже покрывает) плюс `AppLog.event("error.<домен>", EventKind.ERROR)` там, где
  ошибка обрабатывается и показывается пользователю.

### 5. Тесты

- `app/src/test/java/com/example/andromacs/feature/logging/InstrumentationTest.kt`
  (название на усмотрение исполнителя) — проверки, что:
  - `AppLog.event("ui.editor.save")` попадает в кольцо и в счётчик событий;
  - `AppLog.measureSuspend` пишет `Timing` с `SUCCESS`, при исключении — `FAILURE`;
  - отмена (`CancellationException`) пробрасывается;
  - после `AppLog.reset()` состояние пустое.

## Acceptance criteria

- AC-1: каждый экран логирует переход (`nav.*`) ровно один раз на смену.
- AC-2: перечисленные кнопки пишут `ui.*` события.
- AC-3: перечисленные операции измеряются и пишут `perf.*` тайминги; при ошибке —
  `outcome=failure`.
- AC-4: в журнал не попадают содержимое заметок, заголовки и текст запросов.
- AC-5: unit-тесты на инструментацию зелёные; существующие тесты не сломаны.

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: STATE.md, BACKLOG.md, этот файл, CHANGELOG.md (если заметное изменение).
- Коммиты — Conventional Commits.

## Необходимые тесты

- unit (`:app`): проверки из п. 5;
- регресс существующих unit-тестов `:app` (ViewModel-ы меняются — их тесты должны
  остаться зелёными).

## Риски

- Инструментация в `ViewModel` меняет их конструкторы → обновить `factory(...)`
  и существующие тесты (`*ViewModelTest`), не ломая публичные API экранов.
- Слишком частая запись (например, на каждый кадр) — не делать: только на
  пользовательские действия и завершённые операции.

## Зависимости

- От: T-072, T-073. На: T-075.

## Оценка сложности

M (1–2 дня)

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/MainActivity.kt`
- `app/src/main/java/com/example/andromacs/AndromacsApplication.kt`
- `app/src/main/java/com/example/andromacs/feature/**/*.kt` (экраны и ViewModel'ы)
- `app/src/main/java/com/example/andromacs/core/mirror/SafMirrorSyncEngine.kt`,
  `app/src/main/java/com/example/andromacs/core/index/SafOrgIndexer.kt`
- `app/src/test/java/com/example/andromacs/feature/logging/*Test.kt`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-10 | Создано |
| 2026-11-10 | Выполнено: переходы (`nav.*`) — по одному на смену экрана (LaunchedEffect по имени экрана); кнопки всех экранов (`ui.*`); тайминги `perf.*` (14 операций из таблицы); `lifecycle.app.start/foreground/background`; ошибки `error.*` (folder/outline/editor/search/agenda/capture). Тесты `:app`: `InstrumentationTest` 5. Попутно исправлены 3 androidTest-файла (`assertDoesNotExist` → `assertIsNotDisplayed`, добавлен `onBack = {}`) — иначе `assembleDebugAndroidTest` не компилировался. |
