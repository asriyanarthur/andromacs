# Независимое ревью ADR-0027 и контрактов T-386…T-389

- **Задача:** T-385, ADR-ревью после спайка (R-REVIEW-IND)
- **Дата:** 2026-12-12
- **Вердикт:** **CHANGES REQUIRED**
- **Дефекты:** **blocker 0 / major 3 / minor 2**
- **Проверенные входы:** только S-066, ADR-0027 и `build/review-t385/adr-0027.patch`.
- **Метод:** статическое ревью документов; код не изменён, тесты не запускались. Ниже для каждого дефекта дан обязательный тест-репродьюсер/проверка исправления.

## Резюме

ADR правильно выбирает public `TextFieldState`/`ScrollState`, сохраняет `EditorBuffer` и действующий save-pipeline единственным write-path, запрещает Outline/B/C и private Compose API. В нём явно зафиксированы containing-run для non-empty edit, insertion affinity, observer-invariant composition, directional/stale selection guards, parser/folding anchors и stage-paired median memory protocol. T-386…T-389 образуют последовательность 3 → 4a → 4b → 5, а T-386 прямо запрещает production-старт до accepted ADR.

Принятию препятствуют три обязательных пробела: не зафиксирован lifecycle MC при visibility-изменениях, не определён canonical source-range контракт region/kill/copy и скрытых structural-правок, а опубликованные проверки этапов 4a/4b не доказывают выполнение всех объявленных instrumented/IME/performance AC.

## Major

### M1. Не зафиксированы обязательные выход из MC и запрет скрытых активных MC-целей перед fold/narrow/sparse

**Место:**

- ADR-0027, §4, строки 80–94: описан deferral composition, но отсутствует MC lifecycle.
- ADR-0027, Consequences, строки 160–162: MC только перечислен среди интеграционных функций, без safety-инварианта.
- T-387, AC-2/AC-5 (patch, строки 319–328): composition и существующий MC fan-out проверяются по отдельности, но не их взаимодействие с narrowing.
- T-388, AC-1/AC-2/AC-6 (patch, строки 414–427): fold/sparse не требуют завершения composition и выхода из MC перед сменой видимости.

**Почему дефект:** S-066 FR-14 (строки 129–134) обязательно требует до fold/narrow/sparse завершить composing и выйти из MC, не создавать скрытые активные MC-цели и применять fan-out через общий batch API с hidden-edit guard. Без этого инварианта интеграция может оставить вторичный курсор в скрываемом поддереве; следующий ввод способен изменить скрытые байты либо получить неоднозначный projected diff. Это safety-пробел, а не только недостающее пояснение.

**Исправление:**

1. В ADR добавить нормативный порядок `finish composing → exit MC через существующий путь → применить fold/narrow/sparse`; отложенный visibility request не должен оставлять активные скрытые MC-цели.
2. Указать, что MC fan-out использует только общий batch API и тот же hidden-edit/stale guard; fold/sparse сами не создают source/dirty/undo edit.
3. В T-387 добавить AC для narrowing при активном MC/composition, в T-388 — аналогичные AC для fold/sparse и последующего ввода; включить эти случаи в T-389 без SKIP.

**Тест-репродьюсер:** на fixture с `* A`, видимым заголовком и сворачиваемым `body A` создать два MC: один на заголовке, второй в `body A`; на Gboard начать Korean composing и запросить fold (отдельно narrow и sparse). После terminal transition composing должен завершиться по зафиксированной семантике, MC — выйти до применения visibility, скрытых активных целей не остаётся. Следующий live key обязан дать ровно один разрешённый видимый source edit; late candidate и любая скрытая цель отклоняются до source/dirty/undo mutation. Повторить с observer внутри composition и terminal same-frame conflation — edits обязаны совпасть.

### M2. Не определён S-066 FR-13 для canonical region/kill/copy и явных операций над скрытым поддеревом

**Место:**

- ADR-0027, §5, строки 96–107: определены обычные projected edits и общий guard для clipboard, но не canonical source range для region/kill/copy и не semantics скрытого содержимого при copy.
- ADR-0027, §7, строки 131–133: свежий parse для structural-команд есть, однако нет явного правила, что удаление/перенос скрытого поддерева доступны только отдельной Org-командой.
- T-387, AC-3 (patch, строки 321–323): copy/cut/paste упомянуты без hidden-range assertions.
- T-388, AC-5/AC-6 (patch, строки 423–427): перечислены локальные structural-команды, но нет hidden-subtree delete/move, canonical region/kill/copy и последующего point/reveal контракта.

**Почему дефект:** S-066 FR-13 (строки 125–128) прямо требует эти правила и тесты. Текущая формулировка «clipboard использует compiler/guards» недостаточна: copy не создаёт `RangeEdit`, поэтому из неё не следует, копируется ли только видимый текст или canonical source range со скрытым содержимым. Допустимы две несовместимые реализации, при этом kill/cut могут либо удалить скрытые байты вне явной Org-команды, либо потерять ожидаемый canonical диапазон.

**Исправление:**

1. В ADR явно записать, что region/kill/copy строятся от canonical absolute source range, а не от concatenation visible runs; определить тестами включение скрытого текста и point/reveal после операции.
2. Разграничить ordinary projected cut/kill, подпадающий под reveal+reject, и явную Org-команду удаления/переноса скрытого поддерева по свежему parse. Вторая должна идти через существующий `EditorBuffer`/batch/undo/save path.
3. Добавить соответствующие AC и instrumented/JVM tests в T-387/T-388; не оставлять выбор включения скрытого текста неформальным.

**Тест-репродьюсер:** свернуть `* A\nhidden child\n* B\n`, выделить видимый диапазон от заголовка A до заголовка B через fold joint и выполнить copy, затем paste в expanded scratch-fixture. Результат обязан байт-в-байт соответствовать выбранному canonical source-range контракту (включая зафиксированное решение о `hidden child`) и не содержать decoration «…». Повторить для kill/cut: ordinary cross-run edit сначала делает reveal+reject без source mutation; explicit Org delete/move по свежему parse выполняет ровно разрешённый canonical edit с одним undo-шагом и проверенным point/reveal. Stale parse должен отклонить Org-операцию.

### M3. Проверки T-387/T-388 не образуют исполняемый гейт для собственных обязательных AC

**Место:**

- T-387, AC-3/AC-6/AC-7 (patch, строки 321–332) требуют TalkBack, handwriting, real IME/State regressions, MC, 400 КиБ/≥1 МиБ и stage-paired memory. Однако connected-команда в «Проверки» (строки 336–343) перечисляет только четыре класса: `EditorScreenStateTest`, `EditorWindowedScrollTest`, `EditorWindowedNarrowedTest`, `EditorTouchSelectionTest`; перечисленные выше `EditorMultiCursor*Test` и новые профильные State tests не названы. Отдельной команды/точного suite для real Gboard/Unexpected Keyboard, TalkBack, handwriting и memory protocol нет.
- T-387, AC-6 (строки 329–330) требует лишь, чтобы latency и stage-paired memory были «обновлены», но не что бюджеты пройдены.
- T-388, AC-7 (строки 428–429) объявляет instrumented folding/sparse/structural tests зелёными, но блок «Проверки» (строки 433–438) содержит только JVM, `check.sh` и Maestro; явной connected-команды для новых instrumented tests нет.

**Почему дефект:** AC нельзя воспроизводимо закрыть по опубликованным командам. Промежуточный R-REVIEW-IND/debug deploy T-387 или T-388 может быть признан зелёным без выполнения обязательного guard. Формулировка «memory обновлены» допускает даже задокументированное превышение вместо PASS. Ссылка на полный гейт T-389 не устраняет дырку в ранних stage-гейтах.

**Исправление:**

1. В T-387 указать полный именованный connected/real-device suite (включая MC и все новые State/IME/a11y classes) либо однозначно сослаться на исполняемый скрипт с перечисленным составом. Зафиксировать real Gboard Korean update/commit/cancel и Unexpected Keyboard direct commit + IME-internal Compose-key commit/cancel с exact source/hidden/caret assertions; обязательные SKIP/NOT-RUN запрещены.
2. Заменить «latency и stage-paired memory обновлены» на проверяемый PASS: пять paired baseline→large циклов после cold warmup, median попарных retained heap и PSS deltas ≤3× размера файла на каждом stage, публикация signed raw deltas/spread/continuous samples и leak/post-stage assertions по ADR.
3. В T-388 добавить явный connectedDebugAndroidTest/полный профильный suite для folding/sparse/structural/navigation/occur cases и перечислить новые классы либо исполняемый shard script. Каждый AC должен иметь команду и ожидаемый артефакт.

**Тест-репродьюсер:** временно сломать по одному guard вне четырёх классов T-387 (например, hidden MC fan-out или Unexpected Keyboard exact-hidden assertion) и один instrumented folding/sparse guard T-388, затем запустить ровно опубликованные проверки. До исправления контракта нет гарантии, что эти guards вообще выбраны; после исправления каждый mutation control обязан сделать соответствующую команду красной, а восстановление guard — зелёной. Для performance AC добавить fixture/result set с paired median `>3× file size`: T-387 обязан FAIL, а не ограничиться публикацией обновлённых фактов.

## Minor

### m1. T-388 не фиксирует контекстную диспетчеризацию Tab/Shift+Tab

**Место:** T-388, AC-1 (patch, строки 414–415) безусловно связывает Tab/Shift+Tab с org-cycle/global cycle; S-066 FR-3 (строки 62–65) требует сохранить табличный и обычный редакторский контексты.

**Исправление:** дополнить AC: Org cycle выполняется на заголовке/в разрешённом Org-контексте, существующие table и ordinary-editor binding не перехватываются.

**Тест-репродьюсер:** прогнать Tab/Shift+Tab в трёх состояниях: на Org-заголовке, внутри таблицы и в обычном тексте. Первый случай выполняет заданный cycle; два других сохраняют прежнее поведение и не меняют folding.

### m2. Dogfood T-387 требует fold до задачи, которая подключает folding

**Место:** T-387, AC-5 (patch, строки 326–328) говорит «Folding пока только модель T-386; Org parity — T-388», но Dogfood пункт 3 (строки 352–355) требует во время composing выполнить fold/window.

**Исправление:** в T-387 оставить проверку deferred window/narrowing reissue, а пользовательский fold во время composition перенести в Dogfood/instrumented checks T-388.

**Тест-репродьюсер:** выполнить Dogfood T-387 строго сверху вниз на сборке, удовлетворяющей его AC-5: шаг с пользовательским fold невозможен до T-388. После исправления каждый шаг T-387 должен выполняться на его собственной сборке, а fold+composition — на сборке T-388.

## Что подтверждено без дефектов

- **Editor-only и write-path:** ADR §1/§2/Alternatives/Consequences сохраняет один `EditorBuffer`, существующий save/CAS/conflict/recovery, запрещает второй renderer/write-path, Outline, B/C, feature-toggle, reflection/private Compose API и собственный `InputConnection`.
- **Projected edits:** collapsed insertion на joint использует explicit affinity; non-empty delete/replace обязан находиться в одном containing run; cross-run/ambiguous/clamped-caret edit делает reveal+reject до source mutation.
- **Composition/stale:** observer-invariant base, committed direct prefix, atomic composing suffix, empty cancel, late-candidate rejection и pre-mutation consistency checks зафиксированы.
- **Selection/scrolling:** сохраняются reversed direction и оба endpoint, directional affinity, stale reissue guard, public field `ScrollState`, fail-closed outside-chunk behavior без coercion caret.
- **Структура:** latest-wins parse по `editCount`, отсутствие parse на point movement, синхронные edit-delta corrections, title/level folding-anchor validation и reveal неоднозначных узлов отражены в ADR и T-388.
- **Memory:** ADR §8 сохраняет пять paired циклов, canonical median ≤3× на каждом stage, signed raw PSS deltas, continuous samples, leak/post-stage assertions и не вводит отдельный transient peak limit.
- **Последовательность и production gate:** T-386 → T-387 → T-388 → T-389; T-386 и его «Точка возобновления» прямо разрешают старт только после accepted ADR-0027, последующие production-задачи зависят от предыдущих. DECISIONS оставляет решение `proposed` до ревью.

## Условие ACCEPT

ADR можно принять после закрытия **M1–M3** и обязательных пробелов S-066; minor m1–m2 следует исправить одновременно как точные уточнения контрактов. После правок нужен повторный независимый просмотр изменённых ADR/DECISIONS/T-386…T-389; production-старт до этого остаётся запрещён.
