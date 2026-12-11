# P-012: Editor-only — Org-структура в редактируемом буфере без Outline

- **Дата:** 2026-12-11; полностью переписано после решения владельца об отказе
  от Outline-представления.
- **Основание:** «почему не сделать чтобы только режим редактирования остался?»
  → «да, теперь правильное понимание. перепиши пропозалы с учетом полного
  отказа от outline».
- **Статус:** `accepted` 2026-12-12 — «принимаю p-012». Направление editor-only,
  write-policy и немедленное удаление Outline в первом implementation-этапе без
  legacy fallback приняты владельцем. Технический механизм folding подтверждается
  спайком до ADR и массовой реализации. Запрошенное владельцем ручное сжатие
  контекста выполнено. [S-066](../specs/S-066-editor-only-org-buffer.md) принята
  как формализация этого решения; созданы задачи этапов 0–2
  [T-383](../tasks/T-383-editor-only-inventory-characterization.md)…
  [T-385](../tasks/T-385-visible-projection-spike.md), M87 начат с инвентаря и
  characterization. Production-код до T-384 не меняется.
- **Принятая write-policy:** все **локальные** правки текущего Org-буфера —
  ввод, TODO, planning, properties, ID, clocking — становятся dirty, создают
  общий undo-шаг и сохраняются только явно (`save-buffer`/`C-x C-s`), как в Emacs.
  Immediate-save команд текущего буфера в целевой модели нет.
- **Связано:** [S-005](../specs/S-005-basic-text-editing.md),
  [S-017](../specs/S-017-narrowing-in-editor.md),
  [S-029](../specs/S-029-windowed-editor.md) / [ADR-0020](../adr/0020-windowed-editor.md),
  [S-030](../specs/S-030-org-faces-and-highlighting.md),
  [S-036](../specs/S-036-outline-tab-folding.md),
  [S-040](../specs/S-040-startup-folding.md),
  [S-041](../specs/S-041-occur-and-buffer-list.md),
  [S-046](../specs/S-046-folding-persistence-el.md),
  [S-049](../specs/S-049-mx-unified-registry.md),
  [S-050](../specs/S-050-mx-parity.md),
  [S-060](../specs/S-060-unified-input-layer.md),
  [S-064](../specs/S-064-multiple-cursors.md),
  [S-065](../specs/S-065-occur-edit-mode.md) / [ADR-0026](../adr/0026-occur-edit-batch-apply.md),
  [P-006](P-006-everything-is-a-buffer.md),
  [P-011](P-011-outline-immediate-point.md) (`cancelled`).
- **Движок (R-ENGINE):** `нативно/Kotlin + существующий Rust-парсер`.
  Редактирование и видимая проекция живут в приложении; Org-разбор остаётся в
  Rust; write-операции используют существующие EditorBuffer/save-pipeline и
  ADR-0023. Emacs остаётся обязательным семантическим движком своих операций
  (ADR-0024), но терминальный Emacs UI не встраивается.
- **Фактическая база:** код HEAD `c9752bf`; read-only разведка текущих
  Editor/Outline, спек и тестов.
- **Архитектура (R-ARCH, 2026-12-11):** рекомендован кандидат A — видимая
  проекция в существующем windowed BasicTextField, условно до Go/No-Go спайка.
  B допустим только как falsification-control, C отклонён. Первоначальная
  рекомендация отложенного удаления Outline **заменена решением владельца**:
  cutover и удаление выполняются сразу, далее — fix-forward.

## 1. Продуктовое решение

**Outline как экран, read-only представление и отдельный режим полностью
удаляется. Остаётся только редактируемый Org-буфер.**

Причина не в том, что folding или навигация не нужны, а в том, что они не требуют
отдельного режима. В Emacs `org-cycle`, narrowing и `org-sparse-tree` работают
непосредственно над редактируемым текстом. Именно эту модель выбираем мы.

Целевой результат:

- один файловый route — существующий `Screen.Editor`/`EditorRoute`; новый
  файловый route и второй renderer не создаются;
- один `EditorBuffer` на открытый путь, без параллельного `rawText`-снимка для UI;
- нет `Screen.Outline`, OutlineRoute, ✎, переключения представлений и Back-ступени
  между просмотром и правкой;
- нет отдельного Outline keymap, двойного тапа для меню строки, long-press для
  narrowing и pending-row ожидания команды;
- folding, narrowing, sparse tree и структурные команды работают с текущим point
  редактора и не меняют файл, пока команда действительно не редактирует текст;
- **cutover и удаление Outline идут первым implementation-этапом**, до полного
  parity. Временные функциональные регрессии в debug приняты владельцем; старого
  fallback-кода и отдельного post-dogfood удаления нет.

Первая редакция P-012 с двумя представлениями и сохранением Outline **отклонена
владельцем** и не является запасным целевым вариантом.

## 2. Что переносится из Outline в редактор

Удаляется экран, а не пользовательские возможности.

| Текущая возможность Outline | Целевое поведение в редакторе |
|---|---|
| Folding поддерева, «…» | `org-cycle` на заголовке под point; скрытие — только представление, dirty не меняется |
| Глобальная свёртка | `org-shifttab`, show-all/hide-suball через M-x |
| Narrowing | Существующий `org-narrow-to-subtree`/`widen` в редакторе; стандартные клавиши добавляются в общий C-x prefix |
| Sparse filter TODO/тегов | `org-match-sparse-tree` как visibility/folding проекция редактируемого буфера, не отдельный список |
| TODO/planning/properties/ID/clocking | Команда исполняется на заголовке под point; локальная правка буфера → dirty + один undo, явный save |
| Refile | Существующий редакторский flow на заголовке под point; его межфайловая семантика не расширяется этим пакетом |
| Ссылки | `org-open-at-point` через M-x/клавишу; нативный long-press выделения текста не заменяется |
| Pending tap для ID/refile/schedule | Удаляется: команда сразу использует текущий point, без второго целевого тапа |
| Тап→point | Нативный курсор BasicTextField; P-011 не нужен |
| Двойной тап→меню, long-press→narrowing | Удаляются вместе с Outline; команды доступны через M-x и Emacs-клавиши |
| Голые `n`/`p` для движения | Удаляются: печатаемые символы вставляются; движение — существующие `C-n`/`C-p` |
| STARTUP folding и `.el` persistence | Применяются к projection редактора при открытии и сохраняются тем же хранилищем |

До закрытия пакета состав этой таблицы должен быть закрыт реализацией и тестами.
Немедленное удаление может временно обогнать реализацию, но финальный результат
«Outline удалён, а sparse/folding/команды исчезли навсегда» неприемлем.

## 3. Пользовательский контракт

1. Из списка файлов, повестки, поиска, ссылок, occur и buffer drawer файл всегда
   открывается в одном редакторе. Целевая строка и намерение сужения сохраняются:
   открытие задачи может сразу применять существующее narrowing, обычный вход в
   файл остаётся полным.
2. Тап ставит курсор и позволяет системное выделение; `RET` вставляет newline.
   Печатаемые буквы всегда являются текстом, если не активен отдельный prefix/MC.
3. `Tab` контекстен, как в Org:
   - на заголовке — `org-cycle`;
   - в поддерживаемой Org-таблице — существующая table-семантика;
   - в остальном тексте — прежнее редакторское поведение.
   `Shift+Tab` — глобальный цикл видимости.
4. `C-x n s` / `C-x n w` — narrow-to-subtree / widen; существующий `C-x C-s`
   остаётся save-buffer. Все команды также доступны через M-x.
5. Свёрнутый заголовок остаётся видимым с «…». Folding, reveal и прокрутка не
   создают dirty и не вызывают save.
6. Локальные структурные правки используют текущий EditorBuffer и EditHistory.
   Нет file-backed записи поверх открытого dirty-буфера и нет автосохранения при
   folding/narrowing/уходе с экрана.
7. «Назад» и buffer kill сохраняют действующие правила редактора: dirty-буфер
   остаётся живым при обычном уходе, явный kill спрашивает сохранение. Ни folding,
   ни narrowing не добавляют отдельных Back-ступеней.
8. Status line показывает `(Org)`, dirty, point, narrowing и существующие редакторские
   действия. Элементов переключения в Outline нет.

## 4. Единая модель текста и видимости

```text
EditorBuffer (единственная рабочая копия; bytes/BOM/CRLF/LF/EOF)
       │
       ├─ absolute point / selection / mark / MC / undo / dirty / save
       │
       ├─ Rust OrgDocument — derived snapshot текущего editCount
       │
       └─ narrowing → folding/sparse visibility → visible projection → window
                                                        │
                                                        ▼
                                              существующий BasicTextField
```

### 4.1. Что является источником

- Текст только в `EditorBuffer`; `OrgDocument`, FoldingState и видимая проекция —
  производные данные.
- Parser-кэш и существующий mirror-cache остаются кэшами, а не вторым UI-снимком.
- Folding/narrowing/sparse никогда не сериализуются в `.org` как изменение текста.
- Все правки применяются к абсолютным координатам источника через существующие
  `replaceRange`/`replaceRanges` и оконные инварианты ADR-0020.
- Обычный ввод и все локальные команды проходят один `applySourceEdits`: dirty,
  один undo на логическую команду, без autosave и отдельного file-backed пути.
- Один per-path EditorViewModel/controller продолжает владеть dirty/undo/save;
  не создаётся второй god-ViewModel, объединяющий старый OutlineViewModel.

### 4.2. Projection и координаты

Нужна чистая, отдельно тестируемая `VisibleProjection` (имя уточнит спека),
объединяющая narrowing `[BEGV,EGV)`, folding/sparse и visible-window:

- версия/identity буфера, упорядоченные source/visible runs и скрытые диапазоны;
- двусторонний `visible↔absolute LF` mapping с явной affinity на стыках для point,
  selection, tap, поиска, replacement и оконного viewport;
- скрытый offset не прикрепляется к случайному видимому символу;
- при отсутствии folding/sparse проекция вырождается в существующее непрерывное
  `EditorWindow` без изменения поведения;
- ephemeral `TextFieldValue` поля — только представление проекции, не второй
  независимый документ;
- callback несёт `(bufferIdentity, editCount, projection)`; поздний результат от
  другого содержимого отбрасывается. View-only сдвиг окна сам по себе не
  инвалидирует содержимое.

Нельзя просто удалить подстроки из отображения и продолжать использовать прежние
локальные offset'ы. Mapping является частью модели, а не разрозненными поправками
в обработчиках тапа и IME. Подсветка продолжает использовать identity
VisualTransformation поверх уже видимого текста; folding через неинъективный
OffsetMapping не реализуется.

### 4.3. Правки около скрытого текста

- «…» — decoration поверх layout, **не символ поля**: оно не попадает в IME,
  selection, copy или файл.
- Вставка/замена внутри одного visible source-run → один `RangeEdit`; на стыке
  caret по умолчанию принадлежит видимой стороне согласно явной affinity.
- Backspace/Delete/replace/неоднозначный IME-diff, затрагивающий fold joint или
  несколько runs: **сначала reveal, буфер не менять**. Повторная команда уже
  редактирует видимый текст — безопасный аналог show-and-error, а не скрытое
  удаление байтов.
- Намеренное удаление/перенос скрытого поддерева — только явная Org-команда по
  свежему parse. Обычный projected-diff никогда не перепрыгивает через скрытые
  байты.
- Явные region/kill/copy операции используют canonical source range; включение
  скрытого текста, reveal и положение point после операции описываются отдельными
  тестами, а не получаются случайно из mapping.
- Fold команды оставляют point на видимом заголовке. Навигация/поиск к скрытой
  цели используют явный reveal, а не меняют текст.
- Point/mark/MC хранятся в absolute LF offsets. Fold/narrow/sparse сначала завершает
  composing и выходит из MC; скрытые активные MC-цели не создаются, невидимого
  ввода после смены видимости нет. Fan-out обычного ввода идёт через существующий
  batch API и тот же hidden-edit guard.

## 5. Технический спайк до выбора ADR

Логическая модель §4 фиксирована. **R-ARCH рекомендует кандидат A условно до
обязательного спайка.** Спайк выполняется отдельной задачей после принятия
proposal **на уже переведённом на editor-only дереве**: Outline к этому моменту
удалён первым этапом и не служит условием/точкой возврата спайка.

### Кандидат A — реальная projected window (рекомендуется после Go)

Поле получает только текст видимой проекции. `onValueChange` diff переводится
через VisibleProjection в source edit. Плюс — autofill/layout/semantics видят
только видимое окно, а обычный IME-ввод остаётся в координатах именно видимого
текста. Цена — новый projected-diff→RangeEdit компилятор и адаптация selection,
search, MC, scroll и оконного контроллера.

### Кандидат B — raw window + неинъективный OffsetMapping (только контроль)

R-ARCH не рекомендует B как решение: скрытые символы остаются в исходном
EditProcessor, original offsets внутри fold многозначны, а guards после
`onValueChange` не доказывают безопасность `deleteSurroundingText`, composing,
hardware Delete, selection и a11y. Возможны невидимая каретка и удаление скрытых
байтов.

B допустим только как короткий **falsification-control** в том же спайке: проверить,
действительно ли конкретный Compose ведёт себя небезопасно. Он не является fallback
после провала A и требует нового R-ARCH, если когда-либо предлагается снова.

### Кандидат C — собственный редактируемый LazyColumn/KeyHost (отклонён)

Occur-edit доказывает лишь ограниченный self-insert без полного composing/newline/
selection. Потребуются собственные InputConnection, selection handles/magnifier,
TalkBack, clipboard, межстроковые правки и MC — именно XL-риск ADR-0020 без
принципиального выигрыша над A. Не реализуется внутри этого пакета.

### Что проверяет спайк

1. **Точные локальные артефакты Compose 1.10.2 / BOM 2026.01.01:** разобрать
   CoreTextField, TextFieldDelegate, RecordingInputConnection и semantics modifier;
   не полагаться на другой `androidx-main`.
2. Координатное пространство `onValueChange`, `getTextBefore/AfterCursor`,
   `deleteSurroundingText*`, `setComposingText`, `setSelection`, hardware
   Backspace/Delete, handwriting и `ACTION_SET_TEXT/SET_SELECTION`; для B отдельно
   проверить, видит ли IME скрытый raw-text.
3. Для A — отклонение небезопасного коммита и восстановление старого значения без
   «залипшего» поля; reissue projection при вводе, selection-only echo и
   restartInput. Сдвиг окна/fold при активной composition откладывается на **всех**
   размерах файлов.
4. Taps, drag-selection/handles, copy/cut/paste, TalkBack, Gboard и Unexpected
   Keyboard, emoji/combining/RTL; TextLayoutResult стабильно соответствует visible
   offsets. Композиция существующих identity-highlight/find/replace слоёв не ломается.
5. Fold/unfold без изменения bytes/dirty; narrowing/EGV, CRLF/BOM/final newline,
   пустые и полностью скрытые документы; reveal при переходе к скрытому match.

### Go/No-Go

**Go:** вся матрица правок на стыках проходит, composing не теряется, скрытые байты
не изменяются, нет echo/restart-циклов; 400 КиБ и 1 МБ, включая один giant folded
subtree, проходят действующие латентность/ANR/autofill/memory-бюджеты.

**No-Go:** нужны private Compose API, недетерминированный diff, теряется
composition/selection либо возможен скрытый ввод. Тогда ADR не принимать и не
подменять A вариантами B/C; P-012 остаётся blocked для нового архитектурного
решения. **Outline при No-Go не восстанавливается**: продолжаем fix-forward в
editor-only дереве либо меняем архитектуру новым решением владельца.

Выбранный механизм и измерения фиксируются в новом ADR только после Go.

## 6. Обновление структуры при редактировании

- `OrgDocument` связывается с `editCount`; разбор выполняется вне main thread,
  conflated/latest-wins, а устаревший результат отбрасывается. На keystroke нет
  parse, полного `editableText()` или flatten.
- Обычный ввод не ждёт parser. Текущая проекция синхронно корректируется по edit
  deltas; повторный разбор обновляет заголовки и структурные границы.
- Существующий `FoldingKey(startLine, level)` нельзя слепо переносить между
  версиями текста. Нужны устойчивые folding-anchors по образцу OutlineFocus и/или
  пересчёт по edit deltas с проверкой title/level. При неоднозначности безопасно
  раскрыть затронутый узел, а не свернуть чужое поддерево.
- `org-cycle`, narrow и структурные команды ждут parse именно текущей версии;
  гонка даёт retry/cancel, не stale write. Ошибка parser оставляет доступным обычный
  expanded-редактор и отклоняет только Org-операцию.
- Движение point само по себе не вызывает parse/flatten. Изменение только folding
  не вызывает повторный parse неизменённого текста.
- `#+STARTUP` и persisted folding применяются при начальном открытии/clean reload,
  а не перекрывают ручные toggles после каждого dirty-parse. Reveal из поиска не
  перезаписывает незаметно всю persisted-конфигурацию; неоднозначный fold раскрывается.
- Undo/redo остаются document-wide. Folding не становится undo-операцией; после
  restore проблемные folds раскрываются. Save сериализует полный EditorBuffer через
  прежний CAS/conflict/recovery path.

## 7. Навигация, occur и немедленное удаление старого пути

1. Все `Screen.Outline(...)` входы сразу переводятся на редактор с target
   line/focus. One-shot replace-request остаётся one-shot и не пересоздаёт живой
   буфер.
2. `BufferRegistry` сразу теряет Outline UI cache и различие
   `lastView=OUTLINE|EDITOR`; файл всегда возвращается в редактор с сохранённым
   point/window/narrowing.
3. `OccurNavigation.sourceView` больше не выбирает другой экран. Для открытого
   файла scan/apply всегда использует текущий EditorBuffer и его editCount;
   file-only snapshot не создаётся поверх dirty-буфера.
4. M-x registry переносит outline-only команды в EDITOR; pending-row диспетчер
   удаляется, паритет keymap↔registry проверяется тестом.
5. **На первом implementation-этапе**, не дожидаясь parity/dogfood, удаляются
   `Screen.Outline`, OutlineRoute/Screen/ViewModel/State, mirror-outline repository,
   pending-row и outline-only жесты/тесты. Общие `OrgDocument`, `FoldingState` и
   `ListBuffer` удаляются только при отсутствии consumers.

Никакого пользовательского переключателя, unreachable legacy Outline или отдельного
post-dogfood cleanup-пакета нет. Дальше идём только fix-forward в editor-only.

## 8. Порядок реализации с немедленным удалением

### Этап 0 — спека и инвентаризация

- Принять editor-only спеку S-066 с матрицей §2, write-policy и безопасными
  edit-политиками.
- Составить исчерпывающий список Outline-команд, жестов, testTags, Maestro-флоу,
  навигационных входов и файловых репозиториев, чтобы удаление было полным.
- Зафиксировать characterization текущих editor narrowing/EGV, IME, selection, MC,
  undo/save/conflicts и 400k/1 МБ перед сменой projection.

### Этап 1 — cutover и удаление Outline первым коммитом/пакетом

- Перевести все файловые входы на `Screen.Editor`; удалить Outline UI, route,
  ViewModel/repository, keymap, pending-row и специфические тесты/флоу.
- Открытие файла, базовый ввод, dirty/undo/save и Back должны работать; отсутствующие
  на этом этапе folding/sparse/команды получают явные временные отказы/записи в
  плане, а не скрытый второй UI.
- Временные функциональные падения и недостатки debug приняты владельцем и
  исправляются следующими задачами. **Сборка и оставшиеся обязательные тесты перед
  коммитом остаются зелёными**; красные тесты не маскируются, пользовательские
  `.org` не используются как расходный материал.

### Этап 2 — спайк и ADR уже на editor-only дереве

- Проверить A по Go/No-Go §5; B использовать только как falsification-control.
- Зафиксировать VisibleProjection, folding anchors, hidden-edit policy, parser
  versioning и перф в ADR. При No-Go Outline не восстанавливается: нужен новый
  архитектурный круг, но дерево остаётся editor-only.

### Этап 3 — чистая projection и edit-compiler

- Реализовать VisibleProjection, source/visible runs, affinity и компилятор
  projected-diff→`RangeEdit` без UI.
- Property/round-trip тесты Unicode/CRLF/BOM/EGV, folded joints, несколько runs,
  stale identity/editCount и небезопасные правки.

### Этап 4 — интеграция и fix-forward до структурного паритета

- Подключить A к существующему windowed BasicTextField; реализовать folding/sparse,
  Tab/Shift-Tab, reveal, STARTUP/persistence и mapping find/replace/MC/окна.
- Перенести/проверить команды на point, narrow/widen, ссылки, TODO/planning/
  properties/ID/clocking и принятую dirty/undo/save-семантику; добавить Emacs-клавиши
  и M-x-паритет.
- Прогнать профильные IME/a11y/MC/window/perf-тесты и visual sanity. Падения и
  пробелы исправляются по тестам без восстановления Outline и без объединения
  старых ViewModel.

### Этап 5 — полный гейт и dogfood уже удалённого Outline

- Полный JVM/connected/Maestro, check-90, 400 КиБ/1 МБ, light/dark/accessibility,
  независимое ревью, деплой и dogfood владельца.
- Все найденные дефекты закрываются fix-forward. Отдельного удаления после dogfood
  не требуется: оно уже выполнено на этапе 1.

Оценка: **XL до результатов спайка**, но без затянутого двухрежимного перехода.
Основной риск — редактируемая folded projection с сохранением IME/selection/MC и
байтовых гарантий; временные UI-регрессии сознательно приняты, потеря данных — нет.

## 9. Обязательные инварианты

1. Только один редактируемый файловый экран и один EditorBuffer на путь; никакого
   Outline-представления или второго UI-текста **уже с этапа 1**, без legacy fallback.
2. `.org` остаётся источником правды на диске; открытый dirty-буфер — единственная
   рабочая версия в памяти.
3. Folding/narrowing/sparse/reveal не меняют bytes, dirty или undo-history.
4. Локальная логическая правка — один undo-шаг; запись только явная через
   save-pipeline, без autosave и записи по keystroke.
5. BOM, CRLF/LF, final newline и байты вне изменённого range сохраняются.
6. Ни одна неоднозначная правка не удаляет/меняет скрытый текст молча; stale
   selection/parse/IME не пишут в новую версию буфера.
7. Нет регресса IME/composition, системного selection/a11y, isearch/occur/replace,
   kill/yank, MC, оконного режима и narrowing/EGV.
8. Голые печатаемые символы остаются self-insert; `RET` — newline; нативный
   long-press не заменяется narrowing. Существующий `C-x C-s` не ломается.
9. Перф-бюджеты outline-open переносятся на открытие редактора с той же folding
   конфигурацией; нет parse/flatten на движение point и полного текста в binder.
10. Новых внешних зависимостей, терминального Emacs UI, собственного write-path и
    постоянного feature-toggle нет.

## 10. Риски

| Риск | Митигация |
|---|---|
| Неверный visible↔source mapping | Чистая ProjectionMap, property/round-trip/edit-тесты, spike до ADR |
| Скрытое удаление через IME/Backspace | Reveal+reject для неоднозначной правки; real-render тесты обеих клавиатур |
| Non-identity VisualTransformation ломает Compose | B — только falsification-control, не решение; при No-Go A пакет блокируется, B/C не подставляются автоматически |
| Stale folding после набора/удаления заголовка | editCount + anchors/edit deltas; неоднозначный узел раскрывается, stale fold запрещён |
| Просадка больших файлов | Projection+window, latest-wins parse вне main; 400k/1 МБ после немедленного удаления, до закрытия пакета |
| Конфликт find/replace/MC с новыми offsets | Все слои используют одну ProjectionMap; никаких локальных поправок в отдельных обработчиках |
| Временная потеря возможностей при немедленном удалении | Принято владельцем для debug; матрица §2 закрывается fix-forward до финальной приёмки |
| Под видом «падать — починим» ослабить данные/тесты | Недопустимо: build и оставшиеся тесты зелёные, скрытая запись/потеря данных запрещены, временные отказы явные |

## 11. Приёмка целевого пакета

- **AC-1.** `Screen.Outline`, ✎, Outline keymap/pending gestures и отдельный
  Outline UI удалены **первым implementation-пакетом**; с того же cutover любой
  файл открывается сразу в редактируемом Org-буфере, fallback отсутствует.
- **AC-2.** Folding, narrowing, sparse tree, reveal, STARTUP/persistence и все
  структурные команды из §2 работают в редакторе без переключения режима.
- **AC-3.** Тап/typing/RET/long-press selection и Emacs keymap соответствуют §3;
  голые `n`/`p` вставляются, P-011 не требуется.
- **AC-4.** TODO/planning/properties/ID/clocking меняют общий буфер как dirty,
  дают один undo и сохраняются только явно; file-backed запись поверх dirty
  отсутствует.
- **AC-5.** Все mapping/hidden-edit/Unicode/CRLF/BOM/EOF/narrowing/EGV/MC тесты
  зелёные; скрытый текст не изменяется неоднозначным вводом.
- **AC-6.** 400k/1 МБ проходят принятые перф-бюджеты без ANR/FATAL; полный
  регресс, check-90, visual light/dark и независимое ревью зелёные.
- **AC-7.** Владелец на `home.org` подтверждает чтение, folding, навигацию, правку,
  undo и явное сохранение без Outline.

## 12. P-011 и соседние задачи

[P-011](P-011-outline-immediate-point.md), T-381 и T-382 переведены в `cancelled`.
Оптимизация двойного тапа относится только к удаляемому Outline и не является
зависимостью P-012. Код, S-061 NFR-3/TC-7, тесты, ревью и деплой по ней не
выполнялись.

До первого cutover существующая пауза остаётся известным ограничением; после
этапа 1 она исчезает вместе с Outline-кодом. Это осознанный выбор против работы
над удаляемым UI. Автоматически возобновлять P-011 не нужно.

Agenda, `*Occur*`, `*Clocktable*`, поиск и просмотр версий остаются отдельными
специальными буферами; «editor-only» здесь означает отказ именно от файлового
Outline, а не удаление всех остальных экранов приложения.

## 13. Альтернативы

- **Сохранить Outline как второе представление** — отклонено владельцем; не
  возвращается как скрытый fallback целевой архитектуры.
- **Отложить удаление до parity/dogfood** — отменено владельцем: Outline удаляется
  первым этапом, далее fix-forward.
- **Оставить редактор без переноса folding/sparse/команд в финале** — отклонено;
  временные пробелы между немедленным удалением и fix-forward не являются целевым
  отказом от функциональности.
- **Косметически скрыть строки без полного offset mapping** — запрещено: риск
  неправильного курсора и скрытой деструктивной правки.
- **Сразу писать собственный LazyColumn-редактор** — отклонено; только новый
  proposal и R-ARCH после No-Go A, без автоматической подмены B/C.
- **Терминальный Emacs** — не решает нативный Android UX и создаёт отдельный
  write/UI-путь; не входит.

## 14. Следующий шаг

Принятие и запрошенное сжатие контекста завершены. Primary создал S-066 и
task-контракты этапов 0–2: инвентаризация/characterization, **немедленный
cutover/удаление Outline** и спайк на editor-only дереве. T-383 закрыт с
независимым ревью PASS; текущая задача — T-384, затем T-385. ADR и задачи этапов 3–5
оформляются по результатам спайка; дополнительное принятие этой редакции не
требуется.
