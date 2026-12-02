# T-257: project-replace по всем файлам зеркала (literal + regexp) через M-x (M58)

- **ID:** T-257
- **Статус:** `done` (2026-12-02; AC подтверждён владельцем «подтверждаю», M58 закрыт)
- **Milestone / связь:** M58 / S-044 FR-R2, FR-R3 (S-043 FR-3, пункт 3);
  amend S-038 (+2 команды)
- **Исполнитель:** executor-pro (L: скан + обход + CAS-запись, R-MODEL)
- **Движок:** `Rust/нативно` — скан MirrorContentSearch, запись через
  save-pipeline приложения; Emacs не участвует (ADR-0017 §4, R-ENGINE).

## Цель

M-x `project-replace` (literal) / `project-query-replace-regexp` (regex):
dry-run список матчей по всем org-файлам зеркала → обход с подтверждением
каждого матча → запись через save-pipeline (CAS). Emacs project.el
аналог: project-query-replace-regexp (C-x p r).

## Файлы

- Ядро ReplaceEngine (T-256) — переиспользовать; скан —
  `core/io/MirrorContentSearch` (лимиты 500 файлов/200 матчей, честный
  truncated; regex Java).
- НОВОЕ VM/репозиторий проект-замены (app-слой): план обхода
  (файл/строка/контекст), состояние сессии (текущий файл/матч,
  подтверждение заменить/пропустить/все-в-файле/стоп); файл открывается
  в редакторе на матче (буфер-модель S-041, switch-to-buffer паттерн);
  запись — существующий save-pipeline (CAS revision/hash); конфликт
  внешней правки — матч пропускается с пометкой, обход продолжается;
  «стоп» сохраняет применённое.
- UI: диалог паттерн/замена (`project-replace-input`/`-with`/`-run`),
  dry-run список (`project-replace-preview`, файл/строка/контекст,
  truncated-пометка), панель подтверждения (`project-replace-confirm`/
  `-skip`/`-all-file`/`-stop`).
- `MxCommands.kt` — project-replace, project-query-replace-regexp
  (диспетчер общий: agenda/outline/editor — где есть доступ к зеркалу).
- Тесты: JVM план/скан/лимиты; VM обход (конфликт пропускает, стоп
  сохраняет); instrumented; НОВЫЙ флоу `.maestro/104_project_replace.yaml`
  — одноразовый прогон автором ОБЯЗАТЕЛЕН (`--only 00,104`), трассировка.
- Запрещено: save-pipeline/CAS-логику НЕ менять (использовать как есть);
  зеркало/индекс, BackRouting, agenda-семантику не менять.

## AC

- AC-1: dry-run список матчей (лимиты/truncated честные); обход
  файл-за-файлом с подтверждением; файл открывается на матче.
- AC-2: запись через save-pipeline; CAS-конфликт пропускает матч с
  пометкой; стоп сохраняет применённое; literal экранируется.
- AC-3: 2 команды в M-x; без движка работает; JVM/instrumented зелёные;
  флоу 104 PASS (прогон автором); visual sanity.

## Проверки

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :core:io:test :core:editor:test :app:testDebugUnitTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=<затронутые классы по дереву>
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  .maestro/run.sh --device emulator-5554 --only 00,104 --keep-emulator
```

Эмулятор тёплый, не гасить. Замедления — фиксировать, не оптимизировать.

## Запреты

- Не коммитить; STATE/BACKLOG/CHANGELOG/docs/11 — primary; демоны не гасить.
- В отчёте: memory_pressure -Q (free %).

## Зависимости

- От: T-256 (ядро ReplaceEngine). На: гейт M58.

## Результат круга 1 (2026-11-24, executor-pro qwen4-max-preview)

### Что сделано

- НОВЫЙ пакет `app/feature/projectreplace/`:
  - `ProjectReplacePlan.kt` — чистый план обхода: группировка хитов скана
    по файлам в порядке скана, `ProjectReplaceScan.query` (REGEX-режим в
    обоих вариантах; literal — `Pattern.quote`, регистрозависимо как
    ReplaceEngine), честный проброс truncated/лимитов;
  - `ProjectReplaceSession.kt` — activity-scoped сессия (прецедент
    BufferRegistry): фазы IDLE/INPUT/SCANNING/PREVIEW/TRAVERSING/DONE;
    валидация до скана (пустой паттерн/bad regex — probe ReplaceEngine;
    bad replacement — expansion-проба на первой строке хита); dry-run
    через СУЩЕСТВУЮЩИЙ `ContentSearchRepository` (MirrorContentSearch,
    500/200); обход файл-за-файлом: навигация `Screen.Editor(path, line)`
    по правилу switch-to-buffer (replace вершины-буферного экрана/push),
    readiness editor-VM (`onEditorReady`, ключи — цель обхода + состояние
    буфера), драйв БУФЕРНОЙ сессии T-256 (`startQueryReplace` от 0,
    confirm/skip/stop) поверх всего dirty-текста; каждая замена — запись
    через СУЩЕСТВУЮЩИЙ `EditorViewModel.save` (SavePipeline, CAS);
    конфликт — откат одного undo-шага, пометка, пропуск остатка файла,
    обход продолжается; «все-в-файле» — авто-confirm с per-match save;
    «стоп» — join незавершённого confirm + финальный save dirty-буфера;
    журнал `ui.project_replace.*`;
  - `ProjectReplaceUi.kt` — диалог ввода (теги `project-replace-input/
    -with/-run/-error`), dry-run превью (`project-replace-preview`,
    файл:строка + контекст, `project-replace-truncated`), панель
    подтверждения (`project-replace-bar/-info/-confirm/-skip/-all-file/
    -stop`, busy блокирует кроме «стоп»), диалог итога
    (`project-replace-done/-summary/-done-skipped`).
- `AppContainer` — holder `projectReplaceSession` (scope Main.immediate).
- `AppRoot` — hoisted-диалоги ввода/превью/итога (паттерн bufferSheetOpen),
  поля паттерн/замена `rememberSaveable`, навигация обхода через
  `SideEffect`-колбэк; диспетчеры в AgendaRoute/OutlineRoute
  (`onProjectReplace`) и EditorRoute (`projectReplaceSession`).
- `EditorScreen/EditorRoute` — панель проект-обхода ВМЕСТО буферной на
  текущем файле; клавиши y/n/!/q ведут в проект-сессию; буферный баннер
  «Заменено: N» подавлен во время обхода; M-x dispatch +2 команды;
  подсветка/позиционирование матча — существующие T-256/T-254.
- `OutlineScreen`, `AgendaScreen` — +`onProjectReplace`, фильтр палитры
  по живому колбэку (FR-T5), dispatch.
- `MxCommands` — +PROJECT_REPLACE/PROJECT_QUERY_REPLACE_REGEXP в FILE
  (ALL 24→26), forEditor 16→18, forAgenda +`projectReplaceAvailable`
  (4→6 при всех колбэках); алиасы «замена в проекте»/«проект замена».
- `strings.xml` — +22 строки (описания команд, диалоги, пометки пропуска).
- Тесты: `ProjectReplacePlanTest` (5), `ProjectReplaceSessionTest` (17:
  валидация до скана, quoting, лимиты/truncated, обход/записи, CAS-конфликт
  с пометкой и продолжением, ошибка записи, стоп сохраняет, все-в-файле,
  skip без записи, vanished-matches, reload-restart, re-entry во время
  save не теряет счёт, dismissDone); `MxCommandsTest` — составы 26/18/6 +
  аудит диспетчеров + новый тест общей пары; instrumented
  `ProjectReplaceUiTest` (4: панель/ busy/ превью+truncated/ итог).
- НОВЫЙ флоу `.maestro/104_project_replace.yaml` (трассировка R-TRACE в
  комментариях «Состояние» после каждого шага).

### Числа

- JVM: `:core:io:test :core:editor:test :core:parser:test :core:emacs:test
  :app:testDebugUnitTest` — **2078 тестов, 0 failures, 0 skipped**
  (новых 22: 17 session + 5 plan; MxCommandsTest обновлён).
- Instrumented (R-INSTR, затронутые классы): `EditorScreenTest,
  OutlineScreenTest, AgendaScreenTest, MxVisualTest, ProjectReplaceUiTest`
  — **180 тестов, 0 failed, 0 skipped** (17m 1s, тёплый контур).
  Повторный точечный прогон после финальной дельты (working-флаг сессии):
  `EditorScreenTest, ProjectReplaceUiTest` — **46 тестов, 0 failed,
  0 skipped** (6m 15s).
- Maestro: `run.sh --device emulator-5554 --only 00,104 --keep-emulator`
  — **PASS=2 FAIL=0** (финальный прогон 20261124-064518, флоу с
  усиленными content-assert'ами; до этого 20261124-063841 PASS).
  Два ранних FAIL — ошибки ожиданий самого флоу (не кода): 7 матчей/4
  файла вместо 4/3 (не учтены second.org:1 и startup-levels.org) и
  гонка re-entry (исправлена в коде, см. решения).
- Visual sanity: 8 скриншотов `.maestro/out/pr-{light,dark}-{input,
  preview,panel,done}.png` (maestro-флоу visual_pr_light/dark, exit 0);
  прочитаны panel light/dark и preview light/dark — фон/читаемость ок,
  панель ниже статус-бара внизу контента, кнопки не перекрыты FAB.

### Самопроверка по AC

- **AC-1**: dry-run — MirrorContentSearch без изменений (лимиты 500/200,
  truncated честный): `ProjectReplacePlanTest` (проброс truncated/
  skippedFiles), флоу 104 превью «Файлов: 4 · совпадений: 7» и
  «Файлов: 3 · совпадений: 3», `assertNotVisible лимит скана`;
  обход файл-за-файлом с подтверждением — флоу 104 (Файл 1/4 → стоп;
  1/3 → 2/3 → 3/3 → итог 3), `ProjectReplaceSessionTest` (confirm walks,
  all-in-file, skip); файл открывается на матче — `Screen.Editor(path,
  firstLine)` + `applyJump`/подсветка T-256 (флоу: контент и «строка 4»
  в info, скриншоты panel).
- **AC-2**: запись — `EditorViewModel.save` → SavePipeline (CAS) без
  изменений: JVM fake-CAS (`cas conflict skips…`, `write error…`),
  флоу-баннер «Сохранено (провайдер без атомарной замены)»; конфликт
  пропускает матч с пометкой и обход продолжается — JVM-тест +
  `project-replace-done-skipped` (instrumented); стоп сохраняет
  применённое — JVM `stop keeps…` + флоу B (Заменено: 1, второй файл
  не открыт, текст нетронут); literal экранируется — `Pattern.quote` +
  `Matcher.quoteReplacement` (JVM `literal replacement keeps dollar…`,
  `literal dry-run query is quoted…`).
- **AC-3**: 2 команды в M-x всех трёх палитр — `MxCommandsTest`
  (26/18/6, аудит диспетчеров, `project-replace pair is shared…`);
  без движка — нативный скан + ReplaceEngine, Emacs не участвует;
  JVM 2078/0, instrumented 180/0; флоу 104 PASS автором (2 прогона);
  visual sanity light+dark — скриншоты прочитаны.

### Решения (спорное решено исполнителем, зафиксировано)

1. Dry-run query — `SearchMode.REGEX` в обоих режимах; literal =
   `Pattern.quote` (регистрозависимо, семантика ReplaceEngine); TEXT-режим
   S-020 (case-insensitive multi-term) для замены не годится.
2. План обхода = файлы dry-run («обход по найденным» при truncated);
   внутри файла авторитетен живой ReplaceEngine-скан всего dirty-буфера
   (файл мог измениться после скана); cross-line regex-матчи внутри
   планового файла тоже заменяются (dry-run построчный).
3. CAS-конфликт: откат ОДНОГО undo-шага, пометка, пропуск остатка файла
   (внешняя правка инвалидировала скан файла), обход продолжается;
   Conflict-состояние остаётся в VM (T-030-диалог при возврате) —
   save-pipeline не меняется.
4. Per-match save (и для «все-в-файле») — N записей на файл; не
   оптимизировать (решение владельца), замедления ниже.
5. Проект-обход расширяет буфер (`showWholeFile`): остаточное сужение
   не ограничивает проект-замену (FR-R2 — все матчи файла).
6. «Стоп» не отменяет незавершённый confirm, а ждёт его (join) — счёт
   и запись не теряются; затем финальный save dirty-буфера.
7. Readiness re-entry (`onEditorReady`) ключуется целью обхода и
   состоянием буфера; флаг `working` запрещает рестарт файла во время
   ожидания save (root cause FAIL №2 флоу 104: рестарт отменял
   confirmOne и терял счёт). Reload clean-буфера (S-041 FR-B5) рестартует
   файловую сессию — JVM-тест `a clean-buffer reload restarts…`.
8. Zero-width-only regex: dry-run показывает хиты, обход не заменяет
   ничего (ReplaceEngine skips zero-width) — честный итог 0.
9. Таймауты load/save 30 с → пометка пропуска файла (не зависание).
10. UI: диалоги ввода/превью/итога hoisted в AppRoot (общий диспетчер);
    панель подтверждения — нижний элемент контента редактора
    (BackRouting не меняется, запрет задачи); busy блокирует
    confirm/skip/all-file, «стоп» доступен всегда.

### Отклонения от задачи

- Нет. save-pipeline/CAS, зеркало/индекс, BackRouting, agenda-семантика
  не тронуты; коммитов нет; STATE/BACKLOG/CHANGELOG/docs/11 не тронуты.

### Трассировка флоу 104 (R-TRACE, конденсат; полная — в комментариях yaml)

- seed run.sh → повестка; M-x → палитра (6 команд с повестки) →
  project-replace → диалог ввода (поля пусты) → «заметк»/«ЗАМЕТК» →
  превью 4 файла/7 матчей, truncated нет → обход: demo.org открыт в
  редакторе на строке 1, панель «Файл 1/4… Заменено: 0» → confirm →
  «Демо-ЗАМЕТКа» записано (CAS), второй матч demo.org pending →
  стоп → итог «Заменено: 1», second/startup-* не открыты, строка 4
  demo.org исходная → второй заход «заметки»/«ЗАМЕТКИ» → превью 3/3 →
  confirm×3 (demo → second → startup-overview, каждый с записью) →
  итог 3, «Обычные домашние ЗАМЕТКИ.» → regexp «[unclosed» → ошибка
  компиляции В диалоге до обхода, файлы целы → Отмена → regexp
  «(Текст) (второй)»/«$2 $1» → превью 1/1 → second.org → confirm →
  «второй Текст ЗАМЕТКИ.» записано → итог 1.

### Замедления (зафиксировать, не оптимизировать)

- Per-match save 0.7–1.7 s (SAF fallback-запись + git-дебаунс),
  «все-в-файле» = N таких записей.
- connected 5 классов 17m 1s на тёплом контуре (EditorScreenTest/
  OutlineScreenTest доминируют).
- Флоу 104 ≈2–3 min (4 сценария, 3 обхода).

### План коммитов (primary)

1. `feat(editor): project-replace session/plan/UI over the mirror (T-257,
   S-044 FR-R2)` — пакет feature/projectreplace, AppContainer, strings.
2. `feat(mx): project-replace/-regexp registry + shared dispatchers
   (T-257, S-044 FR-R3)` — MxCommands, AppRoot, EditorScreen,
   OutlineScreen, AgendaScreen.
3. `test: project-replace JVM/instrumented + maestro flow 104 (T-257)` —
   тесты, MxCommandsTest, .maestro/104_project_replace.yaml.

### Память

- `memory_pressure -Q`: free 75% до прогонов, 80% после (финал).
  Демоны/эмулятор НЕ остановлены (тёплый контур).

## История

| Дата | Что |
|---|---|
| 2026-11-24 | Создано (primary): S-044 accepted |
| 2026-11-24 | Круг 1 (executor-pro qwen4-max-preview): реализация + тесты + флоу 104; JVM 2078/0, instrumented 180/0, Maestro 00+104 PASS×2, visual light+dark; статус done. Круги: 1; executor-pro qwen4-max-preview |
| 2026-12-02 | M58 закрыт: «подтверждаю» владельца — AC подтверждён, архив [M58](../history/milestones/M58.md) |
