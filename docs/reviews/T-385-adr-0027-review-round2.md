# ADR-0027 follow-up — независимое ревью, круг 2

- **Дата:** 2026-12-12
- **Роль:** R-REVIEW-IND
- **Объект:** документный diff ADR-0027, DECISIONS и контрактов T-386…T-389
- **Вердикт:** **ACCEPT**

| Класс | Количество |
|---|---:|
| blocker | 0 |
| major | 0 |
| minor | 0 |

Обязательных пробелов не найдено. Замечаний, требующих изменения документов перед принятием ADR, нет.

## Входы и границы ревью

Проверены ровно три заданных входа:

1. `docs/specs/S-066-editor-only-org-buffer.md`;
2. `docs/adr/0027-editor-only-visible-projection.md`;
3. `build/review-t385/adr-0027-round2.patch`.

HANDOFF, авторский отчёт, предыдущие ревью и другие файлы не использовались. Это ревью документов и исполняемости описанных в них проверок, а не прогон тестов или ревью production-кода.

## Проверка ключевых исправлений

### 1. Composition → MC-exit → visibility

**Покрытие достаточно.**

- ADR-0027 §4 задаёт обязательный порядок **finish composing → выйти из MC через существующий путь → применить visibility** для fold/narrow/sparse. Отложенный request не может обойти этот порядок.
- Там же запрещены скрытые активные MC-цели после применения проекции; visibility/MC-exit сами не создают source/dirty/undo edit, а следующий live key обязан дать ровно один разрешённый видимый source edit.
- T-387 AC-2 делает этот порядок обязательным для narrowing при активных MC/composition; AC-5 распространяет запрет скрытых активных целей на fold/narrow/sparse и требует общий batch API + hidden/stale guard для fan-out.
- T-388 AC-1 и AC-2 закрепляют тот же порядок соответственно для fold и sparse; AC-6 повторно запрещает скрытые активные цели. Проверки явно требуют composing+MC в вариантах observer-in-composition и same-frame.
- T-388 Dogfood п.6 содержит полный ручной сценарий: активные MC и composing → fold/narrow/sparse → terminal/MC-exit → отсутствие скрытых целей → один видимый source range при следующем вводе.
- T-389 обязательно перепроверяет composing+MC→fold/narrow/sparse без SKIP/NOT-RUN.

**Обязательный репродьюсер, который контракт делает красным:** начать composing при активном MC, запросить fold/narrow/sparse, завершить composition и применить отложенную проекцию. Любой скрытый активный курсор, fan-out в hidden range либо более одного source range на следующий live key нарушает именованные AC и mutation guard.

### 2. Canonical copy/kill и явные Org-операции над скрытым поддеревом

**Покрытие достаточно; ordinary и explicit hidden edits разведены.**

- ADR-0027 §5 определяет region от canonical absolute source range, а не от concatenation visible runs.
- Non-mutating copy через fold joint обязан вернуть весь canonical source range, включая скрытые source bytes, без decoration «…» и без изменения source, point, selection или folds. Paste в expanded target вставляет именно этот canonical текст.
- Ordinary kill/cut через hidden/cross-run joint сначала выполняет reveal+reject без source mutation; только explicit retry после reveal удаляет уже видимый canonical range. Таким образом ordinary edit не получает права неявно удалять скрытые байты.
- Удаление/перенос ещё скрытого поддерева разрешены только отдельной явной Org-командой по свежему parse текущей версии, через canonical subtree range и общий EditorBuffer/batch/undo/save path. Stale parse отклоняется.
- После delete задан переход point к ближайшему видимому parent/следующему surviving headline; после move target раскрывается и point следует за moved headline. Скрытые активные MC-цели запрещены и здесь.
- T-387 AC-3 требует exact source/clipboard/point oracle для copy/kill/retry/paste; T-388 AC-5 и блок проверок требуют stale-parse/point/reveal oracles для hidden subtree delete/move. Mutation controls обязаны делать опубликованные команды красными.

**Обязательные репродьюсеры:**

1. Copy selection через folded joint: clipboard обязан содержать hidden bytes, но не «…», а source/point/selection/folds обязаны остаться прежними.
2. Ordinary kill/cut того же диапазона: первая попытка обязана только раскрыть и отклонить edit без изменения source; retry после reveal обязан удалить ровно canonical range.
3. Explicit Org delete/move со stale parse: операция отклоняется. Со свежим parse: один batch/undo + dirty, диск неизменен до explicit save, point/reveal соответствуют ADR-0027 §5.

### 3. Именованные instrumented / real IME / memory gates

**Наборы названы полностью и включены в исполняемые class-list команды.**

- T-387 задаёт production instrumented `EditorStateProjectionTest`, `EditorStateProjectionImeTest` и `EditorStateProjectionMemoryTest`; все три полностью квалифицированными именами включены в `T387_STATE_GUARDS` и команду `:app:connectedDebugAndroidTest`.
- В тот же class-list включены существующие State/window/narrowing/touch/MC/mark/region guards. Это не описание будущих тестов без команды запуска.
- `EditorStateProjectionImeTest` обязан содержать fresh real Gboard Korean update/commit/cancel, Unexpected Keyboard direct + Compose-key commit/cancel, TalkBack и handwriting с exact source/hidden/caret assertions. Отсутствие Android composition у Unexpected Keyboard не подменяется SKIP и не выдаётся за composing session.
- T-387 AC-6 требует 400 КиБ и ≥1 МиБ, отсутствие FATAL/ANR/binder overflow, latency PASS и полный stage-paired memory protocol: после cold warmup пять paired циклов, median retained heap и PSS delta ≤3× file на каждом stage, signed raw deltas/spread, continuous before/peak/after/settled и leak/post-stage assertions.
- Превышение paired median прямо объявлено FAIL; mutation controls для paired median >3× обязаны делать команду красной. Отдельный выдуманный transient peak limit не вводится, что согласуется с S-066 и ADR-0027 §8.
- T-387 AC-7 и T-388 AC-7 запрещают обязательные SKIP/NOT-RUN и требуют XML/log для каждого AC. T-389 AC-1 повторяет этот запрет для финального гейта и требует фактические зелёные XML/log.
- T-388 имеет собственный полностью квалифицированный `T388_ORG_GUARDS` class-list, включая folding/sparse/structural/occur и связанные find/narrow/M-x/MC guards. T-389 дополнительно требует все spike/profile, real IME и обязательные named suites T-387/T-388.

Обязательный PASS зафиксирован как результат выполнения, а не как разрешение задокументировать пропуск.

### 4. Tab contexts и Dogfood T-387

**Контексты и ручная проверка не потеряны.**

- T-388 AC-1 различает headline/разрешённый Org context и сохраняет table/ordinary-editor bindings; Tab/Shift+Tab и M-x org-cycle/global cycle входят в acceptance.
- Блок проверок T-388 явно требует headline/table/plain Tab contexts, а mutation каждого guard обязан делать опубликованную команду красной.
- Decoration находится вне field, point остаётся на видимом заголовке, folding не меняет source/dirty/undo.
- Dogfood T-387 п.3 проверяет deferred window/narrowing reissue только после terminal+MC-exit и однократное применение; п.5 отдельно проверяет narrowing+search+MC на отсутствие невидимого ввода. Полный ручной composing+MC сценарий для всех visibility-операций дополнительно закреплён в T-388 Dogfood п.6.

### 5. Остальные инварианты S-066 / ADR-0027

Существенных противоречий или выпадений не найдено:

- единственный EditorBuffer, прежний save/CAS/conflict/recovery и document-wide undo; нет второго renderer, feature-toggle, fallback B/C/Outline или нового write-path;
- public State/InputTransformation/ScrollState, запрет private Compose API, reflection и собственного InputConnection;
- source/visible runs, LF-offsets, START/END affinity, reversed selection, BOM/CRLF/final newline и mutation-order/stale pre-guards;
- containing-run edits, reveal+reject для cross-run/joint/clamped-caret ambiguity и единый compiler для IME/hardware/semantics/clipboard/handwriting;
- deferred visibility при composition, observer-invariant direct prefix/cancel/commit и запрет partial edit;
- fail-closed chunked scrolling без коэрсинга caret к чужому window edge;
- только видимое окно для IME/autofill/semantics, без полного source в binder;
- latest-wins parse вне main, synchronous projection correction по edit deltas, folding anchors по deltas + title/level и раскрытие неоднозначных узлов;
- STARTUP/`.el` persistence, targeted reveal, structural parity, keymap↔M-x parity, explicit-save и существующая межфайловая семантика refile;
- сохранение memory/latency/ANR/autofill бюджетов и публикация raw/continuous memory artifacts.

## Последовательность этапов

Последовательность соответствует S-066:

1. **T-386 / этап 3:** pure projection/compiler и JVM/property/mutation guards; UI не подключён. Старт только после accepted ADR-0027 и закрытия T-385.
2. **T-387 / этап 4a:** State adapter в существующий Editor, window/narrowing/IME/selection/MC/save integration и named real-device gates. Folding UI явно отложен в T-388, а не скрыт feature-toggle.
3. **T-388 / этап 4b:** folding/sparse/reveal, STARTUP/persistence, ссылки, structural и occur/navigation parity, включая explicit hidden-subtree операции.
4. **T-389 / этап 5:** полный JVM/connected/Maestro/perf/visual/a11y регресс, независимое ревью пакета, debug deploy и владельческий Dogfood. M87 закрывается только после подтверждения владельца.

Записи `proposed` в ADR и DECISIONS согласованы с тем, что production-старт T-386 ещё заблокирован до принятия ADR. Данный ACCEPT снимает документальное препятствие к переводу ADR-0027 в `accepted`; он не закрывает T-386…T-389 или M87 и не заменяет их фактические тестовые гейты.
