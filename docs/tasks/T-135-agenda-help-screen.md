# T-135: Кнопка «?» и экран справки по синтаксису org-запросов

- **ID:** T-135
- **Спека:** S-024 (FR-F)
- **Статус:** done

## Суть

Добавить в повестку кнопку «?» (рядом с «☰»), открывающую отдельный экран с описанием синтаксиса org-запросов и примерами.

## Что сделать

### 1. Кнопка в TopAppBar
В `AgendaScreen.kt`, в `TopAppBar` → `actions`, добавить `IconButton` с текстом «?»:

```kotlin
actions = {
    IconButton(
        onClick = onOpenHelp,
        modifier = Modifier
            .testTag("agenda-help-button")
            .semantics { contentDescription = helpLabel },
    ) {
        Text("?")
    }
    onOpenDrawer?.let { open ->
        IconButton(
            onClick = open,
            modifier = Modifier
                .testTag("drawer-open")
                .semantics { contentDescription = drawerLabel },
        ) {
            Text("☰")
        }
    }
}
```

### 2. Новый колбэк в AgendaScreen и AgendaRoute
- `AgendaScreen`: параметр `onOpenHelp: () -> Unit = {}`
- `AgendaRoute`: параметр `onOpenHelp: () -> Unit`, пробросить в `AgendaScreen`

### 3. Экран справки — `AgendaHelpScreen`
Новый Composable в `app/.../feature/agenda/AgendaHelpScreen.kt`:

- `Scaffold` + `TopAppBar` с заголовком «Синтаксис org-запроса» и кнопкой «‹ Назад».
- `LazyColumn` с текстом справки (на русском).
- read-only, без интерактивных элементов кроме «Назад».

Примерное содержимое:

```
Поиск в повестке (org-запрос)

Поле org-запроса отправляет команду встроенному Emacs-движку.
Поддерживается синтаксис стандартного org-agenda.

Фильтры по ключевому слову:
  TODO="NEXT"        — задачи с ключом NEXT
  TODO="TODO"        — задачи с ключом TODO

Фильтры по тегам:
  +work              — только задачи с тегом :work:
  -home              — исключить задачи с тегом :home:
  +work-home         — есть :work:, но нет :home:

Фильтры по дате:
  SCHEDULED>="<2026-01-01>"
  DEADLINE<="<2026-12-31>"

Примеры:
  +urgent+TODO="NEXT"
  SCHEDULED>="<2026-01-01>"+project
  TODO="WAITING"-delegated
```

### 4. Навигация в MainActivity
- Добавить boolean `var agendaHelp by remember { mutableStateOf(false) }` (как `diagnostics` или `captureTemplates`).
- В цепочке `if/else` (линия 301): первой проверкой (до `captureTemplates`) добавить `agendaHelp` → `AgendaHelpScreen(onBack = { agendaHelp = false })`.
- В вызов `AgendaRoute`: `onOpenHelp = { agendaHelp = true }`.

### 5. Строки
Добавить в `strings.xml`:
```xml
<string name="agenda_help_title">Синтаксис org-запроса</string>
<string name="agenda_help_label">Справка по поиску</string>
```

### 6. Тесты
- Instrumented: кнопка «?» видна и открывает экран справки.
- Экран справки показывает заголовок и пункты синтаксиса.

## Не делать
- Интерактивных элементов на экране справки.
- Динамической подгрузки содержимого из движка.

## Где код
- `app/.../feature/agenda/AgendaScreen.kt` — кнопка «?»
- `app/.../feature/agenda/AgendaHelpScreen.kt` — новый файл
- `app/.../MainActivity.kt` — навигация
- `app/src/main/res/values/strings.xml`

## Ход выполнения

- **Реализовано:** кнопка «?» (`agenda-help-button`) в `TopAppBar.actions`
  повестки; новый read-only `AgendaHelpScreen` (Scaffold + «Назад» +
  `LazyColumn` с разделами: введение, фильтры по ключу/тегам/датам, примеры);
  boolean-флаг `agendaHelp` в `MainActivity` + первая ветка в цепочке
  `if/else`; `onOpenHelp` проброшен через `AgendaRoute`/`AgendaScreen`;
  строки в `strings.xml`.
- **Тесты:** в `AgendaScreenTest` добавлены два instrumented-теста (кнопка
  вызывает `onOpenHelp`; экран справки показывает заголовок/секции и «Назад»).
  Instrumented-тесты не запускались (нет устройства/эмулятора в этой сессии).
  JVM: `./scripts/check.sh` — SUCCESS (полный `./gradlew test` + lint +
  assembleDebug, 0 failures).
- **Не сделано:** E2E-флоу Maestro — вне рамок задачи (instrumented только).

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-14 | Создано |
| 2026-11-14 | Выполнено: кнопка «?», экран справки, навигация, строки, тесты; статус `done` |
