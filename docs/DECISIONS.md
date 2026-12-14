# DECISIONS — журнал решений

> ред. 2026-12-09: настройка выключения Emacs убрана (ADR-0024, P-008).
> Упоминания ключей `emacs_engine_*`, ADR-0005 и «включите движок» ниже —
> исторические: то, что было сделано тогда (убрано в P-008).


Журнал принятых решений со ссылками на ADR. Новое решение → ADR + строка здесь (правило 4/5 из [docs/15-agent-workflow.md](15-agent-workflow.md)).

| Дата | Решение | ADR | Статус |
|---|---|---|---|
| 2026-10-28 | Kotlin + Jetpack Compose + Coroutines/Flow как стек приложения | [0001](adr/0001-use-kotlin-and-compose.md) | accepted |
| 2026-10-28 | Доступ к файлам через SAF + приватное зеркало; без MANAGE_EXTERNAL_STORAGE | [0002](adr/0002-use-saf-with-private-mirror.md) | accepted |
| 2026-10-28 | Файлы `.org` — единственный источник правды | [0003](adr/0003-org-files-are-source-of-truth.md) | accepted |
| 2026-10-28 | Room — только кэш/индекс, пересоздаваемый | [0004](adr/0004-room-is-cache-only.md) | accepted |
| 2026-10-28 | Emacs — опциональный sidecar, не обязателен для базового UX | 0005 (файл удалён 2026-12-09; решение отменено ADR-0024) | superseded by [0024](adr/0024-emacs-mandatory-and-always-on.md) (2026-12-06) |
| 2026-10-28 | Запрет прогона целых файлов в Emacs на каждое действие | [0006](adr/0006-no-full-file-shuttling-to-emacs.md) | accepted |
| 2026-10-28 | Процесс разработки — SDD | [0007](adr/0007-sdd-workflow.md) | accepted |
| 2026-10-28 | Toolchain: AGP 8.13.2, Gradle 8.14.6, Kotlin 2.3.21, Compose BOM 2026.01.01, compileSdk/targetSdk 36, minSdk 26; Room без KSP до M5 | [0008](adr/0008-toolchain-and-versions.md) | accepted (KSP-часть обновлена 2026-10-29) |
| 2026-10-28 | Чистые JVM-модули (`:core:io`) для логики, тестируемой без Android SDK | [0009](adr/0009-pure-jvm-core-modules.md) | accepted |
| 2026-10-28 | В MVP нет INTERNET-разрешения и сетевых функций | [0010](adr/0010-no-network-in-mvp.md) | accepted |
| 2026-10-29 | Обход SAF-дерева — через framework `DocumentsContract` (один курсор на папку); `androidx.documentfile` не добавляем | [0011](adr/0011-saf-traversal-with-documentscontract.md) | accepted |
| 2026-10-29 | Включены KSP 2.3.12 и room-compiler 2.8.5 для Room-кэша M5; `exportSchema=false`, destructive migration (кэш) | [0008](adr/0008-toolchain-and-versions.md) | accepted |
| 2026-10-29 | Встроенный бинарник Emacs в APK: Termux `emacs` 31.1-3 (aarch64/x86_64) + замыкание `.so` в `jniLibs`, `DT_RUNPATH=$ORIGIN`, lisp в zip-asset, ABI-split, флаг по-прежнему `false` по умолчанию | [0012](adr/0012-bundle-emacs-binary.md) | accepted |
| 2026-11-10 | Диагностика: журнал событий и счётчики производительности — новый чистый модуль `:core:logging`, без новых внешних зависимостей; Logcat + ротируемый файл, экран «Диагностика» | [0013](adr/0013-event-log-and-performance-counters.md) | accepted |
| 2026-11-11 | Производительность как цель продукта №1: бюджеты → требования (NFR-08…NFR-13), измерение каждой горячей операции, gates (JVM-проба + E2E), эталон — устройство | [0014](adr/0014-performance-as-a-product-goal.md) | accepted |
| 2026-11-11 | Ускорение разбора Org-документа: в объёме — быстрый путь (отбраковка по первому символу строки) и прогрев парсера в фоне; кэш разбора и прогрессивный разбор — отложены с критериями пересмотра | [0015](adr/0015-fast-org-parse.md) | accepted |
| 2026-11-11 | Rust-ядро разбора Org: tree-sitter-org (вендор) + сканер с семантикой v1, JNI-мост, bincode-формат; Kotlin-парсер остаётся запасным путём | [0016](adr/0016-rust-parser-core.md) | accepted (поправлен ADR-0017) |
| 2026-11-11 | Rust-ядро — единственный парсер Org (Kotlin-парсер удаляется, отката на него нет); Emacs остаётся в APK как путь для сценариев, которые Rust не моделирует (org-query, org-capture, refile по правилам Emacs, export); правило выбора движка обязательно для каждой новой Org-фичи | [0017](adr/0017-rust-only-parser-emacs-for-the-tail.md) | accepted |
| 2026-11-14 | Emacs остаётся в APK как движок org-запросов (query-режим повестки, `outline/query`); нативный MATCH-матчер отложен с критериями пересмотра; 35 МБ приняты владельцем; flavor-разделение не вводится | [0018](adr/0018-emacs-stays-org-query-engine.md) | accepted |
| 2026-11-14 | Навигация `:app` — типизированный стек `Screen`/`NavState` с единственным диспетчером «Назад» (`BackRouting`); Compose Navigation не добавляется; поведение сохранено 1:1 (E2E 15/15 без правок флоу) | [0019](adr/0019-typed-navigation-stack.md) | accepted |
| 2026-11-14 | Оконный редактор (S-029): для документов >150 КиБ текстовое поле держит только окно строк (autofill-посылка и раскладка пропорциональны окну); буфер — источник истины, правка сохраняет байты вне окна; файлы ≤150 КиБ — прежний путь | [0020](adr/0020-windowed-editor.md) | accepted |
| 2026-11-15 | Встроенный моноширинный шрифт (4 начертания) вместо системного `FontFamily.Monospace` во всех моноширинных поверхностях — системный «monospace» на устройствах владельца не гарантирует равную ширину глифа, org-таблицы разъезжались. Ревизия 2026-11-15: JetBrains Mono → **Roboto Mono** (Apache-2.0) по предпочтению владельца | [0021](adr/0021-bundled-monospace-font.md) | accepted |
| 2026-11-15 | Git-история org-файлов на устройстве: JGit 6.x в новом чистом модуле `:core:git`; репозиторий на root с gitdir `filesDir/git/<rootDir>` отдельно от worktree (зеркало) — orphan-cleanup и пересборка зеркала историю не стирают; отслеживаются только `*.org` (info/exclude); автокоммит при сохранении (дебаунс 30 с + флаш в onStop) и после каждого синка зеркала; восстановление версии — через `SafSavePipeline.save()` с сохранением конфликт-детекции; без сети (ADR-0010) | [0022](adr/0022-jgit-history-layer.md) | accepted |
| 2026-11-22 | Write-path «хвоста» Emacs (S-016 принят владельцем, M51): движок считает — приложение пишет; `capture/render`/`refile/plan` возвращают предложения, запись — существующим save-pipeline/RefileCommit; CAS по revision/hash; export html/txt в новый temp-файл `.exports/` → SAF; latex/pdf исключены | [0023](adr/0023-engine-computes-app-writes.md) | accepted |
| 2026-12-06 | Emacs обязателен и всегда включён: встроенный движок запускается безусловно, выбора «использовать или нет» нет (флаг `emacs_engine_enabled` и его UI убираются реализацией — спека не написана); перфоманс всегда включённого движка — отложенный вопрос (OQ-051); зависимость — только через контракт `EmacsEngine`; Rust-ядро остаётся единственным источником модели | [0024](adr/0024-emacs-mandatory-and-always-on.md) | accepted |
| 2026-12-10 | Multiple cursors: fan-out на модели (`MultiCursorState` + batch `replaceRanges`), `BasicTextField` остаётся view master-курсора (mc-адаптер IME — contained-шаг к этапу 2 P-006); режим MC, четыре дефолтные клавиши пакета, лимит 1000, undo run-once; без новых зависимостей, elisp не копируется | [0025](adr/0025-multiple-cursors-fanout.md) | accepted |
| 2026-12-10 | occur-edit: batch apply на `C-c C-c` (вместо живого переноса Emacs), цель — открытый буфер редактора или mirror-файл через save-pipeline CAS; content guard all-or-nothing; `C-c C-k` abort (наше добавление); newline обрезается, строки не склеиваются | [0026](adr/0026-occur-edit-batch-apply.md) | accepted |
| 2026-12-12 | Editor-only VisibleProjection: `EditorBuffer` — источник истины; public `BasicTextField(TextFieldState, scrollState=…)`, source/visible runs, observer-invariant composition, containing-run edits, reveal+reject и fail-closed selection/chunk guards; B/C и Outline не fallback | [0027](adr/0027-editor-only-visible-projection.md) | accepted (ADR R-REVIEW-IND круг 2, 0/0/0) |
| 2026-12-14 | CI включён как второй независимый гейт (push/PR → тот же `check.sh` + docs-lint, cargo-кэш, concurrency); M/L-задачи — в ветках `task/T-xxx`, merge в main после check.sh и R-REVIEW-IND PASS; commit-msg валидирует Conventional Commits и ссылку на задачу (обход `No-Task:`); minor после ревью-PASS — без нового круга по умолчанию; `scripts/task-close.sh` автоматизирует механическую часть контура | [0028](adr/0028-ci-second-gate-and-task-branches.md) | accepted (команда владельца «примени все рекомендации», T-396) |
| 2026-12-14 | Лицензия проекта — GPL-3.0-or-later (собственный код пералицензирован с Apache-2.0; APK распространяет встроенный Emacs GPLv3+; сторонние компоненты сохраняют свои лицензии; аудит сторонних лицензий — до публичного релиза) | [0029](adr/0029-license-gpl3-or-later.md) | accepted (решение владельца 2026-12-14, T-397) |

## Отменённые/пересмотренные решения

| Дата | Решение | ADR | Статус |
|---|---|---|---|
| 2026-12-06 | Emacs — опциональный sidecar, не обязателен для базового UX | 0005 (файл удалён 2026-12-09; решение отменено ADR-0024) | superseded by [0024](adr/0024-emacs-mandatory-and-always-on.md) |
