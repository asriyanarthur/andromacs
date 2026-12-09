# T-233: Фикс Maestro-флоу M51-гейта — детерминированный движок (87/88) + scroll drawer (90/92)

> ред. 2026-12-09: настройка выключения Emacs убрана (ADR-0024, P-008).
> Упоминания ключей `emacs_engine_*`, ADR-0005 и «включите движок» ниже —
> исторические: то, что было сделано тогда (убрано в P-008).


- **ID:** T-233
- **Статус:** `done`
- **Milestone:** M51 (гейт T-097)
- **Связь со спецификацией:** S-016 (AC-9); сопровождение E2E
- **Движок:** не применимо (test-only фикс флоу).
- **Исполнитель:** executor (flash, test-only, R-MODEL)

## Цель

Полный гейт T-097 (HEAD 961a7c0): 25/29 PASS, 4 FAIL — все во флоу, не в коде
приложения. Починить флоу, чтобы гейт закрывался точечным перезапуском (R-RERUN).

## Файлы

- `.maestro/87_emacs_refile.yaml`, `.maestro/88_emacs_export.yaml`,
  `.maestro/90_editor_large_typing.yaml`, `.maestro/92_table_edit.yaml`;
- при необходимости `.maestro/run.sh` (только если причина в reseed/mtime —
  обоснуй; предпочтительнее фикс во флоу).
- ЗАПРЕЩЕНО: main-код приложения, фикстуры test-fixtures/org, другие флоу.

## AC

- AC-1 (87/88): состояние движка задаётся ДЕТЕРМИНИРОВАННО (не слепой toggle):
  после 86 (движок ON) флоу 87/88 проходят в полном порядке; изолированно
  (`--only 00,87` / `00,88`) тоже проходят.Cold unpack после повторного
  включения не ломает таймауты (если нужен restart — явный timeout/wait).
- AC-2 (90/92): файл находится в drawer через `scrollUntilVisible` (паттерн
  T-196) независимо от позиции в mtime-сортировке; 92 проходит изолированно
  (`--only 00,92`), 90 — в полном порядке и изолированно.
- AC-3: письменная трассировка каждого правленого флоу (R-TRACE) — в этот файл.
- AC-4: `bash -n run.sh` (если правился); YAML валиден; остальные флоу не тронуты.

## Проверки

- НЕ запускать Maestro/эмулятор (точечный перезапуск — tester, R-RERUN/R-E2E).
- Изучи артефакты падения: `.maestro/out/20261122-200202/` (логи упавших шагов;
  PNG — только упавших, по одному), отчёт tester'а в docs/tasks/T-097-m51-gate-close.md.

## Запреты

- Не коммитить; не менять код приложения/фикстуры; демоны/эмулятор не трогать.

## Что сделано (diff)

| Файл | Правка |
|---|---|
| `.maestro/87_emacs_refile.yaml` | шаг 1: условное включение движка (`runFlow` по `emacs-enabled` + `checked`), общий `swipe` + wait AVAILABLE 90 с, `assertVisible emacs-mode`; ожидание outline demo.org 30 → 60 с |
| `.maestro/88_emacs_export.yaml` | тот же условный шаг 1; ожидание «Заголовок один» на открытии demo.org 30 → 90 с (холодный движок); круг 2: 3 литерала `"Заголовок один"` → `".*Заголовок один.*"` (полносовпадающий `text` против многострочного `outline-body-2`); круг 3: перед ОБОИМИ тапами `mx-item-org-export` — фильтр палитры (`tapOn "Поле команды M-x"` + `inputText "export"` + wait `visible: {id: mx-item-org-export}`) |
| `.maestro/90_editor_large_typing.yaml` | `extendedWaitUntil visible large-edit.org` → `scrollUntilVisible` (T-196) |
| `.maestro/92_table_edit.yaml` | `extendedWaitUntil visible tables.org` → `scrollUntilVisible` (T-196) |
| `.maestro/86_emacs_capture.yaml` | круг 4: фиксированный `swipe` + `extendedWaitUntil` статуса → `scrollUntilVisible` по «Emacs-движок: доступен» (DOWN, 90 с) + `assertVisible` |
| `.maestro/88_emacs_export.yaml` | круг 4: все id-матчеры шита/диалогов (вне главного окна) → текстовые матчеры: `mx-item-org-export` ×3 → `.*org-export.*`, `export-format-txt` → `Текст \(TXT\)`, `export-text-close` → `Закрыть`, `export-format-html` → `HTML`, `export-done-ok` → `ОК` |

`run.sh` и фикстуры НЕ правились: mtime-сортировка лечится скроллом во флоу
(AC-2), а состояние движка — условным шагом внутри флоу (AC-1).

## Доказательства AC

**AC-1.** Механизм детерминизма — не «угадывание по тексту», а чтение
состояния самого тумблера: `id: emacs-enabled` (testTag → resource-id,
`MainActivity.testTagsAsResourceId`, T-094) + `checked: true`.

- В иерархии упавшего прогона
  (`…/87_emacs_refile.debug.log/…/screen-hierarchy/step-011-assertCondition-Emacs-движок_доступен.json`)
  узел тумблера: `resource-id='emacs-enabled'`, `class='android.view.View'`,
  `clickable='true'`, `checked='false'` — атрибут присутствует и отражает
  состояние (Compose `Switch` → `checkable/checked` в uiautomator-дампе).
- Поддержка селектора в условии проверена по установленному Maestro 2.10.0
  (`/opt/homebrew/opt/maestro/libexec/lib`): `YamlCondition.visible/notVisible`
  имеют тип `YamlElementSelectorUnion` (строка ИЛИ полный селектор),
  `YamlElementSelector` содержит поле `checked`, у `maestro.Filters` есть
  фильтр `checked(boolean)`.
- Наш файл разобран **собственным парсером Maestro** (offline, без устройства):
  `MaestroFlowParser.parseFlow` вернул `commands=47`, условие десериализовано как
  `notVisible=ElementSelector(idRegex=emacs-enabled, checked=true)`. То же для 88
  (`commands=35`).
- Порядок после 86: тумблер `checked=true` → ветка `runFlow` пропускается,
  движок остаётся AVAILABLE (в 86 он включён и сохранён), слепого toggle больше нет.
- Изоляция (`--only 00,87` / `00,88`): после `pm clear` тумблер `checked=false`
  → ветка выполняется (tap → swipe → save) ровно как в зелёном контрольном
  прогоне гейта; холодный старт покрыт явным `extendedWaitUntil`
  «Emacs-движок: доступен» 90 с, а первое открытие файла — 60/90 с.

**AC-2.** В иерархии упавшего 92
(`…/20261122-205433/92_table_edit.debug.log/…/step-006-assertCondition-tables.org.json`)
панель: 15 файлов, видимых строк 7 (`agenda.org … startup-overview.org`), сам
список — `scrollable='true'`, bounds `[0,557][945,1557]`; `tables.org` вне
кадра. Оба флоу теперь скроллят тот же список тем же паттерном, что 00/87/88
(`scrollUntilVisible` + `text: "<имя>\\.org"`, `direction: DOWN`) — результат
не зависит от позиции в mtime-сортировке. `large-edit.org` и `tables.org`
прокручиваются одинаково и в полном порядке, и в изоляции (`--only 00,90/92`):
seed в изоляции тоже полный (`seed_device full` до установки APK).

**AC-4.** YAML: все 4 файла проходят `MaestroFlowParser.parseFlow` (см. AC-1) и
`YAML.load_stream` (Ruby) без ошибок. `run.sh` не правился → `bash -n` не
требуется. `git status` — изменены только 4 файла флоу (+ этот task-файл);
другие флоу, main-код и фикстуры не тронуты.

**Прогоны:** Maestro/эмулятор НЕ запускались — запрет задачи (точечный
перезапуск делает tester, R-RERUN/R-E2E). Поэтому AC-1/AC-2 подтверждены
статически (парсер + артефакты иерархии), а не зелёным прогоном.

### Круг 2 — матчер 88 (замечание tester'а → фикс)

**Замечание tester'а (R-RERUN):** точечный перезапуск гейта подтвердил 87/90/92
зелёными, но 88 остался красным на шаге 3 (`Assertion is false: "Заголовок один"
is visible`, `.maestro/out/20261122-210646/88_emacs_export.log`). Причина — не
таймаут и не движок, а **селектор**.

**Root-cause (проверено javap, `maestro.Filters.textMatches`):** `text` в Maestro —
это ПОЛНОЕ совпадение `Regex.matches` (плюс фолбэк на сравнение с pattern и на
текст с заменой `\n`→пробел). Узел в иерархии упавшего шага
(`…/88_emacs_export.debug.log/…/step-017-assertCondition-Заголовок_один.json`):
`outline-body-2` с текстом `'* Заголовок один\n  Текст первой заметки.\n'` —
многострочный, с префиксом `* `. Литерал `"Заголовок один"` не совпадает ни с
ним, ни с вариантом «одна строка». В 87 тот же шаг написан `".*Заголовок один.*"`
и зелёный.

**Фикс (test-only):** в `.maestro/88_emacs_export.yaml` три ожидания
`visible: "Заголовок один"` (открытие demo.org, после `export-text-close`, после
`export-done-ok`) заменены на `visible: ".*Заголовок один.*"` + комментарий.
Остальные text-матчеры 88 проверены — все бьют по однострочным узлам-литералам
(`emacs_status_available`, `export_emacs_title`, `export_emacs_text_title`,
`mx_input_hint`, `SAVE`, `export_emacs_saved`), multiline там нет; единственный
многострочный (текст txt-экспорта) уже был под `.*`.

### Круг 3 — фильтр палитры M-x в 88 (замечание tester'а → фикс)

**Замечание tester'а (R-RERUN, `.maestro/out/20261122-212118/`):** матчер круга 2
подтверждён (`.*Заголовок один.*` в шаге 2 прошёл), но 88 красный уже на шаге 3:
`tapOn id: mx-item-org-export` → `Element not found: Id matching regex:
mx-item-org-export` (PNG `step-020-tapOnElement-mx-item-org-export.png`).
Root-cause — не таймаут и не матчер, а **ленивая композиция списка**: `org-export`
в палитре ~13-й (последний в группе FILE после 9 heading, `MxCommands.FILE`),
`LazyColumn` с `weight(1f)` при открытом IME компонит только ~7 первых строк ⇒
узла с этим testTag в иерархии нет. В 87 та же проблема решена вводом запроса
(`tapOn "Поле команды M-x"` → `inputText "refile"`, 87:93–98), в 88 ввода не было.

**Фикс (test-only):** в оба шага с палитрой (шаг 3 — txt, шаг 4 — html) добавлен
фильтр ПЕРЕД тапом: `tapOn: "Поле команды M-x"` → `inputText: "export"` →
`extendedWaitUntil: visible: {id: "mx-item-org-export"}` → `tapOn id`.
Фильтр нужен оба раза: лист выходит из композиции при закрытии (query в
`rememberSaveable` не сохраняется) → палитра открывается с пустым полем.

**Проверка фильтра (offline):** `MxCommands.filter` = `FuzzyMatch.rank` по id +
алиасам; для запроса `export` из 17 команд матчится РОВНО одна — `org-export`
(латинская `x` есть только в её id; алиасы `экспорт`/`html`/`сохранить как` —
кириллица/без `x`). Прогнано реальным `FuzzyMatch` из `core/parser`
(скомпилированные классы, `rank`): `matches=1 → org-export`. Значит после ввода
в списке одна строка — она компонится при любой высоте IME, скролл не нужен.

**Валидность YAML (offline, Maestro 2.10.0 парсер, без устройства):**
`MaestroFlowParser.parseFlow(path, content)` → `commands=41` (было 35 в кругах
1–2; +6 = 2 × три команды), обе пары десериализуются как
`tapOnElement {textRegex=Поле команды M-x}` + `inputText export` +
`assertCondition visible=ElementSelector(idRegex=mx-item-org-export)`; далее
`tapOnElement {idRegex=mx-item-org-export}`. `YAML.load_stream` (Ruby): 2
документа, во втором 40 команд — OK.

### Круг 4 — матчеры вне главного окна (88) + скролл статуса (86)

**Замечание tester'а (R-RERUN, прогон `.maestro/out/20261122-213045`):** 00/87
PASS, 86/88 FAIL.

1. **88** — `Assertion is false: id: mx-item-org-export is visible`. Фильтр
   палитры работает (`export` → одна строка `org-export` видна в иерархии), но
   `id:` не матчится НИКОГДА. Root-cause: `testTagsAsResourceId` задан только
   на `Box` внутри `setContent` MainActivity (`MainActivity.kt:97–105`) —
   т.е. на главном окне активности. `MxPaletteSheet` — `ModalBottomSheet`
   (`MxPaletteSheet.kt:72`), а диалоги экспорта — Compose `AlertDialog`
   (`EmacsExportDialogs.kt:41–168`): и то, и другое рендерится в СВОЁ окно
   (свой `ComposeView`/Dialog), флаг туда не наследуется ⇒ resource-id в этих
   окнах нет ни у одного узла (testTag остаётся только semantic-свойством).
2. **86** — флак скролла: после `emacs-save` экран у верха, карточка статуса
   (`emacs-status-detail`, «Emacs-движок: доступен») ниже фолда (~2400 px, в
   иерархии шага `…/86…/step-011-…json` её узла нет вовсе), одного `swipe`
   540,1800→540,900 не хватало.

**Аудит id-матчеров 88 (матчер → где живёт → окно → замена):**

| Матчер (было) | Код | Окно | Замена |
|---|---|---|---|
| `mx-item-org-export` — wait (шаг 3) | `MxPaletteSheet.kt:109` (`mx-item-${command.id}`), шит `:72` | отдельное (ModalBottomSheet) | `text: ".*org-export.*"` (паттерн 87; узел строки — `TextView` «org-export») |
| `mx-item-org-export` — tap (шаг 3) | там же | отдельное | `tapOn: ".*org-export.*"` |
| `export-format-txt` | `EmacsExportDialogs.kt:67`, диалог `:52` | отдельное (AlertDialog) | `tapOn: "Текст \\(TXT\\)"` (`strings.xml:380`) |
| `export-text-close` | `EmacsExportDialogs.kt:119`, диалог `:96` | отдельное (AlertDialog) | `tapOn: "Закрыть"` (`:385`) |
| `mx-item-org-export` — wait + tap (шаг 4) | как в шаге 3 | отдельное | `".*org-export.*"` (×2) |
| `export-format-html` | `EmacsExportDialogs.kt:61` | отдельное (AlertDialog) | `tapOn: "HTML"` (`:379`) |
| `export-done-ok` | `EmacsExportDialogs.kt:153`, диалог `:148` | отдельное (AlertDialog) | `tapOn: "ОК"` (`:389`) |
| `emacs-enabled`, `emacs-save`, `emacs-mode` | `SettingsScreen.kt:290/350/315` | ГЛАВНОЕ окно MainActivity | оставлены `id` (флаг наследуется; работают в прогонах 86/87) |
| `"SAVE"` (DocumentsUI) | системное окно SAF | системное | не менялось — уже текст |

Обоснование «отдельного окна» — иерархия упавшего шага 88
(`…/screen-hierarchy/step-022-assertCondition-mx-item-org-export.json`): в дампе
ровно 3 окна (status bar, Gboard, окно с палитрой `[0,0][1080,2400]`), в окне
палитры **0** `resource-id` и 4 текстовых узла (`export`, `M-x`, `org-export`,
«Экспорт файла в HTML/TXT (Emacs)») — id там не появится ни при каком таймауте,
а текст матчится. Окно активности в дамп при открытом шите/диалоге не попадает
(там же: фон demo.org отсутствует) ⇒ фоновые узлы не создают неоднозначности
для `Закрыть`/`ОК`/`HTML`.

**Семантика текстовых матчеров (проверено `javap` на установленном Maestro
2.10.0, `maestro.Filters.textMatches`, байткод `maestro-client.jar`):** узел
матчится, если `regex.matches(text)` ИЛИ `pattern == text` ИЛИ то же после
замены `\n`→пробел; regex собирается с `IGNORE_CASE|DOT_MATCHES_ALL|MULTILINE`
(`Orchestra.REGEX_OPTIONS`). Поэтому «сырые» строки со скобками
(`Экспорт (Emacs)`, `Закрыть`, `ОК`, `HTML`) матчатся по равенству pattern↔text,
а для «Текст (TXT)» дополнительно экранированы скобки (`Текст \(TXT\)` в YAML —
`"Текст \\(TXT\\)"`), чтобы матчер работал и как regex.

**Фикс 86 (test-only):** шаг 1 после `tapOn id: emacs-save` больше не делает
фиксированный `swipe`, а идёт `scrollUntilVisible` по тексту
«Emacs-движок: доступен» (`direction: DOWN`, `timeout: 90000`) + `assertVisible`
тем же текстом. Почему это детерминированно: `scrollUntilVisible` — цикл
«найти узел → если видимость <100 %, свайп в направлении → повторить» с общим
бюджетом `timeout`; ожидание AVAILABLE и прокрутка объединены в один бюджет
(прежние «свайп + wait 90 с» разъезжались: свайпа не хватало). Запас 90 с
сохранён (холодная распаковка движка при `--only 00,86`). Свайп ПЕРЕД
`emacs-save` (к самой кнопке) оставлен — он к статусу отношения не имеет.

**Валидность YAML (offline, Maestro 2.10.0, без устройства):**
`MaestroFlowParser.INSTANCE.parseFlow(path, content)`:
86 → `commands=40` (было 40: `swipe`+`extendedWaitUntil` → `scrollUntilVisible`+`assertVisible`, 2→2), узел
`scrollUntilVisibleCommand(selector=ElementSelector(textRegex=Emacs-движок: доступен), direction=DOWN, visibilityPercentage=100, timeout=90000)` + `assertCondition visible=textRegex=Emacs-движок: доступен`;
88 → `commands=41` (как в круге 3: все 8 замен 1→1), новые узлы `assertCondition visible=textRegex=.*org-export.*`,
`tapOnElement textRegex=.*org-export.*` (×3), `textRegex=Текст \(TXT\)`,
`textRegex=Закрыть`, `textRegex=HTML`, `textRegex=ОК`; в 88 не осталось ни одного
`id`, кроме `emacs-enabled`/`emacs-save`/`emacs-mode` (главное окно).
`git status` — изменены только 2 файла флоу (+ этот task-файл); `CHANGELOG.md`
не правился — правка test-only, для пользователя ничего не меняется (круги 1–3
тоже без записи).

## Трассировка (R-TRACE)
Состояние фикстур на входе каждого флоу — после per-flow reseed (T-215):
seed-папка = `.maestro/fixtures/*` + перф-файлы; `large-edit.org` reseed НЕ
возвращает (единственный мутатор — флоу 90, его читает `check-90.sh`); настройки
приложения и выбранная SAF-папка живут весь сьют (reseed их не сбрасывает).

### 86_emacs_capture.yaml — изменённый шаг (круг 4)

| # | Шаг | Состояние после шага |
|---|---|---|
| 1 | `☰` → «Настройки» → wait «Emacs-движок» → tap `emacs-enabled` → `swipe` (к кнопке «Сохранить») → tap `emacs-save` → `scrollUntilVisible` «Emacs-движок: доступен» (DOWN, 90 с) → `assertVisible` тот же текст | движок ON и AVAILABLE; карточка статуса прокручена в кадр детерминированно (было: один фиксированный `swipe` + wait — статус ниже фолда, флак 86 в гейте T-097). Свайп перед `emacs-save` не тронут (нужен кнопке, не статусу) |

### 87_emacs_refile.yaml

| # | Шаг | Состояние после шага |
|---|---|---|
| 1 | `launchApp clearState:false` → wait `Agenda: .*` | повестка; фикстуры reseed-нуты (demo.org и second.org исходные); движок — как оставил предыдущий флоу (после 86: ON/AVAILABLE; в изоляции: OFF) |
| 2 | `☰` → «Настройки» → wait «Emacs-движок» | SettingsScreen, секция Emacs в кадре |
| 3 | `runFlow when notVisible {id: emacs-enabled, checked:true}` | полный прогон: тумблер `checked=true` → ветка пропущена, движок не тронут. Изоляция: `checked=false` → tap тумблера (ON: появляются текст режима и поле команды) → `swipe` → tap `emacs-save` (кнопка активна: черновик отличается) → движок стартует, холодная распаковка |
| 4 | `swipe` 540,1800→540,900 | прокрутка к карточке статуса (в ON-состоянии она ниже кнопок) |
| 5 | wait «Emacs-движок: доступен» (90 с) | движок AVAILABLE (ветка-пропуск — мгновенно, ветка-включение — после распаковки) |
| 6 | `assertVisible {id: emacs-mode}` | текст режима есть ⇒ `state.enabled=true` (страховка от «выключили по ошибке») |
| 7 | `back` → wait «Agenda: .*» | повестка |
| 8 | `☰` → `scrollUntilVisible demo\\.org` → tap | outline demo.org, wait `.*Заголовок один.*` 60 с (в изоляции движок только что поднялся) |
| 9 | `M-x` → «Поле команды M-x» + `refile` → «org-refile» | палитра → лента «org-refile… тапните строку» |
| 10 | tap «Заголовок один» (index 0) | экран «Перенести заголовок», источник demo.org/строка 2 |
| 11 | `refile-mode-emacs` → `refile-file-second.org` → `refile-target-2` → `refile-plan` | «Перенести (Emacs)» → цели second.org → «Предпросмотр двух файлов (источник: Emacs)»; asserts «Из demo.org уйдёт…»/«В second.org придёт…» |
| 12 | `refile-emacs-cancel` | возврат к выбору цели, предпросмотра нет (файлы не менялись) |
| 13 | `refile-plan` → `refile-emacs-write` | двухфайловый commit: в demo.org нет «Заголовок один», виден «TODO Задача два»; зеркало/SAF записаны |
| 14 | `☰` → `scrollUntilVisible second\\.org` → tap | outline second.org, «Заголовок один» виден (запись дошла) |

### 88_emacs_export.yaml

| # | Шаг | Состояние после шага |
|---|---|---|
| 1 | `launchApp clearState:false` → wait `Agenda: .*` | повестка; demo.org reseed-нут (исходный) |
| 2 | шаг 1 идентичен 87 (условный `runFlow` + `swipe` + wait AVAILABLE 90 с + `assertVisible emacs-mode`) | движок ON/AVAILABLE; в полном прогоне — без перезапуска (после 87 он уже ON), в изоляции — холодный старт, покрыт wait'ом |
| 3 | `back` → «Agenda: .*» → `☰` → `scrollUntilVisible demo\\.org` → tap | outline demo.org; wait `.*Заголовок один.*` 90 с (полносовпадающий `text` + многострочный `outline-body-2` ⇒ нужен regex, круг 2) — холодный первый разбор после включения движка (прежние 30 с не хватало, T-097 №2) |
| 4 | `M-x` → `Поле команды M-x` + `export` → wait `.*org-export.*` → tap `.*org-export.*` → «Экспорт (Emacs)» → tap `Текст \(TXT\)` | палитра отфильтрована запросом (круг 3: без фильтра `org-export` ~13-й и не компонится `LazyColumn` при IME — «Element not found»); после `export`: одна строка `org-export` (fuzzy-матч единственный). Круг 4: палитра и диалог формата — ОТДЕЛЬНЫЕ окна ⇒ матчеры текстовые (`mx-item-*`/`export-format-*` как resource-id не существуют) → «Экспорт: текст (Emacs)», текст содержит demo.org |
| 5 | tap `Закрыть` → wait `.*Заголовок один.*` | кнопка диалога текста матчится текстом (круг 4, id `export-text-close` вне главного окна); temp удалён, исходный .org не менялся, снова outline (regex — матчер круга 2) |
| 6 | `M-x` → `Поле команды M-x` + `export` → wait `.*org-export.*` → tap `.*org-export.*` → «Экспорт (Emacs)» → tap `HTML` → wait «SAVE» → tap | палитра открыта заново ⇒ поле пустое, фильтр введён ВТОРОЙ раз (круг 3); круг 4: матчеры текстовые (шит + AlertDialog формата), далее системный SAF (create, demo.html) → «Файл сохранён.» |
| 7 | tap `ОК` → wait `.*Заголовок один.*` | круг 4: кнопка диалога Done — текст `ОК` (id `export-done-ok` вне главного окна); outline demo.org, файл не изменён (экспорт read-only); regex — матчер круга 2 |

### 90_editor_large_typing.yaml

| # | Шаг | Состояние после шага |
|---|---|---|
| 1 | `launchApp` → wait `Agenda: .*` | повестка; `large-edit.org` на устройстве — копия `large-400k.org` (полный seed; reseed его не трогает) |
| 2 | `☰` → `scrollUntilVisible large-edit\\.org` (30 с) | панель прокручена до строки файла независимо от mtime-позиции (было: ждали `visible`, файл ниже фолда — красный 90 T-097) |
| 3 | tap «large-edit.org» → wait «Редактировать» (120 с) | outline файла на 10 831 строку |
| 4 | «Редактировать» → wait `.*Synthetic Large Org File.*` (120 с) | оконный редактор, окно документа скомпоновано |
| 5 | tap `50%,15%` → `inputText T161-MARKER-LARGE-E2E` | фокус в поле, в окно набран маркер (в фикстуре его нет) |
| 6 | «Сохранить» → wait `.*Сохранено.*` (120 с) | запись через save-pipeline; `large-edit.org` отличается от исходника только маркером (это проверит `check-90.sh`) |
| 7 | `hideKeyboard` → `back` → wait «Редактировать» | буфер чист (discard-диалог невозможен), снова outline |

### 92_table_edit.yaml

| # | Шаг | Состояние после шага |
|---|---|---|
| 1 | `launchApp` → `Agenda: .*` | повестка; `tables.org` reseed-нут (неровная таблица 3×3) |
| 2 | `☰` → `scrollUntilVisible tables\\.org` (20 с) | панель прокручена до строки файла (было: `visible` без скролла — падало даже в изоляции) |
| 3 | tap «tables.org» → «Редактировать» → wait `(?s).*\| a \| bb \| c \|.*` | поле редактора = весь буфер, таблица на месте |
| 4 | tap `70%,18%` → 9× «Tab» | таблица выровнена (ширины 4/2/2), курсор в последней ячейке; табуляций в тексте нет |
| 5 | asserts `\| a +\| bb \|.*`, `\| dddd \|.*`, `assertNotVisible '\|\t'` | выравнивание подтверждено, строк таблицы столько же |
| 6 | «Alt» → «←» | последние две колонки обменяны во всех строках, таблица перевыровнена |
| 7 | asserts `\| a +\| c +\| bb \|.*`, `\| g +\| i +\| hh \|.*` | обмен подтверждён |

## История

| Дата | Что |
|---|---|
| 2026-11-22 | Создано (primary) по отчёту гейта T-097: 87/88 — order dependency тумблера; 90/92 — файл ниже fold, нет scrollUntilVisible (92 подтверждён изолированно) |
| 2026-11-22 | Реализовано (executor flash, Круги: 1): 87/88 — условный `runFlow` по `emacs-enabled.checked` + wait AVAILABLE 90 с + `assertVisible emacs-mode`, таймауты первого открытия файла 60/90 с; 90/92 — `scrollUntilVisible` до строки файла (T-196). `run.sh`/main-код/фикстуры не тронуты. Maestro не запускался (запрет задачи) — подтверждение: `MaestroFlowParser` 4/4 OK, артефакты иерархии гейта. Статус `done` |
| 2026-11-22 | Подтверждено фактическим прогоном (tester, R-RERUN, коммит 6674a64): AC-1 — 87 PASS в полном порядке 00,86,87,88 (`runFlow … checked` → SKIPPED, тумблер не тронут); AC-2 — 90/92 PASS через `scrollUntilVisible`; check-90 FAIL=0. 88 остаётся красным по другой причине (литерал vs полносовпадающий `Regex.matches`), см. T-097 |
| 2026-11-22 | Круги: 2; executor flash. Test-only фикс 88 по замечанию tester'а: `text` в Maestro — полное совпадение `Regex.matches` (+ фолбэк `\n`→пробел), узел `outline-body-2` многострочный ⇒ 3 литерала `"Заголовок один"` → `".*Заголовок один.*"` (строки 85/111/141); прочие text-матчеры 88 — однострочные литералы, не тронуты. Валидация offline: `MaestroFlowParser.parseFlow` OK, `commands=35` (как в круге 1), все 4 ожидания `.*Заголовок один.*`; `YAML.load_stream` OK. Maestro/эмулятор не запускались (перезапуск — tester), демоны не тронуты, не коммичено |
| 2026-11-22 | Круги: 3; executor flash. Test-only фикс 88 по замечанию tester'а (прогон `.maestro/out/20261122-212118`): матчер круга 2 подтверждён, но шаг 3 падал `Element not found: mx-item-org-export` — `org-export` ~13-й пункт (группа FILE после 9 heading) и не компонится `LazyColumn` при открытом IME (~7 строк). В оба шага палитры (3 — txt, 4 — html) добавлен фильтр `tapOn "Поле команды M-x"` + `inputText "export"` + `extendedWaitUntil visible: {id: mx-item-org-export}` (2 тапа `mx-item-org-export` закрыты, других `mx-item-*` в 88 нет). Проверено реальным `FuzzyMatch.rank`: по `export` матчится ровно `org-export` ⇒ одна строка, скролл не нужен. YAML offline: `MaestroFlowParser` `commands=41` (+6), `YAML.load_stream` OK. Maestro/эмулятор не запускались (перезапуск — tester), демоны не тронуты, не коммичено |
| 2026-11-22 | Круги: 4; executor flash (test-only). По отчёту tester'а (`.maestro/out/20261122-213045`, 00/87 PASS, 86/88 FAIL): (1) 88 — палитра `MxPaletteSheet` (ModalBottomSheet) и диалоги экспорта (Compose AlertDialog) живут в ОТДЕЛЬНЫХ окнах, куда `testTagsAsResourceId` из MainActivity не наследуется ⇒ 7 id-матчеров шита/диалогов заменены текстовыми по `strings.xml` (`mx-item-org-export` ×3 → `.*org-export.*`, `export-format-txt` → `Текст \(TXT\)`, `export-text-close` → `Закрыть`, `export-format-html` → `HTML`, `export-done-ok` → `ОК`); id главного окна (`emacs-enabled`/`emacs-save`/`emacs-mode`) оставлены. (2) 86 — фиксированный `swipe`+`extendedWaitUntil` статуса → `scrollUntilVisible` «Emacs-движок: доступен» (DOWN, 90 с) + `assertVisible`. YAML offline: `MaestroFlowParser` 86 `commands=40`, 88 `commands=41`, все новые textRegex подтверждены; `javap` `maestro.Filters.textMatches` (regex.matches → pattern==text → `\n`→пробел). Maestro/эмулятор не запускались (перезапуск — tester), демоны не тронуты, не коммичено |
| 2026-11-22 | Подтверждено прогоном (tester, R-RERUN, коммит 7f0e63d, круг 4): `--only 00,86,87,88` → **PASS=4 FAIL=0**, цепочка впервые зелёная. 86 — `scrollUntilVisible` статуса «Emacs-движок: доступен» (флак прокрутки снят); 88 — текст-матчеры в отдельных окнах (ModalBottomSheet/AlertDialog) прошли весь путь txt/html/SAF, 42/42 команд COMPLETED. Артефакты `.maestro/out/20261122-214707`; см. T-097 |
