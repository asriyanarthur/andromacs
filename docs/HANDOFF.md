# HANDOFF — точка возобновления (2026-12-06, после T-314 / T-315 ч.1 / T-310)

> Для продолжения в **чистом контексте**: прочитать этот файл, затем
> [STATE.md](STATE.md), [BACKLOG.md](BACKLOG.md) и task-файл задачи.

## Где мы

- `main`: последний код-коммит `c10a7ff` (T-310); новее — только документы
  (ADR-0024, P-005 и правки по ним). Рабочее дерево чистое.
- **Сделано в этой сессии:**
  - **T-314 (M80)** — kill-ring + mark/region в редакторе: `C-SPC`, `M-w`,
    `C-y`, `M-y`; ring 20, системный буфер обмена, баннер «Mark is not set»,
    modeline региона; M-x-вход. [T-314](tasks/T-314-editor-mark-kill-ring.md)
  - **T-315 ч.1 (M80)** — `ui/list/ListCursor.kt` (`ListCursor` + `ListKey`)
    и mark/region строк в повестке: `C-SPC`, `n`/`p`, `C-v`/`M-v`,
    `M-<`/`M->`, `M-w`, `C-g`, подсветка, modeline «Mark · строк N».
    Часть 2 (outline/occur/clocktable/поиск) — возможна теперь, когда есть
    T-310. [T-315](tasks/T-315-list-selection.md)
  - **T-310 (M79)** — общий клавиатурный слой `ui/keys/` + `Alt+x` на семи
    поверхностях, режимы `MxMode.SEARCH`/`VERSION`.
    [T-310](tasks/T-310-screen-keyboard-layer.md)
- Все три задеплоены; реестр — [deployments.md](history/deployments.md).
- **Ждёт владельца:** dogfood-чек-листы в task-файлах T-314 / T-315 / T-310
  (пункты «действие → ожидаемый результат»).
- **Ждёт ревью (R-REVIEW-IND):** пакет M80 (T-314/T-315 ч.1) и T-310 — три
  экрана/слоя разом, ревьюеру со свежим контекстом: спека S-059/S-058 +
  контракты задач + `git diff 3df6d64..HEAD`.
- **Решения и материалы без кода (2026-12-06, вечер):**
  - [ADR-0024](adr/0024-emacs-mandatory-and-always-on.md) — Emacs обязателен и
    всегда включён (заменил ADR-0005). Реализация — только после спеки и
    task-файлов (R-TASK): убрать `emacs_engine_enabled` и интерфейс выбора
    движка, движок включён безусловно. Код не менялся: переключатель в
    настройках ещё на месте. Открытые вопросы: OQ-049 (поведение при отказе
    движка), OQ-050 (внешняя команда), OQ-051 (перфоманс — «будем думать
    позже»), OQ-052 (правило выбора движка). Перечень затронутого кода — в
    разделе «Реализация» ADR-0024.
  - [P-005](proposals/P-005-unified-input-layer.md) — единый слой ввода:
    предложение и результаты изысканий (ввод по коду, Unexpected Keyboard по
    исходникам, наблюдения о курсоре и тексте, эксперимент `emacs -nw`).
    Решение отложено владельцем (OQ-048): не начинать без его команды;
    вопросы к нему — P-005 §10.

## Порядок следующих задач

> Задачи 1–5 ниже добавляют код в клавиатурный слой, который P-005 предлагает
> заменить. Продолжать на существующем слое или приостановить — решает
> владелец (P-005 §10, вопрос 2); до его ответа — по действующей спеке S-058/S-059.

1. **T-311** — `C-v`/`M-v` страницы во всех режимах (теперь есть хост:
   `EmacsScreenKeys.resolve` уже возвращает PAGE_DOWN/PAGE_UP; в каждом экране
   осталось довести прокрутку списка/буфера).
2. **T-312** — isearch везде: панель повестки и мини-панель версии (в
   outline/occur/clocktable панель «Найти» уже открывается `C-s`).
3. **T-313** — `M-s o` = occur.
4. **T-316** — read-only point/mark в просмотре версии.
5. **T-315 ч.2** — курсор+регион на outline/occur/clocktable/поиске через
   `ListCursor`/`ListKey` (модель и клавиатурный слой готовы).

## Машинные заметки

- `. scripts/env.sh` перед Gradle (JDK/SDK/adb/эмулятор).
- JVM: `./gradlew :app:testDebugUnitTest :core:editor:test`.
- Instrumented (R-INSTR), только затронутые классы:
  `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=<FQCN>`.
- **Известный флейк:** `AgendaScreenTest.systemBack_undoTodoFilter_keepsAgendaAlive`
  падает ~1 из N прогонов на `agenda-filter-todo-TODO` (IME/панель), в
  одиночном прогоне и при повторе зелёный — [testing-flaky.md](testing-flaky.md).
- **Урок T-310:** не делать `focusable()` на корне экрана — Compose снимает
  фокус по системному «Назад» и потребляет событие (ломает Back-диспетчер).
  Клавиши слушает скрытое поле IME (`emacs-ime-field`), фокус — по тапу.
- Деплой (R-DEPLOY): `:app:assembleDebug` → `cp` в
  `/Users/asriyanarthur/all/projects/2021-01-01 progs/` → sha256 → строка в
  [реестр](history/deployments.md).
