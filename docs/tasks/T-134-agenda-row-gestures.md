# T-134: Жесты на строке повестки — меню и долгий тап

- **ID:** T-134
- **Спека:** S-024 (FR-C)
- **Статус:** implemented (2026-11-14)

## Суть

Заменить простое `.clickable` на `AgendaRow` на `combinedClickable`:
- **Одиночный тап** → контекстное `DropdownMenu` (4 пункта).
- **Долгий тап** → сразу открыть файл (в будущем — с narrowing, пока без).

## Что сделать

### 1. `AgendaRow` (AgendaScreen.kt, ~линия 475)
Сейчас:
```kotlin
.clickable(onClick = onClick)
```
Заменить на `combinedClickable` + `DropdownMenu`. В body строки обернуть в `Box`, добавить `var menuOpen by remember { mutableStateOf(false) }`, рендерить `DropdownMenu` внутри `Box`.

```kotlin
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AgendaRow(
    entry: AgendaEntry,
    onOpen: () -> Unit,
    onRefile: (() -> Unit)? = null,
    onProperties: (() -> Unit)? = null,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("agenda-row-${entry.filePath}-${entry.startLine}")
                .combinedClickable(
                    onClick = { menuOpen = true },
                    onLongClick = {
                        AppLog.event(
                            "ui.agenda.row.long_press",
                            attributes = mapOf(
                                "file" to entry.filePath,
                                "line" to entry.startLine.toString(),
                                "gesture" to "long_press",
                            ),
                        )
                        onOpen()
                    },
                )
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            // ... существующее содержимое строки (TODO-бейдж, headline, дата/файл) ...
        }

        DropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.agenda_row_open)) },
                onClick = {
                    menuOpen = false
                    AppLog.event("ui.agenda.row.open", attributes = mapOf(
                        "file" to entry.filePath,
                        "line" to entry.startLine.toString(),
                        "action" to "open",
                    ))
                    onOpen()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.agenda_row_open_focus)) },
                onClick = {
                    menuOpen = false
                    AppLog.event("ui.agenda.row.open_focus", attributes = mapOf(
                        "file" to entry.filePath,
                        "line" to entry.startLine.toString(),
                        "action" to "focus",
                    ))
                    // Пока narrowing-переход не реализован — то же, что «Открыть».
                    onOpen()
                },
            )
            if (onRefile != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.agenda_row_refile)) },
                    onClick = {
                        menuOpen = false
                        onRefile()
                    },
                )
            }
            if (onProperties != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.agenda_row_properties)) },
                    onClick = {
                        menuOpen = false
                        onProperties()
                    },
                )
            }
        }
    }
}
```

### 2. `AgendaScreen` — новые колбэки
Добавить параметры `onRefile: (filePath: String, startLine: Int) -> Unit = { _, _ -> }` и `onProperties: (filePath: String, startLine: Int) -> Unit = { _, _ -> }` в сигнатуру `AgendaScreen`. Пробросить в `AgendaRow`:

```kotlin
AgendaRow(
    entry = entry,
    onOpen = { onOpen(entry.filePath, entry.startLine) },
    onRefile = { onRefile(entry.filePath, entry.startLine) },
    onProperties = { onProperties(entry.filePath, entry.startLine) },
)
```

### 3. `AgendaRoute` — проброс до `MainActivity`
Добавить параметры в `AgendaRoute`:
```kotlin
onRefile: (filePath: String, startLine: Int) -> Unit,
onProperties: (filePath: String, startLine: Int) -> Unit,
```
И пробросить в `AgendaScreen`.

### 4. `MainActivity` — обработка refile/properties из агенды
В вызов `AgendaRoute` (линия 282) добавить:
```kotlin
onRefile = { path, line ->
    refilePath = path
    refileStartLine = line
    refileSession = "agenda-${System.currentTimeMillis()}"
},
onProperties = { path, line ->
    propertiesPath = path
    propertiesStartLine = line
    propertiesSession = "agenda-${System.currentTimeMillis()}"
},
```

### 5. Тесты
- Обновить существующий `itemClick_reportsFileAndLine` — теперь тап открывает меню, а не сразу файл.
- Добавить тест: долгий тап вызывает `onOpen`.
- Добавить тест: пункты меню «Открыть» и «Открыть с фокусом» вызывают `onOpen`.

## Не делать
- Narrowing-переход (FR-C4, OQ-044) — будет отдельно.
- Новых модулей/зависимостей.

## Где код
- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaScreen.kt` — `AgendaRow`, `AgendaScreen`, `AgendaRoute`
- `app/src/main/java/com/example/andromacs/MainActivity.kt` — вызов `AgendaRoute`
- `app/src/androidTest/java/com/example/andromacs/feature/agenda/AgendaScreenTest.kt`
- `app/src/main/res/values/strings.xml` — строки `agenda_row_*` уже добавлены

## Что сделано

1. `AgendaRow` переведён на `combinedClickable`: одиночный тап открывает
   `DropdownMenu` (Открыть / Открыть с фокусом / Перенести… / Свойства),
   долгий тап сразу вызывает `onOpen` (AppLog: `ui.agenda.row.long_press`).
2. «Открыть» и «Открыть с фокусом» вызывают `onOpen` (AppLog:
   `ui.agenda.row.open` / `ui.agenda.row.open_focus`); narrowing-переход
   отложен (FR-C4/OQ-044).
3. Новые колбэки `onRefile`/`onProperties` проброшены через `AgendaScreen` →
   `AgendaRoute` → `MainActivity`.
4. В `MainActivity` refile/properties из агенды заполняют `refile*`/
   `properties*`-состояние (инкремент session-счётчика).
5. `AgendaScreenTest`: `itemClick_opensContextMenu`, `menuOpen_reportsFileAndLine`,
   `menuOpenFocus_reportsFileAndLine`, `longPress_reportsFileAndLine`,
   `menuRefile_reportsFileAndLine`, `menuProperties_reportsFileAndLine`
   (instrumented, на устройстве не запускались).

## История

- 2026-11-14 — реализовано (T-134, S-024 FR-C).