# T-256: query-replace текущего буфера (literal + regexp) через M-x (M58)

- **ID:** T-256
- **Статус:** `todo`
- **Milestone / связь:** M58 / S-044 FR-R1, FR-R3 (S-043 FR-4, пункт 4);
  OQ-S043-1/2 закрыты дефолтами (нативно, per-match)
- **Исполнитель:** executor-pro (M: ядро + VM-сессия + UI, R-MODEL)
- **Движок:** `Rust/нативно` — замена в модели/тексте, Java regex (OQ-034),
  работает без Emacs (ADR-0017 §4, R-ENGINE).

## Цель

M-x `query-replace` / `query-replace-regexp` в редакторе: интерактивный
обход матчей от курсора с подтверждением (заменить/пропустить/все/стоп),
подсветка текущего матча, каждая замена — отдельный undo-шаг.

## Файлы

- НОВОЕ ядро `core/editor/.../ReplaceEngine.kt` (чистый JVM): поиск
  матчей (literal — Pattern.quote, regex — Java Pattern; replacement с
  $1-группами, literal — экранирование `\`/`$`), обход от offset с
  wrap-around, ошибка компиляции — значение (паттерн RegexFind T-254).
  JVM-тесты: матчи/группы/literal/ошибки/wrap/пустой паттерн.
- `EditorViewModel.kt` — replace-сессия (паттерны/замена/текущий матч/
  подтверждение): применение через `applyMxEdit` (одно изменение =
  undo-шаг); окно S-029 сдвигается к матчу (jumpToLine, T-254);
  сужение — обход в пределах сужения (зафиксируй семантику); dirty-текст
  буфера — источник.
- `EditorScreen.kt` — диалог ввода паттерн/замена (testTag
  `replace-input`/`replace-with`/`replace-run`), панель подтверждения
  (`replace-confirm`/`replace-skip`/`replace-all`/`replace-stop`),
  подсветка текущего матча (паттерн FindOverlayTransformation T-254),
  позиционирование ~10% от верха.
- `MxCommands.kt` — query-replace, query-replace-regexp в forEditor
  (алиас replace-string → query-replace).
- Тесты: JVM ядро + VM-сессия (y/n/!/q, undo на каждый шаг, ошибка до
  начала); instrumented EditorScreenTest; НОВЫЙ флоу
  `.maestro/103_query_replace.yaml` — одноразовый прогон автором
  ОБЯЗАТЕЛЕН (`--only 00,103`, docs/15 § «Режимы» п.4), трассировка.
- Запрещено: save-pipeline/зеркало, BackRouting (панель подтверждения —
  контекст экрана, не overlay), agenda/outline не трогать.

## AC

- AC-1: обход от курсора с wrap; заменить/пропустить/все/стоп работают;
  текущий матч подсвечен и на ~10% от верха; окно сдвигается к матчу.
- AC-2: каждая замена — undo-шаг (undo откатывает по одной); regex-ошибка
  показывается до начала, текст не меняется; literal экранируется.
- AC-3: 2 команды в M-x редактора; JVM/instrumented зелёные; флоу 103
  PASS (прогон автором); visual sanity light+dark.

## Проверки

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :core:editor:test :app:testDebugUnitTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.editor.EditorScreenTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  .maestro/run.sh --device emulator-5554 --only 00,103 --keep-emulator
```

Эмулятор тёплый, не гасить. Замедления — фиксировать, не оптимизировать.

## Запреты

- Не коммитить; STATE/BACKLOG/CHANGELOG/docs/11 — primary; демоны не гасить.
- В отчёте: memory_pressure -Q (free %).

## Зависимости

- От: T-254 (RegexFind/позиционирование/окно), T-255 (M-x-реестр).
  На: T-257 (проект-замена, общее ядро).

## История

| Дата | Что |
|---|---|
| 2026-11-24 | Создано (primary): S-044 accepted |
