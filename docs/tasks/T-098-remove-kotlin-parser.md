# T-098: Удаление Kotlin-парсера — Rust-ядро остаётся единственным источником модели

- **ID:** T-098
- **Статус:** `done` (JVM/gradle проверены; instrumented-тесты не запускались — нет эмулятора)
- **Milestone:** M16
- **Связь со спецификацией:** ADR-0017 (§1, §2), S-015 (AC-7 в новой редакции)

## Контекст

M15 перевёл разбор Org на Rust-ядро (`rust/org-parser`, ADR-0016): та же модель
`OrgDocument`, те же значения, ×3.5–4.4 быстрее на ART. Kotlin-парсер остался в
репозитории как «эталон и запасной путь» — теперь он **дубликат**: две реализации
модели в одном модуле, двойные тесты одной грамматики, и риск семантического
дрейфа между ними.

Решение пользователя (ADR-0017, 2026-11-11): **Kotlin-парсер удаляется**, Rust-ядро —
единственный источник модели. Следствие: отката на Kotlin больше нет ⇒ NFR-14 в новой
редакции — приложение **не падает и не теряет данные** (`.org` — источник правды,
ADR-0003), но функции, построенные на модели, при недоступности
`liborg_parser.so` отключаются с **явным сообщением** и записью `error.parser.native`
в журнал.

Оракул семантики не теряется: golden-снапшоты (`core/parser/src/test/resources/snapshots/*.snap`)
остаются эталоном — их побайтово воспроизводит cargo-тест в крейте; JVM-тест
должен сверять вывод Rust с теми же файлами.

## Описание работы

### 1. Удалить Kotlin-реализацию парсера

Удалить файлы (основной код `core/parser/src/main/java/com/example/andromacs/core/parser/`):

- `OrgParser.kt`
- `HeadlineParser.kt`, `HeadlineSpec.kt`
- `PlanningParser.kt`
- `PropertyParser.kt`
- `BlockParsers.kt` (в нём `DrawerParser`/`SrcBlockParser`; сами `Block`/`BlockKind`
  живут в `OrgDocument.kt` — их **не** трогать)
- `OrgLineClassifier.kt` и `OrgLineType.kt` — **только если** после удаления они нигде
  не используются (проверить `grep -rn "OrgLineType\|OrgLineClassifier" core app`;
  если используются — оставить и обосновать в отчёте)
- `FastPath.kt` (быстрый путь M14 — только для Kotlin-парсера)

### 2. Движок: только Rust

`OrgParserEngine.kt`:

- удалить объект `KotlinOrgParserEngine` (и его `splitLines` — он использовался только
  им; если `splitLines` нужен где-то ещё — перенести в отдельный внутренний объект
  `TextLines` рядом с `NativeOrgParser`);
- `RustOrgParserEngine` — без изменений, кроме комментария: теперь он **единственный**
  движок, а не «один из двух»;
- добавить `UnavailableOrgParserEngine` (`name = "unavailable"`, `isAvailable = false`),
  который бросает новый `ParserUnavailableException(message, cause)` — понятное
  исключение вместо падения с `UnsatisfiedLinkError`.

`OrgDocumentReader.kt`:

- `preferredEngine()` → `RustOrgParserEngine`, если библиотека загрузилась **и** отвечает
  на пробу (проба `* probe\n` остаётся); иначе — `UnavailableOrgParserEngine`;
- `read(path)` / `read(input)` / `read(reader)` / `readCached(...)` — работают через
  `engine`; `read(input)`/`read(reader)` читают содержимое целиком в память и парсят
  через Rust (разбор 1 МБ — 7–8 мс, ADR-0016; streaming в Kotlin-парсере больше не нужен);
- `LinesOrgDocumentSource.readDocument()` — через `OrgDocumentReader.engine`, а не через
  удаляемый `OrgParser.parse`;
- KDoc-комментарии обновить: «Kotlin-парсер как запасной путь» больше не актуально.

`ParserWarmUp.kt`:

- `warmUp()` прогревает **только** активный движок (Rust); упоминание «then the Kotlin
  parser» удалить;
- если движок недоступен — `warmUp()` возвращает 0 и не бросает (как сейчас).

### 3. Приложение: деградация без падения

- `app/src/main/java/.../app/ParserWarmUpRunner.kt` — журнал: `lifecycle.parser.engine`
  теперь всегда `rust` (или `unavailable`); `error.parser.native` — при недоступности
  библиотеки (поведение уже есть, проверить и дополнить).
- Найти места, где приложение читает документ (зеркало → outline/agenda/поиск:
  `MirrorOutlineDocumentRepository`, `OutlineViewModel`, `AgendaViewModel`, индекс Room) —
  перехватить `ParserUnavailableException` и показать пользователю **понятное сообщение**
  («Разбор Org недоступен: не загрузилась нативная библиотека»), а не падать.
  Новая строка в `app/src/main/res/values/strings.xml` (например
  `parser_unavailable`), состояние ошибки — по существующему пути ошибок экрана.
- `app/src/main/java/.../feature/outline/OutlineScreen.kt` (~строка 1055): `@Preview`
  сейчас строит документ через `OrgParser.parse` — **нативная библиотека в preview
  недоступна**, поэтому документ для превью собрать вручную (конструируя
  `OrgDocument`/`Headline` напрямую) — превью не должны зависеть от нативного кода.

### 4. Тесты: `:core:parser`

Удалить (тесты удаляемой реализации):

- `OrgParserTest.kt`, `HeadlineParserTest.kt`, `PlanningParserTest.kt`,
  `PropertyParserTest.kt`, `BlockParsersTest.kt`, `OrgLineClassifierTest.kt`,
  `FastPathTest.kt`, `FastPathEquivalenceTest.kt`, `FastPathBenchmarkTest.kt`,
  `ExhaustiveDispatch.kt`, `OrgParserReparseTest.kt`
- `RustParserParityTest.kt` — паритет «Rust == Kotlin» после удаления Kotlin не имеет
  смысла. **Но**: заменить его на тест «Rust == golden-снапшоты» на всех фикстурах
  (см. ниже) — паритет не должен потеряться молча.

Переписать/адаптировать (сейчас строят документы через `OrgParser.parse`):

- `GoldenSnapshotTest.kt` — сверять вывод **Rust** с теми же `.snap`-файлами
  (файлы остаются оракулом, `SnapshotCodec` — без изменений). При отсутствии
  нативной библиотеки — `assumeTrue` (тест пропускается, а не падает).
- `IncrementalReparseTest.kt` — инвариант `reparse == parse` через
  `RustOrgParserEngine.reparse(...)` (blob → `reparseToBlob`): взять blob через
  `NativeOrgParser.parseToBlob`, перепарсить, сравнить с полным разбором.
- `FixtureSmokeTest.kt`, `EdgeFixtureTest.kt`, `LargeFixtureTest.kt`, `FuzzLiteTest.kt`,
  `OutlineTreeTest.kt`, `OutlineInvariantTest.kt`, `OrgIndexerTest.kt`,
  `FoldingStateTest.kt`, `OutlineNarrowingTest.kt`, `AgendaFilterTest.kt`,
  `AgendaViewTest.kt`, `OrgSearchTest.kt`, `OrgTodoKeywordsTest.kt`,
  `OrgDocumentReaderTest.kt`, `ParserWarmUpTest.kt`, `TodoBadgesTest.kt`,
  `OrgLinkParserTest.kt`, `SnapshotCodecTest.kt` — заменить `OrgParser.parse(...)` на
  общий тест-хелпер.
- Добавить **новый** общий хелпер, например
  `core/parser/src/test/java/.../TestDocuments.kt`:

  ```kotlin
  object TestDocuments {
      /** Parses the lines with the Rust core; skips the test when the core is not built. */
      fun parse(lines: List<String>, path: String = ""): OrgDocument { ... }
  }
  ```

  Хелпер **обязан** пропускать тест (`org.junit.Assume.assumeTrue`), а не падать,
  если нативная библиотека не собрана, и печатать понятную причину
  («the Rust core is not built — run ./scripts/build-rust.sh»).
- Новый тест деградации: когда движок недоступен — `OrgDocumentReader.preferredEngine()`
  возвращает недоступный движок, чтение документа даёт `ParserUnavailableException`
  (не `UnsatisfiedLinkError`), приложение не падает.

### 5. Тесты: `:app`

- `app/src/test/java/.../perf/FastPathHeadroomTest.kt` — удалить (быстрый путь Kotlin
  больше не существует).
- `app/src/test/java/.../perf/HomeOrgPerfTest.kt` — переписать на Rust-движок
  (`RustOrgParserEngine.reparse`), пропуск без нативной библиотеки.
- `app/src/test/java/.../feature/outline/OutlineViewModelTest.kt` — переписать на
  тест-хелпер/Rust.
- `app/src/androidTest/java/.../perf/RustParserInstrumentedTest.kt` — там нативная
  библиотека доступна (она в APK): переписать сравнение «Rust vs Kotlin» на замеры
  только Rust (разбор `home.org` → `perf`-подобные числа), без `OrgParser`.
- `app/src/androidTest/java/.../perf/FastPathHeadroomInstrumentedTest.kt` — удалить.
- `app/src/androidTest/java/.../feature/outline/OutlineScreenTest.kt` — документы строить
  через Rust-движок (в instrumented-тесте библиотека доступна) либо вручную.

### 6. Сборка: JVM-тесты должны видеть нативную библиотеку

- `core/parser/build.gradle.kts`: сейчас `andromacs.native.lib` прокидывается, только
  если `rust/target/release/liborg_parser.{dylib,so}` уже существует. Добавить в
  модуль задачу `prepareRustParserHost` (`cargo build --release` в `rust/`), чтобы тесты
  `:core:parser` (и `:app`) собирали host-библиотеку сами; задача должна **не** ломать
  сборку, если `cargo` не установлен (тогда тесты пропускаются через `assumeTrue`).
- То же для `:app` unit-тестов (`app/build.gradle.kts` — `testOptions.unitTests.all`):
  прокинуть `andromacs.native.lib` из `rust/target/release`.
- `scripts/check.sh`: в блоке cargo добавить `cargo build --release` (host-библиотека
  для JVM-тестов) и, если cargo отсутствует, явно написать, что тесты парсера в JVM
  будут **пропущены** (сейчас в комментарии написано «Kotlin parser stays the
  reference» — поправить).

### 7. Что НЕ делать

- Не трогать `rust/org-parser` (крейт) — он и есть эталон.
- Не менять модель `OrgDocument` и формат bincode — только удаление дубликата.
- Не удалять golden-снапшоты и `test-fixtures/`.
- Не коммитить (это делает основной агент).

## Acceptance criteria

- **AC-1.** Kotlin-парсер удалён: в `core/parser/src/main` нет `OrgParser`,
  `HeadlineParser`, `PlanningParser`, `PropertyParser`, `BlockParsers`,
  `OrgLineClassifier`, `FastPath` (либо они пусты и не используются — обосновать).
- **AC-2.** `grep -rn "KotlinOrgParserEngine\|OrgParser\." core app --include="*.kt"`
  даёт **ноль** совпадений в рабочем коде.
- **AC-3.** Единственный движок — Rust; при недоступности библиотеки приложение не
  падает, а показывает сообщение; в журнале — `error.parser.native`.
- **AC-4.** Golden-снапшоты проверяются **по выводу Rust** (JVM-тест) и по
  cargo-тесту — оба зелёные; файлы `.snap` не изменены.
- **AC-5.** Тесты `:core:parser` и `:app` зелёные; `./scripts/check.sh` — SUCCESS
  (или честный skip с явным сообщением, если нет cargo).
- **AC-6.** `cargo test` — зелёные; Rust-крейт не изменён.
- **AC-7.** Размер APK/сборка не сломаны: `assembleDebug` собирается (arm64).
- **AC-8.** В отчёте — список удалённых/изменённых файлов и число тестов «до/после».

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: STATE.md, BACKLOG.md, этот файл, CHANGELOG.md.
- Коммиты — Conventional Commits (см. docs/15-agent-workflow.md) — делает основной агент.

## Необходимые тесты

- unit (`:core:parser`) — golden-снапшоты через Rust, reparse-инвариант через Rust,
  деградация без нативной библиотеки, модельные тесты (agenda/folding/narrowing/
  search/index) через тест-хелпер.
- unit (`:app`) — `OutlineViewModelTest`, `HomeOrgPerfTest` на Rust.
- instrumented (`:app`) — `RustParserInstrumentedTest` (замеры только Rust),
  `OutlineScreenTest`.

## Риски

| Риск | Митигация |
|---|---|
| JVM-тесты парсера молча пропускаются без cargo → «зелёный» без проверок | хелпер печатает причину; `check.sh` явно пишет про пропуск; `cargo test` в check.sh обязателен |
| Golden-снапшоты «поедут», если Rust-вывод отличается | снапшоты — оракул: cargo-тест сравнивает побайтово; JVM-тест — тот же оракул |
| `reparse` через Rust расходится с полным разбором | инвариант `reparse == parse` — обязательный тест (в крейте он уже есть) |
| Preview/UI упадёт без нативной библиотеки | превью собирают документ вручную |
| Эмпирика: часть тестов может потребовать переписывания ожиданий | при расхождении с эталоном — сначала проверить эталон, потом править тест, не снапшот |

## Зависимости

- От: ADR-0017 (решение), T-086/T-087 (мост и кэш), T-089 (замеры).
- На: T-099 (arm64-only) — независимы по коду.

## Оценка сложности

L (3+ дней)

## Затронутые файлы

- `core/parser/src/main/java/com/example/andromacs/core/parser/{OrgParser,HeadlineParser,HeadlineSpec,PlanningParser,PropertyParser,BlockParsers,OrgLineClassifier,OrgLineType,FastPath}.kt` — удалить
- `core/parser/src/main/java/com/example/andromacs/core/parser/{OrgParserEngine,OrgDocumentReader,ParserWarmUp}.kt` — править
- `core/parser/src/test/**` — удалить/переписать/добавить хелпер
- `core/parser/build.gradle.kts`, `app/build.gradle.kts`, `scripts/check.sh` — сборка/тесты
- `app/src/main/java/com/example/andromacs/**`, `app/src/test/**`, `app/src/androidTest/**` — адаптация
- `docs/**`, `CHANGELOG.md` — по правилу 7

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-11 | Создано (по решению ADR-0017) |
| 2026-11-11 | Реализовано: Kotlin-парсер и его тесты удалены; единственный движок — Rust; `UnavailableOrgParserEngine` + `ParserUnavailableException`; golden-снапшоты проверяются по выводу Rust; reparse-инвариант через `RustOrgParserEngine.reparse`; хост-библиотеку для JVM-тестов собирает `:core:parser:prepareRustParserHost`; исправлена граница окна в Rust-`reparse` (level-1, а не любой корень) + регрессия. |

## Реализация (2026-11-11)

- **Удалено:** `core/parser/src/main/.../{OrgParser,HeadlineParser,HeadlineSpec,PlanningParser,PropertyParser,BlockParsers,OrgLineClassifier,OrgLineType,FastPath}.kt`; тесты `OrgParserTest`, `HeadlineParserTest`, `PlanningParserTest`, `PropertyParserTest`, `BlockParsersTest`, `OrgLineClassifierTest`, `FastPath{Test,EquivalenceTest,BenchmarkTest}`, `ExhaustiveDispatch`, `OrgParserReparseTest`, `RustParserParityTest`; `app/.../perf/FastPathHeadroomTest`, `FastPathHeadroomInstrumentedTest`.
- **Движки:** `RustOrgParserEngine` — единственный рабочий; `UnavailableOrgParserEngine` (`name = "unavailable"`) бросает `ParserUnavailableException`; `preferredEngine()` пробует `* probe\n` и не откатывается на Kotlin.
- **Reader/warm-up:** `OrgDocumentReader` читает целиком в память и разбирает Rust-ядром; `LinesOrgDocumentSource` использует `TextLines.join` (сохраняет завершающую пустую строку); `ParserWarmUp.warmUp()` греет только активный движок (0 при недоступности).
- **Приложение:** `OutlineErrorReason.PARSER_UNAVAILABLE` + строка `parser_unavailable`; `MirrorOutlineDocumentRepository`/`OutlineViewModel` ловят `ParserUnavailableException` и пишут `error.parser.native`; `ParserWarmUpRunner` фиксирует `error.parser.native` и для «молчащего» ядра; preview outline собирает `OrgDocument`/`Headline` вручную.
- **Тесты:** общий хелпер `TestDocuments` (Rust + `assumeTrue`); `GoldenSnapshotTest` и `RustParserEngineTest` (вместо паритета) сверяют `.snap`; `IncrementalReparseTest` — `reparse == parse`; новый `ParserUnavailableTest`; `FuzzLiteTest`/`FixtureSmokeTest` переписаны на модель Rust.
- **Сборка:** `core/parser`, `core/editor`, `app` unit-тесты прокидывают `andromacs.native.lib` и зависят от `prepareRustParserHost`; `scripts/check.sh` собирает host-библиотеку.
- **Отклонение от ТЗ:** в `rust/org-parser/src/reparse.rs` исправлена граница окна (`end_old` по level-1, как было в Kotlin-эталоне) — иначе обязательный инвариант `reparse == parse` падал на реальной правке; добавлен регрессионный тест в крейте (`tests/reparse_invariant.rs`). Остальной крейт не тронут, `cargo test` зелёный.

## Не проверено

- Instrumented-тесты (`RustParserInstrumentedTest`, `OutlineScreenTest`) — нет эмулятора/устройства; APK `assembleDebugAndroidTest` собирается.
- Ручной запуск приложения без `liborg_parser.so` (сообщение `parser_unavailable` на экране) — только JVM-тесты деградации.
