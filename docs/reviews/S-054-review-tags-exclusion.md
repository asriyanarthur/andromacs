# Ревью M73 (S-054 «Не наследуемые теги в поиске», T-297…T-301) — отчёт независимого ревьюера (R-REVIEW-IND)

- **Репозиторий:** `/Users/asriyanarthur/andromacs`, HEAD `5525b6c` (дерево чистое).
- **Диапазон:** `git diff fe79406..5525b6c` — 6 коммитов: `b711b05` (T-297),
  `5be4f1c` (T-298), `bec0262` (T-299), `34ea392` (T-300), `3dbe437` + `5525b6c` (T-301).
- **Вход ревьюера:** только спека `docs/specs/S-054-tags-exclude-from-inheritance.md`,
  контракты T-297…T-301 (разделы цели/файлы/AC/проверки/запреты) и diff.
  Отчёты автора использовались лишь как перечень заявленных фактов для
  независимой перепроверки, не как источник истины.
- **Дата:** 2026-12-05.

## Вердикт

**Можно закрывать** (после подтверждения владельца по dogfood-чек-листу — AC-7).
Blocker — **0**, major — **0**, minor — **4** (D-1…D-4, все документарные/
процессные; функциональных дефектов в семантике настройки, wire-метода, моста
и проводки не найдено). Minor-фиксы — на усмотрение primary; D-1/D-2/D-4
рекомендуются одним docs-коммитом при закрытии, D-3 — строкой в BACKLOG.

Ключевая семантика S-054 проверена независимо на трёх уровнях: JVM-модель и
хранение (тесты), elisp-мост (самостоятельный host-прогон self-test), проводка
(чтение кода + Maestro 109 автора). Различие `null` (ключа нет → `ARCHIVE`) и
сохранённой пустой строки (→ пустой список, наследуется всё) реализовано
верно и НЕ перепутано с паттерном `todo_keywords`.

## Прогоны ревьюера (независимые)

| Проверка | Результат |
|---|---|
| `. scripts/env.sh && ./gradlew :core:parser:test :core:emacs:test :app:testDebugUnitTest` | **BUILD SUCCESSFUL, 1676 тестов, 0 падений** (parser+emacs+app; в т.ч. `OrgTagsExclusionTest` 12, `SettingsViewModelTest` 26, `DataStoreFolderSettingsRepositoryTest` 14, `JsonRpcCodecTest` 9, `EmacsEngineClientTest` 12, `InstrumentedEmacsEngineTest` 12) |
| Self-test моста на host Emacs 31.1 (реплика staging из `scripts/emacs-bridge-selftest.sh`, `emacs -Q --batch`, mirror в temp-каталоге) | HEAD: **262 checks, 3 failures**; база `fe79406`: **248 checks, те же 3 failures** (`clock/table legacy compact` ×3 — environmental, существуют на базе). Все **14 новых кейсов ok** (ok 4/5 — bridge 8; ok 53…66 — config/set и семантика наследования). Регрессий существующих кейсов нет |
| Дефолт bundled org (извлечение `lisp/org/*` из `app/build/emacs-dist/assets/emacs/emacs-31.1-3-data.zip`, host Emacs c `EMACSLOADPATH` на распакованное дерево) | **org 9.8.7, `(default-value 'org-tags-exclude-from-inheritance)` → `nil`** — предпосылка отклонения T-299 №1 подтверждена фактически |
| Org-tag-re моста vs Kotlin-regex (host elisp) | `"дом"`, `"ARCHIVE"`, `"tag1"`, `"_@#%"`, `"Ärger"`, `"日本語"` — принимаются; `"a:b"`, `"a+b"`, `"a b"`, `"a|b"`, `"{x}"` — отклоняются. Расхождения с `[\p{L}\p{N}_@#%]+` для кириллицы/латиницы/цифр нет |
| Деплой-артефакт | `/Users/asriyanarthur/all/projects/2021-01-01 progs/andromacs-app-debug-arm64-v8a.apk`: **48 542 966 Б**, sha256 `a7962d8a2fa142187f319eb832b94084a7502add43939d2af53d955bebbfdf51` — совпадает с реестром и T-301 |
| `./scripts/docs-lint.sh` | **SUCCESS** (STATE 74 строки ≤80; BACKLOG без done-строк; OQ-S054-1…4 в реестре) |
| Seed-фикстура и count-ожидания | `.maestro/fixtures/tags-inherit.org` == `emacs/tests/fixtures/tags-inherit.org` (один blob `f8ca782`), без TODO-ключей и дат; в `test-fixtures/org/` НЕ добавлена (Rust golden-скан не затронут). Паттерны флоу 104 («заметк», «заметки», «(Текст) (второй)», «[unclosed») в фикстуре не встречаются — count-ожидания не меняются; count-assert'ов в флоу нет (104 считает по совпадениям) |

Device-прогоны (эмулятор/Maestro/connected) ревьюер НЕ запускал (запрет входа);
их результаты приняты как заявленные автором с проверкой артефактов/документов:
self-test 262/0 на устройстве, `SettingsScreenTest` 12/12, Maestro `--only 00,109`
PASS 2/2 дважды (трейлер `Fixture-Check:` в коммите `3dbe437` присутствует),
visual sanity light+dark с bounds ниже статус-бара (T-300/T-301, «Проверки (факт)»).

---

## 1. Дефекты

### D-1 (minor) — запись CHANGELOG длиннее правила «≤3 строк»

- **Где:** `CHANGELOG.md:22-25` — запись M73 занимает **4 строки**; правило
  «≤3 строк» зафиксировано в шапке `CHANGELOG.md:6-10` и docs/15 п.7.
- **Репродьюсер (точные шаги):** `sed -n '22,25p' CHANGELOG.md` — 4 физические
  строки одного bullet-элемента. Правило: `sed -n '6,10p' CHANGELOG.md`.
- **Смягчение:** прецеденты T-295 (`CHANGELOG.md:26-29`) и S-048
  (`CHANGELOG.md:36-39`) тоже 4 строки; docs-lint длину не проверяет — правило
  систематически не соблюдается. Дефект документарный, на пользователя не влияет.
- **Рекомендация:** сжать запись до 3 строк (фразу про справку убрать — она
  живёт в T-300/T-301), либо уточнить правило в docs/15. Не блокер закрытия.

### D-2 (minor) — count-комментарии списка файлов обновлены механически и фактически неверны (13 вместо 14)

- **Где:** `.maestro/00_setup_folder.yaml:69`, `30b_startup_overview.yaml:24`,
  `37_drawer_search.yaml:22`, `39a_mx_palette.yaml:27`, `39b_mx_schedule.yaml:22`,
  `39c_mx_gestures.yaml:60` — «Файлов .org теперь 13».
- **Факт:** в `.maestro/fixtures/` **14** `.org`-файлов; с id-фикстурами
  (`id-source.org`/`id-target.org`, staging `run.sh`) в seed-папке **16**
  (плюс перф-файл/large-edit.org при наличии). База `fe79406` уже имела 13
  фикстур при комментарии «12» — рассинхрон возник при добавлении
  `fold-persist-fresh.org` (bbfa314, M61) и был унаследован: T-301 увеличил
  устаревшее «12» на единицу вместо пересчёта.
- **Репродьюсер (точные шаги):** `ls .maestro/fixtures/*.org | wc -l` → **14**;
  `git ls-tree fe79406 .maestro/fixtures/ --name-only | wc -l` → **13** (при
  комментарии «12» на базе). Трейлер `Fixture-Check:` коммита `3dbe437`
  утверждает «count-комментарии обновлены 12→13» — механически верно, фактически нет.
- **Влияние:** нулевое функциональное (count-assert'ов нет, `scrollUntilVisible`
  не зависит от числа строк; проверено). Попутно: `96_id_link.yaml:34`
  («14 файлов, включая id») теперь тоже устарел (16) — прежний долг, пакетом
  не тронут; флоу 30a/35/36/38/39/50/70 несут древнее «9» (в т.ч. **38**,
  явно названный в контракте T-301 «при необходимости»).
- **Рекомендация:** пересчитать и обновить комментарии одним docs-коммитом
  (или убрать точные числа, оставив «список растёт — прокручиваем»). Не блокер.

### D-3 (minor) — IME-перекрытие drawer: обход задокументирован, но root-cause противоречит архитектуре жестов, продуктовый долг не отслежен

- **Где:** обход — `.maestro/00_setup_folder.yaml:76-137`, `109_tags_exclude_inheritance.yaml`
  (шаги с drawer); запись — `docs/testing-flaky.md:149-158` (п.20, обновление
  T-301) и T-301 «Отклонения» п.1. Продуктовый код: `AgendaScreen.kt:676-678`
  (IME-запрос перезапускается по `state.groups/viewMode/weekOffset/loading`),
  `AgendaScreen.kt:684-695`, `AgendaScreen.kt:713` (`dialogOpen = mxSheetOpen ||
  filterPanelOpen || planningTarget != null` — **файловый drawer не учитывается**),
  `AgendaScreen.kt:844-850` (drag-путь гасит IME перед `onOpenDrawer`),
  `DrawerHost.kt:63-68` (M3 `ModalNavigationDrawer`).
- **Суть:** обход НЕ молчаливый (запись в testing-flaky есть, требования входа
  выполнены). Однако объяснение автора «свайп Maestro приходит платформенным
  жестом drawer в обход drag-обработчика повестки» противоречит комментарию
  T-223 (`AgendaScreen.kt:536-539`): горизонтальный детектор повестки консюмит
  жест РАНЬШЕ anchoredDraggable M3 и открывает drawer явным `onOpenDrawer`
  (с `keyboard?.hide()`). Правдоподобный продуктовый механизм: после открытия
  drawer эффект IME-запроса (`AgendaScreen.kt:676-678`) перезапускается при
  смене `groups/loading` (завершение индексации) и снова поднимает клавиатуру
  поверх нижней части панели — этот путь доступен и реальному пользователю
  (открыть drawer свайпом во время обновления повестки). Как продуктовый
  дефект поведение нигде не отслежено (в BACKLOG/OQ строки нет; testing-flaky —
  реестр тестовых сред, не продуктовых долгов).
- **Репродьюсер (device-шаги, эмулятор):** (1) флоу 00 или вручную: выбрать
  seed-папку, дождаться повестки с поднятой клавиатурой (M70/FR-9); (2) свайп
  слева направо `10%,50% → 90%,50%` (500 мс) — drawer открыт; (3) дождаться
  завершения индексации (обновление `groups`) и наблюдать, поднимается ли IME
  вновь поверх «Обновить список»; (4) вариант без ожидания: сразу после
  открытия drawer тапнуть поле фильтра и проверить, что `hideKeyboard` гасит
  IME, а последующий refresh повестки не поднимает её снова. Шаги (3)/(4)
  отличают продуктовый механизм от тест-артефакта.
- **Классификация:** minor — поведение существует с M70 (не регресс M73),
  тест-обход задокументирован и легитимен, продуктовое поведение пакет не менял.
- **Рекомендация:** строка в BACKLOG (или OQ): «IME повестки перекрывает низ
  файлового drawer при открытии свайпом / перезапрос IME не учитывает
  drawerOpen» — с ручной device-проверкой root-cause; фикс вне M73.

### D-4 (minor) — осиротевший KDoc в SettingsScreen.kt (косметика)

- **Где:** `app/src/main/java/com/example/andromacs/feature/settings/SettingsScreen.kt:658-662`:
  строка `/** The message of an invalid TODO keyword set (S-021 FR-3). */`
  осталась над новым KDoc `currentTagsExcludeText` (два KDoc подряд), а
  `todoKeywordsErrorMessage` (строка 677) лишился своего документа.
- **Репродьюсер:** `sed -n '656,678p' app/src/main/java/com/example/andromacs/feature/settings/SettingsScreen.kt`.
- **Влияние:** только читаемость; компиляция/поведение не затронуты.
- **Рекомендация:** вернуть KDoc к `todoKeywordsErrorMessage` (одна строка
  правки в любом docs/refactor-коммите пакета).

---

## 2. Что проверено и проблем не найдено

| Пункт | Как проверено | Результат |
|---|---|---|
| **FR-1: модель `OrgTagsExclusion`** — DEFAULT `["ARCHIVE"]`, MAX_LENGTH 200, org-tag-re `[\p{L}\p{N}_@#%]+`, дедуп с порядком первого вхождения, регистр сохраняется, кириллица | `OrgTagsExclusion.kt` (чтение) + `OrgTagsExclusionTest` 12 тестов (прогон ревьюера): `a a b → [a,b]`, `b a b → [b,a]`, `ARCHIVE archive` — оба, `дом работа`, `bad:tag/a+b/a-b/a|b/{x}` → INVALID_CHAR, 201 символ → TOO_LONG | ок |
| **FR-2: null vs пустая строка** — null → DEFAULT; blank → emptyList; невалидное хранимое → DEFAULT (защитный fallback) | `fromStorageOrDefault` + тест `fromStorageOrDefault distinguishes null from empty`; `DataStoreFolderSettingsRepositoryTest`: `""` сохраняется как есть (ключ НЕ стирается), `null` удаляет ключ; `FolderSettingsTest` — дефолт поля null | ок, с паттерном `todo_keywords` (blank стирает ключ) НЕ перепутано — различие явно зафиксировано в KDoc и тестах |
| **FR-2: ключ DataStore** `tags_exclude_from_inheritance`, метод `writeTagsExcludeFromInheritance` | `DataStoreFolderSettingsRepository.kt:115-125` (remove при null, иначе запись как есть), KDoc-список ключей дополнен | ок |
| **FR-4: wire аддитивный** — `config/set`, ключ `tagsExcludeFromInheritance`, массив строк (пустой допустим), невалидный тег → IllegalArgumentException на клиенте | `EmacsProtocol.kt` (`CONFIG_SET`, `ConfigSetParams.init`, `EmacsCall.ConfigSet.paramsJson`); `JsonRpcCodecTest` (+2: точный wire-JSON, пустой массив, `bad:tag` → IAE); `EmacsEngineClientTest`: CRASHED → retry, обе отправки с тем же массивом (идемпотентность) | ок |
| **Версия протокола "1", bridge "8"** | `EmacsProtocol.kt:50` (`protocolVersion = "1"` не тронут), мост `andromacs-bridge-protocol-version "1"` без изменений, `andromacs-bridge-version "8"` + строка истории; self-test ok 4/5 (hello/status) — host-прогон | ок |
| **Wire-форматы существующих методов не менялись** | diff моста: только новая ветка диспетчера, новый обработчик, дефолт-инициализация в `--org`, версия; diff `EmacsProtocol.kt`: только добавления. Host self-test базы (248 кейсов) против HEAD: те же 3 environmental-падения, остальные ожидания без изменений | ок |
| **FR-4/FR-8: обработчик моста** — не-массив/не-строка/невалидный тег/нет ключа → -32602; org загружен ДО setq; идемпотентность | `andromacs-bridge--handle-config-set` (строки 1185-1208): `alist-get` → проверка vectorp/consp → каждый элемент stringp + org-tag-re → `(andromacs-bridge--org)` → setq; `:null-object :null`/`:false-object :false` парсинга дают -32602 и для JSON null/false/true; пустой вектор проходит (truthy). Host-прогон: ok 57…65, идемпотентность ok 59 | ок |
| **Дефолт ARCHIVE обеспечен и для «голого» скана / внешнего движка с мостом v8** | `andromacs-bridge--org` (строки 186-198): при первом require, если переменная nil → `("ARCHIVE")`; непустое пользовательское значение не перетирается. Факт bundled org 9.8.7 default=nil проверен ревьюером independently (см. прогоны). Старый мост без config/set → -32601 → лог (штатная деградация, спека §8) | ок |
| **FR-6: список действует в MATCH-сканах, переиндексация не нужна** | глобальная переменная читается `org-map-entries`; `andromacs-bridge--headlines` (строка 341) вызывает `--org` и сбрасывает visiting buffer (T-245); `config/set` индекс не инвалидирует. Host-прогон: смена списка мгновенно меняет выдачу `outline/query` без переиндексации | ок |
| **FR-5: проводка после hello, ДО reconcile** | `AppContainer.activateEmacsEngine` (строки 362-383): ветка `EngineResult.Success` → чтение настройки → `applyTagsExcludeFromInheritance` → затем `reconcileCurrent`; покрывает старт (`refreshEmacsEngine`), рестарт (`restartEmacsEngine:339-343`), смену команды | ок |
| **FR-5: callback при сохранении — только если эффективный список изменился** | `SettingsViewModel.saveTagsExclude`: сравнение `fromStorageOrDefault(value) != fromStorageOrDefault(previous)`; тест `saving the same effective tags-exclude list does not call the engine` (сохранение "ARCHIVE" поверх "ARCHIVE" → 0 вызовов); reset сравнивает с DEFAULT | ок |
| **FR-5: best-effort, Noop не вызывает** | `AppContainer.applyTagsExcludeFromInheritance:442-465`: ранний выход при `NoopEmacsEngine` (Noop НЕ оборачивается Instrumented — строка 223), try/catch с пробросом CancellationException, лог Failure/исключения; обёртка в activate тоже best-effort | ок |
| **FR-3: UI** — раздел после TODO-ключевых, до Emacs-секции; ошибка под полем; невалидное не сохраняется; «Сейчас: …» с маркерами | `SettingsScreen.kt:359-425` (порядок проверен чтением: после notice TODO-ключевых, строка 357); `canSaveTagsExclude = !loading && error == null`; `SettingsViewModelTest` (невалидное → 0 записей, callback не вызван); `SettingsScreenTest` (кнопка disabled при ошибке); строки `settings_tags_exclude_*` (подсказка: регистр, пусто = наследуется всё, Сброс = умолчание) | ок |
| **FR-3: testTags** `tags-exclude-input/-save/-reset` | константы `TAGS_EXCLUDE_*_TAG` (SettingsScreen.kt:120-122) — единый источник для экрана, instrumented-теста и Maestro 109 | ок |
| **R-DISCIPLINE: hoisting, лямбды** | draft/error/saved живут в `SettingsUiState` (ViewModel), экран читает `state.tagsExcludeDraft`; колбэки — `viewModel::saveTagsExclude` и т.п. (свежее состояние на момент вызова); лямбда AppRoot захватывает только container; `saveTagsExclude` читает draft из `_state.value` в момент вызова | ок, прецедент T-214 не воспроизводится |
| **FR-7: справка** | `agenda_help_tags_body` дополнен абзацем: наследование, исключение из настройки (умолчание ARCHIVE), локальный тег матчится всегда | ок |
| **FR-8: self-test кейсы соответствуют спеке TC-3** | дефолт `+ARCHIVE → (0)`, `+project → (0 1 2)`, `+work → (3 4)`, `-ARCHIVE → (1 2 3 4)`; свой список `+project → (0 2)`; пустой `+ARCHIVE → (0 1 2)`; 4 ошибки -32602; восстановление дефолта в unwind-protect. Ожидания сверены с семантикой org и независимо прогнаны на host (ok 53…66) | ок, не подгонка под реализацию |
| **Фикстуры** | bridge-only в `emacs/tests/fixtures/` (НЕ `test-fixtures/org/`); seed-копия идентична (blob f8ca782); без TODO/дат; selftest-скрипт: фикстура в списке обязательных + cp | ок |
| **R-RERUN: seed не меняет count-ожидания** | паттерны 104 не встречаются в фикстуре; count-assert'ов нет; `Fixture-Check:` трейлер в `3dbe437`; `--only 00,109` incluye 00 | ок (комментарии — см. D-2) |
| **R-TRACE: Maestro 109** | комментарии «Состояние» после каждого шага; три состояния семантики проверены (`+project` с настройкой → (0 2); `+ARCHIVE` → только родитель; после Сброса → все три); диалоги тапаются по тексту (testing-flaky п.18); финал оставляет настройку в дефолте | ок |
| **Обход IME задокументирован** | testing-flaky п.20 (обновление T-301), T-301 «Отклонения» п.1, комментарии в 00/109; воспроизведение на HEAD заявлено автором | запись есть (нюанс root-cause — D-3) |
| **Документы** | STATE 74 строки (≤80), сводка M73 «AC ожидается»; BACKLOG без done-строк (T-297 удалён, статус done в task-файле); реестр деплоев: строка M73, sha/размер совпали с артефактом; milestones/README: строка M73; task-файлы обновлены (статусы/история/круги+модель); OQ-S054-1…4 в реестре; docs-lint SUCCESS | ок (CHANGELOG — D-1) |
| **Скоуп коммитов** | каждый коммит трогает файлы своей задачи + процессные docs; T-300: 8 тест-фейков — тривиальные `= Unit`/copy-реализации нового метода интерфейса (неизбежный ripple, задокументирован как круг 2); T-298: +`ClockTable` в round-trip `JsonRpcCodecTest` — тестовое усиление существующего метода, wire не меняет | ок, файлы вне контрактов без обоснования отсутствуют |

### Замечания-наблюдения (не дефекты)

1. **«ARCHIVE (умолчание)» при явно сохранённом `ARCHIVE`.** `currentTagsExcludeText`
   (SettingsScreen.kt:664-670) маркирует умолчанием любой эффективный список,
   равный `["ARCHIVE"]`, в т.ч. сохранённый пользователем. Спека FR-3 различия не
   требует; notice «Теги сохранены» подтверждает запись. Косметика, допустимо.
2. **Notice «Теги сохранены» после «Сбросить».** `resetTagsExclude` ставит
   `tagsExcludeSaved = true` — формулировка нейтральная («сохранено» = записано
   удаление ключа). Контракт notice для reset не регламентирует; допустимо.
3. **Draft не нормализуется после save.** `saveTagsExclude` пишет trim-нутое
   значение, но draft в state остаётся с пробелами по краям — как в паттерне
   TODO-ключевых; на сохранённое значение не влияет.
4. **Теоретическая ширина `\p{N}` vs `[[:alnum:]]`.** Kotlin `\p{N}` включает
   Nl/No (например `²`, `Ⅻ`), Emacs alnum может их не принять → config/set
   вернул бы -32602 (best-effort лог). Regex предписан спекой FR-1 дословно;
   org и сам такие теги не принимает. Не дефект реализации; при ревизии
   org-tag-re имеет смысл синхронизировать обе стороны.
5. **Посылка спеки «поведение текущих сборок не меняется» (§2/§8) фактически
   неверна для bundled org** (default=nil → ARCHIVE наследовался). Реализация
   обеспечила НОРМАТИВНОЕ поведение спеки (дефолт ARCHIVE не наследуется)
   дефолт-инициализацией в `--org` + config/set после hello; отклонение T-299 №1
   задокументировано и проверено ревьюером фактически. Это ошибка предпосылки
   спеки, не дефект кода; при закрытии стоит поправить формулировку спеки
   (или оставить как есть с ссылкой на отклонение T-299).

---

## 3. Покрытие AC спеки

| AC | Где проверено в diff/тестах | Статус |
|---|---|---|
| **AC-1** умолчание: `+ARCHIVE` матчит архивного родителя, но не детей без локального тега | self-test ok 53 (`+ARCHIVE → (0)`, host-прогон ревьюера); Maestro 109 шаг 4 (`+ARCHIVE` → только «Archived parent», `assertNotVisible` Child one/two). Повестка с MATCH: тот же путь `andromacs-bridge--headlines`/`org-map-entries` (код), отдельного нового agenda-кейса нет — механизм общий с outline | ✅ (outline — тестом; agenda — общий код-путь) |
| **AC-2** `ARCHIVE project` сохраняется, переживает перезапуск, применяется | `SettingsViewModelTest` (save → запись + callback), `DataStoreFolderSettingsRepositoryTest` (round-trip значения), `SettingsScreenTest.tagsExclude_sectionShowsTheCurrentListAndSaves`, Maestro 109 шаги 2-3 (`+project` → родитель + Child two, Child one отсутствует). Персистентность процесса — DataStore-тест + dogfood п.5 | ✅ |
| **AC-3** пустой список → наследуется всё; «Сбросить» → умолчание | self-test ok 60/61 (пустой → `+ARCHIVE → (0 1 2)`, host), VM/репозиторий: `""` сохраняется как есть; reset → ключ удалён, callback(null), `currentTagsExclude = "ARCHIVE"`; Maestro 109 шаг 5 (после Сброса `+project` → все три). Пустой список через UI в Maestro не прогоняется (TC-6 не требует) — покрыт self-test + unit + dogfood п.3 | ✅ |
| **AC-4** некорректное не сохраняется, причина под полем | `OrgTagsExclusionTest` (символы/длина), `SettingsViewModelTest.an invalid tags-exclude list is not stored…` (0 записей, 0 callback), `SettingsScreenTest.tagsExclude_invalidDraftShowsTheReasonAndDisablesSave`, строки ошибок INVALID_CHAR/TOO_LONG | ✅ |
| **AC-5** движок выключен: настройка сохраняется, `ENGINE_REQUIRED`, без падений | сохранение — чистый DataStore-путь (VM-тесты с фейковым callback не зависят от движка); `applyTagsExcludeFromInheritance` — ранний выход при Noop (код); query-путь `ENGINE_REQUIRED` диффом не тронут (существующие тесты T-092 зелёные в прогоне 1676/0) | ✅ |
| **AC-6** self-test зелёный; JVM зелёный; instrumented зелёный; Maestro `--only 00,109` зелёный; visual sanity | self-test: устройство 262/0 (автор) + host 262/3 environmental == база (ревьюер); JVM: 1676/0 (ревьюер); `SettingsScreenTest` 12/12 (автор, device — не перепрогонялся); Maestro 2/2 дважды (автор, трейлер Fixture-Check); visual sanity light+dark, bounds ниже статус-бара (автор, T-300/T-301) | ✅ (device-часть — заявленные прогоны автора) |
| **AC-7** деплой + dogfood владельца | артефакт проверен ревьюером (путь/имя/размер/sha256 == реестр == T-301); строка реестра M73 есть; dogfood-чек-лист 8 пунктов в T-301 передан; подтверждение владельца «AC ожидается» — штатно до закрытия | ✅ деплой; ⏳ подтверждение владельца (вне скоупа ревью) |

---

## 4. Отклонения от контрактов — оценка

| Отклонение (заявлено автором) | Оценка ревьюера |
|---|---|
| **T-299 №1:** дефолт-инициализация `("ARCHIVE")` в `andromacs-bridge--org` (bundled org объявляет nil) | **Допустимо и необходимо.** Факт проверен independently (org 9.8.7 default=nil). Без инициализации «голый» скан расходился бы с FR-1/§8. Непустое пользовательское значение не перетирается; явно выставленный пользователем nil неотличим от unset — ограничение принято спекой (дефолт приложения ARCHIVE нормативен). Поведение существующих сканов меняется ровно в сторону спеки (см. наблюдение 5) |
| **T-299 №2:** ожидания версии моста ok 4/5 обновлены 7→8 | **Допустимо** — прямое следствие FR-4 (`bridge-version "8"`); остальные 248 ожиданий не тронуты (host-сверка базы против HEAD) |
| **T-299 №3:** 7 environmental-падений на host | **Подтверждено частично:** у ревьюера на host 3 (clock/table legacy ×3), те же на базе; export/run на машине ревьюера прошли. Расхождение числа — среда, не регресс |
| **T-299:** имя обработчика `--handle-config-set` вместо `--config-set` из контракта; ветка диспетчера после clock/table, а не «рядом с outline/query» | **Допустимо** — следует существующей конвенции `--handle-*` и порядку методов; функционально идентично |
| **T-300:** reset отдельным suspend-методом (не через save("")) | **Допустимо и обязательно** — при семантике S-054 пустая строка осмысленна, «Сбросить» обязан удалять ключ (FR-2/FR-3); реализовано верно |
| **T-300:** testTag-константы в SettingsScreen.kt | **Допустимо** — единый источник строк для экрана/теста/Maestro |
| **T-300:** 8 тест-фейков вне списка «Затронутые файлы» (круг 2) | **Допустимо** — неизбежная реализация нового абстрактного метода интерфейса; тривиальные `= Unit`/copy, поведение тестов не меняют; задокументировано |
| **T-300:** нет JVM-теста `AppContainer` (проводка после hello) | **Допустимо по контракту** («Необходимые тесты» не требуют); риск закрыт чтением кода ревьюером + end-to-end Maestro 109 (шаг 5 проверяет применение после reset через живой движок) + self-test моста. Рекомендация на будущее: JVM-тест activate-пути с FakeEmacsEngine укрепил бы FR-5 |
| **T-301:** обход IME в 00/109 вместо продуктового фикса | **Допустимо как тест-изменение** (вне контракта продуктовый код не менялся, запись testing-flaky п.20 есть). Нюанс root-cause и отсутствие продуктового трекинга — D-3 |
| **T-301:** count-комментарии обновлены в 00/30b/37/39a/39b/39c, но не в 38 (назван в контракте) | **Формально допустимо** («при необходимости»; в 38 древнее «9», не «12»), но фактическая неточность обновлённых чисел — D-2 |
| **T-298:** +`ClockTable` в round-trip JsonRpcCodecTest | **Допустимо** — тестовое усиление существующего метода, wire-формат не меняет |

---

## 5. Итог

- Семантика S-054 (FR-1…FR-8) реализована корректно; ключевое различие
  null/пустая строка выдержано на всех уровнях (модель → DataStore → VM →
  wire → мост), регрессий существующих методов нет (независимая host-сверка).
- **Дефекты: blocker 0 / major 0 / minor 4** (D-1 CHANGELOG, D-2 count-комментарии,
  D-3 IME-долг без продуктового трекинга, D-4 осиротевший KDoc). Ни один не
  блокирует закрытие M73 по R-REVIEW-IND; D-1/D-2/D-4 рекомендуется поправить
  при закрытии, D-3 — внести в BACKLOG.
- Закрытие M73 остаётся за владельцем (dogfood-чек-лист T-301, AC-7).

*Ревьюер: независимая сессия (R-REVIEW-IND), код не правил; демоны Gradle
остановлены в конце рабочего блока.*