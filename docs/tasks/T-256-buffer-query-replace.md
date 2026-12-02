# T-256: query-replace текущего буфера (literal + regexp) через M-x (M58)

- **ID:** T-256
- **Статус:** `done` (2026-12-02; AC подтверждён владельцем «подтверждаю», M58 закрыт)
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

## Результат круга 1 (2026-11-24, executor-pro qwen4-max-preview)

### Что сделано

- `ReplaceEngine` (core/editor, чистый JVM): `scan(text, pattern,
  replacement, regexMode)` — non-overlapping матчи (zero-width пропуск,
  правило RegexFind), eager-раскрытие replacement для КАЖДОГО матча
  (ошибка замены — значение ДО начала обхода); literal — Pattern.quote +
  Matcher.quoteReplacement; regex — Java Pattern + appendReplacement
  ($1/${name}/$0, `\`-экраны). Ошибки: EMPTY_PATTERN/BAD_REGEX/
  BAD_REPLACEMENT. `firstFrom(matches, fromOffset, wrapLimit)` — чистый
  примитив обхода. Нюанс JDK: `matcher.find(from)` сбрасывает
  append-position в 0 → раскрытая часть = `buffer.substring(start)`
  (поймано JVM-тестами первого прогона).
- VM-сессия (`EditorViewModel`): `startQueryReplace` (валидация до
  правок), `confirmReplace`/`skipReplace`/`replaceAll`/`stopReplace`,
  `refreshReplace` (переопределение матча после внешних правок/undo —
  dirty-текст источник), `dismissReplaceDone`; StateFlow `replaceState`/
  `replaceDone` (одноразовый отчёт «Заменено: N» с токеном). Каждая
  замена — `applyMxEdit` (один undo-шаг, без форс-сейва); окно/курсор —
  `applyJump`/jumpToLine к строке матча (инфраструктура T-254). Сессия
  сбрасывается при load/releaseBuffer/внешней перезагрузке (TheirsLoaded).
- UI: `EditorReplacePanel.kt` (НОВЫЙ файл, паттерн EditorFindPanel.kt) —
  диалог ввода (replace-input/replace-with/replace-run/replace-error) и
  панель подтверждения (replace-bar/replace-info/replace-confirm/
  replace-skip/replace-all/replace-stop); проводка в EditorScreen:
  подсветка текущего матча поверх faces (FindOverlayTransformation),
  скролл ~10% от верха (pendingReplaceScroll, паттерн find), баннеры
  replace-done/replace-no-matches (авто-скрытие 3 с), аппаратные y/n/!/q
  через onPreviewKeyEvent только при активной сессии.
- Реестр: +query-replace/+query-replace-regexp в EDITOR_FILE (forEditor
  14→16), алиас replace-string → query-replace; +19 строк strings.xml.

### Зафиксированная семантика (решения исполнителя)

- Wrap: обход от курсора вперёд; при исчерпании — ОДИН wrap к началу
  региона; wrap-фаза ограничена матчами ДО исходной позиции курсора
  (лимит следует за delta правок после wrap). Замена продолжается ЗА
  вставленным текстом (паттерн в замене не зацикливает); прогресс
  гарантирован (zero-width пропущены, offset растёт или текст короче).
- Сужение (FR-R1.6): корпус — narrowed-срез (паттерн find-корпуса T-254),
  курсор клампится в сужение, wrap внутри него; замена пишет абсолютный
  диапазон ПОЛНОГО буфера (байты вне матча целы, паттерн mxInsertText).
- Literal-режим регистрозависим (Pattern.quote) — в отличие от
  регистронезависимого TextFind панелей поиска.
- Курсор ставится в начало строки матча (jumpToLine, паттерн T-254),
  не в конец замены; скролл ~10% от верха viewport.
- Поля диалога очищаются при закрытии (паттерн find-панели FR-S5);
  emacs-дефолты «прошлые значения» — не v1.
- Панели взаимоисключающие: старт replace закрывает find-панель;
  isearch-forward останавливает replace-сессию.
- No-op замена (текст идентичен): без undo-шага и без счёта, обход
  продолжается за матч; «стоп»/исчерпание публикуют отчёт «Заменено: N».
- Поля ввода singleLine: многострочная замена поддержана ядром/VM
  (тесты), но не вводится из UI v1 (аналог C-q C-j — не цель).
- BackRouting не тронут: панель — контекст экрана; системная «Назад»
  при активной сессии ведёт себя как обычно (выход из редактора).

### Числа проверок

- `:core:editor:test` — **326/326** (0 fail; +16 ReplaceEngineTest).
- `:app:testDebugUnitTest` — **905/905** (0 fail; +18
  EditorViewModelReplaceTest, MxCommandsTest обновлён 14→16 +алиасы).
- `:app:connectedDebugAndroidTest` EditorScreenTest — **42/42**
  (37 существующих + 5 новых: literal y+undo по одной, regex-ошибка до
  начала, skip+stop, «все»+undo, матч вне окна S-029). Финальный прогон
  на финальном коде (после фикса сброса полей диалога) — 42/42, 0 fail.
- Maestro `--only 00,103 --keep-emulator` — **PASS 2/2** (одноразовый
  прогон автором, docs/15 § «Режимы» п.4).
- Visual sanity: скриншоты диалога и панели light+dark прочитаны —
  фон/читаемость в норме, подсветка матча видна в обеих темах;
  `uiautomator dump`: replace-bar [0,2159][1080,2337], кнопки
  y≈2212–2338 — ниже статус-бара (0–136), 4 кнопки в ряд помещаются;
  тапы кнопок подтверждены флоу 103.

### Трассировка флоу 103 (R-TRACE, краткая)

seed demo.org восстановлен → outline → редактор whole-file (курсор в
конце) → M-x literal-команда → диалог «текст»/«контент» → «Начать»:
wrap к единственному матчу «Ещё текст.» (строка 13), панель + пометка
«с начала буфера», текст цел → «Заменить (y)»: «Ещё контент.», панель
ушла, «Заменено: 1» → undo: «Ещё текст.», буфер чистый → M-x
regexp-команда → «(Ещё) (текст)»/«$2 $1» → y: «текст Ещё.» (группы),
«Заменено: 1» → undo: «Ещё текст.» → M-x regexp → «[unclosed»/«x» →
«Начать»: ошибка В диалоге до обхода, панели нет → «Отмена»: текст
не изменился, редактор цел. Полная пошаговая трассировка — в комментариях
«Состояние» самого флоу.

Два дефекта флоу, найденных и исправленных автором в круге 1:
1. Поля диалога сохраняли прошлые значения, Maestro inputText не стирает
   → regex-сегмент получил склеенный паттерн (NoMatches). Фикс: сброс
   полей при закрытии диалога (продуктовый, паттерн FR-S5).
2. Ассерт текста редактора при открытом диалоге не матчит (иерархия
   окна диалога, testing-flaky п.18) → перенесён после «Отмены».

### Замедления (NFR-3, зафиксировать, не оптимизировать)

- Каждый шаг обхода (confirm/skip/all/refresh) заново сканирует ВЕСЬ
  корпус и раскрывает replacement всех матчей: O(матчи × текст) на
  «все» (квадратично по числу матчей). Для типичных буферов (<150 KiB,
  десятки матчей) незаметно; на больших файлах с сотнями матчей —
  заметная пауза. Оптимизация (инкрементальные offsets/ленивое раскрытие)
  — долг, не круг T-256.
- refreshReplace при открытой панели сканирует корпус на каждое изменение
  буфера (ввод) — тот же класс стоимости, что у find-панели T-254.

### План коммитов (primary)

1. `feat(editor): query-replace буфера через M-x (S-044 FR-R1/FR-R3, T-256)`
   — ReplaceEngine + VM-сессия + EditorReplacePanel/EditorScreen +
   MxCommands + strings.
2. `test(editor): JVM/VM/instrumented replace + Maestro 103 (T-256)` —
   ReplaceEngineTest, EditorViewModelReplaceTest, EditorScreenTest (+5),
   MxCommandsTest, .maestro/103_query_replace.yaml.
3. `docs(m58): результат T-256` — task-файл (primary).

### Самопроверка по AC

- AC-1: обход от курсора + wrap — VM-тесты `confirm and skip walk
  forward…`, `cursor at the end wraps…`, `forward phase starts at the
  cursor…`; y/n/!/q — VM + instrumented `skipAndStop`/`all` + флоу 103;
  подсветка — скриншоты light/dark (матч «текст» выделен); ~10% —
  pendingReplaceScroll-эффект (паттерн T-254) + instrumented
  `matchOutsideWindow_shiftsWindowToMatch`; окно сдвигается — VM
  `windowed buffer shifts…` + instrumented.
- AC-2: undo по одной — VM `each replacement is a separate undo step`,
  `replaceAll is a series…`, instrumented literal-тест (2 undo), флоу
  103 (undo после каждой замены); regex-ошибка до начала — VM
  `regex compile error…`/`empty pattern and bad replacement…`,
  instrumented `regexpError_shownBeforeStart_textUntouched`, флоу 103
  (сегмент 3); literal-экранирование — ReplaceEngineTest + VM
  `literal replacement keeps dollar…`.
- AC-3: 2 команды — MxCommandsTest (16, порядок, алиас replace-string,
  аудит диспетчеров); JVM 326+905 зелёные; instrumented 42/42; флоу 103
  PASS автором; visual sanity light+dark выполнен.

### Отклонения от контракта

- Композаблы диалога/панели вынесены в НОВЫЙ `EditorReplacePanel.kt`
  (вместо разрастания EditorScreen.kt) — прецедент EditorFindPanel.kt
  T-254; проводка и теги — по контракту.
- Семантика wrap/сужения/курсора зафиксирована выше (контракт требовал
  «зафиксируй семантику»).
- Прочих отклонений нет; save-pipeline/зеркало/BackRouting/agenda/outline
  не тронуты; коммитов не делал; демоны/эмулятор не гасил.

### Память

`memory_pressure -Q`: free 75% до работы → **71%** после (эмулятор
emulator-5554 тёплый, переиспользован; демоны не останавливались).

## История

| Дата | Что |
|---|---|
| 2026-11-24 | Создано (primary): S-044 accepted |
| 2026-11-24 | Круг 1 (executor-pro qwen4-max-preview): реализация + проверки, статус done. Круги: 1; executor-pro qwen4-max-preview |
| 2026-12-02 | M58 закрыт: «подтверждаю» владельца — AC подтверждён, архив [M58](../history/milestones/M58.md) |
