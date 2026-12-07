# HANDOFF — точка возобновления (2026-12-07, после T-321/T-322 и P-006)

> Для продолжения в **чистом контексте**: прочитать этот файл, затем
> [STATE.md](STATE.md), [BACKLOG.md](BACKLOG.md) и task-файл задачи.

## Где мы

- **Пакет M79/M80 реализован целиком, ждёт dogfood владельца и закрытия**
  (чек-листы — в task-файлах): T-310/T-311/T-312/T-313/T-314/T-315 ч.1/
  T-316/T-317 (прошлые сессии) + **T-321** (`M-w` повестки снимает mark,
  OQ-054) + **T-322** (общий kill-ring на приложение, OQ-053). Ревью
  M79/M80 — [отчёт](reviews/M79-M80-keys-isearch-review.md) (1 blocker/7
  major исправлены, D-9 — не дефект, D-10 — частично); ревью T-317 —
  [T-317-review.md](reviews/T-317-review.md).
- **T-315 ч.2 решено влить в P-006** (решение владельца 2026-12-07):
  row-модель superseded символьным point; прототип остался в
  `git stash` (`stash@{0}`, «WIP T-315 ч.2») как справочник (уроки
  clipboard-флейка, фокуса поля поиска, clocktable-Text).
- **Следующий большой пакет — [P-006](proposals/P-006-everything-is-a-buffer.md)
  «Everything is a buffer»** (решения владельца 2026-12-07, OQ-048/OQ-055;
  R-ARCH-консультация проведена, отчёт свёрнут в proposal). Фазы:
  A) слой ввода P-005 (S-060, M81) → B) буферные списки с символьным
  point/mark, тап = point (S-061, M82) → C) командный keymap повестки
  (S-062, M83). Старт спек/кода — **после закрытия M79/M80 по dogfood**
  (R-DEBT ≤2) и «ок» владельца по proposal (вопросы — P-006 §9).
- Спека + task-файлы по ADR-0024 (Emacs обязателен) — по команде
  владельца; P-005 больше не «отложен» — он фундамент P-006.

## Порядок следующих шагов

1. **Dogfood владельца** по чек-листам десяти задач (свежая сборка из
   реестра) → «принимаю» → закрытие M79/M80.
2. «Ок» по [P-006](proposals/P-006-everything-is-a-buffer.md) → спеки
   S-060…S-062 + task-файлы (R-TASK) → M81 со спайком на устройстве
   (Back-гейт и хорды ЙЦУКЕН — P-006 §5).
3. Спека по ADR-0024 — по команде владельца.

## Памятка по тестам клавиатурного слоя

- Помощники: `androidTest/.../ui/keys/ScreenKeyTestSupport.kt`
  (`pressScreenKey`, `focusScreenKeys`, `verticalScrollValue`).
- Классы с `focusScreenKeys()` обязаны иметь `@After closeSoftKeyboard()`
  (testing-flaky п.22/23).
- После чтения системного буфера обмена из instrumented-теста `waitUntil`/
  `assertIsDisplayed` «не досыпают» — чтение буфера ставить в конец теста.
- viewport меняется, пока IME поднимается по тапу: шаги страниц между
  нажатиями не обязаны совпадать — в тестах не сравнивать их точно.
- Общий kill-ring: в тесты поверхностей передавать свой инстанс
  (`killRing = KillRing()`), в AppRoot — `container.killRing` (T-322).

## Машинные заметки

- `. scripts/env.sh` перед Gradle (JDK/SDK/adb/эмулятор).
- JVM: `./gradlew :app:testDebugUnitTest :core:editor:test`.
- Instrumented (R-INSTR), только затронутые классы:
  `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=<FQCN>`.
- **Известный флейк:** `AgendaScreenTest.systemBack_undoTodoFilter_keepsAgendaAlive`
  (IME/панель) и разово `weekView_showsAllSectionsWithDayHeaders` в
  мультиклассовом прогоне — [testing-flaky.md](testing-flaky.md).
- **Урок T-310:** не делать `focusable()` на корне экрана — Compose снимает
  фокус по системному «Назад» и потребляет событие.
- **Краш владельца без logcat** (dogfood T-322 п.2, 2026-12-07): приложение
  закрывалось, в журнале следов нет. Сборки с T-323 пишут
  `diagnostics-crash.log` (стек + хвост журнала) рядом с `diagnostics.log`;
  `diagnostics.log` — append-файл и переживает процесс: при разборе крашей
  владельца просить ФАЙЛ целиком, а не копию с экрана диагностики.
- Деплой (R-DEPLOY): `:app:assembleDebug` → `cp` в
  `/Users/asriyanarthur/all/projects/2021-01-01 progs/` → sha256 → строка в
  [реестр](history/deployments.md).
