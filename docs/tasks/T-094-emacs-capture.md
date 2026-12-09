# T-094: Emacs-capture — `capture/render` + предпросмотр + запись через save-pipeline

> ред. 2026-12-09: настройка выключения Emacs убрана (ADR-0024, P-008).
> Упоминания ключей `emacs_engine_*`, ADR-0005 и «включите движок» ниже —
> исторические: то, что было сделано тогда (убрано в P-008).


- **ID:** T-094
- **Статус:** `done`
- **Milestone:** M51
- **Связь со спецификацией:** S-016 (US-21, FR-3…FR-6, FR-11; AC-6; TC-5, TC-6; этап 5)
- **Обоснование выбора движка:** Emacs-sidecar — семантика org-capture шаблонов
  вне модели v1 (ADR-0017 §4); запись — только приложением (ADR-0023 §1).
- **Исполнитель:** executor-pro (L: мост + протокол + UI + pipeline)
- **Круги:** 3; executor-pro qwen4-max-preview

## Контекст

ADR-0023: движок возвращает предложение `{insert, line}`, приложение пишет
через существующий `SafSavePipeline` (`captureTemplate(targetPath, rendered, ts)`
уже есть; для OLP-вставки может понадобиться точечное расширение — вставка по
строке, тем же pipeline под `mirrorMutex`). Нативный capture (inbox.org, T-054)
не меняется. Мост: `andromacs-bridge.el`, версия 2 → 3; CAS по `state.tsv`.

## Описание работы

1. **Мост** (`app/src/main/assets/emacs/andromacs-bridge.el`): обработчик
   `capture/render` — проверка пути, CAS (`revision`/`hash` vs `state.tsv`,
   несовпадение → `-32604`), заполнение шаблона `org-capture-fill-template`
   (`%t`/`%u`/`%U`/`%a`/`%A`; v1 без datetree/`%^{}`/sexp — OQ-045), позиция
   вставки: конец файла или OLP-заголовок (поиск по точному пути заголовков).
   Результат `{insert, line}`. Записи в `.org` НЕТ.
2. **Протокол** (`:core:emacs`): `CaptureRenderParams/Result`, метод
   `captureRender` в `EmacsEngine` (заменяет `captureRun` — удалить, вызовов нет),
   Noop/Fake/client (без retry), PayloadGuard. `EmacsCaptureSource` — получение
   предложения + маппинг ошибок (конфликт CAS → отдельный тип).
3. **UI**: точка входа — СУЩЕСТВУЮЩИЙ capture-экран (M-x `org-capture` уже есть,
   `MxCommands.ORG_CAPTURE`; нативный путь не ломать). По US-21 добавить режим
   «Emacs-шаблон»: шаблон (текст), title, целевой файл (текущий/из панели/inbox),
   опциональный OLP-заголовок → предпросмотр фрагмента и позиции →
   «Записать»/«Отмена». Режим доступен только при включённом движке; выключен →
   недоступен с пояснением (FR-7, строка `agenda_query_engine_required`).
   Запись — через `SafSavePipeline` (конфликт-диалог штатный). Отмена ничего не
   пишет. Новую M-x команду НЕ плодить (если решишь иначе — обоснуй в отчёте).
4. **Тесты**: JVM — source с FakeEmacsEngine (success/CAS-conflict/timeout/
   unavailable), чистая функция вставки по строке (byte-exact вне вставки),
   TC-5 (CAS-отказ → файл не тронут); instrumented — TC-6 (preview→cancel→файл
   не изменён) + затронутые классы прогнать ДО отчёта (R-INSTR); selftest моста —
   кейсы render (шаблон, OLP, CAS-отказ, unsafe path); Maestro — новый флоу
   `86_emacs_capture.yaml` + письменная трассировка (R-TRACE), сьют НЕ гонять.

## Acceptance criteria (с доказательствами)

- **AC-1** (`capture/render` возвращает предложение; движок не пишет в `.org`):
  ✅ selftest на реальном bundled Emacs: кейсы 46–51 (insert/line, `%t`/`%u`,
  заголовок), 60–78 (паритет уровней org-capture, круг 3), 82–95 (кросс-чеки
  insert/line против РЕАЛЬНОГО org-capture), 59/78/96–97 «fixture
  byte-unchanged», 80 «file byte-unchanged», 81/98 «no lockfile». Мост только
  читает (`insert-file-contents`, `org-map-entries`, симуляция размещения в
  temp-buffer); `create-lockfiles` bound nil.
- **AC-2** (CAS-несовпадение → отказ без записи; предпросмотр «устарел»,
  перезапрос): ✅ selftest 99–102 (`-32604` wrong revision/hash/untracked, файл не
  тронут); `EmacsCaptureSourceTest` (Conflict); `EmacsCaptureViewModelTest`
  (render-conflict и write-conflict → stale); UI: блок «устарел» + «Обновить»
  (`reRender`) в форме и в предпросмотре.
- **AC-3** (предпросмотр→«Записать» через save-pipeline: ревизия растёт,
  recovery-копия, конфликт; «Отмена» — байт-в-байт): ✅ instrumented
  `EmacsCaptureScreenTest.previewThenWrite_appliesTheProposal` и
  `tc6_previewThenCancel_fileIsByteUnchanged`; `SafSavePipeline.captureEmacs`
  (preflight/recovery/upsert штатного `SavePipeline`); `EmacsCaptureCasTest`;
  visual sanity: «Записать» дописал `* EmacsNote` в demo.org (SAF).
- **AC-4** (выключенный движок → пункт недоступен с пояснением; базовый UX жив):
  ✅ `CaptureScreen` chip `enabled=emacsModeAvailable`, при false — строка
  `agenda_query_engine_required`; gate `engine !is NoopEmacsEngine`;
  `CaptureScreenTest` (нативный) зелёный.
- **AC-5** (JVM + затронутые instrumented + selftest зелёные; visual light+dark):
  ✅ счётчики ниже; скриншоты формы и предпросмотра light+dark прочитаны
  (читаемость, контролы ниже статус-бара); тапы render/cancel/write работают.
- **AC-6** (`error.emacs.*`/`perf.emacs.call` логируют операцию): ✅
  `InstrumentedEmacsEngine.captureRender` обёрнут `logged(CAPTURE_RENDER)`;
  `InstrumentedEmacsEngineTest` (12) включает `CAPTURE_RENDER` в every-method.

## Проверки (фактические)

- JVM: `:core:emacs:test` **119/0**, `:core:editor:test` **288/0**,
  `:core:io:test` **243/0**, `:app:testDebugUnitTest` **596/0**
  (JAVA_HOME=openjdk@17, ANDROID_HOME задан).
- Instrumented (R-INSTR, затронутые классы): `:app:connectedDebugAndroidTest
  -Pandroid.testInstrumentationRunnerArguments.class=…CaptureScreenTest,…EmacsCaptureScreenTest`
  → **6/0** (4 нативных + TC-6 + write).
- selftest моста на эмуляторе: `scripts/emacs-bridge-selftest.sh` → **110/0**
  (74 круга 2 + 36 круга 3: 19 level/plain-кейсов, 14 кросс-чеков против
  реального org-capture, 3 byte/lockfile). Локально (GNU Emacs 31.1, org 9.8.7,
  тот же staging): **110/0**.
- Visual sanity: assembleDebug + установка; движок включён («GNU Emacs 31.1 /
  andromacs-bridge 3»); скриншоты light+dark формы/предпросмотра; тапы
  render→preview, cancel→форма (без записи), write→demo.org дополнен.
- НЕ запускались: полный Maestro/connected-сьют, check-90 (по контракту).

## Круг 2: фикс замечания ревью — OLP-позиция (2026-11-22)

**Замечание ревью (единственное, остальное принято):** `--capture-line`
возвращал `(1+ line)` — вставку сразу после строки OLP-заголовка. Если у цели
есть planning-строка (SCHEDULED/DEADLINE/CLOSED) и/или `:PROPERTIES:`-drawer
(по семантике Org они обязаны идти первыми строками после заголовка), новый
заголовок вклинивался между заголовком цели и её drawer/planning → drawer
переставал принадлежать цели (молчаливая порча семантики файла пользователя).

**Наблюдение: фактическая семантика org-capture file+olp (GNU Emacs 31.1,
локальный batch, без интерактива).** Шаблон `entry (file+olp FILE "Target")`,
цель с SCHEDULED+DEADLINE, `:PROPERTIES:` (ID/Effort), телом и ребёнком
`** Child`; прогон полного `org-capture nil "t"` + разбор
`org-capture-set-target-location`/`org-capture-place-entry`:

- org ставит запись **в конец поддерева цели** (последним ребёнком), а не
  после строки заголовка: `org-capture-set-target-location` оставляет `:pos`
  на заголовке цели (`:target-entry-p t`, `:exact-position nil`),
  `org-capture-place-entry` без `:prepend` делает `org-end-of-subtree` и
  вставляет туда («Clipboard pasted as level 2 subtree»).
- `org-end-of-subtree` (docstring и факты): «When end of the subtree has blank
  lines, move point before these blank lines» — точка вставки = конец
  последней НЕпустой строки поддерева. Проверено на 5 формах цели:
  planning+drawer+тело+ребёнок; без детей; последняя в файле (EOF, в т.ч.
  без финального newline); глубокий OLP (level 2 внутри level 1); голый
  заголовок без тела (вставка сразу после строки заголовка).
- Planning/drawer цели остаются сразу после её заголовка; файл на диске не
  меняется (org пишет только при finalize).
- Нюанс вне фикса: org адаптирует уровень вставляемого заголовка к
  (1+ уровень цели) и нормализует пустые строки (`:empty-lines`); proposal
  круга 1 вставляет фрагмент как есть (уровень из шаблона/заголовка) —
  позиция исправлена, формат фрагмента не менялся (принятая часть круга 1).
  → Закрыто кругом 3 (паритет уровней, см. ниже).

**Фикс:** `andromacs-bridge--capture-line` — вместо `(1+ line)` читает файл в
temp-buffer (`org-mode`, `org-inhibit-startup`, `enable-local-variables nil`),
идёт на найденный `--find-olp` заголовок и возвращает
`(min (line-number-at-pos) (count-lines …))` после `org-end-of-subtree`
(0-based строка = номер 1-based последней содержательной строки поддерева;
на EOF совпадает с числом строк файла). `--find-olp`, CAS, pipeline,
`CaptureFormat.insertAtLine`, протокол — без изменений.

**Selftest:** новая фикстура `emacs/tests/fixtures/capture-olp.org` (цель с
planning + `:PROPERTIES:` + телом + ребёнком + sibling) — вне
`test-fixtures/org`, чтобы не задеть Rust golden-тесты, обходящие весь каталог;
скрипт selftest кладёт её в зеркало (elisp по-прежнему только читает `.org`).
Кейсы: позиция = конец поддерева (байтовая симуляция `insertAtLine` в памяти:
planning+drawer сразу после заголовка цели, фрагмент после тела ребёнка,
sibling следует за фрагментом), файл после render байт-в-байт не изменён;
обновлённый OLP-кейс simple.org (конец поддерева «First Subsection», а не
строка после заголовка) + кейсы «цель без детей» и «последнее поддерево → EOF».

**Проверки круга 2:** selftest эмулятор **74/0** + локально (Emacs 31.1)
**74/0**; кросс-проверка `--capture-line` против фактического
`org-end-of-subtree` на 10 формах цели (planning+drawer+ребёнок, без детей,
EOF ± финальный newline, глубокий OLP, голый заголовок, drawer без тела) —
**10/10 совпадений**; JVM `:core:emacs:test` **119/0**, `:core:editor:test`
**288/0**, `:app:testDebugUnitTest` **596/0**. Instrumented-классы не менялись
(`EmacsCaptureScreenTest` на `FakeEmacsEngine`) — R-INSTR прогон не требуется;
UI не менялся — visual sanity не требуется. Флоу `86_emacs_capture.yaml` не
правился: цель demo.org без OLP, позиция (конец файла) не изменилась;
UI-строк, обещающих «сразу после заголовка», нет (`capture_emacs_position` —
«вставка на строке N», нейтральна).

## Круг 3: фикс замечания ревью — паритет УРОВНЕЙ org-capture (2026-11-22)

**Замечание ревью:** реальный org-capture при вставке адаптирует уровень
заголовков записи (`org-capture-place-entry` → `org-paste-subtree`): запись
становится РЕБЁНКОМ цели (уровень = уровень цели + 1), а не sibling. Фрагмент
кругов 1–2 всегда вставлялся как есть («* TITLE», уровень 1): при OLP-цели
уровня 2 запись «убегала» на верхний уровень (структурно — sibling родителя
цели). Отклонение от семантики Emacs, ради которой делается «хвост» (US-21).
Позиция круга 2 (конец поддерева цели, до trailing blank lines) ПРИНЯТА — не
менялась.

**Матрица фактов: РЕАЛЬНЫЙ org-capture, GNU Emacs 31.1 / org 9.8.7 (локальный
batch, 29 прогонов `org-capture` + finalize с `:no-save t`; файл на диске не
менялся ни в одном прогоне — проверено байт-в-байт).** Размещение происходит
в indirect-буфере целевого файла (`org-capture-place-template`), finalize
только сохраняет; вставляемый регион = `:begin-marker`..`:end-marker`.

| Цель | Фрагмент | Что вставляет org | Позиция (0-based) |
|---|---|---|---|
| OLP ур.1, planning+drawer+тело+ребёнок | entry `* X` | `** X` — уровень цель+1, сдвиг через `org-paste-subtree` | конец поддерева цели (после `Child body.`), до trailing blank lines |
| OLP ур.1, та же | entry `** X` | `** X` — уже цель+1, без сдвига | то же |
| OLP ур.1, та же | entry `* X\n** Y` (поддерево) | `** X\n*** Y` — сдвиг ВСЕГО дерева, ребёнок остаётся вложенным | то же |
| OLP ур.1, та же | entry `* X\nbody\n\n` | `** X\nbody\n` — trailing blank фрагмента нормализуется (`:empty-lines` 0) | то же |
| OLP ур.2 (planning+drawer+ребёнок) | entry `* X` / `** X` | `*** X` (цель+1) | конец поддерева цели, до sibling ур.2 |
| OLP ур.3 | entry `* X` / `** X` | `**** X` (цель+1) | конец поддерева цели |
| OLP, цель без детей | entry | уровень цель+1 | после тела цели (planning/drawer на месте), до sibling |
| OLP, голый заголовок без тела | entry | уровень цель+1 | сразу после строки заголовка |
| OLP ур.1/2, с детьми и без | plain (без заголовка) | текст БЕЗ изменений, без авто-пустой строки | конец СОБСТВЕННОГО тела цели, ДО первого ребёнка (`outline-next-heading`, `org-capture-place-plain-text`) — НЕ конец поддерева |
| EOF (`file`, olp=nil) | entry `* X` | `* X` (уровень 1) + пустая строка перед, если файл разделяет заголовки пустыми строками и последняя строка непустая (auto-правило `org-blank-before-new-entry`) | конец файла |
| EOF | entry `** X` | `* X` — промоушен до уровня 1 (на EOF уровень всегда 1) | конец файла |
| EOF | plain | текст без изменений, БЕЗ авто-пустой строки | конец файла |
| EOF с trailing blank lines | entry/plain | org УДАЛЯЕТ trailing blank lines (`org-capture-empty-lines-before`) | строка ДО них (не lineCount) |
| последняя строка без финального `\n` | entry/plain | регион org начинается с терминатора `\n` (origin не на границе строки) | после этой строки; терминатор добавляет `insertAtLine` |

Дополнительно: org удаляет существующие пустые строки вокруг вставки
(`org-capture-empty-lines-before/after`, дефолт `:empty-lines` 0); planning/
drawer цели всегда остаются сразу после её заголовка; невалидное дерево
фрагмента (заголовок мельче после более глубокого) org отвергает
(`org-capture-verify-tree` / `org-kill-is-subtree-p`).

**Фикс (выбранный механизм — полная симуляция размещения, рекомендованный
путём):** `andromacs-bridge--capture-line` заменена на
`andromacs-bridge--capture-placement (file olp fragment)` → `(:insert :line)`.
В том же read-only temp-buffer (`org-mode`, `org-inhibit-startup t`,
`enable-local-variables nil`, `org-capture-plist` nil, `org-id-track-globally`
nil, `inhibit-message t`) выполняется РОВНО последовательность org:

1. Позиция: OLP → найденный `--find-olp` заголовок; entry →
   `org-get-valid-level (org-outline-level) 1` НА заголовке +
   `(org-end-of-subtree t t)` (аргументы org-capture); plain →
   `outline-next-heading`; EOF → `point-max`.
2. Размещение: `(unless (bolp) (insert "\n"))` →
   `org-capture-empty-lines-before` (для entry — с auto-аргументом
   `org--blank-before-heading-p`, как в `org-capture-place-entry`; для plain —
   без) → `org-paste-subtree level fragment 'for-yank` (entry) / `insert`
   (plain) → `org-capture-empty-lines-after` → для entry
   `(unless (org-at-heading-p) (outline-next-heading))`.
3. Возврат: регион `origin`..point (эквивалент kill-region org),
   нормализованный к целым строкам: если origin на незавершённой последней
   строке, ведущий терминатор `\n` отбрасывается (его добавляет
   `insertAtLine`), line = номер строки после неё.

**Обоснование выбора:** позиция И уровни гарантируются самим org (те же
функции, тот же порядок), а не ручной реализацией сдвига звёздочек —
альтернатива дублировала бы семантику `org-paste-subtree` (сдвиг всего
дерева, multi-root фрагменты, `org-odd-levels-only`, нормализация пустых
строк) и дрейфовала бы при обновлениях org. Невалидное дерево фрагмента →
`-32602` (перехват `user-error` от `org-paste-subtree`). Реальный файл НЕ
меняется (temp-buffer; selftest проверяет байты + отсутствие lockfile).
CAS, `--find-olp`, `--fill-template`, протокол, `CaptureFormat.insertAtLine`,
pipeline, UI — без изменений; приложение вставляет возвращённый текст как есть.

**Сознательное ограничение (байтовый паритет недостижим для пустых строк):**
org УДАЛЯЕТ существующие пустые строки вокруг вставки; `insertAtLine` —
чистая вставка, удалять строки не может → они остаются в файле. Структура,
уровни, позиция и текст вставляемого региона совпадают с org точно
(кросс-чеки ниже); расхождение — только в сохранённых пустых строках. Для
EOF с trailing blank lines возвращается фактическая строка вставки org (до
них), а не lineCount — это согласуется с принятым принципом «до trailing
blank lines»; для всех фикстур и demo.org (без trailing blank lines) позиция
совпадает с кругом 2.

**Selftest (+36 кейсов → 110):** уровни (цель ур.2 → `*** Sub`, цель ур.3 →
`**** Sub`; фрагмент-поддерево → сдвиг всего дерева с байтовой симуляцией:
planning/drawer на месте, ребёнок вложен, sibling следует; фрагмент ур.2 под
целью ур.1 — без изменений); plain OLP — без изменений, ДО первого ребёнка
(байтовая симуляция); plain EOF — без авто-пустой строки; EOF entry —
промоушен ур.2→ур.1 + авто-пустая строка; невалидное дерево → `-32602`;
файлы после render байт-в-байт не изменены. **Кросс-проверка с РЕАЛЬНЫМ
org-capture внутри selftest** (`ast--org-capture-trial`: полный
`org-capture` + finalize `:no-save t` на тех же фикстурах, 7 случаев ×
insert/line): proposal моста равен вставляемому региону org во всех 7
(OLP ур.1 entry/поддерево/plain, OLP ур.2, EOF entry/plain/промоушен);
фикстуры после прогонов байт-в-байт не изменены, lockfile нет. Обновлены
2 прежних ассерта, чьё ожидание легитимно изменилось: EOF-заголовок теперь
с авто-пустой строкой (`\n* My entry\n`), OLP-фрагмент — `** Sub` (ребёнок).

**Проверки круга 3:** selftest эмулятор (`scripts/emacs-bridge-selftest.sh`,
bundled Emacs 31.1 / org 9.8.7) **110/0** + локально (GNU Emacs 31.1, тот же
staging) **110/0**; JVM `:core:emacs:test` **119/0**, `:core:editor:test`
**288/0**, `:app:testDebugUnitTest` **596/0** (JVM-код не менялся).
Instrumented-классы и UI не менялись — R-INSTR/visual sanity не требуются.

**Maestro-флоу 86 — не правился (обоснование):** цель demo.org без OLP;
позиция не изменилась (EOF, строка 16). Текст вставки изменился: добавлена
ведущая пустая строка (auto-правило org: demo.org разделяет заголовки
пустыми строками и заканчивается непустой строкой — подтверждено прогоном
реального org-capture на точном содержимом demo.org). Ассерты флоу
regex-based (`.*Emacs заметка.*`, `Файл: demo\.org .*`) — не затрагиваются;
предпросмотр рендерит insert как есть (ведущая пустая строка безвредна),
строка `capture_emacs_position` нейтральна. Трассировка обновлена (шаг 2d).

## Трассировка Maestro-флоу (R-TRACE), `.maestro/86_emacs_capture.yaml`

| Шаг | Действие | Состояние после |
|---|---|---|
| 0 | launchApp, wait «Agenda: .*» | повестка, папка выбрана (00 в сьюте), demo.org исходный (reseed) |
| 1 | ☰→Настройки; tap emacs-enabled; swipe; emacs-save; wait «доступен» | движок AVAILABLE (bridge 3), settings |
| 1b | back | повестка |
| 2 | M-x→org-capture; wait «Быстрая заметка» | capture, нативный режим |
| 2b | tap capture-mode-emacs; wait «Захват (Emacs)» | Emacs-форма (title пусто, template `%t`, target inbox.org) |
| 2c | title←«Emacs заметка»; target: eraseText 20 + «demo.org» | форма заполнена, цель demo.org (tracked) |
| 2d | emacs-capture-render; wait предпросмотр | preview: `\n* Emacs заметка\n<date>` (ведущая пустая строка — auto-правило org, круг 3), «Файл: demo.org · строка 16» (позиция не менялась) |
| 3 | emacs-capture-cancel | форма, preview исчез, **записи не было** (TC-6) |
| 4 | render снова → emacs-capture-write | save-pipeline применил proposal; экран закрыт → повестка |
| 5 | ☰→demo.org; wait «Emacs заметка» | заголовок виден в demo.org (запись дошла через зеркало/SAF) |

## Отклонения от контракта (обоснованы)

- **Имя флоу `86_emacs_capture.yaml`, не `85_…`**: префикс 85 занят
  `85_agenda_time_panel`; `run.sh --only` матчит по номеру до первого `_`
  (T-217), второй `85_*` ломал бы точечный перезапуск (R-RERUN).
- **`MainActivity`: `testTagsAsResourceId=true`** (root Box semantics) — чтобы
  Maestro/UIAutomator видели testTag как resource-id (в этом Compose
  `isTestTagAsResourceId` отсутствует; Android-свойство — `testTagsAsResourceId`).
  Layout-нейтрально; autofill отключён (T-151), не затронут. Нужно для id-матчеров
  флоу и visual-sanity dump.
- **Семантика title**: непустой title → заголовок `* title` над телом-шаблоном;
  пустой title → шаблон трактуется как полный org-capture template (фрагмент
  с заголовком → entry, без заголовка → plain). OLP-вставка — в конец
  поддерева цели, как в реальном org-capture file+olp (круг 2; исходный
  контракт круга 1 «сразу после строки заголовка» исправлен по ревью — он
  отделял planning/drawer цели от заголовка). Круг 3: паритет уровней —
  entry становится ребёнком цели (уровень цель+1, сдвиг всего дерева
  фрагмента через `org-paste-subtree`); plain — в конец собственного тела
  цели до первого ребёнка; EOF entry — уровень 1 + авто-пустая строка по
  правилу org; предложение = фактически вставляемый org текст (симуляция
  размещения в read-only temp-buffer). v1 отвергает `%^`, `%(`, `%[`
  и `%A` с link-аннотацией (интерактивный prompt) → `-32602`; невалидное
  дерево фрагмента → `-32602` (как `org-capture-verify-tree`).
- **Цель флоу — demo.org, не inbox.org**: нативный create на этом SAF-провайдере
  даёт `inbox.org.txt` (особенность провайдера, вне T-094, не менялась), поэтому
  inbox.org не отслежен; demo.org надёжно tracked. Поле цели очищается eraseText.

## Ключевые решения реализации

- Мост: CAS читает `state.tsv` (unescape пути как в `FileStateStore`), сверяет
  revision+hash ДО рендера; org 9.8 `%a` читает `org-store-link-plist :annotation`
  ПЕРЕД аргументом/`org-capture-plist` и мутирует его — поэтому bind обоих plist
  локально (иначе аннотация теряется/утекает). Prompt-guard `org-completing-read`.
- Протокол: `EmacsErrorCode.CONFLICT(-32604)`; `CaptureRenderParams` несёт
  revision/hash/olp/annotation; `PayloadGuard.checkTemplate` (16 КиБ).
- Запись: `SafSavePipeline.captureEmacs` (аддитивно) + `targetState`; повторный
  CAS под `mirrorMutex` (`EmacsCaptureCas.isStale`: manifest + external bytes);
  вставка — чистая `CaptureFormat.insertAtLine` (byte-exact вне вставки, BOM/CRLF/
  mixed endings, терминатор последней строки при append).

## Затронутые файлы

- `app/src/main/assets/emacs/andromacs-bridge.el`, `emacs/tests/andromacs-bridge-self-test.el`;
- `core/emacs/.../EmacsEngine.kt`, `EmacsProtocol.kt`, `EmacsErrors.kt`,
  `EmacsResultCodec.kt`, `EmacsEngineClient.kt`, `NoopEmacsEngine.kt`,
  `FakeEmacsEngine.kt`, `PayloadGuard.kt` + новый `EmacsCapture.kt`;
- `core/editor/.../CaptureFormat.kt` (+insertAtLine);
- `app/.../core/emacs/InstrumentedEmacsEngine.kt`, `core/mirror/SafSavePipeline.kt`
  (+captureEmacs/targetState), `core/mirror/EmacsCaptureCas.kt`;
- `app/.../feature/capture/` (`CaptureScreen.kt`, `EmacsCaptureRepository.kt`,
  `EmacsCaptureViewModel.kt`, `EmacsCaptureScreen.kt`), `ui/AppRoot.kt`,
  `app/AppContainer.kt`, `MainActivity.kt`, `strings.xml`;
- тесты: `EmacsCaptureSourceTest`, `CaptureFormatInsertTest`, `EmacsCaptureCasTest`,
  `EmacsCaptureViewModelTest`, `EmacsCaptureScreenTest` (androidTest), правки
  `EmacsEngineTest`/`JsonRpcCodecTest`/`EmacsEngineClientTest`/`ProtocolGuardTest`/
  `InstrumentedEmacsEngineTest`; `.maestro/86_emacs_capture.yaml`.
- круг 2: `app/src/main/assets/emacs/andromacs-bridge.el` (`--capture-line`),
  `emacs/tests/andromacs-bridge-self-test.el` (+7 OLP-кейсов),
  `emacs/tests/fixtures/capture-olp.org` (новая), `scripts/emacs-bridge-selftest.sh`
  (staging фикстуры).
- круг 3: `app/src/main/assets/emacs/andromacs-bridge.el`
  (`--capture-line` → `--capture-placement`: симуляция размещения org-capture
  с адаптацией уровней), `emacs/tests/andromacs-bridge-self-test.el`
  (+36 кейсов: уровни/plain/EOF + кросс-чеки против реального org-capture,
  хелперы `ast--org-capture-trial`/`ast--cross-check`). Фикстуры, скрипт
  selftest, JVM-код, UI, флоу 86 — без изменений.

## Зависимости

- От: T-091 (декоратор), T-093 (ADR-0023); на: T-095 (общий CAS-механизм моста), T-097.

## Оценка сложности

L.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-22 | Создано (primary) по ADR-0023 |
| 2026-11-22 | Реализовано (executor-pro qwen4-max-preview, Круги: 1): мост capture/render v3 + CAS, протокол captureRender, EmacsCaptureSource, UI-режим, save-pipeline insertAtLine/captureEmacs; JVM 119/288/243/596 = 0 fail, instrumented 6/0, selftest 67/0, visual light+dark; флоу 86 + трассировка |
| 2026-11-22 | Круг 2 (executor-pro qwen4-max-preview): фикс замечания ревью — OLP-вставка в конец поддерева цели (`org-end-of-subtree`), а не после строки заголовка (отделяло planning/drawer). Сверено с реальным org-capture file+olp на Emacs 31.1 (batch). Selftest +7 кейсов (фикстура capture-olp.org): эмулятор 74/0 + локально 74/0; JVM 119/288/596 = 0 fail. CAS/pipeline/insertAtLine/протокол/UI не менялись |
| 2026-11-22 | Круг 3 (executor-pro qwen4-max-preview): фикс замечания ревью — паритет УРОВНЕЙ org-capture: entry становится ребёнком цели (цель+1, сдвиг всего дерева через `org-paste-subtree`), plain — до первого ребёнка, EOF — уровень 1 + авто-пустая строка. Матрица фактов: 29 прогонов реального org-capture на Emacs 31.1/org 9.8.7. Механизм: полная симуляция размещения в read-only temp-buffer (`--capture-placement`), возврат фактически вставляемого текста. Selftest +36 кейсов (110/0 эмулятор + локально), в т.ч. 7 кросс-чеков insert/line против реального org-capture — все совпали; JVM 119/288/596 = 0 fail. CAS/pipeline/insertAtLine/протокол/UI/флоу 86 не менялись (позиция demo.org прежняя; текст вставки получил ведущую пустую строку — ассерты флоу regex-based, трассировка обновлена) |
