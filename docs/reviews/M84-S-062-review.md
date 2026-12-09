# Независимое ревью M84 — keymap повестки S-062 (T-355 + T-356) + дефект T-359

- **Дата:** 2026-12-10 (дополнение T-359 — тем же днём, финальный diff)
- **Ревьюер:** независимый, свежий контекст (R-REVIEW-IND, docs/15-agent-workflow.md)
- **Диапазон:** финальный `git diff HEAD` (HEAD=`87c3dad`, дерево с
  незакоммиченными изменениями) ПЛЮС untracked-файлы, прочитанные целиком:
  `.maestro/81_agenda_schedule_keys.yaml`,
  `app/src/test/java/com/example/andromacs/feature/agenda/AgendaKeymapParityTest.kt`,
  `docs/tasks/T-359-planning-line-multi-keyword.md`.
  Дополнение T-359 добавило в diff: `rust/org-parser/src/scanner.rs`
  (parse_planning_all + цикл Mode::Text + 2 Rust-теста),
  `core/parser/src/test/.../OrgDocumentReaderTest.kt` (JVM-страж),
  `scripts/connected-shard.sh` (EXPECTED_TOTAL 456→467), `docs/BACKLOG.md`,
  `CHANGELOG.md`.
- **Вход (только это):**
  - спека `docs/specs/S-062-agenda-keymap-parity.md` (accepted, ред. 2026-12-10:
    FR-1/FR-2/FR-4, OQ-S062-2 — конфликт = поведение S-051, без диалога);
  - контракты `docs/tasks/T-355-agenda-schedule-deadline.md`,
    `docs/tasks/T-356-agenda-ret-parity.md` (ред. 2026-12-10),
    `docs/tasks/T-359-planning-line-multi-keyword.md` (AC-1…AC-3);
  - diff + текущие версии файлов (read-only контекст: AgendaScreen.kt,
    MxCommands.kt/MxCommand.kt, core/keys/Keymap.kt, ui/keys/KeyHost.kt/
    KeyHostView.kt, AgendaViewModel.kt, AppRoot.kt, AgendaLayout.kt,
    AgendaRowText.kt, AgendaDays.kt, Layouts.kt, тесты, `.maestro/run.sh`,
    фикстуры, флоу 75/80 как прецедент паттернов; для T-359:
    rust/org-parser/src/{scanner,reparse,model,lib}.rs,
    tests/{golden_snapshots,reparse_invariant,flat_wire}.rs,
    core/parser OrgDocumentReader.kt/AgendaDate.kt,
    core/editor PlanningEdit.kt/PlanningDate.kt, test-fixtures/org,
    core/parser/src/test/resources/snapshots).
  - История реализации и объяснения автора НЕ запрашивались; утверждения
    контрактов и комментариев проверялись по коду.
- **Ограничения прогона:** сборки/тесты/Maestro НЕ запускались (статический
  анализ diff + контекста; гейт T-357 идёт отдельно). Репродьюсеры описаны,
  не исполнены.

## Итоговая оценка

Каркас S-062 реализован верно и соответствует ред. 2026-12-10:

- **FR-1:** `s`/`d` → `org-agenda-schedule`/`org-agenda-deadline` (AGENDA-only,
  Kind.HEADING, исполнение СРАЗУ на строке под point, не pending-row);
  общий открыватель `openPlanningPicker` выделен из ветки handleRowTap
  ORG_SCHEDULE/ORG_DEADLINE и переиспользуется обоими путями (чтение
  существующей даты через `onReadPlanningDate` сохранено, S-051 FR-3);
  запись — существующий `onSetPlanning` (один вызов save-pipeline, NFR-1);
  конфликт/ошибка — `logAgendaEditFailure` + `agendaRefresh` (S-051,
  OQ-S062-2; CONFLICT → Failed без записи покрыт существующим
  `MirrorPlanningRepositoryTest`, проверено по коду).
- **FR-2:** RET → `org-agenda-open` (поведение прежнее, pending-row ветка
  сохранена); `C-u` → `Binding.Prefix(PrefixMap("C-u", {ENTER →
  org-narrow-to-subtree}))`; исполнение — `handleRowTap(entry, true)` =
  тот же путь, что меню «Открыть с сужением» (`onOpen(true)`,
  AgendaScreen.kt:2312) и M-x pending-row. Механика префикса проверена по
  `Keymap.kt`: таймаут 2 с (`PREFIX_TIMEOUT_MS`, тест покрывает границу),
  C-g обходит префикс (`chord != QUIT`, Keymap.kt:73), прочая клавиша внутри
  префикса = «undefined key» → префикс умирает; открытие панели/диалога
  убивает pending (`KeyHostController.onPanelOwnershipChanged`,
  KeyHost.kt:187-193; `panelOwned = findPanelOpen || dialogOpenNow`,
  AgendaScreen.kt:1458). IME-слой наследует s/d (включая ЙЦУКЕН `ы`/`в` —
  проверено тестом и таблицей Layouts), `'\n'` → ENTER (Layouts.kt:62).
- **FR-3:** ни один новый исполнитель не трогает текст буфера/point/mark
  (`planningAtCursor`, `openNarrowedAtCursor` — только чтение entry +
  журнал + picker/навигация); instrumented-ассерты текста до/после `s`/`d`
  и после confirm + JVM-тест point-манипуляций VM присутствуют.
- **FR-4:** `mxOnly` введён (default false), помечены ровно 6 pending-row
  команд без клавиш (страж точного множества совпадает с контрактом);
  реестр 39→42, составы forAgenda/AGENDA_FILE обновлены согласованно;
  журнал `ui.agenda.key command=<имя> source=hardware|ime|mx` +
  `ui.mx.command id=<имя> target=agenda-row` для s/d/C-u RET; идентичность
  событий клавиша↔M-x проверена instrumented (атрибуты минус source).
  Приватность: новые события несут только имена команд/source/target —
  пути/заголовки/даты в журнал не попадают.
- **FR-5/§8:** отмена picker — no-op (тест); point на заголовке — no-op +
  журнал клавиши (тест no-op; журнал-ассерт отсутствует, см. m-5);
  движковые строки в v1 несут startLine (контракт T-355, модель
  `AgendaEntry.startLine: Int` non-null) — пишут тем же путём.
- **Гейты диспетчера:** `keysBlocked` (панель/диалог/drawer/loading/empty/
  isearch) + `pendingCommand == null` для s/d — как у `org-todo`
  (AgendaScreen.kt:1344-1351); `dialogOpenNow`-ранний возврат onHostCommand
  сохранён.
- **Справка §7:** раздел «Клавиши повестки» добавлен в AgendaHelpScreen;
  состав строк сверен с keymap (t/s/d/RET/C-u RET + движения) — расхождений
  нет.
- **Maestro 81:** трассировка R-TRACE по шагам; фикстура подтверждена
  (`.maestro/fixtures/agenda.org:8-10` — SCHEDULED 2019-06-01 Sat без
  DEADLINE; англ. 3-буквенный день в суффиксе — `Locale.ENGLISH`,
  AgendaDays.kt:192, регексп `Sched\. \d+x: <2019-06-01 Sat>` совпадает с
  форматом `overdueSuffix`); per-flow reseed подтверждён
  (run.sh:422-429, agenda.org восстанавливается; large-edit.org/check-90 не
  затрагиваются — мутации флоу 81 обратимы); >1400 просроченных строк
  учтены скролл-паттерном 75/80; `inputText`-коммит в KeyHostView — штатный
  путь (KeyHostView.onCreateInputConnection/commitText, KeyHostView.kt:118/139).
- **Запрещённые зоны контрактов** (save-pipeline, протокол S-016,
  `MirrorPlanningRepository`, текст буфера напрямую, формат `ui.agenda.key`,
  `ret` outline/occur/search) в diff не тронуты.

**Найдены 2 major и 10 minor. Blocker: 0 · major: 2 (M-1, M-2) · minor: 10
(m-1…m-6 — S-062; T-1…T-4 — T-359).** Оба major — ложно-зелёные стражи на
явно обещанное покрытие (TC-3(в) и §8-идемпотентность в E2E); текущее
состояние FR-1…FR-5 по коду им соответствует, но стражи не защищают от
регрессий, которые обязаны ловить. Blocker/major исправляются до закрытия
M84 (docs/15 R-REVIEW-IND).

**T-359 (дефект гейта): фикс корректен и контракту соответствует — 0
blocker / 0 major / 4 minor.** Разбиение planning-строки реализовано по
контракту (границы ключей, регистр, одиночный ключ байт-в-байт прежний,
first-wins полей), инвариант `reparse == parse` сохраняется структурно
(reparse использует тот же `parse_document`), wire-контракт и
golden-снапшоты не затронуты. Находки T-1…T-4 — ниже, в отдельном разделе.

---

## Major

### M-1 — major — паритет-тест TC-3(в) вакуумен для новых имён: клавиатурная команда вне реестра S-049 не ломает тест

- **Файлы/строки:**
  `app/src/test/java/com/example/andromacs/feature/agenda/AgendaKeymapParityTest.kt:66-89`
  (`everyKeymapEditCommandHasARegistryEntry`), ключевая строка 76:
  `val keymapEditNames = names.intersect(headingIds) + MxCommands.ORG_AGENDA_OPEN`.
- **Канон:** S-062 FR-4 / AC-4; контракт T-356 TC-3: «полный перебор аккордов
  agendaKeymap (+префикс C-u) → множество имён команд; … (в) имена
  клавиатурных команд редактирования есть в реестре AGENDA»; запрещённая
  зона T-356: «имена команд вне реестра S-049 (для класса редактирования)».
  Docstring самого теста (строки 25-28) обещает: «новая команда
  редактирования без записи реестра (или наоборот) ломает тест, а не молча
  расходится».
- **Дефект:** пересечение `names ∩ headingIds` оставляет только имена, УЖЕ
  присутствующие в реестре (Kind.HEADING, любые режимы). Новая клавиатурная
  команда с именем, которого в реестре нет вообще, из проверки выпадает —
  тест остаётся зелёным. Из четырёх канонических биндингов защищены только
  явно перечисленные (org-todo/schedule/deadline/narrow-to-subtree, строки
  85-88). Направление «реестр → клавиша» защищено (тесты
  `everyNonMxOnlyAgendaEditCommandIsBoundToAKey`,
  `mxOnlyCommandsHaveNoKey`), направление «клавиша → реестр» для новых имён —
  нет. Полный перебор аккордов (строки 44-64) реализован корректно, но его
  результат используется циркулярно: «имена из реестра проверяются на
  наличие в реестре» (единственная нецикулярная часть — проверка режима
  AGENDA для HEADING-команды чужого режима, напр. org-cycle).
- **Impact:** регрессия/новая команда editing-класса без записи M-x
  (прямое нарушение FR-4 и запрещённой зоны T-356) проходит весь JVM-сьют
  молча. Прецедент калибровки: M83 F-2 (замаскированный страж) — major.
- **Тест-репродьюсер (JVM, описан, не исполнен):**
  1. В `agendaKeymap()` временно добавить
     `bind(Chord(KeyCode.R), Binding.Command("org-agenda-redo"))` (имени в
     реестре нет).
  2. Прогнать `AgendaKeymapParityTest` — все 5 тестов зелёные:
     `"org-agenda-redo" ∉ headingIds` → выпадает из `keymapEditNames`;
     тесты (б)/(в-mxOnly)/точное множество не затронуты.
  3. Ожидаемое по контракту поведение: страж TC-3(в) обязан упасть.
  Самодостаточный вариант без правки продакшен-кода: в тесте повторить
  логику `everyKeymapEditCommandHasARegistryEntry` на
  `agendaKeymap().apply { bind(Chord(KeyCode.R), Binding.Command("org-agenda-redo")) }`
  и ассертом показать, что пересечение не содержит нового имени.
- **Направление фикса (не править в этом ревью):** классифицировать имена
  перебора: whitelist движений/навигации (logName `EmacsMotion.Command` +
  известные навигационные имена: next-week/previous-week/recenter/
  isearch-*/scroll-*-command/keyboard-quit/mx/set-mark-command/
  kill-ring-save/beginning-of-buffer/end-of-buffer/ime-*) — и требовать,
  чтобы КАЖДОЕ имя вне whitelist лежало в `forMode(AGENDA)` (не только в
  пересечении с HEADING). Тогда новое имя без реестра ломает тест.

### M-2 — major — Maestro 81: идемпотентность §8 и read-путь повторного `s` ничем не ассертятся — ложно-зелёный E2E единственного пути «чтение даты из файла → запись»

- **Файлы/строки:** `.maestro/81_agenda_schedule_keys.yaml:91-111`
  (вторая половина: повторное `s`), особенно 98-110: `inputText: "s"` →
  `extendedWaitUntil visible "Запланировать \(SCHEDULED\)"` → `tapOn: "OK"`
  → `notVisible` → `visible` строки → `assertVisible: "Agenda: .*"`.
- **Канон:** S-062 §8 «Повторное `s` на той же дате — идемпотентная запись
  (тот же timestamp)»; AC-1 / TC-4 (E2E `s`/`d`); T-355 AC-1 «`s`/`d` пишут
  timestamp в файл (E2E Maestro)». Комментарий флоу (строки 91-94) заявляет:
  «picker на 2019-06-01 → OK — идемпотентная запись (§8)».
- **Дефект:** ни один ассерт не проверяет ДАТУ: ни initialDate открывшегося
  picker'а (2019-06-01), ни сохранённый SCHEDULED после OK. Строка после
  переезда несёт выбранную дату DEADLINE today (deadline wins, S-051 FR-3) —
  суффикс SCHEDULED в строке не отображается, и `assertVisible` строки
  зелёный при ЛЮБОМ записанном SCHEDULED. Если `onReadPlanningDate` вернёт
  null (регрессия чтения/парсера; catch в `openPlanningPicker` глотает
  ошибку, AgendaScreen.kt:630-636) или перепутает тип — picker откроется на
  сегодня, OK запишет SCHEDULED=today, строка останется в «Сегодня»
  (deadline today всё ещё выбран) → флоу зелёный. Первая половина (`d`)
  косвенно доказывает запись (переезд секции), вторая (`s`) — нет.
  Instrumented-тесты read-путь не закрывают: `deadline_keyD_…` стабит
  `onReadPlanningDate` лямбдой, реальный `AppRoot.readPlanningDate`
  (AppRoot.kt:279-296: outlineRepository.load → findHeadlineAt →
  planning.scheduled/deadline → parseDate) не покрыт ни одним ассертом
  результата нигде.
- **Impact:** регрессия выделенного общего read-пути (главный новый код
  T-355) или тихая перезапись SCHEDULED другой датой проходят E2E молча;
  §8-идемпотентность не защищена ни одним тестом. Примечание (дополнение
  T-359): после фикса парсера ПЕРВАЯ половина флоу 81 стала стражем
  merged-разбора (регрессия scanner → строка не переедет → красный), но
  вторая половина (повторное `s`, read-путь `onReadPlanningDate` →
  `planning.scheduled`) по-прежнему не ассертит дату — находка остаётся.
- **Сценарий-репродьюсер (описан, не исполнен):**
  1. Временно сломать read-путь: в `AppRoot.readPlanningDate` возвращать
     `null` для SCHEDULED (или поменять ветки scheduled/deadline местами).
  2. `.maestro/run.sh --only 00,81` — флоу 81 остаётся зелёным, хотя OK
     второй половины перезаписывает SCHEDULED 2019-06-01 на today.
  3. Ожидаемое по §8/AC-1: флоу обязан упасть.
- **Направление фикса:** ассерт даты в picker'е второй половины — календарь
  Material DatePicker открывается на месяце initialDate, заголовок содержит
  год: `- assertVisible: ".*2019.*"` сразу после
  `extendedWaitUntil visible "Запланировать \(SCHEDULED\)"`
  (locale-независимо, цифры года). Дополнительно/альтернативно — после OK
  открыть строку (RET) и ассертить `SCHEDULED: <2019-06-01 Sat>` в outline.
  Для первой половины можно ассертить год текущей даты в picker'е `d`.

---

## Minor

### m-1 — minor — журнал отказа атрибутирует запись команде org-schedule/org-deadline вместо вызванной org-agenda-schedule/deadline

- **Файлы/строки:** `app/src/main/java/com/example/andromacs/ui/AppRoot.kt:805-824`
  (`onSetPlanning`), 815-821: `logAgendaEditFailure(if (type == SCHEDULED)
  ORG_SCHEDULE else ORG_DEADLINE)`; `logAgendaEditFailure` (1419-1424) пишет
  `ui.agenda.edit id=<имя> outcome=failed`.
- **Канон:** S-062 FR-1/FR-5 (ред. 2026-12-10): «поведение — существующее
  S-051: refresh + журнал `ui.agenda.edit outcome=failed`»; контракт T-355:
  «Запись — существующий `onSetPlanning`». Формально контракт соблюдён
  (колбэк переиспользован без изменений, оба пути — клавиша и M-x — дают
  одинаковый журнал, идентичность AC-4 не нарушена).
- **Дефект (наблюдение/атрибуция):** отказ записи, инициированной `s`/
  `org-agenda-schedule`, журналируется как `id=org-schedule` (pending-row
  команда). В журнале невозможно отличить отказ keymap-команды от отказа
  старого pending-row пути; разбор гейта/dogfood и будущий OQ-S062-2
  (диалог конфликта) получают неверную атрибуцию. Спецификация не требует
  переименования id отказа, поэтому это minor, а не нарушение FR.
- **Репродьюсер:** внести внешнюю правку в файл между открытием picker'а
  (`s`) и OK (ревизия изменилась) → OK → в AppLog
  `ui.agenda.edit id=org-schedule outcome=failed` при вызванной команде
  `org-agenda-schedule` (ожидание наблюдателя: id вызванной команды).
- **Фикс (по решению владельца, требует amend контракта):** передавать id
  инициатора в `onSetPlanning`/логировать `org-agenda-*` для keymap-пути;
  либо явно зафиксировать в спеке, что id отказа = тип планирования.

### m-2 — minor — асимметрия гейтов pending-row: M-x org-agenda-* исполняется при взведённом pending-row; C-u RET/RET оставляют pending взведённым или исполняют его под именем org-agenda-open

- **Файлы/строки:**
  - `AgendaScreen.kt:807-812` — M-x-диспетчер org-agenda-schedule/deadline/
    open вызывает исполнителей БЕЗ проверки `pendingCommand == null`
    (клавиатурный диспетчер s/d гейтит, 1344-1351);
  - `AgendaScreen.kt:734-753` + `641-676` — `openNarrowedAtCursor` →
    `handleRowTap(entry, true)`: focus=true обходит pending-ветку и НЕ
    сбрасывает `pendingCommand` (баннер остаётся взведён после возврата);
  - `AgendaScreen.kt:685-696` + `643-667` — RET/M-x org-agenda-open при
    взведённом pending исполняет PENDING-команду (напр. org-schedule →
    picker), а журнал пишет `command=org-agenda-open`.
- **Канон:** контракт T-355 гейтит только клавиатурный путь («как у
  org-todo»); контракт T-356 явно сохраняет pending-row ветку RET
  («поведение прежнее») и исполнение C-u RET «тот же путь, что меню»
  (меню `onOpen(true)`, AgendaScreen.kt:2312, pending тоже не сбрасывает —
  паритет с меню соблюдён). То есть поведение частично санкционировано
  контрактом; дефект — несанкционированная асимметрия M-x vs клавиша и
  рассинхрон журнал/действие на edge.
- **Impact:** (а) M-x org-agenda-schedule при взведённом баннере исполняется
  сразу, тогда как клавиша `s` в том же состоянии инертна — после отмены
  picker'а старый pending остаётся и следующий тап по строке запускает его
  (неожиданный второй picker); (б) C-u RET открывает сужение, баннер
  pending-row переживает навигацию; (в) журнал `org-agenda-open` при
  фактически исполненном org-schedule. Потери данных нет (pending требует
  явного тапа), но журнал вводит в заблуждение.
- **Репродьюсер (instrumented, описан):**
  1. M-x `org-schedule` (баннер взведён) → M-x `org-agenda-schedule` →
     picker открылся (ассерт: клавиша `s` в том же состоянии — no-op);
     «Отмена» → баннер `agenda-mx-target-banner` всё ещё существует → тап
     по строке → снова picker (org-schedule).
  2. M-x `org-schedule` → C-u RET → onOpen(focus=true); вернуться →
     pendingCommand != null.
  3. M-x `org-schedule` → RET → журнал `ui.agenda.key
     command=org-agenda-open`, но открылся planning-picker.
- **Фикс:** решить контрактом: либо M-x org-agenda-* тоже гейтить
  `pendingCommand == null` (паритет с клавишей), либо сбрасывать pending
  при исполнении org-agenda-*; для (в) — журналировать фактическую
  pending-команду (как S-051) или запретить org-agenda-open при pending.

### m-3 — minor — гонка асинхронного чтения даты: две planning-команды в окне чтения → picker последнего ЗАВЕРШИВШЕГОСЯ чтения, не последней клавиши

- **Файлы/строки:** `AgendaScreen.kt:604-640` (`openPlanningPicker`,
  `planningScope.launch` без отмены предыдущего задания и без in-flight
  гейта), `704-727` (`planningAtCursor`), `876-878` (`keysBlocked` не
  блокирует окно ДО установки `planningTarget`).
- **Канон:** S-062 FR-1 (команда действует на строку под point, picker
  команды); контракт T-355 (общий исполнитель). Паттерн унаследован от
  S-051 (тап), но клавиатурный путь делает его достижимым burst'ом.
- **Дефект:** пока `onReadPlanningDate` читает файл (строка несёт дату
  другого типа), `planningTarget == null` → `keysBlocked == false` →
  следующая `s`/`d` запускает второе чтение. Оба `openPicker` пишут
  `planningTarget`; побеждает последнее завершение, а не последняя клавиша
  (порядок завершений IO не детерминирован). Журнал фиксирует обе команды;
  picker может открыться типом первой команды. RET в этом окне уводит с
  экрана — `planningScope` отменяется при выходе AgendaScreen из композиции
  (AppRoot рендерит только `top`, AppRoot.kt:197/685) — безопасно.
  Записи без OK нет, буфер не тронут.
- **Репродьюсер (instrumented, описан):** state на строке с
  `dateKind = null` (движковая) или BODY; `onReadPlanningDate = { _, _, type
  -> delay(300); dateFor(type) }`; `performKeyInput(KeyCode.S)`;
  `performKeyInput(KeyCode.D)` без idle; дождаться picker'а — тип picker'а
  определяется порядком завершения чтений (при задержке SCHEDULED-чтения
  больше — откроется SCHEDULED после `d`). Ожидание: последняя команда
  wins / предыдущее чтение отменяется.
- **Фикс:** хранить Job чтения и отменять предыдущий (или гейтить
  диспетчер in-flight флагом до установки planningTarget).

### m-4 — minor — D-2-гибрид (живой point + composition-снимок buffer/layoutItems) распространён на WRITE-команды s/d; окно refresh→recomposition может увести picker на чужую строку

- **Файлы/строки:** `AgendaScreen.kt:712-713` (`planningAtCursor`:
  `buffer.rowOf(liveState().point)` + `layoutItems.getOrNull(line)`),
  `735-736` (`openNarrowedAtCursor`), `688-689` (`openRowAtCursor` —
  прецедент M83). Контракт безопасного паттерна тут же: `onTodoAtCursor`
  (389-390) использует полностью живой `viewModel.cursorEntry()`.
- **Канон:** контракт T-355 «entry под point (живой `liveState()`, паттерн
  D-2 ревью M83)» — реализация паттерну следует; M83 D-2 классифицирован
  minor (калибровка сохранена).
- **Дефект:** `liveState()` даёт живое VM-состояние, но `buffer`/
  `layoutItems` — remember-снимки композиции (583-599). В окне между
  публикацией VM нового state (reanchor после refresh: новые groups +
  новый point) и recomposition/SideEffect-обновлением `controller.onCommand`
  инъекция клавиши исполняется старым замыканием: новый offset проецируется
  через СТАРУЮ раскладку → entry чужой строки. Для RET (M83) это навигация
  (обратимо); для `s`/`d` — picker на чужую строку, причём
  `AgendaPlanningDialog` (1754-1818) не показывает идентификатор строки —
  пользователь не может заметить подмену до OK. Окно ≤ кадра, требует
  точного тайминга; статический анализ, эмпирически не воспроизведено.
- **Репродьюсер (сценарий):** harness с живим VM; инициировать refresh,
  меняющий groups (строка переезжает), и в том же main-очереди до
  recomposition инъектировать `s` (без waitForIdle) → picker таргетит
  строку по новому offset в старой раскладке. Детерминированно —
  Robolectric/instrumented с ручным управлением кадром.
- **Фикс:** для write-команд использовать полностью живой путь VM
  (`cursorEntry()`-аналог, возвращающий entry из текущего VM-буфера), как
  `t`; либо сверять `liveState().groups === state.groups` перед проекцией.

### m-5 — minor — покрытие журнала/AC-3 неполно: идентичность M-x↔клавиша проверена только для schedule; no-op-журнал заголовка и пустая повестка не ассертятся; FR-4-напряжение для org-narrow-to-subtree

- **Файлы/строки:**
  - `AgendaCursorFocusTest.kt` (`journal_scheduleKeyAndMxPathAreIdentical` —
    только org-agenda-schedule; `journal_retAndCuRetUseRegistryNames` —
    только hardware-путь); `AgendaScreenTest.kt`
    (`mxOrgAgendaOpen_opensTheRowAtPoint` — без журнал-ассертов);
  - `AgendaScreenTest.kt` (`schedule_pointOnDayHeaderIsNoOp`,
    `cuRet_onHeaderIsInert`) — ассертов `ui.agenda.key` нет, хотя T-355 AC-3
    требует «no-op + журнал»;
  - нет теста s/d на пустой повестке (гейт `!listVisible`);
  - `AgendaScreen.kt:354-361` — M-x pending-row `org-narrow-to-subtree`
    журналирует `ui.mx.command target=row` и НЕ пишет `ui.agenda.key`,
    тогда как C-u RET пишет `ui.agenda.key command=org-narrow-to-subtree`
    + `target=agenda-row` (746-750).
- **Канон:** S-062 FR-4 буквально: «Журнал `ui.agenda.key command=<имя>`
  для обоих путей (клавиша и M-x)» — для org-narrow-to-subtree M-x-путь
  (pending-row, S-051) события `ui.agenda.key` не даёт. Контракт T-356
  сужает требование идентичности до org-agenda-* и явно сохраняет
  pending-row путь («тот же путь, что … M-x pending-row»; dogfood п.6
  сохраняет старое поведение). Реализация следует контракту; напряжение
  буква-спеки ↔ контракт требует явной фиксации (amend спеки или решение
  владельца), иначе AC-4 формально не закрыт для org-narrow-to-subtree.
- **Impact:** AC-3 T-356 («журнал идентичен для клавиши и M-x») защищён
  тестом только для одной из трёх новых команд; регрессия журнала
  org-agenda-open (M-x) или no-op-журнала заголовка пройдёт молча.
- **Репродьюсеры (описаны):**
  1. Убрать `AppLog.event("ui.agenda.key", …)` из `openRowAtCursor` —
     ни один тест не падает для M-x-пути org-agenda-open
     (hardware-RET покрыт `journal_retAndCuRetUseRegistryNames`).
  2. Убрать журнал из `planningAtCursor` при entry==null —
     `schedule_pointOnDayHeaderIsNoOp` остаётся зелёным.
  3. Сравнить события M-x org-narrow-to-subtree (pending) и C-u RET:
     `target=row` vs `target=agenda-row`, отсутствие `ui.agenda.key` у
     первого — зафиксировать расхождение в спеке/контракте.
- **Фикс:** расширить focus-тест парой org-agenda-open (M-x vs RET,
  атрибуты минус source) и ассертом no-op-журнала; добавить тест пустой
  повестки; напряжение FR-4 вынести в OQ/amend.

### m-6 — minor — устойчивость флоу 81: ассерт «переезда» не проверяет членство в секции; пауза после тапа не гарантирует отложенный onClick (~300 мс)

- **Файлы/строки:** `.maestro/81_agenda_schedule_keys.yaml:74-89`
  (collapse + `scrollUntilVisible DOWN` + `assertVisible` строки),
  `57-58` и `96-97` (`tapOn` + `waitForAnimationToEnd` перед `inputText`);
  `AgendaScreen.kt:2263-2266` (`combinedClickable onClick` — отложен
  double-tap timeout'ом, ~300 мс).
- **Канон:** T-357 AC-1 (Maestro 44/44, устойчивость); R-TRACE/паттерны
  75/80 (прецедент: флоу 80 использует ту же связку tap→ENTER и зелёный в
  сьюте — эмпирическая база паттерна есть).
- **Дефект (два подриска, оба minor):**
  1. `assertVisible` строки после сворачивания «Просрочено» доказывает
     только видимость, не принадлежность секции «Сегодня». Ложно-зелёный
     сценарий требует ДВУХ отказов: запись `d` не состоялась И тап
     сворачивания промахнулся (regex `Просрочено.*` сматчил другой узел) —
     тогда строка видна в развёрнутом «Просрочено» и ассерт зелёный.
     Одиночный отказ записи ловится (строка скрыта свёрнутым разделом →
     scrollUntilVisible timeout → красный).
  2. `waitForAnimationToEnd` не является гарантией истечения ~300 мс
     отложенного onClick (это coroutine-delay детектора, не анимация):
     если `inputText: "d"` придёт до постановки point, команда исполнится
     на ПРЕЖНЕМ point (первая строка списка — чужая строка home.org) →
     picker/запись по чужой строке, мутация перф-фикстуры home.org
     (обратима reseed'ом) и красный флоу по ассертам переезда. Флейк-риск,
     не ложно-зелёный; прецедент 80 снижает вероятность.
- **Репродьюсер (сценарий):** (1) эмулировать отказ записи (внешняя
  правка файла → CONFLICT) + промах тапа сворачивания → флоу зелёный при
  несостоявшемся переезде. (2) на медленном устройстве сократить паузу
  между tapOn и inputText до нуля → `d` планирует первую строку
  «Просрочено» (home.org), флоу падает на ассерте переезда.
- **Фикс:** (1) ассертить заголовок «Сегодня» перед строкой либо
  `assertNotVisible` строки при развёрнутом «Просрочено» до переезда
  (после OK); (2) явная пауза ≥300 мс (или `extendedWaitUntil` на
  семантику selected-строки) между тапом и inputText.

---

## T-359 — парсер: несколько planning-ключей в строке (дефект гейта M84)

### Проверено по коду — соответствует контракту (без дефектов)

- **Root cause подтверждён:** прежний `parse_planning` возвращал первый
  ключ и ВЕСЬ остаток строки значением; `Mode::Text` ставил только его.
  `PlanningEdit.set` (core/editor/PlanningEdit.kt:62-69, запрещённая зона —
  не менялся) дописывает второй ключ в ту же строку через пробел, а
  `PlanningDate.find` (KEYWORD `\b(SCHEDULED|DEADLINE)\s*:`) уже был
  multi-keyword — асимметрия чтения/записи и есть дефект.
- **Разбиение (`parse_planning_all`, scanner.rs:388-419):** первый ключ —
  на первом non-whitespace (как прежде); следующий ключ — только после
  ASCII-сепаратора (' '/'\t', `is_separator`) и со своим ':'
  (`next_planning_keyword`, scanner.rs:436-455); значение — до границы,
  хвостовые сепараторы снимаются + `trim_whitespace` — байт-в-байт как
  прежний разбор одиночного ключа (next=None → raw_end=len → тот же код).
  Регистронезависимость — `matches_ignore_case` (ASCII, как Java
  IGNORE_CASE без UNICODE_CASE) ✓.
- **Безопасность границ/паник:** все срезы на char-boundary (ключи ASCII,
  сепараторы ASCII, `skip_separators` от ASCII-сепаратора); `char_at`
  bounds-checked; цикл `next_planning_keyword` строго прогрессирует
  (`start.max(index + 1)`); мультибайтовые значения не дают ложных границ
  (byte-cast ≠ ' '/'\t')..Keyword-префикс длинного слова («DEADLINEX:»)
  границей не становится (colon-check) ✓.
- **`parse_planning` = первый элемент, сигнатура прежняя** (scanner.rs:377-379);
  единственный внутренний потребитель — предикат `LineType::Planning`
  (scanner.rs:612): Some/None-семантика не изменилась (первый ключ+colon
  те же условия) ✓.
- **First-wins по полю** в `Mode::Text` сохранён per-entry
  (`is_none()`-гарды, scanner.rs:837-866); порядок else-if цепочки
  (headline/drawer/planning/comment/body) и потребление строки при пустом
  стеке — прежние ✓.
- **reparse == parse:** `reparse::reparse` (rust/org-parser/src/reparse.rs:12/32)
  использует тот же `parse_document` для окна и full-fallback → инвариант
  сохраняется структурно, без правок reparse ✓; тесты инварианта
  (tests/reparse_invariant.rs) содержат одиночные SCHEDULED-строки —
  поведение не меняется ✓.
- **Wire-контракт:** diff в rust — только scanner.rs; model.rs/jni.rs/
  flat_wire.rs не тронуты; поля scheduled/deadline/closed существующие ✓.
- **Golden-снапшоты:** объединённых planning-строк в golden-наборе
  (`test-fixtures/org/*.org` + `core/parser/src/test/resources/snapshots`)
  НЕТ — проверено grep по всему репо (две найденные — вне golden-набора,
  см. T-1); одиночные ключи разбираются байт-в-байт прежне → снапшоты
  зелёные статически ✓.
- **JVM-страж (AC-2):** `OrgDocumentReaderTest.merged planning line keeps
  both dates and the agenda picks the deadline` — оба поля +
  `AgendaDateParser.select` = deadline (deadline wins, AgendaDate.kt:144-147)
  + body нетронут; `OrgDocumentReader` парсит Rust-ядром (ADR-0017) —
  страж реально упражняет фикс ✓.
- **Rust-тесты (AC-1):** оба ключа; CLOSED+SCHEDULED+DEADLINE; нижний
  регистр; одиночный ключ с хвостом; ключ без сепаратора — часть значения;
  `parse_planning` = первый элемент; document-модель обоих полей + body ✓.
  `PlanningKind` derives Debug/PartialEq — assert_eq компилируется ✓.
- **EXPECTED_TOTAL 456→467:** +9 AgendaScreenTest +2 AgendaCursorFocusTest
  = 11 — сходится с @Test-аннотациями новых instrumented-тестов ✓.
- **Симметрия с write-путём для штатного формата:** `PlanningEdit.set`
  дописывает « TYPE: <...>» через пробел → scanner распознаёт границу ✓;
  повторный set того же типа — replaceDate in place (идемпотентность §8
  на уровне модели сохраняется, DEADLINE не теряется) ✓.

### T-1 — minor — утверждение контракта «фикстуры с объединённой planning-строкой отсутствуют — проверено grep» неточно

- **Файлы/строки:** `docs/tasks/T-359-planning-line-multi-keyword.md:35-36`
  («golden-снапшоты (фикстуры с объединённой planning-строкой отсутствуют —
  проверено grep)»); фактически: `emacs/tests/fixtures/capture-olp.org:4`
  и `emacs/tests/fixtures/refile-target.org:4` —
  `SCHEDULED: <2026-11-22 Sun> DEADLINE: <2026-11-25 Wed>`.
- **Канон:** R-REVIEW-IND — утверждения контракта проверяются по коду;
  docs/15 R-ENGINE (golden-снапшоты не менять без задачи).
- **Дефект (точность документа, не кода):** объединённые строки в репо
  ЕСТЬ — в фикстурах Emacs-sidecar self-test
  (`scripts/emacs-bridge-selftest.sh:47-90`, `emacs/tests/andromacs-bridge-self-test.el`).
  Вне golden-набора (`test-fixtures/org`), снапшоты не ломаются; но native
  разбор этих фикстур фиксом МЕНЯЕТСЯ (deadline теперь виден) — это
  ожидаемое поведение, однако формулировка «отсутствуют» без уточнения
  scope вводит в заблуждение будущие задачи.
- **Репродьюсер:** `grep -riE '(SCHEDULED|DEADLINE|CLOSED)\s*:.*(SCHEDULED|DEADLINE|CLOSED)\s*:' --include='*.org' .`
  → 2 совпадения в emacs/tests/fixtures (контракт утверждает 0).
- **Фикс:** уточнить формулировку контракта: «в golden-наборе
  test-fixtures/org отсутствуют; две emacs-sidecar фикстуры содержат
  объединённую строку — их native-разбор меняется ожидаемо».

### T-2 — minor — предсуществующая асимметрия границ чтения/записи: scanner требует сепаратор перед ключом и ':' вплотную, write-путь — `\b` и `\s*:`

- **Файлы/строки:** чтение — `rust/org-parser/src/scanner.rs:436-455`
  (`next_planning_keyword`: только после ' '/'\t', colon вплотную к ключу);
  запись — `core/editor/src/main/java/com/example/andromacs/core/editor/PlanningDate.kt:29-30`
  (`KEYWORD = \b(SCHEDULED|DEADLINE)\s*:`) и `PlanningEdit.kt:39-40`
  (`PLANNING_LINE = ^\s*(SCHEDULED|DEADLINE|CLOSED)\s*:`).
- **Канон:** контракт T-359 фиксирует границу «следующий ключ — только
  после whitespace, с ':'» и запрещает менять save-pipeline — асимметрия
  ПРЕДСУЩЕСТВУЮЩАЯ, фиксом не создана и не усилена; штатный формат
  «SCHEDULED: <a> DEADLINE: <b>» симметричен ✓.
- **Дефект (наблюдение, вне scope фикса):** на malformed-строках пути
  расходятся: (а) `SCHEDULED: <a>DEADLINE: <b>` (без пробела) — scanner
  видит ОДИН SCHEDULED со всем остатком (Rust-тест это пинит), а
  `PlanningEdit.set(DEADLINE, …)` через `\b` найдёт DEADLINE внутри
  значения и заменит дату на месте → DEADLINE по-прежнему теряется
  моделью; (б) `SCHEDULED : <a>` (пробел перед ':') — write-путь считает
  строку planning (`\s*:`), scanner — нет (colon вплотную) → строка
  уходит в body. Оба случая — до фикса, не регрессия T-359.
- **Репродьюсер (JVM/Rust, описан):** parse_document строки
  `SCHEDULED: <2026-03-01 Sun>DEADLINE: <2026-04-01 Wed>` →
  planning.deadline == null; затем PlanningEdit.set(DEADLINE, date) →
  файл изменён, planning.deadline снова null (модель теряет запись).
- **Фикс:** отдельная задача/OQ (выровнять границы write-пути со scanner
  либо нормализовать malformed-строки при записи); в T-359 не править
  (запрещённая зона).

### T-3 — minor — Rust-тесты не покрывают часть границ контракта: tab-сепаратор, ключ без ':' на границе, дубли ключей (first-wins), пустое значение, merged-reparse

- **Файлы/строки:** `rust/org-parser/src/scanner.rs:1057-1123` (новые
  тесты); `rust/org-parser/tests/reparse_invariant.rs` (merged-кейса нет).
- **Канон:** контракт T-359 AC-1 (перечисленные кейсы покрыты ✓) +
  «first-wins по полю — как сейчас» и «reparse использует тот же scanner»
  — эти два свойства кодом сохранены, но тестами не закреплены.
- **Дефект (укрепление стражей):** не покрыты: (а) tab между ключами
  (`is_separator` включает '\t' — контракт упоминает); (б) ключ без
  colon на границе (`SCHEDULED: x DEADLINE y` → одно значение);
  (в) дубль ключа в строке и между строками (first-wins); (г) пустое
  значение (`SCHEDULED: DEADLINE: <x>` → ("", "<x>")); (д) leading
  whitespace; (е) reparse-инвариант на merged-строке (правка второго
  ключа в окне). Регрессия любого из этих свойств пройдёт молча.
- **Репродьюсер (описан):** временно убрать first-wins-гард
  (`if node.scheduled.is_none()`) в Mode::Text → существующие тесты
  зелёные (дублей нет ни в одном тесте); временно сузить `is_separator`
  до одного пробела → новые тесты зелёные (tab не покрыт).
- **Фикс:** добавить 5-6 дешёвых ассертов в
  `planning_line_with_several_keywords_yields_every_entry` + один
  merged-кейс в reparse_invariant.rs.

### T-4 — minor — CHANGELOG: нет записи «Fixed» для T-359 (конвенция релиза)

- **Файлы/строки:** `CHANGELOG.md:44-57` (unreleased «### Fixed» — есть
  записи дефект-задач T-345/T-335); diff добавляет только «Added» S-062
  (строки 31-34); записи T-359 нет.
- **Канон:** конвенция CHANGELOG проекта (каждая дефект-задача с
  пользовательским эффектом — запись в Fixed; прецеденты T-345/T-335 в
  том же unreleased-блоке).
- **Дефект:** пользовательский эффект T-359 заметен (записанный DEADLINE
  поверх SCHEDULED теперь отражается в повестке; DONE-задачи с
  CLOSED+SCHEDULED) — в релизных заметках не отражён.
- **Репродьюсер:** `grep -n 'T-359' CHANGELOG.md` → пусто при наличии
  T-359 в BACKLOG/diff.
- **Фикс:** строка в unreleased «### Fixed», напр.: «DEADLINE, записанный
  поверх SCHEDULED в одну строку, больше не теряется повесткой — строка
  переезжает в нужный день (T-359, дефект гейта M84)».

---

## Сверка AC (письменная самопроверка по входу)

| AC | Статус | Где/как проверен (код/тест) |
|---|---|---|
| S-062 AC-1 (s/d пишут; конфликт отклоняется; отмена no-op) | ⚠️ частично | Instrumented: `schedule_keyS_…`/`deadline_keyD_…` (вызов onSetPlanning с путём/строкой/типом/датой), `schedule_cancelIsNoOp`; конфликт: `MirrorPlanningRepositoryTest:180-197` (CONFLICT→Failed, существующий) + AppRoot.kt:805-824 (refresh+журнал). E2E: флоу 81 — запись `d` доказана переездом секции; идемпотентность `s` НЕ ассертится — **M-2** |
| S-062 AC-2 (read-only тест) | ✅ | `AgendaScreenTest.schedule_keyS_…` (текст до/после s и после confirm), `deadline_keyD_…`, `schedule_cancelIsNoOp`; JVM `AgendaViewModelTest.editCommandPointManipulationsDoNotChangeBufferText`. Примечание: instrumented-ассерт — прокси «state не изменился» (буфер производный), это допустимая форма FR-3 в данной архитектуре |
| S-062 AC-3 (C-u RET сужение; RET прежний) | ✅ | `cuRet_opensTheRowNarrowed` (focus=true), `cuRet_onHeaderIsInert`, `journal_retAndCuRetUseRegistryNames` (RET focus=false); `AgendaKeymapTest.scheduleDeadlineAndCuRet` (префикс/таймаут/undefined); поведение handleRowTap не менялось |
| S-062 AC-4 (паритет тестом; журнал одинаков) | ⚠️ | Паритет: `AgendaKeymapParityTest` — направление реестр→клавиша ✅, клавиша→реестр для новых имён вакуумно — **M-1**; журнал: идентичность schedule ✅ (focus-тест), open/narrow — **m-5**; напряжение FR-4 для org-narrow-to-subtree M-x pending — **m-5** |
| S-062 AC-5 (гейт) | ⏳ | Не прогонялся в этом ревью (статический анализ); гейт T-357: check.sh, connected, Maestro 44/44, перф, деплой, dogfood |
| T-355 AC-1 | ⚠️ | См. S-062 AC-1 (M-2 — E2E-ассерт даты) |
| T-355 AC-2 | ✅ | См. S-062 AC-2 |
| T-355 AC-3 (заголовок/пусто no-op + журнал) | ⚠️ | no-op ✅ (`schedule_pointOnDayHeaderIsNoOp`); журнал no-op кодом есть (AgendaScreen.kt:714-717), тестом не защищён; пустая повестка не покрыта — **m-5** |
| T-356 AC-1 (TC-3 множества) | ⚠️ | **M-1** (новые имена вне реестра не ловятся); текущее состояние множеств по коду совпадает (проверено вручную: все edit-команды keymap в forMode(AGENDA); все не-mxOnly HEADING AGENDA + org-agenda-open связаны; mxOnly-множество = 6 команд контракта) |
| T-356 AC-2 (C-u RET focus=true) | ✅ | См. S-062 AC-3 |
| T-356 AC-3 (журнал идентичен, source различается) | ⚠️ | schedule ✅ (атрибуты минус source, оба события); org-agenda-open M-x — без тест-стража — **m-5** |
| T-359 AC-1 (Rust-тесты parse_planning_all; cargo test) | ✅ статически | `planning_line_with_several_keywords_yields_every_entry` (оба ключа, CLOSED+SCHEDULED+DEADLINE, регистр, одиночный ключ = прежнее поведение, ключ без сепаратора, parse_planning = первый) + `merged_planning_line_sets_scheduled_and_deadline`; логика проверена по коду, прогон cargo — на гейте; доп. границы не покрыты — **T-3** |
| T-359 AC-2 (JVM-страж индекс/модели; deadline wins) | ✅ | `OrgDocumentReaderTest.merged planning line keeps both dates and the agenda picks the deadline` (оба поля + `AgendaDateParser.select` = deadline + body); переезд строки в «Сегодня» — E2E флоу 81 (AC-3) |
| T-359 AC-3 (флоу 81 точечно; reparse==parse; golden) | ⏳/✅ статически | Флоу 81 — прогон на гейте (в ревью не запускался); reparse использует тот же `parse_document` (reparse.rs:12/32) → инвариант структурно сохранён; golden-набор без merged-строк (grep), одиночные ключи байт-в-байт прежние → снапшоты зелёные статически; утверждение контракта о фикстурах неточно — **T-1** |

## Edge cases спеки §8

| Ситуация | Статус |
|---|---|
| Строка без startLine (движковая) | В v1 non-null `startLine` (AgendaDate.kt:195); контракт T-355: движковые строки несут startLine, пишут тем же путём, отказ → S-051. ✅ по контракту |
| Конфликт ревизии | save-pipeline отклоняет (MirrorPlanningRepositoryTest), refresh + журнал S-051, диалога нет (OQ-S062-2) ✅; атрибуция id отказа — m-1 |
| Отмена date-picker | no-op, буфер не тронут ✅ (тест) |
| Point на заголовке дня/секции | no-op ✅ (тесты s и C-u RET); журнал клавиши пишется (s/d) / inert без журнала (RET/C-u RET — контракт «как RET») ✅; страж журнала — m-5 |
| Повторное s на той же дате | Код идемпотентен (тот же timestamp из read-пути), E2E не защищает — **M-2** |

## Прочие проверки (без дефектов)

- **Приватность (§9):** новые события `ui.agenda.key`/`ui.mx.command` —
  только command/source/id/target; `ui.agenda.edit` — id/outcome (без
  пути/даты, AppRoot.kt:1418-1424). Существующие `ui.agenda.row.open`/
  `long_press` (file/line) не менялись. ✅
- **C-u ↔ панели/диалоги/IME:** префикс умирает при открытии панели/диалога
  (panelOwned), C-g обходит префикс, таймаут 2 с покрыт тестом; IME-коммиты
  s/d/ы/в/`\n` резолвятся тем же keymap (тесты + Layouts). ✅
- **Hoisting/отложенный onClick тапа:** planningTarget/planningScope —
  локальные (паттерн S-051), pendingCommandId/mxSheetOpen — rememberSaveable
  в route; выход с экрана отменяет planningScope (top-only рендер AppRoot).
  Риски отложенного onClick — m-6. ✅ (с minor)
- **Фикстуры/реестр деплоев:** флоу 81 мутирует только agenda.org;
  per-flow reseed восстанавливает; check-90/large-edit.org не затронуты. ✅
- **NFR-2 wording:** «буфер не пересобирается на отказе/отмене» — на отказе
  ЗАПИСи refresh происходит по явному FR-5/§8 (ред. 2026-12-10); отмена и
  no-op пересборку не запускают. Реализация следует FR-5; формулировка
  NFR-2 допускает двойное чтение — рекомендуется уточнить при amend (не
  дефект кода).
- **Запрещённые зоны:** S-062: save-pipeline/протокол S-016/
  MirrorPlanningRepository не тронуты; формат ui.agenda.key сохранён
  (command/source); `ret` outline/occur/search не переименован. T-359:
  wire-контракт (model/jni/flat_wire), golden-снапшоты и reparse не
  тронуты; правка только scanner.rs + тесты — по своему контракту.
  PlanningEdit/PlanningDate (write-путь) не менялись ✅ (асимметрия
  границ — предсуществующая, T-2). ✅

## Рекомендация

- **До закрытия M84 (blocker/major):** M-1 (страж TC-3(в) — классификация
  имён вместо пересечения), M-2 (ассерт даты picker'а/записи во второй
  половине флоу 81). Фиксы тривиальны и локальны (тест + YAML).
- **Minor m-1…m-6 (S-062):** по усмотрению primary/владельца; m-1 и m-5
  (напряжение FR-4 для org-narrow-to-subtree) желательно вынести в
  OQ/amend спеки; m-3/m-4 — кандидаты на точечные фиксы в том же круге
  (отмена Job чтения; живой cursorEntry для write-команд).
- **Minor T-1…T-4 (T-359):** сам фикс корректен и блокирующих находок не
  имеет; T-1 (формулировка контракта о фикстурах) и T-4 (CHANGELOG Fixed)
  — дешёвые docs-правки в том же круге; T-3 — укрепить Rust-стражи
  (tab/дубли/пустое значение/merged-reparse); T-2 — предсуществующая
  асимметрия чтения/записи, отдельная задача/OQ (в T-359 не править —
  запрещённая зона save-pipeline).
- Гейт T-357 (сборки, connected, Maestro 44/44, перф, деплой, dogfood) и
  прогон `cargo test`/флоу 81 (AC-3 T-359) в этом ревью не запускались;
  отчёт — статический анализ.
