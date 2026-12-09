# T-095: Emacs-refile — `refile/plan` + двухфайловый commit через RefileCommit

> ред. 2026-12-09: настройка выключения Emacs убрана (ADR-0024, P-008).
> Упоминания ключей `emacs_engine_*`, ADR-0005 и «включите движок» ниже —
> исторические: то, что было сделано тогда (убрано в P-008).


- **ID:** T-095
- **Статус:** `done`
- **Milestone:** M51
- **Связь со спецификацией:** S-016 (US-22, FR-3…FR-6; AC-6; TC-5; этап 6)
- **Обоснование выбора движка:** Emacs-sidecar — перенос поддерева по правилам
  Org вне модели v1 (ADR-0017 §4); запись — только приложением (ADR-0023 §1).
- **Исполнитель:** executor-pro (L: мост + протокол + UI + двухфайловый commit)
- **Круги:** 1; executor-pro qwen4-max-preview

## Контекст

ADR-0023: движок возвращает план `{source:{rangeStart,rangeEnd},
target:{line,text}}`; приложение вычисляет новые байты обоих файлов (чистая
функция) и применяет существующим `SafSavePipeline.refile` → `RefileCommit`
(preflight обоих, rollback исходника при провале target). Нативный refile
(`RefileEngine`) не меняется. CAS — по ревизиям ОБОИХ файлов (механизм T-094).
Поддерево >16 КиБ (payload guard) → честная ошибка, нативный путь доступен
(OQ-046).

## Acceptance criteria (с доказательствами)

- **AC-1** (план соответствует реальному `org-refile`; движок не пишет в `.org`):
  ✅ матрица фактов ниже (GNU Emacs 31.1 / org 9.8.7, локальный batch + bundled
  на эмуляторе); selftest **8 кросс-чеков** «план → применение в памяти ==
  результат РЕАЛЬНОГО org-refile» (source И target байт-в-байт): L2-поддерево→L1,
  L1→L1 (demote), →L2, →L3, →корень файла, последнее поддерево→L1, источник без
  финального newline, →пустой файл. Мост только читает (`insert-file-contents`,
  симуляция cut/paste в temp-buffer'ах обоих файлов); `create-lockfiles` nil.
  Selftest 154–158 «byte-unchanged» + «no lockfile».
- **AC-2** (CAS любого из двух файлов → отказ, оба файла прежние): ✅ selftest
  143–145 (`-32604` wrong source revision / wrong target hash / untracked target);
  `EmacsRefileSourceTest` (Conflict); `EmacsRefileViewModelTest` «TC-5 write CAS
  refusal leaves both files untouched» (повторный CAS обоих под mirrorMutex,
  `EmacsCaptureCas.isStale`); instrumented `EmacsRefileScreenTest`.
- **AC-3** (запись атомарна по RefileCommit, rollback исходника): ✅
  `SafSavePipeline.refileEmacs` → общий `refileLocked` → `RefileCommit` (штатный
  preflight/rollback, сигнатуры не менялись); `EmacsRefileViewModelTest` «write
  partial failure reports the source rollback» (Partial rolledBack=true, исходник
  восстановлен); visual sanity: «Записать» перенёс `* Заголовок один` из demo.org
  в second.org ребёнком (`** Заголовок один`), demo.org — исходник удалён, оба
  файла (зеркало + SAF) обновлены.
- **AC-4** (предпросмотр двух файлов; «Отмена» ничего не пишет; выключенный
  движок → пункт недоступен с пояснением): ✅ `RefileScreen` Emacs-режим показывает
  «Из source уйдёт (строки …)» + «В target придёт (строка …)» с уровнями;
  instrumented `previewThenCancel_bothFilesAreByteUnchanged`; visual sanity:
  «Отмена» → выбор цели, demo.org не тронут; чип `enabled=emacsModeAvailable`,
  при false — строка `agenda_query_engine_required` + `RefileScreenTest`
  «emacsChip_isDisabledWithExplanationWhenEngineOff»; gate `engine !is NoopEmacsEngine`.
- **AC-5** (поддерево >16 КиБ → понятная ошибка без записи, OQ-046): ✅ мост
  `andromacs-bridge-max-plan-bytes 16384` → `-32602` reason `too-large` + подсказка
  «используйте нативный перенос»; selftest 152–153; `EmacsRefileSourceTest`
  (TooLarge); `EmacsRefileViewModelTest` (TOO_LARGE); codec-бэкстоп (16 КиБ).
- **AC-6** (JVM + затронутые instrumented + selftest зелёные; visual sanity): ✅
  счётчики ниже; скриншоты предпросмотра light+dark прочитаны (читаемость,
  контролы ниже статус-бара); тапы plan/cancel/write работают.
- **AC-7** (source == target → честная ошибка с подсказкой про нативный перенос,
  файлы не тронуты): ✅ мост `-32602` reason `same-file` + «use the native refile»;
  `EmacsRefileSource` отказывает локально до запроса (SameFile); selftest 146–147;
  `EmacsRefileViewModelTest` «plan same file surfaces SAME_FILE without a request»;
  `SafSavePipeline.refileEmacs` same-file guard (Rejected, без записи).

## Матрица фактов: РЕАЛЬНЫЙ org-refile (GNU Emacs 31.1 / org 9.8.7)

Локальный batch: 18 прогонов реального `org-refile` (scripted RFLOC) + 18
симуляций моста, применение плана в памяти сверено с результатом org — **18/18
совпадений по source И target**. В selftest — 8 кросс-чеков на фикстурах.
Файлы на диске не менялись ни в одном прогоне (org-refile не сохраняет буферы;
`create-lockfiles` nil, `bookmark-set` no-op).

| Случай | Что делает org | План моста |
|---|---|---|
| Вырез поддерева | `org-copy-subtree`: заголовок + всё поддерево **включая trailing blank lines**, до следующего заголовка (`org-end-of-subtree t t`) | `source.rangeStart/rangeEnd` — 0-based полуинтервал строк; последнее поддерево файла → до EOF (вкл. незавершённую последнюю строку) |
| Цель-заголовок ур. N | вставка ребёнком: уровень N+1 (`org-get-valid-level`), сдвиг ВСЕГО дерева (`org-paste-subtree` → org-demote/promote), дети остаются вложенными | `target.text` — текст со сдвинутыми уровнями |
| Позиция вставки | следующий sibling-заголовок (`org-get-next-sibling`), иначе конец поддерева цели (`org-end-of-subtree`), иначе EOF; перед вставкой `(unless (bolp) (newline))` | `target.line` — 0-based строка вставки (== lineCount → append) |
| Цель-корень файла (targetLine -1) | уровень 1, вставка в EOF (`point-max`) | level 1, line = lineCount |
| Planning/drawer цели | остаются сразу после заголовка цели (вставка в конец поддерева) | байт-симуляция: planning+drawer на месте (selftest) |
| Пустые строки | trailing blank lines поддерева переносятся в target; org НЕ нормализует их (в отличие от capture); существующие blank перед sibling остаются перед вставкой | `target.text` сохраняет trailing blanks; чистая вставка не удаляет строки |
| Теги переносимого заголовка | `org-align-tags` (org-auto-align-tags t) выравнивает теги первого заголовка вставки по `org-tags-column` | симуляция вызывает `org-align-tags`; текст включает выравнивание (selftest-кейс с тегами) |
| Цель/источник без финального `\n` | терминатор добавляется при вставке (`unless bolp newline`); вырез включает незавершённую строку | line = lineCount, чистая функция добавляет терминатор (byte-exact вне переноса) |
| sourceLine не-заголовок | org переносит ВЫШЕСТОЯЩЕЕ поддерево (`org-back-to-heading`) | v1 строже: `-32602` «source line is not a headline» (контракт) |
| source == target | org поддерживает | v1: `-32602` reason `same-file` + подсказка про нативный перенос (AC-7) |

## Механизм

- **Мост** (`andromacs-bridge.el`, версия 3 → **4**): `refile/plan` — валидация
  параметров, отказ same-file (`-32602` data.reason `same-file`), проверка обоих
  путей (`--check-path`/`--file-name`), CAS обоих (`--check-cas` по `state.tsv`,
  `-32604`), симуляция cut/paste в read-only temp-buffer'ах ОБОИХ файлов
  (`org-mode`, `org-inhibit-startup t`, `enable-local-variables nil`,
  `org-id-track-globally nil`, `org-reverse-note-order nil`, `org-log-refile nil`,
  `org-auto-align-tags t`): вырез = `org-end-of-subtree t t`; вставка =
  `org-get-next-sibling`/`org-end-of-subtree`/EOF + `org-get-valid-level` +
  `org-paste-subtree` + `org-align-tags`; возврат региона удаления и
  текста+строки вставки (извлечение по size-delta, point после paste = beg).
  Guard: текст плана >16 КиБ → `-32602` data.reason `too-large`. Записи в `.org` НЕТ.
  `--error` получил опциональный `data` (аддитивно; кодек `RpcError.data` уже есть).
- **Протокол** (`:core:emacs`): `RefilePlanParams/Result`, `EmacsMethods.REFILE_PLAN
  ="refile/plan"`, `refilePlan` заменил `refileRun` (вызывающего кода не было);
  Noop/Fake/client (без retry)/Instrumented/`EmacsResultCodec` (nested
  source/target + 16 КиБ бэкстоп). `PROTOCOL_VERSION="1"`. `EmacsRefileSource`
  (Proposed/Conflict/Timeout/Unavailable/Failed/TooLarge/SameFile; маппинг
  data.reason). capture/export не тронуты.
- **Чистая функция** (`:core:editor/RefilePlanFormat.kt`): план →
  `(newSourceBytes,newTargetBytes)` через `EditorBuffer` — byte-exact вне переноса
  (BOM/CRLF/mixed endings, финальный newline), удаление региона = побайтовое
  исключение строк, вставка текста с сохранением trailing blanks + терминатор
  незавершённой последней строки при append; guard диапазонов (IllegalArgumentException).
- **Запись** (`SafSavePipeline`, аддитивно): `refileEmacs` под `mirrorMutex` —
  повторный CAS обоих (`EmacsCaptureCas.isStale`: manifest + external bytes),
  `RefilePlanFormat.apply`, общий `refileLocked` → `RefileCommit` (preflight обоих,
  rollback). Публичная `refile` сигнатура/семантика не менялись (тело вынесено в
  private `refileLocked`). `fileState`/`readMirrorFile` для предпросмотра.
- **UI**: Emacs-режим — чип «Нативный»/«Emacs» в СУЩЕСТВУЮЩЕМ `RefileScreen`
  (target-picker T-209 переиспользован; M-x `org-refile` уже маршрутизирует в
  `RefileRoute`). `RefileViewModel.planEmacs` (CAS-baseline обоих из `fileState`)
  → предпросмотр двух файлов → `writeEmacs`/`cancelPreview`/`rePlan`. Выключенный
  движок → чип disabled + пояснение. Нативный путь не тронут.

## Проверки (фактические)

- JVM: `:core:emacs:test` **130/0**, `:core:io:test` **243/0**,
  `:core:editor:test` **299/0**, `:app:testDebugUnitTest` **608/0**
  (JAVA_HOME=openjdk@17, ANDROID_HOME задан).
- selftest моста: эмулятор (`scripts/emacs-bridge-selftest.sh`, bundled Emacs
  31.1 / org 9.8.7) **158/0** + локально (GNU Emacs 31.1, тот же staging) **158/0**
  (110 capture + 48 refile: структура плана, planning/drawer/sibling, 8 кросс-чеков
  × source/target против реального org-refile, CAS обоих, same-file, not-headline,
  unsafe path, missing file, too-large, byte-unchanged/no-lockfile).
- Instrumented (R-INSTR, затронутые классы): `:app:connectedDebugAndroidTest
  -Pandroid.testInstrumentationRunnerArguments.class=…EmacsRefileScreenTest,…RefileScreenTest`
  → **7/0** (2 новых Emacs + 5 нативных incl. chip-disabled).
- Visual sanity: assembleDebug + установка; движок включён («GNU Emacs 31.1 /
  andromacs-bridge 4»); скриншоты предпросмотра light+dark прочитаны; тапы
  plan→preview, cancel→выбор цели (без записи, demo.org цел), write→demo.org
  потерял `* Заголовок один`, second.org получил `** Заголовок один` (зеркало+SAF).
- НЕ запускались: полный Maestro/connected-сьют, check-90 (по контракту).

## Трассировка Maestro-флоу (R-TRACE), `.maestro/87_emacs_refile.yaml`

| Шаг | Действие | Состояние после |
|---|---|---|
| 0 | launchApp, wait «Agenda: .*» | повестка, папка выбрана (00 в сьюте), фикстуры исходные (reseed) |
| 1 | ☰→Настройки; emacs-enabled; swipe; emacs-save; wait «доступен»; back | движок AVAILABLE (bridge 4), повестка |
| 2 | ☰→scroll→demo.org | outline demo.org, «Заголовок один» виден |
| 3 | M-x→refile→org-refile; wait «тапните строку»; tap «Заголовок один» | экран переноса, источник demo.org/строка 2, нативный режим |
| 4 | refile-mode-emacs; refile-file-second.org; refile-target-2; refile-plan | Emacs-режим; предпросмотр двух файлов: «Из demo.org уйдёт (строки 2–5)» = `* Заголовок один…`, «В second.org придёт (строка 5)» = `** Заголовок один…` (уровень цель+1) |
| 5 | refile-emacs-cancel | выбор цели, preview исчез, **записи не было** |
| 6 | refile-plan снова → refile-emacs-write | RefileCommit применил план; экран закрыт → outline demo.org; «Заголовок один» исчез из demo.org |
| 7 | ☰→scroll→second.org | «** Заголовок один» виден в second.org (запись дошла через зеркало/SAF) |

## Отклонения от контракта (обоснованы)

- **`sourceHash`/`targetHash` в params `refile/plan`** (таблица ADR-0023 перечисляет
  только revisions): добавлены аддитивно ради FR-6 («revision/hash целевых файлов»)
  и переиспользования `--check-cas` (сверяет revision+hash); app-side CAS
  (`EmacsCaptureCas.isStale`) требует expectedHash. Поля аддитивны (protocol v1).
- **Версия моста 3 → 4**: честная диагностика нового write-метода; обновлён один
  ассерт selftest hello («andromacs-bridge 4»); флоу 86 ждёт «доступен» (номер
  версии не ассертит) — не затронут.
- **Чистая функция в `:core:editor`** (`RefilePlanFormat`), не `core/io/save`:
  промпт допускает оба модуля; `EditorBuffer` живёт в `:core:editor`.
- **UI — чип в существующем `RefileScreen`/`RefileViewModel`** (не отдельный экран
  и не новая M-x команда): промпт требует «режим/чип в существующем flow выбора
  цели»; target-picker T-209 переиспользован. `MxCommands`/`OutlineScreen` не
  менялись (`org-refile` уже маршрутизирует в `RefileRoute`).
- **`error.data.reason` (`same-file`/`too-large`)** в `-32602` моста: аддитивно
  (`RpcError.data` уже в кодек протокола); нужно для различения TooLarge/SameFile
  в `EmacsRefileSource`.
- **`SafSavePipeline.refile` тело вынесено в private `refileLocked`**: публичная
  сигнатура/семантика не менялись; нужно, чтобы `refileEmacs` делил commit под
  одной блокировкой mirrorMutex (CAS обоих + apply + commit атомарно по mutex).

## Затронутые файлы

- `app/src/main/assets/emacs/andromacs-bridge.el` (+refile/plan, --error data, v4),
  `emacs/tests/andromacs-bridge-self-test.el` (+48 refile-кейсов, хелперы
  `ast--refile-*`/`ast--refile-trial`/`ast--refile-cross-check`),
  `emacs/tests/fixtures/refile-{source,target,last,empty}.org` (новые),
  `scripts/emacs-bridge-selftest.sh` (staging фикстур);
- `core/emacs/.../EmacsEngine.kt`, `EmacsProtocol.kt`, `EmacsResultCodec.kt`,
  `EmacsEngineClient.kt`, `NoopEmacsEngine.kt`, `FakeEmacsEngine.kt` + новый
  `EmacsRefile.kt`; `core/editor/.../RefilePlanFormat.kt` (новый);
- `app/.../core/emacs/InstrumentedEmacsEngine.kt`, `core/mirror/SafSavePipeline.kt`
  (+refileEmacs/fileState/readMirrorFile/refileLocked), `app/AppContainer.kt`,
  `ui/AppRoot.kt`; `feature/refile/` (`RefileScreen.kt`, `RefileViewModel.kt`,
  новый `EmacsRefileRepository.kt`), `strings.xml`;
- тесты: `EmacsRefileSourceTest`, `RefilePlanFormatTest`, `EmacsRefileViewModelTest`,
  `EmacsRefileScreenTest` (androidTest), правки `EmacsEngineTest`/`JsonRpcCodecTest`/
  `ProtocolGuardTest`/`InstrumentedEmacsEngineTest`/`RefileScreenTest`;
  `.maestro/87_emacs_refile.yaml`.

## Зависимости

- От: T-094 (CAS-механизм моста, протокол-паттерн); на: T-097.

## Оценка сложности

L.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-22 | Создано (primary) по ADR-0023 |
| 2026-11-22 | Реализовано (executor-pro qwen4-max-preview, Круги: 1): мост refile/plan v4 + CAS обоих + симуляция org-refile (матрица фактов 18/18 на Emacs 31.1), протокол refilePlan (refileRun удалён), EmacsRefileSource, RefilePlanFormat (byte-exact), SafSavePipeline.refileEmacs (повторный CAS обоих + RefileCommit/rollback), Emacs-чип в RefileScreen + предпросмотр двух файлов; JVM 130/243/299/608 = 0 fail, instrumented 7/0, selftest 158/0 (эмулятор + локально, 8 кросс-чеков против реального org-refile), visual light+dark + тапы plan/cancel/write; флоу 87 + трассировка |
