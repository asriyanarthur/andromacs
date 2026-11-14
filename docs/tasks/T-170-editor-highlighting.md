# T-170: Редактор — подсветка окна через VisualTransformation

- **ID:** T-170
- **Статус:** `done` (2026-11-15 — `OrgHighlightTransformation` (data class,
  AnnotatedString той же длины, OffsetMapping.Identity, клиппинг спанов,
  guard `MAX_HIGHLIGHT_LINES=20 000` через `isHighlightable`); EditorScreen:
  spans = remember(fieldValue.text, todoKeywords) c runCatching →
  `ui.faces.scanner_error`, `visualTransformation` в BasicTextField,
  `perf.editor.highlight` троттлинг 1/20 (AtomicInteger); todoKeywords
  проброшен EditorRoute←AppRoot (один ханк); оконная механика не тронута
  (ревью diff); `:app:testDebugUnitTest` 412/0 (+10), lint 0 errors;
  AC-2/AC-3 (E2E 90, perf на эмуляторе) — проверяются в T-175)
- **Milestone:** M38
- **Связь со спецификацией:** [S-030](../specs/S-030-org-faces-and-highlighting.md) FR-C (§5.3)

## Контекст

`EditorScreen.kt` (~1182 строки): `BasicTextField` (~711) с
`value = fieldValue` (текст окна, ADR-0020), textStyle — monospace
`bodyLarge.copy(color = onSurface)`; есть `pointerInput`-жест DatePicker
(T-136/T-139, `getOffsetForPosition` по `layout` из `onTextLayout`) и оконная
механика (T-162: координаты окна — хрупко, трогать запрещено). Подсветка —
только `VisualTransformation` с identity-оффсетами: текст поля не меняется.

Инструменты: `OrgFaceScanner.scanBlock` (T-167), `LocalOrgFaces.spanStyle`
(T-168). `TodoKeywordSet` пробросить из `AppRoot` (там уже есть
`todoKeywords` — передаётся в `OutlineRoute`).

## Описание работы

1. Новый файл `feature/editor/OrgHighlightTransformation.kt`:
   ```kotlin
   class OrgHighlightTransformation(
       private val spans: List<OrgFaceSpan>,
       private val faces: OrgFaces,
   ) : VisualTransformation {
       // AnnotatedString той же длины + SpanStyle по спанам;
       // OffsetMapping.Identity — ОБЯЗАТЕЛЬНО (текст не меняется).
   }
   ```
   Размер шрифта/семейство в SpanStyle НЕ задавать (FR-C3) — только
   color/fontWeight/fontStyle/decoration/background.
2. `EditorScreen.kt`:
   - `val spans = remember(fieldValue.text, todoKeywords) { runCatching {
     OrgFaceScanner.scanBlock(fieldValue.text.lines(), todoKeywords) }
     .getOrElse { emptyList() /* + AppLog ui.faces.scanner_error */ } }`;
   - guard (FR-C4): строка > 10 000 символов — inline-спаны этой строки не
     влияют (сканер обязан выжить; здесь — только отключение подсветки при
     окне > 20 000 строк: `spans = emptyList()`);
   - `BasicTextField(..., visualTransformation = OrgHighlightTransformation(spans,
     LocalOrgFaces.current))`;
   - perf (FR-C4): `AppLog.measure("perf.editor.highlight")` вокруг расчёта
     спанов, троттлинг — не чаще 1 раза на 20 пересчётов (счётчик в remember).
3. Проброс `todoKeywords: TodoKeywordSet` в `EditorRoute`/`EditorScreen` из
   `AppRoot.kt` (параметр с дефолтом `TodoKeywordSet.DEFAULT`, чтобы не ломать
   существующие вызовы/тесты).
4. Unit-тесты (`:app`): transformation — длина текста не меняется,
   identity-mapping (`originalToTransformed`/`transformedToOriginal` —
   тождественны), спаны применяются (AnnotatedString содержит SpanStyle);
   guard > 20 000 строк → plain.

## Acceptance criteria

- AC-1: `:app:testDebugUnitTest` 0 failures; новые тесты transformation.
- AC-2 (S-030 AC-2): E2E-флоу 90 + `check-90.sh` PASS **без изменений**
  (проверяет tester в T-175) — побайтовость набора доказывает отсутствие
  влияния на текст/окно.
- AC-3: `perf.editor.highlight` в журнале ≤ 8 мс на окне 400 строк (замер
  tester'а на эмуляторе, T-175).
- AC-4: DatePicker-жест (тап по timestamp) и стрелки keybar работают
  (оффсеты identity) — регресс-флоу 80/90.

## Definition of done

- AC-1 + AC-2…AC-4 (подтверждаются в T-175); статус `done`; коммит — primary.

## Риски

- **Главный риск — оконные координаты (T-162).** Запрещено менять: onValueChange,
  reportSelection, scrollState, onTextLayout, fieldValue-синхронизацию.
  Только `visualTransformation` + новые remember-блоки.
- Пересчёт спанов на каждый keystroke: окно ≤ ~400 строк — линейный скан;
  если measure покажет > 8 мс — добавить debounce (snapshotFlow +
  derivedStateOf), не раньше.

## Зависимости

- От: T-167, T-168; на: T-175.

## Оценка сложности

M

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/editor/OrgHighlightTransformation.kt` (новый)
- `app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt`
- `app/src/main/java/com/example/andromacs/ui/AppRoot.kt` (проброс todoKeywords в EditorRoute — минимальный ханк)
- `app/src/test/java/...` (новые тесты)

## Проверка

```bash
cd /Users/asriyanarthur/andromacs
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest :app:compileDebugKotlin :app:lintDebug
```

## Запреты

- Не коммитить. Не трогать оконную механику/VM редактора (EditorViewModel,
  EditorWindowDocument, EditWindowController), OutlineScreen, AgendaScreen,
  `.maestro/`. Не запускать эмулятор. Конфликт-контроль: `AppRoot.kt` править
  точечно (один ханк проброса) — файл также правит T-165 (до этой задачи).
