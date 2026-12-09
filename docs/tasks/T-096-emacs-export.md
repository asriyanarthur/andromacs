# T-096: Emacs-export — html/txt через temp-файл зеркала → SAF

> ред. 2026-12-09: настройка выключения Emacs убрана (ADR-0024, P-008).
> Упоминания ключей `emacs_engine_*`, ADR-0005 и «включите движок» ниже —
> исторические: то, что было сделано тогда (убрано в P-008).


- **ID:** T-096
- **Статус:** `done`
- **Milestone:** M51
- **Связь со спецификацией:** S-016 (US-23, FR-11; OQ-029 закрыт; этап 7)
- **Обоснование выбора движка:** Emacs-sidecar — export по правилам Org
  (ox-html/ox-ascii) вне модели v1; latex/pdf исключены владельцем.
- **Исполнитель:** executor-pro (M: мост + выдача файла, UI минимальный)
- **Круги:** 1; executor-pro qwen4-max-preview

## Контекст

ADR-0023 §3: `export/run` (метод v1 уже объявлен: `ExportRunParams(path,
format, outputPath)`) — движок экспортирует в НОВЫЙ temp-файл, путь задаёт
приложение (`mirror/.exports/<unique>.html|txt`), исходник только читается.
Мост отвечал `-32601` на export/run (selftest ожидал ошибку — кейс заменён).
Выдача пользователю — SAF `ACTION_CREATE_DOCUMENT` (без новых разрешений,
ADR-0010/0002). Протокол-интерфейс НЕ менялся: `ExportRunParams/Result`,
`EmacsEngine.exportRun`, Noop/Fake/client/Instrumented/PayloadGuard/codec уже
были на месте (проверено; `InstrumentedEmacsEngineTest`/`JsonRpcCodecTest`/
`EmacsEngineTest` уже покрывают exportRun).

## Acceptance criteria (с доказательствами)

- **AC-1** (html/txt по правилам Emacs; исходный `.org` байт-в-байт не изменён):
  ✅ мост `andromacs-bridge--export` — `org-export-as` с backend `html`
  (ox-html) / `ascii` (ox-ascii) в read-only temp-buffer (`insert-file-contents`,
  `org-inhibit-startup t`, `enable-local-variables nil`, `create-lockfiles nil`,
  `org-id-track-globally nil`); запись только результата (UTF-8/LF).
  selftest 159–175: html — документ `<html`, title/заголовок/кириллица (utf-8),
  txt — непустой, кириллица/заголовок; 176/189 «source byte-unchanged»;
  190 «no lockfile». Babel НЕ вычисляется (`org-export-use-babel nil`,
  selftest 167: `:exports results` блок не даёт `EVALMARKER`), `#+INCLUDE`
  не раскрывается (no-op guard, S-016 §3), битая ссылка не валит экспорт
  (`org-export-with-broken-links t`, selftest 169).
- **AC-2** (запись моста ТОЛЬКО в новый файл внутри `.exports/`; отказы):
  ✅ `andromacs-bridge--export-output-file`: путь строго `.exports/<один
  сегмент>` (`--check-path`/`--file-name` + проверка родителя), файл НЕ
  существует, каталог `.exports/` должен существовать (владеет приложение).
  selftest 177–188: существующий outputPath → -32001; вне `.exports/`
  (корень/другой каталог/вложенный подкаталог) → -32001; traversal/absolute
  → -32001; unsafe source → -32001; latex/pdf → -32602; missing source /
  missing outputPath → -32602; 188 «refusals create no files» (в `.exports/`
  только два успешных файла).
- **AC-3** (результат через SAF; temp удалён; `.exports/` зачищен при старте):
  ✅ `MirrorEmacsExportRepository` генерирует уникальный путь
  (`EmacsExportPath.newPath`, UUID) в `.exports/`, после успеха — SAF
  `ACTION_CREATE_DOCUMENT` (mime text/html|text/plain, имя `<file>.html|txt`
  через `EmacsExportPath.displayName`), `copyToDocument` копирует temp →
  документ, temp удаляется; отмена SAF/закрытие txt-предпросмотра удаляют
  temp. JVM: `EmacsExportViewModelTest` (handoff копирует+удаляет, SAF-cancel
  удаляет без копии, txt-close удаляет, copy-failed удаляет),
  `MirrorEmacsExportRepositoryTest` (copyToDocument/read/delete guard).
  Зачистка при старте: `EmacsExportTemps.cleanup` (чистая, :core:io) вызывается
  из `AppContainer.init` на applicationScope; `EmacsExportTempsTest` 3/0
  (удаляет только `.exports/` корней, не следует symlink). Орфан-очистка
  синка НЕ трогает `.exports/` (`MirrorOrphans` исключение, тест).
- **AC-4** (выключенный движок → недоступно с пояснением; ошибка/таймаут →
  сообщение, приложение живо; `error.emacs.*`): ✅ `EmacsExportViewModel.start`
  при `NoopEmacsEngine` → фаза `EngineRequired` (диалог со строкой
  `agenda_query_engine_required`), запрос не уходит; ошибка/таймаут →
  диалог `Error` (UNAVAILABLE/TIMEOUT/ENGINE/NO_FOLDER/COPY_FAILED), приложение
  живо. JVM `EmacsExportViewModelTest` (engineOff/timeout/failure/no-folder/
  copy-failed); instrumented `EmacsExportScreenTest` (engineOff/timeout).
  Журнал: `InstrumentedEmacsEngine.exportRun` обёрнут `logged(EXPORT_RUN)` →
  `perf.emacs.call` + `error.emacs.export/run` (декоратор уже логирует;
  `InstrumentedEmacsEngineTest` покрывает EXPORT_RUN).
- **AC-5** (JVM + затронутые instrumented + selftest зелёные; visual sanity):
  ✅ счётчики ниже; скриншоты light+dark прочитаны; тапы выбора формата и
  выдачи работают.

## Механизм

- **Мост** (`andromacs-bridge.el`, версия 4 → **5**): обработчик `export/run`
  (`--handle-export-run`) — валидация format (html/txt, иначе -32602),
  обязательный outputPath, guard `--export-output-file` (новый файл строго
  внутри `.exports/`, иначе -32001), проверка исходника (`--file-name`,
  `file-regular-p`). Экспорт `--export`: read-only temp-buffer исходника,
  `org-export-as` (org 9.8: `(backend &optional subtreep visible-only
  body-only ext-plist)`, без async-аргумента) с `:input-file`; babel/INCLUDE
  отключены, битые ссылки терпимы; результат непустой, запись
  `with-temp-file` под `coding-system-for-write 'utf-8-unix`. Результат
  `{outputPath}` (эхо app-пути). Единственная запись моста — новый temp-файл;
  исходный `.org` не меняется. Dispatch-ветка добавлена; capture/refile не
  тронуты.
- **Протокол** (`:core:emacs`): интерфейс НЕ менялся. Новый `EmacsExport.kt`:
  `EmacsExportSource` (Proposed/Unavailable/Timeout/Failed; Conflict не нужен —
  исходник не меняется, CAS нет по ADR §3) + чистый `EmacsExportPath`
  (guard `.exports/`, `newPath`, `displayName`, форматы). `EmacsExportTemps`
  (:core:io) — константа каталога + чистая зачистка; `MirrorOrphans` исключает
  `.exports/` из орфан-очистки (temp переживает синк до выдачи).
- **App**: `feature/export/` — `EmacsExportRepository`/`MirrorEmacsExportRepository`
  (уникальный путь, ensureDir `.exports/`, вызов source, маппинг ошибок,
  best-effort удаление temp при отказе/таймауте, read/copy/delete guard),
  `EmacsExportViewModel` (формат → run → SAF/text; engine-off пояснение;
  монотонный `safRequest` против повторного запуска SAF при повороте;
  session-guard против позднего ответа после отмены), `EmacsExportDialogs`
  (формат/индикатор «Emacs отвечает…»/txt-текст/SAF-ожидание/сохранение/
  готово/ошибка/engine-off). `AppContainer` — source/repository + зачистка
  `.exports/` при старте. Новые разрешения НЕ добавлены.
- **UI**: M-x команда `org-export` (FILE, «(Emacs)» в описании; нативного
  экспорта нет — команда обоснованно движковая, S-016 US-23). `MxCommands`
  (+1, 16→17), строка `mx_desc_org_export`, ветка `runMxCommand`/`mxFileCommand`
  в `OutlineScreen`, `onExport`-колбэк. `OutlineRoute` создаёт
  `EmacsExportViewModel` (key по пути), рисует диалоги и регистрирует SAF
  launcher-ы (`CreateDocument("text/html"|"text/plain")`); запуск по
  `safRequest` с `rememberSaveable(relativePath)`-счётчиком (поворот не
  запускает диалог повторно, смена файла сбрасывает). Выключенный движок →
  `EngineRequired` с пояснением (FR-7).

## Проверки (фактические)

- JVM: `:core:emacs:test` **143/0**, `:core:io:test` **247/0**,
  `:app:testDebugUnitTest` **629/0** (JAVA_HOME=openjdk@17, ANDROID_HOME задан).
  Новое: `EmacsExportSourceTest` 6, `EmacsExportPathTest` 7,
  `EmacsExportTempsTest` 3, `MirrorOrphansTest` +1 (export temps),
  `EmacsExportViewModelTest` 10, `MirrorEmacsExportRepositoryTest` 10,
  `MxCommandsTest` 14 (16→17 команд).
- selftest моста: эмулятор (`scripts/emacs-bridge-selftest.sh`, bundled Emacs
  31.1-3 / org 9.8.7) **190/0** + локально (GNU Emacs 31.1, тот же staging)
  **190/0** (158 прежних + 32 export: html/txt успех/непустой/utf-8/babel-off/
  битая ссылка, исходник byte-unchanged, отказы existing/outside/nested/
  traversal/absolute/latex/pdf/missing, «refusals create no files», no-lockfile).
  Кейс «export/run unsupported» заменён на `no/such-method` (-32601); hello
  ассерт «andromacs-bridge 5».
- Instrumented (R-INSTR, затронутые классы): `:app:connectedDebugAndroidTest
  -Pandroid.testInstrumentationRunnerArguments.class=…EmacsExportScreenTest,…OutlineScreenTest`
  → **49/0** (5 новых Emacs-export + 44 нативных outline: engine-off пояснение,
  html→SAF handoff копирует+удаляет temp, txt-предпросмотр→SAF, SAF-cancel
  удаляет temp без копии, timeout→ошибка и приложение живо).
- Visual sanity: assembleDebug + installDebug; движок включён («GNU Emacs 31.1 /
  andromacs-bridge 5»); скриншоты light+dark диалога формата и txt-предпросмотра
  прочитаны (читаемость, контраст, контролы ниже статус-бара, моноширинный
  utf-8 текст экспорта). Тапы: выбор формата (TXT), «Сохранить через SAF» →
  системный create-диалог DocumentsUI (имя `demo.txt`) → «SAVE» → «Файл сохранён.»;
  документ сохранён в `org-e2e/demo.txt` (содержимое — ox-ascii экспорт),
  temp удалён (`.exports/` пуст), исходный `demo.org` байт-в-байт не изменён.
- SAF-диалог DocumentsUI (create-режим) проверен на эмуляторе: поле имени
  `demo.html`/`demo.txt` + кнопка `SAVE` (`android:id/button1`) — подтверждает
  шаги флоу 88.
- НЕ запускались: полный Maestro/connected-сьют, check-90 (по контракту).

## Трассировка Maestro-флоу (R-TRACE), `.maestro/88_emacs_export.yaml`

| Шаг | Действие | Состояние после |
|---|---|---|
| 0 | launchApp, wait «Agenda: .*» | повестка, папка выбрана (00 в сьюте), demo.org исходный (reseed) |
| 1 | ☰→Настройки; emacs-enabled; swipe; emacs-save; wait «доступен»; back | движок AVAILABLE (bridge 5), повестка |
| 2 | ☰→scroll→demo.org; wait «Заголовок один» | outline demo.org (исходный) |
| 3 | M-x→mx-item-org-export; wait «Экспорт (Emacs)»; export-format-txt | диалог формата → txt-экспорт (ox-ascii) → предпросмотр текста |
| 3b | assert «Заголовок один»; export-text-close | текст виден; «Закрыть» → temp удалён, outline demo.org (записи в .org не было) |
| 4 | M-x→mx-item-org-export; export-format-html | html-экспорт (ox-html) → приложение открывает SAF create-диалог (DocumentsUI, имя demo.html) |
| 4b | wait «SAVE»; tap SAVE | temp скопирован в созданный документ, temp удалён → «Файл сохранён.» |
| 4c | export-done-ok; wait «Заголовок один» | outline demo.org, исходник не изменён (экспорт — read-only) |

## Отклонения от контракта (обоснованы)

- **`org-export-as` без async-аргумента**: org 9.8.7 сигнатура
  `(backend &optional subtreep visible-only body-only ext-plist)` — async
  удалён; вызов с 6 аргументами давал «Wrong number of arguments» (поймано
  локальным selftest, исправлено). Экспорт синхронный.
- **Фикстура export-source.org с тегом `:demo:` (не `:export:`)**: org 9.8
  `org-export-select-tags` по умолчанию `("export")` — тег `export:` селектирует
  только помеченные поддеревья (реальная семантика Org). Чтобы экспорт покрыл
  весь файл, фикстура использует нейтральный тег; мост семантику Org не меняет.
  Тег `:demo:` не матчит agenda-запрос `+work` golden-тестов.
- **Babel/INCLUDE отключены при экспорте** (`org-export-use-babel nil`,
  no-op `org-export-expand-include-keyword`): S-016 §3 — babel/INCLUDE вне
  целей; экспорт не исполняет код и не читает произвольные файлы. Битые ссылки
  терпимы (`org-export-with-broken-links t`) — экспорт не падает на них.
- **Repository возвращает сгенерированный путь, не эхо движка**: ADR-0023 §3 —
  путь владеет приложение; мост эхо-возвращает его, но repository держит свой
  (защита от пути, который мог бы «выбрать» движок).
- **`MirrorOrphans` исключает `.exports/`** (:core:io, аддитивно): export-temp
  намеренно вне манифеста и должен переживать орфан-очистку синка до выдачи
  (прецедент `ConflictBackups`). Тест добавлен.
- **txt-предпросмотр с «Сохранить через SAF»**: контракт допускает («для txt
  допустим диалог с текстом»); html идёт сразу в SAF. Реализовано оба пути.
- **Монотонный `safRequest` + `rememberSaveable(relativePath)`-счётчик**:
  защита от повторного запуска SAF-диалога при повороте и от устаревшего
  счётчика при смене файла (hoisting-дисциплина, прецедент T-214).

## Затронутые файлы

- `app/src/main/assets/emacs/andromacs-bridge.el` (+export/run, guard
  `.exports/`, v5), `emacs/tests/andromacs-bridge-self-test.el` (+32 export-кейса,
  замена unsupported-кейса, hello v5), `emacs/tests/fixtures/export-source.org`
  (новая, bridge-only), `scripts/emacs-bridge-selftest.sh` (staging фикстуры);
- `core/emacs/.../EmacsExport.kt` (новый: Source + Path);
  `core/io/.../mirror/EmacsExportTemps.kt` (новый), `MirrorOrphans.kt`
  (+исключение `.exports/`);
- `app/.../feature/export/` (`EmacsExportRepository.kt`,
  `EmacsExportViewModel.kt`, `EmacsExportDialogs.kt` — новые),
  `feature/mx/MxCommands.kt` (+org-export), `feature/outline/OutlineScreen.kt`
  (onExport + SAF-host), `ui/AppRoot.kt`, `app/AppContainer.kt` (source/repo +
  зачистка), `strings.xml`;
- тесты: `EmacsExportSourceTest`, `EmacsExportPathTest`, `EmacsExportTempsTest`,
  `MirrorOrphansTest` (+1), `EmacsExportViewModelTest`,
  `MirrorEmacsExportRepositoryTest`, `MxCommandsTest` (правки),
  `EmacsExportScreenTest` (androidTest, новый); `.maestro/88_emacs_export.yaml`.

## Зависимости

- От: T-094/T-095 (мост версии 3/4, паттерны); на: T-097.

## Оценка сложности

M.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-22 | Создано (primary) по ADR-0023; OQ-029 закрыт (html/txt) |
| 2026-11-22 | Реализовано (executor-pro qwen4-max-preview, Круги: 1): мост export/run v5 (ox-html/ox-ascii, guard нового файла в `.exports/`, babel/INCLUDE off, utf-8), EmacsExportSource/Path + EmacsExportTemps (:core:io) + MirrorOrphans-исключение, repository/ViewModel/диалоги + SAF-выдача (CreateDocument) + зачистка при старте, M-x org-export (16→17); JVM 143/247/629 = 0 fail, selftest 190/0 (эмулятор + локально), instrumented 49/0, visual light+dark + тапы формата/SAF-выдачи (документ сохранён, temp удалён, исходник цел); флоу 88 + трассировка. Протокол-интерфейс и capture/refile не тронуты; разрешения не добавлены |
