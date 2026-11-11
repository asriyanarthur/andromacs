# T-103: Сужённый режим редактора — VM, экран, баннер

- **ID:** T-103
- **Статус:** `done` (2026-11-11)
- **Milestone:** M17
- **Связь со спецификацией:** S-017 (FR-3…FR-8, FR-10, FR-11, AC-3, AC-5…AC-8,
  TC-6, TC-7)

## Контекст

Сужение живёт в outline; редактор о нём не знает. S-017 FR-3: нажатие
«Редактировать» при активном фокусе открывает редактор сужённым на поддерево;
FR-4 — в поле только диапазон; FR-5 — правка меняет только диапазон; FR-7 —
баннер и действие «Показать весь файл»; FR-8 — undo/redo, dirty и конфликты
остаются на весь файл.

Основа: T-100 (якорь), T-101 (сессионное состояние), T-102 (`EditorWindow`).

## Описание работы

1. `EditorViewModel`:
   - принимает окно (диапазон) для текущего файла — из сессионного состояния
     (`NarrowingSession`), диапазон уже разрешён в outline;
   - состояние: `EditorState.Loaded` + отдельный флаг «сужено» и окно
     (диапазон), чтобы UI не перерисовывал поле при изменении флагов;
   - `onTextChanged(text)` в сужённом режиме → `buffer.replaceWindow(window, text)`
     (вместо `withEditableText`); в обычном режиме — как сейчас;
   - действие «Показать весь файл» → окно = null (весь файл), сброс фокуса в
     сессионном состоянии (фильтр не трогаем — OQ-031);
   - валидация окна при загрузке: диапазон вне буфера или не соответствует
     ожидаемому заголовку → редактор открывается на весь файл с пояснением
     («фокус не найден — показано всё содержимое»);
   - undo/redo, dirty, сохранение — как сейчас (снимки и байты считаются по
     **всему файлу**); после внешней перезагрузки буфера (KEEP_THEIRS) окно
     снимается.
2. `EditorScreen`:
   - баннер над текстовым полем: «Сужено: <заголовок>» + кнопка «Показать
     весь файл» (теги `editor-narrow-banner`, `editor-narrow-show-all`);
   - без сужения баннера нет — экран выглядит как сейчас;
   - строка `editor_narrow_banner` = «Сужено: %1$s» в `strings.xml`
     (кнопку — переиспользовать `outline_narrow_show_all`).
3. Переход Outline → Editor: `MainActivity` уже переключает флаг `editing` —
   сужение приходит из сессионного состояния, дополнительная навигация не
   нужна.
4. Логирование: событие `ui.editor.narrow_widen` в журнал диагностики (S-013) —
   по аналогии с `ui.outline.*`.

## Обоснование выбора движка (ADR-0017 §4)

**Rust/нативно.** Диапазон приходит из модели Rust-ядра (outline); редактор
парсер не вызывает — значит, он работает и без нативной библиотеки (NFR-14).

## Acceptance criteria

- AC-3: нажатие «Редактировать» при активном фокусе открывает редактор,
  показывающий только поддерево, с баннером «Сужено: <заголовок>» (FR-3, FR-4).
- AC-5: сохранение из сужённого режима пишет **полный** документ; проверка
  ревизии и конфликтный диалог работают как раньше (FR-5, FR-8, FR-11).
- AC-6: фильтр в редакторе текст не ограничивает; после widen фильтр в outline
  остаётся активным (FR-6, FR-7).
- AC-7: undo/redo восстанавливают снимок всего файла; при несовместимости
  диапазона редактор расширяется до всего файла с пояснением, данные не
  теряются (FR-8).
- AC-8: без фокуса редактор работает как раньше — полный файл, без баннера, без
  регрессий (FR-10).
- TC-6 покрыт unit-тестами `:app` (`EditorViewModelTest`): загрузка в сужённом
  режиме; `onTextChanged` пишет в диапазон, остальной файл побайтово не меняется;
  `save()` отдаёт полный документ; widen; undo/redo; «оставить внешнюю».
- TC-7 — E2E (Maestro), отдельным флоем (см. T-104).

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: этот файл, CHANGELOG.md.
- Коммиты — Conventional Commits.

## Необходимые тесты

- unit `:app`: `EditorViewModelTest` — сужённый режим, widen, dirty, save.
- instrumented `:app`: `EditorScreenTest` — баннер и его отсутствие.
- JVM-прогон: `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew :app:testDebugUnitTest`.

## Риски

- Правка в сужёном режиме портит остальной файл ⇒ митигация: единственная
  точка записи — `replaceWindow` (T-102) с побайтовыми тестами; `save()` всегда
  отдаёт полный буфер.
- Потеря несохранённых правок при widen/переключении ⇒ митигация: widen не
  трогает буфер, guard выхода с несохранёнными изменениями (S-005 FR-…,
  T-028) работает как раньше.
- Редактор тянет зависимость от состояния outline ⇒ митигация: связь через
  сессионное хранилище (однонаправленная: редактор читает и сбрасывает фокус).

## Зависимости

- От: T-100, T-101, T-102. На: T-104.

## Оценка сложности

M (1–2 дня)

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/editor/EditorViewModel.kt`
- `app/src/main/java/com/example/andromacs/feature/editor/EditorState.kt`
- `app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt`
- `app/src/main/res/values/strings.xml`
- `app/src/test/java/com/example/andromacs/feature/editor/EditorViewModelTest.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/editor/EditorScreenTest.kt`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-11 | Создано (спека S-017 принята) |
| 2026-11-11 | Реализовано: `EditorViewModel` (+`EditorNarrowingState`, `NarrowingSession`, `showWholeFile`, валидация диапазона, KEEP_THEIRS снимает окно, событие `ui.editor.narrow_widen`), `EditorScreen` (баннер `editor-narrow-banner` / `editor-narrow-show-all`), строка `editor_narrow_banner`, навигация `MainActivity`. Тесты: `EditorViewModelTest` (+9 кейсов), `EditorScreenTest` (+2). Верификация: `:app:testDebugUnitTest` (212 тестов, 0 failures), `:core:editor:test`, `:app:compileDebugAndroidTestKotlin`, `:app:assembleDebug` — зелёные. Отклонение: пояснение о потерянном фокусе переиспользует существующую строку `outline_narrow_focus_lost` (вместо новой). |
| 2026-11-11 | Исправление интеграции (2 дефекта). (1) `:core:editor`: добавлен `WindowEdit` + `EditorBuffer.replaceWindowEdit` — возвращает новый буфер **и новое окно** (число строк по тем же правилам, что `parseEditedText`; `replaceWindow` теперь тонкая обёртка, старое API/тесты T-102 сохранены); `EditorViewModel.onTextChanged` в сужённом режиме обновляет окно, поэтому добавление строки внутри диапазона не обрезает ввод. (2) `resolveNarrowing` проверяет содержимое без парсера: первая строка окна должна начинаться с `*` и содержать `focus.title`, иначе весь файл + `focusLost`. Undo/redo: окно хранится рядом со снимком (`undoWindows`/`redoWindows`, синхронизация по `EditHistory.undoCount/redoCount`), поэтому отмена добавления строки возвращает прежнее (более узкое) окно; фолбэк — валидация+`focusLost`. Тесты: `EditorWindowTest` (+9), `EditorViewModelTest` (+3, один существующий скорректирован под проверку заголовка). Верификация: `:core:editor:test` 120/0, `:core:parser:test` 170/0, `:app:testDebugUnitTest` 215/0, `:app:assembleDebug` — зелёные. |
