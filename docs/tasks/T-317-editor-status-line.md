# T-317: Единая строка статуса редактора (mode line) вместо верхней панели

- **ID:** T-317
- **Статус:** `done` (закрыт вместе с M80 — 2026-12-08, «подтверждаю»;
  [архив M80](../history/milestones/M80.md))
- **Milestone:** M80 (UI редактора; дополняет S-059/S-017)
- **Связь со спецификацией:** [S-059](../specs/S-059-mark-copy-yank.md) §7
  (modeline «Mark · регион N»), [S-017](../specs/S-017-narrowing-in-editor.md)
  FR-7 (баннер сужения), [S-056](../specs/S-056-monospace-everywhere.md)
  (monospace)
- **Движок:** `нативно` — UI Compose, чистый формат-хелпер в `:app`

## Цель

Собрать разрозненный статус редактора в ОДНУ строку у нижнего края (над
клавиатурой, emacs-подобный mode line) и убрать верхнюю панель: «Сужено: …»
было баннером сверху, «Mark · регион N» — отдельной строкой, «●» (изменено) и
имя файла — в `TopAppBar`.

## Решения владельца (2026-12-06)

1. Строка — **внизу, над клавиатурой**, видна всегда (loading/loaded/error).
2. **Верхнюю панель убрать целиком**.
3. Формат — **Emacs-стиль с процентами**: `-UUU:----F1 имя.org (Org) 42%`.
4. «Назад» убрать совсем (выход — системная кнопка/жест).
5. ☰ убрать совсем (панель файлов/буферов — M-x `list-buffers`).
6. `↶`/`↷` — иконки в строке статуса; «Сохранить» — иконка-дискета.
7. Проверочный тег один — `editor-status` (прежние теги удалить).

## Файлы (факт)

- `feature/editor/EditorScreen.kt` — `Scaffold`+`TopAppBar` → `Column` с
  `systemBarsPadding().imePadding()`; новый приватный `EditorStatusLine`;
  `NarrowBanner` → `NarrowFocusLostBanner` (осталось только сообщение о
  потерянном фокусе); удалены `editor-mark-modeline`-блок и «●» из шапки;
- `feature/editor/EditorStatus.kt` (новый) — чистый формат: `flags(dirty)`
  (Emacs `*UUU:----F1`), `percent(line, accessibleLines)`, `lineOfOffset`;
- `res/drawable/ic_editor_save.xml` (новый) — иконка «дискета»;
- `res/values/strings.xml` — `editor_status_mode` (`(Org)`),
  `editor_status_loading` (`загрузка…`); существующие `editor_undo`/`editor_redo`/
  `editor_save`, `editor_narrow_banner`, `outline_narrow_show_all` переиспользованы.
  `mx_desc_widen` НЕ менялся («Показать весь файл» остаётся и в outline, и в M-x —
  ревью D-9); осиротевшая `editor_unsaved_marker` удалена (ревью D-10);
- тесты: JVM `EditorStatusTest` (7); instrumented `EditorScreenTest`
  (76/76, теги/строка обновлены), `BufferDrawerFlowTest` (14/14, ☰ редактора
  заменён на M-x `list-buffers`);
- Maestro: `50_narrow_edit`, `80_agenda_edit_refresh`, `90_editor_large_typing`,
  `95_file_versions`, `98_id_create`, `100_buffers`, `106_replace_from_outline`,
  `97_mx_editor`, `40_perf_home_org`, `30a_outline_body`;
- docs: S-017 §7, S-059 §7 (ред. T-317), STATE, BACKLOG, CHANGELOG.

## Контракт (как реализовано)

1. Строка — последний элемент корневой `Column` экрана: `imePadding()` выше
   поднимает её над клавиатурой, `systemBarsPadding()` — над навигацией.
2. Слева — флаги режима: `-UUU:----F1` (чисто) / `*UUU:----F1` (изменено,
   error-цвет); далее `имя.org (Org) <позиция>`, где позиция — Emacs `%p`
   (`0%` — начало, `Bot` — конец), от доступных строк: при сужении — от
   диапазона сужения, иначе от всего буфера.
3. Отдельные узлы строки: сужение `editor-narrow-banner` («Сужено: …»,
   primary), mark `editor-mark-modeline` («Mark · регион N», primary). Пустые
   сегменты не рендерятся.
4. Действия справа: `editor-undo`, `editor-redo` (↶/↷), `editor-save`
   (дискета); undo/redo/save disabled по прежним правилам (canUndo/canRedo,
   dirty && !saving). Сохранение иконкой доступно и при открытой клавиатуре —
   строка над ней.
5. При сужении тап по строке показывает весь файл (журнал
   `ui.editor.widen source=status`) — прежнее действие кнопки
   «Показать весь файл» верхнего баннера; при сужении без сегмента
   (потерянный фокус) тап также снимает состояние сессии.
6. Верхней панели нет: экран начинается с текста; «Назад» — системная
   кнопка/жест; ☰ в редакторе нет — панель файлов/буферов через M-x
   `list-buffers` (команда существовала с T-240).
7. Строка статуса видна во всех состояниях (loading/loaded/error); в loading
   позиция не показывается.

## AC

- AC-1: единая строка существует и содержит флаги, имя буфера, `(Org)` и
  позицию: `EditorScreenTest.loaded_showsFileNameTextFieldAndDisabledSave`
  (текст `todo.org (Org)`, кнопка save — тег `editor-save`).
- AC-2: «изменено» — это `*` в флагах, отдельного «●» нет:
  `dirty_showsUnsavedMarker`, `EditorStatusTest.flags_*`.
- AC-3: «Сужено: …» и «Mark · регион N» — сегменты строки, не баннеры:
  `narrowed_showsTheSegmentInTheStatusLine_andTapWidens` (тап = widen),
  `emacsCtrlG_clearsTheMarkRegion`, `emacsMark_*` (теги `editor-narrow-banner`,
  `editor-mark-modeline`).
- AC-4: процентовка — `EditorStatusTest` (Top/Bot/клампы/сужение).
- AC-5: верхней панели нет, «Назад»/☰ убраны: визуальный снимок light/dark,
  `BufferDrawerFlowTest` (панель из редактора — M-x `list-buffers`, «Назад»
  закрывает панель).
- AC-6: наборы зелёные: `:app:testDebugUnitTest`, `EditorScreenTest` 79/79,
  `BufferDrawerFlowTest` 14/14; visual light/dark — status-строка читаема,
  дискета видна (круг 2: тёмный фон и `LocalContentColor` через `Surface`);
  dogfood — ожидает.

## Проверки (факт)

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest          # зелёный
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=\
com.example.andromacs.feature.editor.EditorScreenTest          # 79/79
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=\
com.example.andromacs.feature.buffer.BufferDrawerFlowTest      # 14/14
.maestro/run.sh --only 00 --device emulator-5554               # PASS (сброс папки)
```

Visual: `/tmp/vs_editor3.png` (light), `/tmp/vs_editor_dark2.png` (dark) —
строка `-UUU:----F1 agenda.org (Org) Bot` + ↶ ↷ дискета; шапки нет.

## Запреты (соблюдены)

- Не менять save-pipeline, undo/redo и M-x-команды (только точки входа).
- Не трогать narrowing-семантику и mark/region (теги и тексты сохранены).
- Не менять экраны вне редактора (M-x `list-buffers` существовал).

## Dogfood

1. Открыть файл → «Редактировать» → вверху сразу текст, внизу одна строка
   `-UUU:----F1 <файл> (Org) <N%>`.
2. Поставить курсор в середину файла → процент растёт; в конце — `Bot`.
3. Изменить текст → первый символ флагов становится `*` (красный), дискета
   активна; тап по дискете → «Сохранено», флаги снова `-`.
4. `C-SPC` + `M-f` → в строке появляется «Mark · регион N»; `C-g` — исчезает.
5. `M-x` → `org-narrow-to-subtree` → в строке «Сужено: <заголовок>»; тап по
   строке → весь файл.
6. Открыть панель файлов: `M-x` → `list-buffers` (☰ убран по решению).
7. Системная «Назад» из редактора возвращает в outline (кнопки «Назад» нет).

## История

| Дата | Что |
|---|---|
| 2026-12-06 | Создано и реализовано по решениям владельца (см. «Решения владельца»). Круги: 1; DeepSeek V4.1 Flash. |
| 2026-12-06 | Круг 2 — дефекты dogfood: (1) в тёмной теме редактор был светлым (удалённый `Scaffold` давал фон) — корень снова `Surface(color = background)`, даёт и `LocalContentColor` (ревью D-1/D-3); (2) одиночное нажатие Ctrl включало Mark — NUL (`utf16CodePoint == 0`) больше не маппится на `set-mark-command` (ревью владельца, не в отчёте). По ревью также: D-2 (`showWholeFile` снимает и «фокус потерян», журнал не лжёт), D-4 (тесты focusLost/N%/Bot/widen-журнал), D-8 (нет `Bot` в error/loading), D-9 (`mx_desc_widen` возвращён), D-10 (строки/task-файл, удалён «●»), D-11 (панель гасит IME, без `sleep`), D-12 (подпись widen в focusLost), D-14 (устаревший диапазон), D-15 (мёртвый `onBackRequested`), D-16 (отступ строки). Остальные minor (D-5/D-6/D-7/D-13) приняты как долг. |
| 2026-12-09 | Статус в файле приведён к архиву: `done`, задача закрыта вместе с M80 (2026-12-08) |
