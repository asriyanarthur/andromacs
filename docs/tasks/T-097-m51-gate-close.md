# T-097: Гейт M51 — E2E/замеры/документы/деплой, закрытие «хвоста»

> ред. 2026-12-09: настройка выключения Emacs убрана (ADR-0024, P-008).
> Упоминания ключей `emacs_engine_*`, ADR-0005 и «включите движок» ниже —
> исторические: то, что было сделано тогда (убрано в P-008).


- **ID:** T-097
- **Статус:** `done` (гейт зелёный 2026-11-22; AC milestone — ожидание «принимаю» владельца, R-DEBT)
- **Milestone:** M51
- **Связь со спецификацией:** S-016 (AC-1…AC-10; этап 8)
- **Обоснование выбора движка:** не применимо (гейт-задача).
- **Исполнитель:** tester (прогоны) + primary (документы/реестр) + deployer (APK)

## Контекст

Write-path трогает чувствительные данные пользователя (правило 11 docs/15:
hash/revision/conflict — обязательные тесты), поэтому на закрытие M51 —
ПОЛНЫЙ гейт один раз (исключение из быстрого режима, решение primary:
логика записи изменилась). Read-only этапы проверены в T-091/T-092.

## Описание работы

1. **tester:** `scripts/check.sh` (JVM + lint + assembleDebug) → полный
   connected-сьют → полный Maestro (включая новые 86/87/88, `--only` не
   нужен — полный) → check-90 → `scripts/emacs-bridge-selftest.sh` →
   перф-замеры `perf.emacs.*` (холодный старт движка, render/plan/export;
   база — эмулятор, OQ-018) → скриншоты light/dark новых экранов.
   Отчёт: root-cause падений + гипотезы; фиксы — задачами executor'у (R-E2E).
2. **primary:** STATE/BACKLOG/CHANGELOG (≤3 строки на запись), файлы задач
   (круги/модели), реестр деплоев по отчёту deployer'а; перенос M51 в архив
   после «принимаю» владельца.
3. **deployer:** сборка после коммита (чистое дерево) → APK в папку
   тестирования → shasum/размер/коммит в отчёте.
4. **Владелец:** dogfood на устройстве (org-query agenda, outline-запрос,
   capture/refile/export с включённым движком; выключенный движок → пункты
   недоступны, базовый UX жив) → «принимаю» = AC milestone.

## Acceptance criteria

- AC-1: полный гейт зелёный (check.sh, connected, Maestro incl. 86/87/88,
  check-90, selftest моста).
- AC-2: замеры в бюджете S-016 NFR-10/11 (agenda/outline ≤3 с,
  capture/refile/export ≤10 с); холодный старт движка зафиксирован.
- AC-3: APK в папке тестирования, строка в реестре деплоев.
- AC-4: документы обновлены; M51 закрыт «принимаю» владельца (R-DEBT) —
  **выполнено 2026-11-22** (dogfood `a118c09`, архив [M51](../history/milestones/M51.md)).

## Проверки

- tester: полный гейт (см. выше); primary/deployer код не правят.

## Запреты

- tester/deployer код не правят; primary эмулятор/Maestro/adb не трогает.

## Зависимости

- От: T-091…T-096; на: закрытие M51.

## Оценка сложности

M (гейт).

## Доказательства гейта

**Дата:** 2026-11-22. **Коммит:** `961a7c0` (код `a118c09`), дерево чистое на старте.
**Окружение:** эмулятор arm64 AVD `andromacs_test` (тёплый контур), JDK 17,
`ANDROID_HOME` задан. Артефакты прогона: `.maestro/out/20261122-200202/`.

| Шаг | Команда | Итог |
|---|---|---|
| 1. JVM+lint+assemble | `scripts/check.sh` | **SUCCESS**; cargo 19/0; JVM: emacs 143, io 247, parser 359, editor 299, logging 26, git 12, app 629 — 0 fail; lint OK; assembleDebug OK |
| 2. connected | `./gradlew :app:connectedDebugAndroidTest` | **BUILD SUCCESSFUL** 12 м 26 с; 166 тестов, 0 fail, 0 err, 1 skip (ABI arm64-only, known flaky №3) |
| 3. Maestro full | `.maestro/run.sh --device emulator-5554` | 29 флоу: **25 PASS**, **4 FAIL** (87, 88, 90, 92); check-90 **FAIL=5** (следствие падения 90) |
| 4. check-90 | внутри run.sh | FAIL=5: нет MARKER в large-edit.org, нет `perf.editor.window`/`ui.editor.save`; crash-буфер/ANR/PID — PASS (следствие: флоу 90 не дошёл до записи) |
| 5. selftest моста | `scripts/emacs-bridge-selftest.sh` | **PASS 190/0** (реальный Emacs на эмуляторе) |
| 6. перф `perf.emacs.*` | журнал «Диагностики» (эмулятор, OQ-018) | все методы в бюджете S-016 NFR-10/11 (таблица ниже) |
| 7. скриншоты light/dark | temp-флоу (вне репо) | 8 PNG, фон/читаемость OK, верхние контролы y≥183 px (статус-бар ≈63 px) |
| 8. память | `memory_pressure -Q` | free 63% до → 53% после (устойчиво >15%) |

**Перф (эмулятор, cold/warm одного процесса):**

| Метод | durationMs (все вызовы, success) | Бюджет | Итог |
|---|---|---|---|
| `agenda/build` | 1889 / 2292 / 2965 | ≤3000 (NFR-10) | ✔ |
| `outline/query` | 193 | ≤3000 (NFR-10) | ✔ |
| `capture/render` | 30 / 86 / 90 / 155 | ≤10000 (NFR-11) | ✔ |
| `refile/plan` | 26 / 61 | ≤10000 (NFR-11) | ✔ |
| `export/run` | 1183 | ≤10000 (NFR-11) | ✔ |

Холодный старт движка (`hello`, первый вызов после запуска процесса): 1329–3554 мс;
повторные `hello` — 1 мс. Первый `file/index` после старта 1868–4913 мс (холодный
ART/распаковка), прогретые — 11–90 мс. Все исходы `success`, ошибок/таймаутов нет.

**Скриншоты** (`.maestro/out/20261122-200202/screenshots/`):
`light_capture_form.png`, `light_capture_preview.png`, `light_refile_preview.png`,
`light_export_dialog.png`, `dark_capture_form.png`, `dark_capture_preview.png`,
`dark_refile_preview.png`, `dark_export_dialog.png`.
Проверено: светлый/тёмный фон консистентен, текст читаем, контент ниже статус-бара
(bounds верхних элементов: `Захват (Emacs)` y=183, `Перенести (Emacs)` y=183,
диалог `Экспорт (Emacs)` y=1052).

**Красные (root-cause, код/флоу НЕ правились — фикс задачей executor'у по R-E2E):**

1. **`87_emacs_refile`** — «`Emacs-движок: доступен` is visible» ложно; на скриншоте
   тумблер ВЫКЛ, статус «Движок выключен». Причина: флоу 86 оставляет движок
   включённым, а 87 безусловно тапает `emacs-enabled`, ожидая дефолт OFF →
   выключает. Порядковая зависимость флоу (не env). **Подтверждено**: контрольный
   `--only 00,87` (после `pm clear`, движок OFF) — **PASS**.
   Лог: `.maestro/out/20261122-200202/87_emacs_refile.log`.
2. **`88_emacs_export`** — «`Заголовок один` is visible» ложно на открытии demo.org;
   следствие №1: после выключения движка 87 флоу 88 включает его заново (холодный
   unpack) и outline не успевает за 30 с (на скриншоте к моменту снятия заголовок уже
   виден). Та же посылка «тумблер OFF по умолчанию».
   Лог: `.maestro/out/20261122-200202/88_emacs_export.log`.
3. **`90_editor_large_typing`** — «`large-edit.org` is visible» ложно: в панели
   15 файлов, `LazyColumn` показывает ~7 строк, `large-edit.org` ниже фолда (список
   сортируется по mtime desc; staging фикстур получает свежий mtime и уходит в
   алфавит, а large-edit пушится отдельно со старым mtime — в самый низ). Флоу
   ждёт `visible` без `scrollUntilVisible` (устарел после роста набора фикстур,
   паттерн T-196). Лог: `.maestro/out/20261122-200202/90_editor_large_typing.log`.
4. **`92_table_edit`** — «`tables.org` is visible» ложно, тот же класс: `tables.org`
   ниже фолда, скролла нет. **Подтверждено** контрольным `--only 00,92` — FAIL и в
   изоляции. Лог: `.maestro/out/20261122-205433/92_table_edit.log`.
5. **check-90 (FAIL=5)** — прямое следствие №3: флоу 90 не открыл/не сохранил файл,
   поэтому MARKER отсутствует и `perf.editor.window`/`ui.editor.save` в журнале нет.
   Самостоятельной регрессии записи не показывает.

**Вывод:** зелёные check.sh, connected, selftest, перф, скриншоты. Красные — 4
Maestro-флоу: 87/88 (порядковая зависимость от состояния тумблера движка) и 90/92
(файл ниже фолда в панели, нет scroll). Код и фикстуры гейт не валит.

### Точечный перезапуск после T-233 (R-RERUN)

**Дата:** 2026-11-22. **Коммит:** `6674a64` (test-only флоу поверх гейт-коммита
`961a7c0`), дерево чистое. **Окружение:** тёплый эмулятор `emulator-5554`
(AVD `andromacs_test`, arm64), JDK 17, `ANDROID_HOME` задан; демоны/эмулятор не
останавливались. Артефакты: `.maestro/out/20261122-210646/`.

**Команда:** `.maestro/run.sh --device emulator-5554 --only 00,86,87,88,90,92
--keep-emulator` — 528 с (сборка + 6 флоу).

| Флоу | Итог | Время |
|---|---|---|
| 00_setup_folder | PASS | 33 с |
| 86_emacs_capture | PASS | 89 с |
| 87_emacs_refile | **PASS** (был красный) | 81 с |
| 88_emacs_export | **FAIL** (остался красным) | 123 с |
| 90_editor_large_typing | **PASS** (был красный) | 66 с |
| 92_table_edit | **PASS** (был красный) | 75 с |

Итог `run.sh`: **PASS=5 FAIL=1**. `check-90` (внутри run.sh и отдельно
`.maestro/check-90.sh emulator-5554 org-e2e .maestro/out/20261122-210646`) —
**FAIL=0**, 11/11 PASS: файл = исходник + маркер (409237 + 21 = 409258 Б),
маркер один (offset=19), байт-в-байт, дубликата нет, crash/ANR/PID OK,
`perf.editor.window` + `ui.editor.save` в журнале; PSS 113360 КБ (инфо).

**AC-1 T-233 подтверждён прогоном (87):** в логах 87 и 88 шаг
`Run flow when id: emacs-enabled is not visible` → **SKIPPED**, т.е. после 86
движок ON/AVAILABLE и условный шаг его не трогает; `Emacs-движок: доступен` и
`assertVisible id: emacs-mode` — COMPLETED. Слепого toggle нет, 87 в полном
порядке 00,86,87,88 зелёный.

**AC-2 T-233 подтверждён прогоном (90/92):** оба нашли файл через
`Scrolling DOWN until "large-edit\.org"/"tables\.org"` → COMPLETED → tap;
90/92 PASS в полном порядке. (Изолированные `--only 00,90`/`00,92` в этом
перезапуске не гонялись — изоляция остаётся подтверждённой статикой T-233.)

**Остаточный красный 88 — отдельный дефект селектора, не порядок движка:**

- Шаг: `extendedWaitUntil visible: "Заголовок один"` (88 yaml:81) после tap
  demo.org; FAIL ровно через 90.2 с (21:11:18.110 → 21:12:48.295).
- В иерархии на момент падения узел УЖЕ есть и виден: `outline-body-2`,
  bounds `[21,346][1048,535]`, text `"* Заголовок один\n  Текст первой заметки.\n"`.
  То же в иерархии прошлого гейта (`out/20261122-200202/.../step-017-...json`) —
  значит это не таймаут и не холодный старт.
- Root-cause: Maestro `text` — полносовпадающий `Regex.matches` (проверено
  `javap` по `maestro-client.jar`: `Filters.textMatches` → `Regex.matches`),
  а узел содержит заголовок+тело одной строкой; литерал без `.*` не матчится
  никогда. В 87 тот же факт обойдён regex `.*Заголовок один.*` (yaml:82), в 88
  три литерала (81, 107, 137) и только один regex (102).
- Гипотеза фикса (не применялся, test-only — отдельная задача executor'у):
  заменить 3 литерала на `".*Заголовок один.*"` (как в 87/102), затем прогнать
  88; следующие шаги (txt/html-экспорт) уже не проверялись.
- Лог: `.maestro/out/20261122-210646/88_emacs_export.log`; PNG (один, упавший
  шаг): `.../88_emacs_export.debug.log/.maestro/tests/2026-11-22_211040/88 Emacs-export: html_txt через temp-файл зеркала → SAF (T-096, S-016 US-23)/screenshots/step-017-assertCondition-Заголовок_один.png`.

**Память:** free 52% до → 53% после (устойчиво >15%); демоны и эмулятор не
останавливались.


### Точечный перезапуск после T-233 — вторая итерация (коммит 6a797a1)

Запуск: `.maestro/run.sh --device emulator-5554 --only 00,86,87,88 --keep-emulator`
(артефакты `.maestro/out/20261122-212118`, тёплый эмулятор, демоны не
останавливались). 90/92/check-90 не перезапускались (R-RERUN: зелёные в
предыдущем прогоне, не менялись).

- **00, 86, 87 — PASS** (87 снова подтверждает AC-1: условный тумблер движка
  SKIPPED, движок после 86 ON).
- **88 — FAIL на другом шаге.** Шаг 2 (`extendedWaitUntil visible:
  ".*Заголовок один.*"`) прошёл — **фикс T-233 круг 2 подтверждён**: regex-
  матчер работает, полносовпадающий `Regex.matches` больше не блокирует шаг.
  Красный теперь шаг 3: `tapOn id: mx-item-org-export` →
  `Element not found: Id matching regex: mx-item-org-export` (59 с флоу).
- Root-cause: палитра M-x не отфильтрована; `org-export` — 4-й в группе FILE
  (`MxCommands.ALL = HEADING + FILE`, 9 heading-команд, потом FILE:
  agenda-list, capture, clock-out, export), т.е. ~13-й элемент. `LazyColumn`
  листа компонит только видимые ~7 строк при открытом IME ⇒ узла в иерархии
  нет вообще, `tapOn` по id ищет в дереве, а не в модели списка. На скриншоте
  палитра: org-clock-in … org-set-property, `org-export` отсутствует (он ниже).
  В 87 та же палитра фильтруется `inputText: "refile"` (yaml:94), в 88 ввод
  перед tap отсутствует.
- Гипотеза фикса (test-only, не применялся — executor'у): перед tap добавить
  `inputText: "export"` в `mx-input` (паттерн 87) либо `scrollUntilVisible` по
  id; сами экспортные шаги (txt/html/SAF) этим прогоном не проверялись.
- PNG (один, упавший шаг): `.maestro/out/20261122-212118/88_emacs_export.debug.log/.maestro/tests/2026-11-22_212508/88 Emacs-export: html_txt через temp-файл зеркала → SAF (T-096, S-016 US-23)/screenshots/step-020-tapOnElement-mx-item-org-export.png`;
  лог `.maestro/out/20261122-212118/88_emacs_export.log`.

**Память:** free 52% до → 52% после (устойчиво >15%); эмулятор и демоны живы.

### Точечный перезапуск после T-233 — третья итерация (коммит dc07807)

Запуск: `.maestro/run.sh --device emulator-5554 --only 00,86,87,88 --keep-emulator`
(артефакты `.maestro/out/20261122-213045`, тёплый эмулятор `andromacs_test`,
демоны не останавливались; общее время ~5,5 мин). 90/92/check-90 не
перезапускались (R-RERUN: зелёные в прогоне 20261122-210646, не менялись).

- **00 — PASS**, **87 — PASS** (80 с, снова зелёный: фильтр `inputText:
  "refile"` + `tapOn: ".*org-refile.*"`).
- **86 — FAIL (новый красный, ранее зелёный).** Шаг `extendedWaitUntil visible:
  "Emacs-движок: доступен"` (86:45) не дождался за 90 с — при этом движок
  **поднимается успешно**: в logcat `AndromacsEmacs: emacs engine ready: GNU
  Emacs 31.1 / andromacs-bridge 5` (21:31:58, через ~4 с после `ui.settings.save`),
  строка режима `Режим: встроенный Emacs 31.1-3 …` (`emacs-mode`) на месте.
- Root-cause 86: не состояние движка, а **видимость карточки статуса**. В
  hierarchy на момент падения экран стоит у верха страницы: `emacs-save` —
  `[42,2209][1035,2335]`, а узел `emacs-status-detail` (текст «Emacs-движок:
  доступен») ниже экрана (2400 px) и в дерево не попадает. Один `swipe`
  1800→900 (yaml:36-38) прокручивает недостаточно — статус-карточка за краем.
  В 88 тот же шаг зелёный, потому что там **два** swipe (yaml:54 и внутри
  условного блока yaml:46). Это test-only флак прокрутки: нужен
  `scrollUntilVisible` (или второй swipe) до ожидания — код не правился.
- **88 — FAIL (шаг 3, но новая причина).** Фикс круга 3 (фильтр палитры)
  **работает**: после `inputText: "export"` в палитре остаётся один пункт
  `org-export` (TextView + кликабельный узел `[0,431][1080,588]`), т.е.
  LazyColumn-компоновка больше не мешает. Красный теперь на
  `extendedWaitUntil visible: id: mx-item-org-export` (88:100) — в hierarchy
  палитры **ноль** `resource-id` с префиксом `mx-` (grep по dump = 0).
- Root-cause 88: `testTagsAsResourceId` выставлен на ComposeView MainActivity
  (`MainActivity.kt:104`), но M-х палитра — `ModalBottomSheet`
  (`MxPaletteSheet.kt:72`), т.е. отдельное окно/`ComposeView` (Dialog), и флаг
  туда не наследуется ⇒ testTag-и палитры (`mx-input`, `mx-item-*`,
  `mx-sheet`) в accessibility не экспортируются как resource-id. Поэтому
  id-матчер для палитры в Maestro не сработает **никогда**. 87 это обходит:
  фильтр + `tapOn: ".*org-refile.*"` по ТЕКСТУ (yaml:98). Гипотеза фикса
  (test-only): в 88 заменить оба `tapOn/waitUntil id: mx-item-org-export` на
  текстовый матчер `".*org-export.*"` (по образцу 87). Сам in-app testTag
  можно не трогать (Compose-UI-тесты идут по unmerged-дереву).
- PNG (один, упавший шаг 88): `.maestro/out/20261122-213045/88_emacs_export.debug.log/.maestro/tests/2026-11-22_213459/88 Emacs-export: html_txt через temp-файл зеркала → SAF (T-096, S-016 US-23)/screenshots/step-022-assertCondition-mx-item-org-export.png`;
  PNG 86: `.../86_emacs_capture.debug.log/.maestro/tests/2026-11-22_213128/86 Emacs-capture: шаблон → предпросмотр → отмена_запись (T-094, S-016 US-21)/screenshots/step-011-assertCondition-Emacs-движок_доступен.png`.

**Итог итерации:** ядро гейта без изменений; гейт **не закрыт**: 00/87 зелёные,
86 и 88 красные по test-only причинам (прокрутка статус-карточки; id-матчер в
ModalBottomSheet, нужен текст). Код/флоу не правились — передано executor'у.

**Память:** free 52% до → 52% после (устойчиво >15%); эмулятор и демоны живы.

### Точечный перезапуск после T-233 — четвёртая итерация (коммит 7f0e63d)

Запуск: `.maestro/run.sh --device emulator-5554 --only 00,86,87,88 --keep-emulator`
(артефакты `.maestro/out/20261122-214707`, тёплый эмулятор `emulator-5554`
AVD `andromacs_test` arm64, JDK 17, `ANDROID_HOME` задан; демоны/эмулятор не
останавливались; сборка успешна, общее время ~5 м 45 с). 90/92/check-90 не
перезапускались (R-RERUN: зелёные в прогоне 20261122-210646, не менялись).

| Флоу | Итог | Время |
|---|---|---|
| 00_setup_folder | PASS | 26 с |
| 86_emacs_capture | **PASS** (был красный в 3-й итерации) | 1 м 34 с |
| 87_emacs_refile | PASS | 1 м 19 с |
| 88_emacs_export | **PASS** (был красный 4 круга) | 1 м 39 с |

Итог `run.sh`: **PASS=4 FAIL=0**. Цепочка 86/87/88 впервые полностью зелёная.

**Круг 4 подтверждён прогоном:**

- **86 (scrollUntilVisible статуса).** Фиксированный `swipe`+`wait`
  «Emacs-движок: доступен» заменён `scrollUntilVisible` (DOWN, 90 с) —
  узел `emacs-status-detail` найден и дождались, шаг COMPLETED. Прежний флак
  прокрутки снят.
- **88 (текст-матчеры в окнах-шитах/диалогах).** Все 42 команды флоу —
  `COMPLETED`; пройдены оба прохода палитры M-x (`inputText "export"` →
  `.*org-export.*`), выбор формата `Текст (TXT)`/`HTML` по тексту,
  txt-предпросмотр + `Закрыть`, html → системный SAF-диалог (DocumentsUI) →
  `SAVE` → `ОК`. id-матчеры палитры/диалогов (ModalBottomSheet/AlertDialog —
  отдельные окна, `testTagsAsResourceId` не наследуется) больше не
  используются, текстовые матчеры работают.
- 87 без изменений: фильтр `inputText "refile"` + `tapOn ".*org-refile.*"`.

Замечаний по оставшимся красным нет; test-only дефектов в 86/88 не выявлено.
Ядро гейта (check.sh/connected 166/0/selftest 190/0/перф в бюджетах) и
90/92/check-90 — без изменений с прошлых прогонов. Код/флоу/фикстуры не
правились (tester — только прогон и документирование).

**Память:** free 52% до → 50% после (устойчиво >15%); эмулятор и демоны живы.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-22 | Создано (primary): полный гейт обоснован write-path (чувствительные данные) |
| 2026-11-22 | Гейт прогнан (tester flash, Круги: 1): check.sh SUCCESS, connected 166/1 skip/0 fail, Maestro 25/29 + check-90, selftest 190/0, перф в бюджете; красные 87/88/90/92 — root-cause в «Доказательства гейта», код/флоу не правились |
| 2026-11-22 | Точечный перезапуск после T-233 (R-RERUN, коммит 6674a64): 87 PASS (условный тумблер SKIPPED — AC-1 подтверждён), 90/92 PASS (scrollUntilVisible — AC-2), check-90 FAIL=0; 88 остался красным по другой причине — литерал «Заголовок один» не матчится полносовпадающим `Regex.matches` (узел содержит заголовок+тело), нужен `.*….*` (test-only, не правилось) |
| 2026-11-22 | Вторая итерация после T-233 круг 2 (коммит 6a797a1): 00/86/87 PASS, 88 FAIL уже на шаге 3 — палитра M-x `tapOn id: mx-item-org-export` без фильтра: `org-export` (~13-й, группа FILE) не компонится `LazyColumn` при открытом IME ⇒ «Element not found»; фикс T-233 круг 2 подтверждён (шаг «.*Заголовок один.*» прошёл), нужен `inputText`/scrollUntilVisible (test-only, не правилось) |
| 2026-11-22 | Третья итерация после T-233 круг 3 (коммит dc07807): 00/87 PASS; 86 FAIL — движок поднят (`engine ready … bridge 5`), но статус-карточка «Emacs-движок: доступен» ниже экрана (1 swipe мало, нужно `scrollUntilVisible`/2-й swipe); 88 FAIL — фикс фильтра палитры подтверждён (`org-export` виден), но `id: mx-item-org-export` в hierarchy отсутствует: ModalBottomSheet = отдельное окно, `testTagsAsResourceId` не наследуется ⇒ нужен текстовый матчер `.*org-export.*` (как 87:98); test-only, не правилось |
| 2026-11-22 | Четвёртая итерация после T-233 круг 4 (коммит 7f0e63d): **00/86/87/88 PASS=4 FAIL=0** — цепочка впервые зелёная; 86 `scrollUntilVisible` статуса снял флак прокрутки, 88 текст-матчеры в отдельных окнах (палитра/диалоги) прошли весь путь txt/html/SAF (42/42 COMPLETED); 90/92/check-90 не перезапускались (зелёные 20261122-210646); код/флоу не правились |
