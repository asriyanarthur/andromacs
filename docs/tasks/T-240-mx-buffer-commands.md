# T-240: M-x +4 команды (occur/list-buffers/switch-to-buffer/kill-buffer) + флоу 99/100 (M54)

- **ID:** T-240
- **Статус:** `done`
- **Milestone:** M54
- **Связь со спецификацией:** [S-041](../specs/S-041-occur-and-buffer-list.md)
  FR-M1…M3, AC-8, TC-7, TC-10…TC-12
- **Обоснование выбора движка:** `Rust/нативно` — команды маппятся на
  нативные действия (реестр буферов, occur-скан); Emacs не участвует
  (ADR-0017 §4, R-ENGINE).

## Контекст

T-238 (реестр/панель/kill) и T-239 (occur-запуск) готовы. Разведка (2026-11-23):

- `MxCommands.kt`: ids :20-44, HEADING :47 (9), FILE :107 (9), ALL=18 :167,
  EDITOR_FILE :175 (3), forEditor()=8 :229, forAgenda=1 :216,
  QUICK_OUTLINE=1 :244, filter :200 (FuzzyMatch id+алиасы), byId :206
  (ищет только ALL — новые команды в ALL, резолвятся).
- Диспетчеры: OutlineScreen.kt `runMxCommand` :654 (FILE :611-620, HEADING
  :625-642), EditorScreen.kt :744 (:750-777), agenda — палитра
  `forAgenda` (AgendaScreen.kt:389 ui.mx.open).
- `MxPaletteSheet.kt:61` — общий sheet (теги `mx-*`, полная высота);
  `MxFab` — FAB экранов.
- Maestro: старший номер 98 (`98_id_create.yaml`); свободны 99/100;
  seed-фикстуры — `.maestro/fixtures/` (demo.org и т.п.), run.sh делает
  per-flow reseed (T-215); `--only` ОБЯЗАТЕЛЬНО с 00 (R-RERUN).

## Описание работы

1. **Реестр (FR-M1).** +4 записи `Kind.FILE`: `occur`, `list-buffers`,
   `switch-to-buffer`, `kill-buffer` (в FILE → ALL=22). Составы:
   `forEditor()`=12 (+все 4), `forAgenda`=3 (+list-buffers,
   switch-to-buffer; occur/kill-buffer скрыты — нет текущего буфера).
   `QUICK_OUTLINE` без изменений. Алиасы/описания — S-041 FR-M1/§7
   (`mx_desc_occur` «Найти строки по regex (Occur)»,
   `mx_desc_list_buffers` «Список буферов (панель)»,
   `mx_desc_switch_to_buffer` «Переключить буфер»,
   `mx_desc_kill_buffer` «Закрыть текущий буфер»). JVM-тест фиксирует
   составы 22/12/3 и fuzzy по новым алиасам («оккур», «буф», «закрыть буфер»).
2. **Диспетчеры (FR-M2).** Outline/Editor: `occur` → regex-диалог T-239;
   `list-buffers` → открыть панель (колбэк onOpenDrawer; на широком экране —
   no-op/фокус секции); `switch-to-buffer` → sheet списка буферов;
   `kill-buffer` → kill текущего буфера (диалог T-238 если dirty).
   Agenda: `list-buffers`/`switch-to-buffer` (колбэки роута; null — команда
   скрыта, паттерн FR-T5 S-038). Sheet `switch-to-buffer`: стиль
   MxPaletteSheet (полная высота, fuzzy-поле по именам буферов, маркеры
   `*`/`.`, `*Occur*`; empty «Нет открытых буферов»; теги
   `mx-buffer-item:<path>`, `mx-buffer-empty`). Тап → переключение (FR-B3
   T-238) + закрыть sheet.
3. **Журнал.** `ui.mx.command` (target=file/buffer) — существующий формат;
   запросы sheet/диалога НЕ логировать.
4. **Маestro-флоу (AC-8, TC-10/11).** НОВЫЕ `.maestro/99_occur.yaml` и
   `.maestro/100_buffers.yaml` на СУЩЕСТВУЮЩИХ seed-фикстурах:
   - 99: открыть demo.org → M-x → «occur» → regex из тела (например
     `Задача`) → *Occur* список виден (номер+текст) → тап по совпадению →
     заголовок виден в outline → «Назад» → список *Occur* → ✕.
   - 100: открыть demo.org → ☰ → открыть второй файл (todo.org или иной
     seed) → ☰ → секция «Буферы» (2 строки, текущий выделен) → тап по
     первому → переключение → редактор второго файла → правка (dirty `*`)
     → ☰ → ✕ dirty-буфера → диалог → «Не сохранять» → буфер исчез,
     переключение на оставшийся; файл на диске цел (проверка содержимого).
   Одноразовый точечный прогон АВТОРОМ `--only 00,99,100` ОБЯЗАТЕЛЕН +
   письменная трассировка в этот файл (R-TRACE, docs/15 § «Режимы» п.4).
5. **Регресс затронутых флоу (TC-12).** testTags палитр/панели не менять;
   флоу 39a/39b/39c/97/20/37/38 — проверить точечно `--only
   00,20,37,38,39a,97` (составы палитр изменились: 39a ассертит список
   команд — обновить ожидания под 22, трассировка обязательна).
6. **Docs.** Amend-баннер S-038 (реестр +4, составы 22/12/3, «ред. M54/
   S-041»); этот файл — числа/трассировки; STATE/BACKLOG/CHANGELOG — primary.

## Acceptance criteria

- AC-8 — по [S-041 §13](../specs/S-041-occur-and-buffer-list.md).
- AC-D1: флоу 99/100 PASS (`--only 00,99,100`, трассировка); затронутые
  существующие флоу PASS точечно (трассировка правок).
- AC-D2: составы ALL/forEditor/forAgenda = 22/12/3 зафиксированы JVM-тестом;
  QUICK_OUTLINE=1 не изменился.

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: STATE.md, BACKLOG.md, этот файл, CHANGELOG.md (≤3 строк).
- «Круги: N; модель каждого круга» — в истории.
- Коммиты — Conventional Commits (исполняет primary после ревью).

## Необходимые тесты

- JVM: MxCommandsTest — составы 22/12/3, алиасы/fuzzy, byId новых id,
  QUICK_OUTLINE без изменений.
- Instrumented (R-INSTR точечно): OutlineScreenTest/EditorScreenTest/
  AgendaScreenTest — новые пункты палитр, switch-to-buffer sheet (маркеры,
  empty), list-buffers открывает панель, kill-buffer вызывает диалог.
- Maestro: 99/100 (автор, одноразово) + точечный регресс затронутых.
- Visual sanity light+dark: sheet switch-to-buffer, палитры с новыми
  командами.

## Команды проверки (быстрый режим)

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=<затронутые FQCN>
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  .maestro/run.sh --device emulator-5554 --only 00,99,100 --keep-emulator
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  .maestro/run.sh --device emulator-5554 --only 00,20,37,38,39a,97 --keep-emulator
```

Полный сьют НЕ гонять. Тёплый контур.

## Риски

- 39a ассертит состав палитры (16/18 команд исторически) → обновление
  ожиданий обязательно, иначе ложный регресс; трассировка (R-TRACE).
- switch-to-buffer sheet vs MxPaletteSheet: не ломать общий sheet (теги
  `mx-*` используются флоу) — новый sheet отдельный composable.
- Флоу 100 mutates seed (правка+discard) — per-flow reseed run.sh изолирует;
  проверить, что discard не оставляет изменений в seed (R-TRACE).

## Запреты

- НЕ менять MxPaletteSheet/MxFab/жесты, BackRouting-приоритеты, реестр
  буферов/occur-логику (T-238/T-239 готовы — только потребление).
- НЕ удалять/переименовывать существующие testTags.
- Не коммитить; не останавливать демоны/эмулятор.
- В отчёте: `memory_pressure -Q` (free %).

## Зависимости

- От: T-238, T-239. На: T-241 (гейт).

## Оценка сложности

M (реестр + sheet + диспетчеры + 2 флоу — executor-pro, R-MODEL: навигация)

## Затронутые файлы

- `app/.../feature/mx/MxCommands.kt` (+тест), `MxBufferSheet.kt` (новый)
- `app/.../feature/outline/OutlineScreen.kt`, `feature/editor/EditorScreen.kt`,
  `feature/agenda/AgendaScreen.kt` (диспетчеры/колбэки)
- `app/.../ui/AppRoot.kt` (колбэки роутов)
- `app/.../res/values/strings.xml`
- `.maestro/99_occur.yaml`, `.maestro/100_buffers.yaml` (новые),
  `.maestro/39a_mx_palette.yaml` (ожидания состава)
- docs: S-038 amend-баннер, этот файл; STATE/BACKLOG/CHANGELOG — primary

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-23 | Создано (primary): S-041 accepted, контракт по разведке кода |
| 2026-11-23 | Реализовано: реестр +4 (22/12/3), MxBufferSheet, диспетчеры outline/editor/agenda, AppRoot wiring, строки, журнал; флоу 99/100 + правки 39a/37/97; JVM 794→798/0, instrumented 170/0 (батч 165 + перепрогон 18), Maestro 00/99/100 3/0 и регресс 00/20/37/38/39a/97 6/0, visual sanity 5 скриншотов; задача `done`. Круги: 1; executor-pro qwen4-max-preview |

## Результат

Реализовано полностью по контракту (S-041 FR-M1…M3, AC-8; AC-D1/D2 задачи).
Отклонения — только вынужденные расширения, перечислены ниже.

### Что сделано по пунктам

1. **Реестр (FR-M1).** `MxCommands.kt`: +4 `Kind.FILE` — `occur`,
   `list-buffers`, `switch-to-buffer`, `kill-buffer` (в FILE по id:
   isearch-forward, kill-buffer, list-buffers, occur, org-…, outline-hide-
   suball, switch-to-buffer, widen). `ALL` 18→**22** (HEADING 9 + FILE 13),
   `forEditor()` 8→**12** (строчная группа 4 + файловая по id: kill-buffer,
   list-buffers, occur, save-buffer, switch-to-buffer, undo, undo-redo,
   widen — одна сортировка на группу), `forAgenda` 1→**3** (+list-buffers,
   switch-to-buffer; новые параметры `listBuffersAvailable`/
   `switchBufferAvailable` с дефолтом false — существующие вызовы не
   меняются; occur/kill-buffer на agenda скрыты, OQ-S041-7).
   `QUICK_OUTLINE` = 1 без изменений. Алиасы/описания — S-041 FR-M1/§7
   (`mx_desc_occur`/`mx_desc_list_buffers`/`mx_desc_switch_to_buffer`/
   `mx_desc_kill_buffer`). JVM-тест фиксирует 22/12/3, алиасы, fuzzy
   («оккур», «буф»→switch-to-buffer, «буферы»→list-buffers, «закрыть
   буфер»), byId новых id, QUICK_OUTLINE=1.
2. **Диспетчеры (FR-M2).** Outline/Editor: `occur` → `onOccur`
   (OccurController T-239, диалог уже рендерят роуты); `list-buffers` →
   `onOpenDrawer` (null на широком экране — no-op, команда видна);
   `switch-to-buffer` → новый колбэк `onSwitchToBuffer` → hoisted sheet;
   `kill-buffer` → новый колбэк `onKillBuffer` → AppRoot `onBufferKill`
   (диалог T-238 если dirty). Видимость: команды буферов видны всегда
   (FR-M3), `occur` — при живом контроллере (FR-T5, KDoc T-239). Agenda:
   `list-buffers` через `onOpenDrawer`, `switch-to-buffer` через
   `onSwitchToBuffer`; null-колбэк — команда скрыта (паттерн FR-T5 S-038).
   **MxBufferSheet** (`feature/mx/MxBufferSheet.kt`, новый composable):
   стиль MxPaletteSheet (полная высота, skipPartiallyExpanded, fuzzy-поле
   по имени+пути через FuzzyMatch, weight(1f)-список), маркеры `*`/`.`,
   моно-строка `*Occur*`, secondary-путь вложенных файлов, empty «Нет
   открытых буферов»; теги `mx-buffer-sheet`/`mx-buffer-input`/
   `mx-buffer-item:<path>`/`mx-buffer-empty`. Общий MxPaletteSheet НЕ
   менялся. Sheet hoisted в AppRoot (`bufferSheetOpen`, rememberSaveable —
   паттерн quickPanelOpen): один на все экраны; тап → закрыть sheet +
   `BufferNavigation.switchTo` (FR-B3 replace/push), текущий — просто
   закрыть; `.`-маркер текущего (включая `*Occur*` на вершине).
3. **Журнал.** `ui.mx.command`: outline — occur target=file, команды
   буферов target=buffer (новая константа MX_TARGET_BUFFER); editor —
   target=buffer (существующий формат); agenda — capture file, буферные
   buffer. Запросы sheet/диалога НЕ логируются. Подтверждено logcat:
   `ui.mx.command id=occur target=file`, `ui.buffer.kill dirty=true
   path=second.org`, `ui.buffer.switch from=editor path=demo.org`.
4. **Maestro (AC-8, TC-10/11).** Новые `.maestro/99_occur.yaml` и
   `.maestro/100_buffers.yaml` на существующих фикстурах (demo.org,
   second.org). Одноразовый точечный прогон автором: `--only 00,99,100`
   **PASS 3/0** (артефакты `.maestro/out/20261123-124024`); трассировки
   ниже. Регресс `--only 00,20,37,38,39a,97` **PASS 6/0** (артефакты
   `.maestro/out/20261123-130725`).
5. **Регресс затронутых флоу (TC-12).** 39a: добавлен шаг 5 — проверка
   состава 22 (фильтр «буфер» → 3 буферные команды, «occur» → occur;
   трассировка ниже). 37: правка под секцию буферов T-238 (трассировка
   ниже). 97: только комментарии (7→12 команд), поведение не менялось.
   testTags палитр/панели не менялись.
6. **Docs.** Amend-баннер S-038 (реестр +4, составы 22/12/3, «ред. M54/
   S-041», указатель на S-041 FR-M1…M3; тело не переписано). CHANGELOG
   (≤3 строк). STATE/BACKLOG — primary.

### Тесты: было/стало

- JVM `:app`: **794 → 798, 0 failures** (+4: forAgenda-3-состава,
  buffer-commands-FILE/алиасы/ресурсы, fuzzy буферных алиасов,
  QUICK_OUTLINE без изменений; обновлены: 22/9/13, subset 20, forEditor-12).
- Instrumented (R-INSTR, только затронутые классы, эмулятор andromacs_test):
  **170/170, 0 failures** — батч 165 (BufferDrawerFlowTest 13,
  EditorScreenTest 31, MxBufferSheetTest 6, OutlineScreenTest 60,
  AgendaScreenTest 55): 164/1 → фикс маркер-ассерта → перепрогон
  BufferDrawerFlowTest 13/0 + MxVisualTest 5/0 (18/0). Новых тестов +30:
  OutlineScreenTest +7 (состав/видимость/4 диспетчера/no-op),
  EditorScreenTest +5 (occur-скрыт/4 диспетчера), AgendaScreenTest +4
  (3 команды/скрытие/2 диспетчера), BufferDrawerFlowTest +3 (list-buffers
  открывает панель, sheet переключает, kill-buffer dirty → диалог →
  discard → MRU), MxBufferSheetTest 6 (маркеры/`*Occur*`/empty/fuzzy/тап/
  nested), MxVisualTest 5 (visual-захваты).

### Команды и результаты

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest                        # 798/0, BUILD SUCCESSFUL
JAVA_HOME=… ANDROID_HOME=… ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.buffer.BufferDrawerFlowTest,com.example.andromacs.feature.editor.EditorScreenTest,com.example.andromacs.feature.mx.MxBufferSheetTest,com.example.andromacs.feature.outline.OutlineScreenTest,com.example.andromacs.feature.agenda.AgendaScreenTest
                                                          # 165: 164/1 (фикс) →
JAVA_HOME=… ANDROID_HOME=… ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.buffer.BufferDrawerFlowTest,com.example.andromacs.feature.mx.MxVisualTest
                                                          # 18/0, BUILD SUCCESSFUL
.maestro/run.sh --device emulator-5554 --only 00,99,100 --keep-emulator
                                                          # PASS 3/0 (124024)
.maestro/run.sh --device emulator-5554 --only 00,20,37,38,39a,97 --keep-emulator
                                                          # PASS 6/0 (130725)
```

Полный сьют/check.sh не гонялись (контракт). Эмулятор переиспользован
(тёплый контур), НЕ погашен; демоны не останавливались.
`memory_pressure -Q`: free 54% до работы → 57% после.

### Трассировка флоу 99 (R-TRACE, прогон 124024)

1. `launchApp` → повестка (новый task, реестр пуст; 00 выбрал папку).
2. ☰ → drawer (буферов нет — секция скрыта); scroll до demo.org → тап →
   outline demo.org загружен, дерево развёрнуто; MRU=[demo.org].
3. FAB «M-x» → палитра (отдельное окно); фокус в поле; `inputText occur`
   → единственный пункт occur (фильтр ДО тапа, flaky п.18).
4. Тап по ОПИСАНИЮ «.\*Найти строки по regex.\*» (матчер «.\*occur.\*»
   попал бы в поле с запросом — прецедент 97) → sheet закрыт, открыт
   regex-диалог; журнал `ui.mx.command id=occur target=file`.
5. WAIT/тап по label «occur \\(regex\\)» — placeholder поля НЕ попадает в
   a11y-дерево (проверено иерархией первого прогона 122751); фокус в поле;
   `inputText Задача`.
6. «Найти» → скан полного rawText (свёртка не ограничивает): 1 совпадение,
   строка 5; `perf.occur.scan=151ms`, `ui.occur.run matches=1
   truncated=false`; снапшот в слоте `*Occur*`, MRU=[\*Occur\*,demo.org];
   push Screen.Occur; `ui.occur.open screen=outline`.
7. Экран \*Occur\*: «1 совпадений в demo.org», номер **6** + текст
   «\* TODO Задача два» с подсветкой — ассерты прошли.
8. Тап по совпадению → прыжок: push Outline(demo.org, initialStartLine=5,
   initialFocus=true) — сужение, баннер «Фокус: Задача два» виден;
   `ui.occur.jump line=5`.
9. «Назад» КНОПКОЙ шапки outline (всегда pop; системная «Назад» сначала
   сняла бы сужение — матрица S-026, прецедент T-239: два pressBack) →
   \*Occur\* с тем же снапшотом; повторный `ui.occur.open`.
10. ✕ («Закрыть буфер») → pop к outline-прыжку; снапшот жив (закрытие
    экрана ≠ kill буфера).

### Трассировка флоу 100 (R-TRACE, прогон 124024)

1. `launchApp` → повестка; ☰ → drawer (буферов нет); scroll demo.org →
   тап → outline; MRU=[demo.org].
2. ☰ → drawer, секция «Буферы» (1 строка demo.org, текущий); ФИЛЬТР
   «second» → строка second.org → тап → openFileFromDrawer (новая ветка
   стека); MRU=[second.org, demo.org].
3. ☰ → «Буферы»: 2 строки (теги `drawer-buffer:second.org`/
   `drawer-buffer:demo.org` видны); тап по ПЕРВОМУ (текущему second.org)
   → панель просто закрылась (FR-B3), стек не изменился.
4. «Редактировать» → редактор second.org (`ui.buffer.switch
   view=editor`); тап в поле → курсор в конец + IME; `inputText ПРАВКА`
   → dirty (● в шапке виден; `*` в реестре).
5. ☰ → drawer поверх редактора (FR-B7); маркер «\*.» виден; ✕
   `drawer-buffer-kill:second.org` (тег РАБОТАЕТ — панель не отдельное
   окно) → диалог «Буфер изменён» (отдельное окно, текстовые матчеры):
   «second.org содержит несохранённые правки».
6. «Не сохранять» → releaseBuffer + kill (`ui.buffer.kill dirty=true
   path=second.org`); kill текущего → afterKill → replace вершины на
   Outline(demo.org) (`ui.buffer.switch from=editor path=demo.org`);
   save-pipeline НЕ вызывался. Панель открыта (ibuffer T-238): маркер
   « .» у demo.org (синхро-точка ожидания), строка second.org исчезла
   (ассерты по тегам).
7. `back` → CloseDrawer (FR-N2); outline demo.org «Заголовок один» виден,
   «Буферы» скрыты.
8. **Файл цел:** `adb shell cat second.org` побайтово равен фикстуре,
   «ПРАВКА» — 0 вхождений (проверено после прогонов 123232 и 124024);
   demo.org не изменён.

### Трассировка правок 39a/37/97 (R-TRACE)

- **39a** (прогон 130725 PASS): шаги 1–4 без изменений (фильтры
  «развернуть»/«cycle»/«hide»/«isearch» изолируют прежние команды — новые
  алиасы не пересекаются). Добавлен шаг 5 (состав 22): палитра → «буфер»
  → видны list-buffers/switch-to-buffer/kill-buffer, org-todo отсутствует;
  `eraseText: 10` → «occur» → пункт occur; закрытие ДВУМЯ `back` (первый
  гасит IME фокусного поля, второй — sheet; один back оставлял sheet
  открытым — проверено иерархией 124426); outline цел, folding «всё
  свёрнуто» не изменился, команды не выполнялись.
- **37** (прогон 130725 PASS): при живом буфере demo.org секция «Буферы»
  (T-238) сдвигает список файлов — second.org не виден без скролла
  ( падение 124426 на `extendedWaitUntil second.org`). Правка: second.org
  берётся ФИЛЬТром панели (паттерн 100, детерминированно). Поле фильтра
  помнит запрос и фокус — при повторном открытии IME закрывает навигацию
  (падение 125554 на «Обновить список», иерархия: EditText focused=true +
  Gboard). Правка: `eraseText: 10` по фокусному полю + `back` (IME) перед
  проверкой «Обновить список»; второй `back` закрывает панель — ассерты
  FR-A4/A5 сохранены.
- **97** (PASS оба прогона): только комментарии «7 команд» → «12 команд
  (ред. T-240)»; фильтры «todo»/«sched»/«сохр»/«widen» изолируют команды,
  поведение не изменилось.

### Visual sanity (light+dark, скриншоты ПРОЧИТАНЫ)

5 PNG (`t240-{light,dark}-{buffer-sheet,palette}.png`,
`t240-light-buffer-sheet-empty.png`; захват — MxVisualTest реальными
компонентами, публикация через MediaStore — паттерн T-239): sheet
switch-to-buffer — маркер `*.` (error-цвет), моно `*Occur*`, secondary
путь notes/nested.org, empty «Нет открытых буферов»; палитры с фильтром
«буфер» — 3 новые команды с описаниями над IME. Фон/читаемость корректны
в обеих темах; sheet полной высоты ниже статус-бара (позиция проверена
чтением скриншота — отдельное окно, flaky п.18). `uiautomator dump` внутри
connected НЕ делался (flaky п.19).

### Самопроверка по AC

- **AC-8 (S-041):** 22/12/3 — MxCommandsTest (JVM); fuzzy по id/алиасам —
  он же + флоу 39a шаг 5; switch-to-buffer sheet с маркерами —
  MxBufferSheetTest + BufferDrawerFlowTest.mxSwitchToBuffer + флоу 100
  (косвенно) + visual; list-buffers открывает панель — OutlineScreenTest/
  EditorScreenTest/AgendaScreenTest.mxListBuffers + BufferDrawerFlowTest.
  mxListBuffers + флоу 99/100; kill-buffer закрывает текущий (dirty →
  диалог) — BufferDrawerFlowTest.mxKillBuffer + флоу 100.
- **AC-D1:** флоу 99/100 PASS `--only 00,99,100` с трассировкой;
  затронутые 20/37/38/39a/97 PASS точечно (трассировки правок выше).
- **AC-D2:** составы 22/12/3 зафиксированы JVM-тестом; QUICK_OUTLINE=1
  не изменился (отдельный тест).

### Отклонения и замечания (вынужденные расширения)

1. **MxBufferSheetTest/MxVisualTest** — новые instrumented-классы
   (контракт требует маркеры/empty и visual sanity; отдельные классы —
   паттерн репо, T-239 OccurVisualTest).
2. **BufferDrawerFlowTest** включён в R-INSTR-батч, harness расширен M-x
   wiring (sheet + onKillBuffer) — сквозная проверка «kill-buffer →
   диалог» и «sheet → переключение» иначе невозможна (прецедент T-239:
   класс добавлен сверх перечисленных).
3. **EditorScreenTest**: тест состава переименован 8→12 (проверка каждого
   пункта фильтром по id — 12 строк могут не влезть над IME); существующие
   save-buffer/undo/undo-redo/widen теперь фильтруют перед тапом (пункты
   сместились из-за +3 команд, flaky п.2).
4. **Флоу 37** правлен сверх составов палитр — затронут секцией буферов
   T-238 (первый прогон флоу после T-238); пункт 5 контракта возлагает
   регресс затронутых флоу на эту задачу.
5. **+3 строки ресурсов** сверх §7 (`switch_buffer_input_label`/`_hint`/
   `_description`) — label/hint/a11y поля sheet (прецедент T-239: +5 строк
   диалога); тексты §7 не менялись.
6. **Матчеры Maestro** (не отклонения поведения): пункт occur тапается по
   описанию (поле содержит запрос — прецедент 97); regex-диалог ждётся по
   label (placeholder не в a11y-дереве); «Назад» во флоу 99 — кнопка шапки
   (системная сначала снимает сужение, матрица S-026).
7. **Флейки первого прогона** (исправлены в задаче, кандидаты в
   testing-flaky.md — вносит primary): (а) placeholder Compose-поля не
   экспортируется в a11y-иерархию Maestro; (б) `back` при фокусном поле
   sheet сначала гасит IME; (в) закрытая панель держит маркеры в дереве
   (двусмысленный onNodeWithText в instrumented); (г) поле фильтра панели
   помнит фокус — IME перекрывает навигацию при повторном открытии.

### План коммитов (Conventional Commits, каждый зелёный; исполняет primary)

1. `feat(mx): +4 команды буферов (22/12/3), MxBufferSheet, диспетчеры и AppRoot wiring (T-240, S-041 FR-M1/M2/M3)`
   — MxCommands.kt, MxBufferSheet.kt, OutlineScreen.kt, EditorScreen.kt,
   AgendaScreen.kt, AppRoot.kt, strings.xml + MxCommandsTest,
   MxBufferSheetTest, OutlineScreenTest/EditorScreenTest/AgendaScreenTest/
   BufferDrawerFlowTest (+тесты), MxVisualTest. Зелёный: JVM 798/0 +
   instrumented 170/0.
2. `test(e2e): флоу 99_occur/100_buffers, правки 39a/37/97 под состав 22 и секцию буферов (T-240, S-041 TC-10…TC-12)`
   — .maestro/99_occur.yaml, 100_buffers.yaml (новые), 39a/37/97.
   Зелёный: --only 00,99,100 3/0 + --only 00,20,37,38,39a,97 6/0.
3. `docs(m54): T-240 done, amend-баннер S-038, CHANGELOG` — task-файл,
   S-038-mx-command-palette.md, CHANGELOG.md.
