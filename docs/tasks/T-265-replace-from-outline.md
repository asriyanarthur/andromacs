# T-265: query-replace из режима просмотра — M-x outline открывает редактор и диалог замены (M58, S-044 ред.)

- **ID:** T-265
- **Статус:** `done` (2026-12-02; AC-5 подтверждён владельцем «принимаю»)
- **Milestone / связь:** M58 follow-up (M58 закрыт 2026-12-02 без этой
  задачи; остаётся в BACKLOG) / S-044 ред. 2026-12-01 FR-R4, FR-R3;
  S-038 (реестр M-x)
- **Обоснование выбора движка:** `Rust/нативно` — используется существующий
  `ReplaceEngine` (Java regex, OQ-034), Emacs не нужен (ADR-0017 §4).
  Нового движка задача не добавляет: только точка входа из outline.

## Контекст

Dogfood владельца 2026-12-01: в M-x на экране outline по слову `replace`
находятся только `project-replace` и `project-query-replace-regexp`;
буферная пара `query-replace`/`query-replace-regexp` живёт только в M-x
редактора (S-044 FR-R3 ред. M58). Владелец просит, чтобы замена была
доступна и в режиме просмотра (outline), без ручного перехода в редактор.

Outline — проекция индекса, а не текстовый буфер (§3 S-044: замена строк
outline не делается). Поэтому вход из outline открывает **редактор того же
файла** на текущей позиции просмотра и сразу показывает существующий диалог
«что/чем»; сама замена остаётся буферной (FR-R1, undo/подсветка/окно) и
работает по dirty-тексту редактора. Agenda не меняется: текущего буфера там
нет, проектная пара уже доступна.

## Описание работы

1. **Реестр M-x** (`app/src/main/java/com/example/andromacs/feature/mx/MxCommands.kt`):
   - перенести `QUERY_REPLACE`/`QUERY_REPLACE_REGEXP` из `EDITOR_FILE` в
     `FILE` (а значит и в `ALL`), в порядке id — после `PROJECT_REPLACE`,
     перед `SWITCH_TO_BUFFER`; алиасы не менять;
   - `forEditor()` получает обе команды через `byId` явно (состав остаётся
     **19**); `forAgenda()` не меняется (**7**, буферной пары нет);
   - обновить комментарии и счётчики: `ALL` **29** (было 27),
     `EDITOR_FILE` **4** (остаются `org-time-stamp`, `save-buffer`, `undo`,
     `undo-redo`).
2. **Outline** (`app/src/main/java/com/example/andromacs/feature/outline/OutlineScreen.kt`):
   - новый параметр `onReplaceFromOutline: ((startLine: Int, regex: Boolean) -> Unit)?`
     (по паттерну `onProjectReplace`); в `mxCommands` пара видна только при
     живом колбэке (FR-T5), иначе скрыта;
   - в `runMxCommand` — две ветки: `QUERY_REPLACE` → `regex = false`,
     `QUERY_REPLACE_REGEXP` → `regex = true`;
   - стартовая строка вычисляется в момент тапа (не в `remember`):
     `rows.getOrNull(listState.firstVisibleItemIndex)?.headline?.startLine`,
     fallback — `narrowing.focus?.startLine`, затем `0`. Строка уходит в
     колбэк; outline-текст не мутируется, буфер не создаётся.
3. **Навигация** (`ui/navigation/Screen.kt`, `ui/AppRoot.kt`):
   - `Screen.Editor` + `initialReplaceRegex: Boolean? = null`
     (`null` — обычный вход ✎, `false` — literal, `true` — regexp);
     поле **одноразовое**: в `encode` не пишется, `decode` даёт `null`
     (восстановление после процесса открывает обычный редактор без диалога);
   - в `AppRoot` для `Screen.Outline`: `onReplaceFromOutline = { line, regex ->
     push(Screen.Editor(screen.path, initialStartLine = line,
     initialReplaceRegex = regex)) }`; существующий `onEdit` не меняется.
4. **Редактор** (`app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt`):
   - `EditorRoute` + `initialReplaceRegex: Boolean? = null`, проброс в
     `EditorContent` (где живут `replaceDialogOpen`/`replaceRegexMode`);
   - когда состояние `Loaded` и `initialReplaceRegex != null` — один раз
     (`LaunchedEffect`/одноразовый токен, без повторного открытия на
     рекомпозиции и после отмены):
     `replaceRegexMode = initialReplaceRegex; replaceDialogOpen = true`;
     `initialStartLine` уже позиционирует курсор через `loadOnEnter`;
   - диалог, запуск (`startQueryReplace` с `absoluteCursorOffset()`),
     y/n/!/q, undo и позиционирование — **без изменений**; отмена диалога
     текст не меняет; автосейва нет (правки dirty, сохраняются как обычно).
5. **Тесты и флоу** — см. ниже; обновить комментарии-счётчики в тестах и
   документации.

## Acceptance criteria

- AC-1: в M-x на outline по запросу `replace`/`замена` видны все четыре
  команды: `project-query-replace-regexp`, `project-replace`,
  `query-replace`, `query-replace-regexp`; без живого колбэка буферная пара
  скрыта (FR-T5). В agenda по-прежнему 7 команд, буферной пары нет.
- AC-2: тап `query-replace` в outline открывает редактор того же файла на
  строке верхней видимой строки просмотра и автоматически показывает
  диалог «что/чем» в literal-режиме; `query-replace-regexp` — в
  regexp-режиме (заголовок диалога). Отмена диалога — редактор открыт,
  текст не изменён; «Назад» возвращает в outline.
- AC-3: замена из этого входа работает как FR-R1: обход от курсора
  (курсор на стартовой строке), подсветка/позиционирование, y/n/!/q,
  каждая замена — отдельный undo-шаг, wrap, сужение редактора; правки
  остаются dirty до обычного сохранения.
- AC-4: состав реестра: `ALL` 29, `forEditor` 19, `forAgenda` 7;
  `MxCommandsTest`, `OutlineScreenTest`, `EditorScreenTest` зелёные;
  новый Maestro-флоу 106 (outline → M-x → query-replace → диалог → отмена)
  прогнан автором одноразово (`--only 00,106`), R-TRACE заполнен; visual
  sanity light+dark.
- AC-5: обновлены S-044 (FR-R4, AC-5), BACKLOG, STATE, этот файл;
  CHANGELOG — при заметном UI-изменении.

## Definition of done

- AC выполнены; затронутые тесты зелёные; сборка не сломана.
- Обновлены: STATE.md, BACKLOG.md, этот файл, S-044, CHANGELOG.md.
- В истории task-файла: «Круги: N; <модель основной сессии>» (R-MODEL).
- Коммиты — Conventional Commits.

## Необходимые тесты

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.outline.OutlineScreenTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.editor.EditorScreenTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  .maestro/run.sh --device emulator-5554 --only 00,106 --keep-emulator
```

- JVM: `MxCommandsTest` — состав 29/19/7, `ALL`/`byId`/алиасы, проектная и
  буферная пары не дублируются.
- Instrumented `OutlineScreenTest`: палитра показывает `mx-item-query-replace`
  и `mx-item-query-replace-regexp` при живом колбэке; тап отдаёт
  `(startLine = верхняя видимая строка, regex = false/true)`; без колбэка
  строк нет.
- Instrumented `EditorScreenTest`: `initialReplaceRegex = false/true`
  открывает диалог нужного режима один раз; отмена не меняет текст;
  повторный вход без флага диалог не открывает; стартовая строка/курсор
  соответствуют `initialStartLine`.
- Maestro 106: новая трассировка в комментариях «Состояние» после каждого
  шага; `00` обязателен в `--only` (R-RERUN).

## Риски

- Автодиалог повторно откроется после отмены/рекомпозиции → одноразовый
  флаг, не `rememberSaveable`-навигация; тест на повторный вход.
- Неверная стартовая строка при фильтре/сужении outline → fallback
  focus/0 + тест позиционирования.
- Расхождение счётчиков палитры в тестах и комментариях → обновить
  `MxCommandsTest` и комментарии в одном коммите.
- Открытие редактора не должно терять dirty-буфер → используется
  существующий `loadOnEnter`; тест «грязный буфер + вход из outline».
- Флоу 106 может флейкать на палитре/диалоге (отдельные окна) → матчить
  по тексту описания/заголовка диалога (docs/testing-flaky п.18).

## Зависимости

- От: T-256 (ReplaceEngine/сессия/диалог), T-257 (паттерн
  `onProjectReplace` в outline), T-254 (позиционирование/окно).
- На: —.

## Оценка сложности

S (полдня).

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/mx/MxCommands.kt`
- `app/src/main/java/com/example/andromacs/feature/outline/OutlineScreen.kt`
- `app/src/main/java/com/example/andromacs/ui/AppRoot.kt`
- `app/src/main/java/com/example/andromacs/ui/navigation/Screen.kt`
- `app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt`
- `app/src/test/java/com/example/andromacs/feature/mx/MxCommandsTest.kt`
- `app/src/test/java/com/example/andromacs/ui/navigation/NavStateTest.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/outline/OutlineScreenTest.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/editor/EditorScreenTest.kt`
- `.maestro/106_replace_from_outline.yaml` (новый)
- `docs/specs/S-044-replace-buffer-project.md`, `docs/BACKLOG.md`,
  `docs/STATE.md`, `docs/CHANGELOG.md` (при заметном изменении)

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-01 | Создано по dogfood-запросу владельца: замена доступна из режима просмотра |
| 2026-12-02 | Круг 1 (DeepSeek V4.1 Flash): реестр 29/19/7 (буферная пара в FILE), вход из outline (строка видимой строки + режим), одноразовый автодиалог в редакторе, тесты JVM/instrumented, флоу 106; статус done. Круги: 1 |
| 2026-12-02 | Деплой `0a3eb6b` в папку тестирования (факты — в [реестре](../history/deployments.md)); AC-5 ждёт dogfood владельца |
| 2026-12-02 | AC-5 подтверждён владельцем: «принимаю. работает» — задача закрыта |

## Результат круга 1 (2026-12-02, DeepSeek V4.1 Flash)

### Самопроверка по AC

| AC | Где и как проверен |
|---|---|
| AC-1 | `MxCommandsTest`: реестр 29 (HEADING 9 + FILE 20), `forEditor` 19, `forAgenda` 7; `query-replace pair is a shared FILE entry...` — запросы `replace`/`замена` находят все четыре команды, agenda буферную пару не показывает. `OutlineScreenTest.mxPalette_showsBothReplacePairsWithLiveCallbacks` / `mxPalette_withoutReplaceCallback_hidesTheBufferPair` — FR-T5 при живом/мёртвом колбэке. |
| AC-2 | `OutlineScreenTest.mxQueryReplace_passesTopVisibleLineAndLiteralMode_thenRegexpMode`: список прокручен, тап отдаёт `startLine` верхней видимой строки и `regex=false/true`. `EditorScreenTest.initialReplaceRegex_literal_opensDialogOnce_cancelKeepsText` / `initialReplaceRegex_regexp_opensRegexpDialog`: диалог нужного режима, отмена текст не меняет, повторно не открывается. Maestro 106: outline → M-x → query-replace → диалог → «Отмена» → текст цел → «Назад» в outline. |
| AC-3 | Семантика FR-R1 не менялась (общий `ReplaceEngine`/сессия VM); существующие EditorScreenTest replace-тесты зелёные. `initialStartLine_positionsCursorForTheReplaceTraversal`: курсор на стартовой строке — обход без wrap-пометки. |
| AC-4 | `:app:testDebugUnitTest` — BUILD SUCCESSFUL; `connectedDebugAndroidTest` (OutlineScreenTest + EditorScreenTest) — 135 тестов, 0 failed; Maestro `--only 00,106` — PASS=2/FAIL=0; visual sanity light+dark — палитра (4 команды) и диалог «Замена в буфере» прочитаны, читаемость и границы в порядке. |
| AC-5 | S-044 (FR-R4/AC-5), BACKLOG, STATE, CHANGELOG обновлены; этот файл — отчёт. |

### Что сделано

- **Реестр M-x** (`MxCommands.kt`): `query-replace`/`query-replace-regexp`
  перенесены из `EDITOR_FILE` в `FILE` (порядок по id после project-пары);
  `ALL` 27 → 29, `EDITOR_FILE` 6 → 4, `forEditor` по-прежнему 19 (пара
  подключается через `byId`), `forAgenda` не менялась (7).
- **Outline** (`OutlineScreen.kt`): параметр `onReplaceFromOutline(startLine,
  regex)`; буферная пара видна только при живом колбэке; в диспетчере
  строка считается в момент тапа (`firstVisibleItemIndex` → headline →
  fallback narrowing focus → 0), outline не мутируется.
- **Навигация** (`Screen.kt`, `AppRoot.kt`): `Screen.Editor(initialReplaceRegex)`
  — одноразовое поле, не кодируется (после смерти процесса — обычный
  редактор); outline делает `push(Screen.Editor(path, line, regex))`.
- **Редактор** (`EditorScreen.kt`): `initialReplaceRegex` проброшен до
  `EditorContent`, где живёт диалог; одноразовый `rememberSaveable`-флаг
  открывает существующий диалог в нужном режиме ровно один раз; отмена
  его не переоткрывает.
- **Тесты/флоу**: обновлены `MxCommandsTest`, `OutlineScreenTest`,
  `EditorScreenTest`, `NavStateTest` (флаг не кодируется); новый
  `.maestro/106_replace_from_outline.yaml` с трассировкой R-TRACE.

### Отклонения от контракта

Нет. `Screen.Editor.initialReplaceRegex` добавлен после `initialStartLine`
(контракт не фиксировал порядок полей); KDoc `ScreenCodec` дополнен
комментарием об одноразовости.
