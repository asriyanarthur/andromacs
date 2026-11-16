# S-038: Командная панель M-x в outline — fuzzy-палитра org-команд + поиск вниз

- **ID:** S-038
- **Статус:** `implemented` (2026-11-16 — T-208…T-210, фиксы T-212…T-214;
  гейт T-211: JVM 2017/0 (check.sh SUCCESS), Maestro **22/22** (новые
  39a_mx_palette, 39b_mx_schedule; OUT `.maestro/out/20261116-001544`),
  check-90 10/10, connected 116/118→после T-213/T-214 все целевые классы
  зелёные (SearchScreenTest 8/8), perf.outline.load 5 мс тёплый / flatten
  0 мс, error.* 0; деплой `2e5d338`, 47 981 762 Б, sha256 `b488b6cd…`.
  Решения владельца — в шапке; **AC-8 — подтверждён владельцем 2026-11-16**
  (чек-лист 6/6 на устройстве: полоса/палитра, fuzzy (в т.ч. русские алиасы),
  org-todo pending-режим, org-schedule/deadline + DatePicker, файловые команды
  и поиск внизу, строчные команды по фокусу narrowing — «все сработало»))
- **Решения владельца (2026-11-15, статус `accepted`):** (1) состав v1 —
  **16 команд** (полный набор из предложенного); (2) цель строчных команд —
  **фокус narrowing, иначе режим «тапни строку»**; (3) палитра —
  **Material3 ModalBottomSheet с fuzzy-поиском**; (4) панель inplace-поиска
  перенести **вниз экрана** — прямое указание владельца
- **Связанные ADR:** 0009 (чистые ядро/VM), 0005 (native-правки без движка),
  0016 (журнал), 0019 (typed-навигация — переходы в Agenda/Capture)
- **Milestone:** M45
- **Правит/дополняет:** **S-037** (FR-S1 — панель «Найти» переезжает вниз,
  над M-x-полосой; вход остаётся и в ⋮-меню), **S-024** (паттерн DatePicker
  и KeyBar-полосы переиспользуется), **S-009** (patтерн mirror-репозиториев
  и save-pipeline), **S-021** (набор ключевиков), **S-012/S-017/S-032**
  (narrowing-фокус как цель команд; жесты строк)
- **Автор/дата:** primary (agent), 2026-11-15

## 1. Проблема

Владелец хочет перенести опыт Emacs на телефон: вместо разрозненных меню —
единая командная строка `M-x` с fuzzy-поиском по org-командам (как в Emacs:
`org-schedule`, `org-todo`, `org-refile`…). Сейчас все действия разбросаны
по ⋮-меню экрана и контекстному меню строки, discoverability низкая.
Дополнительно: панель inplace-поиска (S-037) сверху прижимает список —
владелец просит перенести её вниз (большим пальцем доступнее).
`org-schedule`/`org-deadline` в приложении пока нет вовсе: `PlanningDate`
(:core:editor, S-024) умеет переписывать дату в СУЩЕСТВУЮЩЕЙ planning-строке
редактора, но не вставлять/удалять её из outline по заголовку.

## 2. Цель

- Внизу экрана outline — **всегда видимая полоса «M-x»** (при `Loaded`);
  тап открывает палитру команд (ModalBottomSheet): поле ввода с префиксом
  «M-x» + fuzzy-отфильтрованный список (имя команды моноширинное + русское
  описание). Пустой запрос — все команды.
- **16 команд v1** (Emacs-имена), маппинг на существующие действия +
  новые `org-schedule`/`org-deadline` (planning-движок):
  - строчные (нужна цель-заголовок): `org-todo`, `org-schedule`,
    `org-deadline`, `org-clock-in`, `org-refile`, `org-set-property`,
    `org-narrow-to-subtree`, `org-cycle`;
  - файловые/навигация (сразу): `org-clock-out`, `outline-hide-suball`
    (свернуть все), `org-show-suball` (развернуть все), `widen` (весь файл),
    `isearch-forward` (панель «Найти»), `org-match-sparse-tree` (диалог
    «Сузить…»), `org-agenda-list` (повестка), `org-capture` (capture).
- Цель строчной команды: **narrowing-фокус, если он есть** (переразрешённый
  `resolveFocus`), иначе режим **«тапни строку»**: баннер
  «<команда>: тапните строку · Отмена», короткий тап по строке выполняет
  команду (вместо меню), «Отмена»/системная «Назад» — выход из режима.
- `org-schedule`/`org-deadline`: DatePickerDialog (паттерн S-024 FR-D):
  установка/замена даты; если дата уже есть — кнопка «Убрать дату»
  (аналог prefix-arg `C-u org-schedule`). Запись через save-pipeline,
  reload, повестка обновляется автоматически (T-129), автокоммит истории
  (S-035) срабатывает сам.
- Панель inplace-поиска — **внизу** (над M-x-полосой), поведение/теги без
  изменений (S-037).
- Fuzzy: чистая модель `FuzzyMatch` в `:core:parser` — подпоследовательность,
  регистронезависимо, скоринг (подряд идущие совпадения, начало
  слова/после `-`, префикс); матчит id команды И русские алиасы
  («расписание», «срок», «статус»…).

## 3. Не-цели (Non-goals)

- **Только экран outline** (v1): в agenda/редакторе M-x-полосы нет —
  обобщение на все экраны после опыта использования.
- **Аппаратные клавиши не возвращаются** (Alt+X и т.п. — вне скоупа;
  решение M44 о ликвидации hardware-слоя в силе).
- **Постоянного выделения строки нет** (M44): цель команды — фокус narrowing
  или явный тап в режиме выбора.
- Состав команд v1 фиксирован (16); `org-set-tags`, `org-archive`,
  `org-sort`, повторные спеллы `org-capture`-шаблонов — будущие milestone.
- Персистентность истории команд (kill-ring, command-history) — нет.
- Редактор, agenda, поиск по папке (S-020), версии файлов — не меняются;
  пункты ⋮-меню и меню строки СОХРАНЯЮТСЯ как есть (команды — второй путь).
- Запрос палитры и поиска в журнал не пишется (приватность, как S-037 FR-S6).

## 4. Пользовательские сценарии

- **US-65.** Открыл файл → внизу полоса «M-x» → тап → sheet: «M-x» + список
  16 команд → набрал «sched» (или «распис») → остался `org-schedule` → тап →
  фокуса нет → баннер «org-schedule: тапните строку · Отмена» → тап по задаче
  → DatePicker → выбрал дату → строка получила `SCHEDULED: <2026-11-20 Thu>`,
  файл сохранён, повестка после обновления показывает задачу в «Сегодня».
- **US-66.** Дерево сужено долгим тапом на «Задача два» → M-x → `org-todo` →
  команда сразу применена к «Задача два» (цель = фокус narrowing), никакого
  режима выбора.
- **US-67.** M-x → «свер» → `outline-hide-suball` → всё свёрнуто (файловая
  команда — сразу). M-x → `isearch-forward` → внизу открылась панель
  «Найти» (над полосой M-x).
- **US-68.** M-x → `org-refile` → фокуса нет → тап по строке → открылся
  экран «Перенести» с этой строкой как источником.

## 5. Функциональные требования

### 5.1. Полоса M-x и палитра (FR-M)

- **FR-M1.** В состоянии `Loaded` внизу экрана outline — полоса ~48 dp
  (`surfaceVariant`, моно `AppMono`): кнопка «M-x» слева + подсказка
  «команды org-mode» (secondary). testTag: `outline-mx-bar`, `outline-mx-open`.
  При Loading/Error и пустом списке строк полоса скрыта.
- **FR-M2.** Тап по полосе/кнопке → `ModalBottomSheet` (testTag
  `outline-mx-sheet`): поле ввода (`outline-mx-input`, префикс-лейбл «M-x»,
  моно, автофокус) + `LazyColumn` команд: id моноширинно (primary), русское
  описание (secondary); пункт testTag `outline-mx-item-<id>`.
- **FR-M3.** Пустой запрос — все 16 команд в стабильном порядке (строчные,
  затем файловые/навигация, внутри групп — по id). Непустой — fuzzy-ранжирование
  по max(id, алиасы) (`FuzzyMatch.score`); совпадений нет — строка
  «Нет такой команды» (testTag `outline-mx-empty`).
- **FR-M4.** Выбор команды закрывает sheet; файловые выполняются сразу;
  строчные — по FR-T. Журнал: `ui.mx.open`, `ui.mx.command`
  (`id`, `target` — `narrow-focus`/`row`/`file`; строка/запрос НЕ логируются).
- **FR-M5.** Алиасы (ru) минимум: org-schedule — «запланировать,расписание»;
  org-deadline — «срок,дедлайн»; org-todo — «статус,пометить»;
  outline-hide-suball — «свернуть все»; org-show-suball — «развернуть все»;
  widen — «весь файл,расширить»; isearch-forward — «найти,поиск»;
  org-agenda-list — «повестка,агенда»; org-capture — «захват,заметка»;
  org-refile — «перенести»; org-set-property — «свойства»;
  org-narrow-to-subtree — «сузить,фокус»; org-cycle — «свернуть поддерево»;
  org-clock-in/out — «отсчёт,таймер»; org-match-sparse-tree — «фильтр».

### 5.2. Цель строчных команд (FR-T)

- **FR-T1.** При выборе строчной команды: если `narrowing.focus` активен —
  цель = переразрешённый фокус-заголовок (`resolveFocus`, как для подсветки
  строки), команда выполняется НЕМЕДЛЕННО (`target=narrow-focus`).
- **FR-T2.** Иначе — режим выбора: VM хранит `pendingCommandId: StateFlow<String?>`;
  сверху баннер (testTag `outline-mx-target-banner`): «<id>: тапните строку» +
  «Отмена» (`outline-mx-target-cancel`). Короткий тап по строке выполняет
  команду на её заголовке (меню НЕ открывается); долгий тап и остальные жесты
  — без изменений; после выполнения pending сбрасывается.
- **FR-T3.** «Отмена», системная «Назад» (приоритетнее снятия narrowing в
  backGuard) и выбор другой команды — сбрасывают pending. Журнал
  `ui.mx.cancel` (id).
- **FR-T4.** `org-narrow-to-subtree`: фокус уже на этом заголовке → no-op;
  иначе — установить фокус (не toggle). `org-cycle` — существующий
  `toggleFolding`. `widen` — `clearNarrowing` (нет сужения → no-op).
- **FR-T5.** `org-agenda-list`/`org-capture` — навигация через новые
  опциональные колбэки роута (`onOpenAgenda`, `onOpenCapture`); `null` —
  команда скрыта из списка (как `onOpenVersions` в S-035).

### 5.3. org-schedule / org-deadline (FR-P)

- **FR-P1.** `:core:editor` — чистый `PlanningEdit` (паттерн `ClockEngine`):
  `set(buffer, headlineStartLine, type: PlanningDate.Type, date: LocalDate)`
  и `remove(buffer, headlineStartLine, type)`; результат — sealed
  (`Success(buffer)`, `HeadlineMissing`, …). Правила: planning-строка —
  первая строка после заголовка, если она planning (`SCHEDULED:`/`DEADLINE:`/
  `CLOSED:`); есть тот же тип → замена даты (механика `PlanningDate`);
  есть другой тип → дописать в ту же строку; нет planning-строки → вставить
  новую сразу после заголовка. Формат метки — активная `<YYYY-MM-DD Day>`
  (день недели англ., как `ClockEngine.formatTimestamp`). `remove`: убрать
  keyword+timestamp; строка опустела → удалить строку. Прочий текст —
  байт-в-байт.
- **FR-P2.** App-слой: `PlanningRepository` + `MirrorPlanningRepository`
  (паттерн `MirrorTodoCycleRepository`: settings→mirror→freshness→parse→
  движок→ОДИН `save`); методы `set(relativePath, startLine, type, date)` /
  `remove(...)`; wiring `AppContainer` + factory VM.
- **FR-P3.** VM: `setPlanning(headline, type, date: LocalDate?)`
  (`null` — удалить) + `planningFailure: StateFlow<PlanningFailure?>`;
  успех → `ui.outline.planning` (`type`, `line`, `date`/`removed`) + `load()`;
  ошибки — баннер `outline-planning-error` (тексты: переиспользовать
  `clock_error_*` + `todo_error_not_found`-подобный).
- **FR-P4.** UI: выбор команды → (цель по FR-T) → `DatePickerDialog`
  (паттерн EditorScreen S-024 FR-D: `rememberDatePickerState`, начальная
  дата — существующая planning-дата заголовка или сегодня); если у заголовка
  уже есть дата этого типа — текстовая кнопка «Убрать дату»
  (`outline-planning-remove`). Строки диалога: `outline_schedule_title`
  («Запланировать (SCHEDULED)»), `outline_deadline_title` («Срок (DEADLINE)»),
  `outline_planning_remove` («Убрать дату»).

### 5.4. Панель «Найти» внизу (FR-F)

- **FR-F1.** Панель inplace-поиска (S-037 FR-S1…S6 — поведение БЕЗ изменений)
  рендерится ВНИЗУ контента: [список] → [панель «Найти» (если открыта)] →
  [полоса M-x]. Вход — прежний пункт ⋮-меню И новая команда
  `isearch-forward`. Теги/счётчик/подсветка — без изменений.

## 6. Нефункциональные требования

- **NFR-1.** Fuzzy-фильтрация списка из 16 команд — мгновенная (O(16·len));
  `FuzzyMatch` — чистая функция без выделения в горячем пути списка.
- **NFR-2.** `perf.outline.load/flatten` — в базе M44; новые полосы/панель —
  вне LazyColumn, на прокрутку не влияют.
- **NFR-3.** Один planning-запрос = одна запись файла (save-pipeline);
  reload существующим путём.

## 7. UX/UI требования

- Полоса M-x: 48 dp, `surfaceVariant`, «M-x» моноширинно (AppMono), подсказка
  «команды org-mode» (`bodySmall`, `onSurfaceVariant`).
- Sheet: поле сверху, список ~60% экрана, скролл; пункт: id моно + описание;
  текущий fuzzy-запрос подсвечивать в id НЕ обязательно (v1).
- Баннер режима выбора: `primaryContainer`, текст «<id>: тапните строку»,
  кнопка «Отмена»; висит поверх контента (под top bar), пока pending.
- Панель «Найти» — как в M44, но под списком; M-x-полоса — самый низ.
- Строки ресурсов (ru): `mx_bar_hint`, `mx_empty`, `mx_target_banner`
  («%1$s: тапните строку»), `mx_cancel`, описания 16 команд
  (`mx_desc_org_schedule` «Запланировать выполнение (SCHEDULED)» и т.д.),
  planning-строки (FR-P4).

## 8. Edge cases

| Ситуация | Поведение |
|---|---|
| Строчная команда, фокус narrowing есть, но не переразрешается (focusLost) | режим «тапни строку» (фокус игнорируется) |
| Pending-режим + тап по строке без детей для `org-cycle` | no-op команда (существующее поведение toggleFolding), pending сбрасывается |
| `org-schedule` на заголовок, у которого planning-строка содержит оба типа | заменяется только целевой тип, второй сохраняется (FR-P1) |
| DatePicker отменён пользователем | pending НЕ сбрасывается? — сбрасывается (команда отменена), журнал не пишется |
| Stale mirror / конфликт при planning-записи | баннер `outline-planning-error`, файл не пишем (как TODO/DONE) |
| `widen` без сужения | no-op (команда видна в списке) |
| Пустой документ (нет строк) | полоса M-x скрыта (FR-M1) |
| Back при активном pending | сначала сброс pending, затем снятие narrowing, затем выход (FR-T3) |
| Sheet открыт + поворот экрана | sheet/query — rememberSaveable (переживают конфигурацию) |
| `onOpenAgenda`/`onOpenCapture` = null | команды не показываются (FR-T5) |

## 9. Security / Privacy

Запросы палитры/поиска не логируются; planning-правки — только save-pipeline
(конфликт-детекция, freshness); новых разрешений нет.

## 10. Performance

Без новых метрик; флоу 40 + check-90 10/10 (журнал: новые `ui.mx.*`,
`ui.outline.planning` не должны ломать снапшот — check-90 проверяет
error/FATAL, не состав ui-событий).

## 11. Изменения в архитектуре

- **`:core:parser`:** `FuzzyMatch` — `score(text, query): Int?`
  (подпоследовательность + скоринг), `rank(candidates: List<T>, query,
  textOf: (T) -> Iterable<String>): List<T>` — чистые, JVM-тесты.
- **`:core:editor`:** `PlanningEdit` (+ переиспользование `PlanningDate`) —
  JVM-тесты.
- **`:app` новый пакет `feature/mx`:** `MxCommand` (id, kind HEADING/FILE,
  описание-ресурс, алиасы), `MxCommands.ALL` + `filter(query)` (использует
  FuzzyMatch), `MxBar`/`MxPaletteSheet` composables.
- **`:app` новый пакет `feature/planning`:** `PlanningRepository`/
  `MirrorPlanningRepository`/`PlanningFailure`/`PlanningOutcome`
  (паттерн feature/todo из T-204).
- **`OutlineViewModel`:** `pendingCommandId` + `setPendingCommand(id?)`,
  `setPlanning(headline, type, date?)`, `planningFailure`.
- **`OutlineScreen`:** полосы/баннер/панель-внизу/DatePicker/колбэки
  `onOpenAgenda`/`onOpenCapture` (роут→AppRoot, typed-навигация S-026);
  тап строки учитывает pending (FR-T2).
- ADR не требуется: паттерны существующие (0005/0009/0016/0019).

## 12. План реализации

1. **T-208** — ядро: `FuzzyMatch` (:core:parser) + `PlanningEdit`
   (:core:editor) + JVM-тесты.
2. **T-209** — M-x инфраструктура: панель, sheet, реестр 16 команд
   (org-schedule/org-deadline — записи реестра с заглушкой-переходом
   к FR-P4, реализация в T-210; если заглушка некомпильна — команды
   добавляются в T-210, реестр это позволяет), pending-режим + баннер +
   back, перенос панели «Найти» вниз, навигационные колбэки, журнал,
   строки, тесты (registry JVM, instrumented), Maestro-флоу `39a_mx_palette`.
3. **T-210** — planning: `MirrorPlanningRepository`, VM `setPlanning`/
   `planningFailure`, DatePickerDialog + «Убрать дату», регистрация
   org-schedule/org-deadline в палитре, баннер ошибок, тесты, Maestro-флоу
   `39b_mx_schedule` (или расширение 39a).
4. **T-211** — гейты: JVM, instrumented, Maestro 21–22/22, check-90, perf,
   деплой.

## 13. Критерии приёмки

- **AC-1.** Внизу outline (Loaded) — всегда полоса «M-x»; тап → sheet с
  16 командами; fuzzy по id и русским алиасам работает («sched»→org-schedule,
  «распис»→org-schedule, «свер»→hide-suball/cycle в порядке скора).
- **AC-2.** Файловые команды выполняются сразу; строчные — через фокус
  narrowing (если есть) или режим «тапни строку» с баннером и «Отмена»;
  «Назад» сбрасывает pending раньше narrowing.
- **AC-3.** `org-schedule`/`org-deadline`: установка/замена/удаление даты
  одним save-pipeline-запросом; planning-строка корректна (формат Org,
  день недели, оба типа в одной строке); повестка обновляется; ошибки —
  баннер.
- **AC-4.** Панель «Найти» — внизу, над полосой M-x; поведение S-037
  сохранено (счётчик/‹ ›/✕/подсветка).
- **AC-5.** Журнал: `ui.mx.open/command/cancel`, `ui.outline.planning`;
  запросы НЕ логируются.
- **AC-6.** JVM-сьют зелёный (новые: FuzzyMatch ≥8, PlanningEdit ≥10,
  registry/filter ≥5, VM planning ≥3); instrumented зелёный; Maestro
  **21–22/22** (новые 39a/39b, 38 без изменений — панель внизу не ломает
  его шаги), check-90 10/10; perf в базе M44.
- **AC-7.** Деплой debug-APK в папку тестирования (sha256 совпадает).
- **AC-8.** Подтверждение владельца: опыт «как в Emacs» — M-x открывает
  команды, fuzzy находит, org-schedule ставит дату.

## 14. Тест-кейсы

- **TC-1 (unit, parser):** `FuzzyMatch.score` — подпоследовательность
  («osch»→org-schedule), регистр, несоседние бонусы, не-подпоследовательность
  → null, ранжирование нескольких кандидатов, пустой query.
- **TC-2 (unit, editor):** `PlanningEdit.set` — вставка новой строки после
  заголовка; замена существующей даты; дописывание DEADLINE к строке с
  SCHEDULED; `remove` — одного из двух (строка сохраняется) и единственного
  (строка удаляется); байт-идентичность прочего; CRLF; HeadlineMissing.
- **TC-3 (unit, app):** `MxCommands.filter` — пустой запрос (все, порядок),
  «sched»→org-schedule первым, alias ru («повестка»→org-agenda-list),
  «неттакой»→пусто; состав = 16 (или минус отключённые навигационные).
- **TC-4 (VM):** `setPlanning` — успех → load + planningFailure=null +
  событие; Failed(X) → planningFailure=X; pending-цикл: set → back-сброс.
- **TC-5 (instrumented):** полоса видна в Loaded / скрыта в Error; тап →
  sheet; ввод «todo» → пункт org-todo; выбор строчной команды без фокуса →
  баннер → тап строки → команда выполнена (для org-todo — смена ключевика
  через fake repo); «Отмена» → баннер исчез; панель «Найти» рендерится
  НИЖЕ списка (порядок в дереве).
- **TC-6 (E2E 39a):** M-x → «hide» → outline-hide-suball → все свёрнуты;
  M-x → «isearch» → панель «Найти» внизу видна; M-x → «cycle» → баннер →
  тап «Заголовок один» → потомки скрыты.
- **TC-7 (E2E 39b):** M-x → «sched» → баннер → тап задачи → DatePicker →
  OK → строка содержит SCHEDULED; журнал/повестка — по ситуации флоу.

## 15. Зависимости

- Зависит от: S-037 (поиск/меню), S-024 (DatePicker/полоса), S-009/T-204
  (mirror-repo паттерн), S-012/S-017 (narrowing-фокус), S-021 (ключевики),
  S-026 (навигация), S-035 (автокоммит).
- Задачи: T-208 → T-209 → T-210 → T-211.

## 16. Open Questions

- OQ-S038-1: обобщение M-x на agenda/редактор — после опыта v1 (владелец
  решит по AC-8); реестр команд готовится так, чтобы команды можно было
  привязать к другим экранам позже (kind + опциональные доступности).
