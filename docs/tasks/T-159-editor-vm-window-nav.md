# T-159: ViewModel/навигация — оконная правка, narrowing, undo, initialStartLine

- **ID:** T-159
- **Статус:** `done` (2026-11-14 — оконная правка VM, снапшоты
  окно/курсор/якорь, narrowing⊇окно, `Screen.Editor(initialStartLine)`;
  JVM 205/0 + `:app` 350/0, compile AndroidTest/assemble — см. отчёт ниже;
  инстрементальные AC-кейсы проверены гейтом T-161 — финал зелёный)
- **Milestone:** M36
- **Связь со спецификацией:** [S-029](../specs/S-029-windowed-editor.md)
  FR-2…FR-4; [ADR-0020](../adr/0020-windowed-editor.md) §5/§6/§7; детали —
  T-155 §6
- **Обоснование выбора движка (ADR-0017 §4):** нативно; Emacs не участвует.

## Контекст

`EditorViewModel.onTextChanged(text)` сегодня принимает весь текст (или
`replaceWindowEdit` для сужения). Для окна нужен вход
`onWindowTextChanged(window, text)` через preserve-endings API (T-156);
undo/redo-снапшоты расширяются окном/курсором/якорем; `Screen.Editor`
получает необязательный `initialStartLine` (стартовое окно центрируется).

## Описание работы

По T-155 §6 (T-159): `EditorViewModel` — оконный вход правки, dirty/history,
поиск окна после правки; `EditHistory`-снапшоты + окно/курсор/якорь (лимиты
100/16 МиБ не меняются); окно ⊆ `narrowing.window`, пересчёт границ при
росте/сжатии; `Screen.kt`/`AppRoot.kt` — `Screen.Editor(path,
initialStartLine?)`, проводка из outline/agenda-открытия; тесты VM и
навигации.

## Acceptance criteria (из T-155 §6)

- AC-1: байты вне окна целы после оконной правки (JVM, побайтово).
- AC-2: undo/redo через границу окна восстанавливает текст и позицию.
- AC-3: сужённый режим + окно (S-017-сценарии зелёные).
- AC-4: `initialStartLine` в середине/конце файла — окно и скролл на строке.
- AC-5: `EditorViewModelTest` + navigation-тесты расширены, старые без
  ослаблений.

## Definition of done

- AC выполнены; обновлён только этот файл; коммит — primary.

## Необходимые тесты

- VM (оконная правка/undo/narrowing), навигационные (Screen.Editor с
  initialStartLine, Saver round-trip).

## Риски

- Рассинхрон окна и narrowing при правке → тесты AC-3; интерфейс с T-158
  согласовать до реализации (общий контракт `onWindowTextChanged`).

## Зависимости

- От: T-156, T-157 (интерфейс — с T-158); на: T-160, T-161.

## Оценка сложности

M

## Затронутые файлы

- `app/src/main/.../feature/editor/EditorViewModel.kt`, `EditorScreen.kt`
  (route-часть), `ui/navigation/Screen.kt`, `ui/AppRoot.kt`, тесты

## Запреты

- НЕ менять save-pipeline и `EditHistory`-лимиты; НЕ запускать check.sh/
  Maestro/connected; НЕ коммитить; docs — только свой task-файл.

## Отчёт о реализации (2026-11-14)

### Контракт UI ↔ VM

- `EditorWindowState(window: EditorWindow?, startOffset: Int)` — `window == null`
  ниже порога 150 КиБ (whole-file путь без изменений); `startOffset` — абсолютный
  LF-offset первого символа окна для перевода локальных offset'ов Compose в
  документные.
- `EditorSelectionRequest(start, end, token)` — absolute-выделение, которое поле
  применяет после load/undo/redo (token делает повторные restore различимыми).
- `onWindowTextChanged(window, text)` — правка окна через
  `replaceWindowEditPreservingEndings`; окно поля принимается равным
  `WindowEdit.window`, затем `onDocumentChanged` и ре-кладка границ narrowing.
- `onSelectionChanged(start, end)` — absolute-курсор/выделение: хранится в
  снапшоте и через `ensureVisible` двигает окно чанками у границы.
- `onWindowScrolledToLine(line)` — вьюпорт проскроллен к документной строке;
  окно двигается контроллером.
- `toAbsoluteOffset/toLocalOffset` — маппинг для инструментов T-136/keybar/
  DatePicker (UI также использует `startOffset` напрямую).

### Что сделано

- VM владеет `EditWindowController` + `BufferWindowDocument` (адаптер к
  `EditorBuffer`, UTF-8-длина без аллокаций, кэш line-start).
- `Screen.Editor(path, initialStartLine: Int? = null)` + codec + `AppRoot`
  (из outline «Редактировать» по-прежнему без строки; «редактор по строке» из
  outline/agenda в текущем коде нет — добавлена только модель/проводка).
- Undo/redo-снапшоты расширены: narrowing-окно, edit-window, absolute-selection;
  лимиты `EditHistory` (100/16 МиБ) не тронуты.
- Сужённый режим: edit-window ⊆ narrowing.window; фокус-диапазон растёт/сжимается
  на delta строк, не подменяется видимым окном; границы клампятся.

### Отклонение (явно)

- В `EditWindowController` добавлен **аддитивный** `setWindow(newWindow)`:
  `onDocumentChanged` сохраняет прежний размер окна, поэтому строка, добавленная
  на границе, выпадала бы из поля. Существующие методы/семантика и тесты T-157
  не изменены; добавлены 3 теста контроллера. Если primary считает это
  изменением контракта T-157 — альтернативы (пересоздание контроллера/подмена
  narrowing) приводят к потере видимых строк, см. отчёт.

### Тесты (новые, `EditorViewModelTest`)

`large documents expose a window…`, `window edit leaves bytes outside…`,
`window edit at the window end…`, `undo and redo across a window edit…`,
`windowed narrowing keeps the window inside…`, `initial start line centers…`,
`initial start line at the end…`, `windowed offset mapping round trips`,
`window edit preserves CRLF…` (+ 3 в `EditWindowControllerTest`).

### Верификация

`JAVA_HOME=… ./gradlew :core:editor:test :app:testDebugUnitTest
:app:compileDebugAndroidTestKotlin :app:assembleDebug` — BUILD SUCCESSFUL;
`:core:editor` 205/0, `:app` unit 350/0. `check.sh`/эмулятор/Maestro не
запускались (запрет; гейт T-161).

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-14 | Создано (спайк T-155, ADR-0020) |
| 2026-11-14 | Реализовано: оконный вход VM, снапшоты с окном/курсором, narrowing⊇окно, `Screen.Editor(initialStartLine)`; аддитивный `EditWindowController.setWindow` |
| 2026-11-14 | Закрыто `done`: гейт T-161 зелёный (connected 99/0, Maestro 16/16); undo/narrowing/`initialStartLine` — без регрессий |
