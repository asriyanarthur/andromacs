# T-165: Унификация тапов — короткий: меню, долгий: narrowing (код)

- **ID:** T-165
- **Статус:** `done` (2026-11-15 — жесты/навигация/VM по S-032 FR-A…FR-D;
  `:app:testDebugUnitTest` 369/0 (NavStateTest 14, OutlineViewModelTest 43),
  lint 0 errors; отклонения: лямбды `onOpen` в androidTest `AgendaScreenTest`
  (3 шт., подпись +focus), `initialFocus` включён в ключ ViewModel — иначе
  «Открыть»/«Открыть с фокусом» делили бы VM. Прогон E2E — T-166/T-175)
- **Milestone:** M37
- **Связь со спецификацией:** [S-032](../specs/S-032-unified-tap-gestures.md)
  (FR-A…FR-D); amend S-019 FR-1…FR-3, S-024 FR-C1/C2/C4
- **Обоснование выбора движка (ADR-0017 §4):** не применимо; Emacs не участвует.

## Контекст

Жесты строк outline и agenda противоположны (S-032 §1). Кроме того
«Открыть»/«Открыть с фокусом»/долгий тап в agenda делают одно: push
`Screen.Outline(path, startLine)`, а `OutlineViewModel.applyInitialFocus`
всегда сужает. Сохранённый фокус `NarrowingSession` приоритетнее
`initialStartLine` (`reapplyNarrowing`) — долгий тап по задаче A файла, суженного
на B, покажет B.

Текущий код (ключевые точки):

```kotlin
// ui/navigation/Screen.kt
data class Outline(val path: String, val initialStartLine: Int? = null) : Screen
// ScreenCodec.encode: arrayListOf(OUTLINE, screen.path, screen.initialStartLine ?: NO_LINE)

// ui/AppRoot.kt (~265) — agenda:
onOpen = { filePath, startLine -> push(Screen.Outline(filePath, startLine)) },

// feature/outline/OutlineScreen.kt (~798):
.combinedClickable(
    onClick = { onToggleFocus(headline) },
    onLongClick = { refileMenuOpen = true },
)

// feature/agenda/AgendaScreen.kt (~498):
.combinedClickable(
    onClick = { menuOpen = true },
    onLongClick = { AppLog.event("ui.agenda.row.long_press", …); onOpen() },
)
// (~578) комментарий «Пока narrowing-переход не реализован (FR-C4/OQ-044)…»
```

## Описание работы

1. `Screen.Outline` + `val initialFocus: Boolean = true`; `ScreenCodec`:
   encode — 4-й элемент `if (initialFocus) 1 else 0` (только для OUTLINE);
   decode — `list.getOrNull(3) as? Int ?: 1` → `!= 0` (старые 3-элементные
   списки → `true`). Round-trip тесты + тест старого формата.
2. `OutlineViewModel` + параметр `initialFocus: Boolean = true` (конструктор и
   фабрика ~489); логика по S-032 FR-B2…FR-B4:
   - `initialFocus=false` → `applyInitialFocus` не вызывается (скролл к
     `initialStartLine` в UI уже есть — не трогать);
   - `initialFocus=true` и `initialStartLine` резолвится в заголовок →
     стартовый якорь **перезаписывает** сохранённый фокус в
     `NarrowingSession` (в `reapplyNarrowing`/`applyInitialFocus` — initial
     имеет приоритет над сохранённым, один раз на экран); фильтр сохраняется.
3. `OutlineScreen.kt`: swap жестов строки (S-032 FR-C1):
   `onClick = { refileMenuOpen = true }`, `onLongClick = { onToggleFocus(headline) }`
   + `AppLog.event("ui.outline.row.focus_toggle", line, state=narrow|widen)`
   (state — по `isFocused` ДО toggle). Шеврон и ссылки не трогать. Комментарии
   (S-019 FR-1/2/3) переписать под S-032. `OutlineRoute` + параметр
   `initialFocus` → в VM.
4. `AgendaScreen.kt`: `AgendaRow.onOpen: (focus: Boolean) -> Unit`;
   `AgendaRoute/AgendaScreen.onOpen: (String, Int, Boolean) -> Unit`:
   - меню «Открыть» → `onOpen(false)`, событие `ui.agenda.row.open`
     (`action=open`);
   - меню «Открыть с фокусом» → `onOpen(true)`, событие
     `ui.agenda.row.open_focus` (`action=focus`);
   - долгий тап → `onOpen(true)`, событие `ui.agenda.row.long_press`
     (`gesture=long_press`, `action=focus`).
   Удалить устаревший комментарий ~578.
5. `AppRoot.kt`: agenda `onOpen = { filePath, startLine, focus ->
   push(Screen.Outline(filePath, startLine, focus)) }`; поиск и
   `onOpenFileLink` — без изменений (дефолт `initialFocus=true`);
   `OutlineRoute(..., initialFocus = screen.initialFocus)`.

## Acceptance criteria

- AC-1 (S-032 AC-1): unit-тесты кодека (round-trip true/false, legacy
  3-элементный → true) и VM (focus=false → narrowing не активен + scroll-цель;
  focus=true → сужение и перезапись сохранённого якоря) — `:app:testDebugUnitTest` 0 failures.
- AC-2: compile + lint: `:app:compileDebugKotlin`, `:app:lintDebug` — 0 errors.
- AC-3: остальные экраны/жесты не изменены (diff ограничен списком файлов).

## Definition of done

- AC-1…AC-3; task-файл обновлён (статус `done` + факты); коммит — primary.

## Риски

- `reapplyNarrowing` завязан на reload-цикл (S-017 FR-2): приоритет initial-якоря
  не должен сломать «фокус потерян» (`focusLost`) — покрыть тестом.
- Не менять semantics/testTag строк — на них висят остальные флоу.

## Зависимости

- От: — (независима); на: T-166 (флоу), T-169/T-173 (UI правится после жестов).

## Оценка сложности

M

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/ui/navigation/Screen.kt`
- `app/src/main/java/com/example/andromacs/ui/AppRoot.kt`
- `app/src/main/java/com/example/andromacs/feature/outline/OutlineViewModel.kt`
- `app/src/main/java/com/example/andromacs/feature/outline/OutlineScreen.kt`
- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaScreen.kt`
- `app/src/test/java/...` (ScreenCodec-, OutlineViewModel-тесты — найти существующие и расширить)

## Проверка

```bash
cd /Users/asriyanarthur/andromacs
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest :app:compileDebugKotlin :app:lintDebug
```

## Запреты

- Не коммитить. Не запускать эмулятор/Maestro. Не трогать `.maestro/`,
  `EditorScreen.kt`, тему/палитру, файлы других задач.
