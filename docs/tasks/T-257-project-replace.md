# T-257: project-replace по всем файлам зеркала (literal + regexp) через M-x (M58)

- **ID:** T-257
- **Статус:** `todo`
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

## История

| Дата | Что |
|---|---|
| 2026-11-24 | Создано (primary): S-044 accepted |
