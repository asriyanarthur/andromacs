# Changelog

Все заметные изменения проекта фиксируются здесь в формате [Keep a Changelog](https://keepachangelog.com/ru/1.1.0/).
Версионирование пока ведётся по майлстоунам (M0–M11), см. [docs/14-roadmap.md](docs/14-roadmap.md).

## [M21] Кнопка «Назад» отменяет сужение в outline (T-111) — сделано

### Added

- **Системная кнопка «Назад» в outline сначала отменяет сужение** (T-111,
  S-019 FR-7) — раньше «Назад» сразу закрывал файл, а сужение оставалось в
  сессии и снова появлялось при следующем открытии того же файла:
  - пока сужение активно (фокус по тапу на задаче **или** фильтр из меню),
    «Назад» снимает его целиком — фокус **и** фильтр, как «Показать весь файл» —
    и **остаётся в файле**;
  - следующий «Назад» выходит из файла, как раньше;
  - кнопка «‹» в шапке экрана не менялась: она, как и раньше, всегда выходит из
    файла;
  - правило едино для любого сужения, включая авто-фокус при открытии файла из
    agenda или по ссылке (S-012 FR-9).
- Модель и семантика сужения не менялись (S-012 FR-1…FR-5): состояние по-прежнему
  живёт в `NarrowingSession`, чистая функция `narrow()` — та же.

### Changed

- Журнал событий: новое событие `ui.outline.narrow_cancel` (атрибут `file`) —
  отмена сужения системной кнопкой «Назад».

### Проверено

- `:app`: unit-тесты `OutlineViewModelTest` (4 новых теста на
  `cancelNarrowing` и одноразовый авто-фокус) — зелёные; `lint` — 0 errors;
  `scripts/check.sh` — SUCCESS.
- Instrumented на эмуляторе arm64: `OutlineScreenTest` — новый тест
  `systemBack_cancelsTheNarrowingAndOnlyThenLeavesTheFile` — **PASS** (12/15 по
  классу; три предсуществующих падения — `tappingParent_foldsItsSubtree`
  (устарел после T-109), `clockTotal_isShownInTheRow`,
  `aLongBody_canBeExpandedInPlace` — падают и без этого изменения).
- E2E на эмуляторе arm64: новый флоу `.maestro/36_outline_back_cancels_narrowing.yaml`
  — PASS; регресс 00/10/20/30/30a/35/50/60 — PASS (10/10).

## [M20] Narrowing по тапу в outline (T-109) — сделано

### Added

- **Одиночный тап по задаче сужает дерево до неё и всех под ней** (T-109,
  S-019) — раньше фокус на поддереве был доступен только долгим тапом →
  контекстное меню → «Фокус на поддереве», а одиночный тап по строке сворачивал
  ветку:
  - тап по строке outline **сужает дерево** до этого заголовка и всех его
    потомков — видно задачу и её подзадачи, остальное скрыто;
  - **повторный тап по той же задаче** снимает фокус и возвращает всё дерево
    (тот же выход «одним тапом», что обещал US-12 в S-012);
  - **сворачивание/разворачивание** поддерева переехало на **шеврон** (`▸`/`▾`)
    и на пункт контекстного меню «Свернуть поддерево»/«Развернуть поддерево» —
    шеврон на экране мелкий, поэтому folding остаётся доступным и без точного
    попадания; тап по шеврону **не** сужает дерево;
  - долгий тап и контекстное меню строки сохранены целиком («Фокус на
    поддереве»/«Снять фокус», «Перенести…», «Свойства…», «Начать отсчёт»);
  - фокус по-прежнему переживает переход в редактор и возврат (M17, S-017) —
    «Редактировать» открывает редактор сужённым на то же поддерево.
- Модель и семантика сужения не менялись (S-012 FR-1…FR-5): изменён только
  способ добраться до фокуса.

### Fixed

- Событие журнала `ui.outline.focus` теперь пишется на любое изменение фокуса
  (тап по строке **и** пункт меню) — раньше только на пункт меню.

### Проверено

- `:app`: 454 JVM-теста, 0 failures; `lint` — 0 errors; `scripts/check.sh` —
  SUCCESS (1100 JVM-тестов суммарно, 0 failures).
- E2E на эмуляторе arm64: новый флоу `.maestro/35_outline_narrow_tap.yaml` —
  PASS (тап сужает; повторный тап раскрывает; тап по шеврону сворачивает
  поддерево и не сужает); регресс 00/10/20/30/30a/50/60 — PASS.

## [M19] Содержимое заметки рядом с заголовком (T-107, T-108) — сделано

### Added

- **Содержимое заметки видно прямо в outline, без редактора** (T-107,
  S-018) — раньше текст заметки был доступен только в режиме правки, то есть
  чтобы **прочитать** заметку, приходилось входить в сценарий записи и получать
  предложение «Сохранить»:
  - **`Headline.body`** — собственный текст заголовка (собственный текст
    заголовка в Org-смысле: строки после заголовка до первого подзаголовка).
    Планинг, `:PROPERTIES:`, прочие drawer'ы, `#+BEGIN_SRC…#+END_SRC`,
    комментарии (`#…`) и ключевые строки (`#+…`) в тело **не входят**; текст
    подзаголовка принадлежит подзаголовку;
  - **Тело считает Rust-ядро** (ADR-0017 — единственный источник модели
    `OrgDocument`): поле добавлено в плоский блоб заголовка последним полем,
    версия кэша разбора увеличена (1 → 2 — старые записи кэша просто
    пересоздаются, кэш производный, ADR-0004);
  - **Golden-снапшоты** (Rust и Kotlin) обновлены и остались **побайтово
    равны** — оракул миграции не ослаблен; инвариант `reparse == parse`
    (S-015 FR-4) сохранён, включая тело;
  - **UI:** текст заметки — отдельный блок под метаданными заголовка (стиль
    `bodyMedium`, `onSurfaceVariant`), превью 3 строки с многоточием; длинный
    текст раскрывается **на месте** («Показать целиком» / «Свернуть») — тоже
    без перехода в редактор. Пустое тело не занимает места.
- Тесты: `HeadlineBodyTest` (6 JVM — контракт модели на стороне приложения),
  4 unit-теста в Rust-ядре (принадлежность тела, исключение метаданных,
  позиция поля в формате), instrumented-тесты outline (показ и раскрытие).
  Полный разбор `home.org` (402 KiB, 10 831 строка) — 12 мс → 13 мс (шум),
  бюджеты NFR-10/NFR-14 не нарушены. Без новых модулей/зависимостей; Emacs
  не участвует (ADR-0017 §4).

### Fixed

- **E2E-флоу «Переходы» больше не зависит от вёрстки экрана** (T-108): события
  `ui.files.search` / `ui.files.agenda` лежали ровно за нижним краем списка
  «Последние события», а высота блока «Производительность» (и число видимых
  строк) зависит от **длины чисел замеров** — «148 мс» занимает две строки,
  «73 мс» одну. Из-за этого флоу падал то на одной машине, то на другой.
  Теперь события прокручиваются до нужной строки (`scrollUntilVisible`), как уже
  сделано во флоу проверки версии приложения. Проблема предсуществующая:
  воспроизводится и на сборке без изменений M19.

## [M18] Видимость версии сборки (T-106) — сделано

### Added

- **`:app`: версия и идентификатор сборки в UI** (T-106) — приложение
  наконец показывает, какая сборка стоит на устройстве:
  - `BuildConfig.GIT_COMMIT` — короткий git-коммит исходного дерева,
    запечённый в APK при сборке (`app/build.gradle.kts`); изменённое рабочее
    дерево помечается `+dirty`, вне git-чекаута — `unknown`, **сборка при
    этом не падает**;
  - `AppVersion` (`:app`, plain Kotlin без Android-зависимостей) — версия,
    номер сборки, тип сборки и коммит + пользовательские подписи
    («0.1.0 (1)», «f45587a», «f45587a (незакоммиченные изменения)»,
    «отладочная»/«выпускная»);
  - экран «Настройки» — новая секция «О приложении» внизу: «Версия: 0.1.0 (1)»
    и «Сборка: f45587a, отладочная»;
  - экран «Диагностика» — строка «Приложение: 0.1.0 (1), сборка …», и
    **копируемый отчёт** начинается со строк «Версия: …, сборка: …» — отчёт
    разработчику теперь можно привязать к коммиту.
- Тесты: `AppVersionTest` (8 JVM-тестов: форматирование, «грязное» дерево,
  неизвестный коммит), `DiagnosticsViewModelTest` (+2), instrumented
  `SettingsScreenTest.appVersion_isShown`, E2E-флоу
  `.maestro/60_app_version.yaml` — PASS на эмуляторе arm64.

## [M17] Narrowing в режиме редактирования (S-017) — реализовано

### Fixed

- **`:app`/`:core:io`: T-105 — SAF-запись не оставляет дубликат файла** (S-005
  FR-13/FR-14, S-017 AC-5/AC-10). `SafExternalFile.write()` больше не верит
  `renameDocument` на слово: после переименования имя документа проверяется
  через cursor по детям родителя (`decideAtomicReplace` в `:core:io`:
  `REPLACED` только при точном совпадении имени). Если провайдер (DocumentsUI)
  создал `demo (1).org` вместо замены, дубликат удаляется (исходный документ
  никогда не удаляется), правка пишется напрямую в оригинал, а UI получает
  `usedFallback = true` → «Сохранено (провайдер без атомарной замены)».
  +6 JVM-тестов `AtomicReplaceDecisionTest` (io 225).
- **`:app`/`:core:editor`: T-103 — окно сужения и правка** (S-017 FR-4/FR-5,
  FR-8). Добавление строки внутри сужённого диапазона больше не обрезает ввод:
  `EditorBuffer.replaceWindowEdit` возвращает новое окно вместе с буфером, и
  `EditorViewModel` обновляет его после каждой правки (`replaceWindow` остался
  тонкой обёрткой). Окно из сессии проверяется по содержимому (первая строка —
  заголовок с `focus.title`); устаревший диапазон даёт весь файл с пояснением.
  Undo/redo хранит окно вместе со снимком, поэтому отмена возвращает корректный
  диапазон.

### Added

- **`:app`: сужённый режим редактора** (T-103, S-017 FR-3…FR-8/FR-11) —
  `EditorViewModel` берёт диапазон из общепроцессного `NarrowingSession`
  (инклюзивный `focusRange` → полуинтервал `EditorWindow`), показывает в поле
  только поддерево (`windowText`) и пишет правки через `replaceWindow`, поэтому
  байты вне диапазона не меняются. Undo/redo, dirty и `save()` по-прежнему
  работают по **всему файлу**. Баннер «Сужено: <заголовок>» + «Показать весь
  файл» (сбрасывает фокус, фильтр не трогает — OQ-031); вне границ буфера
  редактор открывается на весь файл с пояснением; внешняя перезагрузка
  (KEEP_THEIRS) снимает окно. Событие `ui.editor.narrow_widen`.
- **`:core:editor`: `EditorWindow` + `replaceWindow`/`windowText`** (T-102,
  S-017 FR-4/FR-5) — правка диапазона строк: текст диапазона в редакторном виде
  и запись обратно с сохранением **всех байтов вне диапазона** (BOM, переводы
  строк нетронутых строк, финальный перевод). Внутри диапазона переводы строк
  приводятся к стилю документа. Покрыто побайтовыми JVM-тестами на фикстурах
  `crlf.org`, `no-final-newline.org`, `unicode.org`, `large.org`.
- **`:app`: `NarrowingSession`** (T-101, S-017 FR-1) — общепроцессное per-path
  хранилище состояния сужения (`FileNarrowing`: фильтр + якорь фокуса +
  разрешённый диапазон строк) в `AppContainer`, `StateFlow`-наблюдаемость,
  операции `setFilter`/`setFocus`/`clearFocus`/`clear`. Только в памяти
  процесса (OQ-017), один экземпляр на процесс.

### Proposed

- **Спека S-017** (`implemented`) — «narrow работает и в режиме редактирования»:
  после сужения в outline кнопка «Редактировать» открывает редактор **сужённым
  на поддерево** (как `org-narrow-to-subtree` в Emacs): правится только поддерево,
  остальной файл сохраняется байт-в-байт; баннер «Сужено: <заголовок>» и действие
  «Показать весь файл» возвращают обзор.
- Решения пользователя: (1) в редакторе сужается именно поддерево;
  (2) переносится **только фокус** — фильтр (TODO/тег/приоритет/текст) остаётся
  понятием дерева; (3) сужение **живёт в сессии** — переживает переходы
  outline↔editor и повторную загрузку документа, сбрасывается по «Показать весь
  файл» или если сфокусированный заголовок больше не находится.
- Требует amend S-012 (FR-6 — якорь фокуса вместо `focusStartLine`; FR-10 —
  пере-разрешение якоря вместо сброса при перезагрузке) и **не** требует новых
  модулей, зависимостей или ADR: правило выбора движка по ADR-0017 §4 —
  Rust/нативно, Emacs не участвует.
- Задачи: T-100…T-105 (BACKLOG). Открытые вопросы решены: OQ-030 (свой UI
  сужения в редакторе — не в v1), OQ-031 (фильтр при widen — не трогать).

### Changed

- **T-100 (`:core:parser`):** фокус outline теперь устойчивый якорь
  `OutlineFocus(title, level, startLine)` вместо `focusStartLine: Int?`;
  `resolveFocus(roots, focus)` пере-разрешает его по дереву (точная строка →
  ближайший заголовок с тем же заголовком/уровнем → сброс), `OutlineNarrowing.narrow()`
  сам разрешает якорь. Поведение outline для пользователя не изменилось (паритет
  S-012); `:app` (`OutlineViewModel`, `OutlineScreen`) переведён на новый API.
- Тесты: `OutlineNarrowingTest` — кейсы разрешения якоря и паритета `narrow()`;
  `OutlineViewModelTest` — новый API.
- **T-101 (`:app`):** `OutlineViewModel` читает сужение из `NarrowingSession` и
  пишет в неё; `load()` больше **не обнуляет** сужение, а пере-разрешает якорь
  (`resolveFocus`) и обновляет диапазон, неразрешимый якорь сбрасывает фокус
  (фильтр сохраняется) с пояснением «фокус не найден» в outline. Авто-фокус из
  `initialStartLine` применяется, если фокус для файла ещё не задан. Сужение
  переживает переходы экранов (в т.ч. после refile/properties) и пересоздание
  ViewModel; «Показать весь файл» по-прежнему сбрасывает и фильтр, и фокус.
- Тесты: `NarrowingSessionTest` (per-path изоляция, set/clear/clearFocus),
  `OutlineViewModelTest` — переживание перезагрузки/пересоздания VM,
  пере-разрешение якоря, потеря фокуса, widen сохраняет фильтр.

### Documentation

- **S-017** (`implemented`) — narrowing в режиме редактирования; файлы задач
  T-100…T-105; обновлены `docs/STATE.md`, `docs/BACKLOG.md`,
  `docs/OPEN-QUESTIONS.md` (OQ-030/OQ-031 решены), `docs/06-data-model.md`,
  `docs/10-ui-flows.md`, `docs/14-roadmap.md`,
  `docs/specs/S-012-narrowing-and-subtree-focus.md` (раздел «Amendments» —
  FR-6/FR-8/FR-10 применены).

### Verification

- `./scripts/check.sh` — **SUCCESS**: 1070 JVM-тестов (io 225, parser 170,
  editor 120, emacs 99, logging 26, app 215 × 2 варианта сборки), 0 failures;
  Rust — 14 cargo-тестов; lint — 0 errors; `assembleDebug` — OK.
- **E2E на эмуляторе arm64 (API 35), новый флоу `50_narrow_edit.yaml`
  (narrow → edit → save):** PASS. Раннер дополнительно проверяет через adb,
  что правка попала в **исходный** `demo.org`, а дубликата `demo (1).org` нет.

## [M16] Удалён Kotlin-парсер: Rust-ядро — единственный источник модели (T-098) — сделано

### Removed

- `:core:parser`: `OrgParser`, `HeadlineParser`, `HeadlineSpec`, `PlanningParser`,
  `PropertyParser`, `BlockParsers` (`DrawerParser`/`SrcBlockParser`),
  `OrgLineClassifier`, `OrgLineType`, `FastPath` и их тесты. Отката на
  Kotlin больше нет (ADR-0017).
- `:app`: `FastPathHeadroomTest` и `FastPathHeadroomInstrumentedTest` (быстрый
  путь Kotlin больше не существует).

### Changed

- **Деградация без падения (NFR-14):** если `liborg_parser` недоступна,
  `OrgDocumentReader` использует `UnavailableOrgParserEngine` и бросает понятное
  `ParserUnavailableException` вместо `UnsatisfiedLinkError`; outline показывает
  строку `parser_unavailable`, журнал пишет `error.parser.native`.
- **Оракул семантики** — те же golden-снапшоты `.snap`: их воспроизводит
  cargo-тест и JVM-тест (`RustParserEngineTest` вместо паритета Rust↔Kotlin).
- `IncrementalReparseTest` проверяет инвариант `reparse == parse` через
  `RustOrgParserEngine.reparse` (`NativeOrgParser.parseToBlob` → `reparseToBlob`).
- `@Preview` outline собирает документ вручную — превью не зависят от нативного
  кода.
- JVM-тесты `:core:parser`, `:core:editor` и `:app` собирают host-библиотеку
  задачей `:core:parser:prepareRustParserHost` (`cargo build --release`); без
  cargo тесты честно пропускаются через `assumeTrue`. `scripts/check.sh` собирает
  host-библиотеку и пишет о пропуске явно.

### Fixed

- **Rust incremental reparse (порт из Kotlin):** граница окна теперь ищется по
  следующему **level-1** заголовку, а не по любому корню. Иначе level-2
  заголовок, бывший корнем старого документа, оставался корнем и после правки —
  нарушался инвариант `reparse == parse`. Добавлена регрессия в
  `rust/org-parser/tests/reparse_invariant.rs`.

## [M16] Сборка только под arm64-v8a (T-099) — сделано

### Changed

- **Один ABI вместо двух:** `:app` собирает только `arm64-v8a`
  (`emacsDistAbis`, `rustParserAbis`, ABI-splits). x86_64 удалён — решение
  владельца продукта (2026-11-11): современные телефоны и рабочий эмулятор
  проекта — arm64. Устройства x86_64/32-битные ARM не поддерживаются.
- `scripts/build-rust.sh` и `scripts/emacs-dist.py` по умолчанию собирают только
  `arm64-v8a`; другие ABI доступны только явным `--abi`.
- `app/emacs-dist/packages.tsv`: строки x86_64 оставлены как история пинов
  (sha256), но не используются при сборке.
- Закрыт **OQ-028** («покрытие ABI нативной библиотеки парсера»): в релизе нет
  устройств без `liborg_parser.so`. Поправки в ADR-0012 (Amendments §5) и
  ADR-0017.

## [M16] Решения по разбору и Emacs-sidecar (ADR-0017, S-016) — решение; код T-098 выше

### Decision

- **Rust-ядро — единственный парсер Org.** Kotlin-парсер (`:core:parser`: `OrgParser`,
  `HeadlineParser`, `PlanningParser`, `PropertyParser`, `DrawerParser`,
  `SrcBlockParser`, `FastPath`) удаляется; Rust (`rust/org-parser`) остаётся
  единственным источником модели `OrgDocument`. Отката на Kotlin-парсер больше
  нет ⇒ NFR-14 в новой редакции: приложение не падает и не теряет данные, но
  функции, построенные на модели, при недоступности `liborg_parser.so`
  отключаются с явным сообщением (`error.parser.native`).
- **Emacs остаётся в APK** (вопрос OQ-025 закрыт): Rust-ядро — модель приложения
  v1 + tree-sitter, а не Emacs-семантика; не покрыты произвольные `org-query`,
  `org-capture` с target'ами, refile по правилам Emacs, export, пользовательские
  `#+TODO:`/`#+SEQ_TODO`. Измеренная цена решения: Emacs — 35.2 МБ из 42.5 МБ
  debug-APK (arm64) (13.8 МБ `.so` + 22.0 МБ `emacs-31.1-3-data.zip`); release-APK
  arm64 — 37.8 МБ.
- **Правило выбора движка** (ADR-0017 §4) обязательно для каждой новой Org-фичи:
  Rust/нативно — если семантика описана в модели v1 и операция обязана работать
  без движка; Emacs-sidecar — если нужны правила Emacs или побочные эффекты по
  правилам Emacs.
- **Спека S-016** (`draft`, propose): «хвост» Org-семантики через sidecar —
  read-only (agenda по org-query, `outline/query`) и отдельным этапом write-path
  (capture/refile/export) с протоколом записи и митигацией рисков R1–R10 из T-067.

### Documentation

- **ADR-0017** (accepted) — Rust как единственный парсер, Emacs как «хвост».
- **S-016** (draft/propose) — реализация «хвоста» через Emacs-sidecar.
- Исправлена нумерация открытых вопросов: OQ-021/OQ-022 были заняты (M14:
  прогрессивный разбор, прогрев парсера) — вопросы S-015 перенумерованы:
  OQ-021 → **OQ-024** (формат кэша), OQ-022 → **OQ-025** (снимать ли Emacs из
  APK — решено: остаётся), OQ-023 → **OQ-026** (tokio — нет). Поправлены ссылки в
  S-015 §14, ADR-0016 (§5, §7 + раздел Amendments), T-087/T-088/T-089, STATE.md;
  зарегистрированы новые **OQ-027** (судьба Kotlin-парсера — удаляется),
  **OQ-028** (покрытие ABI нативной библиотеки парсера — открыт),
  **OQ-029** (приемлемый экспорт Emacs — открыт).
- Обновлены `docs/05-architecture.md`, `docs/08-local-org-parser.md`,
  `docs/09-emacs-bridge.md`, `docs/DECISIONS.md`, `docs/STATE.md`, `docs/BACKLOG.md`.

## [M15] Rust-ядро разбора Org (S-015, ADR-0016) — в работе

### Added

- **Rust-ядро парсера** (`rust/org-parser`, этапы 0–5): разбор Org-документа
  переводится на Rust — то самое узкое место, где ART тратил 495–1 957 мс на
  файле из 10 831 строки (T-077). Ядро состоит из двух частей (ADR-0016 §2):
  - **`scanner`** — порт построчных правил v1 из `:core:parser`: источник истины
    для семантики (TODO-ключевые слова, приоритет `[#A]` в обеих позициях, теги
    с Unicode, planning без учёта регистра, `:PROPERTIES:`, непрозрачные
    drawer/src-блоки, незакрытые блоки, BOM/CRLF);
  - **`syntax`** — вендорная грамматика `tree-sitter-org` (MIT): структура и
    база для инкрементального перепарсинга (этап 6), слой `mapping` сверяет
    дерево со сканером и репортит расхождения как диагностику.
  - **Оракул миграции:** Rust-ядро воспроизводит все 7 golden-снапшотов
    Kotlin-парсера **побайтово** (cargo-тест) и ту же модель на всех 11
    фикстурах (`RustParserParityTest`). Расхождение = дефект.
- **Мост Kotlin↔Rust**: интерфейс описан в UniFFI (`api.rs`), транспорт — JNI
  (`jni.rs`): один вызов → один bincode-блоб плоского документа
  (fixed-width LE, формат закреплён тестом). Kotlin-биндинги UniFFI (JNA) на
  Android не используются — ADR-0016 §4. Kotlin-сторона: `NativeOrgParser`,
  `FlatDocumentCodec`, `OrgParserEngine` (rust/kotlin) и
  `OrgDocumentReader.engine` — **Rust когда библиотека загрузилась и отвечает,
  иначе автоматический откат на Kotlin-парсер** (NFR-14, проба при старте).
- **Сборка и упаковка**: `scripts/build-rust.sh` (host + NDK: arm64-v8a,
  x86_64, ~531/570 КБ на ABI), Gradle-задача `prepareRustParser` кладёт
  `liborg_parser.so` в APK (`-PskipRustParser=true` — собрать без Rust).
  APK: 44.00 → 44.42 MB (arm64), 44.25 → 44.69 MB (x86_64).
- **Прогрев и диагностика**: `ParserWarmUp` греет активный движок и
  Kotlin-запасной; в журнал пишутся `lifecycle.parser.engine`
  (engine=kotlin|rust) и `error.parser.native`.
- **Кэш разбора (в ядре)**: `cache.rs` — bincode-кэш с версией формата и
  хэшем содержимого; подключение в приложении — этап 6 (T-087).
- **Инкрементальный разбор + кэш в приложении** (T-087): `reparse.rs` — порт
  level-1-окна из `OrgParser.reparse`, инвариант `reparse == parse` (все
  фикстуры + случайные правки); JNI `nativeReparse`. Кэш
  `nativeParseCached` + `RustParseCache` подключён в
  `MirrorOutlineDocumentRepository` (`cacheDir/parser-cache`, ключ — SHA-256
  содержимого).
- **Синтаксические факты** (T-084/T-085): таблицы, списки и экспортные ключевые
  слова из CST — отдельным API `nativeSyntaxFacts`/UniFFI `syntax_facts`, без
  утяжеления горячего пути; фикстура `tables-and-lists.org`.
- **Роль Emacs-sidecar закрыта нативно** (T-088): agenda/outline/поиск/индекс
  парсят через Rust-движок; синк/конфликты — существующая стратегия `:core:io`;
  sidecar остаётся опциональным (ADR-0005), удаление — OQ-022.
- **`scripts/check.sh`** теперь первым шагом запускает `cargo test`
  (пропуск без cargo — не провал).

### Тесты

- Rust: 13 (golden-паритет 2, wire 4, reparse-инвариант 3, facts 3, сканер 1).
- JVM: parser 224 (+кэш/reparse/facts паритет), app unit 188 — 0 failures.
- Замеры на эмуляторе (T-089): разбор `home.org` 28–31 → **7–8 мс** тёплый
  (×3.5–4.4), кэш 8 → 5 мс, `engine=rust` в журнале; откат на Kotlin при
  недоступной библиотеке проверен живьём.

### Fixed

- **Загрузка нативной библиотеки на Android:** C++-сканер грамматики линковался
  с динамическим `libc++_shared.so`, которого нет в APK — `dlopen` падал.
  Теперь на Android C++-рантайм линкуется статически (`c++_static` + `c++abi`),
  `liborg_parser.so` самодостаточен (~1.2 МБ на ABI).

## [M14] Производительность: «не тормозить» — цель продукта (ADR-0014) — в работе

### Added

- **Быстрый путь разбора** (T-078, [S-014](docs/specs/S-014-fast-outline-open.md)):
  парсер больше не зовёт все парсеры на каждой строке. Строка классифицируется по
  **первому непробельному символу**, и зовётся только тот парсер, который может
  сработать: `*` → заголовок, `#+` → src-блок, `:` → drawer, `SCHEDULED:`/`DEADLINE:`/
  `CLOSED:` → planning, иначе — обычный текст **без единого вызова парсера**. Тот же
  дешёвый отбор применён к проверкам закрытия блоков (`isClose`) в режимах
  SRC/DRAWER/PROPERTIES.
  - Сравнение planning-ключей — ручное и **регистронезависимое**: `scheduled:` — такая же
    валидная planning-строка, как и до ускорения (ADR-0015, риск «сломать разбор»).
  - Набор «пробельных» символов совпадает с `\s` регулярных выражений; BOM в начале
    строки по-прежнему пропускается.
  - **Инвариант «быстрый путь == полный путь»** (S-014 AC-1): документ разбирается
    дважды — быстрым путём и «полным» (как до T-078) — и результаты обязаны совпасть.
    Проверено на 11 фикстурах, на 2 000 fuzz-документах и на реальном файле
    `home.org` (10 831 строка). **Снапшоты разбора не изменились.**
  - Замеры «до/после» на **одном** эмуляторе (arm64-v8a, API 35; «до» — APK из
    коммита до T-078): разбор `home.org` **67 → 27 мс** тёплый и **100 → 55 мс**
    холодный (×2); открытие файла в приложении (`perf.outline.load`) **124–132 →
    71–78 мс**. E2E-флоу на эмуляторе: 5/5 PASS.
- **Прогрев парсера в фоне** (T-079): при старте приложения в фоне разбирается
  маленький **синтетический** документ (`ParserWarmUp`) — загрузка классов парсера и
  прогрев ART происходят до того, как пользователь откроет свой файл. Работа идёт вне
  main thread и вне пути UI, пользовательских данных не касается; длительность
  пишется в журнал диагностики как `perf.parser.warmup` (13–20 мс, виден на экране
  «Диагностика»).
- **Спека S-014 принята** ([docs/specs/S-014-fast-outline-open.md](docs/specs/S-014-fast-outline-open.md),
  `accepted` → `implemented`) + решение [ADR-0015](docs/adr/0015-fast-org-parse.md): ускорение открытия
  файла — узкого места, найденного замерами T-077.
  Разбор кода показал причину: на каждую строку парсер запускает ≈ 4 регулярки
  (`SrcBlockParser.parseOpen`, `DrawerParser.openName`, `DrawerParser.isClose`,
  `PlanningParser.parse`), почти все — впустую (~40 000 regex-вызовов на файл в
  10 831 строку). **Проба headroom на ART** (`FastPathHeadroomInstrumentedTest`):
  эти «слепые» вызовы — **75–80% времени разбора** (153–157 мс из 166–228 мс); с
  дешёвой диспетчеризацией по первому символу — 30–39 мс, то есть **×3–5**. Вторая
  составляющая холодного разбора (495–1 957 мс против 166–228 мс тёплого) — class
  loading и прогрев ART. Варианты: **A** — быстрый путь по первому символу строки +
  ленивые позиции; **F** — прогрев парсера в фоне при старте; **B** — кэш разбора в
  зеркале с инвалидацией по fingerprint (повторное открытие ≤ 50 мс); **D** —
  прогрессивный разбор, если нужен «первый экран». **C** (outline из индекса Room) и
  **E** (предразбор в фоне) отложены: две модели данных и лишняя фоновая нагрузка.
  Рекомендация — A → F → B, при нехватке — D.
- **Решение (ADR-0015):** **в объёме** — A (быстрый путь: отбраковка по первому символу
  строки, регистронезависимые префиксные проверки) и F (прогрев парсера в фоне при
  старте); **отложено с критериями пересмотра** — B (кэш разбора) и D (прогрессивный
  разбор); **отклонено** — C (outline из Room), E (предразбор в фоне), ленивые позиции.
  Важно: planning-ключи распознаются **без учёта регистра**, поэтому отбор по «первой
  букве A–Z» недопустим — сравнение префиксов тоже регистронезависимое.
  Задачи: T-078 (быстрый путь), T-079 (прогрев), T-080 (замеры и закрытие).
- **Пробы:** `FastPathHeadroomTest` (JVM) и `FastPathHeadroomInstrumentedTest`
  (эмулятор) — измеряют долю «слепых» regex-вызовов до/после оптимизации; основание
  для оценок в S-014 и готовый инструмент для T-078.
- **OQ-019…OQ-021** ([docs/OPEN-QUESTIONS.md](docs/OPEN-QUESTIONS.md)): формат кэша и
  версии, нужен ли кэш, нужен ли прогрессивный разбор — дефолты выбраны, решения ждут
  ADR-0015.

- **Цель продукта №1** ([docs/00-vision.md](docs/00-vision.md)): «не тормозить» —
  отклик ≤ 100 мс, открытие файла ≤ 300 мс, 60 fps, ни одна операция на main thread
  дольше кадра. Цель ограничивает архитектурные решения и проверяется автоматически.
- **Требования NFR-08…NFR-13** ([docs/04-requirements.md](docs/04-requirements.md)):
  бюджеты отзывчивости, измерение каждой горячей операции (`perf.*`), автоматические
  gates (JVM-проба на реальном `.org`-файле + E2E-флоу на эмуляторе). Функция считается
  готовой, только если её горячие пути измерены и укладываются в бюджет.
- **ADR-0014** «Производительность как цель проекта — бюджеты, замеры, gates»: бюджеты
  → требования; эталон — реальное устройство (эмулятор занижает скорость в десятки
  раз и показывает «где», а не «сколько»); регрессия производительности блокирует
  коммит так же, как красный тест.
- **План M14** ([docs/14-roadmap.md](docs/14-roadmap.md)): узкое место зафиксировано
  (разбор на ART — 495–1 957 мс на эмуляторе против 12–31 мс на JVM); кандидаты —
  ленивый/фоновый разбор, кэш разбора в зеркале, предразбор при синке; требуется спека
  S-014 → задачи T-078….
- **OQ-018** ([docs/OPEN-QUESTIONS.md](docs/OPEN-QUESTIONS.md)): реалистичный бюджет
  открытия файла и как ускорить разбор; дефолт — не ухудшать бюджет молча, нужны
  замеры на реальном устройстве.

## [M13] Диагностика: журнал событий и счётчики производительности (S-013) — завершён

### Added

- T-072: новый чистый JVM-модуль `:core:logging` — `LogRecord` (событие/тайминг/счётчик),
  `EventKind`/`TimingOutcome`, `LogSink`, `PerformanceCounters` (count/total/min/max/average),
  `EventLog` (фасад: `event`/`counter`/`measure`/`measureSuspend`, кольцо последних 500
  записей, потокобезопасен), `LogFormatter` (одна строка на запись). Замер всегда пишет
  запись (при ошибке — `outcome=failure`), ошибки sink'ов гасятся, `CancellationException`
  пробрасывается. +26 JVM-тестов (`:core:logging`).
- T-073: Android-обвязка — `AppLog` (process-wide реестр журнала), `LogcatSink`
  (теги `AndromacsEvent`/`AndromacsPerf`/`AndromacsCount`; операция ≥ 500 мс — warning),
  `FileLogSink` (`getExternalFilesDir(null)/diagnostics.log`, ротация по 512 КБ, запись в
  фоне — UI-поток не ждёт диск), установка журнала в `AndromacsApplication`; экран
  «Настройки → Диагностика» (`DiagnosticsViewModel` + `DiagnosticsScreen`): агрегаты по
  суммарному времени, последние события, «Скопировать отчёт», «Очистить», путь к файлу.
  +13 unit-тестов `:app`.
- T-074: инструментация приложения — переходы `nav.*` (один record на смену экрана),
  нажатия `ui.*` (все экраны), тайминги `perf.*` (14 операций: `folder.scan`,
  `folder.sync`, `mirror.sync`, `index.pass`, `outline.load`, `outline.query`,
  `editor.load`, `editor.save`, `capture.save`, `capture.template.save`, `refile.move`,
  `properties.save`, `search.query`, `agenda.query`), `lifecycle.app.*` и `error.*`.
  В журнал попадают только технические атрибуты (путь в зеркале, строка, тег, режим) —
  без содержимого заметок. +5 unit-тестов `:app`.
- T-075: закрытие M13 — регресс `./scripts/check.sh` SUCCESS (Android SDK 36), тесты
  **996** (io 219, parser 196, editor 92, emacs 99, logging 26, app 364), 0 failures,
  `lint` и `assembleDebug` — SUCCESS; S-013 → implemented; ADR-0013, `docs/11-performance.md`
  (раздел «Диагностика»), `docs/05-architecture.md` (модуль `:core:logging`), DECISIONS,
  STATE/BACKLOG.
- T-076: E2E на эмуляторе через **Maestro** (подход соседнего проекта `zaluka`: ассерты
  по accessibility-дереву, без распознавания скриншотов) — `.maestro/00_setup_folder.yaml`
  (выбор папки через системный SAF-пикер), `10_diagnostics.yaml` (экран «Диагностика»:
  агрегаты `perf.*`, события `nav.*`/`ui.*`, копирование отчёта, очистка),
  `20_navigation.yaml` (переходы как `nav.*`), `30_outline.yaml` (открытие файла и замер
  `perf.outline.load`); раннер `.maestro/run.sh` (сборка → эмулятор → фикстуры → APK →
  `pm clear` → флоу → артефакты → остановка эмулятора). Все 4 флоу — PASS на эмуляторе
  arm64-v8a (API 35); раздел «E2E на эмуляторе (Maestro)» в docs/13-testing-strategy.md.
- T-077: проба производительности на **реальном** пользовательском `.org`-файле
  (`home.org`: 412 KiB, 10 831 строка, 1 005 заголовков, уровни 1–7) — JVM-проба
  `HomeOrgPerfTest` (чтение, SHA-256, разбор, классификация строк, outline
  flatten/collapse/narrow, инкрементальный переразбор, буфер редактора — 11 замеров
  через тот же `EventLog`, что и приложение) и E2E-флоу `40_perf_home_org.yaml`.
  Дробление `perf.outline.load` на `perf.outline.read` и `perf.outline.parse` плюс
  тайминги folding/сужения — теперь видно, что тормозит. Вывод: на эмуляторе узкое
  место — разбор (495–1 957 мс против 12–31 мс на JVM), чтение 9–13 мс, представление
  дерева 0–3 мс. Персональный файл в git не попадает, пробы сами пропускаются без
  него.

### Fixed

- `fix(test)`: androidTest-исходники перестали компилироваться с Compose UI test 1.10 —
  `assertDoesNotExist` заменён на `assertIsNotDisplayed`, в вызовы `OutlineScreen` добавлен
  `onBack = {}` (иначе `assembleDebugAndroidTest` падал).
- `fix(diagnostics)`: экран «Диагностика» обновляет список после «Скопировать отчёт» —
  записанное событие было видно только после ручного «Обновить».

## [M12] Narrowing и фокус на поддереве в outline (S-012) — завершён

### Added

- T-069: чистая модель narrowing/фокуса в `:core:parser` — `OutlineFilter`
  (TODO-ключевые слова, теги, приоритет, текст; AND между группами критериев,
  OR внутри группы; TODO/теги/приоритет — точно, текст — регистронезависимо) и
  `OutlineNarrowing` (`filter` + `focusStartLine`) с чистой функцией `narrow(roots)`:
  фокус оставляет поддерево заголовка, фильтр оставляет совпавшие заголовки и их
  предков (`org-sparse-tree`) и скрывает несовпавшие ветки; порядок и вложенность
  сохраняются, дерево не мутируется. +20 JVM-тестов (`:core:parser` 176 → 196).
- T-070: UI-сужение outline (S-012): `OutlineViewModel.narrowing` с операциями
  `setFilter`/`focusTo`/`toggleFocus`/`focusToStartLine`/`clearNarrowing`,
  сброс при перезагрузке и авто-фокус по `initialStartLine` (строка не-заголовка
  фокуса не включает); на экране — пункт «Сузить…» с диалогом (чипы TODO-слов и
  тегов из документа, приоритет A/B/C, текст), баннер активного сужения с
  «Показать весь файл», «Фокус на поддереве» в контекстном меню строки,
  «Ничего не найдено» + «Сбросить»; сужение применяется до folding, ключи строк
  остаются `startLine`. Тесты `:app`: 9 новых unit-кейсов ViewModel.
- T-071: закрытие M12 — регресс `./scripts/check.sh` SUCCESS (Android SDK 36),
  тесты **934** (io 219, parser 196, editor 92, emacs 99, app 328), 0 failures,
  `lint` и `assembleDebug` — SUCCESS; S-012 → implemented; OQ-017 (персистентность
  сужения — дефолт «в памяти», как folding).

## [M11] Семантические методы движка (S-011) — завершён

### Added

- S-011 accepted → **implemented** (уточнения в §12: query — org MATCH, источник —
  обход зеркала, DEADLINE > SCHEDULED, лимиты); OQ-016 закрыт; задачи
  T-062…T-068.
- T-062: `agenda/build` в `andromacs-bridge.el` — обход зеркала (корень по
  `state.tsv`), `org-map-entries` по MATCH, пустой query = активные TODO
  (TODO/NEXT/WAITING, кроме DONE); entries `{path,startLine,title,date,todo}`,
  ISO-даты, DEADLINE важнее SCHEDULED (в т.ч. разные строки planning-блока),
  хвостовой `[#A]` срезается, UTF-8 пути/заголовки.
- T-062: self-test моста `emacs/tests/andromacs-bridge-self-test.el` (36 проверок:
  golden fixtures, кириллица, лимиты, traversal/absolute/missing/unknown/битый
  JSON) + раннер `scripts/emacs-bridge-selftest.sh` (adb/run-as, реальный
  `libemacs.so`).
- T-063: таймаут agenda 1 s → **3 s** (`EmacsClientConfig.agendaTimeout`);
  лимит 2000 entries и 60 000 байт на ответ; аддитивное поле `truncated` в
  `AgendaBuildResult`/`OutlineQueryResult`, пометка в agenda UI.
- T-064: `file/index` (org-индекс в памяти, `{indexed,elapsedMs}`) и
  `file/changed` (`{ok}`) — `MirrorToEngineSync` больше не получает `-32601`;
  `EmacsMirrorIndexer` возвращает outcome, `AppContainer` логирует
  `mirror reconciled (sync|save): file/index=N file/changed=M`; `status`
  отдаёт `indexedFiles`.
- T-065/T-066: `outline/query` (items `{startLine,level,title}`, MATCH, индекс с
  проверкой mtime) + UI: пункт «Emacs-запрос…» в меню outline, диалог с
  результатами и переходом к строке, сообщения (недоступен/ошибка/пусто/
  усечение). Документ остаётся нативным (ADR-0005).
- T-067: spike write-path (`capture/run`/`refile/run`) — анализ рисков R1–R10
  (рассинхрон зеркало↔SAF, отсутствие CAS-полей, неатомарность refile,
  конфликты, петли, крэш) и рекомендация M12 «движок считает — приложение
  пишет» (`capture/render`/`refile/plan`); кода записи нет.

### Fixed

- `fix(emacs)`: мост не обновлялся при апдейте приложения (данные штампуются по
  версии дистрибутива) — `BundledEmacsInstaller` теперь перезаписывает
  `andromacs-bridge.el` из ассета при каждом включении движка.
- `fix(emacs)`: `outline/query`/`file/index` на отсутствующем файле могли
  подвесить batch-сессию (Emacs спрашивал «создать файл?») — теперь `-32602`
  без промпта (найдено self-тестом).

### Notes

- Тесты: **896**, 0 failures (io 219, parser 176, editor 92, emacs 99, app 310);
  `scripts/check.sh` — SUCCESS.
- APK: 43.97 → **44.00 MB** (arm64-v8a), 44.22 → 44.25 MB (x86_64) — +30 KB.
- E2E (эмулятор arm64): «Agenda: Emacs» с записями движка;
  `file/index=3`, `file/changed=1`; outline-запрос `LEVEL=2`;
  fallback «нативная · Emacs не ответил» после kill движка.
- Не проверено: instrumented-тесты UI-диалога, x86_64-запуск; query — org MATCH
  (без произвольного org-agenda-командного языка); пагинация не реализована.

## [M10] Встроенный движок Emacs (S-010, ADR-0012) — завершён

### Added

- ADR-0012 → **accepted** (Amendments: Termux `emacs` 31.1-3, замыкание `.so`,
  `DT_RUNPATH=$ORIGIN`, zip-ассет lisp, ABI-split, GPLv3-пакет); DECISIONS,
  OQ-001 закрыт (внешняя команда остаётся override); спека
  [S-010](docs/specs/S-010-bundled-emacs-engine.md); задачи T-057…T-061.
- T-058: `scripts/emacs-dist.py` — скачивание пиннутых Termux-пакетов в
  `~/.gradle/caches/emacs-dist/`, проверка sha256/size, разбор `.deb`,
  ELF `DT_NEEDED`-замыкание, нормализация имён в `lib*.so`, перезапись
  `DT_RUNPATH` → `$ORIGIN` и `DT_NEEDED`, `jniLibs/<abi>/libemacs.so` +
  19 библиотек, `assets/emacs/emacs-31.1-3-data.zip` (lisp + `etc/{DOC,themes,
  charsets,schema}`, без `.el.gz` при наличии `.elc` и без GUI-ассетов),
  идемпотентность (`up to date`), `--offline`/`--force`.
- T-058: `app/emacs-dist/packages.tsv` (20 пакетов × 2 ABI, URL/версия/sha256/
  size), `MANIFEST.md` (провенанс, NOTICE, offer of source),
  `COPYING-GPL-3.0.txt`. В репозитории нет чужих бинарников.
- T-058: Gradle — `prepareEmacsDist`, `srcDir` для jniLibs/assets, ABI-splits
  `arm64-v8a`+`x86_64`, `jniLibs.useLegacyPackaging = true` (нужно для exec из
  `nativeLibraryDir`), `noCompress += "zip"`, `buildConfigField`
  `EMACS_DIST_VERSION`/`EMACS_DIST_BUNDLED`, `-PskipEmacsDist`/`-PemacsDistOffline`,
  `emacsDist` в Version Catalog.
- T-059: `:core:emacs` — `BundledEmacs`/`BundledEmacsInstall`/`BundledEmacsStatus`
  (резолв `nativeLibraryDir/libemacs.so` + `filesDir/emacs/<version>`, argv
  `-Q --batch -l <bridge>`, env `EMACSLOADPATH`/`EMACSDATA`),
  `EmacsEngineConfig.bundled`, ветка встроенного запуска в `EmacsEngineFactory`
  (пустая команда → встроенный, валидная → внешний, невалидная явная → Noop),
  `EMACSLOADPATH`/`EMACSDATA` в whitelist `ProcessSpecBuilder`.
- T-059: `:app` — `BundledEmacsInstaller` (zip → `filesDir/emacs/<version>` со
  штампом версии, zip-slip-защита, IO + `Mutex`), wiring в `AppContainer`
  (распаковка при включении, `hello` с `DEFAULT_TIMEOUT`, логи `AndromacsEmacs`),
  настройки: строка режима «встроенный Emacs 31.1-3 / внешняя команда»,
  сохранение с пустым полем, честное сообщение для сборки без движка, подсказка.
- T-060: `app/src/main/assets/emacs/andromacs-bridge.el` (GPL-3.0-or-later) —
  NDJSON JSON-RPC 2.0: `hello`, `status`, `cancel`, `shutdown`; `-32601` на
  остальные методы, `-32700` на битый JSON, `-32603` на внутреннюю ошибку;
  stdin через `(read-string "")`, вывод через `send-string-to-terminal`
  (flush), stderr — только диагностика.
- T-061: E2E на эмуляторе arm64 (API 35): включение флага, распаковка (1.2 с
  впервые, 1–12 мс далее), процесс `libemacs.so` под uid приложения, logcat
  `emacs engine ready: GNU Emacs 31.1 / andromacs-bridge 1 (protocol 1)`,
  настройки «Режим: встроенный Emacs 31.1-3», «Emacs-движок: доступен».

### Fixed

- `fix(emacs)`: `ProcessBuilder.Redirect.DISCARD` отсутствует в Android
  (`NoSuchFieldError` → падение приложения при включении движка). `JvmProcessLauncher`
  теперь дренирует stderr в daemon-поток (`LaunchedEmacsProcess.stderrTail`), а
  `EmacsEngineFactory` ловит `Throwable` (кроме `VirtualMachineError`).
- `fix(emacs)`: `EmacsEngineClient` отправлял `JsonRpcCodec.encodeNdjson` (с `\n`)
  в `StdioEmacsTransport`, который сам добавляет LF → `IllegalArgumentException`,
  реальный процесс был недостижим. Теперь `encodeRequest` + регресс-тест.
- `fix(settings)`: один `hello` на инстанс движка; версии не перетираются при
  повторной эмиссии того же движка; availability заменённого движка игнорируется;
  валидация команды — только для включённого движка.
- `fix(test)`: `CaptureViewModelTest` (JUnit-порядок аргументов, `inner class`) и
  `ManifestSmokeTest` (нет INTERNET/dangerous; нормальные разрешения WorkManager
  зафиксированы) — `:app` unit-тесты впервые компилируются и проходят.
- `fix(ui)`: lint-ошибки `LocalContextGetResourceValueCall` в `OutlineScreen`
  (строки вынесены в композицию) — `./gradlew lint` и `check.sh` зелёные.

### Notes

- Размер: debug-APK **14.3 MB → 43.97 MB** (arm64-v8a), 44.22 MB (x86_64);
  `assets/emacs/emacs-31.1-3-data.zip` ≈22.5 MB, jniLibs ≈13.5 MB на ABI,
  распакованные данные ≈85 MB.
- Тесты: **885** (io 219, parser 176, editor 92, emacs 96, app 302), 0 failures;
  `scripts/check.sh` — SUCCESS (test + lint + assembleDebug).
- Непроверено: запуск x86_64-бинарника (нет x86_64-эмулятора), юридический разбор
  GPLv3 до публичного релиза, instrumented-тесты и ручной прогон экранов с
  включённым движком (мост пока отвечает `-32601` на методы кроме hello/status —
  приложение использует нативный путь).

## [M9] Advanced Org features (завершён; Android/UI не проверены — нет SDK)

### Added

- S-009 (accepted): refile, properties editor, clocking, links, capture-шаблоны,
  фильтры agenda/custom query; движок опционален (ADR-0005), без сети (ADR-0010).
- Задачи T-050…T-056 (docs/tasks + BACKLOG); открытые вопросы OQ-013/OQ-014.
- T-050: `RefileEngine` (`:core:editor`) — перенос поддерева между файлами/same-file,
  сдвиг уровней на `target.level + 1` (корень → 1), CRLF/BOM/final-newline, пустые
  строки без дублей; отказы self/descendant/invalid.
- T-050: `SavePipeline.preflight` + `RefileCommit` (`:core:io`) — preflight обоих
  файлов (конфликт → ничего не записано), запись source→target, rollback source при
  ошибке target.
- T-050: `MirrorRefileRepository`, `SafSavePipeline.refile` (общий mutex, проверка
  manifest↔зеркало, уведомление движка/индекса), `feature.refile` (выбор файла/
  заголовка/корня, подтверждение/ошибки) и «Перенести…» по долгому тапу в outline.
- T-050: +17 JVM-тестов (`RefileEngineTest` 10 — editor 51, `RefileCommitTest` 7 —
  io 207); `:app` VM/UI-тесты написаны, но не запускались (нет SDK).
- T-051: `PropertiesEditor` (`:core:editor`) — read/set/remove/clear drawer'а
  `:PROPERTIES:`: порядок «заголовок → planning → drawer», канонические строки,
  idempotent set, удаление последнего свойства вместе с drawer'ом, валидация ключей,
  CRLF/BOM/final-newline.
- T-051: `MirrorPropertiesRepository` (снапшот + manifest-проверка, diff, один
  `SafSavePipeline.save`, `MIRROR_STALE`/конфликты как ошибки), `feature.properties`
  (VM/экран ключ-значение, live-валидация), вход «Свойства…» из outline и reload
  outline после сохранения.
- T-051: +16 JVM-тестов (`PropertiesEditorTest`; editor 67); `:app` VM/UI-тесты
  написаны, но не запускались (нет SDK).
- T-052: `ClockEngine` (`:core:editor`) — `CLOCK:`-строки в `:LOGBOOK:` (создание
  после planning/PROPERTIES), один активный clock на файл, закрытие `--HH:MM` в тот же
  день и полным timestamp через полночь, `totalTime` по закрытым интервалам поддерева,
  Org-формат с английскими днями.
- T-052: `MirrorClockRepository` (manifest-проверка, один файл через `SafSavePipeline`,
  инжектируемое время), `OutlineViewModel` (`clockTotals`/`clockFailure`, clockIn/out,
  reload) и меню «Начать/Остановить отсчёт» + строка «Время: …» в outline.
- T-052: +14 JVM-тестов (`ClockEngineTest`; editor 81); `:app` VM/UI-тесты написаны,
  но не запускались (нет SDK).
- T-053: `OrgLinkParser`/`OrgLink` (`:core:parser`) — `[[target][description]]`, схемы,
  позиции, malformed/вложенные скобки как текст.
- T-053: `LinkResolver` (`:core:io`) — относительные file-ссылки с нормализацией
  `.`/`..` только внутри зеркала, отказ absolute/`~`/`\`/выхода за корень, `::NN` →
  0-based, `::*Heading`, internal/bare, `id:` unsupported (OQ-015), external не
  открывается (ADR-0010). `:core:io` зависит от `:core:parser`.
- T-053: кликабельные ссылки в заголовках outline (LinkAnnotation), переход к файлу/строке,
  скролл к заголовку в текущем файле, диалог внешней ссылки с копированием, сообщения для
  `id:`/битых/ненайденных.
- T-053: +21 JVM-тест (`OrgLinkParserTest` 10 — parser 167, `LinkResolverTest` 11 —
  io 218); `:app` VM/UI-тесты написаны, но не запускались (нет SDK).
- T-054: `CaptureTemplate`/`CaptureTemplates` (`:core:editor`) — рендеринг `%t/%T/%U/%?/%%`,
  валидация (target/имя/заголовок/теги), встроенный inbox, fallback заголовка;
  `CaptureFormat.appendEntry`; ручной JSON-кодек шаблонов (толерантный decode).
- T-054: `CapturePipeline(createIfMissing = false)` для custom-шаблонов (ошибка вместо
  создания файла); `CaptureTemplateRepository` + DataStore (`capture_templates`),
  `SafSavePipeline.captureTemplate` (рендер → save pipeline, index/engine notify).
- T-054: чипы шаблонов в capture, менеджер шаблонов (CRUD/валидация) и вход из настроек;
  движковый `capture/run` не используется (нативный путь).
- T-054: +12 JVM-тестов (`CaptureTemplateTest` 11 — editor 92, `CapturePipelineTest` +1 —
  io 219); `:app` VM/DataStore/UI-тесты написаны, но не запускались (нет SDK).
- T-055: `AgendaEntry.tags` + `TagJsonCodec.decode`, `AgendaFilter`/`AgendaFilters`
  (TODO/теги: OR внутри, AND между; пустой = M6; available-списки) в `:core:parser`.
- T-055: `EmacsAgendaSource.loadQuery` — org-query как есть, только `query` в запросе,
  AVAILABLE+freshness-гейт; `AgendaViewModel.runQuery` с сообщениями
  `ENGINE_REQUIRED/UNAVAILABLE/MIRROR_STALE/QUERY_FAILED`, нативный список сохраняется;
  тег-фильтр принудительно нативный (движок не возвращает теги).
- T-055: чипы TODO/тегов, «Сбросить фильтры», поле Org-запроса/«Выполнить»/«Сбросить
  запрос» в agenda.
- T-055: +11 JVM-тестов (`AgendaFilterTest` 9 — parser 176, `EmacsAgendaTest` +2 —
  emacs 86); `:app` VM/UI-тесты написаны, но не запускались (нет SDK).
- T-056: финальный регресс — `check.sh` SUCCESS, **573 JVM-теста** (io 219, parser 176,
  editor 92, emacs 86), 0 failures; `gradlew tasks` конфигурируется без SDK.
- T-056: аудит навигации/DI/документации; `BackHandler` добавлен на Search/Agenda/
  Capture/Settings/Properties/Refile/CaptureTemplates (system back больше не закрывает
  Activity); убран дублирующий KDoc в `AppContainer`.
- T-056: закрытие M9/проекта — S-009 implemented, roadmap M9 ✅ с итоговой таблицей,
  STATE с чеклистом первого SDK-прогона, README обновлён. M10 не декомпозирован
  (проект закрыт по решению пользователя).

### Итог проекта (M0–M9)

- Реализованы: SAF-папка, приватное зеркало, парсер/outline, редактор с сохранением и
  конфликтами, индекс/поиск, agenda, опциональный Emacs-sidecar (протокол, транспорт,
  настройки, `agenda/build`, ревизии), refile, properties, clocking, links,
  capture-шаблоны, фильтры agenda/custom query.
- JVM-часть полностью протестирована (573 теста). Android-часть (`:app`, Compose, SAF,
  Room, WorkManager, реальный Emacs) **не компилировалась и не запускалась** — нет SDK;
  чеклист первого прогона — в [docs/STATE.md](docs/STATE.md).

## [M8] Optional Emacs sidecar integration (завершён; реальный Android/Emacs не проверены — нет SDK)

### Added

- T-045: `StdioEmacsTransport` (`:core:emacs`) — NDJSON over child stdin/stdout:
  send+flush, `readLine` LF/CRLF/empty lines, EOF/IOException → null, idempotent close;
  `cancelActive` no-op (closing stdin would stop the sidecar).
- T-045: `ProcessSpecBuilder` — literal argv list without shell, absolute executable,
  workingDir inside mirror root, absolute path arguments only mirror/whitelist, `~`/NUL
  rejected, environment whitelist.
- T-045: +11 JVM-тестов (`StdioEmacsTransportTest` 5, `ProcessSpecTest` 6; emacs 41).
  Unix-domain socket/Android launcher deferred — T-046; real process not exercised.

- T-046: DataStore-настройки `emacs_engine_enabled` (default `false`) и
  `emacs_engine_command` (default `null`) + `writeEmacsEngineEnabled`/
  `writeEmacsEngineCommand`; `FolderSettings` расширен полями.
- T-046: `EmacsEngineFactory`/`EmacsEngineProvider` (`:core:emacs`) — Noop при
  выключенном флаге, пустой/невалидной команде или ошибке запуска; иначе
  `EmacsEngineClient` + `StdioEmacsTransport`; `reconfigure` меняет движок и глушит
  старый; `ClosingEmacsEngine` закрывает процесс даже при неуспешном `shutdown`.
- T-046: `EmacsProcessLauncher` + `JvmProcessLauncher` — `ProcessBuilder(argv)` без
  shell, рабочая директория = mirror root, env whitelist, stderr `DISCARD`.
- T-046: `:app` wiring — ленивый `AppContainer.emacsEngineProvider`,
  `refreshEmacsEngine()` при старте приложения, `emacsEngines: StateFlow` в
  `MainActivity` (статус Files обновляется при подмене движка).
- T-046: +12 JVM-тестов (`EmacsEngineFactoryTest` 9, `JvmProcessLauncherTest` 3 на
  реальных `/bin/echo`, `/bin/cat`, `/usr/bin/env`; emacs 53). Тест DataStore-флагов
  в `:app` добавлен, но не запускался (нет SDK).

- T-047: `EmacsCommandValidator`/`EmacsCommandValidation` (`:core:emacs`) — команда
  только абсолютным путём; отклоняются `~`, shell-метасимволы, пробелы/аргументы, NUL,
  пустая строка; типизированные причины. Фабрика использует тот же валидатор.
- T-047: `EmacsEngineProvider.restart()` — пересоздание движка для retry.
- T-047: `feature.settings` — экран настроек Emacs-движка (`SettingsViewModel`,
  `SettingsScreen`, `SettingsRoute`): switch, поле пути с live-валидацией, сохранение
  через DataStore + `refreshEmacsEngine()`, availability/версии после `hello`,
  «Перезапустить»/«Остановить», объяснение при выключенном движке.
- T-047: вход из шапки Files (кнопка «Настройки», `files-settings`), Back → Files;
  новые строки ресурсов.
- T-047: +9 JVM-тестов (`EmacsCommandValidationTest` 8, provider restart 1; emacs 62);
  `:app` `SettingsViewModelTest` 7 и instrumented `SettingsScreenTest` 5 добавлены, но
  не запускались (нет SDK).

- T-048: `EmacsAgendaMapper` (`:core:emacs`) — `agenda/build` entries проецируются на
  `HeadlineIndexRow` и общий `AgendaSelector` (DONE-фильтр, даты, секции, сортировка,
  `path + startLine`); небезопасные пути отбрасываются.
- T-048: `EmacsAgendaSource`/`AgendaLoader` — движок только при AVAILABLE, жёсткий
  таймаут 1 с, native fallback при ошибке/таймауте с пометкой; payload только `query`.
- T-048: `AgendaViewModel`/`AgendaUiState` — `source` (`EMACS`/`NATIVE`) и
  `engineError`; строка «Agenda: Emacs/нативная»; `AppContainer.emacsAgendaSource`
  резолвит текущий движок.
- T-048: +12 JVM-тестов (`EmacsAgendaTest`; emacs 74). `:core:emacs` теперь зависит
  от `:core:parser` (внутренняя зависимость).

- T-049: `MirrorToEngineSync` (`:core:emacs`) — manifest-дифф `path → revision`:
  `file/index` для новых путей, `file/changed` для изменённых (без patch/range), без
  содержимого файлов; удаления не передаются (v1); события не накапливаются
  (`EngineUnavailable`), ошибка останавливает проход и резюмируется; `isFresh`.
- T-049: `EmacsAgendaSource` freshness-гейт — stale-зеркало не опрашивает движок,
  нативный agenda + «движок не синхронизирован».
- T-049: `:app` `EmacsMirrorIndexer` + хуки `SafMirrorSyncEngine.onSynced`/
  `SafSavePipeline.onMirrorChanged` (fire-and-forget), `hello`+reconcile при
  включении/рестарте движка.
- T-049: +10 JVM-тестов (`MirrorToEngineSyncTest` 8, agenda stale/fresh 2; emacs 84).

### Fixed

- `fix(files)`: несбалансированная `}` в шапке списка файлов (`FolderSetupScreen.kt`) —
  `:app` не компилировался; найдено при подготовке T-047.

### Notes

- M8 **закрыт** с оговоркой: проверены JVM-часть (протокол, транспорт, argv, фабрика,
  валидация, agenda-маппинг, ревизии) и код `:app`; реальный Android-процесс,
  Compose-экраны и настоящий Emacs-sidecar не проверялись — нет SDK/эмулятора (OQ-001).
- Удаления файлов протокол v1 движку не передаёт; known-карта ревизий живёт в памяти.

## [M7] Emacs bridge contract (завершён; Android/UI/реальный транспорт не проверены — нет SDK)

### Added

- T-041: новый чистый JVM-модуль `:core:emacs` (Kotlin 17, зависимость только `:core:io`;
  внешних зависимостей нет), подключён в `settings.gradle.kts` и `check.sh`.
- T-041: ручной JSON/NDJSON кодек, JSON-RPC 2.0 envelopes, typed calls/params/results
  для 11 методов; ошибки `-32700…-32004`; `MirrorPath` (traversal/absolute/`~`/NUL),
  payload guard 64 KiB/16 KiB и запрет content/body/text/bytes.
- T-041: 13 JVM-тестов (`JsonRpcCodecTest` 7, `ProtocolGuardTest` 6); `check.sh` гоняет
  `:core:emacs:test`.
- T-042: `EmacsEngine` + `EngineAvailability`/`EngineResult`, default timeout 10 s;
  `NoopEmacsEngine` (all `-32004`) и `FakeEmacsEngine` (FIFO success/error/timeout/
  unavailable, delay, shutdown). `kotlinx-coroutines-core` добавлен только в JVM-модуль.
- T-042: +6 JVM-тестов (`EmacsEngineTest`; emacs 19).
- T-043: `EmacsTransport`/`LineTransport`, `EmacsEngineClient` — очередь/busy, timeout,
  id matching, availability/recovery, backoff только idempotent, cancel/shutdown,
  typed result decoders. +11 JVM-тестов (`EmacsEngineClientTest`; emacs 30).
- T-044: `AppContainer.emacsEngine = NoopEmacsEngine`, `:app` зависит от `:core:emacs`;
  статус availability в шапке Files (`emacs-status`), M8 seam/точки; реальный
  транспорт/настройки/agenda-build — M8. App wiring/Compose **не проверялись**.
- M8 decomposition: T-045…T-049 (transport, feature flag, settings, agenda/build,
  mirror revisions) созданы, реализация не начата.

### Notes

- M7 — только контракт; реальный Emacs/транспорт — M8. JVM-часть зелёная:
  `:core:emacs` 30, `:core:io` 200, `:core:parser` 157, `:core:editor` 41.

## [M6] Simple agenda without Emacs (завершён; Android/Compose/Room не проверены — нет SDK)

### Added

- T-037: `AgendaDate`/`AgendaDateParser` (`:core/parser`) — ISO `YYYY-MM-DD`, active
  `<YYYY-MM-DD …>`, inactive `[...]`; weekday/time/repeater игнорируются, невалидные
  даты → `null`; DEADLINE > SCHEDULED, CLOSED не даёт дату.
- T-037: `AgendaEntry` + `AgendaEntryMapper` — title/file/line/todo/due + предикаты
  overdue/today/week с инъекцией `today` и exclusive `weekEnd` (+7 дней).
- T-037: +9 JVM-тестов (`AgendaDateTest`; parser 144). OQ-002/S-007 обновлены.
- T-038: `AgendaSelector`/`AgendaGroups` (`:core/parser`) — TODO != DONE (CANCELLED
  считается активным), группы Overdue/Today/ThisWeek (weekEnd exclusive)/NoDate,
  сортировка dueDate→filePath→startLine.
- T-038: `AgendaRepository`/`RoomAgendaRepository` + `IndexDao.getAgendaCandidates`;
  `AppContainer.agendaRepository`. Room/SQL **не компилировались** (нет SDK).
- T-038: +9 JVM-тестов (`AgendaSelectionTest`; parser 153).
- T-039: `AgendaView` (`:core/parser`) — Today = Overdue+Today, Week = Overdue+Today+
  ThisWeek+NoDate; пустые секции скрыты, counts.
- T-039: `AgendaViewModel` + `AgendaScreen` (FilterChip режимов, секции, строки
  TODO/date/file, empty/error, IndexStatus); entry «Agenda» в Files и `openAtLine`
  навигация. +4 JVM-теста (`AgendaViewTest`; parser 157); UI/Room не проверены.
- T-040: agenda auto-refresh с debounce 350 мс по завершению IndexStatus и MirrorStatus;
  save/capture обновляют agenda через IndexWorker; back stack Files→Agenda→Outline→Editor
  проверен ревью. M6 закрыт с оговоркой.

### Notes

- JVM-часть M6 зелёная: `:core:parser` 157, `:core:io` 200, `:core:editor` 41.
  UI/Room/WorkManager/таймзона устройства не проверялись; M6 закрыт с оговоркой.

## [M5] Local index and search (завершён; Android/Room/UI не проверены — нет SDK)

### Added

- T-033: KSP **2.3.12** и `room-compiler` **2.8.5** включены в `:app` (ADR-0008,
  DECISIONS); KSP-плагин только в app, JVM-модули без изменений. `room-testing` добавлен
  в Version Catalog, но не подключён (не используется).
- T-033: Room-схема `:app/core/database` — `org_files` (`relativePath` PK, sha256/size/
  mtime/syncedAt) и `headlines` (`id` PK auto, filePath/headlineIndex/level/todo/priority/
  title/tags JSON/startLine/endLine/plannedDate); индексы
  `(filePath,startLine)` unique, `todoKeyword`, `plannedDate`. `agenda_entries` и
  нормализация дат отложены до M6.
- T-033: `IndexDao` с транзакционными `replaceFile` (upsert file + delete + insert),
  `deleteFile`, `clear`; `searchByTitle` (LIKE NOCASE), `getByTodo`, `getPlanned`;
  `AppDatabase` version 1, `exportSchema=false`, destructive migration (кэш).
- T-033: чистый маппинг `OrgDocument` → `OrgIndexRows` в `:core:parser`
  (`OrgIndexMapper`, `TagJsonCodec`), 8 JVM-тестов на фикстурах; parser 114.
- T-033: `IndexDaoTest` 6 Robolectric/in-memory Room тестов написаны, **не запускались**;
  KSP/Room-код **не компилировался** без Android SDK.
- T-034: `OrgIndexer` (`:core:parser`) — инкрементальная индексация за интерфейсами:
  skip неизменённых без чтения, re-check fingerprint перед записью, удаление stale,
  per-file errors, отмена и прогресс; 8 JVM-тестов (parser 122).
- T-034: `SafOrgIndexer`, `RoomOrgIndexStore`, `IndexWorker` (unique work),
  `IndexStatusStore`; enqueue после foreground/background sync и успешного save/capture.
  Room/WorkManager-обвязка **не компилировалась/не запускалась** (нет SDK).
- T-035: OQ-004 закрыт для M5 — поиск только по заголовкам через Room LIKE +
  `OrgSearch`; тело/FTS5/скан отложены. `SearchQuery`/`SearchResult`/`OrgSearch`
  (нормализация, exact→prefix→substring, todo/planned, limit, Unicode, стабильный
  порядок), `RoomSearchRepository` (+`indexStale` по fingerprint), `SearchViewModel`
  с debounce.
- T-035: `OutlineScreen(initialStartLine)` прокручивает к заголовку; `MainActivity`
  хранит `openAtLine` для подключения результата в T-036. +9 JVM-тестов (parser 131);
  `SearchViewModelTest` 3 + instrumented `OutlineScreenTest` +1 написаны, не запускались.
- T-036: `SearchScreen`/`SearchRoute` — ввод, результаты с TODO/подсветкой/файлом/строкой,
  empty/loading/error, stale-баннер с reindex, `IndexStatus`; вход из Files; результат
  открывает Outline на `startLine`, Back возвращает в поиск. +4 JVM-теста
  (`SearchHighlighter`, parser 135); `SearchScreenTest` 5 написан, не запускался.

### Notes

- JVM-часть M5 зелёная: `:core:parser` 135, `:core:io` 200, `:core:editor` 41.
  Room/KSP/WorkManager/UI требуют SDK; риск версии KSP зафиксирован в ADR-0008.
  M5 закрыт с оговоркой «Android-часть не проверена».

## [M4] Basic editing and save (завершён; `:app`/UI/SAF не проверены — нет SDK)

### Added

- T-027: новый чистый JVM-модуль `:core:editor` (Kotlin 17, `kotlin-test-junit`,
  fixtures через `andromacs.fixtures.dir`; новых внешних зависимостей/разрешений нет).
- T-027: `EditorBuffer` — immutable line buffer: `fromBytes`/`fromText`, `lines`,
  `lineEndingStyle`, `hadBom`, `endsWithNewline`, `text()`/`toBytes()`, `range`,
  `replaceLine`, `insertLine`, `deleteLine`, `replaceRange`, content-based `isDirty`,
  `markSaved`.
- T-027: byte-exact round-trip (BOM, LF/CRLF/смешанные переносы, финальный newline) для
  всех 11 фикстур, включая `large.org`; новые строки используют стиль первого `\n`;
  существующий BOM сохраняется, отсутствующий — не добавляется (OQ-007).
- T-027: 20 JVM-тестов (`EditorBufferTest`); `scripts/check.sh` и
  `scripts/maybe-run-tests.sh` теперь гоняют `:core:io:test :core:parser:test
  :core:editor:test`.
- T-028: `EditorBuffer.editableText/withEditableText` — LF-вид для текстового поля с
  сохранением BOM/стиля/dirty при правке; +5 JVM-тестов (всего 25).
- T-028: `feature.editor` — `EditorViewModel` (Loading/Loaded/Error, mirror→buffer,
  content-dirty, exit-guard + discard state) и `EditorScreen` (Material3, моноширинный
  `BasicTextField`, «Назад», dirty-маркер `●`, disabled «Сохранить», discard-диалог,
  loading/error/retry).
- T-028: переход Outline→Editor («Редактировать» в TopAppBar) и обратно через ручной
  back stack `MainActivity`; сохранение — T-029 (кнопка disabled), подсветка заголовков
  отложена.
- T-028: app-тесты `EditorViewModelTest` (7) + instrumented `EditorScreenTest` (4) и
  кнопка Edit в `OutlineScreenTest` (+1) написаны, но **не запускались** (нет SDK);
  `:app` не компилировался.
- T-029: pure `SavePipeline` (`:core:io`, `core.io.save`) — manifest+fingerprint,
  conflict без записи, recovery-копия в зеркало, SAF atomic/fallback, `upsert` manifest
  с новым fingerprint/bump revision/syncedAt; ошибки SAF → `PERMISSION_DENIED/
  PROVIDER_ERROR/FILE_MISSING`, `mirrorWritten`; отмена пробрасывается.
- T-029: `SafExternalFile` (DocumentsContract: путь → документ, fingerprint, temp+rename,
  fallback direct) и `SafSavePipeline` (settings → FileStateStore/MirrorStore adapter,
  IO); общий `mirrorMutex` с `SafMirrorSyncEngine` — save не гонится с sync.
- T-029: Editor `Save` активирован: `EditorSaveState` (Idle/Saving/Saved/Conflict/Error),
  `markSaved` только если буфер не изменился во время записи, баннер статуса/ошибок;
  диалог конфликта — T-030.
- T-029: +15 JVM-тестов (`SavePipelineTest`; io 175); app `EditorViewModelTest` +3
  (всего 10) написан, не запускался (нет SDK).
- T-030: `SaveDecision` (`NO_CONFLICT`/`CONFLICT`/`EXTERNAL_DELETED`/`SAVE_ERROR`) и
  `decideSave`; `ConflictResolution` (USE_MINE/KEEP_THEIRS/SAVE_COPY), `ConflictOutcome`
  (`MineSaved`/`TheirsLoaded`/`CopySaved`/`ConflictAgain`/`Error`) и
  `SavePipeline.resolve/saveCopy`.
- T-030: USE_MINE перечитывает внешний файл (повторное изменение → `ConflictAgain`, без
  записи) и сохраняет внешнюю версию в `mirror/.conflict-backups/...` до перезаписи;
  папка исключена из `MirrorOrphans`. KEEP_THEIRS обновляет зеркало/manifest и даёт
  байты для перезагрузки буфера; SAVE_COPY создаёт sibling-копию с UTC-именем и
  суффиксом `-N` при коллизии. FILE_MISSING → действие «Сохранить копию».
- T-030: `SafExternalFile.readCurrentBytes/copyExists/createCopy`,
  `SafSavePipeline.resolve/saveCopy`, `EditorViewModel.resolveConflict/saveCopy`,
  диалог трёх кнопок и баннеры в `EditorScreen`; app-тесты +4 (`EditorViewModelTest` 14)
  и +1 instrumented (`EditorScreenTest` 7) написаны, не запускались (нет SDK).
- T-030: +16 JVM-тестов (`SaveDecisionTest` 5, `SavePipelineTest` 24,
  `MirrorOrphansTest` 5, `ConflictCopyNameTest` 13; io 191).
- T-031: `EditHistory` (`:core:editor`) — snapshot undo/redo с лимитами 100 шагов и
  16 MiB, ветвление, `markSaved` с rebase dirty всех снапшотов, `reset`; кнопки `↶/↷`
  в TopAppBar, `EditorViewModel.historyState`/`undo`/`redo`. +9 JVM-тестов
  (`EditHistoryTest`; editor 41).
- T-031: app-тесты +3 (`EditorViewModelTest` 17) и +1 instrumented (`EditorScreenTest` 8)
  написаны, не запускались (нет SDK); курсор/selection не восстанавливаются.
- T-032: `CaptureFormat` — timestamp-заголовок, BOM/LF/CRLF/Unicode, разделитель и
  финальный newline; `CapturePipeline` + `SavePipeline.create`/`SaveExternalFile.create`
  (create через SAF), повтор при гонке, при конфликте перечитывание + USE_MINE recovery.
- T-032: `CaptureViewModel`/`CaptureScreen`, FAB «+» на списке, `inbox.org` в корне,
  refresh + баннер «Создан/Заметка добавлена»; `SafSavePipeline` реализует
  `CaptureRepository` на общем `mirrorMutex`. +16 JVM-тестов (`CaptureFormatTest` 7,
  `CapturePipelineTest` 6, `SavePipelineTest` +3; io 200).
- T-032: app-тесты `CaptureViewModelTest` 4 + instrumented `CaptureScreenTest` 3 написаны,
  не запускались (нет SDK); `SafExternalFile.create` на устройстве не проверен.

### Notes

- T-027…T-032 JVM-часть зелёная: `:core:io` 200, `:core:editor` 41, `:core:parser` 106.
  Android/SAF/UI не компилировались без SDK; M4 закрыт с этой оговоркой.

## [M3] Outline viewer and local parser (завершён; `:app`/UI не проверены — нет SDK)

### Added

- T-021: новый чистый JVM-модуль `:core:parser` (Kotlin JVM 17, `kotlin-test-junit`,
  фикстуры через `andromacs.fixtures.dir`; новых зависимостей/разрешений нет).
- T-021: `OrgLineType` и `OrgLineClassifier.classify(line, config)` — `HEADLINE`, `PLANNING`,
  `PROPERTY`, `DRAWER_OPEN`/`DRAWER_CLOSE`, `SRC_OPEN`/`SRC_CLOSE`, `KEYWORD`, `COMMENT`,
  `TEXT`; контекстно-независимо, состояние блоков — T-022.
- T-021: `HeadlineParser.parseHeadline(line, config)` → `HeadlineSpec` (`level`,
  `todoKeyword`, `priority`, `title`, `tags`) + `HeadlinePositions`/`TextRange` с 0-based
  `[start, end)` позициями всех частей для будущего редактора.
- T-021: `OrgParseConfig(todoKeywords)` (дефолт `TODO`, `DONE`, `NEXT`, `WAITING`) и
  `OrgTodoKeywords.fromLine/fromLines` — чтение `#+TODO:`/`#+SEQ_TODO:`/`#+TYP_TODO:`
  с отбрасыванием `|` и fast-access суффиксов `(t)`, `(d!)`, `(w@/!)`.
- T-021: грамматика — заголовок только с колонки 0 и пробелом/табом после `*`; TODO —
  первый токен (case-sensitive); приоритет `[#A]`..`[#C]` (канонически после TODO и
  совместимо с фикстурами — последним токеном title); теги — хвостовой `:a:b:` с
  Unicode-буквами/цифрами и `_@#%`, пустые `::` невалидны; BOM игнорируется, `\r`
  CRLF-строки — конец строки.
- T-021: 24 JVM-теста — таблица из 50 кейсов, 31 кейс классификатора, директивы TODO,
  fuzz-lite 2 000 строк (seed `20261029`), smoke на всех 11 фикстурах (включая 1 200
  заголовков `large.org`).
- T-022: `PlanningParser` (`SCHEDULED`/`DEADLINE`/`CLOSED`, case-insensitive, сырое
  значение с обрезанными краями), `PropertyParser` (`:KEY: value`, trim значения, пустые
  значения, `:END:` не свойство), `DrawerParser` и `SrcBlockParser` (язык
  `#+BEGIN_SRC lang`, case-insensitive close).
- T-022: модель документа — `Planning`, `Block(startLine, endLine, kind: DRAWER|SRC)`,
  `Headline(..., planning, properties, startLine, endLine, children)`,
  `OrgDocument(path, lines, roots, blocks)`; `endLine` эксклюзивный.
- T-022: `OrgParser` — потоковый парсер дерева: планирование/свойства к ближайшему
  заголовку, непрозрачные drawers/src (включая незакрытые до EOF), `:END:` вне drawer —
  текст, `:PROPERTIES:` без заголовка — drawer, свойства с последним значением при
  дубликате; `:PROPERTIES:` тоже попадает в `blocks`.
- T-022: `reparse` — correctness-first пересборка (всегда равна полному `parse`);
  `changedRange` пока подсказка, инкрементальность отложена до T-024/perf.
- T-022: `OrgLineClassifier` считает планирование case-insensitive (согласовано с
  `PlanningParser`).
- T-022: 60 JVM-тестов в `:core:parser` (10 классов; +36): планирование, свойства,
  блоки, 21 документ-тест (позиции `nested.org`, `properties.org`, `planning.org`,
  `links-and-blocks.org`, CRLF/BOM/empty, 500 случайных документов), 3 reparse-инварианта.
- T-023: golden-снапшоты outline в `core/parser/src/test/resources/snapshots/*.snap`
  (7 фикстур) — нормализованный JSON (дерево заголовков с метаданными/позициями и блоки),
  свой `SnapshotCodec` без зависимостей, `SnapshotFiles` с update mode
  (`-DupdateSnapshots=true` / `UPDATE_SNAPSHOTS=1`) и diff при расхождении.
- T-023: `LargeFixtureTest` — инварианты формы `large.org` (200 секций × 5 задач, точные
  границы, TODO/A/`:work:`/planning) вместо гигантского снапшота; `EdgeFixtureTest` —
  empty/no-final-newline/crlf; `OutlineInvariantTest` — вложенность и endLine-семантика,
  блоки на всех 11 фикстурах.
- T-023: 71 JVM-тест в `:core:parser` (15 классов; +11), процесс обновления снапшотов
  задокументирован в docs/13.
- T-024: `OrgDocumentReader` (Path/InputStream/BufferedReader, потоково, Path закрывает
  свой reader) и `OrgDocumentSource` с `PathOrgDocumentSource` (переоткрытие файла,
  ленивые `readLines(range)`) / `LinesOrgDocumentSource`.
- T-024: настоящий инкрементальный `reparse(doc, changedRange, newLines, totalLines,
  source)`: окно level-1 секции, композиция `newLines` + `source`, переиспользование
  префикса, сдвиг суффикса/блоков на delta; безопасные fallback на полный parse. Старый
  full-source overload сохранён.
- T-024: 92 JVM-теста в `:core:parser` (17 классов; +21): reader на всех фикстурах,
  15 сценариев правок, 612 случайных последовательных правок vs полный parse, perf-смоук
  на `large.org` (~16 прочитанных строк вместо 3 403).
- T-025: навигация Files→Outline: ручной back stack в `MainActivity` (`rememberSaveable`,
  системный back), без Compose Navigation; `FolderSetupRoute` вызывает `onFileClick`.
- T-025: `OutlineViewModel` + `MirrorOutlineDocumentRepository` (settings → mirror root id
  → `MirrorStore.read` → `OrgDocumentReader`, IO-диспетчер; состояния Loading/Loaded/Error,
  retry, причины ROOT_ID_MISSING/NOT_IN_MIRROR/READ_ERROR).
- T-025: Material3 outline-экран — `LazyColumn` с ключом `startLine`, отступ по уровню
  (cap 8), TODO-бейджи (TODO/NEXT/WAITING/DONE + neutral), приоритет, теги-чипы,
  планирование, сворачиваемые свойства, базовый folding, empty/loading/error.
- T-025: чистая логика `OutlineTree`/`TodoBadges` в `:core:parser` (+8 JVM-тестов; всего
  100) и app-тесты `OutlineViewModelTest` (5) + instrumented `OutlineScreenTest` (4),
  которые **не запускались** (нет SDK/эмулятора); `:app` не компилировался.
- T-026: `FoldingKey(startLine, level)` и `FoldingState` (immutable toggle/collapseAll/
  expandAll/visible, независимые вложенные toggle) в `:core:parser`; `OutlineTree.flatten`
  на `Set<FoldingKey>`; +6 JVM-тестов (всего 106, 20 классов), включая `nested.org` 11→2
  и `large.org` 1200→200.
- T-026: folding в `OutlineViewModel` (`StateFlow`, in-memory; сброс при reload, OQ-006)
  и UI: шеврон/тап toggle + TopAppBar-меню «Свернуть все»/«Развернуть все»; app-тесты
  обновлены (7 unit, 5 instrumented), но не запускались (нет SDK).
- T-027…T-032: декомпозиция M4 по S-005 (редактор/буфер, экран, save pipeline,
  конфликт-диалог, undo/redo, capture-lite); реализация не начата.

### Notes

- M3 закрыт с оговоркой: парсер/golden/reader/reparse/folding проверены реальными
  JVM-тестами (`./gradlew :core:parser:test`): 106 тестов, 0 ошибок; `scripts/check.sh`
  гоняет оба JVM-модуля. `:app`/Compose/UI (T-025/T-026) **не собирались и не
  запускались** — нет Android SDK; это отмечено в STATE. Спорное поведение (приоритет в
  конце title) зафиксировано снапшотами.

## [M2] File mirror and state tracking (завершён; Android-часть не проверена — нет SDK)

### Added

- T-016: `rootIdToDirName` ( `:core:io` ) — безопасное детерминированное имя каталога
  зеркала: `<ASCII-префикс>-<SHA-256 96 бит>`, ≤ 65 символов, без `/`, `\`, NUL, `.`/`..`;
  blank root id → `null`. Raw `folder_root_id` остаётся в DataStore.
- T-016: `MirrorStore` (`:core:io`, `java.io`/`java.nio`): `ensureRoot`, `ensureDir`,
  `read`, `writeAtomically` (temp + atomic move + очистка), `deletePath`, `clearAll`.
  Валидация путей переиспользует `ScanPath`; canonical-проверки держат запись/чтение/удаление
  внутри `mirror/<rootIdDirName>`; symlink-атаки наружу отклоняются.
- T-016: `AndroidMirrorStore.create(context)` (`:app`) → `MirrorStore(filesDir/mirror)`,
  добавлен в `AppContainer`.
- T-016: +23 JVM-теста (`MirrorRootIdTest`, `MirrorStoreTest`, расширение `ScanPathTest`);
  `:core:io` всего 84 теста.
- T-017: потоковые примитивы в `:core:io` — `StreamHashing` (SHA-256, 8 КиБ), `StreamCopy`
  (с подсчётом байт), `FileFingerprint.of(path)` стал потоковым, добавлен
  `ofStream(input, mtime)`.
- T-017: `MirrorStore.writeAtomically(..., InputStream)` — temp+rename, обрыв чтения не
  портит предыдущую версию файла, input не закрывается.
- T-017: `TrackedFile`, `FileState`, `FileStateUpdate` и `FileStateStore` — manifest
  `state.tsv` (line-format v1) в корне зеркала: атомарная запись, монотонные ревизии,
  missing/corrupt → пустое состояние и пересборка, `clearAll` удаляет state, Unicode и
  управляющие символы экранируются.
- T-017: +26 JVM-тестов; `:core:io` всего 110 тестов.
- T-018: `MirrorSyncEngine` (`:core:io`) — metadata fast path (size+mtime без чтения),
  staged-копии с hash во время копирования (`MirrorStore.stageAtomically`,
  `StreamCopy.copyHashing`), `FileChangeDetector` → ADDED/MODIFIED/UNCHANGED/DELETED,
  per-file upsert, `FileStateStore.updateMetadata` (mtime без revision bump) и
  `removeAll`.
- T-018: DELETED убирается из manifest, файл зеркала остаётся (политика — T-019);
  MODIFIED с предыдущей записью попадает в `MirrorSyncResult.externalChanges`;
  unreadable/disappeared → warning; отмена через `checkCancelled` с очисткой staged;
  прогресс на файл.
- T-018: `OrgFileSummary.documentId` (скан сохраняет SAF document id), `MirrorContentSource`.
- T-018: Android-обвязка `SafMirrorSyncEngine` + `SafMirrorContentSource` в
  `AppContainer`, `Dispatchers.IO`/`ensureActive`; **не проверена** (нет SDK).
- T-018: +20 JVM-тестов; `:core:io` всего 130 тестов.
- T-019: политика DELETED/сирот — запись удаляется из manifest, зеркальный файл получает
  один полный sync «льготы», затем удаляется как сирота; orphan cleanup только при полном
  скане (при warning'ах недоступных директорий удаления не применяются).
- T-019: `MirrorOrphans` + `MirrorStore.listRelativeFiles`, `MirrorSyncResult.orphansDeleted`;
  `FolderSync`/`SafMirrorSyncEngine` принимают уже полученный скан (без повторного SAF-скана).
- T-019: `MirrorStatus` + `MirrorStatusSection` — sync после каждого скана, copied/unchanged,
  «Изменено снаружи: N» с раскрывающимися old/new hash/size/mtime, deleted/orphans/warnings;
  действий «Моя/Внешняя/Копия» нет (M4).
- T-019: чистый `conflictCopyName(originalName, timestamp)` — UTC-сортируемое имя
  `<base>.conflict-<yyyyMMdd'T'HHmmss.SSS'Z'>.org`, лимит 200 UTF-8 байт base (+12 тестов).
- T-019: +21 JVM-тест; `:core:io` всего 151 тест. App/UI-тесты написаны, но не запускались
  (нет SDK).
- T-020: `MirrorSyncWorker` (`:app`, `CoroutineWorker`) — фоновая синхронизация без UI:
  нет папки/`mirror_enabled=false` → success; отозванный доступ/пропавшая папка → failure
  без бессмысленного retry; provider/IO-ошибки → retry (экспоненциальный backoff);
  `CancellationException` пробрасывается; результат публикуется в общий статус.
- T-020: чистая `MirrorSyncDecisionPolicy` в `:core:io` (`Proceed`/`SkipDisabled`/
  `SkipNoFolder`/`Retry`/`Failure`, отмена → без решения) + 9 JVM-тестов.
- T-020: `MirrorSyncScheduler` — unique periodic work (дефолт 6 ч, WorkManager-минимум
  15 мин, `UPDATE`) и unique manual work (`REPLACE`), `BackoffPolicy.EXPONENTIAL` 30 с;
  планирование при выборе папки, отмена при отключении фоновой синхронизации/потере папки.
- T-020: `mirror_enabled` в DataStore (default `true`), `writeMirrorEnabled`,
  `Switch` «Фоновая синхронизация» в заголовке списка; foreground-скан синхронизирует
  зеркало независимо от переключателя.
- T-020: process-wide `MirrorStatusStore` + `MirrorStatus` перенесён в `core.mirror`;
  worker и ViewModel публикуют один поток статуса. Один `SafMirrorSyncEngine` с `Mutex`
  в application-level `AppContainer` (`AndromacsApplication`) сериализует foreground и
  фоновый sync; манифест получил `android:name`, новых разрешений/зависимостей нет.
- T-020: +9 JVM-тестов (`:core:io` всего 160); app-тесты (+4 ViewModel, +1 DataStore)
  написаны, но не запускались (нет SDK).

### Notes

- T-016/T-017 проверены на JVM; T-018/T-019 — чистая логика на JVM, Android-обвязка не
  собиралась. T-020: JVM-политика зелёная; `MirrorSyncWorker`, `MirrorSyncScheduler`,
  `AndromacsApplication` и UI **не компилировались и не запускались** — нет Android SDK.
  Поведение WorkManager (periodic/backoff/Doze) на устройстве не проверено.

## [M1] SAF folder access

### Added

- T-011: экран «Выберите папку» (`feature.files`) с кнопкой «Выбрать папку» и заглушкой
  «Папка выбрана» (до появления списка в T-014).
- T-011: запуск системного пикера `ActivityResultContracts.OpenDocumentTree`; отмена диалога
  не меняет состояние.
- T-011: persistable-разрешение `READ|WRITE` на выбранное дерево (`SafFolderAccess`,
  fallback на READ для read-only провайдеров).
- T-011: `FolderSettingsRepository` и `DataStoreFolderSettingsRepository` (`core.settings`),
  ключ `folder_uri` в DataStore Preferences.
- T-011: восстановление выбранной папки при старте с проверкой доступности дерева
  (`DocumentsContract` + `ContentResolver`).
- T-011: `FolderSetupViewModel` (Loading / NoFolder / Loaded) + JVM-тесты на fake-репозитории;
  instrumented-тесты статичного экрана.
- T-012: `folder_root_id` (`DocumentsContract.getTreeDocumentId`) и `last_scan_at` в DataStore;
  `FolderSettings`-снапшот и `writeLastScanAt(...)` для сканера T-013; выбор новой папки
  сбрасывает метку последнего скана.
- T-012: `FolderAccess.treeDocumentId(...)`; `Loaded`-состояние несёт root id; безопасный
  дефолт `root_id = null`, если провайдер не отдаёт id.
- T-012: тесты — 13 ViewModel-тестов на fake, `FolderSettingsTest`, и JVM-тест
  `DataStoreFolderSettingsRepositoryTest` на реальном DataStore с tmp-файлом.
- ADR-0011: обход SAF-дерева через framework `DocumentsContract`, без `androidx.documentfile`
  (один cursor-запрос на директорию вместо запроса на каждое свойство).
- T-013: чистый рекурсивный сканер в `:core:io` (`FolderTreeScanner`, `ScanRules`, `ScanPath`,
  `OrgFileSummary`, `ScanWarning`, `ScanProgress`): `.org` case-insensitive, скрытые/временные
  пропускаются, безопасные относительные пути, защита от циклов, warnings по недоступным
  вложенным папкам, отмена и детерминированная сортировка.
- T-013: Android-обход `SafFolderScanner`/`SafDocumentTreeSource` на `Dispatchers.IO` с одним
  `ContentResolver.query` на директорию (ADR-0011).
- T-013: `FolderSetupState` получил `Loaded(files, warnings, lastScanAt)` и `Error`; скан
  запускается после выбора/восстановления папки и по кнопке «Обновить»; успешный скан
  пишет `last_scan_at`.
- T-013: 23 новых JVM-теста в `:core:io` (48 всего) + 19 ViewModel-тестов и 6 instrumented
  (последние не запускались — нет SDK/эмулятора).
- T-014: полноценный экран списка `.org`-файлов: `LazyColumn` с ключом `relativePath`,
  `FileListItem` (имя/путь, системный форматтер размера, относительное/абсолютное mtime),
  сортировка mtime desc (`OrgFileSorting` в `:core:io`, +6 JVM-тестов), пустое состояние,
  счётчик, `last_scan_at`, warnings, «Обновить»/«Выбрать другую папку».
- T-014: прогресс скана в `FolderSetupState.Loading(progress)` («Сканирование: папок — N,
  файлов — M»); тап по файлу — явная toast-заглушка до M3.
- T-014: отдельный `FilesViewModel` не выделялся — один экран/lifecycle, разделение
  отложено до навигации в M3 (обоснование в задаче и KDoc).
- T-015: `FolderSetupState.FolderUnavailable` (причины: revoked/missing/provider error),
  чистый `FolderAccessErrors` в `:core:io`, `FolderAccess.checkAccess`,
  экран «Папка недоступна» с «Повторить»/«Выбрать другую папку».
- T-015: проверка доступа на старте, при refresh, при access-ошибках скана и на
  `MainActivity.onResume`; OQ-011 закрыт — `folder_uri`/`folder_root_id`/`last_scan_at`
  при недоступности не стираются, файлы/зеркало не трогаются.
- T-015: 7 новых JVM-тестов (`FolderAccessErrors`) — `:core:io` всего 61.
- Ручной DI-контейнер `AppContainer`.

### Notes

- **M1 завершён с оговоркой:** Android-сборка, lint и запуск на устройстве **не проверены**:
  в окружении нет Android SDK. JVM-тесты `:core:io` зелёные (61); тесты `:app` написаны,
  но не выполнены.

## [M0] Repository bootstrap

### Added

- Репозиторий: git, `.gitignore`, `LICENSE` (Apache-2.0), `README.md`.
- Полный каркас SDD-документации: vision, scope, requirements, architecture, data model, file sync, parser, emacs bridge, UI flows, performance, security, testing, roadmap, agent workflow, STATE, BACKLOG, OPEN-QUESTIONS, DECISIONS.
- 10 ADR (Kotlin/Compose, SAF+зеркало, файлы как источник правды, Room как кэш, Emacs как опциональный sidecar, запрет прогона целых файлов в Emacs, SDD-процесс, toolchain, чистые JVM-модули, запрет сети в MVP).
- Спецификации S-001…S-008 и шаблоны спецификаций/задач.
- Декомпозиция M0–M3: задачи T-001…T-026, BACKLOG.
- Gradle-проект: Kotlin DSL, Version Catalog, wrapper 8.14.6, AGP 8.13.2, Kotlin 2.3.21, Compose BOM 2026.01.01, compileSdk 36 / minSdk 26.
- Модуль `:app`: минимальный Compose-экран «andromacs: SDD bootstrap successful», тема, иконка, unit/Robolectric-заготовки, androidTest-заготовка.
- Модуль `:core:io` (чистый JVM): `FileFingerprint` (SHA-256/size/mtime), `FileChangeDetector` (added/modified/deleted/unchanged) + unit-тесты, работающие без Android SDK.
- Корпус тестовых фикстур `test-fixtures/org/` (11 файлов, включая edge cases).
- Скрипты `scripts/check.sh`, `scripts/maybe-run-tests.sh`.
- Каталог `emacs/` с заметками по интеграции.

### Changed

- Проект переименован: **OrgDroid → andromacs** (`rootProject.name`, app label, package `com.example.andromacs`, docs, системное свойство фикстур `andromacs.fixtures.dir`).

### Removed

- (пусто)
