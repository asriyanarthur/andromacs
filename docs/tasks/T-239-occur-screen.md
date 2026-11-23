# T-239: Occur — экран *Occur*, скан outline/редактора, прыжки (M54)

- **ID:** T-239
- **Статус:** `done`
- **Milestone:** M54
- **Связь со спецификацией:** [S-041](../specs/S-041-occur-and-buffer-list.md)
  FR-O1…O8, FR-N1, AC-1…AC-3, TC-1 (потребитель), TC-9
- **Обоснование выбора движка:** `Rust/нативно` — построчный regex-скан
  буфера и сопоставление строки с заголовком используют модель OrgDocument
  (Rust-ядро); Emacs не участвует (ADR-0017 §4, R-ENGINE).

## Контекст

T-237 дал `OccurScan` (`:core:parser`), T-238 — `BufferRegistry` со слотом
`*Occur*` и навигацию переключения. Разведка (2026-11-23):

- `Screen.kt` (14 вариантов) + `ScreenCodec` :161 (encode :181, decode :222,
  константы :163-176, NO_LINE=-1 :179) — новый вариант требует ОБЕИХ веток
  codec + Saver round-trip.
- `OutlineState.Loaded(document: OrgDocument, rawText: String)`
  (OutlineState.kt:35-37) — полный сырой текст буфера уже в VM.
- `EditorBuffer.lines: List<String>` (core/editor EditorBuffer.kt:28) —
  полный буфер VM, включая несохранённые правки; VM key `editor:<path>`.
- Заголовок-владелец строки — семантика S-020 FR-B5 (самый глубокий
  `[startLine, endLine)`); существующий потребитель —
  `feature/search/ContentSearchRepository.kt` (переиспользовать функцию
  сопоставления, не дублировать).
- Narrowing per-path — T-238 (`NarrowingSession`); диапазон сужения —
  из модели документа (строки поддерева).
- `AppLog.measureSuspend` (core/logging AppLog.kt:32-46) — perf-метрики.
- Подсветка: `SearchHighlightSpan` (:core:parser), паттерн фона —
  S-037 FR-S3 (`primaryContainer`).

## Описание работы

1. **Screen.Occur (FR-N1).** Новый вариант `Screen` (без параметров или с
  saveable-идентификатором снапшота; результаты живут в реестре, не в
  стеке) + `ScreenCodec` encode/decode + JVM round-trip тест.
2. **OccurViewModel/OccurScreen (`feature/occur`).** Читает снапшот из
   слота `*Occur*` реестра: query, источник (path, view), matches
   (`OccurMatch`), truncated, признак свежести. Шапка «*Occur*» + ✕ (pop);
   подзаголовок «N совпадений в <файл>» (+ усечение); LazyColumn: номер
   строки 1-based (моно, secondary) + текст с подсветкой spans; состояния
   loading/empty/error. Баннер «Результаты могли устареть — повторите
   occur» (FR-O6): источник изменился после скана (dirty/save редактора,
   refreshKey outline, ревизия зеркала) — сравнение снапшот-метки с текущей.
3. **Regex-диалог (FR-O1).** Общий composable (outline+editor): моно-поле
   «occur (regex)», предзаполнение последним запросом сессии (in-memory,
   реестр), «Найти»/«Отмена», inline-ошибка `InvalidRegex` (прошлые
   результаты не теряются), ≤256 символов, пустой запрос — «Найти» неактивна.
   Теги: `occur-input`, `occur-run`, `occur-cancel`, `occur-input-error`.
4. **Скан (FR-O2).** Outline: `rawText` построчно, при активном narrowing —
   startIndex/endIndex диапазона сужения (из модели документа); свёртка НЕ
   ограничивает. Editor: `EditorBuffer.lines` VM (с несохранёнными правками).
   `OccurScan.scan(...)` вне main thread (IO), отменяем; лимит 1000 +
   truncated; результат → слот `*Occur*` реестра (замена, MRU-touch) →
   навигация на `Screen.Occur` (push). `perf.occur.scan` (measureSuspend).
5. **Прыжки (FR-O4).** Тап по совпадению: источник outline →
   `push(Screen.Outline(path, initialStartLine = заголовок-владелец,
   initialFocus = true))` (владелец — переиспользованная функция S-020;
   строка вне заголовков → без позиции); источник editor →
   `push(Screen.Editor(path, initialStartLine = line))`, курсор в начало
   строки (окно вокруг строки — S-029 FR-4 существующий). Буфер-источник
   убит → переоткрытие файла на строке (FR-O6 дефолт). «Назад» → `*Occur*`.
6. **Жизнь *Occur* (FR-O5).** Один снапшот; новый occur заменяет; kill
   `*Occur*` в панели (T-238) удаляет снапшот; если `Screen.Occur` на
   вершине — pop. После смерти процесса снапшот не восстанавливается
   (Saver реестра его не пишет — T-238).
7. **Вход.** Кнопки/пункты входа НЕ добавлять (только M-x команда `occur` —
   T-240); здесь — публичный API запуска (`OccurLauncher`/колбэки роутов
   outline/editor), который T-240 подключит к диспетчеру. Временный вход
   для instrumented/визуальной проверки — допустим через тестовый хук,
   НЕ в пользовательский UI.
8. **Журнал (FR-O7).** `ui.occur.open` (screen), `ui.occur.run` (matches,
   truncated), `ui.occur.jump` (line), `ui.occur.kill`; query/текст
   совпадений НЕ логировать.
9. **Строки.** `occur_title`, `occur_count`, `occur_truncated`,
   `occur_empty`, `occur_stale`, `occur_input_hint` (S-041 §7).

## Acceptance criteria

- AC-1…AC-3 — по [S-041 §13](../specs/S-041-occur-and-buffer-list.md).
- AC-D1: `ScreenCodec` round-trip Occur (JVM); Saver стека с Occur —
  восстановление после смерти процесса (снапшот пуст → экран показывает
  «результаты недоступны», не падает).
- AC-D2: скан не блокирует UI (отмена нового запроса отменяет старый);
  `perf.occur.scan` пишется.

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: STATE.md, BACKLOG.md, этот файл, CHANGELOG.md (≤3 строк).
- «Круги: N; модель каждого круга» — в истории.
- Коммиты — Conventional Commits (исполняет primary после ревью).

## Необходимые тесты

- JVM: OccurViewModel (снапшот/stale/замена/kill), ScreenCodec round-trip,
  диапазон narrowing → startIndex/endIndex, заголовок-владелец (переиспользованная
  функция на фикстурах nested.org), маппинг прыжка (outline/editor/убитый буфер).
- Instrumented (R-INSTR точечно): OccurScreenTest (новый) — список/номера/
  подсветка/тап-прыжок/«Назад»/empty/error/stale-баннер; OutlineScreenTest/
  EditorScreenTest — запуск скана через тестовый хук (корпус: свёрнутые
  тела попадают в outline-скан; dirty-правки попадают в editor-скан).
- Visual sanity light+dark: экран *Occur* (список, подсветка, баннер),
  regex-диалог; скриншоты прочитать.

## Команды проверки (быстрый режим)

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :core:parser:test :app:testDebugUnitTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=<затронутые FQCN>
```

Полный сьют/Maestro НЕ гонять (флоу 99 — T-240). Тёплый контур.

## Риски

- Прыжок в outline с initialStartLine создаёт VM с другим key → кэш
  состояния буфера (T-238) не должен теряться; проверить сценарий
  «occur → прыжок → Назад → *Occur* → Назад → исходный outline со свёрткой».
- Курсор редактора на строке прыжка: оконный режим (S-029) — маппинг
  абсолютной строки в окно/офсет проверить тестом (прецедент T-235
  HeadingAtCursor).
- Stale-метка: не ловить ложные срабатывания от refreshKey после save
  (save обновляет ревизию — это легитимное устаревание, баннер уместен).

## Запреты

- НЕ трогать реестр MxCommands/палитры/диспетчеры (T-240), `.maestro/*`,
  BackRouting-приоритеты, save-pipeline, зеркало/индекс.
- НЕ добавлять пользовательские кнопки входа occur (только M-x, T-240).
- Не коммитить; не останавливать демоны/эмулятор.
- В отчёте: `memory_pressure -Q` (free %).

## Зависимости

- От: T-237 (OccurScan), T-238 (реестр/слот/навигация). На: T-240.

## Оценка сложности

M/L (новый экран + codec + интеграция двух VM — executor-pro, R-MODEL)

## Затронутые файлы

- `app/.../ui/navigation/Screen.kt` (+ScreenCodec, +тест)
- `app/.../feature/occur/{OccurScreen,OccurViewModel,OccurRegexDialog}.kt`
  (новые, +тесты)
- `app/.../feature/buffer/BufferRegistry.kt` (снапшот occur)
- `app/.../feature/outline/OutlineScreen.kt` (OutlineRoute: хук запуска),
  `app/.../feature/editor/EditorScreen.kt` (EditorRoute: хук запуска)
- `app/.../ui/AppRoot.kt` (роутинг Screen.Occur)
- `app/.../res/values/strings.xml`
- docs: этот файл; STATE/BACKLOG/CHANGELOG — primary

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-23 | Создано (primary): S-041 accepted, контракт по разведке кода |
| 2026-11-23 | Реализовано: Screen.Occur/codec, экран *Occur*, regex-диалог, скан outline (rawText+narrowing)/редактора (dirty-буфер), прыжки (заголовок-владелец/курсор редактора), жизнь *Occur* в панели, stale-баннер, журнал/perf; JVM 736→794/0 (parser 377/0), instrumented затронутых классов 108/0, visual sanity light+dark (4 скриншота прочитаны); задача `done`. Круги: 1; executor-pro qwen4-max-preview |

## Результат

Реализовано полностью по контракту (S-041 FR-O1…O8, FR-N1; AC-1…AC-3,
AC-D1/D2). Отклонения — только вынужденные расширения, перечислены ниже.

### Что сделано по пунктам

1. **Screen.Occur + codec (FR-N1).** `data object Occur` (без параметров —
   результаты в реестре, не в стеке), `ScreenCodec` encode/decode ОБЕ ветки
   (константа `occur`), Saver round-trip (NavStateTest: +2 теста, Occur в
   `allScreens`). Роутинг в AppRoot: `OccurRoute` (снапшот из реестра),
   прыжок — push, ✕/«Назад» — pop; `logName` = `occur`. BackRouting не
   менялся (обычный Pop, FR-N2).
2. **OccurScreen/OccurViewModel (`feature/occur`).** Шапка «*Occur*» (моно)
   + ✕ (pop); подзаголовок «N совпадений в <файл>» + «Показаны первые 1000»;
   LazyColumn: номер 1-based (моно, secondary) + текст с подсветкой spans
   (`primaryContainer`, паттерн S-037 FR-S3); состояния Loading («Ищем…»),
   Empty («Совпадений нет»), Unavailable («результаты недоступны» — пустой
   слот после смерти процесса/kill, не падает), Ready (+stale). Баннер
   «Результаты могли устареть — повторите occur» на `primaryContainer` под
   шапкой. VM: снапшот из `registry.occur`, freshness-проба (ревизия зеркала
   + живой editor-буфер: dirty-флаг и тексты совпавших строк), `refresh()`
   при входе на экран; прыжок резолвит заголовок-владельца через репозиторий.
3. **Regex-диалог (FR-O1).** `OccurRegexDialog` — общий для outline+editor:
   моно-поле, лейбл «occur (regex)», подсказка «Регулярное выражение (Java)»,
   предзаполнение `registry.lastOccurQuery` (in-memory, не персистится),
   «Найти»/«Отмена», inline-ошибка `InvalidRegex` (прошлые результаты целы —
   скан не запускается), ≤256 символов, пустой запрос — «Найти» неактивна.
   Теги `occur-input`/`occur-run`/`occur-cancel`/`occur-input-error`.
4. **Скан (FR-O2/O8, AC-D2).** `OccurLauncher`: `OccurScan.scan` вне main
   thread (`withContext(IO)`), отменяем (новый запрос отменяет предыдущий;
   уход с экрана отменяет через scope), `perf.occur.scan`
   (`AppLog.measureSuspend`); результат → `registry.setOccur` (замена +
   MRU-touch) → push `Screen.Occur`. Outline: `rawText.lines()` ПОЛНОСТЬЮ
   (свёртка НЕ ограничивает), при активном narrowing-фокусе — диапазон
   `OccurCorpus.narrowedRange` (resolveFocus по модели документа,
   `[startLine, endLine)`; sparse-фильтр без фокуса — полный скан). Editor:
   `EditorBuffer.lines` VM (dirty входит); `sourceRevision` = null при dirty,
   иначе `repository.revision(path)` на момент скана.
5. **Прыжки (FR-O4).** `OccurNavigation.jumpTarget`: outline →
   `Screen.Outline(path, initialStartLine = заголовок-владелец,
   initialFocus = true)` — переиспользован `HeadlineOwner.ownerOf`
   (S-020 FR-B5, модельные диапазоны); строка вне заголовков → без позиции;
   editor → `Screen.Editor(path, initialStartLine = line)`.
   `EditorViewModel.jumpToLine`/`loadOnEnter(startLine)`: курсор в начало
   строки, окно вокруг строки — оконный режим переиспользует `initWindow`
   (S-029 FR-4), whole-file — абсолютный `selectionRequest` (поле уважает его
   и ниже порога, T-183); убитый буфер → pending-прыжок применяется после
   перезагрузки (`loadOnEnter`), файл переоткрывается на строке (FR-O6).
   «Назад» → *Occur* (push-семантика). Маппинг абсолютной строки в
   окно/офсет проверен JVM-тестами (прецедент T-235).
6. **Жизнь *Occur* (FR-O5).** Один снапшот, новый occur заменяет; kill в
   панели удаляет слот; `Screen.Occur` на вершине при kill → pop
   (`BufferNavigation.afterKill`); тап по строке *Occur* в панели →
   `Screen.Occur` по правилу replace/push (`BufferNavigation.screenOf/
   switchTo`); тап по текущему *Occur* — закрыть панель. После смерти
   процесса снапшот не восстанавливается (Saver реестра T-238 его не пишет).
7. **Вход (FR-O1).** Публичный API: `OccurController` (hoisted в AppRoot,
   по одному на outline/editor) + колбэки `onOccur` в OutlineScreen/
   EditorScreen + `OccurLauncher`. M-x команду `occur` подключит T-240 через
   `onOccur`; пользовательских кнопок НЕ добавлено. Тестовый хук — тот же
   контроллер (instrumented/visual), не отдельный UI.
8. **Журнал (FR-O7).** `ui.occur.open` (screen=outline/editor/none),
   `ui.occur.run` (matches, truncated), `ui.occur.jump` (line),
   `ui.occur.kill`; `perf.occur.scan`. Query и текст совпадений НЕ логируются
   (JVM-ассерты на атрибуты и отсутствие текстов в записях).
9. **Строки.** `occur_title`/`occur_count`/`occur_truncated`/`occur_empty`/
   `occur_stale`/`occur_input_hint` (S-041 §7) + `occur_input_label`/
   `occur_run`/`occur_cancel`/`occur_loading`/`occur_unavailable` (лейбл/
   кнопки диалога и объяснённые состояния FR-O1/O3/AC-D1).

### Тесты: было/стало

- JVM `:core:parser`: **377/0** (база, не менялась).
- JVM `:app`: **736 → 794, 0 failures** (+58: OccurNavigationTest 14,
  OccurFreshnessTest 14, OccurLauncherTest 9, OccurViewModelTest 12,
  EditorViewModelOccurTest 7, NavStateTest +2).
- Instrumented (R-INSTR, только затронутые классы, эмулятор andromacs_test):
  **108/108, 0 failures** — BufferDrawerFlowTest 10 (BufferNavigation
  изменён), EditorScreenTest 26 (+1: dirty-правки в editor-скане),
  OccurScreenTest 15 (новый: список/номера/подсветка/тап-прыжок/«Назад»/
  ✕/empty/invalid-regex/≤256/предзаполнение/kill/тап-строки/stale/смерть
  процесса/full-round-trip), OccurVisualTest 4 (новый: visual-захваты),
  OutlineScreenTest 53 (+1: свёрнутые тела в outline-скане).

### Команды и результаты

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :core:parser:test :app:testDebugUnitTest   # 377/0 + 794/0, BUILD SUCCESSFUL
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.buffer.BufferDrawerFlowTest,com.example.andromacs.feature.editor.EditorScreenTest,com.example.andromacs.feature.occur.OccurScreenTest,com.example.andromacs.feature.occur.OccurVisualTest,com.example.andromacs.feature.outline.OutlineScreenTest
                                                       # 108/0, BUILD SUCCESSFUL
```

Полный сьют/Maestro/check.sh не гонялись (контракт). Эмулятор переиспользован
(тёплый контур), НЕ погашен; демоны не останавливались.
`memory_pressure -Q`: free 59% до работы → 58% после.

### Visual sanity (light+dark, скриншоты ПРОЧИТАНЫ)

4 PNG (`t239-{light,dark}-{occur,dialog}.png`, временная папка сессии;
захват — `OccurVisualTest` реальными компонентами на эмуляторе, публикация
через MediaStore: gradle удаляет приложение после connected-прогона):
экран *Occur* — список, моно-номера 1-based, подсветка spans, усечение,
stale-баннер; regex-диалог — моно-поле с предзаполнением, inline-ошибка
цветом error. Фон/читаемость корректны в обеих темах. Bounds: in-test
ассерт `boundsInWindow.top ≥ status bar (136 px)` для контролов экрана;
диалог — отдельное окно (testing-flaky п.18), позиция ниже статус-бара
проверена чтением скриншота (центрирован).

### Самопроверка по AC

- **AC-1** (S-041): полный текст outline включая свёрнутые тела —
  OutlineScreenTest.occurScan_includesCollapsedBodies (#+STARTUP: overview);
  narrowing сужает корпус — OccurLauncherTest.narrowedRange_limitsTheCorpus
  + OccurNavigationTest.narrowedRange_*; тап → заголовок-владелец —
  OccurNavigationTest + OccurScreenTest.tapMatch_jumpsToTheOwnerHeadline;
  «Назад» → список — он же.
- **AC-2**: dirty-правки в editor-скане — EditorScreenTest.occurScan_includesUnsavedEdits;
  тап → курсор на строке — OccurScreenTest.editorScan_jumpLandsTheCursorOnTheMatchLine
  + EditorViewModelOccurTest (оконный/whole-file/убитый/dirty/clamp);
  «Назад» → список — OccurScreenTest.
- **AC-3**: неверный regex — inline без падения, прошлый снапшот цел —
  OccurLauncherTest.invalidRegex_reportsInline + OccurScreenTest.invalidRegex_inlineError;
  >1000 — усечение с пометкой — OccurLauncherTest.overLimit_truncatesWithFlag;
  пусто — OccurScreenTest.noMatches_showsEmptyState; query/совпадения не в
  журнале — OccurLauncherTest.run_journalsCountsAndPerf + OccurViewModelTest
  (jump-атрибуты).
- **AC-D1**: codec round-trip Occur — NavStateTest.codec_roundTripsOccur;
  Saver стека с Occur (прыжок/«Назад») — saver_roundTripsOccurStack_jumpAndBack;
  пустой снапшот после смерти процесса → «результаты недоступны» —
  OccurViewModelTest.emptySlot_isUnavailable + OccurScreenTest.processDeath_emptySnapshot.
- **AC-D2**: скан вне main thread (withContext IO) и отмена нового запроса —
  OccurLauncherTest.newRun_cancelsThePreviousOne; `perf.occur.scan` пишется —
  OccurLauncherTest.run_journalsCountsAndPerf (LogRecord.Timing).

### Отклонения и замечания (вынужденные расширения)

1. **EditorViewModel.kt** не был в «Затронутых файлах», но пункт 5 контракта
   (курсор/окно на строке прыжка + тест маппинга) иначе не реализовать:
   существующий `initialStartLine`-механизм работал только при свежей
   загрузке. Минимальное расширение: `jumpToLine`/`applyJump`/
   `pendingJumpLine` + `loadOnEnter(startLine = null)`; поведение при
   `null` не изменилось (JVM-тест loadOnEnter_withoutStartLine).
2. **+5 строк ресурсов** сверх §7 (лейбл/кнопки диалога, loading/unavailable)
   — требуются FR-O1/O3/AC-D1; тексты §7 не менялись.
3. **OccurVisualTest** — visual sanity через harness с реальными компонентами
   (пользовательского входа до T-240 нет): скриншоты UiAutomation +
   MediaStore (filesDir умирает при uninstall после connected-прогона).
4. **BufferDrawerFlowTest** включён в R-INSTR-батч сверх перечисленных
   классов — изменён `BufferNavigation` (screenOf/afterKill для *Occur*).
5. **Harness OccurScreenTest**: панель на экране Occur открывается edge-свайпом
   (AppRoot панель там не показывает) — kill-проводка идентична AppRoot;
   проверяется именно правило FR-O5 kill-while-on-top → pop.
6. **Повторный вход в редактор с `initialStartLine ≠ null`** рецентрирует
   окно на строке при каждом входе (экран описывает «открытие на строке»;
   консистентно с переприменением narrowing в outline).
7. **Флейк первого прогона**: OutlineScreenTest.systemBack_cancelsTheTapARowMode
   упал в батче, где шёл ПОСЛЕ OccurVisualTest с `uiautomator dump` (dump не
   удался ни разу — compose-фреймворк держит accessibility; попытка дампа
   нарушает input-состояние последующих классов). Дамп убран (bounds покрыты
   in-test ассертом + скриншотами); финальный батч в порядке гейта — зелёный.
   Кандидат в docs/testing-flaky.md (вносит primary).
8. **Stale-проба v1**: правки dirty→dirty при открытом *Occur* невозможны
   (экран на вершине); проба перезапускается при входе на экран и при
   событиях реестра (save/dirty/kill/замена снапшота) — статический снапшот
   + ручной повтор по спеке (OQ-S041-6).

### План коммитов (Conventional Commits, каждый зелёный; исполняет primary)

1. `feat(occur): Screen.Occur + codec, OccurLauncher/OccurNavigation/OccurFreshness, правила *Occur* в BufferNavigation (T-239, S-041 FR-O2/O5/O6/O8, FR-B3, FR-N1)`
   — Screen.kt, BufferRegistry.kt (lastOccurQuery), BufferNavigation.kt,
   feature/occur/{OccurLauncher,OccurNavigation}.kt + JVM-тесты
   (NavStateTest, OccurNavigationTest, OccurFreshnessTest, OccurLauncherTest).
2. `feat(occur): экран *Occur*, regex-диалог, скан outline/редактора, прыжки, роутинг (T-239, S-041 FR-O1/O3/O4/O7)`
   — feature/occur/{OccurScreen,OccurViewModel,OccurRegexDialog}.kt,
   EditorViewModel.kt, EditorScreen.kt, OutlineScreen.kt, AppRoot.kt,
   strings.xml + OccurViewModelTest, EditorViewModelOccurTest + instrumented
   (OccurScreenTest, OccurVisualTest, OutlineScreenTest/EditorScreenTest +1).
3. `docs(m54): T-239 done, CHANGELOG` — task-файл, CHANGELOG.md.
