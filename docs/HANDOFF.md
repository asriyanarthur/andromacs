# HANDOFF — точка возобновления (2026-12-10; M85: T-361…T-364 закрыты, далее T-365 — ревью пакета/гейт/dogfood; M86 готов к старту после M85)

> Новая сессия: прочитать этот файл, затем [STATE.md](STATE.md),
> [BACKLOG.md](BACKLOG.md), спеку [S-064](specs/S-064-multiple-cursors.md),
> контракты [T-364](tasks/T-364-mc-ui-ime.md) (отчёт) и
> [T-365](tasks/T-365-m85-gate.md) (следующая задача).
> **Старт реализации — команда владельца 2026-12-10 «приступай к реализации,
> в любом удобном порядке»**; порядок M85→M86 (предложение primary).
> **T-364 закрыт 2026-12-10** (`167d885`, 1 круг): VM mc-блок (fan-out,
> M-w-join, M-y-якорь, undo-clamp, lifecycle, оконные границы M-5),
> IME-адаптер (diff-классификатор, composition-baseline, ctrl-коммиты
> ЙЦУКЕН, фолбэк M-4), рендер fake-курсоров/регионов, modeline mc:N,
> подсказки; **остаток T-363 AC-2 закрыт тем же коммитом** (реестр 8 команд
> + паритет keymap/registry/dispatcher с мутационным контролем).
> Зелёное: JVM :app 1416/0, :core:editor 420/0, :core:keys 44/0, check.sh
> SUCCESS; connected 99/99 (10 новых mc + 89 регресса без правок ожиданий);
> Maestro 00/50/97 PASS; visual mc light/dark читаемы
> (`build/visual-sanity/mc-t364/`). Деплой итерации — [реестр](history/deployments.md)
> (`0b3b95f`, код `167d885`). **Следующая задача — T-365**: вход —
> независимое ревью пакета T-363/T-364 (R-REVIEW-IND: спека S-064 +
> контракты + diff `f370617..167d885`, отчёт в docs/reviews/), затем гейт
> (Maestro-флоу TC-7 новый + перф 100 курсоров/400k + полный гейт), деплой,
> dogfood-чек-лист P-009 §7. Дерево main чистое (после handoff-коммита).
> **M84 (S-062) закрыт 2026-12-10** — dogfood п.1–7 подтверждён; финальная
> сборка `fa76846` в папке тестирования перезаписана итерационным деплоем
> T-364 (реестр). **R-DEBT = 0** (M85 не подтверждён — 1 из 2 допустимых).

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
- **M85 (multiple-cursors, P-009/S-064/ADR-0025) — в работе:** T-361 спайк,
  T-362 ядро, T-363 клавиши+реестр, T-364 UI/IME/VM закрыты 2026-12-10
  (`167d885`); остался T-365 (ревью пакета → гейт → деплой → dogfood).
  Контракты T-362…T-364 уточнены по находкам ревью/спайка; аддитивное ядро
  T-364 (`replaceLastYank`, `remapOffset`) — амандмент контракта T-364.
- **M86 (occur-edit, S-065/ADR-0026) — готов к старту после M85:** ревью
  постановки 0/6/5 закрыто правками (`27be751`): штатный fingerprint-CAS
  вместо «CAS по sourceRevision», stale-токен до guard, состояние после
  отказа, метаданные после успеха, undo-пакет; контракты T-366…T-369
  уточнены. Эталон — Emacs 31.1 `replace.el` (проверен по локальному бандлу).

## Следующие шаги (порядок)

1. **T-365 (гейт M85):** вход — независимое ревью пакета T-363/T-364
   (R-REVIEW-IND, ревьюер со свежим контекстом: спека S-064 + контракты +
   diff `f370617..167d885`; отчёт в docs/reviews/; blocker/major — до гейта).
   Затем: новый Maestro-флоу TC-7 (M-x-вход маркировки, inputText, RET-выход;
   одноразовый прогон автором R-TRACE), перф-замер 100 курсоров/400k,
   полный гейт (check.sh + connected-shard 470+10 новых + Maestro шардинг ×2
   + check-90), visual, деплой, dogfood-чек-лист P-009 §7.
2. **M86 (T-366…T-369)** — после M85; вход T-366 (ревью S-065/ADR-0026)
   выполнен, находки F-1…F-11 закрыты правками contracts.
3. Отложенные (по запросу): OQ-S062-2, m-1/m-2(б)/T-2 ревью M84; наблюдения
   M83; наблюдение 3 спайка (C-n+mark не расширяет регион) — кандидат в
   отдельный дефект, сообщить владельцу.
4. Инфраструктурные хвосты: GPLv3-разбор (до публичного релиза), подпись
   release-сборки; CI — «пока не надо» (владелец).

## Подводные камни (проверено этой сессией)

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
  (полнота **480** после +10 mc-тестов; EXPECTED_TOTAL в скрипте обновить
  на гейте T-365) + Maestro шардингом ×2 (44 флоу + новый TC-7).
- Instrumented точечно: `-Pandroid.testInstrumentationRunnerArguments.class=<FQCN>`;
  тесты редактора — 6 классов, ключи только `pressKey` (OQ-056).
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