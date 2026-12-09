# T-258: org-clocktable — метод моста clock/table + буфер *Clocktable* (M59)

> ред. 2026-12-09: настройка выключения Emacs убрана (ADR-0024, P-008).
> Упоминания ключей `emacs_engine_*`, ADR-0005 и «включите движок» ниже —
> исторические: то, что было сделано тогда (убрано в P-008).


- **ID:** T-258
- **Статус:** `done` (2026-12-02; AC подтверждён владельцем «принимаю», M59 закрыт)
- **Milestone / связь:** M59 / S-045 FR-C1/FR-C2 (S-043 FR-11, пункт 11);
  amend S-009 FR-3/OQ-014, S-011 (+метод), S-038 (+команда), S-041 (буфер)
- **Исполнитель:** executor-pro (L: мост + selftest + UI-буфер, R-MODEL)
- **Движок:** `Emacs-sidecar` — org-clocktable вне модели v1 («хвост»,
  ADR-0017 §4, R-ENGINE); read-only метод, провод S-008 v1 не меняется.

## Цель

M-x `org-clocktable` → диалог scope (текущий файл / все файлы зеркала) +
block (сегодня / эта неделя) → буфер `*Clocktable*` (read-only) с
ASCII-таблицей org-clocktable. Без движка — честное сообщение.

## Файлы

- `app/src/main/assets/emacs/andromacs-bridge.el` — метод `clock/table`
  (params: scope path|"all", block today|thisweek, опц. step day):
  org-clocktable read-only (require org-clock лениво; stale-buffer
  паттерн T-245; path-validation S-008); ответ {table, truncated};
  byte-budget 60000; версия моста 6→7 (+docstring). Пустые CLOCK →
  пустая таблица/нули (org-семантика), битый scope → invalid-params.
- `emacs/tests/andromacs-bridge-self-test.el` + фикстуры
  `emacs/tests/fixtures/clock-*.org` (bridge-only, НЕ в test-fixtures/org):
  паритет с прямым org-clocktable, scope/block, бюджет, версия 7,
  пустые данные.
- Клиент движка (`core/emacs` EmacsEngine/клиент + app-репозиторий по
  образцу agenda/query): метод clockTable, perf.emacs.call clock/table.
- UI: диалог scope/block (`clocktable-scope-file`/`-all`,
  `clocktable-block-today`/`-week`, `clocktable-run`); буфер
  `*Clocktable*` — read-only текст в буфер-модели S-041 (MRU/kill/switch,
  паттерн *Occur*), AppMono, горизонтальный скролл; ошибки движка —
  сообщение (паттерн T-055); без движка — сообщение до запроса.
- `MxCommands.kt` — org-clocktable (agenda/outline/editor).
- НОВЫЙ флоу `.maestro/105_clocktable.yaml` (движок включён, фикстура с
  CLOCK) — одноразовый прогон автором ОБЯЗАТЕЛЕН (`--only 00,86,105`),
  трассировка R-TRACE.
- Запрещено: провод-протокол/лимиты других методов, save-pipeline,
  ClockEngine (clock-in/out) не менять; вставка таблицы в файл — не v1.

## AC

- AC-1: clock/table строит таблицу на фикстурах (паритет с
  org-clocktable), scope/block работают, selftest зелёный (×2),
  версия моста 7, protocolVersion "1".
- AC-2: M-x → диалог → буфер *Clocktable* с ASCII-таблицей; буфер в
  buffer-модели (switch/kill); без движка — сообщение; ошибки движка —
  сообщение.
- AC-3: JVM клиент/VM зелёные; instrumented точечно; флоу 105 PASS
  (прогон автором); visual sanity; перф cold/warm зафиксирован
  (docs/11 § «Долг» при >100 мс — через primary).

## Проверки

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :core:emacs:test :app:testDebugUnitTest
ANDROID_HOME="$HOME/Library/Android/sdk" ./scripts/emacs-bridge-selftest.sh --serial emulator-5554
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  .maestro/run.sh --device emulator-5554 --only 00,86,105 --keep-emulator
```

(Selftest требует установленный APK + данные движка: при отсутствии —
run.sh --only 00,86, затем selftest; testing-flaky п.15.) Эмулятор
тёплый, не гасить. Замедления — фиксировать, не оптимизировать.

## Запреты

- Не коммитить; STATE/BACKLOG/CHANGELOG/docs/11 — primary; демоны не гасить.
- В отчёте: memory_pressure -Q (free %).

## Зависимости

- От: M58 (очередь milestone). На: финальный гейт пакета S-043.

## История

| Дата | Что |
|---|---|
| 2026-11-24 | Создано (primary): S-045 accepted |
| 2026-11-24 | Круг 1 (executor-pro qwen4-max-preview): реализация + тесты + флоу 105; JVM 157/0 + 961/0, selftest 241/0 ×2 (эмулятор), instrumented 10/0 + 106/0, Maestro 00,86,105 PASS (флоу 105 — 1 фикс автором: ожидание agenda-list перед свайпом), visual light+dark; статус done. Круги: 1; executor-pro qwen4-max-preview |
| 2026-12-02 | Dogfood владельца: clocktable 0:00 на файле с CLOCK-строками приложения; root-cause — `ClockEngine` писал компактное `--HH:MM`, которое `org-clock-sum` игнорирует. Фикс — [T-276](T-276-clocktable-compact-clock-lines.md) (полное закрытие + нормализация legacy в мосте) |
| 2026-12-02 | M59 закрыт: «принимаю» владельца — AC подтверждён, архив [M59](../history/milestones/M59.md) |

## Результат круга 1 (executor-pro qwen4-max-preview, 2026-11-24)

### Что сделано

- **Мост** (`app/src/main/assets/emacs/andromacs-bridge.el`): метод
  `clock/table` (scope path|"all", block today|thisweek, опц. step day,
  дефолт day). Read-only: `require 'org-clock`/`'org-id` лениво,
  stale-buffer паттерн T-245 (unmodified visiting buffers сбрасываются),
  path-validation S-008 (`--file-name`), отсутствующий scope-файл →
  -32602, битые scope/block/step → -32602, небезопасный путь → -32001.
  Таблица строится штатным org-механизмом `org-dblock-write:clocktable`
  (динам-блок `#+BEGIN: clocktable` — то, что вставляет `org-clock-report`;
  форматтер `org-clocktable-write-default`) в temp-буфере со scaffold
  BEGIN/END + `open-line` (повторяет `org-prepare-dblock`); контент блока —
  ответ. `system-time-locale "C"` — детерминированные английские имена дней
  в заголовках «Daily report:». Ответ `{table, truncated}`; byte-budget
  60000 (`--bounded-table`: сжатие текста ×0.9 по границам строк, пока
  сериализованный ответ не влезет). Версия моста 6→7 (+docstring+Commentary);
  protocolVersion "1" не меняется. Пустые CLOCK → нулевая таблица org.
- **Selftest** (`emacs/tests/andromacs-bridge-self-test.el` +206 строк):
  37 новых проверок — паритет с ПРЯМЫМ org-clocktable (тот же writer,
  scope file/all × today/thisweek), живые данные на сегодня (staged-копия,
  прецедент mtime), нулевая таблица без CLOCK, step day/дефолт, бюджет
  (truncated + влезает + непустой), stale-buffer (внешняя правка видна),
  валидация scope/block/step, byte-unchanged фикстур, отсутствие lockfile;
  версия 7 в hello/status. Фикстуры `emacs/tests/fixtures/clock-basic.org`,
  `clock-empty.org` (bridge-only, НЕ в test-fixtures/org);
  `scripts/emacs-bridge-selftest.sh` копирует clock-*.org в mirror.
- **Клиент** (`core/emacs`): `EmacsMethods.CLOCK_TABLE`,
  `ClockTableParams` (валидация scope/block/step, MirrorPath),
  `ClockTableResult`, `EmacsCall.ClockTable`, `EmacsResultCodec.clockTable`,
  `EmacsEngine.clockTable` + реализации (Client — idempotent read-only,
  Noop, Fake), новый `EmacsClocktableSource` (образец EmacsAgendaSource/
  EmacsExportSource: Unavailable/Timeout/Failed/Loaded, таймаут — полный
  бюджет движка 10 с, NFR-3). `InstrumentedEmacsEngine` (app) —
  `perf.emacs.call clock/table` прозрачно.
- **UI** (`feature/clocktable`, новый пакет): `ClocktableSession`
  (activity-scoped в AppContainer, паттерн ProjectReplaceSession: фазы
  IDLE/INPUT/RUNNING, выбор scope/block, проблема-код ДО запроса без
  движка — T-055), `ClocktableDialog` (чипы clocktable-scope-file/-all,
  clocktable-block-today/-week, clocktable-run; FILE disabled без файла),
  `ClocktableRoute`/`ClocktableScreen` (read-only AppMono-таблица,
  вертикальный + горизонтальный скролл, subtitle scope·block, truncated-
  пометка, unavailable-состояние, M-x FAB/palette forClocktable).
  Буфер-модель S-041: `BufferListModel.CLOCKTABLE_PATH`/setClocktable/
  isSpecial (MRU, не вытесняется, не персистится), `BufferRegistry.
  clocktable`-слот + ClocktableSnapshot, `BufferNavigation` (screenOf/
  switchTo replace-top/afterKill pop), `Screen.Clocktable` + codec,
  AppRoot (роутинг, drawer, sheet, kill-журнал, hoisted-диалог, navigate
  без дубля экрана при повторном запуске с самого отчёта).
  M-x `org-clocktable` — общий диспетчер agenda/outline/editor
  (MxCommands: ALL 26→27, forAgenda 6→7, forEditor 18→19, forClocktable 4);
  строки ресурсов. Специальные строки *Clocktable* в панели/sheet —
  моноширинные (isSpecial).
- **Maestro**: фикстура `.maestro/fixtures/clock.org` (CLOCK на __TODAY__:
  1:30 + 1:00 + 0:45 = 3:15), НОВЫЙ флоу `.maestro/105_clocktable.yaml`
  (движок детерминированно включается паттерном 87/88; clock.org → M-x →
  диалог file/today → таблица 3:15 → kill-buffer → повтор scope=all (US-88)
  → «Назад»).

### Числа и замеры

- JVM: `:core:emacs:test` — **157/0** (+16 EmacsClocktableTest);
  `:app:testDebugUnitTest` — **961/0** (+56: session 13, buffer model 5,
  registry 4, navigation 6, NavState 2, MxCommands +3 новых/обновлённые).
- Selftest на эмуляторе ×2: **241 checks, 0 failures** оба прогона
  (было 204; +37 clock/table). Информационно: clock/table cold 32.2 мс,
  warm 16.9 мс (scope=file, fixture-corpus). На dev-машине (Emacs 31.1):
  cold 16.0 / warm 2.3 мс.
- Instrumented (R-INSTR): `ClocktableScreenTest` — **10/0**;
  `OutlineScreenTest, OccurScreenTest, MxBufferSheetTest` — **106/0**.
- Maestro: `run.sh --device emulator-5554 --only 00,86,105 --keep-emulator`
  — **PASS=3 FAIL=0** (20261124-081241). Первый прогон 20261124-080728:
  105 FAIL на swipe→drawer (свайп во время холодной загрузки повестки
  после reseed; modeline «Agenda: …» рендерится и под спиннером) — фикс
  флоу: `extendedWaitUntil id agenda-list` перед свайпом; повтор зелёный.
- **Перф clock/table (эмулятор, журнал perf.emacs.call, флоу 105):**
  scope=file (clock.org) — **55 мс**; scope=all (13 файлов, включая
  large-edit.org ~400 КБ) — **1917 мс** (холодный скан всего зеркала;
  диалог показывает «Строим таблицу…», укладывается в бюджет 10 с).
  **>100 мс — primary вносит в docs/11 § «Долг» (NFR-3: не оптимизировать).**
- Visual sanity: скриншоты буфера light/dark + горизонтальный скролл
  (колонка Time: 3:15/2:30/1:00/0:45) + диалога light/dark — фон/читаемость
  ок, контролы ниже статус-бара; сессия диалога пережила смену night-mode.
- Память: `memory_pressure -Q` free **76%** до / **74%** после (эмулятор и
  демоны НЕ гасились — тёплый контур).

### Трассировка флоу 105 (R-TRACE)

1. launchApp + wait «Agenda: …» + wait `agenda-list`: повестка загружена
   (после reseed индекс перестроен; clock.org в сиде, __TODAY__=2026-11-24).
2. Свайп → drawer → Настройки: тумблер emacs-enabled уже ON (после 86) —
   runFlow-условие не тапает; статус «Emacs-движок: доступен» (bridge 7),
   emacs-mode виден. back → повестка.
3. Свайп → drawer → scroll до clock.org → tap: outline clock.org,
   «Clock task Alpha» виден (CLOCK-строки на сегодня в зеркале).
4. M-x → фильтр «clocktable» → org-clocktable: диалог; «Текущий файл»
   предвыбран (clock.org открыт), «Сегодня» по умолчанию.
5. «Построить»: clock/table scope=clock.org block=today (55 мс) → слот
   *Clocktable* заполнен (432 байта), push Screen.Clocktable; таблица
   «Daily report: [2026-11-24 Tue]», сумма *3:15*, subtitle
   «clock.org · Сегодня».
6. M-x (FAB буфера) → kill-buffer: слот очищен (ui.clocktable.kill),
   afterKill pop → outline clock.org под ним.
7. M-x → org-clocktable → «Все файлы» → «Построить»: clock/table scope=all
   (1917 мс, 2228 байт) → слот ЗАМЕНЁН (одна строка *Clocktable* в MRU),
   таблица с файловыми строками (clock.org *3:15*), subtitle
   «Все файлы · Сегодня».
8. back: Screen.Clocktable снят → outline clock.org; снапшот жив в реестре
   (буфер в MRU, как *Occur* после close).

### Решения и отклонения

- Отклонений от контракта нет. Спорные решения (по делегации владельца):
  1. В org 9.8.7 нет функции `org-clocktable` — использован её штатный
     механизм `org-dblock-write:clocktable` (org-clock-report /
     `#+BEGIN: clocktable`, форматтер org-clocktable-write-default);
     паритет selftest — с тем же прямым writer'ом.
  2. `system-time-locale "C"` в мосту — ASCII-детерминизм заголовков
     независимо от локали устройства.
  3. App-«репозиторий» — `EmacsClocktableSource` в core/emacs + wiring в
     контейнере (образец agenda/query: EmacsAgendaSource), оркестрация —
     `ClocktableSession` (паттерн ProjectReplaceSession, JVM-тестируема).
  4. Палитра *Clocktable* — 3 буферные команды + org-clocktable (повтор,
     US-88); isearch в v1 не включён (статичный read-only текст).
  5. Повторный запуск с экрана отчёта передаёт currentFilePath стека;
     после replace-top переключения файла под буфером нет → FILE disabled,
     ALL по умолчанию (проверено visual sanity).
  6. CHANGELOG/STATE/BACKLOG/docs/11 — primary (контракт задачи);
     строка CHANGELOG и долг перф 1917 мс — на primary.
- **Предсуществующий долг (НЕ T-258, проверено на чистом baseline через
  git stash):** `BufferDrawerFlowTest` — 6 тестов падают на
  `onNodeWithText("Редактировать")`: T-255 (33fbd71) заменил кнопку
  правки на иконку с contentDescription, тест не обновлён и не входил в
  точечные connected-прогоны M57/M58. На чистом дереве до T-258 падает
  идентично. Остальные 8 тестов класса с T-258 зелёные. Нужна отдельная
  test-онли задача (primary). `OutlineScreenTest.findRegexError…` —
  единичный флейк (на baseline тоже упал, в повторе 106/0 зелёный).

### План коммитов (primary)

1. `feat(bridge): clock/table read-only org-clocktable, версия 7 (S-045 FR-C1, T-258)`
   — andromacs-bridge.el, emacs/tests/fixtures/clock-*.org,
   self-test.el, scripts/emacs-bridge-selftest.sh.
2. `feat(emacs): клиент clock/table + EmacsClocktableSource (T-258)` —
   core/emacs (протокол/кодек/движки/источник + тест),
   InstrumentedEmacsEngine.
3. `feat(clocktable): сессия/диалог/буфер *Clocktable* + M-x org-clocktable
   (S-045 FR-C2, T-258)` — feature/clocktable, buffer-модель/навигация,
   Screen/AppRoot, палитры agenda/outline/editor, строки, JVM-тесты,
   ClocktableScreenTest.
4. `test(maestro): флоу 105 clocktable + фикстура clock.org (T-258)`.
5. `docs(m59): результат T-258, долг перф clock/table all-scope` —
   task-файл (+ CHANGELOG/docs/11 — primary).

### Самопроверка по AC

- **AC-1** (таблица на фикстурах, паритет, scope/block, selftest ×2,
  версия 7, protocolVersion "1"): selftest 241/0 ×2 на эмуляторе —
  паритет-проверки 208/211/215/219/222/224, scope/file+all, block
  today/thisweek, бюджет 226–228, версия 7 (проверки 3–4), protocolVersion
  "1" (проверка 1). ✔
- **AC-2** (M-x → диалог → буфер, buffer-модель, без движка сообщение,
  ошибки движка сообщение): флоу 105 PASS (шаги 3–8 трассировки);
  ClocktableScreenTest 10/0 (kill/switch/drawer/unavailable);
  ClocktableSessionTest 13/0 (ENGINE_REQUIRED/UNAVAILABLE/TIMEOUT/FAILED
  до/без запроса); BufferListModel/Registry/Navigation тесты слота. ✔
- **AC-3** (JVM зелёные, instrumented точечно, флоу 105 автором, visual,
  перф): JVM 157/0 + 961/0; instrumented 10/0 + 106/0; Maestro 00,86,105
  PASS=3; visual light+dark прочитаны; перф 55/1917 мс зафиксирован
  (>100 мс — primary → docs/11). ✔
