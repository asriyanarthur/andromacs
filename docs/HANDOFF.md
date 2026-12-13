# HANDOFF — точка возобновления (2026-12-13; **T-387 in-progress: итерация 1 закрыта — адаптер `StateVisibleProjectionAdapter`, хост VM, `onProjectionEdit` + JVM-тесты (`b52e1e1f`, `477157f4`); шаг 0 итерации 2 закрыт — зонды на эмуляторе `EditorStateProjectionTest` 8/8, мутации C01–C04 4/4 (`3d509784`); production-поле НЕ переключено; продолжать с переключения `EditorScreen.kt` (точки — в плане интеграции T-387); открыт OQ-S066-3 (нижний отступ find-панели, дефолт B — за владельцем до гейта T-389); T-386 закрыт; фоновых субагентов нет; **лимит ревью — не более 5 кругов на задачу (docs/15 R-REVIEW-IND)**; M87 активен (T-387, T-388, T-389); последний APK — T-384 `5e1974a` ([реестр](history/deployments.md)); `:app:testDebugUnitTest` 1391/1391, `:core:editor:test` 647/647, `check.sh` SUCCESS, мутации JVM 12/12; контур AVD остановлен в конце блока, демоны Gradle/Kotlin тёплые, free ~73%; R-DEBT = 0; Outline/B/C НЕ восстанавливать)

> Новая сессия: прочитать этот файл, затем [STATE.md](STATE.md),
> [BACKLOG.md](BACKLOG.md). **Активен M87. T-387 in-progress: итерация 1 закрыта
> (`StateVisibleProjectionAdapter` + `EditorProjectionHost` + `EditorViewModel.onProjectionEdit`,
> JVM 1391/1391 и 647/647, `check.sh` SUCCESS, мутации 12/12); шаг 0 итерации 2 закрыт —
> зонды на эмулятере `EditorStateProjectionTest` 8/8, мутации C01–C04 4/4 (`3d509784`).
> Поле `EditorScreen` ещё на legacy `TextFieldValue` — приложение для пользователя не
> изменилось. Продолжать с переключения `EditorScreen.kt` — точки и результаты зондов в
> плане интеграции [T-387](tasks/T-387-editor-state-projection-integration.md). За
> владельцем — OQ-S066-3 (отступ `decorator` статичен: нижний отступ find-панели S-043
> FR-5 не воспроизводится; дефолт B — clamp к концу).**
> Фоновых субагентов нет. Перед работой всё равно проверить живые
> сессии этого репозитория: `opencode api get '/api/session?limit=10'` — основная сессия
> (`agent: build`) с дочерним `reviewer`, который ещё работает (без `outcome`), жива.
> Поле `outcome` основной сессии: `failed` — умерла по ошибке, по ней продолжать нельзя;
> `succeeded` — ход закончен.
> **T-387 итерация 1 — что сделано (2026-12-13):** core: сессия открывается на счётчике
> правок буфера (`initialEditCount`), `ApplySourceEdit` несёт `selectionBefore`
> (`b52e1e1f`). app: адаптер поля (public `TextFieldState` + `ScrollState` + сессия;
> `inputTransformation` → `requestLive`, `sync()` — наблюдатель, `syncVm()` — rebase/окно,
> фильтр эха IME, fan-out MC + rebase), хост реальной VM, `onProjectionEdit` — точный
> write-path (`replaceRanges`, один undo-шаг) (`477157f4`). Новые JVM-классы 18+16+11+4.
> **Шаг 0 итерации 2 (зонды, `3d509784`):** composition tentative, публично завершается
> нулевой `replace`; `setSelection`/`SetText` идут через `InputTransformation`;
> отступ `decorator` статичен (viewport = поле − отступы) → OQ-S066-3.
> **T-386 ЗАКРЫТ (`done`, 2026-12-13):** чистые `VisibleProjection`, projected-edit compiler и
> `ProjectedEditSession` (`core/editor`, pure JVM); production Editor не подключён. Шесть
> кругов: ревью круга 1 — NO-GO 0/3/6 ([отчёт](reviews/T-386-visible-projection-core-review.md));
> круги 2–5 — PASS с minor (0/0/5, 0/0/2, 0/0/1, 0/0/1); круг 6 — PASS 0/0/0
> ([отчёт](reviews/T-386-visible-projection-core-review-round6.md)). Код — `5c48c7aa`; после
> ревью — только тест-пин предела и комментарий (`f4627d46`). **За владельцем
> ([OQ-S066-1](OPEN-QUESTIONS.md); проверка на устройстве — T-387):** семантика ввода в
> виртуальном конце документа и два её следствия — composition, начатая в том же кадре, что
> и вставка в виртуальный конец, отбрасывается; selection-only команда после свернувшей
> переносы строк команды того же кадра stale. Открыт [OQ-S066-2](OPEN-QUESTIONS.md) (ввод на
> клампнутом caret при folding). Правила кругов 2–6, 19 отличий от oracle, мутационный
> контроль и вход для T-387 — [T-386](tasks/T-386-visible-projection-core.md).
> Вход T-387 из T-386 — разделы «Вход из T-386» и «План интеграции» контракта
> [T-387](tasks/T-387-editor-state-projection-integration.md).
> **Столкновение сессий (20:27–20:43, разобрано, ничего не потеряно):** прежняя
> основная сессия `ses_d95254…` проснулась на завершение своего фонового ревьюера и
> ~7 минут вела тот же круг фиксов параллельно с `ses_d94c4d…`. Обе остановились,
> прежняя забрала свои правки патчами (`build/t386-concurrent-sessions/README.md`,
> `REPLY.md`), её вклад переиспользован в `e907254f`; с тех пор работает одна сессия.
> Урок — «Подводные камни», T-386 круг 2.

> **T-385 ЗАКРЫТ:** кандидат A на public `BasicTextField(TextFieldState,
> scrollState=…)` получил GO. Полный набор **122/122**, editor guards **134/134**,
> core **481/481**, app JVM **1346/1346**, `check.sh`, Maestro 00/90 и standalone
> check-90 зелёные. Реальные Gboard Korean composing update/commit/cancel, UK
> commit-only Compose/cancel, TalkBack и handwriting выполнены; 400 КиБ/≥1 МиБ
> exact save и stage-paired memory зелёные. Независимые вердикты:
> [спайк GO R11 0/0/0](reviews/T-385-visible-projection-review-round11.md),
> [ADR ACCEPT R2 0/0/0](reviews/T-385-adr-0027-review-round2.md).
> Test-only код — `c71db147`; [ADR-0027](adr/0027-editor-only-visible-projection.md),
> DECISIONS, S-066 и контракты T-386…T-389 — `cc82885d`. Полный отчёт —
> [T-385](tasks/T-385-visible-projection-spike.md). Production/APK не менялись.
> **T-383 ЗАКРЫТ (`1bd5c41`):** инвентарь T-383 A–E, S-066 и контракты
> T-384/T-385, 1 МБ characterization; check.sh SUCCESS, core 481/481, app JVM
> 1612/1612, connected 126/126. Ревью 0/2/2 → PASS 0/0/0:
> [круг 1](reviews/S-066-stage0-review.md), [круг 2](reviews/S-066-stage0-review-round2.md).
> Environmental: короткий timeout → пустой failure/Process crashed на первом
> connected тесте, холодный AVD-restart по testing-flaky п.27 дал 126/126.
> Production и APK в T-383 не менялись; эмулятор/Gradle оставлены тёплыми для T-384.
> **T-384 CUTOVER РЕАЛИЗОВАН (`5e1974a`, APK в реестре):** Screen.Outline/
> Outline UI/VM/keymap/pending-row/✎ удалены; все файловые входы → Editor.
> Shared OrgDocumentRepository и NarrowingSession перенесены; BufferRegistry без
> Outline cache/lastView; Occur всегда возвращает Editor на exact match. Пять
> visibility/query команд пока дают explicit refusal без изменений — это временный
> принятый пробел, не parity. InitialFocus работает и для live VM/new intent;
> known cross-screen writes force-reload только clean buffer (per-path
> lastRefreshKey, НЕ route remember). Pending focus/jump очищаются при ordinary
> reopen, explicit jumpToLine при released load сохраняется. Legacy saver view
> tokens отклоняются. Полные доказательства и Dogfood — [T-384](tasks/T-384-editor-only-cutover.md).
> **P-012 — ПЕРЕПИСАН 2026-12-11 В EDITOR-ONLY, ДОПОЛНЕН 2026-12-12 НЕМЕДЛЕННЫМ УДАЛЕНИЕМ; compaction выполнен, этап 0 начат:**
> [proposal](proposals/P-012-unified-file-buffer.md). Владелец явно выбрал полный
> отказ от Outline-представления: остаётся один редактируемый Org-буфер/экран;
> folding, narrowing, TODO/planning/properties, ссылки и структурные команды должны
> работать прямо в редакторе. Отдельных ✎, Outline keymap/жестов и переключения
> представлений в целевой модели НЕТ. **Write-policy ПРИНЯТА:** все локальные правки
> dirty + общий undo + явный `save-buffer`/`C-x C-s`, как в Emacs; immediate-save
> fallback не выбран. Существующие EditorBuffer, оконный BasicTextField, IME/
> selection/MC/save — сохранить. **Новый R-ARCH:** рекомендован A — VisibleProjection
> в существующем windowed BasicTextField, условно до спайка; B (raw+VisualTransformation)
> только falsification-control, C (собственный LazyColumn) отклонён. Обязательны
> explicit source↔visible runs/affinity, reveal+reject на fold joints, editCount и
> guards IME/a11y/MC. Не создавать собственный IME/новый write-path/god-VM.
> **Новейшее решение владельца 2026-12-12:** «давай сразу с удалением outline.
> будет падать починим, публичного релиза ещё не было». Поэтому cutover и удаление
> Outline — ПЕРВЫЙ implementation-этап, без legacy fallback и отдельного удаления
> после dogfood; прежняя осторожная рекомендация R-ARCH отменена. Временные debug-
> регрессии приняты, но сборка/оставшиеся тесты и защита данных не ослабляются.
> Этапы: спека → cutover+удаление → спайк на editor-only → projection → паритет
> fix-forward → полный гейт/dogfood. No-Go A НЕ восстанавливает Outline.
> **P-011/T-381/T-382 — `cancelled` 2026-12-11:** оптимизация тапа удаляемого
> Outline не нужна; [P-011](proposals/P-011-outline-immediate-point.md) переписан
> в cancellation-запись. Кода, S-061 NFR-3/TC-7, тестов, ревью и деплоя не было.
> До фактического удаления старая пауза — принятое временное ограничение, не новый
> пакет. P-011 не является зависимостью P-012 и автоматически не возобновляется.
> **P-010/T-380 — ЗАКРЫТЫ 2026-12-11 («принимаю»):**
> [пропозал](proposals/P-010-outline-editor-chrome.md),
> [задача](tasks/T-380-outline-status-line.md), [ревью](reviews/T-380-review.md).
> TopAppBar/action row/mark-overlay удалены; контент начинается под system bar,
> внизу над nav/IME — mode line с `(Outline)`, позицией по point, сужением/mark
> и кнопками ⌨/✎/⤢ (48 dp). ← — системная «Назад», ☰ — свайп/M-x list-buffers;
> жесты, аппаратный Tab, folding и M-x не менялись. check.sh SUCCESS; профильные
> 105/105, instrumented 48+19, 17 различных Maestro-флоу PASS, visual
> light/dark/narrow/IME. Деплой — [реестр](history/deployments.md); AC-7
> подтверждён владельцем «принимаю». По P-010 открытых задач нет, R-DEBT = 0.
> Контур AVD/adb/Gradle остановлен после handoff-коммита; холодный старт —
> `scripts/avd.sh start`.
> **T-378 (вне milestone, dogfood-запрос владельца 2026-12-11):** в outline
> свёрнутую задачу нельзя было развернуть (меню — двойной тап, не
> обнаруживается; одиночный тап = point по S-061), клавиатура поднималась
> только тапом по зазорам списка (S-058 FR-2) — при полном экране строк
> зазоров нет. Правка [S-036 §17](specs/S-036-outline-tab-folding.md).
> Эволюция (все — решения владельца в тот же день): круг 1 (шевроны «▸/▾» +
> слот 32 dp) — отменён («визуальный шум»); круг 2 (кнопка Tab + свайп-
> свёртка) — «принимаю» с отменой лишнего; **круг 3 (ИТОГ):** кнопка Tab —
> «лишняя», свайп-свёртка — «пока не нужна». Остаются: кнопка **«⌨»**
> (showKeyboardFromTap, P-003) и **аппаратный Tab** = org-cycle на строке
> под point (`foldAtPoint`, keymap TAB → org-cycle; лист — no-op). Строки
> (байт-в-байт исходные), меню, жесты, быстрая панель (только isearch),
> MxCommands/MxQuickPanel/MxCommandsTest — как до T-378. Ревью кругов 1–2 —
> [отчёт](reviews/T-378-outline-fold-button-review.md); дельта круга 3 —
> там же. Dogfood-чек-лист 5 пунктов — в task-файле.
> **T-379 (вне milestone, dogfood-дефект, 2 круга):** C-v залипает в outline
> (медленные нажатия без продвижения, частая серия пробивает; при IME —
> «вниз, потом вверх»). Круг 1 (snapCutPx из before-снимка) — НЕ ПОМОГ
> на устройстве. **Круг 2 (итог по решению владельца «как в Emacs, всегда
> вниз»):** страница — `animateScrollBy(±distance, tween(100, LinearEasing))`
> БЕЗ snap; дистанция = средняя высота × (ЦЕЛИКОМ видимые строки − 2);
> snapPageEdge/snapCutPx/distancePx/rowsDistancePx удалены. Мгновенный
> scrollToItem отклонён: краш «performMeasureAndLayout during measure
> layout» внутри кадра. **ЗАКРЫТ владельцем «работает»; временный debug
> `ui.page.debug`/`Log.i("T379")` снят.** Урок методики: Thread.sleep
> не двигает тест-клок Compose — mainClock.advanceTimeBy. Гейт круга 2:
> PageScrollTest 8/8, outline 95/95, instrumented (pageDown_realRender_series
> + AgendaCursorFocusTest), Maestro 11/11; ревью PASS 0/0/2 (minor закрыты) —
> [отчёт](reviews/T-379-page-snap-stale-review.md). Задача —
> [T-379](tasks/T-379-page-snap-stale-projection.md).
> **T-376 ЗАКРЫТ 2026-12-11 (2 круга):** chunked-scroll оконного редактора +
> рецентр widen подтверждены владельцем. По п.1 владелец закрепил Emacs-
> семантику: occur НЕ ищет вне сужения и прыжок его НЕ снимает. Круг 2 удалил
> auto-widen, ограничил editor→occur narrowing (включая partial-EGV scan/
> rescan/byte-exact apply), внешние цели клампятся, empty EOF/mc покрыты.
> Ревью 0/1/2 → 0/2/1 → PASS 0/0/0 — [T-376](tasks/T-376-chunked-scroll-windowed-editor.md).
> Dogfood-расследование C-v («прыгает и обратно возвращается») по логу
> владельца: нажатия шли в OUTLINE → дефект доводки страницы списка →
> **T-377 ЗАКРЫТ** («теперь C-v/M-v работает хорошо»,
> [T-377](tasks/T-377-outline-page-snap-return.md), фикс withFrameNanos +
> guard cut < first.size); попутно в редакторе точный counter-scroll
> распространён на cursor-driven сдвиги (`4a3a659`).
> При жалобах на потерю импульса fling (m-2) — отдельная задача prefetch
> окна по направлению fling; без жалобы не стартовать.
> **M86 ЗАКРЫТ 2026-12-11** (dogfood п.1–7 + нюансы, «принимаю догфуд»):
> occur-edit S-065/ADR-0026, T-366…T-369 — [архив](history/milestones/M86.md);
> гейт `857a735`: check.sh SUCCESS (`:app` JVM 1582/0), connected 541/541
> (1 environmental IME п.30 — рерун 108/108), Maestro 46/46 флоу, check-90
> PASS, перф (docs/11), visual light/dark; ревью пакета 2 круга
> [0/2/12](reviews/M86-S-065-review.md) → [0/1/5](reviews/M86-S-065-review-round2.md),
> закрыты; отложено — OQ-S065-4…7.
> **Наблюдение D-1 (не M86, предсуществующее):** после возврата из `*Occur*`
> в редактор поле не в фокусе при видимой клавиатуре — ввод не доходит до
> тапа по полю; то же при входе в редактор из outline. Исправление —
> отдельная задача слоя ввода (S-060/T-329); сообщено владельцу.
> **T-375 ЗАКРЫТА 2026-12-11** (код `d3c7ef0`): иконка icon3 + имя «Andromacs»;
> AC-4 подтверждён («принимаю догфуд») — [T-375](tasks/T-375-app-icon-v3-andromacs-label.md).
> **M85 ЗАКРЫТ** ([архив](history/milestones/M85.md)), T-373 «принимаю».
> Контур (оба AVD, adb, демоны Gradle) **остановлен** в конце рабочего блока
> (RAM-политика AGENTS.md); холодный старт — `scripts/avd.sh start`.
> Конфиг агентов: primary/executor и architect/reviewer — МОДЕЛЬ ТЕКУЩЕЙ
> основной сессии (поле model у reviewer/architect не задано, наследование);
> explore/general — deepseek-v4.1-flash на alibaba-token-plan.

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
- **M86 (occur-edit, S-065/ADR-0026) — ЗАКРЫТ 2026-12-11** (dogfood п.1–7 +
  нюансы гейта, «принимаю догфуд»): T-366 `ad7002a`, T-367 `11c8ac5`,
  T-368 `d00779e`, гейт T-369 (флоу 111, connected 541, Maestro 46 флоу /
  47 прогонов). Ревью пакета 2 круга: 0/2/12 → 0/1/5 — фиксы `68883c6` и
  `fb2efdc`. Эталон — Emacs 31.1 `replace.el`. Деплой `857a735` — реестр.
  Архив — [M86](history/milestones/M86.md).
- **T-375 (иконка icon3 + «Andromacs», вне milestone) — ЗАКРЫТА 2026-12-11,
  AC-4 ✅:** adaptive icon по SVG владельца `andromacs-icon3.svg`
  (робот с emacs-значком, 2 vector-слоя, safe-зона ⌀66dp), `app_name` =
  «Andromacs», `LauncherIconTest` (проводка, имя, NATIVE-рендер 15 проб,
  safe-зона); деплой — реестр. Заменяет T-374 (icon2, `412fcd0`). Правки
  (масштаб, monochrome) — по слову владельца.
- **T-377 — ЗАКРЫТ 2026-12-11 («C-v/M-v работает хорошо»):** outline page
  return исправлен `withFrameNanos` + guard; последующее залипание вынесено
  и закрыто T-379 — [T-377](tasks/T-377-outline-page-snap-return.md).
- **T-376 — ЗАКРЫТ 2026-12-11:** chunked-scroll без ратчета + рецентр widen;
  occur/find/isearch и прыжки остаются внутри narrowing. Partial-EGV хранит
  visible `text` + полный `sourceText`: скан/rescan не видят hidden suffix,
  occur-edit сохраняет его и пишет согласованные текущие bounds/EGV. Пустое
  narrowing на EOF = boundary lineCount/document.length; прыжок не снимает mc.
  Гейт круга 2: check.sh SUCCESS, instrumented 83/83, Maestro 11/11 с
  environmental-rerun; ревью PASS 0/0/0. Отчёт — [T-376](tasks/T-376-chunked-scroll-windowed-editor.md),
  testing-flaky п.39–41/45. Наблюдение m-2 — только по жалобе владельца.

## Следующие шаги (порядок)

1. **M87 / T-387 — State integration, продолжать:** итерация 1 и шаг 0 итерации 2
   закрыты. Далее по плану интеграции в контракте
   [T-387](tasks/T-387-editor-state-projection-integration.md): переключение
   `EditorScreen.kt` на `BasicTextField(TextFieldState, scrollState=…)` (точки и
   факты зондов перечислены в контракте; отступы — статичный `decorator`;
   find-панель — дефолт B по OQ-S066-3), затем итерация 3
   (instrumented: `EditorStateProjection*Test` + именованные guards), итерация 4 (гейт,
   ревью, деплой). T-386 закрыт; вопросы владельца — OQ-S066-1/2, проверка на
   устройстве — внутри T-387. **Ревью — не более 5 кругов
   на задачу (решение владельца 2026-12-13): minor после PASS закрываются без нового
   круга; после пятого круга с blocker/major — доклад владельцу.** Первый осмысленный APK — после
   T-387 (до него T-386 в приложении ничего не меняет); итоговый — T-389.
2. Если владелец выбирает другой пакет, кандидаты: OQ-S065-4…7, D-1 (фокус
   поля), OQ-S062-2. Жалоба на потерю импульса fling (T-376 m-2) → отдельная
   prefetch-задача, без counter-scroll во время fling.
3. Отложенные (по запросу): D7/N2/N3 T-373 (хвосты M85); OQ-S062-2,
   m-1/m-2(б)/T-2 ревью M84; наблюдения M83.
4. Инфраструктурные хвосты: GPLv3-разбор (до публичного релиза), подпись
   release-сборки; CI — «пока не надо» (владелец). Иконка — новый SVG/monochrome
   только по запросу, через `LauncherIconTest` и проверку safe-зоны.

## Подводные камни (проверено этой сессией)

- **T-387 шаг 0 — зонды на эмуляторе (Compose 1.10.2, API 35):** (1) Отступ
  `decorator` НЕ скроллится с текстом: внутренний `ScrollState` берёт viewport
  по внутреннему полю за вычетом отступов decorator'а, скроллируется только
  текст. Нижний отступ find-панели S-043 FR-5 (T-262) так не воспроизводится —
  OQ-S066-3 (дефолт B, решение владельца до гейта T-389). (2) IME-вызовы
  (`setSelection`, `finishComposingText`) и semantics `SetText` идут через
  `InputTransformation`; composition-сценарии в instrumented-тестах гонять одним
  блоком на UI-потоке (IME-вызов → `adapter.sync()`), иначе real IME завершает
  composition «между кадрами» и тест гонится. (3) Делегировать чужой
  `InputTransformation` из lambda нельзя (member-extension `transform`) —
  считать вызовы через `commandInterceptor`. (4) Ожидание отложенной видимости
  считать в координатах: диапазон владельца переносится через commit (то же
  текстовое содержимое, другие offset'ы). (5) Мутант «видимость не
  откладывается» добивается только сценарием «composition в поле, наблюдатель
  ещё не видел» (тот же кадр) — сессия откладывает и по своему
  `compositionBase`; мутант «нет памяти эха на rewrite» — только rewrite'ом,
  меняющим выборку на значение, которого не было в памяти.
- **T-387 итерация 1 — уроки адаптера:** (1) Аргументы Kotlin вычисляются слева
  направо: `apply(session.select(sel), session.fieldValue.selection)` читал УЖЕ
  новую выборку — память эха оставалась пустой; выборку до вызова сессии читать
  отдельной строкой. Поймали только JVM-тесты эха. (2) После отказа (reveal/stale)
  выборку в VM не сообщать: `onSelectionChanged` → `ensureVisible` уводил окно к
  краю, где refusal оставил caret, и отменял reveal. (3) `TextFieldState.finishEditing()`
  — internal; единственный public способ завершить composition — нулевая
  `replace(k, k, "")` (`TextFieldBuffer.replace` → `commitComposition`, javap 1.10.2);
  любой `state.edit {}` с изменением текста/selection тоже завершает composition
  (`syncMainBufferToTemporaryBuffer`) — подтвердить на устройстве. (4) Композицию на
  plain JVM создать нельзя: composition-пути адаптера проверяются только на
  эмуляторе; JVM-тесты гоняют команду так, как это делает IME (candidate → admit →
  `state.edit` → `sync()`). (5) `app/src/test` — JUnit 4 (`org.junit.Assert`), не
  `kotlin.test`. (6) Паттерн мутанта обязан быть уникален в файле: то же выражение
  `lineOfAbsoluteOffset(next, after - 1) + 1` живёт в `replaceRange` и в
  `onProjectionEdit` — мутант пропускался, пока паттерн не расширили контекстом.
  (7) Undo в whole-file не восстанавливает выборку VM (legacy: caret оставался в
  поле и клампился) — тест должен ожидать паритет, а не «идеал»; в windowed
  выборка восстанавливается из снапшота. (8) Ожидания в углах сужения считать по
  фактическим offset'ам, а не по имени legacy-теста: точная правка даёт байты
  Emacs (Backspace через перенос склеивает строку), построчная замена окна
  legacy восстанавливала перенос — теперь закреплено как Emacs-exact.
  (9) `EditorViewModel.editCount` растёт и на загрузке (после `load()` равен 1).
- **T-386 итог — шесть кругов ревью, круги 3–6 — один класс:** «команда или выделение после
  нормализующей команды кадра». Каждый круг закрывал остаток предыдущего (m-5 → m-6 → m-1 →
  одиночный CR), потому что контракт не перечислял формы нормализации текста целиком. Вывод
  для контрактов (R-CONTRACT): для каждого преобразования текста перечислять все его формы
  (хвост виртуального конца, CRLF, одиночный CR) × оба тайминга наблюдателя × (правка,
  selection-only, composition, тап);   KDoc писать только на то, что уже покрыто тестом по
  каждой форме — в круге 5 KDoc обещал больше кода. По итогам владелец ограничил
  число кругов ревью пятью (docs/15, R-REVIEW-IND). При смене условия — мутант со старым
  условием (M67).
- **T-386 круги 5–6 — после PASS с minor:** фикс по предписанию ревьюера — всё равно через
  red→green и мутацию; отчёт ревьюера коммитить до разбора. Замечания без класса (неточный
  комментарий, отсутствие пина) закрывать сразу, пока контекст в голове: они стоили один
  маленький круг, а не повторного NO-GO на пакете. Поведение после PASS не менять.
- **T-386 круг 5 — сессия умерла по rate-limit (главный урок):** основная сессия
  `ses_d94c4d…` в 23:11 упёрлась в 5-часовой лимит провайдера (`outcome: failed`,
  `error: provider.rate-limit`) через три минуты после пробуждения на отчёт круга 4:
  отчёт остался untracked, в дереве — половина фикса, HANDOFF молчит. (1) Получив отчёт
  ревьюера — коммитить его сразу, до разбора и правок. (2) Незакоммичённое чужое — сначала
  компилировать: правка не собиралась (при удалении функции ушла закрывающая скобка класса),
  первый же тест-прогон это показал. (3) Замысел умершей сессии восстановим из её журнала:
  `opencode api get '/api/session/<id>/message'` — список идёт **от новых к старым**,
  `limit` по умолчанию 50, у сообщений `type: assistant`, содержимое в `content[]`
  (`reasoning`/`text`/`tool` → `state.input`/`state.output`). (4) «Сессия проснётся по
  завершении ревьюера» верно при `outcome: succeeded` (ход закончен, сессия жива) и
  неверно при `failed` (умерла по ошибке). (5) Handoff «круг закоммичен, ревью в фоне»
  пишется сразу после
  запуска ревьюера, не после его завершения.
- **T-386 круг 2 — столкновение сессий (главный урок):** (1) Основная сессия,
  запустившая субагента в фон и закончившая ход, **просыпается автоматически** на
  `<background-result>` — «сессия оборвалась» в HANDOFF не значит, что она мертва.
  Новая сессия, прочитавшая такой HANDOFF, запустила своего ревьюера, а через 15 минут
  прежняя проснулась, и две сессии 7 минут правили одни файлы. Правило: перед
  стартом смотреть живые сессии (`opencode api get '/api/session?limit=10'`: основная
  сессия того же каталога с дочерним `reviewer`/`architect`, который не `idle`, ещё
  работает; у завершённого дочернего есть `outcome`); передавая handoff с работающим
  фоновым субагентом — либо остановить его, либо назвать в HANDOFF ID сессии-владельца
  и её состояние. (2) При обнаружении чужих правок: не читать чужой код как свой —
  `git diff HEAD --stat` против собственных ожиданий, `stat -f %Sm` исходников, лог
  чужой сессии через `/api/session/<id>/message`; остановиться, забрать СВОИ правки
  патчем (`git apply --reverse` только своих hunks), обменяться записками в `build/`
  и оставить решение владельцу — обе сессии так и сделали, ничего не затёрто.
  (3) Мутационный скрипт переписывает исходники: перед прогоном убедиться, что в
  дереве нет второй активной сессии.
- **T-386 круг 2 — семантика сессии:** (1) Cancel обязан сначала наблюдать поле
  (`cancelComposition(observed, composing, source)`): иначе cancel до первого observe
  молча игнорируется, а tentative-текст затем коммитится. Пока поле composing —
  отменяем; поле перестало composing (IME закоммитил) — это обычное наблюдение,
  закоммиченный текст не теряется. (2) Тестовый двой поля: `RewriteField` сбрасывает
  `composing` — реальное поле теряет composition при `replace` (javap:
  `TextFieldBuffer.replace` → `commitComposition`); без этого двой врёт о таймингах.
  (3) Отказ «text nobody projected» не должен применяться к открытой сессии (MAJ-1:
  composition, завершённая без live-команды, терялась) — parity с oracle, у которого
  ветка `composingBase != null` идёт первой. (4) Первая composing-команда только
  закрепляет сессию — страж `CARET_CLAMPED` срабатывает на commit, слово исчезает
  целиком (OQ-S066-2); не путать с обычной командой. (5) Отложенная видимость:
  применяется один раз, когда наблюдение не оставляет открытой сессии; сбрасывается
  вместе с сессией, потерянной из-за другого источника (её диапазоны — координаты
  прежнего содержимого).
- **T-386 круг 2 — методика:** (1) Изменил семантику — жди выжившего мутанта: после
  того как запрос той же видимости стал no-op, M08 выжил — тест «queued before a
  reissue» потерял путь к стражу (отказ стал происходить по тексту/первому токену);
  лечится тестом, который попадает именно в этот страж, а не переквалификацией
  мутанта. (2) Под мутантом то же исключение может бросать другой страж (M31:
  `IllegalArgumentException` из `visibleText`) — проверять сообщение исключения и
  путь, где мутант не проходит дальше первой строки (selection-only предложение).
  (3) Чужие тесты-репродьюсеры не запускались автором отчёта: ожидания
  пересчитывать (в R-MAJ3 diff не вырождался в вставку; смещения индексов `가`/`é`;
  R-MIN6c ожидал `secret` вместо текущего источника). (4) «Фантомная» форма буфера
  (`["a",""]` + `[LF,null]`) нарушает инвариант «текст кончается `\n` ⇔ флаг» ещё
  на входе — canonicalize вход `replaceRanges`, а в property не проверять флаг для
  identity-правки.
- **T-386 уроки круга 1:** (1) property-тест, написанный до реализации, поймал
  дефект модели до первого прогона: пустой run между непустыми даёт три source-позиции
  на одну видимую при двух affinity — отображение обязано быть взаимно однозначным,
  пустой run допустим только как единственный run пустой проекции. (2) В JDK 9+
  `StringBuilder.append(CharSequence, start, end)` вызывает `s.toString()` — для
  lazy-представления источника это O(document); читать символы явно (поймано
  счётчиком чтения в тесте). (3) `EditorBuffer.replaceRanges`: флаг финального
  переноса расходился с байтами (фантомная пустая строка без окончания), и поведение
  на виртуальном EOF зависело от истории правок, а не от текста; LF-модель
  доказывается **двумя последовательными правками** против настоящего буфера.
  (4) Тестовый harness поля должен возвращать решение сессии ПОСЛЕ наблюдателя, а не
  факт допуска команды: иначе половина тестов проверяет не то (11 «падений» были
  ошибками ожиданий — считать координаты source/visible и помнить, что после reveal
  всё видно). (5) Мутационный контроль: восстанавливать из копии в памяти в `finally`
  и сверять sha256 до/после; мутант, не компилирующийся, не считается; выживших
  помечать «ожидаемо» только с обоснованием; во время прогона нельзя запускать
  сборку/ревью — скрипт переписывает исходники. (6) Ревьюеру — патчи на диске из
  `git diff` (иммутабельны), не живые файлы.
- **T-385 итоговые уроки:** (1) non-empty delete/replace обязан принадлежать одному
  containing run; START/END affinity — только insertion, иначе Backspace может удалить
  скрытый source. (2) Public original `state.composition` различает conflated composing;
  direct prefix компилируется общим helper до composition при любом observer timing.
  (3) `sourceToVisible` обязан обрабатывать конец КАЖДОГО run; forward/reversed reissue
  используют directional affinity. (4) nextSource/ranges/token/projection проверяются до
  source/dirty/undo mutation. (5) Fresh Gboard Korean требует дождаться
  `HmmDataFacilitator: Opening pack for language ko`; UK Compose — IME-internal,
  commit-only, Android composition не имитировать. (6) Memory — cold warmup + пять
  stage-paired циклов, paired-median heap/PSS по решению владельца; raw noise публикуется.
  Test-only код теперь закоммичен `c71db147`; AAR/javap — `build/spike-t385/`, полный
  лог/XML — `build/T-385-full-spike-matrix-round10-fixes.*`, memory probes —
  `build/T-385-state-memory-stage-paired-final-probes.log`.
- **T-384:** (1) previous refresh key — в per-path VM, потому что route-local
  remember умирает под Properties/Refile/Versions; (2) Mx palette — отдельное
  окно, Maestro тапает описание, не testTag; (3) Back после M-x может сначала
  гасить IME: flows используют ограниченный repeat while `editor-text`, а не
  вслепую два Back; (4) pending jump имеет provenance: ordinary navigation
  очищает route-target, но не explicit `jumpToLine` при released load.
- **T-378:** (1) ревьюер-субагент в этой конфигурации БЕЗ shell (`permission
  denied`) — ревью статическое по файлам; прогоны гейтов верифицирует
  primary, оговорка — в отчёте ревью. (2) Гонка «тап подъёма IME → сразу
  BACK»: холодный Gboard не успевает подняться, Back уходит в приложение
  (ложный FAIL флоу) — канон testing-flaky п.25: между подъёмом и
  hideKeyboard ставить `inputText` (синхронизируется с IME); символ- no-op
  выбирать по keymap экрана (outline: «x» не привязан). (3) Свёртка demo.org
  наследуется из .el-стора между флоу (39a оставляет «всё свёрнуто») —
  новые флоу нормализуют состояние через «Развернуть все поддеревья»,
  финальное состояние оставляют развёрнутым (телы demo.org нужны флоу 111).
- **T-376 скролл-петля — уроки:** (1) keyed `LaunchedEffect` + suspend-скролл
  внутри = потерянные обновления: отмена инстанса на каждом чанке оставляет
  маркеры (`lastWindowStartLine`) stale → следующий синк считает delta через
  chunks → кламп в 0 → янк вьюпорта и обратный ратчет. Канон: синк-тела
  синхронны, скроллы — delta-команды в ОДИН потребитель (`Channel` +
  `NonCancellable` + `stopScroll`). (2) Fling владеет scroll-mutex: `scrollTo`
  из эффекта встаёт в очередь и применяется со stale-целью после fling —
  `stopScroll` перед коррекцией обязателен. (3) Single-flight репортов:
  несколько репортов до одной рекомпозиции уводят VM на chunks вперёд экрана;
  ack-релиз — SideEffect (keyed-эффект не перезапускается при коалесцированных
  true→false→true), дедуп не сбрасывать при рестарте коллектора. (4) «Покой»
  scroll 0 = верх окна: без rest-guard окно уезжает от целевой строки при
  открытии/прыжке. (5) Maestro: a11y-текст поля усечён ~17k символов (глубина
  не матчится, п.40); свайпы при открытом IME попадают в клавиатуру (п.41);
  `runScript` требует file. (6) Диагностика: телеметрия AppLog в
  коллектор/синк + стрим logcat (AGP uninstall'ит APK после connected —
  файл журнала не прочитать post-mortem).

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
- T-387: мутационный контроль адаптера/VM — `python3 build/mutation-t387/mutate.py`
  (восстанавливает исходники и сверяет sha256; во время прогона не запускать gradle);
  итог итерации 1 — 12/12 (`build/mutation-t387/summary-iter1.log`); JVM-лог
  `build/T-387-iter1-jvm.log`, check.sh — `build/T-387-iter1-check.log`;
  instrumented-стражи — `python3 build/mutation-t387/mutate_connected.py`
  (нужен эмулятор `emulator-5554`; C01–C04 4/4,
  `build/mutation-t387/summary-connected-step0*.log`). Точечный instrumented:
  `ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.editor.EditorStateProjectionTest`
  (~16 с тёплый); зонд-XML `build/T-387-iter2-step0-probe.xml`.
- T-386 / pure-этапы M87: мутационный контроль — `python3
  build/mutation-t386/mutate.py` (восстанавливает исходники и сверяет sha256;
  во время прогона не запускать gradle и не править `core/editor`); логи
  `build/T-386-*.log`, `build/mutation-t386/summary.log`; пакет ревью —
  `build/review-t386/` (`contract.md` + патчи).
- Конец рабочего блока: `scripts/avd.sh stop` (оба AVD), `adb kill-server`,
  `./gradlew --stop` + kill демонов по jps (RAM-политика AGENTS.md).
- Отчётность: таблица хода и реестр таймингов ОТМЕНЕНЫ владельцем 2026-12-11
  (docs/15 п.9 ред.); ntfy-пуш — строго последний tool-call хода
  (`~/.config/opencode/ntfy-attn.sh`).
- Эталон поведения P-009 — исходники magnars/multiple-cursors.el (master,
  сняты 2026-12-10): README, `mc-edit-lines.el`, `mc-mark-more.el`,
  `multiple-cursors-core.el`; копия во временной папке
  `/private/var/folders/ff/wygk2lmj7_j30q0d0l4qbd6w0000gn/T/opencode/mc-src/`
  (может быть очищена — перечитать с GitHub raw). Ключевые факты уже в §1
  пропозала; код пакета НЕ копировать (GPL, §8 P-009).