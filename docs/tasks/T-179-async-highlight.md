# T-179: Подсветка редактора — расчёт спанов вне keystroke-пути (async + debounce)

- **ID:** T-179
- **Статус:** `done` (2026-11-15 — async-конвейер: LaunchedEffect(text,
  todoKeywords) = debounce (отмена предыдущего ожидания) → delay 40 мс →
  guard по count('\n') (без аллокаций lines()) → withContext(Default) c
  runCatching ВНУТРИ (отмена ≠ scanner_error) → публикация только если
  fieldValue.text == sourceText (race-guard); readyHighlight keyed by
  (fieldValueStartOffset, fieldValueWindow) — сброс при сдвиге окна (T-162);
  stale-спаны клиппятся (identity — запаздывает только цвет);
  perf.editor.highlight — фоновый, +debounce_ms, троттлинг 1/20; JVM-профиль
  scanBlock 400 строк/754 спана: avg 0.72 мс (0.55–1.10, 10 прогонов) —
  сканер не менялся; AC-3 подтверждён полным diff (оконная механика пуста);
  :app 431/0 (+1 stale-клиппинг), :core:parser зелёный, lint 0; CHANGELOG
  Unreleased-запись; эмуляторные числа — T-180)
- **Milestone:** M38 (фикс по итогам T-175 раунд 1)
- **Связь со спецификацией:** [S-030](../specs/S-030-org-faces-and-highlighting.md)
  FR-C2 (ревизия 2026-11-15), NFR-1 (ревизия), AC-2

## Контекст

T-175 раунд 1: синхронный `remember(fieldValue.text) { scanBlock(…) }`
(T-170) на debug-эмуляторе arm64 стоит **13–25 мс** на окно 401 строка /
561 спан — бюджет NFR-1 первой редакции (≤ 8 мс) не выполнен, кадр набора
теряется. Спека amended: расчёт должен быть фоновым (Dispatchers.Default +
debounce ≤ 50 мс), применение stale-safe (последние готовые спаны, клиппинг по
длине; identity-оффсеты — курсор/окно не затрагиваются, запаздывает только
цвет). Оконная механика редактора (T-162) — по-прежнему священна: трогаем
ТОЛЬКО highlight-блок из T-170.

Текущий код (коммит 0c4cc25): `EditorScreen.kt` — блок
`val highlightTicks = remember { AtomicInteger(0) }` + `val spans:
List<OrgFaceSpan> = remember(fieldValue.text, todoKeywords) { … }` +
`val highlight = remember(spans, orgFaces) { OrgHighlightTransformation(…) }`;
`OrgHighlightTransformation` (data class, клиппинг, `isHighlightable`).

## Описание работы

1. `EditorScreen.kt` (EditorContent): заменить синхронный расчёт на async:
   - состояние последних ГОТОВЫХ спанов: `var readyHighlight by remember {
     mutableStateOf<Pair<String, List<OrgFaceSpan>>?>(null) }` (текст, на
     котором спаны посчитаны + спаны);
   - `LaunchedEffect(fieldValue.text, todoKeywords)`: `delay(HIGHLIGHT_DEBOUNCE_MS)`
     (константа 40 мс) → `withContext(Dispatchers.Default) { runCatching {
     scanBlock(lines, todoKeywords) } }` → при успехе и если текст не устарел
     (`fieldValue.text` на момент записи совпадает с рассчитанным — сравнить
     локально) — `readyHighlight = text to spans`; guard `isHighlightable`
     (подсчёт строк — дешёвый `count('\n')`) и runCatching → `ui.faces.scanner_error`
     сохраняются;
   - transformation строится из `readyHighlight?.second ?: emptyList()` —
     СТАРЫЕ спаны продолжают применяться к новому тексту до готовности новых
     (stale-safe: клиппинг внутри `OrgHighlightTransformation` уже есть);
   - `perf.editor.highlight` — мерить фоновый пересчёт (тот же троттлинг
     1/20), атрибуты: `lines`, `spans`, плюс `debounce_ms`;
   - при первой публикации окна (смена `fieldValueWindow`/координат) старые
     спаны неприменимы семантически — допустимо оставить stale (визуально
     клиппятся) ИЛИ сбрасывать `readyHighlight` при сдвиге окна — выбрать
     сброс при изменении windowStart (если он доступен в EditorContent) и
     описать решение в отчёте.
2. Профиль сканера (JVM, локально — в отчёт, не в коммит): замер
   `scanBlock` на окне 400 строк из `home.org`/фикстуры flow 90 (5–10 прогонов,
   среднее): число до/после debounce не критично — фиксируем стоимость фонового
   пересчёта (целевое ≤ 30 мс debug-эмулятор; JVM-число на этой машине — в
   отчёт). Если есть очевидные горячие точки (лишние копирования
   `lines()/joinToString`, повторные проходы) — точечно устранить БЕЗ изменения
   API и поведения (тесты `:core:parser` должны остаться зелёными без правок).
3. Юнит-тесты `:app`: существующие `OrgHighlightTransformationTest` — без
   изменений (transformation не меняется); добавить тест stale-клиппинга, если
   его ещё нет (спаны длиннее текста → обрезаются, длина текста не меняется).
4. E2E не запускать (проверит tester в T-180): флоу 90 побайтово + журнал
   `perf.editor.highlight` (фоновый) + отсутствие jank.

## Acceptance criteria

- AC-1: keystroke-путь без синхронного скана: в композиции нет вызова
  `scanBlock` (ревью diff) — только чтение состояния `readyHighlight`.
- AC-2: `:app:testDebugUnitTest` 0 failures; `:app:lintDebug` 0 errors;
  `:core:parser:test` 0 failures (если сканер оптимизировался).
- AC-3: оконная механика не тронута: onValueChange/reportSelection/scrollState/
  onTextLayout/fieldValue-синхронизация — diff пуст по этим местам.
- AC-4 (tester, T-180): `perf.editor.highlight` — фоновые пересчёты ≤ 30 мс;
  E2E 90 + check-90 10/10 PASS; подсветка визуально догоняет ввод (скриншот).

## Definition of done

- AC-1…AC-3 + верификация tester'ом (AC-4); статус `done`; коммит — primary.

## Риски

- `LaunchedEffect` перезапускается на каждый keystroke (отмена предыдущего
  расчёта) — это и есть debounce-поведение; следим, чтобы отмена не рвала
  журнал (measure внутри withContext — отменённый расчёт не публикуется).
- НЕ вносить правки в fieldValue/оконные ханки (T-162). Любое изменение вне
  highlight-блока = отклонение, требует явного обоснования в отчёте.

## Зависимости

- От: T-170 (влит), T-175 раунд 1 (замеры); на: T-180.

## Оценка сложности

M

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt`
  (только highlight-блок T-170)
- `app/src/main/java/com/example/andromacs/feature/editor/OrgHighlightTransformation.kt`
  (при необходимости — константы/клиппинг; поведение сохранить)
- `app/src/test/java/.../OrgHighlightTransformationTest.kt` (расширение)
- опционально `core/parser/.../OrgFaceScanner.kt` (точечные оптимизации без
  изменения API/поведения)

## Проверка

```bash
cd /Users/asriyanarthur/andromacs
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew :core:parser:test
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest :app:compileDebugKotlin :app:lintDebug
```

## Запреты

- Не коммитить; не трогать `.maestro/` (параллельно T-178), feature/outline,
  feature/agenda, ui/theme, navigation; не запускать эмулятор/connected/
  check.sh; не останавливать демоны.
