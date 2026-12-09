# STATE — АРХИВ: legacy-осадок (вне milestone)

> ред. 2026-12-09: настройка выключения Emacs убрана (ADR-0024, P-008).
> Упоминания ключей `emacs_engine_*`, ADR-0005 и «включите движок» ниже —
> исторические: то, что было сделано тогда (убрано в P-008).


> С 2026-11-17 (T-226, гигиена H) milestone-нарративы и статусы перенесены
> в единый архив **[docs/history/milestones/](milestones/README.md)**
> (один milestone — один файл). Здесь остался дословный legacy-осадок
> STATE.md, не привязанный к конкретному milestone: сводки эпохи,
> чеклисты, ограничения, temporary-решения, процессные решения.
> Текущее состояние — [docs/STATE.md](../STATE.md).

## Итог эпохи M0–M14 (из «Общий статус», дословно)

- **Итог:** **M0–M13 завершены**, M14 — в работе (T-078, T-079, T-080 сделаны),
  M16 — в работе (T-098, T-099 сделаны; «хвост» Emacs — по S-016, не начат),
  M17 — реализован, M18 — реализован (T-106), M19 — реализован (T-107),
  M20 — реализован (T-109), M21 — реализован (T-111),
  M22 — **реализован** (T-112…T-115: панель выбора файла + поиск по regex;
  E2E 12/12 PASS), M23 — **реализован** (T-117…T-120: настраиваемые ключевые
  слова TODO/DONE в формате Emacs; `CANCELLED` — как `DONE`),
  M24 — **реализован** (T-122…T-124: повестка — домашний экран, выбор файла —
  из панели; E2E 13/13 PASS),
  M25 — **реализован** (T-126…T-127: сворачиваемые разделы повестки;
  E2E 14/14 PASS),
  M26 — **реализован** (T-128: повестка видит правку файла вне приложения —
  фоновая сверка папки при выходе на передний план),
  M27 — **реализован** (T-129: повестка обновляется после правки задачи внутри
  приложения — пересборка индекса сразу после сохранения + подписка в
  activity-scoped ViewModel),
  M28 — **реализован** (T-130: «Просрочено» свёрнуто по умолчанию — «Сегодня»
  видно сразу, без прокрутки длинного списка просроченных),
  M30 — **реализован** (T-141: pre-push CI-хук + workflow; T-142: connected-сьют
  97/0 failures — индикатор «Время: …» в строке outline, 6 хронических
  instrumented-падений починены),
  M31 — **реализован** (T-143…T-144: единый `IndexCoordinator` + `StatusStore<T>`
  — один проход на сохранение, `perf.index.pass` ×2 → ×1; E2E 15/15 PASS),
  M32 — **реализован** (T-145…T-147: типизированный стек `Screen`/`NavState` +
  единственный диспетчер «Назад» `BackRouting` вместо ~20 флагов `MainActivity`
  (572 → 84 строки); поведение без изменений — E2E 15/15 без правок флоу),
  M33 — **реализован** (T-148…T-149: `FolderObserver` — `ContentObserver` как
  ускоритель; на эмуляторе провайдер молчит → no-op, поллинг — основа; S-027
  `implemented`, OQ-003 закрыт, OQ-044 открыт),
  M34 — **аудит завершён** (T-150: замеры редактора на 400 КиБ — нарушены
  NFR-10/main-thread/память; P0: undo-фикс — done, autofill — 2 раунда FAIL),
  M35 — **P1 реализован** (S-028 `implemented` с ревизией: T-152 — мусор на
  keystroke 19.4 → 2.21 МиБ; гейт: JVM 1414, connected 97/0, E2E 15/15;
  краш autofill передан в guard T-154 и S-029),
  M36 — **реализован** (T-155…T-164: оконный редактор — поле держит ~400 строк
  окна вместо 399 КиБ; краш autofill и ANR набора устранены, сохранение
  побайтовое; финал: JVM 1521, connected 99/0, Maestro 16/16, check-90 10/10;
  guard T-154 — только для строки > 96 КиБ; остатки — chunked-scroll polish,
  OQ-018).
  Тесты — **1521**, 0 failures, 0 skipped (app 722 = 361 × 2 варианта, io 243,
  parser 218, editor 213, emacs 99, logging 26; в parser —
  golden-снапшоты по
  выводу Rust и инвариант `reparse == parse`; Rust — 19 cargo-тестов);
  `scripts/check.sh` — **SUCCESS** на машине с Android SDK 36;
  `assembleDebug` собирает один APK `arm64-v8a` со встроенным Emacs (T-099:
  x86_64 убран); E2E на эмуляторе (Maestro,
  16 флоу) — **16/16 PASS** (M36: новый `90_editor_large_typing.yaml` — набор
   в `large-400k.org` без краша/ANR, сохранение побайтовое; T-129/T-130: новый
  `80_agenda_edit_refresh.yaml` —
  правка `SCHEDULED` в редакторе обновляет повестку; T-127: `75_agenda_fold.yaml`
  — разделы повестки сворачиваются (и «Просрочено» свёрнуто по умолчанию);
  T-124: новый `70_agenda_home.yaml` — домашний
  экран-повестка, файл — из панели; T-115: `37_drawer_search.yaml` — панель →
  файл, поиск regex → заголовок-владелец; перепрогнано
  после T-078: 5/5 на новом и на старом APK;
  M20 добавил флоу `35_outline_narrow_tap.yaml` — тап по задаче сужает дерево);
  E2E-проверены хендшейк и семантические методы движка
  (agenda/file-index/outline-query, включая fallback). M13 добавил диагностику: журнал
  событий и счётчики производительности (экран «Настройки → Диагностика», Logcat, файл
  `diagnostics.log`). M14 добавил ускорение разбора (×2 на ART) и прогрев парсера.
  **Честно (блокер снят):** редактор на больших файлах (~400 КиБ) больше не
  крашится и не встаёт в ANR — **устранён оконным редактором** (S-029/M36,
  ADR-0020; T-155…T-164): поле держит окно ~400 строк, сохранение побайтовое,
  PSS 125 МиБ вместо 149–159. История: точечные фиксы autofill провалились
  (T-151: View-исключение и `disableAutofillServices` — оба раунда FAIL;
  Compose шлёт весь документ в autofill мимо обоих механизмов), затем guard
  T-154 как страховка, затем оконный редактор. Остатки: **chunked-scroll
  polish** (чистый скролл упирается в границу окна — контур M37+) и **OQ-018**
  (замеры на реальном устройстве; эмулятор — не эталон). Guard T-154 остался
  только для файлов с одной строкой > 96 КиБ.
  P1-фиксы S-028 реализованы (T-152): мусор на keystroke 19.4 → 2.21 МиБ,
  2 прохода O(файла); undo-фикс T-151 верифицирован (EditorScreenTest 10/10).
  Непроверенное: юридический разбор GPLv3, instrumented-тесты, ручной
  прогон всех экранов на устройстве и **замеры на реальном устройстве** (эмулятор — не
  эталон скорости). Историческое: x86_64-бинарник собирался, но не запускался;
  с T-099 x86_64 не собирается.

## План работ — архитектурное оздоровление (2026-11-14)

Директива пользователя: рекомендации архитектурного ревью 2026-11-14 — «делай
по процессу» (спеки → задачи → executor/tester). Решения и план:

- **[ADR-0018](../adr/0018-emacs-stays-org-query-engine.md)** (accepted):
  Emacs остаётся в APK — движок org-запросов (query-режим повестки engine-only,
  `outline/query`); нативный MATCH-матчер отклонён с критериями пересмотра;
  35 МБ приняты владельцем. GPLv3-разбор отложен: публичный релиз пока не
  планируется (поправка 2026-11-14 в ADR-0018).
- **[ADR-0019](../adr/0019-typed-navigation-stack.md)** (accepted) +
  **[S-026](../specs/S-026-typed-navigation-stack.md)**: typed-стек навигации без
  новых зависимостей — единый диспетчер «Назад» вместо ~20 флагов MainActivity.
- **[S-025](../specs/S-025-unified-index-pipeline.md)**: `IndexCoordinator` +
  `StatusStore<T>` — единый путь пересборки индекса (устраняет класс багов M27,
  `perf.index.pass` ×2 → ×1).
- **[S-027](../specs/S-027-saf-content-observer.md)**: ContentObserver на папке —
  внешняя правка видна при открытом приложении; поллинг сохраняется (закрывает
  OQ-003; новый OQ-044 — надёжность провайдеров).
- **Майлстоуны:** M30 (T-141 CI-хуки, T-142 починка 3 хронических падений
  `OutlineScreenTest`) → M31 (S-025: T-143/T-144) → M32 (S-026: T-145…T-147) →
  M33 (S-027: T-148/T-149) → M34 (T-150 аудит редактора на больших файлах).
- **M29 (S-024, T-131…T-140)** — раздел синхронизирован в BACKLOG 2026-11-14
  (отставал от CHANGELOG/спеки).
- **Контур M35+ (без декомпозиции):** разделение `AppContainer`, декомпозиция
  god-composables, docs-гигиена (STATE/README/roadmap — зона primary),
  S-016 write-path (ждёт решения пользователя).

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

См. [docs/OPEN-QUESTIONS.md](../OPEN-QUESTIONS.md). Ключевые:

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

## Процессные решения (2026-11-16; перенесено из STATE.md при гигиене A–G, 2026-11-17)

- **T-215/T-216 (сопровождение процесса по итогам ревью флоу):** T-215 —
  per-flow reseed фикстур в `.maestro/run.sh` (гейт 22/22 PASS + фикс
  оркестрации `345b94f`, перепрогон 00/50/90 3/3, check-90 10/10); T-216 —
  гигиена документов (STATE/BACKLOG разделены на живые и архив, docs/15
  получил проектную копию правил делегирования, создан testing-flaky.md,
  форма TEMPLATE-S, введён лимит долга подтверждения).
- **Модели executor'ов:** executor-pro переведён на `qwen4-max-preview`
  (замена kimi-k2.7-code); в истории задач фиксируется модель каждого круга
  («Круги: N; модель»); RAM-политика agent-файлов синхронизирована с режимом
  наблюдения (тёплый контур до конца гейтов milestone, `memory_pressure -Q`
  в отчётах tester/deployer).
- **Быстрый режим разработки — default (вечер M46):** цикл executor + unit +
  visual sanity → ревью → коммит → деплой каждую итерацию → dogfood
  владельца; полный регресс-гейт — только по запросу «проведи регресс» или
  перед релизом, пакетом. Причина: M46 ≈3.5 ч, из них ≈75 мин — два полных
  гейта, ≈60 мин — поздние визуальные баги (insets, dark) с повторными
  прогонами. Правила: docs/15 § «Режимы разработки».
