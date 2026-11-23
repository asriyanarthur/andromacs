# T-255: M-x полный реестр + чистка панели outline + вставка даты (M57)

- **ID:** T-255
- **Статус:** `todo`
- **Milestone / связь:** M57 / S-043 FR-9, FR-10, FR-12 (пункты 9, 10, 12),
  OQ-S043-4/11 закрыты дефолтами; amend S-033/S-037/S-038
- **Исполнитель:** executor-pro (M/L: OutlineScreen + реестр + editor API)
- **Движок:** `Rust/нативно` (FR-12 — формат даты модель v1; остальное UI).

## Цель

1. FR-10: M-x показывает ВСЕ команды с живым диспетчером на экране
   (аудит forAgenda/forEditor/forOccur/QUICK_*); поиск моментальный
   (уже FuzzyMatch без debounce — подтвердить, ничего не дебаунсить).
2. FR-9: верхняя панель outline = только иконки ← и ☰; ✎ «Редактировать»
   в ряд баннера сужения (видна ВСЕГДА), ⤢ «Показать весь файл» рядом
   (только при сужении); ⌕ и ⋮ убрать — команды в M-x.
3. FR-12: M-x `org-time-stamp` (алиас `insert-date`) в редакторе —
   активный `<YYYY-MM-DD Day>` сегодня в курсор, один undo-шаг.

## Файлы

- `app/.../feature/mx/MxCommands.kt` — аудит: на каждом экране все
  команды с диспетчером (editor: +isearch-forward из T-254, +org-time-stamp;
  agenda: +agenda-help из T-249, остальные по живым колбэкам; occur:
  полный набор). Мёртвых пунктов быть не должно. Алиасы emacs-имён.
- `app/.../feature/outline/OutlineScreen.kt` (:1021-1142 TopAppBar,
  :1581-1600 баннер) — панель: ← (иконка, contentDescription «Назад»,
  testTag сохранить), ☰ (drawer-open); ⌕/«Редактировать»/⋮ убрать;
  ряд баннера: ✎ edit (всегда, testTag `outline-edit-action`) + ⤢ widen
  (при сужении, `outline-narrow-show-all` сохранить). Бывшие ⋮-команды
  (collapse/expand all, narrow, find, engine-query, clock-out, versions)
  — все доступны в M-x (диспетчеры уже есть :781-838; добавить
  недостающие id в реестр).
- `app/.../feature/editor/EditorViewModel.kt` — API вставки строки в
  позицию курсора через `applyMxEdit` (:823-859, одно изменение буфера,
  undo); `EditorScreen.kt` — диспетчер org-time-stamp: позиция курсора
  из fieldValue/TextFieldValue, вставка `<YYYY-MM-DD Day>` (день недели
  Locale.ENGLISH как org: Mon/Tue/…; форматтер — чистая функция,
  JVM-тест).
- Тесты: JVM MxCommands-полнота (каждый экран: все id с диспетчером),
  формат timestamp, insert-API (undo-шаг); instrumented
  OutlineScreenTest/EditorScreenTest (панель, ✎ всегда, M-x команды);
  Maestro точечно `--only 00,30,35,36,39a,97` (+ затронутые — по дереву),
  трассировки R-TRACE (панель изменилась — флоу ОБЯЗАТЕЛЬНО обновить).
- Запрещено: BackRouting (кроме уже добавленного T-254), навигацию,
  save-pipeline, runQuery не менять.

## AC

- AC-1: панель outline = ←/☰ иконки; ✎ всегда открывает редактор; ⤢ при
  сужении; ⌕/⋮ нет; все бывшие ⋮-команды в M-x работают.
- AC-2: M-x на каждом экране = все работающие команды (JVM-тест
  полноты); поиск фильтрует на каждый ввод (без debounce).
- AC-3: org-time-stamp вставляет `<сегодня Day>` в курсор, undo
  откатывает, день недели корректен (JVM + instrumented).
- AC-4: JVM/instrumented затронутые зелёные; Maestro точечно PASS;
  visual sanity light+dark (иконки, contentDescription).

## Проверки

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.outline.OutlineScreenTest,com.example.andromacs.feature.editor.EditorScreenTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  .maestro/run.sh --device emulator-5554 --only 00,30,35,36,39a,97 --keep-emulator
```

Эмулятор тёплый, не гасить. Замедления — фиксировать, не оптимизировать.

## Запреты

- Не коммитить; STATE/BACKLOG/CHANGELOG — primary; демоны не гасить.
- В отчёте: memory_pressure -Q (free %).

## Зависимости

- От: T-254 (поиск в M-x/editor), T-249 (agenda-help). На: гейт M57.

## История

| Дата | Что |
|---|---|
| 2026-11-23 | Создано (primary): S-043 accepted |
