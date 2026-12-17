# S-066: Editor-only Org-буфер — удаление Outline и редактируемая видимая проекция

- **ID:** S-066
- **Статус:** `accepted` 2026-12-12 вместе с [P-012](../proposals/P-012-unified-file-buffer.md)
  («принимаю p-012»). Реализация разрешена той же командой после ручного
  сжатия контекста; сжатие выполнено до создания этой спеки и продуктовых правок.
- **Milestone:** M87; этапы 0–5 — T-383…T-389. Спайк T-385 получил GO
  (R-REVIEW-IND круг 11, 0/0/0); [ADR-0027](../adr/0027-editor-only-visible-projection.md)
  `accepted` (ADR R-REVIEW-IND круг 2, 0/0/0), контракты T-386…T-389 созданы.
  T-386 (pure projection/compiler) закрыт — независимое ревью PASS 0/0/0 (круг 6);
  T-387 закрыт — dogfood владельца 2026-12-14 («t-387 ок»); следующая — T-388,
  гейт M87 — T-389.
- **Движок (R-ENGINE):** `нативно/Kotlin + существующий Rust-парсер`.
  Видимость, mapping и правки принадлежат приложению; структура разбирается
  существующим Rust-ядром. Запись идёт только через EditorBuffer и действующий
  save-pipeline; Emacs-sidecar сохраняет свою текущую семантическую роль.
- **Связано:** [ADR-0020](../adr/0020-windowed-editor.md),
  [S-005](S-005-basic-text-editing.md), [S-017](S-017-narrowing-in-editor.md),
  [S-029](S-029-windowed-editor.md), [S-036](S-036-outline-tab-folding.md),
  [S-040](S-040-startup-folding.md), [S-041](S-041-occur-and-buffer-list.md),
  [S-046](S-046-folding-persistence-el.md), [S-049](S-049-mx-unified-registry.md),
  [S-050](S-050-mx-parity.md), [S-060](S-060-unified-input-layer.md),
  [S-064](S-064-multiple-cursors.md), [S-065](S-065-occur-edit-mode.md).

## 1. Решение и цель

Файловый Outline как route, экран, read-only представление и отдельный режим
полностью удаляется. Любой `.org` открывается в существующем `Screen.Editor` /
`EditorRoute`; на путь существует один `EditorBuffer` и один владелец
dirty/undo/save. Второго файлового renderer, feature-toggle, legacy fallback и
Back-ступени «просмотр ↔ правка» нет.

Целевой редактор сохраняет возможности Org не отдельным списком, а проекцией
редактируемого буфера: folding, narrowing, sparse tree, ссылки и структурные
команды работают от текущего point. Удаление выполняется первым implementation-
пакетом, до parity и dogfood. Последующие пробелы устраняются fix-forward; при
дефекте или No-Go спайка Outline не восстанавливается.

## 2. Не-цели

1. Собственный editable `LazyColumn`, собственный `InputConnection`, selection
   handles или TalkBack-стек.
2. Неинъективный folding через `VisualTransformation` как продуктовое решение;
   raw-window вариант допустим только как falsification-control спайка.
3. Объединение старых Editor/Outline ViewModel в god-ViewModel, второй файловый
   write-path, терминальный Emacs UI или новые внешние зависимости.
4. Немедленный перенос всех возможностей внутри cutover-коммита: временные
   функциональные регрессии debug приняты, но не являются целевым результатом.
5. Удаление Agenda, `*Occur*`, `*Clocktable*`, поиска, версий и других
   специальных буферов. Editor-only относится только к представлению Org-файла.
6. Возобновление P-011/T-381/T-382 или оптимизация тапа удаляемого Outline.

## 3. Пользовательский контракт

- **FR-1. Единственный файловый экран.** Все входы из файлов, повестки, поиска,
  ссылок, occur и buffer drawer ведут в `Screen.Editor`. Target line/focus и
  one-shot narrowing сохраняются; навигация не пересоздаёт живой dirty-буфер.
  `Screen.Outline`, ✎, Outline keymap, двойной тап меню, long-press narrowing и
  pending-row отсутствуют уже после T-384.
- **FR-2. Обычный ввод.** Тап ставит нативный курсор, drag/long-press выполняют
  системное выделение, `RET` вставляет newline. Голые печатаемые символы,
  включая прежние outline `n`/`p`, всегда self-insert; движение — существующими
  Emacs-хордами. `C-x C-s` остаётся save-buffer.
- **FR-3. Структурная видимость.** В целевом состоянии `Tab` на заголовке —
  `org-cycle`, `Shift+Tab` — глобальный цикл; табличный и обычный редакторский
  контексты сохраняются. Foldable является любой заголовок с содержимым после
  его строки — включая лист без подзадач и последнюю задачу файла; скрывается
  `[startLine + 1, subtreeEndLine)`, сам заголовок остаётся видимым. Пустой
  заголовок без тела и детей не меняет видимость. Свёрнутый заголовок виден с
  decoration «…», не символом поля. При прокрутке decoration получает тот же
  viewport translation, что и текст, и обрезается вместе со своим заголовком.
  Folding/reveal/scroll не меняют bytes, dirty или undo-history.
- **FR-4. Narrowing и sparse.** Существующие narrow-to-subtree/widen остаются в
  редакторе; добавляются `C-x n s` / `C-x n w` и M-x. `org-match-sparse-tree`
  является visibility/folding проекцией того же буфера, а не новым списком.
  Навигация к скрытой цели делает явный reveal, не правку и не скрытый widen.
  В активном sparse `TAB` на видимом заголовке использует фактическую видимость
  subtree: скрытое тело раскрывается локально, повторный fold возвращает его
  sparse-видимость; query, соседние ветки и другие targeted reveals не меняются.
  То же правило действует после isearch/navigation reveal.
  `org-query` по явной команде передаёт MATCH через `outline/query` и применяет
  совпавшие заголовки к той же sparse-проекции, без списка/Outline. Движок читает
  mirror, поэтому dirty-буфер получает `editor_mx_save_first`; ответ применяется
  только к identity буфера, начавшего запрос, а поздний/несовпавший с текущими
  заголовками ответ отклоняется без смены проекции. Источник Emacs, пустой и
  truncated результат видны в диалоге; исходная проекция при ошибке сохраняется.
- **FR-5. Локальные Org-правки.** TODO, planning, properties, ID и clocking на
  заголовке под point используют текущий EditorBuffer и общую EditHistory. Одна
  логическая команда = один undo-шаг + dirty; диск меняется только явным
  `save-buffer`/`C-x C-s`. Immediate-save и file-backed запись поверх открытого
  dirty-буфера запрещены. Refile сохраняет существующую межфайловую семантику.
- **FR-6. Ссылки и команды.** `org-open-at-point` доступен через M-x/клавишу без
  замены нативного long-press. Структурные команды используют текущий point без
  второго целевого тапа. Реестр M-x и keymap имеют проверяемый паритет.
- **FR-7. Lifecycle.** Обычный Back оставляет dirty-буфер живым по действующим
  правилам; явный kill спрашивает сохранение. Folding/narrowing/sparse не
  добавляют Back-ступеней и не вызывают autosave при уходе. Mode line показывает
  `(Org)`, dirty, point, narrowing и редакторские действия, без переключателя
  представления.
- **FR-8. STARTUP/persistence.** `#+STARTUP` и существующее `.el`-хранилище
  folding применяются к проекции при открытии/clean reload. Ручные toggles не
  перекрываются каждым dirty-parse; reveal не затирает молча всю persisted-
  конфигурацию. Сужение между процессами по-прежнему не сохраняется.

## 4. Временный контракт первого cutover (T-384)

1. Outline UI/route/ViewModel/State, mirror-outline repository, pending-row,
   outline-only keymap/жесты/ресурсы и специфические тесты удаляются, а не
   прячутся за флагом. Все файловые входы одновременно переводятся на редактор.
2. Обязаны работать открытие всех навигационных входов, базовый ввод, системный
   selection/IME, dirty/undo/redo, явный save/conflict path, Back/kill и
   существующее narrowing. Сборка и все оставшиеся обязательные тесты зелёные.
3. Folding/sparse и ещё не перенесённые structural-команды получают явный
   временный отказ в M-x/журнале либо исключены из доступного keymap по
   инвентарю T-383. Отказ не меняет буфер/файл и не подменяется старым UI.
4. Удаление outline-тестов разрешено только вместе с удаляемой функциональностью.
   Editor characterization из T-383 нельзя удалять, ослаблять или помечать
   `@Ignore`; регрессии этих guards блокируют cutover.
5. Временные UI-пробелы фиксируются в T-384/HANDOFF и закрываются последующими
   задачами. Потеря данных, скрытая запись `.org`, красная сборка и маскировка
   красных тестов не входят в принятые регрессии.

## 5. Единая модель текста и проекции

- **FR-9. Источник истины.** Текст находится только в EditorBuffer. OrgDocument,
  FoldingState, parser cache и VisibleProjection — производные значения.
  Абсолютные point/mark/selection/MC используют LF-offset'ы источника; BOM,
  CRLF/LF, final newline и байты вне изменённого range сохраняются.
- **FR-10. VisibleProjection.** Чистая модель объединяет narrowing `[BEGV,EGV)`,
  folding/sparse и существующее visible-window. Она содержит buffer identity,
  editCount, упорядоченные source/visible runs, скрытые диапазоны и двусторонний
  mapping с явной affinity на стыках. Без folding/sparse поведение вырождается в
  текущий EditorWindow. Эфемерный TextFieldValue — только представление проекции.
- **FR-11. Версии.** IME callback несёт identity/editCount/projection version;
  поздний результат отбрасывается. View-only сдвиг окна не инвалидирует
  содержимое. OrgDocument привязан к editCount, parse идёт вне main,
  conflated/latest-wins; stale parse и stale selection не пишут в новую версию.
- **FR-12. Проекционные правки.** Вставка/замена внутри одного visible source-run
  компилируется в RangeEdit. Backspace/Delete/replace/неоднозначный IME-diff на
  fold joint или через несколько runs сначала делает reveal и оставляет буфер
  неизменным. Обычный projected-diff никогда не перескакивает скрытые байты.
- **FR-13. Явные скрытые диапазоны.** Удаление/перенос скрытого поддерева possible
  только явной Org-командой по свежему parse. Region/kill/copy используют
  canonical source range; включение скрытого текста и последующий point/reveal
  определяются тестами. Явные `org-cut/copy-subtree` публикуют тот же canonical
  kill в системный clipboard, чтобы следующий yank не импортировал старый внешний
  текст поверх свежего kill ring. Fold оставляет point на видимом заголовке.
- **FR-14. IME/selection/MC.** До fold/narrow/sparse завершается composing и
  выходит MC; скрытые активные MC-цели не создаются. Fan-out использует общий
  batch API и hidden-edit guard. Сдвиг проекции/окна при активной composition
  откладывается на файлах всех размеров; selection-only echo и restartInput не
  образуют циклов. Highlight остаётся identity VisualTransformation поверх
  уже видимого текста.
- **FR-15. Folding anchors.** FoldingKey(startLine, level) не переносится слепо
  между версиями. Anchors пересчитываются по edit deltas и проверяются по
  title/level; неоднозначный/затронутый узел раскрывается. Структурные команды
  ждут parse текущей версии; ошибка parser отклоняет только Org-операцию, обычный
  expanded-редактор остаётся доступным. Point movement не вызывает parse/flatten.

## 6. Навигация, буферы и occur

1. BufferRegistry не хранит Outline UI cache или `lastView=OUTLINE|EDITOR`;
   повторный вход восстанавливает point/window/narrowing единого EditorBuffer.
2. OccurNavigation больше не выбирает экран по `sourceView=OUTLINE`. Для открытого
   файла scan/apply использует текущий EditorBuffer и editCount; file-only
   snapshot поверх dirty-буфера не создаётся. Существующие narrowing и
   byte-exact/stale guards S-041/S-065 сохраняются.
3. M-x structural-команды имеют область EDITOR; pending-row диспетчер удаляется.
   Команды, ещё не реализованные после cutover, следуют §4.3 и не выполняют
   file-backed fallback. После переноса keymap↔registry проверяется тестом.

## 7. Обязательный спайк и выбор архитектуры

T-385 выполняется уже на editor-only дереве. Кандидат A — реальная projected
window в существующем windowed BasicTextField; кандидат B — только контроль
фальсификации; C запрещён §2. Спайк исследует локальные артефакты Compose
1.10.2/BOM 2026.01.01 и реальные IME/semantics, а не чужую версию исходников.

Минимальная матрица: onValueChange, getTextBefore/AfterCursor,
deleteSurroundingText(InCodePoints), setComposingText, setSelection, hardware
Backspace/Delete, handwriting, ACTION_SET_TEXT/SET_SELECTION; taps, drag/handles,
copy/cut/paste, TalkBack, Gboard и Unexpected Keyboard; emoji/combining/RTL;
fold joints, несколько runs, reveal, CRLF/BOM/EOF, пустой/полностью скрытый
документ; 400 КиБ и 1 МБ, включая giant folded subtree.

**Capability-уточнение владельца 2026-12-12:** настоящие Android composing
update/commit/cancel обязательны на Gboard (в спайке — Korean 두벌식). Unexpected
Keyboard 2.2.1 не публикует Android `composition` ни на обычных клавишах, ни на
Compose-key пути и отправляет `commitText`; для него обязательны real direct commit
и IME-internal Compose-key commit/cancel с exact source/hidden/caret assertions.
Отсутствие у этого IME Android composition не объявляется SKIP и не выдаётся за
composing session.

**Memory-уточнение владельца 2026-12-12, пересмотрено T-394 2026-12-17:**
retained heap и PSS измеряются после cold warmup в девяти одинаковых
stage-paired baseline→large циклах. Median paired retained heap delta ≤3×file;
для PSS на каждой стадии сохраняются несколько post-settle проб и все raw
positive/negative deltas, а бюджет — 4×file. PSS FAIL требует одновременно
median>budget и превышения минимум в 8 из 9 циклов; редкие emulator outliers
остаются опубликованным шумом. Heap и absolute leak assertions не ослабляются.
Continuous peaks обязательны как артефакты вместе с post-stage budget и leak
assertions, но отдельного transient peak limit это уточнение не создаёт.

**Go:** скрытые байты не меняются неоднозначными правками, composition/selection
не теряются, echo/restart-циклов нет, матрица и действующие latency/ANR/
autofill/memory-бюджеты зелёные. Только тогда primary пишет ADR и задачи
projection → integration/parity → полный гейт.

**No-Go:** нужны private Compose API, недетерминированный diff, теряется
composition/selection или возможен скрытый ввод. ADR не принимается, B/C не
подставляются автоматически. M87 блокируется для нового R-ARCH/решения владельца;
Outline и второй UI не восстанавливаются.

**Decision incomplete:** любой обязательный Editor guard, строка IME/a11y-матрицы
или обязательный бюджет в `SKIP`/`NOT-RUN` запрещает Go, ADR и задачи этапов 3–5.
Это не автоматический технический No-Go: сначала проверка выполняется в
исправном контуре. Для Go нужны фактические PASS, а не только задокументированная
причина пропуска.

## 8. Нефункциональные требования и защита данных

- Нет parse/flatten полного документа на движение point или keystroke; обычный
  ввод не ждёт parser. Проекция синхронно корректируется по edit deltas до
  latest-wins parse. Folding-only изменение не запускает parse неизменённого
  текста.
- Undo/redo document-wide; folding не является undo-операцией. После restore
  неоднозначные folds раскрываются. Save сериализует полный EditorBuffer через
  прежний CAS/conflict/recovery path.
- Autofill/semantics получают только видимое окно; действующий лимит окна и
  guard патологически длинной строки ADR-0020 сохраняются. Полный текст не
  отправляется в binder.
- Пользовательские `.org` не используются как расходный материал; тесты работают
  на fixtures/копиях. Приложение и проверки не удаляют внешние пользовательские
  файлы.

## 9. Acceptance criteria целевого M87

- **AC-1.** T-384 удаляет Outline первым implementation-пакетом; любой файл
  открывается в редакторе, fallback/✎/pending-row/Outline keymap отсутствуют.
- **AC-2.** Folding, narrowing, sparse, reveal, STARTUP/persistence, ссылки и
  structural-команды §3 работают в редакторе; временные пробелы cutover закрыты.
- **AC-3.** Typing/RET/tap/long-press/IME/a11y и Emacs keymap соответствуют FR-2…
  FR-7; голые `n`/`p` вставляются, MC и существующие поиск/replace/окна не
  регрессируют.
- **AC-4.** Локальные structural-правки дают dirty + один undo и сохраняются
  только явно; file-backed запись поверх dirty отсутствует.
- **AC-5.** Mapping/hidden-edit/Unicode/CRLF/BOM/EOF/narrowing/EGV/MC тесты
  зелёные; неоднозначный ввод не меняет скрытый текст, stale versions не пишут.
- **AC-6.** 400 КиБ/1 МБ проходят бюджеты без ANR/FATAL; полный JVM/connected/
  Maestro, check-90, visual light/dark/accessibility и R-REVIEW-IND зелёные.
- **AC-7.** Владелец на `home.org` подтверждает чтение, folding, навигацию,
  правку, undo и явное сохранение без Outline по Dogfood финального гейта.

## 10. Этапные тестовые ворота

1. **T-383:** полный инвентарь удаления и characterization-сводка; текущие
   editor JVM/Robolectric/instrumented guards и затронутые large-file проверки
   зелёные до projection. Новые/изменённые Maestro-флоу имеют трассировку R-TRACE.
2. **T-384:** unit всех затронутых модулей, профильные Robolectric/instrumented
   навигации/редактора/буферов/occur, точечные изменённые Maestro-флоу,
   `./scripts/check.sh`, visual light/dark, независимое ревью и debug-деплой.
3. **T-385:** red/green spike-matrix с реальными клавиатурами и large files,
   отчёт Go/No-Go с воспроизводимыми тестами/артефактами; продуктовый ADR только
   после Go. Спайк не возвращает Outline и не оставляет экспериментальный
   feature-toggle.
4. **Финальный гейт (последующая задача после спайка):** полный регресс, check-90,
   перф 400 КиБ/1 МБ, visual/a11y, ревью пакета, деплой и dogfood AC-7.

## 11. Open Questions

- **OQ-S066-1 — ввод в виртуальном конце документа** (найден в T-386). У двух
  существующих путей записи разная семантика — байты после правки различаются:
  `EditorBuffer.replaceRanges` (Emacs-паритет; общая запись MC/occur/M-x и все
  правки полевой проекции по ADR-0027 §5) сохраняет финальный перенос —
  `a\n` + `X` → `a\nX\n`; прежний оконный путь поля (`replaceWindowEdit…`)
  следует набранному тексту — `a\nX`, документ теряет финальный перенос.
  **Дефолт (безопасный):** семантика `replaceRanges` — скомпилированные правки
  идут только через неё, и сохранённый файл не теряет финальный перенос от
  ввода в конце. Пересмотр — T-387 по characterization T-383 и dogfood
  владельца; смена дефолта — правка компилятора, не спеки.
  **Следствие (ревью T-386):** при этом дефолте каждая вставка в виртуальный конец
  переписывает поле (дописывается финальный перенос), и composition, начатая в том же
  кадре, что и такая вставка, отбрасывается — прямой текст остаётся. Это осознанный
  остаток: буква ADR-0027 §4 («результат не зависит от тайминга наблюдателя») для
  этого тайминга не выполнена. Альтернатива — переписывать поле tentative-текстом с
  хвостом, с состоянием «поле показывало сырой текст» до конца сессии. Решение —
  вместе с дефолтом: T-387 (real IME) и dogfood.
  **Следствие 2 (ревью T-386, круг 6):** команда того же кадра, следующая за свернувшей
  переносы строк (CRLF или одиночный CR), stale: правка — принятый с круга 2 fail-closed
  предел; для selection-only команды выбранное выделение в кадре теряется (caret — на
  выделении последней правки), а при наблюдателе между командами сохраняется. Маппинг
  нормализующей команды с кругов 5–6 точен для любого смещения, поэтому альтернатива —
  вести selection-only команду через него. **Дефолт (безопасный):** stale, закреплено пином.
  Решение — вместе с дефолтом; T-387 проверяет, достижимы ли такие команды на реальном поле.
- **OQ-S066-2 — раскрытие на неоднозначном вводе при folding** (наблюдения O-3 и
  O-16 ревью T-386). Правила reveal консервативны: ввод на caret, который смена
  видимости поставила на границу свёрнутого диапазона, и правка, примыкающая к стыку
  видимых run'ов, раскрывают документ (или то, что называет `ProjectionRevealPolicy`) и
  отбрасывают команду — пользователь повторяет на видимом тексте. Composition на таком
  caret закрепляется, ничего не пишет и раскрывается на commit: набранное слово
  исчезает целиком. ADR-0027 §5 соблюден, oracle ведёт себя так же.
  **Дефолт (безопасный):** поведение oracle. Вариант «проверять неоднозначность на
  старте composition» (раскрыть после первого символа, а не после слова) — правка
  сессии, не спеки. Пересмотр — real IME в T-387 и dogfood T-388/T-389.
- **OQ-S066-3 — нижний отступ find-панели при внутреннем `ScrollState`**
  (найден в T-387, шаг 0). S-043 FR-5 (T-262, подтверждён владельцем в M60):
  каждый матч поиска — на 10% от верха, включая матч у конца документа; в
  legacy-поле это обеспечивал нижний отступ скроллируемого контента (≈ viewport −
  зазор, `MatchScrollPosition.bottomPadding`). ADR-0027 §2 требует внутренний
  `ScrollState` поля и запрещает внешний `verticalScroll`. На эмуляторе
  (Compose 1.10.2) измерено: отступ `decorator` статичен — viewport равен высоте
  поля минус отступы, скроллируемый контент — только текст, места после
  последней строки нет. **Варианты:** (A) визуальный хвост в output
  transformation (пустые строки после текста, пока открыта панель) — нужен зонд:
  OffsetMapping caret'а на EOF и layout-логика экрана; (B) принять регрессию:
  матч у конца документа с открытой панелью остаётся внизу области текста (clamp
  к maxValue), fix-forward отдельной задачей; (C) внешний `verticalScroll` —
  запрещён ADR, только новой редакцией ADR. **Дефолт (безопасный):** B на время
  переключения поля. Решение владельца — до гейта T-389 (Maestro-флоу T-262 и
  AC S-043).

- **OQ-S066-4 — direct suffix в terminal-команде composition при reveal** (найден
  на real Gboard Korean в T-387). После commit на visibility-clamped caret Space
  может быть частью того же candidate или прийти после наблюдателя. Public
  `InputTransformation` не сообщает, является ли чистая вставка в terminal candidate
  direct `commitText` или последним composing update. **Дефолт (безопасный):**
  bundled suffix отклоняется вместе с composition без source edit; suffix после
  reveal — новая live-команда и принимается на видимом caret. Это задокументированный
  предел observer-timing invariant, а не скрытая запись. Сохранять bundled suffix
  можно только после отдельного решения/доказанного provenance; не угадывать его
  по тексту. Core paired test и real IME публикуют оба исхода; dogfood/пересмотр —
  вместе с OQ-S066-2.

- **OQ-S066-5 — перезапуск сессии IME на каждую правку State-поля** (найден в
  dogfood T-393, 2026-12-14: «при быстрой печати пропадает половина символов»).
  State-поля Compose 1.10.2 после каждой правки текста от IME/клавиатуры вызывают
  `restartInput()` (`AndroidTextInputSession_androidKt`: `NotifyImeListener` →
  `if (editable) composeImm.restartInput()`); IME перезапускает сессию и теряет
  состояние композитора. На эмуляторе воспроизведено для аппаратных клавиш, которые
  переводит сам Gboard (한국어): из 6 клавиш доходит 1 — новый ключ IME заменяет
  прежнюю незавершённую композицию, и адаптер применяет замену как одну правку.
  Путь владельца (ЙЦУКЕН: `commitText` из IME, без композиции) на эмуляторе не
  воспроизводится; механизм для некомпозирующих коммитов — гипотеза до журнала
  круга 3 T-393 (`keys/cmds/stale/rewr`). **Дефолт (безопасный):** ввод не
  меняется, диагностическая сборка; фикс — после журнала и решения владельца
  (R-ARCH): свой `PlatformTextInputMethodRequest` без `restartInput` на правку
  (внутренние API Compose → ADR), возврат на legacy value-based поле (откат части
  ADR-0027) или только ускорение кадров (меньше окно гонки). Подробности и
  спайки — [T-393](../tasks/T-393-large-file-typing-keystroke-path.md), круг 3.
