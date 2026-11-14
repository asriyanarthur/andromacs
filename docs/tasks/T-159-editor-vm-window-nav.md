# T-159: ViewModel/навигация — оконная правка, narrowing, undo, initialStartLine

- **ID:** T-159
- **Статус:** `todo`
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

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-14 | Создано (спайк T-155, ADR-0020) |
