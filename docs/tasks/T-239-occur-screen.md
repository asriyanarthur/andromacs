# T-239: Occur — экран *Occur*, скан outline/редактора, прыжки (M54)

- **ID:** T-239
- **Статус:** `in-progress`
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
