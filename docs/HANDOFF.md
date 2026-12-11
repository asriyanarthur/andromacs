# HANDOFF — точка возобновления (2026-12-11; T-369 — ГЕЙТ M86 ПРОЙДЕН, деплой, ЖДЁТ DOGFOOD; T-375 ждёт dogfood; T-376 создана (todo); контур остановлен в конце блока)

> Новая сессия: прочитать этот файл, затем [STATE.md](STATE.md),
> [BACKLOG.md](BACKLOG.md). **Приоритет — dogfood M86**: владелец проверяет
> чек-лист [T-369](tasks/T-369-m86-gate.md) § Dogfood (7 пунктов + нюансы
> гейта) на сборке из [реестра](history/deployments.md); «принимаю» →
> закрытие M86 (архив + отчёт пакета — заготовка в T-369), дефекты dogfood —
> новые task-файлы. В BACKLOG — **T-376** (todo, вне milestone): chunked-scroll
> оконного редактора + рецентр окна после widen (старт — по слову владельца).
> **T-369 — гейт пройден 2026-12-11** (primary glm-5.4, 3 круга): флоу 111
> (occur-edit: abort, apply в файл ×2, apply в буфер, undo-пакет, буфер после
> сохранения); полный гейт на финальном коде `857a735`: check.sh SUCCESS
> (`:app` JVM 1582/0), connected 541/541 (1 environmental IME п.30 — рерун
> 108/108), Maestro 46/46 флоу, check-90 PASS, перф (docs/11), visual
> light/dark. Ревью пакета R-REVIEW-IND — 2 круга:
> [0/2/12](reviews/M86-S-065-review.md) →
> [0/1/5](reviews/M86-S-065-review-round2.md), закрыты (`68883c6`,
> `fb2efdc`); отложено — OQ-S065-4…7.
> **Наблюдение D-1 (не M86, предсуществующее):** после возврата из `*Occur*`
> в редактор поле не в фокусе при видимой клавиатуре — ввод не доходит до
> тапа по полю; то же при входе в редактор из outline. Исправление —
> отдельная задача слоя ввода (S-060/T-329); сообщено владельцу.
> **T-375 ЗАКРЫТ 2026-12-11** (код `d3c7ef0`): иконка icon3 + имя «Andromacs»;
> ждёт AC-4 — подтверждения внешнего вида
> ([T-375](tasks/T-375-app-icon-v3-andromacs-label.md)).
> **M85 ЗАКРЫТ** ([архив](history/milestones/M85.md)), T-373 «принимаю».
> Контур (оба AVD, adb, демоны Gradle) **остановлен** в конце рабочего блока
> (RAM-политика AGENTS.md); холодный старт — `scripts/avd.sh start`.
> Конфиг агентов: primary и architect/reviewer — glm-5.4 на Zhipu
> (`zhipuai-coding-plan`), architect steps 30; explore/general —
> deepseek-v4.1-flash на alibaba-token-plan; qwen исключён.

## Где мы

- **M84 (S-062) — keymap повестки:** `s`/`d` = org-agenda-schedule/deadline
  (планирование строки под point через существующий picker + save-pipeline),
  `RET` = org-agenda-open, `C-u RET` = org-narrow-to-subtree на point;
  M-x org-agenda-* исполняются сразу на point; pending-row команды без клавиш
  помечены `mxOnly`; паритет — полный перебор аккордов keymap с whitelist
  движений; журнал клавиша/M-x идентичен; справка «Клавиши повестки».
- **T-359 (дефект гейта, предсуществующий):** Rust-сканер читал только первый
  planning-ключ строки — DEADLINE поверх SCHEDULED терялся моделью. Фикс
  `parse_planning_all`; найдено авторским прогоном флоу 81 ДО гейта.
- **Решения primary 2026-12-10 (владелец делегировал, спать):** конфликт
  записи = поведение S-051 (refresh+журнал, без диалога) — ред. спеки FR-1,
  OQ-S062-2 (диалог — отдельная спека по решению владельца); occur-edit —
  отложен (отдельная спека после M84, P-006 §9.2).
- **Отложено (решение владельца после dogfood M84):** m-1 ревью (журнал
  отказа `ui.agenda.edit id=org-schedule/deadline` вместо вызванной
  org-agenda-* — amend контракта onSetPlanning); m-2(б) (баннер pending
  переживает C-u RET — паритет с меню); T-2 (асимметрия границ чтения/записи
  на malformed planning-строках — отдельная задача).
- Прежние отложенные M83 (ellipsis-класс D-3/D-4/D-8, drawer-семантика п.37,
  mark-навигация наблюдение 7) — без жалоб, остаются наблюдениями.
- **M85 (multiple-cursors, P-009/S-064/ADR-0025) — ЗАКРЫТ 2026-12-10**
  (dogfood п.1–7 + T-370/T-371/T-372 подтверждены): T-361…T-365,
  гейт 486/0 + Maestro 45/45, ревью 0/7/8 закрыто (`40ca4ff`) —
  [архив](history/milestones/M85.md).
- **M86 (occur-edit, S-065/ADR-0026) — ГЕЙТ ПРОЙДЕН 2026-12-11, ждёт
  dogfood:** T-366 `ad7002a`, T-367 `11c8ac5`, T-368 `d00779e`, гейт T-369
  (флоу 111, полнота connected 541, Maestro 46 флоу / 47 прогонов). Ревью
  пакета 2 круга: 0/2/12 → 0/1/5 — фиксы `68883c6` (резолв цели после
  сохранения, кодпоинтный DEL, `buffer_dirty`, mark за текстом, abort в
  полёте, точка после abort, `line_unsupported`, спаны dirty-строки, сдвиг
  курсора, `save_error` только для записи) и `fb2efdc` (N1 — сдвиг курсора
  при нескольких span'ах, KEEP_THEIRS, пара (row, col), точный диапазон
  mark, движения по кодпоинтам). Эталон — Emacs 31.1 `replace.el`.
- **T-375 (иконка icon3 + «Andromacs», вне milestone) — ЗАКРЫТ 2026-12-11,
  ждёт dogfood AC-4:** adaptive icon по SVG владельца `andromacs-icon3.svg`
  (робот с emacs-значком, 2 vector-слоя, safe-зона ⌀66dp), `app_name` =
  «Andromacs», `LauncherIconTest` (проводка, имя, NATIVE-рендер 15 проб,
  safe-зона); деплой — реестр. Заменяет T-374 (icon2, `412fcd0`). Правки
  (масштаб, monochrome) — по слову владельца.

## Следующие шаги (порядок)

1. **Dogfood M86 (ждёт владельца):** чек-лист
   [T-369](tasks/T-369-m86-gate.md) § Dogfood — 7 пунктов + нюансы гейта
   (сохранённый буфер, аппаратная клавиатура, emoji, `buffer_dirty`, фокус
   поля после возврата из `*Occur*`). «Принимаю» → архив
   `docs/history/milestones/M86.md` (заготовка отчёта пакета — в T-369),
   STATE/BACKLOG, milestone-строка M86 в таблице STATE (M81 → архив).
   Дефект dogfood — новый task-файл (R-TASK). После закрытия M86 активных
   задач нет — следующий milestone по слову владельца; кандидаты из ревью:
   OQ-S065-4…7, D-1 (фокус поля), OQ-S062-2.
2. Отложенные (по запросу): D7/N2/N3 T-373 (хвосты M85); OQ-S062-2,
   m-1/m-2(б)/T-2 ревью M84; наблюдения M83.
3. Инфраструктурные хвосты: GPLv3-разбор (до публичного релиза), подпись
   release-сборки; CI — «пока не надо» (владелец).
4. **T-375 dogfood (ждёт владельца):** иконка-робот и подпись «Andromacs» на
   устройстве — чек-лист в [T-375](tasks/T-375-app-icon-v3-andromacs-label.md)
   § Dogfood; «принимаю» → строка истории T-375 + правка строки STATE. Новый
   вариант SVG или monochrome — правка `ic_launcher_foreground.xml` и проб
   `LauncherIconTest` (координаты исходника переживают масштаб/сдвиг).
5. **T-376 (todo, вне milestone):** chunked-scroll + рецентр окна после widen
   — [T-376](tasks/T-376-chunked-scroll-windowed-editor.md); старт по слову
   владельца (после dogfood M86).

## Подводные камни (проверено этой сессией)

- **T-369 гейт — уроки:** (1) Ревьюер-субагент: первый запуск вернул текст
  «сдался» без единого чтения кода (проверено по сессии:
  `opencode api get /api/session/<id>/message` — 0 tool-call'ов); повтор с
  action-first брифом и патчами НА ДИСКЕ (`build/review-m86/*.patch` +
  индексы строк) сработал — отчёт субагента сверять с его сессией, не верить
  тексту. (2) Maestro: `tapOn: point` при открытой клавиатуре попадает в
  неё, а не в поле; `inputText` требует фокуса поля — тап по узлу (`id:
  editor-text` / текст узла); `takeScreenshot` — только относительный путь
  внутри папки вывода; `--only` матчит номер до первого `_` (`--only 00,zz`).
  (3) Regex-диалог occur предзаполнен (`lastOccurQuery`) — `eraseText` перед
  новым запросом. (4) Сборка «до фикса» для E2E red→green: `git stash -u` →
  `git revert --no-commit <fix>` → `:app:assembleDebug` → `git revert
  --abort` → `stash pop` (сверить хэш diff до/после). (5) Мутационный
  контроль: мутант с `false &&` теряет smart cast и НЕ компилируется —
  «red=[]» без проверки `BUILD FAILED`/XML ложен; всегда смотреть лог.
  (6) MediaStore: 32 одноимённых снимка в Pictures → «Failed to build
  unique file» (testing-flaky п.38; чистка в `connected-shard.sh`) —
  приложение не может удалить файлы прошлой установки. (7) Поле редактора
  не в фокусе после возврата с host-экрана (D-1): `adb shell input text` в
  редактор не вставляет (путь IME без served-соединения), `input keyevent` —
  вставляет; Maestro `inputText` работает после тапа по полю.

- **T-375 icon3 — уроки:** (1) SVG → VectorDrawable: `<use>` выписывается
  повторно; `clipPath` → `<clip-path>` первым ребёнком `<group>`; группы НЕ
  наследуют stroke/fill — атрибуты на каждом `<path>`; `rotate(a cx cy)` →
  `<group rotation pivot>`; у градиента только start/center/end (стоп 0.55 →
  0.5, расхождение ≤ 5/255). (2) Внешний `translate` исходника свёрнут во
  внешнюю группу: тест вычисляет точку SVG, попадающую в центр слоя, по
  pivot/translate/scale — пробы в координатах исходника переживают
  масштаб/сдвиг. (3) Проба тонкой полосы (контур 5 единиц) — по нормали
  кривой расчётом, не на глаз; порядок слоёв — парой проб («поверх» = зелёный
  поверх значка, «за» = градиент на месте конечности). (4) Метку launcher'а в
  Robolectric даёт `ApplicationInfo.loadLabel` — дешёвый тест `app_name`.
  (5) Мутационный скрипт: restore только в `finally`; собственные assert'ы
  скрипта — не про текст мутанта (комментарий в шапке vector упоминал
  clip-path → ложный отказ скрипта, мутант на минуту остался в файле).
- **T-374 иконка — уроки:** (1) **VectorDrawable: путь с градиентной
  заливкой + stroke рисует штрих градиентом заливки** (один SkPaint на
  заливку и штрих в `FullPath::draw` платформы; воспроизведено на API 34 —
  Robolectric NATIVE — и API 35 эмулятора) — не совмещать в одном `<path>`:
  кольцо = белый диск под градиентным диском. (2) Robolectric
  `@GraphicsMode(NATIVE)` рендерит vector-слои так же, как устройство, —
  дешёвый страж иконок (рендер 8 px/dp + точечные пробы в координатах
  исходника, ~4 с); aapt2 `pathData` не валидирует — битый путь падает только
  при inflate. (3) Adaptive icon: видима центральная зона 72dp из 108dp,
  гарантирована safe-зона ⌀66dp — artwork масштабируется в неё целиком
  (у T-374 край значка Android на 32.75dp), скруглённый квадрат исходника
  не воспроизводится (форму задаёт launcher). (4) `ApplicationInfo.roundIcon`
  нет в stubs API 36 — `ic_launcher_round` проверять разбором XML; в
  Robolectric `AdaptiveIconDrawable.foreground` — `BitmapDrawable`, не
  `VectorDrawable`. (5) **STATE.md — ровно 80 строк (лимит docs-lint):**
  следующее обновление начинается с уплотнения/слияния строк. (6) Деплой
  собирается из HEAD: в APK владельца попал непрогейтенный код M86 — состав
  сборки писать в строке реестра и сообщать владельцу.
- **T-368 occur-edit apply — уроки:** (1) порядок объявлений Kotlin для
  локальных функций: диспетчер палитры `runMxCommand` перенесён НИЖЕ
  локальных функций экрана (иначе `Unresolved reference`); новая локальная
  функция, зовущая `jumpAtPoint`, объявляется после неё. (2) Apply
  асинхронен (IO): в instrumented ждать ВЫХОДА режима
  (`waitUntil` индикатор пуст), а не только `waitForIdle`; в VM режим
  закрывается после того как экран получил новый снапшот
  (`awaitShown` — сравнение по ЗНАЧЕНИЮ: равный снапшот StateFlow не
  переиздаёт), иначе кадр с прежними текстами. (3) Одноразовый
  `notice` через StateFlow несёт токен (равные события различимы);
  экранные сообщения — `OccurMessage(id, …)`, таймер 3 с перезапускается.
  (4) Резолв цели: чистый буфер, загруженный с ДРУГОЙ ревизией зеркала,
  пакет не получает (идёт в файл) — иначе правки поверх устаревшего буфера
  уходят в файл через диалог конфликта. (5) Пакет в буфер = один
  `applyMxEdit` с минимальным span на строку: span всей строки слитой
  строки (T-373 partial) раскрывал бы скрытый хвост. (6) Maestro:
  `text` — полносовпадающий regex — в occur строка = текст снапшота, в
  outline та же строка с лидирующими отступами (`.*XYZ.*Текст…`);
  сообщение apply живёт 3 с — снимать `takeScreenshot` внутри флоу
  (`visual-sanity.sh` снимает только стартовый экран); в палитре
  `*Occur*` запрос «occur» оставляет 4 пункта квартета — фильтровать по
  полному id. (7) «`C-/` в редакторе» в спеках S-065/ADR-0026 — клавиша
  НЕ связана: undo = ↶ в строке статуса / M-x `undo`. (8) Maestro-флоу в
  `.maestro/` с префиксом `zz_` запускается точечно (`--only 00,zz`) и
  удаляется после прогона (не коммитить).
- **T-373 маркер EGV — уроки фикс-кругов:** (1) вставка на `lineStart(k)`
  сливается со строкой k (СЛЕДУЮЩЕЙ), не k−1 — фикстуры D3 дважды
  ошибались этим; слитая строка = строка за старым endExclusive. (2) mc
  DEL fake на колонке 0 слитой строки удаляет ПРЕДЫДУЩИЙ разделитель
  (склейка), не символ предыдущей строки. (3) пустое окно сужения
  `(start,start)` после delete-all: typing — граничная вставка, маркер
  канонизируется (`E′=B+lenLF`); пустота outer фиксируется ДО
  `keepNarrowingCoveringWindow` (рост маскирует пустоту, K1);
  `looksLikeFocusHeadline(empty)=true` (иначе undo/redo → ложный
  focusLost, N5). (4) ревьюер пишет отчёт в рабочее дерево — сборка
  во время ревью даёт `+dirty`-метку: собирать ДО запуска ревьюера
  или коммитить отчёт перед сборкой. (5) мутация `false &&` ломает
  smart-cast Kotlin — мутировать write/условие, не guard. (6) m4
  (remember-ключ endOffset) поведенчески не отличим на продуктовых
  путях (буфер меняется синхронно с маркером) — проверяемость
  синтетическим экран-кейсом (смена маркера при том же буфере).
  (7) no-span headline-правки слитой строки: внутристрочные (delta
  строк==0) сдвигают E, вставка/удаление строк вокруг — нет (D5);
  слитая строка МОЖЕТ начинаться с `*`/`|` (yank заголовка/таблицы).
- **T-372 тач-выделение при mark (3 фактора):** (1) очередь эхо IME (T-371
  D-C) поглощает пользовательскую тач-выборку, совпавшую с недавней
  программной (mark-регион/курсор пути) — тач на поле обязан чистить очередь
  (`awaitFirstDown`), программные записи наполняют её заново. (2) Compose
  BasicTextField НЕ стреляет `onValueChange` при неизменившемся диапазоне
  (long-press слова, уже выделенного регионом) — mark снимается на ЖЕСТЕ
  (тап/long-press, drag≤touchSlop) в Initial-pass observer, не через поле;
  скролл/fling (drag>slop) mark не трогает. (3) whole-file/narrowed
  `reportSelection` молчал (`if (!windowed) return`) — выборка не доходила до
  VM: mark переживал тач, mc-master не двигался (FR-6); репортить
  `onSelectionChanged(origin+start, origin+end)` при composition==null.
  Мутационная проверяемость: observer-onClearMark маскирует D-B в тестах
  mark-cleared — нужен mc-тап (fan-out от позиции тапа), чтобы D-B был red.
- **T-371 якорь движений с mark:** поле держит РЕГИОН, и
  `fieldValue.selection.start` — сторона mark, не курсор; движения обязаны
  якориться от стороны курсора (markState: mark==start → endExclusive).
  Симптом «застревает на первом шаге» = якорь от mark. Оконный publishPoint:
  region-запрос НЕ перезаписывать collapsed (StateFlow сливает значения).
  Эхо IME с mark: чередование collapsed/region требует очереди последних
  программных выборок, одного stale-слота мало.
- **T-367 live-состояние для обработчиков:** композиционная проекция
  (`collectAsState`/`rememberUpdatedState`) отстаёт при серии клавиш без
  рекомпозиции — вторая правка читала устаревшие тексты и теряла первую.
  Обработчики читают VM напрямую (`editStateLive = { viewModel.editState.value }`);
  проекция — только для рендера/эффектов.
- **T-367 обрезка newline — на ЦЕЛОМ коммите:** нормализатор дробит коммит
  посимвольно, `\n`→ENTER, но хвост после newline продолжил бы вставляться;
  перехват `KeyHostView.onRawCommit` вне окна модификаторов/префикса/панели.
- **T-367 диалог occur в instrumented:** живёт в outline/editor-маршрутах,
  не на экране *Occur* — замена снапшота в тестах через `registry.setOccur`
  (паттерн newOccurSnapshot_recomputesFind…), не `runOccur` с occur-экрана.
- **M85 dogfood п.7:** `C-x C-s` не связан (S-047 §3 фаза 2) — save кнопкой
  `editor-save`/M-x `save-buffer`; в mc режим переживает save (run-once).
- **occur-edit ядро (T-366):** guard planApply сверяет цель с
  SNAPSHOT-текстом, не с отредактированным (иначе повторный apply молча
  проходит); носитель цели — `EditorBuffer` (разделители/BOM), голый
  `List<String>` байтовую сохранность не выражает. `core:editor` теперь
  зависит от `core:parser` в main (OccurMatch/ContentSearch) — при правках
  графа модулей учитывать. Insert обрезается и по `\r` (иначе
  replaceRanges нормализует его в разделитель и ломает строки).

- **Колонка маркировки в point-max** (D-1): `point - lineStart` даёт
  len+1 при финальном newline (фантомной строки в Emacs нет); канон —
  clamp к длине строки (`pointColumn`). Тот же off-by-one жив в
  вертикальном движении EmacsMotion (S-047, предсуществующий) —
  наблюдение, отдельная задача по запросу владельца.
- **Регион для перф/визуала в оконном режиме:** plain DPAD снимает mark
  (S-059 onSelectionChanged), C-n клампится концом окна — регион
  edit-lines за окном ими не построить; mark-all по буферу с ровно N
  вхождениями — детерминированный путь (перф-проба EditorMultiCursorPerfTest).
- **Двойной hideKeyboard в флоу** (D-3): на тихом эмуляторе M81
  rebind-raise IME после закрытия палитры попадает в окно проверки
  Maestro → «Couldn't hide»; под нагрузкой шардов не успевал. Канон:
  Back #1 — hideKeyboard (ассерт), Back #2 — pressKey BACK без ассерта;
  IME гасится drawer'ом (п.21) или повторным hide при открытом IME.
- **performCyrillicChord в редакторе — no-op** (`view == null`, T-330):
  коммит-путь с окном модификаторов в instrumented — composeKeyInput
  CtrlLeft down/up + performTextInput (прецедент ClocktableScreenTest).
- **EXPECTED_TOTAL connected = raw @Test** (541 после T-369: 533 + 1
  перф-проба + 4 + 3 OccurScreenTest фикс-кругов; было 533 после T-368: 486 M85 +
  17 T-367 + 15 dogfood-фиксы + 8 T-373 + 1 синтетический m4 + 6 T-368):
  assume-skip
  rust-пробы входит в OK-счёт без точки; «дельта raw/прогон» прошлых
  гейтов — артефакт сверки raw на более позднем коммите, не потери.
- **mc remap в тестах:** point следует за СВОЕЙ правкой и сдвигается более
  ранними правками fan-out (master 3 + fake 0, вставка X → master 5, fake 1;
  не 4). Ожидания считать через все edits конец→начало; JVM-проба
  (EditorViewModelMcLargeBufferTest) ловит расхождение байт-в-байт.
- **transient-mark:** self-insert/C-j по АКТИВНОМУ mark-региону заменяет
  регион (канон delete-selection); сценарий §4.3 — сначала правка (mark'и
  сняты), потом C-j вставляет. Ожидание «C-j сразу после mark-all вставляет»
  — неверно.
- **modeline при сужении:** строка статуса кликабельна (semantics merge) —
  `editor-mc-modeline`/`editor-mark-modeline` читать `useUnmergedTree = true`.
- **visual mc на эмуляторе:** `adb shell input keycombination` (C-2 = 113 9,
  C-n = 113 42, C-S-c = 113 59 31, M-< = 57 59 55); `cmd uimode night yes/no`
  пересоздаёт activity → mc-выход по dispose — перед dark-снимком вход
  повторить. Артефакты: `build/visual-sanity/mc-t364/`.
- **Полнота connected выросла:** +10 instrumented mc (2 класса) — полный
  сьют 470 → 480; EXPECTED_TOTAL в `scripts/connected-shard.sh` обновить
  на гейте T-365 (паттерн T-354: страж полноты сверять по @Test).
- **Maestro умеет буквы повестки через `inputText`** (IME-коммит в
  KeyHostView.commitText → Keymap, T-328): `pressKey` букв по-прежнему нельзя
  (OQ-S053-4), но inputText — штатный путь простых клавиатур; флоу 81 это
  использует. C-u/аппаратные хорды — только instrumented.
- **Tap по item палитры в scratch-флоу — по тексту ОПИСАНИЯ** (уникален), не
  по id (testTag item в unmerged-дереве, Maestro его не видит) и не по id-тексту
  (совпадает с текстом поля ввода — тап уходит в поле).
- **Planning-строка с двумя ключами** — канон Org и write-пути PlanningEdit;
  парсер обязан читать все ключи (T-359). Регрессия видна как «запись успешна,
  повестка не изменилась» + `perf.index.file deadline=N` не растёт.
- **Отложенный onClick тапа (~300 мс):** между tapOn и буквой — ассерт строки
  (латентность Maestro); паттерн tap→ENTER флоу 80 эмпирически зелёный.
- **Мутационный контроль паритет-стражей:** пересечение `names ∩ registry`
  вакуумно для новых имён — классифицируй whitelist'ом движений (M-1 ревью).
- Прежние уроки (Maestro-шарды параллельно, --only включает 00, uimode-тоггл
  ломает adb-навигацию → scratch zz-флоу, waitUntil(Selected) не waitForIdle,
  мутационный контроль репродьюсеров) — в [testing-flaky.md](testing-flaky.md)
  и историях T-352/T-353/T-354.

## Машинные заметки

- `. scripts/env.sh` перед Gradle/adb/эмулятором. Эмулятор — только
  `scripts/avd.sh start` (headless); второй AVD — `AVD=andromacs_test2`.
- JVM: `./gradlew :app:testDebugUnitTest :core:keys:test :core:editor:test
  :core:emacs:test :core:parser:test`; Rust: `(cd rust/org-parser && cargo test)`.
- Полный гейт — `scripts/check.sh` + `scripts/connected-shard.sh`
  (полнота **541** = raw @Test; EXPECTED_TOTAL в скрипте; скрипт чистит
  снимки визуальных тестов — testing-flaky п.38) + Maestro шардингом ×2
  (46 флоу, 47 прогонов с 00; 110 TC-7, 111 TC-6 occur-edit).
- Instrumented точечно: `-Pandroid.testInstrumentationRunnerArguments.class=<FQCN>`;
  OccurScreenTest (66) + 11 editor-классов = 191 за ~4 м 20 с (T-368);
  тесты редактора — 12 классов, ключи
  только `pressKey` (OQ-056).
- Иконка/вектор-ресурсы: `./gradlew :app:testDebugUnitTest --tests
  com.example.andromacs.LauncherIconTest` (~4 с тёплый, 18 с холодный; 4 теста
  — проводка, имя, рендер, safe-зона) — рендер слоёв без
  эмулятора; visual sanity иконки — app info (`am start -a
  android.settings.APPLICATION_DETAILS_SETTINGS -d package:…`) + app drawer
  (свайп вверх с домашнего), артефакты `build/visual-sanity/icon-t37[45]/`.
- Деплой (R-DEPLOY): сборка ПОСЛЕ коммита → `cp` в
  `/Users/asriyanarthur/all/projects/2021-01-01 progs/` → sha256 → строка в
  [реестр](history/deployments.md) + dogfood-чек-лист в task-файле.
- Конец рабочего блока: `scripts/avd.sh stop` (оба AVD), `adb kill-server`,
  `./gradlew --stop` + kill демонов по jps (RAM-политика AGENTS.md).
- Отчётность: таблица последнего хода `scripts/turn-report.sh` (полная история
  `--history` — по запросу владельца); ntfy-пуш — строго последний tool-call
  хода (`~/.config/opencode/ntfy-attn.sh`).
- Эталон поведения P-009 — исходники magnars/multiple-cursors.el (master,
  сняты 2026-12-10): README, `mc-edit-lines.el`, `mc-mark-more.el`,
  `multiple-cursors-core.el`; копия во временной папке
  `/private/var/folders/ff/wygk2lmj7_j30q0d0l4qbd6w0000gn/T/opencode/mc-src/`
  (может быть очищена — перечитать с GitHub raw). Ключевые факты уже в §1
  пропозала; код пакета НЕ копировать (GPL, §8 P-009).