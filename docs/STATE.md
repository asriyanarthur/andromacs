# STATE — текущее состояние проекта

> Обновлять после каждой задачи (правило 7 из [docs/15-agent-workflow.md](15-agent-workflow.md)).
> Дата последнего обновления: 2026-11-13 (T-122…T-124 — **повестка стала
> домашним экраном**: первый экран — Agenda, список `.org`-файлов — в панели
> слева (свайп по экрану или «☰»), экран «Файлы .org» доступен из панели —
> пункт «Папка»: M24 — **реализован**, спека S-022 `implemented`, E2E 13/13 PASS;
> T-117…T-120 — настраиваемые
> ключевые слова TODO/DONE в формате Emacs: M23 — **реализован**;
> `CANCELLED` обрабатывается как ещё один `DONE`);
> T-116 — Maestro E2E без рутинных PNG;
> M22 — **реализован**: панель выбора файла слева, как в Orgzly, кнопка «Поиск»
> в шапке outline и поиск по регулярному выражению — T-112…T-115, E2E 12/12 PASS;
> M21: кнопка «Назад» отменяет сужение в outline, а не выходит из файла — T-111;
> M20: narrowing по тапу в outline —
> тап по задаче сужает дерево до неё и её потомков — T-109; M19: содержимое
> заметки видно рядом с заголовком в outline — T-107; M18: версия и
> идентификатор сборки видны в UI — T-106; M17 — narrowing в редакторе,
> T-100…T-105;
> M16 — решения ADR-0017 + спека S-016 — Rust единственный парсер, Emacs остаётся
> для «хвоста» Org-семантики; T-099 — сборка только под arm64-v8a).

## Общий статус

- **Milestone:** M0 (Repository bootstrap) — **завершён** (с оговоркой: Android-сборка не проверена — нет SDK).
- **Milestone:** M1 (SAF folder access) — **завершён** (с оговоркой: Android-сборка и
  поведение на устройстве не проверены — нет SDK). T-011…T-015 — **done**.
- **Milestone:** M2 (File mirror, S-003) — **завершён** (с оговоркой: Android-сборка,
  WorkManager-поведение и UI на устройстве не проверены — нет SDK). T-016…T-020 — **done**.
- **Milestone:** M3 (Outline viewer, S-004) — **завершён** (с оговоркой: `:app`/Compose/UI
  на устройстве не проверены — нет SDK; JVM-парсер/reader/folding зелёные). T-021…T-026 — done.
- **Milestone:** M4 (Basic editing, S-005) — **завершён** (с оговоркой: `:app`/Compose/UI и
  SAF на устройстве не проверены — нет SDK). T-027…T-032 — **done**.
- **Milestone:** M5 (Local index/search, S-006) — **завершён** (с оговоркой: Room/KSP/
  WorkManager/UI не проверены — нет SDK). T-033…T-036 — **done**.
- **Milestone:** M6 (Simple agenda, S-007) — **завершён** (с оговоркой: Room/WorkManager/
  Compose UI не проверены — нет SDK). T-037…T-040 — **done**.
- **Milestone:** M7 (Emacs bridge contract, S-008) — **завершён** (с оговоркой:
  Android/UI wiring и реальный транспорт не проверены — нет SDK; транспорт — M8).
  T-041…T-044 — **done**.
- **Milestone:** M8 (Optional Emacs sidecar integration) — **завершён** (с оговоркой:
  реальный Android-процесс/Emacs и Compose не проверены — нет SDK). T-045 — **done**
  (stdio/argv), T-046 — **done** (флаг/фабрика/launcher), T-047 — **done**
  (настройки/статус), T-048 — **done** (`agenda/build` + fallback), T-049 — **done**
  (ревизии зеркала/уведомления движку/закрытие).
- **Milestone:** M9 (Advanced Org features, S-009) — **завершён** (с оговоркой:
  Android/Compose/SAF/реальный Emacs не проверены — нет SDK). T-050…T-056 — **done**.
- **Milestone:** M10 (Bundled Emacs engine, S-010) — **завершён** (с оговоркой:
  x86_64-бинарник не запускался; юридический разбор GPLv3 — до релиза).
  T-057…T-061 — **done**. Встроенный Emacs 31.1 проверен на эмуляторе arm64.
- **Milestone:** M11 (Engine semantic methods, S-011) — **завершён** (с оговоркой:
  instrumented-тесты UI-диалога не запускались; Фаза 4 — только spike).
  T-062…T-068 — **done**. `agenda/build`, `file/index`/`file/changed`,
  `outline/query` работают через реальный sidecar.
- **Milestone:** M12 (Narrowing и фокус на поддереве, S-012) — **завершён** (с оговоркой:
  instrumented-тесты UI не запускались; UI проверен unit-тестами и lint'ом).
  T-069…T-071 — **done**. Сужение по TODO/тегу/приоритету/тексту, фокус на поддереве,
  авто-фокус при открытии файла по конкретному заголовку.
- **Milestone:** M13 (Диагностика: журнал событий и счётчики производительности, S-013) —
  **завершён** (с оговоркой: instrumented-тесты UI не запускались; журнал и экран
  проверены unit-тестами, lint'ом и E2E-флоу Maestro на эмуляторе arm64).
  T-072…T-077 — **done**. Журнал событий (переходы/кнопки/жизненный цикл/ошибки) и
  счётчики производительности (14 операций), Logcat + ротируемый файл + экран
  «Настройки → Диагностика»; E2E на эмуляторе через Maestro — 5/5 PASS.
  - **T-116 (сопровождение, 2026-11-13):** из 11 Maestro-флоу удалены 27
    рутинных `takeScreenshot`; PASS/FAIL остаётся на accessibility-ассертах.
    Успешный прогон не создаёт PNG, при падении сохраняются автоматический
    снимок упавшего шага и общий финальный экран. Проверено: `scripts/check.sh` —
    SUCCESS (1172 теста, 0 failures; Rust — 19/19; lint — 0 errors),
    полный Maestro на эмуляторе arm64 — **11/11 PASS**, PNG в успешном OUT_DIR = 0.
- **Milestone:** M14 (Производительность: «не тормозить», ADR-0014) — **в работе**:
  цель №1 продукта (docs/00-vision.md), требования NFR-08…NFR-13, узкое место
  зафиксировано замерами T-077 (разбор на ART) и **найдена причина** (≈ 4 регулярки на
  каждую строку). **Спека реализована:** [S-014](specs/S-014-fast-outline-open.md)
  (`implemented`), решение — [ADR-0015](adr/0015-fast-org-parse.md): в объёме A (быстрый
  путь по первому символу) + F (прогрев парсера в фоне); B (кэш) и D (прогрессивный
  разбор) — отложены с критериями пересмотра.
  - **T-078 (быстрый путь, сделано):** парсер зовёт на строке только тот парсер,
    который может сработать (`*` → заголовок, `#+` → src-блок, `:` → drawer,
    `SCHEDULED:`/`DEADLINE:`/`CLOSED:` → planning; иначе — ни одного вызова
    парсера). Сравнение planning-ключей **регистронезависимое**. Инвариант «быстрый
    путь == полный путь» проверен на 11 фикстурах, 2 000 fuzz-документах и реальном
    `home.org` (10 831 строка); снапшоты не изменились.
  - **T-079 (прогрев, сделано):** синтетический документ разбирается в фоне при
    старте приложения (не на main thread, без пользовательских данных); длительность
    в журнале как `perf.parser.warmup` (13–20 мс).
  - **Замеры «до/после» на одном AVD** (arm64-v8a, API 35; «до» — APK из коммита
    до T-078): разбор `home.org` 67 → **27 мс** тёплый / 100 → **55 мс** холодный;
    `perf.outline.parse` первого открытия 123–129 → **69–70 мс**;
    `perf.outline.load` 124–132 → **71–78 мс**. E2E: 5/5 PASS на обоих APK.
  - Оговорка: эмулятор — не эталон скорости (ADR-0014), окончательные числа — на
    реальном устройстве (OQ-018). NFR-15 (повторное открытие ≤ 100 мс) на эмуляторе
    не выполнен (130–180 мс) — это случай для отложенного кэша разбора (OQ-020).
- **Milestone:** M16 (Rust — единственный парсер; Emacs — «хвост» Org-семантики) —
  **в работе** (2026-11-11): решения приняты, T-098 и T-099 сделаны:
  - **ADR-0017** (`accepted`): Rust-ядро — **единственный источник модели**
    `OrgDocument`; Kotlin-парсер (`:core:parser`: `OrgParser`, `HeadlineParser`,
    `PlanningParser`, `PropertyParser`, `DrawerParser`, `SrcBlockParser`,
    `FastPath`) удаляется. Отката на Kotlin-парсер больше нет ⇒ NFR-14 в новой
    редакции: «не падать и не терять данные», функции на модели при отсутствии
    `liborg_parser.so` отключаются с явным сообщением (`error.parser.native`).
  - **T-098 (удаление Kotlin-парсера — сделано):** `OrgParser`, `HeadlineParser`,
    `HeadlineSpec`, `PlanningParser`, `PropertyParser`, `BlockParsers`,
    `OrgLineClassifier`, `OrgLineType`, `FastPath` и их тесты удалены; движок один —
    `RustOrgParserEngine`, при недоступности библиотеки —
    `UnavailableOrgParserEngine` с понятным `ParserUnavailableException`
    (NFR-14 в новой редакции: «не падать и не терять данные», функции на модели
    отключаются с сообщением `parser_unavailable`, в журнале — `error.parser.native`).
    Оракул семантики — golden-снапшоты `.snap`: их воспроизводит cargo-тест и
    JVM-тест `RustParserEngineTest` (вместо паритета Rust↔Kotlin). JVM-тесты
    парсера/редактора/приложения сами собирают host-библиотеку
    (`:core:parser:prepareRustParserHost`), без cargo — честный пропуск.
  - **Исправлен инкрементальный reparse в Rust-ядре**
    (`rust/org-parser/src/reparse.rs`): граница окна ищется по следующему
    **level-1** заголовку (как в Kotlin-эталоне), а не по любому корню;
    регрессия — `tests/reparse_invariant.rs`.
  - **Сборка только под arm64-v8a (T-099 — сделано):** x86_64 убран
    (`emacsDistAbis`, `rustParserAbis`, ABI-splits, `build-rust.sh`,
    `emacs-dist.py`); OQ-028 закрыт. Рабочий эмулятор проекта — arm64.
  - **Emacs остаётся в APK** (закрывает OQ-025): Rust-ядро не моделирует
    Emacs-семантику (org-query, org-capture, refile по правилам Emacs, export).
    Измеренная цена решения: Emacs — 35.2 МБ из 42.5 МБ debug-APK (arm64)
    (13.8 МБ `.so` + 22.0 МБ `emacs-31.1-3-data.zip`); release-APK arm64 — 37.8 МБ.
  - **Правило выбора движка** (ADR-0017 §4) обязательно для каждой новой Org-фичи:
    Rust/нативно — если семантика есть в модели v1 и операция обязана работать без
    движка; Emacs-sidecar — если нужны правила Emacs или побочные эффекты по
    правилам Emacs.
  - **Спека S-016** (`draft`/propose): реализация «хвоста» через sidecar —
    read-only (org-query agenda, `outline/query`) и, отдельным этапом, write-path
    (capture/refile/export) с протоколом записи и митигацией рисков R1–R10 из
    T-067.
  - Открытые вопросы: OQ-029 (приемлемый экспорт Emacs). OQ-028 (покрытие ABI)
    **закрыт T-099 (2026-11-11):** сборка только под `arm64-v8a`, x86_64 удалён.
- **Milestone:** M17 (Narrowing в режиме редактирования, S-017) — **реализован**
  (спека принята 2026-11-11; T-100…T-105 — done):
  - Спека: [S-017](specs/S-017-narrowing-in-editor.md) (`implemented`) — «narrow
    работает и в режиме редактирования»: после сужения в outline кнопка
    «Редактировать» открывает редактор **сужённым на поддерево** (как
    `org-narrow-to-subtree`); правка меняет только поддерево, остальной файл
    сохраняется байт-в-байт; «Показать весь файл» возвращает обзор.
  - Решения пользователя: (1) сужается поддерево; (2) переносится **только
    фокус** — фильтр (TODO/тег/приоритет/текст) остаётся понятием дерева;
    (3) сужение **живёт в сессии** (переживает переходы outline↔editor и
    перезагрузку документа; сбрасывается по «Показать весь файл» или если
    фокус больше не находится).
  - Требует правки S-012 (FR-6: якорь фокуса вместо `focusStartLine`; FR-10:
    пере-разрешение якоря вместо сброса) и **не** требует новых модулей,
    зависимостей или ADR (ADR-0017 §4: Rust/нативно, Emacs не нужен).
  - Задачи: T-100 (`OutlineFocus`), T-101 (`NarrowingSession`), T-102
    (`EditorWindow`/`replaceWindow`), T-103 (сужённый режим редактора), T-104
    (регресс/E2E/закрытие), T-105 (SAF-запись: переименование не должно
    оставлять дубликат — найден E2E). Открытые вопросы решены: OQ-030 (свой
    UI сужения в редакторе — нет в v1), OQ-031 (фильтр при widen — не трогать).
  - **Побочная находка (T-105):** SAF-запись на провайдере DocumentsUI при
    занятом имени не заменяла документ, а создавала «demo (1).org», а UI
    показывал «Сохранено» — правка терялась для пользователя. Теперь имя после
    rename проверяется, при несовпадении — прямая перезапись исходного файла с
    честным «Сохранено (провайдер без атомарной замены)». Дефект был
    предсуществующим (T-029) и не всплывал, т.к. до M17 ни один E2E-флоу
    ничего не сохранял.
- **Milestone:** M18 (Видимость версии сборки) — **реализован** (2026-11-11):
  - **T-106 (сделано):** приложение показывает свою версию и идентификатор
    сборки — «Настройки → О приложении» («Версия: 0.1.0 (1)», «Сборка:
    f45587a, отладочная») и «Диагностика» (строка «Приложение: …»; версия
    входит в **копируемый отчёт**). Идентификатор сборки — короткий
    git-коммит, запечённый в `BuildConfig.GIT_COMMIT` при сборке
    (`+dirty` при изменённом рабочем дереве, `unknown` вне git — сборка не
    падает). Модель — `AppVersion` (`:app`, plain Kotlin).
  - **Зачем:** `versionName`/`versionCode` (`0.1.0 (1)`) не менялись с M0 —
    по номеру версии определить сборку нельзя, а отчёт о баге без версии
    бесполезен.
  - Тесты: `AppVersionTest` (8 JVM), `DiagnosticsViewModelTest` (+2),
    instrumented `SettingsScreenTest`, E2E `.maestro/60_app_version.yaml` —
    PASS на эмуляторе arm64.
- **Milestone:** M19 (Содержимое заметки рядом с заголовком, S-018) —
  **реализован** (2026-11-12):
  - **T-107 (сделано):** outline показывает **текст заметки под заголовком** —
    без открытия файла и без режима редактирования. Тело считает **Rust-ядро**
    (ADR-0017 — единственный источник модели): обычные текстовые строки
    приписываются ближайшему открытому заголовку до первого подзаголовка;
    планинг, `:PROPERTIES:`, drawer'ы, `#+BEGIN_SRC…#+END_SRC`, комментарии и
    ключевые строки в тело **не входят**, текст подзаголовка — подзаголовку.
  - **Формат:** поле `body` добавлено в плоский блоб заголовка (последним
    полем), версия кэша разбора 1 → 2 (старые записи пересоздаются — кэш
    производный, ADR-0004). Golden-снапшоты Rust и Kotlin обновлены и остались
    **побайтово равны**; инвариант `reparse == parse` (включая тело) сохранён.
  - **UI:** отдельный блок под метаданными (стиль `bodyMedium`,
    `onSurfaceVariant`), превью 3 строки с многоточием; длинный текст
    раскрывается на месте («Показать целиком» / «Свернуть»).
  - **Замеры:** полный разбор `home.org` (402 KiB, 10 831 строка) — 12 мс → 13 мс
    (шум), инкрементальный — 18 мс; бюджеты NFR-10/NFR-14 не нарушены.
  - **Проверено на устройстве (T-108):** E2E-флоу `.maestro/30a_outline_body.yaml`
    — PASS (содержимое под заголовком, `:PROPERTIES:` не попал в текст, редактор
    не открывался); полный прогон — 8/8 PASS. Попутно исправлена
    предсуществующая хрупкость флоу `20_navigation` (ассерты событий зависели от
    высоты блока «Производительность» — от длины чисел замеров; на APK без M19
    падение то же самое).
  - **Без новых модулей/зависимостей;** Emacs не участвует (ADR-0017 §4).
- **Milestone:** M20 (Narrowing по тапу в outline, S-019) — **реализован**
  (2026-11-12):
  - **T-109 (сделано):** одиночный тап по строке outline **сужает дерево** до
    этого заголовка и всех его потомков; повторный тап по тому же заголовку
    снимает фокус и возвращает всё дерево (US-12).
  - **Сворачивание переехало на шеврон** (`▸`/`▾`) и на пункт контекстного
    меню «Свернуть поддерево»/«Развернуть поддерево» — шеврон на экране
    мелкий, поэтому folding остаётся доступным и без точного попадания.
    Тап по шеврону **не** сужает дерево (вложенный clickable перехватывает
    жест) — проверено на устройстве.
  - **Долгий тап** и контекстное меню строки сохранены целиком (фокус,
    перенос, свойства, отсчёт). Событие `ui.outline.focus` теперь пишется в
    ViewModel — на любое изменение фокуса (тап по строке и пункт меню).
  - **Модель и семантика сужения не менялись** (S-012 FR-1…FR-5): изменён
    только способ добраться до фокуса. Фокус по-прежнему переживает переход
    в редактор и возврат (S-017).
  - **Проверено на устройстве:** E2E-флоу `.maestro/35_outline_narrow_tap.yaml` —
    PASS (тап сужает; повторный тап раскрывает; тап по шеврону сворачивает
    поддерево и не сужает); регресс 00/10/20/30/30a/50/60 — PASS.
  - **Без новых модулей/зависимостей;** Emacs не участвует (ADR-0017 §4).
- **Milestone:** M21 (Кнопка «Назад» отменяет сужение в outline, S-019 FR-7) —
  **реализован** (2026-11-12):
  - **T-111 (сделано):** системная кнопка «Назад» в outline, пока сужение
    активно (фокус по тапу **или** фильтр), **снимает сужение** (фокус и фильтр —
    как «Показать весь файл») и **остаётся в файле**; следующий «Назад» выходит
    из файла. Кнопка «‹» в шапке экрана, как и раньше, всегда выходит из файла.
  - **Правило едино** для любого сужения, включая авто-фокус при открытии файла
    из agenda или по ссылке (S-012 FR-9).
  - **Модель и семантика сужения не менялись** (S-012 FR-1…FR-5): состояние
    по-прежнему живёт в `NarrowingSession`; добавлен только выход из сужения
    (`OutlineViewModel.cancelNarrowing()`) и новое событие журнала
    `ui.outline.narrow_cancel`.
  - **Проверено:** unit-тесты `OutlineViewModelTest` (+4) — зелёные, `lint` —
>    0 errors, `scripts/check.sh` — SUCCESS; instrumented-тест `OutlineScreenTest`
>    (системный «Назад» снимает сужение и не вызывает `onBack») — **PASS** на
>    эмуляторе arm64 (три предсуществующих падения в этом классе — не связаны с
>    изменением, падают и на предыдущем коммите); E2E-флоу
>    `.maestro/36_outline_back_cancels_narrowing.yaml` — PASS, регресс
>    00/10/20/30/30a/35/50/60 — PASS (10/10).
  - **Без новых модулей/зависимостей;** Emacs не участвует (ADR-0017 §4).
- **Milestone:** M22 (Панель выбора файла слева + поиск по regex, S-020) —
  **реализован** (T-112…T-115, 2026-11-12; спека `implemented`):
  - **T-115 (сделано):** кнопка **«Поиск» в шапке outline** (иконка `⌕`,
    подпись «Поиск», testTag `outline-search`) рядом с «☰»; «Назад» из поиска
    возвращает на экран, откуда пришли (открытый файл / agenda / список файлов);
    результат корпуса «Текст файлов» открывает файл на заголовке-владельце
    строки — исправлен дефект: `OutlineViewModel` переиспользовался по ключу без
    `initialStartLine`, поэтому повторное открытие уже открытого файла не
    применяло фокус; длина запроса ограничена 256 символами (OQ-037);
  - **оптимизация:** regex компилировался на каждой строке — теперь
    `ContentMatcher` (`:core:parser`) компилирует запрос один раз на проход,
    проход на эмуляторе ускорился примерно вдвое (3 314–5 027 → 2 383 мс);
  - **E2E:** новый флоу `.maestro/37_drawer_search.yaml` + фикстура
    `second.org`; `--only 00,30,30a,35,36,37` — PASS, полный регресс
    `00,10,20,30,30a,35,36,37,40,50,60` — **12/12 PASS** на эмуляторе arm64;
  - **замеры** `perf.search.scan` — в [docs/11-performance.md](11-performance.md);
  - открытые вопросы OQ-034…OQ-038 **решены** (2026-11-12, S-020 §18).
  - **Исходный план был:**
  - **Что делаем.** (1) **Выдвижнаяся панель слева со списком `.org`-файлов**
    — как в Orgzly: доступна с экранов outline / agenda / поиск, открывается
    «☰» в шапке или свайпом с левого края, выбор файла — **один тап** (текущий
    файл выделен, есть фильтр и «Обновить список»); на широком экране (≥ 840 dp)
    — постоянная панель. (2) **Кнопка «Поиск»** — в панели и в шапке outline.
    (3) **Два синтаксиса поиска** — «Текст» и «Регулярное выражение»
    (`java.util.regex`); **два корпуса** — «Заголовки» (индекс Room, как сейчас)
    и «Текст файлов» (построчный проход по зеркалу: все файлы или текущий),
    с фрагментом строки и переходом к заголовку-владельцу найденной строки.
  - **Решения пользователя (подтверждены):** режим/область по умолчанию —
    «Текст»/«Заголовки» (текущее поведение M5 не ломается); regex-синтаксис —
    Java (не Emacs-регексп); панель в редакторе **не** открывается (риск потери
    несохранённых правок); поиск по телу — сканом зеркала, не индексом FTS5.
  - **Amend применены:** S-006 FR-4 (поиск расширен режимами и корпусами) и
    S-019 FR-7 (первый шаг «Назад» — закрыть панель).
  - **План (выполнен):** T-112 (чистые функции фильтра и поиска) → T-113 (поиск
    по тексту файлов) → T-114 (панель) → T-115 (кнопка «Поиск», amend, E2E,
    регресс, закрытие).
  - **Без новых модулей/зависимостей и без ADR:** Material3
    (`ModalNavigationDrawer`/`PermanentNavigationDrawer`) уже подключён;
    Emacs не участвует (ADR-0017 §4 — поиск нативный).
  - Открытые вопросы OQ-034…OQ-038 **решены** (S-020 §18): Java-regex, панель
    в редакторе не открывается, скан зеркала вместо FTS5, длина запроса ≤ 256 +
    отмена, постоянная панель с 840 dp.
- **Milestone:** M23 (Настраиваемые ключевые слова TODO/DONE, S-021) —
  **реализован** (T-117…T-120, 2026-11-13; спека `implemented`):
  - **Запрос пользователя:** «CANCEL — как ещё один DONE» + «настройка, какие
    есть TODO и какие DONE, как в Emacs org-mode».
  - **T-117 (сделано):** `:core:parser` — модель `TodoKeywordSet`
    (активные/завершённые) и Emacs-формат `TODO NEXT WAITING | DONE CANCELLED CANCEL`
    (`TodoKeywordSpec.parse/format/fromTextOrDefault`; `|` — разделитель,
    fast-access суффиксы `TODO(t)` отбрасываются, ошибки: пусто / нет активных
    / повтор / слишком длинно). `AgendaSelector` исключает **завершённые** слова
    (по умолчанию `DONE`, `CANCELLED` **и** `CANCEL` — раньше `CANCELLED`
    считался активным), чипы фильтра прячут завершённые, `TodoBadges.badgeOf` рисует
    любое завершённое слово бейджем «DONE».
  - **T-118 (сделано):** `#+TODO:`/`#+SEQ_TODO:`/`#+TYP_TODO:` в **самом
    файле** задаёт набор ключевых слов этого файла и **важнее** настройки
    (`OrgTodoKeywords.keywordSetFromLine/effectiveSet`; без `|` все слова
    активны); `OrgDocumentReader` применяет набор при разборе; ключ кэша
    разбора включает набор (`RustParseCache.hashOf(content, keywords)`) — смена
    набора = промах кэша, а не устаревший документ.
  - **T-119 (сделано):** настройка «Настройки → Ключевые слова TODO»: поле
    ввода в формате Emacs, понятная причина ошибки под полем, «Сохранить
    ключевые слова» / «Сбросить»; хранение — DataStore (`todo_keywords`),
    пустое значение = встроенный набор.
  - **T-120 (сделано):** проводка: набор применяется при разборе (outline),
    при индексации Room и при отборе строк повестки (`RoomAgendaRepository` —
    SQL больше не фильтрует `DONE`, фильтрует чистая логика, которая знает
    набор); смена набора сбрасывает индекс Room (производные данные,
    ADR-0004) и ставит переиндексацию в очередь; бейджи в outline учитывают
    набор (`CANCELLED` — серый, как `DONE`).
  - **Проверено на реальном файле пользователя** (`test-fixtures/perf/home.org`,
    не в git): в нём 261 `TODO`, 631 `DONE` и **88 `CANCEL`** — раньше эти
    88 отменённых задач попадали в повестку как активные; теперь `CANCEL` и
    `CANCELLED` входят в завершённые (запрос пользователя — именно «CANCEL»).
  - **Тесты:** `TodoKeywordSetTest`, `AgendaSelectionTest`, `AgendaFilterTest`,
    `TodoBadgesTest`, `OrgTodoKeywordsTest` (`:core:parser`),
    `SettingsViewModelTest`, `DataStoreFolderSettingsRepositoryTest`,
    `RoomAgendaRepositoryTest` (`:app`) — 1211 тестов, 0 failures;
    `scripts/check.sh` — **SUCCESS** (lint 0 errors, `assembleDebug` OK).
  - **E2E:** полный прогон Maestro на эмуляторе arm64 — **12/12 PASS**
    (артефакты: `.maestro/out/20261113-081516`).
  - **Ограничения (честно):** «завершённость» в повестке определяется
    **глобальной** настройкой, а `#+TODO:` файла определяет только
    **распознавание** ключевого слова в этом файле (OQ-039); импорта workflow
    из файла в настройку нет (OQ-040).
- **Milestone:** M24 (Повестка — домашний экран; файлы — из панели, S-022) —
  **реализован** (T-122…T-124, 2026-11-13; спека `implemented`):
  - **Запрос пользователя:** «сделай чтобы первый экран был agenda. а выбор
    конкретных файлов был доступен через свайп влево (как сейчас)».
  - **T-122 (сделано):** спека
    [S-022](specs/S-022-agenda-first-screen.md) + чистое правило домашнего
    экрана (`StartDestination.home`: `Loaded`/`Loading` → повестка;
    `NoFolder`/`FolderUnavailable`/`Error` → экран «Файлы .org»; пересканирование
    после проблемы с папкой удерживает экран файлов) и цели «Назад»
    (`AgendaBack.HOME/FILES/FILE`) — `:app/ui/navigation`, 9 JVM-тестов.
  - **T-123 (сделано):** домашний экран в `MainActivity` (повестка; экран
    «Файлы .org» — из панели и показывается сам, если с папкой не всё в
    порядке); «Назад» по контексту (домашняя повестка → выход из приложения и
    без кнопки в шапке; повестка с экрана файлов → экран файлов; повестка при
    открытом файле → outline; поиск → экран-источник, в том числе экран
    файлов); пункт «Папка» в панели (`drawer-folder`); журнал:
    `ui.drawer.folder/search/agenda/settings`.
  - **Регресс, найденный E2E (T-123/T-124):** «Назад» при открытой панели
    закрывал **файл**, а не панель: порядок обработчиков «Назад» в Compose
    определяется порядком регистрации, а с домашним экраном-повесткой
    обработчик экрана регистрировался позже панели. Приоритет задан явно —
    `LocalDrawerOpen`: пока панель открыта, экраны (outline, agenda, поиск) не
    обрабатывают «Назад».
  - **T-124 (сделано):** все 12 Maestro-флоу переписаны под новый домашний
    экран + новый `70_agenda_home.yaml` (повестка → свайп по экрану → панель
    со списком файлов → тап по файлу → outline → «Назад» → повестка; пункт
    «Agenda» в панели открывает повестку).
  - **Проверено:** `scripts/check.sh` — SUCCESS (1229 тестов, 0 failures; Rust
    — 19/19; lint — 0 errors; `assembleDebug` OK); полный Maestro на эмуляторе
    arm64 — **13/13 PASS** (артефакты: `.maestro/out/20261113-093009`).
  - **Ограничения (честно):** из домашней повестки «Назад» выходит из
    приложения (OQ-041); без папки показывается экран выбора папки, а не
    пустая повестка (OQ-042); свайп, начинающийся у самого левого края
    (≈5% ширины), на устройствах с жестовой навигацией перехватывает
    системный жест «Назад» (ограничение платформы) — «☰» работает всегда.
- **Emacs-движок:** не требуется; опционален (ADR-0005). M8 — внешняя команда,
  M10 — встроенный бинарник Termux Emacs 31.1 (ADR-0012/S-010), проверен на
  эмуляторе arm64. M16: остаётся в APK как путь для сценариев вне модели
  (ADR-0017, спека S-016).
- **Итог:** **M0–M13 завершены**, M14 — в работе (T-078, T-079, T-080 сделаны),
  M16 — в работе (T-098, T-099 сделаны; «хвост» Emacs — по S-016, не начат),
  M17 — реализован, M18 — реализован (T-106), M19 — реализован (T-107),
  M20 — реализован (T-109), M21 — реализован (T-111),
  M22 — **реализован** (T-112…T-115: панель выбора файла + поиск по regex;
  E2E 12/12 PASS), M23 — **реализован** (T-117…T-120: настраиваемые ключевые
  слова TODO/DONE в формате Emacs; `CANCELLED` — как `DONE`),
  M24 — **реализован** (T-122…T-124: повестка — домашний экран, выбор файла —
  из панели; E2E 13/13 PASS).
  Тесты — **1229**, 0 failures, 0 skipped (io 243, parser 217, editor 120,
  emacs 99, logging 26, app 524 = 262 × 2 варианта сборки; в parser —
  golden-снапшоты по
  выводу Rust и инвариант `reparse == parse`; Rust — 19 cargo-тестов);
  `scripts/check.sh` — **SUCCESS** на машине с Android SDK 36;
  `assembleDebug` собирает один APK `arm64-v8a` со встроенным Emacs (T-099:
  x86_64 убран); E2E на эмуляторе (Maestro,
  13 флоу) — **13/13 PASS** (T-124: новый `70_agenda_home.yaml` — домашний
  экран-повестка, файл — из панели; T-115: `37_drawer_search.yaml` — панель →
  файл, поиск regex → заголовок-владелец; перепрогнано
  после T-078: 5/5 на новом и на старом APK;
  M20 добавил флоу `35_outline_narrow_tap.yaml` — тап по задаче сужает дерево);
  E2E-проверены хендшейк и семантические методы движка
  (agenda/file-index/outline-query, включая fallback). M13 добавил диагностику: журнал
  событий и счётчики производительности (экран «Настройки → Диагностика», Logcat, файл
  `diagnostics.log`). M14 добавил ускорение разбора (×2 на ART) и прогрев парсера.
  Непроверенное: юридический разбор GPLv3, instrumented-тесты, ручной
  прогон всех экранов на устройстве и **замеры на реальном устройстве** (эмулятор — не
  эталон скорости). Историческое: x86_64-бинарник собирался, но не запускался;
  с T-099 x86_64 не собирается.

## Что сделано (M0)

- git-репозиторий инициализирован; коммиты в формате Conventional Commits (см. `git log`).
- Полный каркас документации: vision…agent-workflow, STATE, BACKLOG, OPEN-QUESTIONS, DECISIONS, CHANGELOG.
- 11 ADR: [docs/adr/](adr/) (0001–0011).
- Спецификации: S-001 ✅ implemented; S-002 ✅ implemented (с оговоркой: сборка/устройство
  не проверены); S-003 ✅ implemented (с той же оговоркой); S-004 ✅ implemented (с
  оговоркой: `:app`/UI не проверены); S-005 implemented (T-027…T-032 done; Android-часть
  не проверена); S-006 implemented (T-033…T-036 done; Android-часть не проверена);
  S-007 implemented (T-037…T-040 done; Android-часть не проверена); S-008 implemented
  (T-041…T-049 done; M8 закрыт с оговоркой); S-009 implemented (T-050…T-056 done;
  Android-часть не проверена); TEMPLATE для спек и задач.
- Задачи: T-001…T-010 (M0, done), T-011…T-015 (M1, done), T-016…T-020 (M2, done),
  T-021…T-026 (M3, done), T-027…T-032 (M4, done), T-033…T-036 (M5, done),
  T-037…T-040 (M6, done), T-041…T-044 (M7, done), T-045…T-049 (M8, done),
  T-050…T-056 (M9, done) — **все T-001…T-056 done**, см.
  [docs/BACKLOG.md](BACKLOG.md).
- Gradle-проект: Kotlin DSL, Version Catalog ([gradle/libs.versions.toml](../gradle/libs.versions.toml)), wrapper Gradle 8.14.6.
- Модуль `:app`: Compose-скелет, тема, иконка, манифест без разрешений.
- Модуль `:core:io` (чистый JVM): `FileFingerprint`, `FileChangeDetector` + unit-тесты.
- Фикстуры: 11 файлов в [test-fixtures/org/](../test-fixtures/org/).
- Скрипты: [scripts/check.sh](../scripts/check.sh), [scripts/maybe-run-tests.sh](../scripts/maybe-run-tests.sh).
- 2026-10-29: проект переименован **OrgDroid → andromacs** (см. CHANGELOG).

## Что сделано (M1, T-011…T-015)

- Экран «Выберите папку» (`feature.files`): заголовок, объяснение, кнопка; системный пикер
  `ActivityResultContracts.OpenDocumentTree`; отмена (`null`) не меняет состояние.
- Persistable-разрешение `READ|WRITE` (`SafFolderAccess`, fallback на READ).
- DataStore Preferences (`core.settings`, файл `settings`): `folder_uri`, `folder_root_id`,
  `last_scan_at`; восстановление при старте проверяет persisted grant + доступность дерева
  (`DocumentsContract`). При недоступности сохранённые значения не стираются (OQ-011).
- `folder_root_id` = `DocumentsContract.getTreeDocumentId(uri)` (`primary:Org`…); если id не
  получен — `null`, папка считается выбранной по uri (безопасный дефолт).
- `last_scan_at` пишется через `FolderSettingsRepository.writeLastScanAt(...)`
  после успешного скана; новая папка сбрасывает метку.
- Рекурсивный скан (T-013):
  - чистая логика в `:core:io`: `FolderTreeScanner`, `ScanRules` (`.org` case-insensitive,
    скрытые/временные), `ScanPath` (безопасные пути), модель `OrgFileSummary`/`ScanResult`;
  - `SafFolderScanner` + `SafDocumentTreeSource` в `:app`: BFS, один cursor-запрос на
    директорию, защита от циклов, warnings по недоступным вложенным папкам, отмена через
    `ensureActive`, всё на `Dispatchers.IO`;
  - `FolderSetupState.Loaded` несёт список файлов, warnings и `last_scan_at`;
    `FolderSetupState.Error` — ошибка скана; кнопка «Обновить» пересканирует папку.
- Навигация: `MainActivity` → `FolderSetupRoute`; если папки нет — экран выбора, если есть —
  экран списка `.org`-файлов.
- Список файлов (T-014):
  - `LazyColumn` с ключом `relativePath`, `FileListItem`: имя/путь, размер через
    `Formatter.formatShortFileSize`, mtime через `DateUtils` (относительно/абсолютно);
  - сортировка по mtime desc — чистый `OrgFileSorting` в `:core:io` (+6 тестов);
  - пустое состояние, счётчик, `last_scan_at`, warnings, «Обновить», «Выбрать другую папку»;
  - прогресс скана в `FolderSetupState.Loading(progress)` («Сканирование: папок — N,
    файлов — M»);
  - тап по файлу — toast-заглушка «Открытие … появится в M3»;
  - отдельный `FilesViewModel` не выделялся: один экран/lifecycle, разделение — в M3.
- Недоступная/отозванная папка (T-015):
  - `FolderSetupState.FolderUnavailable(folderUri, rootId, problem)` отдельно от
    `NoFolder`/`Error`; причины — `PERMISSION_DENIED`, `FOLDER_MISSING`, `PROVIDER_ERROR`;
  - чистый `FolderAccessErrors` в `:core:io` (+7 JVM-тестов) классифицирует
    `SecurityException`/`FileNotFoundException`/`IllegalArgumentException`/`IOException`;
  - `FolderAccess.checkAccess(...)` вместо boolean; проверка на старте, `refresh`, при
    access-ошибках скана и на `MainActivity.onResume` (activity-scoped ViewModel, без
    новых зависимостей; во время скана — skip);
  - экран «Папка недоступна» с причиной, «Повторить» и «Выбрать другую папку»;
  - OQ-011 закрыт: `folder_uri`/`folder_root_id`/`last_scan_at` при недоступности
    не стираются; файлы/зеркало не трогаются.
- Ручной DI: `AppContainer`; манифест без новых разрешений (SAF не требует декларации).
- ADR-0011: обход SAF-дерева через `DocumentsContract`; `androidx.documentfile` не добавлен.

## Что сделано (M2, T-016)

- `:core:io` (`core.io.mirror`):
  - `rootIdToDirName(rawRootId)` — безопасное имя каталога зеркала:
    `<ASCII-префикс>-<SHA-256 96 бит>`; детерминированное, ≤ 65 символов, без `/`, `\`,
    NUL, `.`/`..`; blank id → `null`. Raw `folder_root_id` остаётся в DataStore.
  - `MirrorStore(baseDir)` — `ensureRoot`/`ensureDir`/`read`/`writeAtomically`
    (temp + `ATOMIC_MOVE`, temp-очистка)/`deletePath`/`clearAll`.
  - Валидация путей переиспользует `ScanPath` из T-013; canonical-проверка держит
    операции внутри `mirror/<rootIdDirName>`; symlink-атаки наружу отклоняются,
    рекурсивное удаление не следует по symlink'ам.
  - Все операции реализованы на `java.io`/`java.nio` в чистом JVM-модуле и покрыты
    тестами на tmp-каталоге (ADR-0009).
- `:app`: `AndroidMirrorStore.create(context)` → `MirrorStore(filesDir/mirror)`,
  добавлен в `AppContainer` (`mirrorStore`) для T-017.
- Структура зеркала и naming зафиксированы в `docs/06-data-model.md`.

## Что сделано (M2, T-017)

- `:core:io` — потоковые примитивы:
  - `StreamHashing` (SHA-256, буфер 8 КиБ, hash+size, поток не закрывается);
  - `StreamCopy` (потоковое копирование с подсчётом байт, `copyFileTo`);
  - `FileFingerprint.of(path)` теперь потоковый, добавлен `ofStream(input, mtime)`;
    `of(bytes)` остаётся in-memory для маленьких данных.
- `MirrorStore.writeAtomically(..., InputStream)` — temp+rename, при обрыве чтения
  предыдущий файл не портится, temp удаляется; input не закрывается.
- Модель состояния: `TrackedFile(relativePath, fingerprint, revision, syncedAtEpochMillis)`,
  `FileState(nextRevision, files)`, `FileStateUpdate` (вход upsert).
- `FileStateStore(mirrorStore, rootId)`:
  - состояние — `state.tsv` (line-format v1) в корне зеркала, атомарная запись;
  - `load()` (missing/corrupt → пустое состояние), `upsert` (монотонные ревизии),
    `remove` (без bump'а), `synchronized` read-modify-write;
  - `nextRevision` переживает перезапуск, self-heal при заниженном значении;
  - `clearAll` удаляет manifest вместе с корнем.
- Android-обвязка не требовалась: `FileStateStore` — чистый JVM-класс, используется
  движком синхронизации T-018.

## Что сделано (M2, T-018)

- `:core:io` — `MirrorSyncEngine` (полностью JVM-тестируемый):
  - `OrgFileSummary.documentId` — скан сохраняет SAF document id для открытия контента;
  - `MirrorContentSource` (SAF-поток), `MirrorStore.stageAtomically`/`StagedMirrorWrite`
    (staged-копия + digest, commit/discard), `StreamCopy.copyHashing` (hash во время
    копирования, один проход по SAF);
  - metadata fast path: совпали size+mtime → fingerprint из manifest, контент не читается;
  - new/metadata-changed → staged-копия + hash; hash совпал → копия выбрасывается,
    mtime обновляется без revision bump; иначе atomic commit + `upsert` (per-file);
  - `FileChangeDetector` даёт ADDED/MODIFIED/UNCHANGED/DELETED;
  - DELETED убирается из manifest, файл зеркала остаётся; `MirrorSyncResult.deleted`;
  - `MODIFIED` с previous → `MirrorExternalChange` (для T-019);
  - unreadable/disappeared → warning, пропуск, остальные копируются;
    `checkCancelled` между файлами/перед commit, staged-копии очищаются;
  - `MirrorSyncProgress` на файл, `MirrorSyncResult` с changes/copied/unchanged/deleted/
    externalChanges/warnings;
  - `FileStateStore.updateMetadata` (без bump'а) и `removeAll` (один atomic write).
- `:app`: `SafMirrorSyncEngine` + `SafMirrorContentSource` (скан + стримы на
  `Dispatchers.IO`, `ensureActive`), `AppContainer.mirrorSyncEngine`; **не проверено**
  (нет SDK). Планировщик — T-020.

## Что сделано (M2, T-019)

- **Политика DELETED/сирот:**
  - DELETED убирается из manifest и попадает в `MirrorSyncResult.deleted`; зеркальный
    файл сохраняется **один полный sync** («льгота» на случай случайного удаления).
  - На следующем полном sync сироты (файлы зеркала без manifest-записи) удаляются:
    `MirrorStore.listRelativeFiles` + чистый `MirrorOrphans.find` (исключая свежие
    deleted и `state.tsv`); ошибки — warning.
  - При неполном скане (`scanComplete=false`, были warning'и недоступных директорий)
    DELETED не применяются и orphan cleanup не запускается.
- **Внешние изменения в UI:**
  - `FolderSync` (app): sync по уже полученному списку скана (без повторного SAF-скана);
  - `FolderSetupViewModel` после каждого скана (старт/выбор/«Обновить») запускает sync
    и публикует `StateFlow<MirrorStatus?>`; ошибка sync не убирает список файлов;
  - `MirrorStatus` (copied/unchanged/deleted, externalChanges, warnings, orphans, error,
    rootIdMissing) и `MirrorStatusSection`: «Зеркало актуально / скопировано N»,
    «Изменено снаружи: N» с раскрывающейся секцией (путь, old/new hash/size/mtime),
    deleted/orphans/warnings; действий «Моя/Внешняя/Копия» нет — M4.
- **`conflictCopyName(originalName, timestampEpochMillis)`** в `:core:io`:
  `<base>.conflict-<UTC yyyyMMdd'T'HHmmss.SSS'Z'>.org`, сортируемо, `.org`
  case-insensitive, точки/Unicode, лимит 200 UTF-8 байт base; +12 тестов.
- Android-обвязка `SafMirrorSyncEngine`/UI **не проверена** (нет SDK); JVM-логика
  покрыта тестами `:core:io` (с T-020 — 160).

## Что сделано (M2, T-020)

- **`MirrorSyncWorker`** (`:app`, `CoroutineWorker`, без UI):
  - читает `folder_uri`/`folder_root_id`/`mirror_enabled`; нет папки или фоновая
    синхронизация выключена → `Result.success()` без работы;
  - проверка доступа: `PERMISSION_DENIED`/`FOLDER_MISSING` → статус + `Result.failure()`
    (retry бессмыслен, пока пользователь не выберет папку/не подключит носитель),
    `PROVIDER_ERROR` → `Result.retry()`;
  - `IOException`/provider-ошибки → `Result.retry()` (экспоненциальный backoff),
    `SecurityException`/`FileNotFoundException`/`IllegalArgumentException`/неизвестные →
    `Result.failure()`;
  - при отсутствии `folder_root_id` пробует получить его из uri; не вышло —
    `rootIdMissing` и success (SAF-данные целы);
  - при успехе выполняет `SafMirrorSyncEngine.sync(folderUri, rootId)` (скан + sync)
    и публикует результат; `CancellationException` пробрасывается.
- **Чистая политика** `MirrorSyncDecisionPolicy` в `:core:io` (сегодня/`Proceed`,
  `SkipDisabled`, `SkipNoFolder`, `Retry`, `Failure`; отмена → «нет решения»),
  +9 JVM-тестов.
- **`MirrorSyncScheduler`** (`MirrorScheduling`):
  - unique periodic work, дефолт 6 ч (`PERIODIC_INTERVAL_HOURS`; минимум WorkManager —
    15 мин), `ExistingPeriodicWorkPolicy.UPDATE`;
  - unique manual work, `ExistingWorkPolicy.REPLACE`;
  - оба с `BackoffPolicy.EXPONENTIAL` (30 с);
  - `onFolderSelected()` планирует periodic; `onFolderCleared()` и
    `onMirrorEnabledChanged(false)` отменяют periodic+manual; повторный доступ после
    `FolderUnavailable` планирует заново.
- **Сериализация:** один `SafMirrorSyncEngine` в application-level `AppContainer`,
  внутри `Mutex` на весь sync — foreground (ViewModel) и worker не пишут зеркало
  параллельно; unique work исключает дубли worker'ов. Ручной sync из ViewModel
  по-прежнему идёт напрямую через engine (скан уже есть), не через WorkManager.
- **Результат для UI:** process-wide `MirrorStatusStore` (`StateFlow<MirrorStatus?>`)
  в `AppContainer`; worker и ViewModel публикуют туда, `FolderSetupViewModel.mirrorStatus`
  читает store. Статус не персистится: после смерти процесса его восстановит
  foreground-скан (детали всё равно приходят из sync).
- **`mirror_enabled`** (DataStore, default `true`) + `Switch` «Фоновая синхронизация»
  в заголовке списка. Выключение отменяет фоновую работу; включение планирует periodic
  и (при выбранной папке) один manual sync. Foreground-скан/«Обновить» синхронизируют
  зеркало независимо — это ручное действие.
- **DI:** `AndromacsApplication` владеет `AppContainer` (activity и worker видят один
  engine/mutex/status store); манифест `android:name=".AndromacsApplication"`,
  **новых разрешений и зависимостей нет** (WorkManager 2.12.0 уже был).
- **Не проверено:** WorkManager, Application, worker, планировщик и UI не собирались и
  не запускались (нет SDK); реальный periodic/backoff/Doze на устройстве не проверялся.

## Что сделано (M3, T-021)

- Новый чистый JVM-модуль `:core:parser` (Kotlin JVM 17, `kotlin-test-junit`, фикстуры
  через `andromacs.fixtures.dir`): подключён в `settings.gradle.kts`, новых зависимостей
  нет (ADR-0009).
- `OrgLineType` + `OrgLineClassifier.classify(line, config)` — контекстно-независимая
  классификация: `HEADLINE`, `PLANNING`, `PROPERTY`, `DRAWER_OPEN/CLOSE`, `SRC_OPEN/CLOSE`,
  `KEYWORD`, `COMMENT`, `TEXT`; порядок проверок зафиксирован в docs/08.
- `HeadlineParser.parseHeadline(line, config)` → `HeadlineSpec`:
  - `level` (1..N), `todoKeyword`, `priority` (`A`..`C`), `title`, `tags`;
  - `HeadlinePositions` с `TextRange` (0-based, `[start, end)`): звёздочки, TODO,
    приоритет `[#A]`, обрезанный title, блок тегов — для будущего редактора;
  - заголовок только с колонки 0 и обязательным пробелом/табом после `*`;
    `*TODO`, `*bold*`, вложенные `*`-bullets — не заголовки;
  - TODO — первый токен, точное совпадение с конфигом (case-sensitive);
  - приоритет: каноническая позиция после звёздочек/TODO **и** совместимая с фикстурами
    позиция последним токеном title (`* TODO Fix [#A] :home:`) — осознанный компромисс;
  - теги — хвостовой `:a:b:` через пробел/таб, Unicode-буквы/цифры + `_@#%` (Cyrillic
    из `unicode.org`), пустые `::` невалидны;
  - BOM игнорируется, `\r` CRLF-строки — конец строки; title обрезан по краям, внутри 1:1.
- `OrgParseConfig(todoKeywords)` (дефолт `TODO/DONE/NEXT/WAITING`) и
  `OrgTodoKeywords.fromLine/fromLines` — чтение `#+TODO:`/`#+SEQ_TODO:`/`#+TYP_TODO:` без
  семантики workflow (`|`, fast-access `(t)`, `(d!)`, `(w@/!)` отбрасываются).
- Тесты (реально выполнены): **24 теста, 0 ошибок** — таблица из 50 кейсов, 31 кейс
  классификатора, директивы TODO, fuzz-lite 2 000 строк (seed фиксирован), smoke на всех
  11 фикстурах (включая 1 200 заголовков `large.org`).
- docs/08 обновлён точной грамматикой v1 и фактическим API.

## Что сделано (M3, T-022)

- Строковые парсеры в `:core:parser`:
  - `PlanningParser` → `PlanningLine(kind, value)`; ключи case-insensitive, отступы и
    CRLF допустимы, `value` — сырой текст; в строке разбирается первый ключ (v1).
  - `PropertyParser` → `PropertyEntry(key, value)`; значения обрезаются по краям (это
    выравнивание Org, не значение), пустые значения и двоеточия в value допустимы,
    `:END:` свойством не считается.
  - `DrawerParser` (имя drawer, `:END:` case-insensitive) и `SrcBlockParser`
    (`#+BEGIN_SRC lang` → язык, `#+END_SRC`), без новых зависимостей.
- Модель документа (docs/06): `Planning`, `Block(startLine, endLine, kind: DRAWER|SRC)`,
  `Headline(..., planning, properties, startLine, endLine, children)`,
  `OrgDocument(path, lines, roots, blocks)`.
- `OrgParser` — построчный потоковый проход (Sequence/BufferedReader/Iterable):
  - стек заголовков → дерево; `endLine` **эксклюзивный** (следующий заголовок того же/
    меньшего уровня или EOF);
  - планирование привязывается к ближайшему заголовку (первое значение каждого вида);
    planning до первого заголовка игнорируется;
  - `:PROPERTIES:` → map (порядок сохраняется, дубликат → последнее значение); без
    заголовка — непрозрачный drawer; незакрытый блок не съедает следующий заголовок;
  - drawers/src непрозрачны, `:END:` вне drawer — текст, незакрытые блоки — до EOF,
    вложенность вне v1 (первый close закрывает внешний);
  - `blocks` — `[startLine, endLine)` в порядке исходника, `:PROPERTIES:` тоже DRAWER.
- `reparse(doc, changedRange, lines)` — на момент T-022 был correctness-first (полная
  пересборка); **T-024 заменил его инкрементальным окном level-1 секции** (см. раздел
  T-024). Результат по-прежнему всегда равен полному `parse`.
- `OrgLineClassifier`: PLANNING теперь case-insensitive (согласовано с `PlanningParser`).
- Тесты (реально выполнены): **60 тестов, 0 ошибок (10 классов)** — +36 к T-021:
  планирование, свойства, блоки, 21 документ-тест (позиции `nested.org`, все блоки,
  незакрытые блоки, CRLF/BOM/empty, 500 случайных документов), 3 reparse-инварианта.
- docs/06 и docs/08 обновлены моделью, семантикой `endLine`/блоков и reparse.

## Что сделано (M3, T-023)

- Golden-снапшоты outline: `core/parser/src/test/resources/snapshots/*.snap` (7 файлов:
  simple/todo/properties/nested/planning/unicode/links-and-blocks) — нормализованный JSON
  (не сырой текст): `lines`, дерево заголовков с level/позициями/TODO/приоритетом/тегами/
  planning/properties/children и `blocks`. `path` не пишется, ключи properties
  сортируются, LF; свой `SnapshotCodec` без зависимостей (escaping покрыт тестами).
- `large.org` — без гигантского снапшота: `LargeFixtureTest` фиксирует 200 секций × 5
  задач, max уровень 2, точные `startLine`/`endLine` каждой секции/задачи, TODO/A/:work:/
  planning и хвосты.
- Edge-фикстуры: `EdgeFixtureTest` — `empty` (0 roots/blocks), `no-final-newline`
  (2 строки, последняя без `\n`), `crlf` (7 строк, позиции 2/5/7, нет `\r` в значениях).
- `OutlineInvariantTest` на всех 11 фикстурах — вложенность/дизъюнктность диапазонов,
  endLine-семантика (нет заголовков того же/меньшего уровня внутри, на `endLine` — есть),
  дети уровня > родителя, блоки упорядочены/не пересекаются/не выходят за заголовок.
- Update mode: `-DupdateSnapshots=true` или `UPDATE_SNAPSHOTS=1` +
  `--rerun-tasks`; build прокидывает `andromacs.snapshots.dir` и флаг в test JVM; обычный
  прогон падает с diff'ом. Процесс — docs/13.
- Снапшоты сгенерированы update mode и проверены обычным прогоном; спорное поведение
  (приоритет в конце title) зафиксировано как есть.
- Тесты (реально выполнены): **71 тест, 0 ошибок (15 классов)** — +11 к T-022.

## Что сделано (M3, T-024)

- `OrgDocumentReader` (`:core:parser`, чистый JVM): потоковое чтение
  `Path`/`InputStream`/`BufferedReader` → `OrgDocument`, без загрузки файла строкой;
  Path-вариант закрывает свой reader, чужие потоки — нет.
- `OrgDocumentSource` + `PathOrgDocumentSource` (переоткрывает файл на `readLines(range)`;
  `lineCount` считается один раз) + `LinesOrgDocumentSource` (in-memory). Ленивые
  диапазоны для будущего outline-экрана, без Android.
- Настоящий инкрементальный `reparse(doc, changedRange, newLines, totalLines, source)`:
  окно level-1 секции (от содержащей секции до следующего level-1), композиция
  `source` + `newLines`, переиспользование префикса, сдвиг суффикса/блоков на `delta`;
  безопасные fallback на полный parse (нет level-1, невалидный вход, открытый на границе
  блок). Старый full-source overload сохранён.
- Инвариант `reparse == full parse` проверен на всех фикстурах × диапазонах, ручных
  edge-кейсах и **612 случайных последовательных правках** (seed `20261029`).
- Perf-смоук: правка в `large.org` (3 403 строки) читает только ~16 строк своей секции
  (счётчик `OrgDocumentSource`), результат равен полному разбору.
- Тесты (реально выполнены): **92 теста, 0 ошибок (17 классов)** — +21 к T-023:
  +6 reader, +15 incremental (включая случайные правки и perf).

## Что сделано (M3, T-025)

- Навигация Files → Outline без новых зависимостей: ручной back stack в `MainActivity`
  (`rememberSaveable` хранит путь), `FolderSetupRoute` вызывает `onFileClick`, системный
  back/кнопка возвращают к списку; Compose Navigation не добавлялась (2 экрана, ADR не
  нужен).
- `feature.outline`:
  - `OutlineDocumentRepository` + `MirrorOutlineDocumentRepository`: настройки →
    `folder_root_id` → `MirrorStore.read` → `OrgDocumentReader` (ByteArrayInputStream);
  - `OutlineViewModel`: `Loading`/`Loaded`/`Error(ROOT_ID_MISSING|NOT_IN_MIRROR|READ_ERROR)`,
    `retry()`, чтение/парсинг на IO, отмена пробрасывается;
  - `OutlineRoute` создаёт VM по ключу пути и перезагружает при входе.
- `OutlineScreen` (Material3): TopAppBar с именем файла и «Назад», `LazyColumn` с ключом
  `startLine`; отступ по уровню (capped 8), TODO-бейджи (цвета TODO/NEXT/WAITING/DONE,
  кастомные — neutral), приоритет, теги-чипы, планирование, сворачиваемые свойства,
  базовый folding `▸/▾` в памяти; пустой файл → «Нет заголовков»; loading/error/retry.
- Чистая логика в `:core:parser`: `OutlineTree.flatten` (folded subtree, порядок,
  `hasChildren`), `OutlineTree.indentLevel` (cap), `TodoBadges`; +8 JVM-тестов
  (`OutlineTreeTest` 5, `TodoBadgesTest` 3), всего **100 тестов (19 классов)**.
- `:app` unit-тесты `OutlineViewModelTest` (5) и instrumented `OutlineScreenTest` (4)
  написаны, но **не запускались** (нет Android SDK/эмулятора). `:app` не компилировался.
- docs/10 обновлён: переход файл→outline реализован, навигационное решение зафиксировано.

## Что сделано (M3, T-026)

- Чистая модель в `:core:parser`:
  - `FoldingKey(startLine, level)` — стабильный ключ узла; `startLine` уникален в открытом
    документе, `level` защищает от совпадения позиции с другим уровнем после перезагрузки;
  - `FoldingState(collapsed)`: `toggle`, `isCollapsed`, `collapseAll(document)`,
    `expandAll`, `visible(document)`; поддерево скрывается без перепарсинга; независимые
    вложенные toggle сохраняются;
  - `OutlineTree.flatten` переведён на `Set<FoldingKey>` (T-025 API обновлён).
- `:app`:
  - `OutlineViewModel.folding: StateFlow<FoldingState>`, `toggleFolding/collapseAll/expandAll`;
    `load()` сбрасывает folding (in-memory, OQ-006 — без персистентности);
  - `OutlineScreen` получает folding из VM, шеврон/тап — toggle; TopAppBar-меню `⋮` —
    «Свернуть все»/«Развернуть все».
- Тесты (реально выполнены): `FoldingStateTest` (6) — toggle/expand, независимые вложенные,
  collapseAll/expandAll, leaf, `nested.org` 11→2, `large.org` 1200→200 и root→1195;
  **`:core:parser:test` — 106 тестов, 0 ошибок (20 классов)**.
- `:app` `OutlineViewModelTest` (теперь 7) и `OutlineScreenTest` (теперь 5) обновлены/
  дополнены, но **не запускались** (нет SDK/эмулятора); `:app` не компилировался.
- M3 закрыт с оговоркой: JVM-часть (парсер/reader/reparse/folding) зелёная; UI не проверен.
- Подготовлена декомпозиция M4 по S-005: T-027…T-032 (только задачи/backlog, реализация
  не начиналась).

## Что сделано (M4, T-027)

- Новый чистый JVM-модуль `:core:editor` (Kotlin 17, `kotlin-test-junit`, fixtures
  property; новых внешних зависимостей нет), подключён в `settings.gradle.kts`.
- `EditorBuffer` (immutable):
  - `fromBytes`/`fromText`; `lines`, `lineCount`, `lineEndingStyle`, `hadBom`,
    `endsWithNewline`;
  - `text()`/`toBytes()`; `range`/`replaceLine`/`insertLine`/`deleteLine`/`replaceRange`;
  - `isDirty` по сериализованным байтам (правка «туда-обратно» → clean), `markSaved()`.
- OQ-007 решения: стиль по первому `\n`; существующие переносы сохраняются по-строчно
  (включая смешанные), новые строки — по стилю; BOM сохраняется, если был (не
  добавляется); финальный newline сохраняется. `fromBytes → toBytes` байт-в-байт для всех
  11 фикстур, включая `crlf.org`, `no-final-newline.org`, `unicode.org`, `large.org`.
- Тесты (реально выполнены): `EditorBufferTest` — **20 тестов, 0 ошибок**; всего
  `:core:editor:test` 20 (1 класс). `:core:io:test` 160, `:core:parser:test` 106.
- `scripts/check.sh` и `scripts/maybe-run-tests.sh` теперь гоняют
  `:core:io:test :core:parser:test :core:editor:test`.
- `:app`/UI/SAF не трогались — T-028/T-029.

## Что сделано (M4, T-028)

- `:core:editor`: `EditorBuffer.editableText()` (LF для текстового поля) и
  `withEditableText(text)` (замена содержимого с сохранением BOM/стиля/dirty-снимка;
  финальный newline следует тексту). +5 JVM-тестов, всего 25.
- `feature.editor`:
  - `EditorDocumentRepository` + `MirrorEditorDocumentRepository` (settings → mirror root
    id → `MirrorStore.read` → `EditorBuffer.fromBytes`);
  - `EditorViewModel`: Loading/Loaded/Error + retry; `onTextChanged` без парсера;
    content-based dirty; `requestExit`/`confirmDiscard`/`cancelExit`; reload сбрасывает.
- `EditorScreen` (Material3): TopAppBar с именем файла/«Назад»/маркером `●`/disabled
  «Сохранить», `BasicTextField` моноширинный, discard-диалог, loading/error/retry.
  Подсветка заголовков отложена.
- Навигация: в `MainActivity` добавлен флаг `editing` (Files → Outline → Editor);
  в outline TopAppBar — «Редактировать». Back с dirty только после подтверждения;
  сохранение появится в T-029 (кнопка disabled).
- App-тесты написаны, но **не запускались** (нет SDK): `EditorViewModelTest` (7),
  `EditorScreenTest` (4), `OutlineScreenTest` +1 (всего 6). `:app` не компилировался.
- JVM: `:core:editor:test` 25, `:core:parser:test` 106, `:core:io:test` 160 (все зелёные).

## Что сделано (M4, T-029)

- Чистый `SavePipeline` в `:core:io` (`core.io.save`), интерфейсы
  `SaveStateStore`/`SaveMirror`/`SaveExternalFile`:
  - manifest + внешний fingerprint; нет файла → `FILE_MISSING`; расхождение/untracked →
    `Conflict` и **никакой записи**;
  - recovery-копия в зеркало → SAF-запись (atomic/fallback) → `upsert` manifest
    (новый fingerprint, bump revision, `syncedAt`);
  - ошибки SAF → `PERMISSION_DENIED/PROVIDER_ERROR/FILE_MISSING`; при ошибке после
    зеркала — `mirrorWritten=true`, manifest не сдвигается; отмена пробрасывается.
  - решение: `upsert`, а не `updateMetadata` (контент изменился).
- Android:
  - `SafExternalFile`: resolution по относительному пути через DocumentsContract,
    fingerprint через `FileFingerprint.ofStream`, temp+best-effort rename, иначе прямая
    запись с recovery-копией; не проверено на устройстве.
  - `SafSavePipeline` (EditorSaveRepository): settings → root/tree → адаптеры
    FileStateStore/MirrorStore → pipeline, на IO.
  - `AppContainer.mirrorMutex` общий для `SafMirrorSyncEngine` и save pipeline —
    сохранение не гонится с sync.
- Editor UI:
  - `EditorSaveState` (Idle/Saving/Saved/Conflict/Error), `EditorViewModel.save()`:
    при успехе `markSaved` только если буфер не изменился во время записи; conflict/error
    оставляют dirty;
  - `EditorScreen`: активная Save-кнопка (dirty, не Saving), баннер статуса/ошибок;
    конфликт пока баннером, диалог — T-030.
- Тесты (факт): `SavePipelineTest` 15 → `:core:io:test` **175**; app
  `EditorViewModelTest` +3 (всего 10) написан, не запускался (нет SDK); `:app` не
  компилировался. `:core:editor` 25, `:core:parser` 106.

## Что сделано (M4, T-030)

- Чистая модель (`:core:io`):
  - `SaveDecision` (`NO_CONFLICT` / `CONFLICT` / `EXTERNAL_DELETED` / `SAVE_ERROR`) и
    `decideSave(tracked, externalFingerprint)` — матрица preconditions; `SAVE_ERROR`
    выставляется вызывающим кодом при ошибке чтения manifest/fingerprint;
  - `ConflictResolution` — `USE_MINE` / `KEEP_THEIRS` / `SAVE_COPY`;
  - `ConflictOutcome` — `MineSaved(result, recoveryPath)`, `TheirsLoaded(bytes,
    fingerprint, revision)`, `CopySaved(fileName, fingerprint)`, `ConflictAgain(conflict)`,
    `Error(code, message, mirrorWritten)`;
  - `SavePipeline.resolve(conflict, resolution, bytes)` и `saveCopy(path, bytes)`.
- **USE_MINE**: перечитывает внешний fingerprint + байты; если файл снова изменился после
  диалога → `ConflictAgain` без записи. Внешние байты сначала пишутся в recovery-папку
  зеркала `.conflict-backups/<dir>/<name>.conflict-<UTC>.org`, затем обычный save;
  `.conflict-backups/` исключена из `MirrorOrphans`, поэтому copy не исчезает при sync.
- **KEEP_THEIRS**: внешние байты читаются (нет файла → `FILE_MISSING`), пишутся в зеркало,
  manifest `upsert` (новый fingerprint/revision); внешний файл не пишется. ViewModel
  заменяет буфер внешним содержимым → dirty снимается.
- **SAVE_COPY**: sibling-копия `conflictCopyName(name, now, attempt)`; при занятом имени
  `-1`, `-2`… (никогда не перезаписывает), оригинал и manifest не меняются. ViewModel
  оставляет оригинал dirty и показывает имя копии.
- **FILE_MISSING**: явное действие «Сохранить копию» в баннере; файл под исходным именем
  автоматически не «воскрешается» (создаётся sibling-копия).
- Android:
  - `SafExternalFile.readCurrentBytes/copyExists/createCopy`; родительская папка
    резолвится независимо от существования оригинала;
  - `SafSavePipeline.resolve/saveCopy` под тем же общим `mirrorMutex`;
  - `EditorSaveState.TheirsLoaded`/`CopySaved(fileName)`; `resolveConflict()`/`saveCopy()`;
  - `EditorScreen`: AlertDialog «Моя версия / Внешняя версия / Сохранить копию» (dismiss
    ничего не пишет), баннеры «Загружена внешняя версия» / «Сохранена копия: …».
- Тесты (факт): `SavePipelineTest` 15 → 24 (+9); `SaveDecisionTest` +5;
  `MirrorOrphansTest` +1; `ConflictCopyNameTest` +1 → `:core:io:test` **191**, 0 ошибок.
  App: `EditorViewModelTest` +4 (всего 14), `EditorScreenTest` +1 (всего 7) — написаны,
  **не запускались** (нет SDK); `:app` не компилировался.

## Что сделано (M4, T-031)

- `:core:editor.EditHistory` — snapshot-стек ссылок на immutable `EditorBuffer`:
  - `record`/`undo`/`redo`, `canUndo`/`canRedo`, `reset`;
  - лимит **100 шагов** + **16 MiB** сериализованного содержимого; current не вытесняется,
    минимум один undo сохраняется;
  - `markSaved()` перебазирует dirty-baseline **всех** снапшотов → undo к сохранённому
    clean, дальше — dirty; `KEEP_THEIRS` сбрасывает историю;
  - `EditorBuffer.withSavedBaseline` (internal).
- `EditorViewModel`: `historyState`, `undo()/redo()`; history создаётся при load,
  пишется на каждый `onTextChanged`, сохраняется после save.
- `EditorScreen`: кнопки `↶/↷` в TopAppBar, disabled по canUndo/canRedo и во время save.
- Ограничение: курсор/selection не восстанавливаются (UI на `BasicTextField(String)`).
- Тесты (факт): `EditHistoryTest` 9 → `:core:editor:test` **41**; app
  `EditorViewModelTest` +3 (17), `EditorScreenTest` +1 (8) — написаны, **не запускались**.

## Что сделано (M4, T-032)

- `:core:editor.CaptureFormat`: запись `* yyyy-MM-dd HH:mm:ss` + текст; сохранение
  BOM/CRLF/Unicode, пустая строка-разделитель, финальный newline, blank-заметка
  отклоняется. Путь capture фиксирован: `inbox.org` (константа, `ScanPath`).
- `:core:io`:
  - `SaveExternalFile.create` + `SavePipeline.create` — создание отсутствующего файла
    через SAF, зеркало → SAF → upsert revision; если файл уже есть — Conflict.
  - `CapturePipeline` — read/append/create, повтор при FILE_MISSING/гонке, при конфликте
    перечитывает последнюю версию, дописывает и сохраняет через T-030 USE_MINE
    (recovery-копия внешней версии). До 3 попыток.
- Android:
  - `SafExternalFile.create` (DocumentsContract.createFile), `SafSavePipeline` реализует
    `CaptureRepository` на том же `mirrorMutex`;
  - `feature.capture`: `CaptureViewModel` (blank guard, Saving/Error/Completed) и
    `CaptureScreen` (многострочный ввод, «Добавить в inbox.org»);
  - FAB «+» на списке, возврат + refresh + баннер «Создан/Заметка добавлена».
- Тесты (факт): `CaptureFormatTest` 7, `CapturePipelineTest` 6, `SavePipelineTest` +3
  (27) → `:core:io:test` **200**, `:core:editor:test` **41**. App
  `CaptureViewModelTest` 4, `CaptureScreenTest` 3 — написаны, **не запускались**.

## Что сделано (M5, T-033)

- **KSP/Room:** KSP **2.3.12**, `room-compiler` **2.8.5**; plugin KSP только в `:app`.
  `:app:tasks` конфигурируется на Gradle 8.14.6. `room-testing` добавлен в каталог, но
  не подключён (не используется). ADR-0008/DECISIONS обновлены.
- **Схема** (`:app/core/database`, version 1, `exportSchema=false`,
  destructive migration):
  - `org_files`: `relativePath` PK, `sha256Hex`, `sizeBytes`, `mtimeMillis?`,
    `syncedAtMillis`;
  - `headlines`: `id` PK auto, `filePath`, `headlineIndex`, `level`, `todoKeyword`,
    `priority`, `title`, `tags` (JSON), `startLine`, `endLine`, `plannedDate?`;
  - индексы `(filePath,startLine)` unique, `todoKeyword`, `plannedDate`;
  - `agenda_entries` осознанно отложена до M6; `plannedDate` — raw deadline/scheduled.
- **DAO:** один `IndexDao` (abstract class), чтобы `replaceFile` был `@Transaction`:
  upsert file + delete старых + insert; `deleteFile`/`clear`; поиск `searchByTitle`
  (LIKE NOCASE), `getByTodo`, `getPlanned`; `AppContainer` отдаёт `appDatabase/indexDao`.
- **Маппинг** в `:core:parser` (`OrgIndexMapper`, `TagJsonCodec`) — чистые rows без
  Room/Android; `:app` копирует поля в `@Entity`.
- Тесты (факт): `OrgIndexMapperTest` **8** → `:core:parser:test` **114**; `:core:io` 200,
  `:core:editor` 41. `IndexDaoTest` 6 (Robolectric, in-memory Room) написан,
  **не запускался**; KSP/Room **не компилировались** (нет SDK).

## Что сделано (M5, T-034)

- **Чистый `OrgIndexer`** (`:core:parser`, за интерфейсами, без Room/Android):
  - вход `IndexFile` + `OrgIndexStore` + reader + fingerprint source;
  - skip неизменённых **без чтения документа**; new/modified → parse → map → store;
  - re-check фактического fingerprint перед записью; изменение → ошибка без записи,
    исчезновение → удаление строки;
  - удаление stale-путей после прохода; per-file errors не останавливают проход;
  - `onProgress` на файл, `isCancelled` между файлами; `IndexResult` с
    `indexed/skipped/removed/errors/cancelled`.
- **Android:** `SafOrgIndexer` (mirror + manifest + общий `mirrorMutex`, IO),
  `RoomOrgIndexStore`, `IndexWorker` (unique `andromacs-org-index`, `REPLACE`, backoff),
  `IndexStatusStore`/`IndexStatus`.
- **Запуск:** после foreground sync (`FolderSetupViewModel`), после background sync
  (`MirrorSyncWorker`), после успешного save/capture/конфликтного сохранения
  (`SafSavePipeline.onIndexInvalidated`); очередь уникальная.
- **Без новых зависимостей:** `:core:parser` остаётся без coroutines; Room-адаптер
  использует `runBlocking` на IO. (Это осознанный компромисс.)
- Тесты (факт): `OrgIndexerTest` **8** → `:core:parser:test` **122**; `:core:io` 200,
  `:core:editor` 41. Room/WorkManager не компилировались/не запускались.

## Что сделано (M5, T-035)

- **OQ-004 решён:** M5 ищет только заголовки через Room `headlines` + LIKE; тело/FTS5
  отложены (нет body-индекса, скан не масштабируется). Схема Room не менялась.
- **Чистая модель** (`:core:parser`): `SearchQuery` (нормализация, terms, todo/planned,
  limit 50), `SearchResult` (filePath/startLine/headline/context/matchKind),
  `OrgSearch` — фильтры, exact > prefix > substring, стабильный порядок.
- **Repository/VM:** `RoomSearchRepository` (`searchByTitle` + Unicode fallback,
  `indexStale` по manifest fingerprint), `SearchRepository`, `SearchViewModel`
  (debounce 250 ms, пустой запрос без БД, loading/stale/error/retry),
  `AppContainer.searchRepository`.
- **Навигация:** `OutlineRoute/OutlineScreen(initialStartLine)` + `LazyListState`
  прокручивает к первому заголовку с `startLine >= target`; `MainActivity` хранит
  `openAtLine`. Экран поиска/подключение результата — T-036 (done).
- Тесты (факт): `OrgSearchTest` **9** → `:core:parser:test` **131**; `:core:io` 200,
  `:core:editor` 41. App `SearchViewModelTest` 3 и instrumented `OutlineScreenTest` +1
  написаны, **не запускались**; Room/UI не компилировались.

## Что сделано (M5, T-036)

- **SearchScreen/SearchRoute** (`feature.search`): поле ввода, результаты с TODO-бейджем,
  подсветкой, файлом и 1-based строкой; empty/loading/error; баннер `indexStale` с
  «Переиндексировать»; строка `IndexStatus` (`N/M`, готово, ошибки).
- `SearchHighlighter` (`:core:parser`): все вхождения термов, case-insensitive, Unicode,
  merge overlaps.
- **Вход:** кнопка «Поиск» в шапке списка файлов. **Навигация:** результат → Outline с
  `openAtLine`; Back из Outline возвращает в поиск, из поиска — к списку.
- Тесты (факт): `SearchHighlightTest` **4** → parser **135**; `:core:io` 200,
  `:core:editor` 41. App `SearchScreenTest` 5, `SearchViewModelTest` 3, `OutlineScreenTest`
  7 — **не запускались**; Compose/Room не компилировались.

## Что сделано (M6, T-037)

- `AgendaDate`/`AgendaDateParser` (`:core:parser`): ISO, active `<...>`, inactive `[...]`;
  weekday/time/repeater игнорируются, нестандартное → `null`; валидация через
  `LocalDate`; DEADLINE > SCHEDULED, CLOSED не даёт дату.
- `AgendaEntry` + `AgendaEntryMapper`: file/line/title/todo/due, предикаты
  overdue/today/week с инъекцией `today` и exclusive `weekEnd` (default +7 дней).
- Тесты (факт): `AgendaDateTest` **9** → `:core:parser:test` **144**; `:core:io` 200,
  `:core:editor` 41. OQ-002/S-007 обновлены.

## Что сделано (M6, T-038)

- `AgendaSelector`/`AgendaGroups` (`:core:parser`): кандидаты TODO != DONE
  (case-insensitive; CANCELLED считается активным), группы Overdue/Today/ThisWeek
  (weekEnd exclusive)/NoDate, сортировка dueDate→filePath→startLine.
- `AgendaRepository`/`RoomAgendaRepository`: SQL-кандидаты
  `todoKeyword IS NOT NULL AND UPPER(todoKeyword) != 'DONE'`, затем чистый selector;
  `AppContainer.agendaRepository`.
- Тесты (факт): `AgendaSelectionTest` **9** → `:core:parser:test` **153**; `:core:io` 200,
  `:core:editor` 41. Room-запросы/интеграция не компилировались (нет SDK).

## Что сделано (M6, T-039)

- `AgendaView` (`:core/parser`): Today = Overdue + Today; Week = Overdue + Today +
  ThisWeek + NoDate; пустые секции скрыты, counts.
- `AgendaViewModel`: mode/loading/error/groups, `todayProvider`, refresh/retry на IO,
  setMode без перезагрузки.
- `AgendaRoute`/`AgendaScreen`: FilterChip «Сегодня/Неделя», секции с counts, строки
  TODO/title/date/file, tap → `onOpen(filePath,startLine)`, empty/error, IndexStatus.
- Вход «Agenda» в Files; `MainActivity` открывает Outline с `openAtLine`, Back возвращает
  в Agenda.
- Тесты (факт): `AgendaViewTest` **4** → `:core:parser:test` **157**; `:core:io` 200,
  `:core:editor` 41. App `AgendaViewModelTest` 4, `AgendaScreenTest` 5,
  `FolderSetupScreenTest` +1 — **не запускались**; Compose не компилировался.

## Что сделано (M6, T-040)

- `AgendaViewModel.scheduleRefresh()` — debounce 350 мс с отменой предыдущего Job;
  `refresh()` отменяет предыдущий load.
- `AgendaRoute` подписан на финальные `IndexStatus` (`!running`) и `MirrorStatus`:
  sync/save/capture → IndexWorker → agenda reload; начальные значения пропускаются.
- Back stack: Files → Agenda → Outline → Editor; Back возвращает по цепочке
  (`openedFromAgenda`), search/agenda/files флаги взаимоисключаются; проверено ревью.
- Тесты: app `AgendaViewModelTest` +1 (debounce), всего 5; UI/навигация — заготовки,
  не запускались. Parser 157, io 200, editor 41.
- M6 закрыт с оговоркой «Android/Room/WorkManager/UI не проверены».

## Что сделано (M7, T-041)

- Новый `:core:emacs` (JVM 17; depends on `:core:io`; с T-048 — ещё на `:core:parser`
  для общих agenda-моделей), подключён в settings/check.
- Ручной JSON/NDJSON без внешних зависимостей; JSON-RPC 2.0 `RpcRequest`/`RpcResponse`/
  `RpcError`; unknown fields ignored, malformed → parse error.
- Typed calls/params/results для всех 11 методов; `EmacsCall.toRequest(id)`.
- `MirrorPath` (ScanPath + запрет `~`), `PayloadGuard` (64 KiB message, 16 KiB patch,
  forbidden content/body/text/bytes), коды `-32700…-32004`.
- Тесты (факт): `JsonRpcCodecTest` 7, `ProtocolGuardTest` 6 → `:core:emacs:test` **13**;
  io 200, parser 157, editor 41. `check.sh` гоняет `:core:emacs:test`.

## Что сделано (M7, T-042)

- `EmacsEngine` + `EngineAvailability`/`EngineResult`/`DEFAULT_TIMEOUT = 10 s`;
  typed suspend-методы для hello/status/file index/file changed/outline/agenda/capture/
  refile/export/cancel/shutdown.
- `NoopEmacsEngine`: UNAVAILABLE, все вызовы `-32004`, без побочных эффектов.
- `FakeEmacsEngine`: FIFO `FakeReply` (success/error/timeout/unavailable), delayMillis,
  setAvailability; shutdown → UNAVAILABLE; пустая очередь/timeout.
- В `:core:emacs` добавлен `kotlinx-coroutines-core` (чистый JVM) для Flow/delay.
- Тесты (факт): `EmacsEngineTest` **6** → `:core:emacs:test` **19**; io 200, parser 157,
  editor 41. Клиент/транспорт — T-043.

## Что сделано (M7, T-043)

- `EmacsTransport` (connect/send/receive/cancel/close) + in-memory `LineTransport` для
  JVM-тестов; реальный канал — M8.
- `EmacsEngineClient`: очередь (max 8, busy `-32003`), timeout (`-32002`), монотонные id
  с отбрасыванием чужих/дублей, availability STARTING→AVAILABLE/UNAVAILABLE, recovery
  через hello, backoff только idempotent, cancel активного и shutdown/close.
- `EmacsResultCodec` для типизированных результатов.
- Тесты (факт): `EmacsEngineClientTest` **11** → `:core:emacs:test` **30**; io 200,
  parser 157, editor 41. Реальный транспорт/Android — M8.

## Что сделано (M7, T-044)

- `AppContainer.emacsEngine = NoopEmacsEngine()` — seam для M8; `:app` зависит от
  `:core:emacs`; реальный процесс/сокет не запускается.
- В шапке списка файлов — строка availability (`emacs-status`): доступен/запускается/
  недоступен; informational, не блокирует.
- Точки M8: `emacs_engine_enabled`, реальный транспорт, settings, `agenda/build`,
  сверка ревизий (T-045…T-049).
- Тесты: core emacs 30; app `FolderSetupScreenTest` +1 (всего 14) — **не запускался**;
  `:app`/Compose не компилировались. M7 закрыт с оговоркой.

## Что сделано (M8, T-045)

- `StdioEmacsTransport` — NDJSON over child stdin/stdout: send+flush, `readLine` с
  LF/CRLF/пустыми строками, EOF/IOException → null, idempotent close; `cancelActive`
  no-op (не закрывает stdin); blocking-read limitation задокументирована.
- `ProcessSpecBuilder` — argv `List<String>` без shell, безопасный workingDir/env,
  path-аргументы только mirror/whitelist, `~`/NUL запрещены.
- Unix socket **не реализован**: Android/JDK-различия; контур и Android launcher — T-046.
- Тесты (факт): `StdioEmacsTransportTest` 5, `ProcessSpecTest` 6 →
  `:core:emacs:test` **41**; io 200, parser 157, editor 41.

## Что сделано (M8, T-046)

- DataStore: `emacs_engine_enabled` (default `false`) + `emacs_engine_command`
  (default `null`) в `FolderSettings`/`FolderSettingsRepository`/
  `DataStoreFolderSettingsRepository`.
- `:core:emacs`: `EmacsEngineConfig`, `EmacsEngineFactory` (Noop при выключенном флаге,
  пустой/невалидной команде или ошибке launcher'а; иначе `EmacsEngineClient` +
  `StdioEmacsTransport`), `EmacsEngineProvider` (`StateFlow`, `reconfigure` со
  `shutdown` старого движка), `EmacsProcessLauncher`/`JvmProcessLauncher` (argv без
  shell, env whitelist, stderr DISCARD).
- `:app`: ленивый `emacsEngineProvider`, `refreshEmacsEngine()` (старт приложения),
  `emacsEngines: StateFlow` в `MainActivity`; `AndromacsApplication.onCreate` читает
  флаг в фоне. Settings UI/Android-запуск не проверены (нет SDK).
- Тесты (факт): `EmacsEngineFactoryTest` 9, `JvmProcessLauncherTest` 3 →
  `:core:emacs:test` **53**; io 200, parser 157, editor 41. Тест DataStore-флагов в
  `:app` добавлен, но **не запускался**.

## Что сделано (M8, T-047)

- `:core:emacs`: `EmacsCommandValidator`/`EmacsCommandValidation` — абсолютный путь,
  отказ `~`, shell-метасимволов, пробелов, NUL, пустой строки (типизированные причины);
  фабрика использует валидатор; `EmacsEngineProvider.restart()` для retry.
- `feature.settings`: `SettingsViewModel` (загрузка настроек, live-валидация, `save` →
  DataStore → `refreshEmacsEngine()`, `hello` для версий, retry/shutdown, notice/ошибки)
  и `SettingsScreen`/`SettingsRoute` (switch, поле пути, статус-карточка, кнопки).
- Навигация: кнопка «Настройки» в шапке Files (`files-settings`), ветка `SettingsRoute`
  в `MainActivity`, Back → Files.
- Попутно найден и исправлен дефект: несбалансированная `}` в шапке Files
  (`FolderSetupScreen.kt`) — `:app` не компилировался независимо от T-047;
  отдельный коммит `fix(files)`.
- Тесты (факт): `EmacsCommandValidationTest` 8 + provider restart 1 →
  `:core:emacs:test` **62**; io 200, parser 157, editor 41. `:app`
  `SettingsViewModelTest` 7 и instrumented `SettingsScreenTest` 5 добавлены, но
  **не запускались** (нет SDK).

## Что сделано (M8, T-048)

- `:core:emacs`: `EmacsAgendaMapper` (engine entries → `HeadlineIndexRow` → общий
  `AgendaSelector`: одинаковые DONE-фильтр/даты/секции/порядок; небезопасные пути
  отбрасываются), `EmacsAgendaSource` (availability-проверка, `agendaBuild` в
  `withTimeoutOrNull`, таймаут 1 с, payload только `query`), `AgendaLoader`
  (Emacs → native fallback, `AgendaSource`, `engineError`).
- `:app`: `AgendaViewModel` через `AgendaLoader`, состояние `source`/`engineError`;
  `AgendaRoute`/factory принимают `emacsAgendaSource`; `AppContainer.emacsAgendaSource`
  резолвит текущий движок; строка `agenda-source` в UI.
- Тесты (факт): `EmacsAgendaTest` 12 → `:core:emacs:test` **74**; io 200, parser 157,
  editor 41. `:app` `AgendaViewModelTest` +4 и instrumented `AgendaScreenTest` +2 —
  **не запускались** (нет SDK).
- `:core:emacs` теперь зависит от `:core:parser` (внутренняя зависимость, без сети).

## Что сделано (M8, T-049)

- `:core:emacs`: `MirrorToEngineSync` — manifest-дифф (`path → revision`), `file/index`
  для неизвестных, `file/changed` для изменённых (без patch/range), удаления не
  передаются (v1), небезопасные пути отбрасываются, события не накапливаются
  (`EngineUnavailable`), ошибка останавливает проход и резюмируется; `isFresh`;
  `EmacsAgendaSource` freshness-гейт (`Stale` → нативный agenda).
- `:app`: `EmacsMirrorIndexer` (настройки+manifest, no-op при выключенном флаге),
  хуки `SafMirrorSyncEngine.onSynced` и `SafSavePipeline.onMirrorChanged`
  (fire-and-forget в `applicationScope`), `hello`+`reconcileCurrent` при
  включении/рестарте движка, `AgendaUiState.engineStale` + строка источника.
- Тесты (факт): `MirrorToEngineSyncTest` 8, `EmacsAgendaTest` +2 →
  `:core:emacs:test` **84**; io 200, parser 157, editor 41. `:app` VM +1 — не запускался.
- **M8 закрыт** (с оговоркой): реальный процесс/Emacs/Compose не проверялись.
- M9: спека S-009 accepted, задачи T-050…T-056 созданы; T-050 (refile) done.

## Что сделано (M9, T-050)

- `:core:editor`: `RefileEngine` — перенос `[start,end)` с выравниванием уровней на
  `target.level + 1` (корень → 1), same-file пересчёт индекса, CRLF/BOM/final-newline
  через `EditorBuffer`, пустые строки без дублей; отказы self/descendant/невалидные.
- `:core:io`: `SavePipeline.preflight` + `RefileCommit` — preflight обоих файлов,
  при конфликте ничего не пишется, rollback source при ошибке target.
- `:app`: `MirrorRefileRepository` (manifest↔зеркало проверка, native path),
  `SafSavePipeline.refile`, `feature.refile` (VM/экран выбора файла/заголовка),
  долгий тап «Перенести…» в outline, навигация в `MainActivity`.
- Тесты (факт): `RefileEngineTest` 10 → editor **51** (было 41);
  `RefileCommitTest` 7 → io **207** (было 200). `:app` `RefileViewModelTest` 7 и
  instrumented `RefileScreenTest` 4 — **не запускались** (нет SDK).
- Движковый `refile/run` отложен (сайдкара нет; движок не должен писать файлы).

## Что сделано (M9, T-051)

- `:core:editor`: `PropertiesEditor` (read/set/remove/clear) над `EditorBuffer`:
  порядок «заголовок → planning → drawer», канонические строки для изменённых/новых
  ключей, неизменённые строки байт-в-байт, idempotent set, удаление последнего
  свойства вместе с drawer'ом, валидация ключей/значений, malformed-детект,
  CRLF/BOM/final-newline.
- `:app`: `MirrorPropertiesRepository` (снапшот + manifest-проверка, diff-применение,
  один `SafSavePipeline.save`, конфликты как ошибки), `feature.properties`
  (VM/экран ключ-значение, live-валидация), вход «Свойства…» в меню заголовка;
  после сохранения outline перечитывается (`refreshKey`).
- Тесты (факт): `PropertiesEditorTest` 16 → `:core:editor:test` **67**;
  `:app` `PropertiesViewModelTest` 8 и instrumented `PropertiesScreenTest` 4 —
  **не запускались** (нет SDK).
- Решение: PROPERTIES создаётся после planning (Org), а не до него; multiline-значения
  вне v1.

## Что сделано (M9, T-052)

- `:core:editor`: `ClockEngine` — `clockIn`/`clockOut`/`totalTime`/форматирование
  времени; Org-формат `[YYYY-MM-DD Day HH:MM]`, один активный clock на файл,
  `--HH:MM` в тот же день и полный timestamp через полночь, `:LOGBOOK:` последним
  drawer'ом (после planning/PROPERTIES), totals по закрытым интервалам поддерева.
- `:app`: `ClockRepository`/`MirrorClockRepository` (manifest-проверка, один файл через
  `SafSavePipeline`), `OutlineViewModel` (`clockTotals`/`clockFailure`, clockIn/out,
  reload), `OutlineScreen` (меню «Начать/Остановить отсчёт», строка «Время: …»,
  ошибки). Время инжектируется (`now`), устройство использует локальное.
- Тесты (факт): `ClockEngineTest` 14 → `:core:editor:test` **81**;
  `:app` `OutlineViewModelTest` +4 и instrumented `OutlineScreenTest` +2 —
  **не запускались** (нет SDK).

## Что сделано (M9, T-053)

- `:core:parser`: `OrgLink` + `OrgLinkParser` (`[[target][desc]]`, схемы, позиции,
  malformed/вложенные скобки игнорируются).
- `:core:io`: `LinkResolver` — безопасные относительные пути (`.`/`..` только внутри
  зеркала, absolute/`~`/`\`/выход за корень отклоняются), `::NN` → 0-based,
  `::*Heading`, internal/bare, `id:` → unsupported (OQ-015), external не открывается;
  `:core:io` получил внутреннюю зависимость `:core:parser`.
- `:app`: `OutlineViewModel.resolveLink`/`headlineLine`, кликабельные ссылки в заголовках
  (`LinkAnnotation`), переход к файлу/строке через `MainActivity`, скролл к заголовку в
  текущем файле, диалог внешней ссылки с копированием (без intent/сети), сообщения для
  `id:`/битых/ненайденных.
- Тесты (факт): `OrgLinkParserTest` 10 → parser **167**; `LinkResolverTest` 11 →
  io **218**. `:app` `OutlineViewModelTest` +3 и instrumented `OutlineScreenTest` +1 —
  **не запускались** (нет SDK).

## Что сделано (M9, T-054)

- `:core:editor`: `CaptureTemplate`/`CaptureTemplates` (рендеринг `%t/%T/%U/%?/%%`,
  валидация, default inbox), `CaptureTemplateCodec` (ручной JSON, толерантный decode),
  `CaptureFormat.appendEntry`.
- `:core:io`: `CapturePipeline(createIfMissing = false)` для custom-шаблонов (ошибка
  `FILE_MISSING` вместо создания файла).
- `:app`: `CaptureTemplateRepository` + DataStore (`capture_templates`), встроенный inbox,
  `SafSavePipeline.captureTemplate` (рендер → save pipeline, index/engine notify),
  чипы шаблонов в capture, менеджер шаблонов (CRUD, валидация) и вход из настроек.
- Движковый `capture/run` не используется (сайдкара нет; движок писал бы файлы вне
  pipeline) — нативный путь единственный.
- Тесты (факт): `CaptureTemplateTest` 11 → editor **92**; `CapturePipelineTest` +1 →
  io **219**. `:app` VM/DataStore/UI-тесты написаны, **не запускались** (нет SDK).

## Что сделано (M9, T-055)

- `:core:parser`: `AgendaEntry.tags`, `TagJsonCodec.decode`, `AgendaFilter`/
  `AgendaFilters` (TODO/теги: OR внутри, AND между, пустой = M6; available-списки).
- `:core:emacs`: `EmacsAgendaSource.loadQuery` — только query в `agenda/build`,
  AVAILABLE+freshness-гейт.
- `:app`: `AgendaViewModel` — фильтры (TODO локально, теги → нативный путь), query-режим
  с сообщениями (`ENGINE_REQUIRED/UNAVAILABLE/MIRROR_STALE/QUERY_FAILED`), сброс query,
  retry; `AgendaScreen` — чипы фильтров, поле/кнопки query, сообщения.
- Тесты (факт): `AgendaFilterTest` 9 → parser **176**; `EmacsAgendaTest` +2 →
  emacs **86**. `:app` VM +8 и instrumented +4 — **не запускались** (нет SDK).

## Что сделано (M9, T-056 — финальный регресс/закрытие)

- Регресс: `./scripts/check.sh` — **SUCCESS** (Android SKIP); JVM **573 теста**
  (io 219, parser 176, editor 92, emacs 86), 0 failures/errors; `./gradlew tasks` —
  конфигурация без SDK успешна; Gradle 8.14.6, JDK 17.0.20, 146 коммитов до T-056.
- Аудит: навигация `MainActivity` (captureTemplates → properties → refile → settings →
  capture → search → agenda → files/outline → editor) и wiring `AppContainer`
  согласованы; все задачи/спеки/разделы CHANGELOG на месте.
- Исправления без изменения логики: `BackHandler` добавлен на Search/Agenda/Capture/
  Settings/Properties/Refile/CaptureTemplates (раньше system back закрывал Activity);
  убран дублирующий KDoc в `AppContainer`.
- Решение AC-4: M10 **не декомпозировался** — проект закрыт; направления остаются в
  BACKLOG/OPEN-QUESTIONS.
- S-009 → implemented; roadmap M9 ✅; README обновлён; M9/проект закрыты с оговоркой.

## Что сделано (M10, T-057…T-061 — встроенный Emacs)

- **Решение:** ADR-0012 → `accepted` (Amendments с фактическими решениями),
  DECISIONS, OQ-001 закрыт (внешняя команда остаётся override); спека
  [S-010](specs/S-010-bundled-emacs-engine.md).
- **Сборка (`scripts/emacs-dist.py`, `app/emacs-dist/`):**
  - пиннинг 20 Termux-пакетов × 2 ABI в `packages.tsv` (URL/версия/sha256/size);
  - скачивание в `~/.gradle/caches/emacs-dist/` с проверкой sha256 (несовпадение
    → падение сборки), разбор `.deb` (ar + tar), идемпотентность (`up to date`);
  - ELF `DT_NEEDED`-замыкание (19 библиотек), имена → `lib*.so`, `DT_RUNPATH` →
    `$ORIGIN` (AGP пакует только `lib*.so`; проверено на устройстве);
  - `jniLibs/<abi>/libemacs.so` (Termux `emacs` 31.1-3) + библиотеки;
    `assets/emacs/emacs-31.1-3-data.zip` (lisp/etc без `.el.gz` и GUI-ассетов);
  - Gradle: задача `prepareEmacsDist` (Exec), `srcDir` jniLibs/assets,
    ABI-splits `arm64-v8a`+`x86_64`, `jniLibs.useLegacyPackaging = true`,
    `noCompress += "zip"`, `BuildConfig.EMACS_DIST_VERSION/EMACS_DIST_BUNDLED`,
    `-PskipEmacsDist`/`-PemacsDistOffline`;
  - GPL-пакет: `MANIFEST.md` (провенанс/offer of source) и
    `COPYING-GPL-3.0.txt`; бинарники в репозиторий не коммитятся.
- **Рантайм (`:core:emacs`, `:app`):** `BundledEmacs`/`BundledEmacsInstall`/
  `BundledEmacsStatus`; `EmacsEngineConfig.bundled`; фабрика: пустая команда →
  встроенный, валидная → внешний, невалидная явная → Noop;
  `EMACSLOADPATH`/`EMACSDATA` в whitelist, путь моста — через
  `allowedArgumentPaths`; `BundledEmacsInstaller` (zip → `filesDir/emacs/<version>`
  со штампом, zip-slip-защита, IO+Mutex); `AppContainer` (распаковка при
  включении, `hello` с `DEFAULT_TIMEOUT`, логи `AndromacsEmacs`).
- **Мост (`app/src/main/assets/emacs/andromacs-bridge.el`, GPL-3.0-or-later):**
  NDJSON JSON-RPC 2.0; `read-string`/`send-string-to-terminal` (batch stdin и
  flush); `hello`/`status`/`cancel`/`shutdown`, остальные — `-32601`, битый JSON —
  `-32700`, внутренняя ошибка — `-32603`.
- **Настройки/UI:** строка режима (`emacs-mode`) «встроенный Emacs 31.1-3» /
  «внешняя команда», сохранение с пустым полем, статус/версии, честное сообщение
  для сборки без встроенного движка; строка `emacs-status` в списке файлов.
- **Найдено и исправлено на реальном устройстве:** `Redirect.DISCARD` отсутствует
  в Android (`NoSuchFieldError`, падение) → дренаж stderr в daemon-поток и
  `catch (Throwable)` в фабрике; клиент отправлял NDJSON с `\n` в транспорт,
  который добавляет LF сам → исправлено (`encodeRequest`) + регресс-тест.
- **Попутно (для зелёного `./gradlew test` / `check.sh`):** исправлены устаревшие
  `app/src/test` (CaptureViewModelTest: JUnit-порядок аргументов, `inner class`);
  `ManifestSmokeTest` теперь проверяет отсутствие INTERNET/dangerous и пинит
  набор нормальных разрешений от WorkManager/androidx; `SettingsViewModel`
  (валидация только для включённого движка, один `hello` на инстанс, не
  перетирать версии при re-emission, игнорировать availability заменённого
  движка); lint-ошибки `LocalContextGetResourceValueCall` в `OutlineScreen`.
- **Тесты (факт):** `:core:emacs` 96 (было 86: +9 `BundledEmacsTest`, +1 регресс
  транспортного фрейминга); всего **885** (io 219, parser 176, editor 92, emacs 96,
  app 302), 0 failures. `scripts/check.sh` — SUCCESS (lint+assembleDebug+test).
- **Чистая установка:** после `adb uninstall`/`install` флаг выключен (дефолт
  ADR-0005) — каталог `files/emacs` не создаётся и процесс не стартует; после
  включения флага — распаковка 1.2 с, затем `hello` за ~0.3 с.
- **E2E (эмулятор `andromacs_test`, arm64-v8a, API 35):** установка
  `andromacs-app-debug-arm64-v8a.apk` (имя сборки — T-125); включение флага;
  распаковка ≈1.2 с (первый раз),
  1–12 мс далее; процесс `libemacs.so` под uid приложения; logcat:
  `emacs engine ready: GNU Emacs 31.1 / andromacs-bridge 1 (protocol 1)`;
  настройки: «Режим: встроенный Emacs 31.1-3», «Emacs-движок: доступен»;
  транскрипт hello/status/-32601 — в [docs/09](09-emacs-bridge.md).
- **Размеры:** APK 14.3 MB → **43.97 MB** (arm64-v8a) / 44.22 MB (x86_64);
  zip lisp ≈22.5 MB, jniLibs ≈13.5 MB на ABI, распакованные данные ≈85 MB.
- **Оговорки:** x86_64-бинарник собран, но не запускался (нет x86_64-эмулятора);
  юридический разбор GPLv3 до публичного релиза; ручной прогон всех экранов с
  включённым движком (agenda/capture) не делался — мост пока отвечает `-32601`
  на всё, кроме hello/status, и приложение использует нативный путь.

## Что сделано (M11, T-062…T-068 — семантические методы движка)

- **Спека/решение:** S-011 accepted → implemented; уточнения в §12 (query = org
  MATCH, источник — обход зеркала, DEADLINE > SCHEDULED, лимиты); OQ-016 закрыт
  (таймаут 3 s, лимит 2000 entries/60 000 байт, `truncated`); ADR не менялись
  (протокол S-008 v1 без изменений, поле аддитивное).
- **T-062 `agenda/build`:** мост обходит зеркало (корень = каталог со
  `state.tsv`), пути относительно корня; `org-map-entries` с MATCH; пустой query
  = активные TODO (TODO/NEXT/WAITING, кроме DONE — как нативный парсер);
  `${path,startLine,title,date(ISO),todo}`; DEADLINE приоритетнее SCHEDULED
  (в т.ч. на разных строках planning-блока); хвостовой `[#A]` срезается.
  org загружается лениво — `hello` остаётся быстрым.
- **Self-test моста:** `emacs/tests/andromacs-bridge-self-test.el` — 36 проверок
  (golden на fixtures: даты/уровни/DONE/кириллица/JSON-round-trip, лимиты,
  traversal/absolute/отсутствующий файл/неизвестный метод/битый JSON, entry-limit)
  + раннер `scripts/emacs-bridge-selftest.sh` (adb + run-as, реальный
  `libemacs.so`, fixtures в приватном каталоге приложения, уборка после).
- **T-063 лимиты:** таймаут 1 s → 3 s (`EmacsClientConfig.agendaTimeout`);
  entry-limit 2000 + байтовый бюджет 60 000 с усечением до сериализации;
  `truncated` в `AgendaBuildResult`/`OutlineQueryResult` (аддитивно),
  `AgendaLoadResult.truncated` → `AgendaUiState.truncated` → строка в UI.
- **T-064 `file/index`/`file/changed`:** in-memory org-индекс, `{indexed,
  elapsedMs}`/`{ok:true}`; путь проверяется мостом, отсутствующий файл → `-32602`
  (без интерактивного промпта Emacs в batch); `EmacsMirrorIndexer` возвращает
  outcome, `AppContainer` логирует `mirror reconciled (...): file/index=N
  file/changed=M`.
- **T-065/T-066 `outline/query`:** items `{startLine,level,title}` по индексу
  (или перечитывая файл при смене mtime), MATCH; UI — пункт «Emacs-запрос…» в
  меню outline: диалог с MATCH-строкой, результаты «title · строка N», переход
  к строке, сообщения (недоступен/ошибка/пусто/усечение). Документ остаётся
  нативным — движок не подменяет outline (ADR-0005).
- **T-067 spike (только анализ):** риски write-path (R1–R10): затёртая запись
  при рассинхроне зеркало↔SAF, отсутствие CAS-полей в `capture/run`/
  `refile/run`, неатомарность двухфайлового refile, конфликты, петли
  индексации, крэш посреди записи, шаблоны без org-конфига. Рекомендация M12 —
  «движок считает, приложение пишет» (аддитивные `capture/render`/`refile/plan`),
  сохраняя единственного писателя и существующие ревизии/конфликты.
- **Тесты (факт):** **896**, 0 failures — io 219, parser 176, editor 92,
  emacs 99 (+3: truncated/кодек/таймаут), app 310 (+4: truncated в agenda UI,
  3 outline-query). `scripts/check.sh` — SUCCESS. APK: 43.97 → **44.00 MB**
  (arm64), 44.22 → 44.25 MB (x86_64) — +30 KB (lisp моста и код), размер данных
  Emacs не изменился.
- **E2E (эмулятор arm64, API 35):** `Agenda: Emacs` + «Просрочено (3)» с датами
  fixtures; logcat `mirror reconciled: file/index=3`, затем
  `file/changed=1` после правки файла в SAF-папке; outline-запрос `LEVEL=2` в
  `todo.org` → «Buy replacement screws · строка 6», «Review by colleague ·
  строка 15»; после kill движка — «Agenda: нативная · Emacs не ответил» с
  нативными записями. Сырые транскрипты — в [docs/09](09-emacs-bridge.md).
- **Оговорки:** instrumented-тесты Compose-диалога не запускались; x86_64
  по-прежнему не исполнялся; query — org MATCH (не произвольный
  org-agenda-командный язык); пагинация не реализована (усечение с пометкой).

## Результаты проверки (фактические, не выдуманные)

| Проверка | Результат | Комментарий |
|---|---|---|
| `./gradlew --version` | ✅ Gradle 8.14.6 (JDK 17.0.20, Homebrew) | прямой вызов требует `JAVA_HOME`/PATH; `check.sh` локализует JDK сам |
| `./gradlew tasks` (конфигурация) | ✅ BUILD SUCCESSFUL без SDK | AGP/KSP конфигурируются |
| **Итого тестов** | ✅ **896** (io 219 + parser 176 + editor 92 + emacs 99 + app 310), 0 failures/errors | фактический прогон M11: `./gradlew test` |
| `./gradlew :core:io:test` (JVM) | ✅ 219 тестов, 0 ошибок | работает **без Android SDK**; +9 T-020, +15 T-029, +16 T-030, +9 T-032, +7 T-050, +11 T-053, +1 T-054 (createIfMissing) |
| `./gradlew :core:parser:test` (JVM) | ✅ 176 тестов, 0 ошибок | T-021…T-026 + T-033…T-039 + T-053 + T-055: парсер, golden, reader/reparse, outline/folding, индексация, поиск, подсветка, agenda/фильтры, ссылки |
| `./gradlew :core:editor:test` (JVM) | ✅ 92 теста, 0 ошибок | T-027/T-028/T-031/T-032: byte-exact buffer, dirty, `EditHistory`, `CaptureFormat`; +10 T-050 refile, +16 T-051 properties, +14 T-052 clocking, +11 T-054 templates |
| `./gradlew :core:emacs:test` (JVM) | ✅ 99 тестов, 0 ошибок | T-041…T-049, T-055, T-058/T-059: JSON/NDJSON, engine/fakes, client, транспорт/argv, фабрика, валидация, agenda-маппинг, ревизии, `BundledEmacsTest` (9), регресс фрейминга (1) |
| `ConflictCopyNameTest` + `MirrorOrphansTest` (JVM) | ✅ 18 тестов, 0 ошибок | имена копий (включая `-N`), orphan-политика с `.conflict-backups`; Android/UI не собирались |
| Конфигурация билда (`projects`, `:app:tasks`) | ✅ без SDK | AGP 8.13.2 + KSP 2.3.12 конфигурируются; каталог версий валиден |
| `:app:testDebugUnitTest` / `:app:compileDebugKotlin` / `:app:kspDebugKotlin` / `assembleDebug` / lint | ✅ M11: 310 тестов, `assembleDebug` и `lint` зелёные | Android SDK 36 + build-tools 36.0.0, JDK 17; ABI-split APK (`andromacs-app-debug-arm64-v8a.apk` — имя зафиксировано в T-125) |
| `FolderSetupViewModelTest` (41 тест, `app/src/test`) | ⛔️ НЕ ЗАПУЩЕНЫ | модуль `:app` требует Android SDK; +4 теста T-020 |
| `OutlineViewModelTest` (14 тестов, `app/src/test`) | ✅ запущены в M10 | T-025/T-026/T-052/T-053; нужен Android SDK |
| `EditorViewModelTest` (17 тестов, `app/src/test`) | ✅ запущены в M10 | T-028…T-031; нужен Android SDK |
| `CaptureViewModelTest` (7 тестов, `app/src/test`) | ✅ запущены в M10 | T-032/T-054; нужен Android SDK |
| `CaptureTemplatesViewModelTest` (5 тестов, `app/src/test`) | ✅ запущены в M10 | T-054; нужен Android SDK |
| `DataStoreCaptureTemplateRepositoryTest` (3 теста, real DataStore) | ✅ запущены в M10 | T-054; нужен Android SDK |
| `SearchViewModelTest` (3 теста, `app/src/test`) | ✅ запущены в M10 | T-035/T-036; нужен Android SDK |
| `AgendaViewModelTest` (18 тестов, `app/src/test`) | ✅ запущены в M10 | T-039/T-048/T-049/T-055; нужен Android SDK |
| `RefileViewModelTest` (7 тестов, `app/src/test`) | ✅ запущены в M10 | T-050; нужен Android SDK |
| `PropertiesViewModelTest` (8 тестов, `app/src/test`) | ✅ запущены в M10 | T-051; нужен Android SDK |
| `SettingsViewModelTest` (7 тестов, `app/src/test`) | ✅ запущены в M10 | T-047; нужен Android SDK |
| `FolderSettingsTest` (3 теста, `app/src/test`) | ⛔️ НЕ ЗАПУЩЕНЫ | модуль `:app` требует Android SDK |
| `DataStoreFolderSettingsRepositoryTest` (7 тестов, real DataStore + tmp-файл) | ⛔️ НЕ ЗАПУЩЕНЫ | запустится при наличии SDK; Robolectric/контекст не нужен; +1 T-020, +1 T-046 |
| `MirrorSyncWorker` / `TestListenableWorkerBuilder` | ✅ запущены в M10 | нужен Android SDK; логика решения вынесена в `:core:io` и покрыта |
| `FolderSetupScreenTest` (14 instrumented-тестов) | ✅ запущены в M10 | T-039/T-044 entry/status; нужен эмулятор/устройство |
| `OutlineScreenTest` (10 instrumented-тестов) | ✅ запущены в M10 | T-025/T-026/T-035/T-052/T-053; нужен эмулятор/устройство |
| `SearchScreenTest` (5 instrumented-тестов) | ✅ запущены в M10 | T-036; нужен эмулятор/устройство |
| `AgendaScreenTest` (14 instrumented-тестов) | ✅ запущены в M10 | T-039/T-048/T-055; нужен эмулятор/устройство |
| `SettingsScreenTest` (5 instrumented-тестов) | ✅ запущены в M10 | T-047; нужен эмулятор/устройство |
| `RefileScreenTest` (4 instrumented-теста) | ✅ запущены в M10 | T-050; нужен эмулятор/устройство |
| `PropertiesScreenTest` (4 instrumented-теста) | ✅ запущены в M10 | T-051; нужен эмулятор/устройство |
| `EditorScreenTest` (8 instrumented-тестов) | ✅ запущены в M10 | T-028…T-031; нужен эмулятор/устройство |
| `CaptureScreenTest` (4 instrumented-теста) | ✅ запущены в M10 | T-032/T-054; нужен эмулятор/устройство |
| `CaptureTemplatesScreenTest` (3 instrumented-теста) | ✅ запущены в M10 | T-054; нужен эмулятор/устройство |
| `IndexDaoTest` (6 Robolectric-тестов, in-memory Room) | ✅ запущены в M10 | T-033; нужен Android SDK |
| `IndexWorker`/`SafOrgIndexer`/WorkManager | ✅ запущены в M10 | T-034; нужны Android SDK/устройство; JVM-индексатор покрыт |
| `RoomAgendaRepository`/`getAgendaCandidates` | ✅ запущены в M10 (Robolectric) | T-038; нужен Android SDK; чистая выборка покрыта JVM |
| `scripts/check.sh` | ✅ exit 0, **SUCCESS** (включая lint/assemble/test) | M10: полный прогон на машине с SDK; Android-часть больше не пропускается |

**Среда инициализации:** macOS arm64, git 2.50.1, JDK 17 (Homebrew `openjdk@17`), Gradle wrapper 8.14.6.
С M10 окружение включает **Android SDK 36** (`cmdline-tools` + `platforms;android-36`,
`build-tools;36.0.0`, `emulator`, `platform-tools`) и эмулятор arm64 `andromacs_test`
(API 35, google_apis, pixel_7): `assembleDebug`, `lint`, `:app:testDebugUnitTest`
и E2E встроенного Emacs выполнены.

## Что сделано (M12, T-069…T-071 — narrowing и фокус на поддереве)

- **Спека:** [S-012](specs/S-012-narrowing-and-subtree-focus.md) (accepted → implemented).
  Задачи: T-069 (чистая модель), T-070 (ViewModel + UI), T-071 (закрытие).
- **T-069:** в `:core:parser` — `OutlineFilter` (TODO/теги/приоритет/текст; AND между
  группами, OR внутри) и `OutlineNarrowing` (`filter` + `focusStartLine`) с чистой
  функцией `narrow(roots)`: фокус оставляет поддерево, фильтр оставляет совпавшие
  заголовки и их предков (`org-sparse-tree`), порядок/вложенность сохраняются.
  +20 JVM-тестов (`OutlineNarrowingTest`), parser 176 → 196.
- **T-070:** `OutlineViewModel.narrowing` (`setFilter`/`focusTo`/`toggleFocus`/
  `focusToStartLine`/`clearNarrowing`), сброс сужения при перезагрузке и авто-фокус по
  `initialStartLine` (открытие файла по конкретному заголовку из agenda/поиска/ссылки —
  видны текущая заметка и её потомки, как в Orgzly). UI: пункт «Сузить…» с диалогом
  (чипы TODO-слов и тегов из документа, приоритет A/B/C, текст), баннер активного
  сужения с «Показать весь файл», пункт «Фокус на поддереве» в контекстном меню строки,
  пустое состояние «Ничего не найдено» + «Сбросить». Сужение применяется до folding,
  ключи строк остаются `startLine`. +9 unit-тестов `:app`.
- **T-071:** регресс — `./scripts/check.sh` **SUCCESS** (Android SDK 36 установлен на
  машине), тесты **934** (io 219, parser 196, editor 92, emacs 99, app 328), 0 failures;
  `lint` и `assembleDebug` — SUCCESS. Документы: S-012 → implemented, `docs/06-data-model.md`
  (модели narrowing), OQ-017 (персистентность сужения — дефолт: в памяти, как folding),
  BACKLOG/STATE/CHANGELOG/роадмап.
- **Оговорка:** instrumented-тесты UI (диалог сужения, баннер, контекстное меню) не
  запускались — нужен эмулятор; поведение покрыто unit-тестами ViewModel и lint'ом.

## Что сделано (M13, T-072…T-075 — журнал событий и счётчики производительности)

- **Спека:** [S-013](specs/S-013-event-log-and-performance-counters.md) (accepted → implemented).
  **ADR:** [0013](adr/0013-event-log-and-performance-counters.md).
  Задачи: T-072 (чистое ядро), T-073 (Android-обвязка + экран), T-074 (инструментация),
  T-075 (закрытие).
- **T-072:** новый чистый JVM-модуль `:core:logging` (ADR-0009 — тесты без Android SDK):
  - `LogRecord` (sealed: `Event`/`Timing`/`Counter`), `EventKind`
    (`USER_ACTION`/`NAVIGATION`/`LIFECYCLE`/`ERROR`), `TimingOutcome` (`SUCCESS`/`FAILURE`);
  - `LogSink` — интерфейс приёмника записей;
  - `PerformanceCounters` — агрегаты по имени (count/total/min/max/last/average);
  - `EventLog` — фасад: `event`/`counter`/`measure`/`measureSuspend`, кольцо последних
    500 записей, `stats()`/`stat()`/`clearRecent()`/`resetCounters()`, потокобезопасен;
    ошибки sink'ов гасятся, замер при ошибке пишет `FAILURE` и пробрасывает исключение
    (в т.ч. `CancellationException`);
  - `LogFormatter` — одна строка на запись (ISO-UTC + `EVENT`/`PERF`/`COUNT` + атрибуты).
  +26 JVM-тестов (`:core:logging:test` 26 → 0 failures).
- **T-073:** Android-обвязка в `:app`:
  - `AppLog` — process-wide реестр журнала (ставится `AndromacsApplication`); `AppContainer`
    отдаёт тот же экземпляр (`eventLog`);
  - `LogcatSink` — теги `AndromacsEvent`/`AndromacsPerf`/`AndromacsCount`, операция
    ≥ 500 мс → `Log.w`;
  - `FileLogSink` — `getExternalFilesDir(null)/diagnostics.log`, ротация по 512 КБ
    (предыдущий — `.1`), запись через single-thread executor (UI-поток не ждёт диск),
    I/O-ошибки гасятся;
  - экран «Настройки → Диагностика» (`DiagnosticsViewModel` + `DiagnosticsScreen`):
    агрегаты по суммарному времени, последние записи, «Обновить», «Скопировать отчёт»,
    «Очистить», путь к файлу журнала, пустое состояние «Пока нет данных».
  +13 unit-тестов `:app` (FileLogSink 6, AppLog 4, DiagnosticsViewModel 3).
- **T-074:** инструментация приложения:
  - переходы `nav.*` — ровно одна запись на смену экрана (`LaunchedEffect` по имени экрана
    в `MainActivity`);
  - нажатия `ui.*` — все экраны (files, outline, editor, search, agenda, capture,
    capture templates, refile, properties, settings, diagnostics);
  - тайминги `perf.*` — 14 операций (`folder.scan`, `folder.sync`, `mirror.sync`,
    `index.pass`, `outline.load`, `outline.query`, `editor.load`, `editor.save`,
    `capture.save`, `capture.template.save`, `refile.move`, `properties.save`,
    `search.query`, `agenda.query`);
  - `lifecycle.app.start/foreground/background` и `error.*` (folder/outline/editor/
    search/agenda/capture);
  - в журнал идут только технические атрибуты (путь в зеркале, номер строки, тег, режим) —
    содержимое заметок, заголовки и текст запросов не пишутся.
  +5 unit-тестов `:app` (`InstrumentationTest`).
- **T-075:** регресс — `./scripts/check.sh` **SUCCESS** (Android SDK 36 на машине),
  тесты **996** (io 219, parser 196, editor 92, emacs 99, logging 26, app 364), 0 failures;
  `lint` и `assembleDebug` — SUCCESS. Документы: `docs/11-performance.md` (раздел
  «Диагностика» — что меряем и как смотреть), `docs/05-architecture.md` (модуль
  `:core:logging`), DECISIONS (ADR-0013), STATE/BACKLOG/CHANGELOG.
- **Оговорка:** instrumented-тесты UI не запускались (нужен эмулятор); журнал, sinks и
  экран покрыты unit-тестами и lint'ом.

## Что сделано (M13, T-076 — E2E на эмуляторе через Maestro)

- **Задача:** [T-076](tasks/T-076-maestro-e2e.md). Подход — как в соседнем проекте
  `zaluka`: **Maestro CLI**, ассерты по accessibility-дереву (текст/content-desc),
  без распознавания скриншотов.
- **Флоу** в `.maestro/` (прогоняются по порядку):
  - `00_setup_folder.yaml` — выбор папки через **системный** SAF-пикер
    (`Documents → org-e2e → USE THIS FOLDER → ALLOW`), появление списка `.org`;
  - `10_diagnostics.yaml` — экран «Диагностика»: агрегаты `perf.folder.scan`/
    `perf.mirror.sync`, события `nav.files`/`nav.settings`/`ui.diagnostics.copy`, путь к
    файлу журнала, очистка журнала («Пока нет данных»);
  - `20_navigation.yaml` — переходы «Поиск»/«Agenda»/«Настройки» пишутся как
    `nav.search`/`nav.agenda`/`nav.settings`;
  - `30_outline.yaml` — открытие `.org`-файла, дерево заголовков, замер
    `perf.outline.load` в журнале.
- **Раннер** `.maestro/run.sh`: сборка `:app:assembleDebug` (arm64-v8a) → подъём AVD
  (`andromacs_test`) → фикстуры в `/sdcard/Documents/org-e2e` → установка APK →
  `pm clear` (детерминированный первый запуск) → флоу → артефакты (логи,
  иерархии, logcat диагностики; PNG — только при падении) в `.maestro/out/<ts>/`
  → остановка эмулятора и adb-сервера. Аргументы: `--device`, `--avd`,
  `--only`, `--no-build`, `--keep-emulator`.
- **Результат:** все 4 флоу — **PASS** на эмуляторе arm64-v8a (API 35).
- **Правка по итогам прогона:** экран «Диагностика» обновляет список после
  «Скопировать отчёт» (`onRefresh()`) — иначе только что записанное событие не было
  видно до ручного «Обновить».
- **Особенности Maestro, зафиксированные в docs/13:** селектор — полное совпадение
  регулярки (`.*perf.folder.scan.*`); `runFlow: when:` вычисляется в момент выполнения
  (условия веток должны быть взаимно исключающими); DocumentsUI грузит списки
  асинхронно (ждём `extendedWaitUntil` по content-desc `Files in …`); `launchApp`
  перезапускает процесс — журнал в памяти начинается заново.

## Что сделано (M13, T-077 — проба производительности на реальном файле)

- **Задача:** [T-077](tasks/T-077-perf-probe-real-file.md). Файл — настоящий рабочий
  файл пользователя: `home.org` (412 KiB, 10 831 строка, 1 005 заголовков, уровни 1–7,
  892 TODO/DONE, 684 planning, 854 `:PROPERTIES:`). Лежит в `test-fixtures/perf/`,
  **в git не попадает** (персональные данные) — пробы сами себя пропускают без него.
- **JVM-проба** `app/src/test/java/com/example/andromacs/perf/HomeOrgPerfTest.kt` —
  11 операций через тот же `EventLog`, что и приложение: чтение (0 мс), SHA-256
  (7–9 мс), полный разбор из памяти (31 мс) и с диска (12 мс), классификация всех
  строк (10 мс), flatten (1 мс), collapse_all (1 мс), narrow (0 мс), инкрементальный
  переразбор (11 мс), буфер редактора (11 мс) и сериализация (3 мс).
- **Дробление замера на устройстве:** `perf.outline.load` разбит на
  `perf.outline.read` (зеркало → байты) и `perf.outline.parse` (разбор); добавлены
  `perf.outline.collapse_all` / `expand_all` / `narrow` / `flatten`.
- **E2E-флоу** `.maestro/40_perf_home_org.yaml` (открыть большой файл, редактор,
  свернуть/развернуть, посмотреть агрегаты) — **PASS**; раннер кладёт перф-файл на
  эмулятор.
- **Замеры на эмуляторе** (arm64-v8a, API 35): чтение из зеркала 9–13 мс, разбор
  495–611 мс (тёплый) и 1 897–1 957 мс (холодный), открытие редактора 254–348 мс,
  folding/сужение 0–3 мс.
- **Вывод:** узкое место — **разбор на ART эмулятора** (×60…160 к JVM), а не диск и не
  представление дерева; первый разбор медленнее второго (холодный JIT). Бюджет
  «открытие 1 МБ → outline ≤ 300 мс» на эмуляторе не выполняется — замер на реальном
  устройстве и, возможно, пересмотр бюджета/ленивый разбор.
- Подробности и команды повтора — [docs/11-performance.md](../docs/11-performance.md)
  (раздел «Замеры на реальном файле»).

## Что сделано (M15, этапы 0–5 — Rust-ядро разбора Org, T-081…T-086)

- **Спека:** [S-015](specs/S-015-rust-parser-core.md) (accepted). **ADR:** [0016](adr/0016-rust-parser-core.md)
  (Rust-ядро: tree-sitter-org + сканер с семантикой v1, JNI-мост, bincode-формат,
  Kotlin-парсер остаётся эталоном и запасным путём). Решение пользователя: Rust заменяет
  Kotlin-парсер **и** роль Emacs-sidecar (последняя — этап 7/T-088, ещё не сделана).
- **T-081 (инфраструктура):** cargo-workspace `rust/org-parser` (lib `org_parser` →
  `liborg_parser.so/.dylib`); грамматика `tree-sitter-org` 1.3.3 (MIT) **вендорится** в
  `rust/org-parser/vendor/` и перегенерирована tree-sitter CLI 0.25.10; `build.rs` собирает
  её через `cc`. Сборка: `scripts/build-rust.sh` (host + `aarch64-linux-android` +
  `x86_64-linux-android` через NDK 27.2; ~531/570 КБ на ABI). Gradle: задача
  `prepareRustParser` + `jniLibs` в `:app` (`-PskipRustParser=true` — без Rust).
- **T-082/T-083 (семантика):** `src/scanner.rs` — порт построчных правил v1
  (`HeadlineParser`/`PlanningParser`/`PropertyParser`/`DrawerParser`/`SrcBlockParser` +
  `OrgParser`), включая все тонкости: приоритет `[#A]` последним токеном title, теги с
  Unicode, planning без регистра, непрозрачные drawer/src, незакрытые блоки по EOF,
  BOM/CRLF. `src/snapshot.rs` — энкодер golden-снапшотов, идентичный Kotlin `SnapshotCodec`.
  **Оракул:** cargo-тест `golden_snapshots` воспроизводит все 7 снапшотов
  `core/parser/src/test/resources/snapshots/*.snap` **побайтово** (S-015 AC-1) и все 11
  фикстур без паник (включая `unicode.org` с кириллицей).
- **T-086 (мост):** `src/jni.rs` — JNI-символы для
  `com.example.andromacs.core.parser.NativeOrgParser` (`nativeParse`, `nativeParseFile`,
  `nativeVersion`), паники перехватываются (NFR-14); документ передаётся **одним**
  bincode-блобом (`src/flat.rs`, fixed-width LE, формат закреплён тестом
  `the_wire_format_is_stable`). `src/api.rs` — UniFFI-описание того же интерфейса
  (Kotlin-биндинги UniFFI — JNA — на Android не используются, ADR-0016 §4).
  Kotlin: `NativeOrgParser` (загрузка библиотеки, явный путь через
  `andromacs.native.lib`), `FlatDocumentCodec` (декодер без зависимостей),
  `OrgParserEngine` (`Kotlin`/`Rust`) и `OrgDocumentReader.engine` — Rust когда
  библиотека загрузилась **и** отвечает (проба на старте), иначе Kotlin (NFR-14).
- **Прогрев и диагностика:** `ParserWarmUp` греет активный движок и Kotlin-запасной;
  `ParserWarmUpRunner` пишет в журнал `lifecycle.parser.engine` (engine=kotlin|rust) и
  `error.parser.native` при недоступной библиотеке.
- **Кэш (заготовка T-087):** `src/cache.rs` — bincode-кэш разбора с версией формата и
  хэшем содержимого (хэш передаёт вызывающая сторона); в приложении ещё не подключён.
- **Тесты (факт):** JVM — io 219, parser 217, editor 92, emacs 99, logging 26,
  app unit 188 (23 класса) — 0 failures; Rust — 7 (golden 2, wire 4, lib 1) — 0 failures;
  `:app:testDebugUnitTest`, `assembleDebug`, `lint` — зелёные; `scripts/check.sh` теперь
  запускает `cargo test` первым шагом (пропуск без cargo, не провал).
- **Паритет (AC-2):** `RustParserParityTest` — модель Rust == модель Kotlin на всех
  фикстурах (чтение текстом и файлом); с библиотекой — выполняется, без —
  `assumeTrue`-пропуск.
- **APK:** 44.00 → **44.42 MB** (arm64), 44.25 → **44.69 MB** (x86_64) — +0.42/+0.44 MB
  (`liborg_parser.so` ~531/570 КБ). Внутри: `lib/arm64-v8a/liborg_parser.so` рядом с
  `libemacs.so`.
- **Оговорки:** запуск на эмуляторе/устройстве не выполнялся (эмуляторное окружение
  демонтировано: нет `emulator`/system-image) — верификация на ART отложена в T-089;
  этапы T-084 (таблицы/списки), T-085 (полный синтаксис), T-087 (инкрементальность+кэш
  в приложении), T-088 (роль Emacs-sidecar), T-089 (замеры/закрытие) — не начаты;
  `tree-sitter-org` пока используется слоем `syntax`/`mapping` для структуры и
  диагностики (расхождения грамматики и модели фиксируются как Diagnostic, модель
  строит сканер) — инкрементальный reparse через `Tree::edit` появится в T-087.

## Что сделано (M15, этапы 3–7 — синтаксис, инкрементальность, кэш, замеры)

- **T-084/T-085 (синтаксис):** факсты таблиц/списков/экспортных ключевых слов
  собираются из CST (`syntax.rs`: `table`/`list`/`directive`) и отдаются
  **отдельным** API — `nativeSyntaxFacts` + UniFFI `syntax_facts` — чтобы не
  утяжелять горячий путь разбора. Фикстура `tables-and-lists.org` (без
  снапшота — как `large.org`), тесты `syntax_facts.rs` (3) и Kotlin
  (`RustParserParityTest`). Модель документа и golden-снапшоты не изменились.
- **T-087 (инкрементальность + кэш):**
  - `reparse.rs` — порт level-1-окна из `OrgParser.reparse` (T-024):
    переразбирается только секция level-1 с правкой, префикс/суффикс
    сшиваются, опасные границы — fallback на полный разбор. Инвариант
    `reparse == parse`: целевые правки на всех 12 фикстурах + 12
    последовательных случайных правок на каждую (LCG) + fallback-кейсы.
    JNI `nativeReparse`, Kotlin `RustOrgParserEngine.reparse`.
  - Кэш: JNI `nativeParseCached` (проверка хэша → попадание/промах),
    Kotlin `RustParseCache` (SHA-256, `cacheDir/parser-cache`), подключён в
    `MirrorOutlineDocumentRepository` → `OrgDocumentReader.readCached`.
    Инвалидация: несовпадение хэша или версии формата.
- **T-088 (роль Emacs-sidecar):** agenda/outline/поиск/индексация парсят через
  Rust-движок (`OrgDocumentReader.engine`); синхронизация извне и конфликты —
  существующая стратегия `:core:io` (метки времени + хэши, обе версии), от
  движка не зависит. Sidecar остаётся опциональным за флагом (ADR-0005);
  бинарник Emacs **остаётся в APK** — решение ADR-0017 (OQ-025): Emacs нужен для
  сценариев вне модели (org-query, org-capture, refile по правилам Emacs, export).
- **T-089 (замеры на эмуляторе, AVD andromacs_test arm64/API 35):**
  `RustParserInstrumentedTest` — разбор `home.org` 28–31 → **7–8 мс** тёплый
  (×3.5–4.4 к Kotlin с M14-быстрым путём), первый в процессе 49 → 13 мс, кэш
  8 → **5 мс**; `lifecycle.parser.engine engine=rust` в журнале, приложение
  стартует без ошибок, прогрев 20 мс. NFR-10 на этом файле выполняется с
  большим запасом. Подробности и команды повтора — [docs/11](11-performance.md).
- **Найдено на ART (и починено):** C++-сканер грамматики линковался с
  динамическим `libc++_shared.so` → `dlopen` падал; теперь на Android
  рантайм статический (`build.rs`: `c++_static` + `c++abi`), библиотека
  самодостаточна (~1.2 МБ/ABI). Откат на Kotlin при недоступной библиотеке
  проверен живьём (engine=kotlin + `error.parser.native` в журнале).
- **Тесты (факт):** Rust 13 (golden 2, wire 4, reparse 3, facts 3, lib 1);
  JVM parser 224 (+7: кэш/reparse/facts паритет), app unit 188 — 0 failures;
  `scripts/check.sh` — SUCCESS (cargo + gradle test/lint/assemble).
- **Оговорки:** замеры на **реальном устройстве** и Maestro E2E-флоу не
  запускались (T-089 остаётся in-progress до них); инкрементальный reparse в
  продакшн-пути редактора не подключён (API готов, вызовов `OrgParser.reparse`
  в проде не было и раньше); `Tree::edit`-путь tree-sitter для перепарсинга
  остаётся заделом на будущее — рабочий инкрементальный алгоритм тот же
  level-1-окно, что в Kotlin (инвариант проверен).

## Чеклист первого прогона с Android SDK (приоритет)

```bash
# 0. Установить Android Studio (или cmdline-tools) и SDK:
#    platforms;android-36, build-tools;36.0.0
export ANDROID_HOME="$HOME/Library/Android/sdk"

# 1. Компиляция :app + KSP/Room (первый шанс найти ошибки Compose/DI/навигации):
./gradlew :app:compileDebugKotlin

# 2. Все unit-тесты :app (VM/DataStore/Robolectric):
./gradlew :app:testDebugUnitTest

# 3. Lint и сборка:
./gradlew lint assembleDebug

# 4. Полный скрипт (включая всё выше):
./scripts/check.sh

# 5. Если версии не совпали с ADR-0008 — обновить ADR.
```

Ручной прогон на эмуляторе/устройстве (по приоритету):

1. SAF: выбор папки → скан → список → outline → editor → save/конфликт → поиск →
   agenda (native) → capture (inbox и шаблон) → refile → properties → clocking →
   links (file/internal/external/id) → настройки (Emacs off/on, шаблоны capture).
2. System back на всех экранах (правка T-056), поворот/пересоздание Activity
   (`rememberSaveable`, session-ключи ViewModel).
3. WorkManager: фоновый sync/index, отзыв разрешения, смена папки.
4. Emacs-sidecar вручную: `emacs_engine_command`, статус/hello, `agenda/build`,
   `file/index`/`file/changed`, freshness/stale.
5. Манифест: нет `INTERNET` и лишних разрешений.

Пока Android-сборка не пройдёт на реальном SDK, M0, M1 и M2 считаются «завершёнными с
оговоркой»: T-016…T-020 проверены только на JVM (Android-обвязка, WorkManager, UI и
поведение на устройстве не собирались и не запускались). **M3** закрыт с той же оговоркой:
парсер/golden/reader/reparse/folding покрыты реальными JVM-тестами, но `:app`/Compose/UI
(T-025/T-026) **не компилировались и не запускались** (нет SDK). M4: T-027/T-029/T-030/T-031/T-032
pure (`:core:editor`, `SavePipeline`/`CapturePipeline`/`EditHistory`/`CaptureFormat`) проверены
JVM-тестами; T-028…T-032 Android (Editor/UI/SAF/undo/capture) реализованы, но
`:app`/Compose и запись на устройстве **не проверялись**. **M5/T-033…T-036:** JVM-маппинг,
индексатор, поиск и подсветка проверены, но Room/KSP/DAO/WorkManager/UI **не
компилировались и не запускались** — нужен SDK. **M6/T-037…T-040:** парсер дат, выборка,
режимы и debounce-логика проверены JVM/VM-тестами; Room/Compose/WorkManager/таймзона
устройства — позже. **M7/T-041…T-044:** протокол/NDJSON, engine/fakes, клиент и Noop
wiring проверены JVM/кодом; Android/Compose/DataStore/реальный транспорт — M8.
**M8/T-045:** stdio/argv проверены JVM. **M8/T-046:** флаг/фабрика/провайдер и
JVM-launcher проверены JVM (реальные `echo`/`cat`/`env`); DataStore-флаг и Android-
launcher/settings wiring **не компилировались и не запускались** — нужен SDK.
**M8/T-047:** валидатор команды проверен JVM; экран настроек/навигация/VM-тесты
**не компилировались и не запускались**. При проверке найден и исправлен
несбалансированный `}` в шапке Files — до этого `:app` не мог скомпилироваться.
**M8/T-048:** маппинг agenda и стратегия Emacs→native проверены JVM; интеграция в
`:app`/Compose **не компилировалась и не запускалась**. **M8/T-049:** manifest-дифф →
`file/index`/`file/changed`, freshness-гейт и hooks проверены JVM/кодом; `:app`-обвязка
(индексатор, sync/save hooks, `applicationScope`) **не компилировалась и не запускалась**.
M8 закрыт с оговоркой; реальный Android-процесс/Emacs — только вручную.
**M9/T-050:** refile-трансформация и two-file commit проверены JVM; `:app`
(`MirrorRefileRepository`, `SafSavePipeline.refile`, `feature.refile`, outline long-press,
навигация) **не компилировались и не запускались** — нужен SDK.
**M9/T-051:** `PropertiesEditor` проверен JVM; `:app` (`MirrorPropertiesRepository`,
`feature.properties`, меню outline, навигация) **не компилировались и не запускались**.
**M9/T-052:** `ClockEngine` проверен JVM; `:app` (`MirrorClockRepository`,
`OutlineViewModel`/`OutlineScreen`, меню) **не компилировались и не запускались**.
**M9/T-053:** `OrgLinkParser`/`LinkResolver` проверены JVM; `:app` (кликабельные ссылки,
навигация, диалог внешних ссылок) **не компилировались и не запускались**.
**M9/T-054:** модель/рендеринг/кодек шаблонов и `CapturePipeline` проверены JVM; `:app`
(DataStore-репозиторий, capture/менеджер шаблонов, навигация) **не компилировались и
не запускались**. **M9/T-055:** фильтры и query-источник проверены JVM; `:app`
(`AgendaViewModel`/`AgendaScreen` с фильтрами/query) **не компилировались и не
запускались**. **M9/T-056:** регресс 573 JVM-тестов; `:app`/androidTest **не
компилировались** (нет SDK). Найден и исправлен системный back на второстепенных
экранах; Android-часть остаётся главным риском.
Это зафиксировано здесь, а не замаскировано под успех.

## Известные ограничения и открытые вопросы

См. [docs/OPEN-QUESTIONS.md](OPEN-QUESTIONS.md). Ключевые:

- Способ запуска Emacs-sidecar на Android (M8) — частично: флаг/команда/фабрика и
  `ProcessBuilder`-launcher реализованы, реальный запуск на устройстве не проверен;
  M8 закрыт с этой оговоркой.
- OQ-013/OQ-014 (M9): обновление `:ID:`-ссылок при refile; экспорт clock-отчётов.
- Форматы дат для agenda v1 (M6) — сужены до распространённых.
- Наблюдение за изменениями папки (ContentObserver vs периодический скан) — дефолт: активное + ручное; фон — periodic WorkManager (6 ч) + foreground-обновление.
- OQ-011: **закрыт** — при недоступной папке выбор (`folder_uri`/`folder_root_id`/
  `last_scan_at`) не стирается; экран «Папка недоступна» (T-015).
- OQ-005: `.org` case-insensitive реализован в T-013; `*.org_archive` пока не включается
  (вопрос остаётся открытым).
- OQ-012: **закрыт** — `androidx.documentfile` не добавляем, обход через `DocumentsContract`
  (ADR-0011).
- T-020: `MirrorStatus` не персистится (in-memory `MirrorStatusStore`); после перезапуска
  процесса его восстановит foreground-скан. Periodic interval 6 ч — константа
  `MirrorSyncScheduler.PERIODIC_INTERVAL_HOURS` (экран настроек — позже).
- T-020: WorkManager unique work/backoff/Doze и отмена не проверены на устройстве.
- T-021: приоритет принимается и в канонической позиции (`* TODO [#A] Fix`), и последним
  токеном title (`* TODO Fix [#A]`) ради golden-фикстур; заголовок, буквально
  заканчивающийся на `[#A]`, будет прочитан как приоритет. T-023 зафиксирует поведение
  golden-снапшотами.
- T-021: символы тегов расширены до Unicode-букв/цифр (кириллица из `unicode.org`), а не
  только `[A-Za-z0-9_@#%]`; пустые теги `::` невалидны.
- T-021: `OrgDocument`/`Headline`, планирование, свойства, drawers/src-блоки и
  инкрементальный reparse — T-022/T-024 (в T-021 только построчная классификация и
  заголовок).
- T-022/T-024: reparse теперь инкрементальный для обычных Org-файлов (окно level-1
  секции); fallback на полный parse — только для документов без level-1, невалидных
  входов и открытых на границе блоков.
- T-022: планирование/свойства привязываются к верхушке стека; строка `SCHEDULED:` или
  `:PROPERTIES:` в середине body тоже принимается (v1-эвристика).
- T-022: незакрытый drawer/src закрывается по EOF и скрывает последующие заголовки
  (следствие непрозрачности); вложенные блоки вне v1 — первый close закрывает внешний.
- T-022: `Block` хранит только `kind` (без имени drawer/языка src); язык доступен через
  `SrcBlockParser`; наследование свойств, несколько planning-ключей в строке — вне v1.
- T-023: golden-снапшоты (7 файлов) требуют осознанного обновления через
  `-DupdateSnapshots=true` + review diff; `large.org` покрыт только инвариантами (не
  полным снапшотом). Приоритет в конце title зафиксирован как есть (риск T-021).
- T-024: инкрементальный reparse опирается на level-1 секции; документы без level-1
  заголовков, невалидные входы и открытый на границе окна блок уходят в полный parse
  (корректно, но O(n)). `newLines`/`source`/`changedRange` должны описывать одну версию
  нового документа (диапазон — в новых координатах).
- T-024: `PathOrgDocumentSource` — снимок файла; `lineCount` считается один раз, каждый
  `readLines` переоткрывает файл; кэширование диапазонов — позже. Полная ленивость
  outline-модели (без разбора всего файла) не делалась — парсер строит весь `OrgDocument`.
- T-025/T-026: `:app`/Compose/навигация/экран **не компилировались** — нет SDK; возможны
  ошибки API/импортов, которые выявит первый прогон на SDK. AC-1/AC-2/AC-3 подтверждены
  только на уровне кода/чистой логики.
- T-027: `EditorBuffer` рассчитан на UTF-8 (невалидные байты не гарантируют байт-точный
  round-trip); весь файл хранится списком строк (для 1 МБ/large.org приемлемо). Вставленные
  строки используют стиль первого `\n`, смешанные исходные переносы сохраняются.
  Undo/redo — T-031; SAF-запись — T-029.
- T-028: `EditorViewModel`/`EditorScreen`/навигация Outline→Editor **не компилировались**
  (нет SDK); Save/undo доступны (T-029/T-031), но не проверены на устройстве; BasicTextField
  с полным текстом, большие файлы не измерялись; после правки смешанные переносы
  нормализуются к первому стилю; подсветка заголовков отложена; вход с dirty теряет
  изменения при выходе (по подтверждению).
- T-029: Android `SafExternalFile`/`SafSavePipeline` **не проверены на устройстве**;
  `renameDocument` поверх существующего файла поддержан не всеми провайдерами → fallback
  direct с recovery-копией. Если SAF записал, а manifest-upsert упал, внешний файл новый,
  manifest старый (`mirrorWritten=true`) — согласование следующим sync/повтором.
  Конфликты/capture — T-030/T-032 (реализованы); общий mutex действует в одном процессе.
- T-030: `SafExternalFile.readCurrentBytes/copyExists/createCopy` **не проверены на
  устройстве**; `createFile` с занятым именем может быть авто-переименован провайдером
  (pipeline заранее проверяет имя, но гонка возможна). Recovery-копии в
  `.conflict-backups/` не чистятся автоматически и занимают место в зеркале. Между
  проверкой внешнего файла и записью USE_MINE остаётся микро-гонка (в SAF нет file lock).
  Preview обеих версий упрощён до хэша/объяснения. SAVE_COPY оставляет оригинал dirty;
  FILE_MISSING не восстанавливает файл под исходным именем. Если KEEP_THEIRS записал
  зеркало, а manifest-upsert упал — `mirrorWritten=true`, буфер не сбрасывается.
  Undo/redo и capture — T-031/T-032.
- T-031: история in-memory (process death теряет); snapshot-память ограничена 100 шагами
  и 16 MiB, но крупный файл всё равно хранит полные списки строк; курсор/выделение не
  восстанавливаются (осознанно). UI-кнопки не проверены без SDK.
- T-032: `inbox.org` фиксирован (настройка пути отложена); `SafExternalFile.create`
  (`DocumentsContract.createFile`) не проверен на устройстве; capture читает файл целиком;
  при внешнем конфликте делает recovery-копию и дописывает в последнюю версию без диалога;
  `.conflict-backups/` не чистится. При падении manifest-upsert после SAF повторный capture
  может дать дубль заметки (данные не теряются).
- T-033: KSP 2.3.12/Room 2.8.5 **не компилировались** без SDK; возможны ошибки SQL/DAO/
  индексов/KSP. `plannedDate` — raw deadline/scheduled, `agenda_entries` — M6. `tags` JSON
  не декодируется (поиск по тегам позже). `IndexDaoTest` не запускался.
- T-034: `IndexWorker`/WorkManager/`SafOrgIndexer` **не компилировались**; Room-адаптер
  использует `runBlocking` на IO (без новой зависимости). Индекс не хранит rootId →
  смена папки может смешать относительные пути; очистка индекса при смене папки — открытый
  вопрос. Re-check при гонке оставляет старую строку до следующего прохода. Ошибки
  отдельных файлов повторяются только следующим enqueue.
- T-035: Room/UI/`SearchViewModel` **не компилировались**; `searchByTitle` LIKE
  ASCII-only, Unicode-fallback ограничен 10k строк; `indexStale` — эвристика без
  автообновления; `startLine` может сместиться между поиском и открытием; body/FTS5
  отложены (OQ-004 закрыт только для M5); экран поиска — T-036.
- T-036: `SearchScreen`/навигация/Compose **не компилировались**; подсветка упрощённая
  (термы/подстроки), `IndexStatus`/reindex зависят от WorkManager; `SearchScreenTest`
  не запускался; M5 закрыт с оговоркой «Android-часть не проверена».
- T-037: `LocalDate` не хранит зону; приложение должно передать локальный `today`
  (device/TZ не проверялись). Repeater/время игнорируются (берётся дата первого
  вхождения). M5 `plannedDate` — одно raw-поле deadline-or-scheduled; разделение —
  T-038/при необходимости destructive cache migration.
- T-038: `RoomAgendaRepository`/`getAgendaCandidates` **не компилировались**; SQL
  `UPPER(todoKeyword)` рассчитан на ASCII workflow-ключи; CANCELLED считается активным
  (решение); кандидаты ограничены 10k; due >= weekEnd не попадает в группы; таймзона
  `today` — ответственность T-039.
- T-039: `AgendaScreen`/`AgendaViewModel`/Compose **не компилировались**; режимы:
  Today = Overdue+Today, Week = Overdue+Today+ThisWeek+NoDate; пустые секции скрыты.
  Автообновление после sync/save и таймзона — T-040; UI-тесты не запускались.
- T-040: debounce-refresh зависит от `IndexStatusStore`/`MirrorStatusStore` и WorkManager
  (не проверены); sync публикует статус до индексации, поэтому возможен промежуточный
  refresh; activity-scoped VM может выполнить отложенный refresh после ухода с экрана;
  back stack проверен ревью, не устройстве.
- T-041: ручной JSON/NDJSON покрыт unit-тестами, но не проверялся с реальным Emacs;
  строгая схема (object params/integer id) может потребовать расширения; payload-лимиты
  64 KiB/16 KiB — эвристика; `~` в путях запрещён протоколом.
- T-042: `EmacsEngine`/Noop/Fake проверены JVM; реальный транспорт/клиент (timeout,
  очередь, retry) — T-043. Fake `delayMillis` — реальная задержка, не fake-clock;
  `EngineResult` использует `RpcError` напрямую; Android wiring — T-044.
- T-043: `EmacsEngineClient` проверен JVM с in-memory `LineTransport`; реальный
  unix-socket/stdio и Android — M8/T-044. Timeout-тест использует реальные 50 ms
  (потенциальная флакивость); `cancel` не отменяет ожидающие запросы; `LineTransport`
  не production.
- T-044: `:app`/Compose/DataStore/Availability UI **не компилировались** без SDK;
  в приложении подключён только Noop, Fake/Client не в UI. Статус-строка занимает место
  в шапке Files; реальный транспорт/настройки/`agenda/build` — M8.
- T-045: stdio-транспорт проверен JVM, но реальный процесс/Android и Unix socket не
  реализованы; blocking readLine не прерывается coroutine cancellation; `cancelActive`
  no-op для stdio; Android launcher — T-046.
- T-056: `:app` **ни разу не компилировался** — возможны ошибки Compose/навигации/DI;
  BackHandler добавлен без прогона (проверить на устройстве). Реальный Emacs/SAF/
  WorkManager не проверялись. M10 не декомпозирован (проект закрыт).
- T-055: `AgendaFilter`/`TagJsonCodec`/`loadQuery` проверены JVM; `:app`/Compose не
  компилировались. Движок не возвращает теги → тег-фильтр всегда нативный; org-query не
  валидируется клиентом (ошибка движка → `QUERY_FAILED`); в query-режиме клиентские
  фильтры не применяются; фильтры не сохраняются между запусками.
- T-054: рендеринг/кодек/`appendEntry` проверены JVM; `:app`/Compose/SAF не
  компилировались. `%(...)`/неизвестные `%x` не вычисляются; custom-шаблон требует
  существующий файл (встроенный inbox создаётся); движковый capture не используется;
  шаблоны не привязаны к папке — при смене папки target может отсутствовать.
- T-053: `OrgLinkParser`/`LinkResolver` проверены JVM; `:app`/Compose не компилировались.
  Ссылки видны только в заголовках (тело outline не рендерится); `id:` и поиск
  `::*Heading` в другом файле отложены (OQ-015); `%20` не декодируется; вложенные/
  экранированные скобки не поддерживаются.
- T-052: `ClockEngine` проверен JVM; `:app`/Compose/SAF не компилировались.
  Один активный clock на **файл** (не на папку): активный clock в другом файле не
  виден; построчный поиск `CLOCK:` может зацепить литерал в src-блоке; переход через
  полночь/ручные `--HH:MM` интерпретируются эвристически; часовой пояс в строке не
  фиксируется (локальное время устройства).
- T-051: `PropertiesEditor` проверен JVM; `:app`/Compose/SAF не компилировались.
  Поиск drawer'а эвристический (первый `:PROPERTIES:` в поддереве, включая
  теоретический `:PROPERTIES:` внутри src-блока); значения trim'аются; multiline-значения
  вне v1; дубликаты при чтении «last wins», при сохранении запрещены; сохранение
  перечитывает outline, но открытый редактор того же файла может держать старый буфер
  (конфликт выявится при его сохранении).
- T-050: `RefileEngine`/`RefileCommit` проверены JVM; `:app`/Compose/SAF не
  компилировались. SAF не транзакционен: при ошибке target source восстанавливается
  best-effort (при отказе restore — частичная запись, UI предупреждает). Движковый
  `refile/run` и обновление `:ID:`-ссылок не реализованы (OQ-013); конфликт показывается
  как ошибка, отдельного диалога «выбрать версию» для refile нет. Сдвиг уровней идёт по
  строкам `^\*+ ` (включая `* ` внутри src-блока в переносимом поддереве).
- T-049: `MirrorToEngineSync` проверен JVM; `:app`-обвязка не компилировалась.
  Known-карта в памяти (рестарт приложения → полный re-index); удаления файлов движку
  не передаются (нет метода в v1); уведомление асинхронное (первое открытие agenda после
  sync может быть нативным); проход останавливается на первой ошибке (резюмируется
  позже); `file/index`/`file/changed` до 5 с.
- T-048: `EmacsAgendaMapper`/`EmacsAgendaSource`/`AgendaLoader` проверены JVM;
  `:app` (`AgendaViewModel`, `AgendaScreen`, `AppContainer`) не компилировался.
  Каждый refresh при включённом, но медленном движке ждёт до 1 с перед fallback;
  `query = ""` — соглашение «полный agenda-вид»; семантика будущего sidecar может
  отличаться (клиент группирует сам); `:core:emacs` теперь зависит от `:core:parser`.
- T-047: `EmacsCommandValidator` проверен JVM; `:app` (`SettingsViewModel`,
  `SettingsScreen`, `MainActivity`, `FolderSetupScreen`) не компилировался. Валидация
  проверяет только форму пути, не существование/исполнимость файла; `hello` до 2 с может
  задерживать статус; `shutdown` не пересоздаёт движок (нужен «Перезапустить»);
  `restart()` при активном запросе даст CRASHED этому запросу.
- T-046: фабрика/провайдер/JVM-launcher проверены JVM; `:app` (DataStore-ключи,
  `AppContainer`, `AndromacsApplication`, `MainActivity`, тест флагов) **не
  компилировался** без SDK. `emacs_engine_command` — путь без shell-разбора;
  UI-валидация добавлена в T-047 (не проверена). stderr sidecar отбрасывается;
  `shutdown` может ждать таймаут, но процесс закрывается через `finally`.
- T-025/T-026: folding-состояние в памяти и сбрасывается при reload/уходе с экрана
  (OQ-006); персистентность — отдельное решение M4+. Файл читается из зеркала целиком в
  `ByteArray`; UI не проверен на 10k заголовков.

## Текущие решения, которые можно отменить позже (temporary)

- `targetSdk/compileSdk = 36`, `minSdk = 26` — см. ADR-0008.
- Фикстуры дублируются: канон в `test-fixtures/org/`, JVM-тесты читают их через `andromacs.fixtures.dir` (без копий) — пересмотреть при появлении instrumented-тестов.
- DI вручную; Dagger/Hilt — только с ADR, когда возникнет боль (OQ-009).
