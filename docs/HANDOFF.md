# HANDOFF — точка возобновления (2026-12-07, после T-311 / T-316 / T-312 / T-313)

> Для продолжения в **чистом контексте**: прочитать этот файл, затем
> [STATE.md](STATE.md), [BACKLOG.md](BACKLOG.md) и task-файл задачи.

## Где мы

- Пакет M79/M80 клавиатурного слоя (спеки S-058/S-059) реализован в четырёх
  задачах, каждая — своим коммитом:
  - **T-311 (M79)** — страницы `C-v`/`M-v`: окно едет на `visible − 2` строки,
    курсор повестки остаётся, пока виден ([T-311](tasks/T-311-page-scroll-all-modes.md));
  - **T-316 (M80)** — Emacs-клавиатура просмотра версии: read-only поле с
    point/mark, `M-w`, страницы, `Alt+x` ([T-316](tasks/T-316-version-point-mark.md));
  - **T-312 (M79)** — isearch на всех поверхностях: панель повестки, мини-панель
    версии, `isearch-forward` в M-x повестки ([T-312](tasks/T-312-isearch-all-modes.md));
  - **T-313 (M79)** — `M-s o` = occur, префикс `M-s` ([T-313](tasks/T-313-meta-s-occur.md)).
- Независимое ревью пакета — отчёт
  [reviews/M79-M80-keys-isearch-review.md](reviews/M79-M80-keys-isearch-review.md);
  статус замечаний — в «Истории» task-файлов.
- **Не завершено: T-315 ч.2** (курсор/регион на outline, `*Occur*`,
  `*Clocktable*`, поиске) — прототип откачан в `git stash` (`stash@{0}`),
  подводные камни записаны в [T-315](tasks/T-315-list-selection.md) («История»,
  2026-12-07).
- **Ждут владельца:** dogfood-чек-листы T-310/T-314/T-315 ч.1/T-317 (из
  прошлой сессии) и T-311/T-316/T-312/T-313; решение по ADR-0024 (спека и
  task-файлы ещё не написаны); P-005 (OQ-048) — не начинать без команды.
- Новые открытые вопросы: [OQ-053](OPEN-QUESTIONS.md) (общий kill-ring на
  приложение), [OQ-054](OPEN-QUESTIONS.md) (`M-w` в повестке не снимает mark).

## Найдено и исправлено по ходу (было в T-310)

- В outline не был вставлен скрытый IME-хост — экранный слой на outline был
  мёртв (исправлен в T-311).
- Слушатель клавиш стоял только на скрытом поле: при фокусе в поле панели
  `C-s`/`C-g` не доходили. Перенесён на корень хоста (T-316); IME-поле —
  state-based с явной очисткой буфера.
- Поверхность `VERSION` стояла на списке версий (не-цель P-003 §7) —
  перенесена на просмотр версии (T-316).

## Порядок следующих задач

1. **T-315 ч.2** — курсор+регион на четырёх поверхностях через
   `surfaceKeys` хоста (прототип в stash; начать с чистого контекста и
   стабильного подхода к тесту копии).
2. Dogfood владельца по чек-листам четырёх задач → «принимаю» → закрытие
   M79/M80 (R-DEBT: не начинать новый milestone, зависящий от
   неподтверждённого поведения).
3. Спека + task-файлы по ADR-0024 (Emacs обязателен) — по команде владельца.

## Памятка по тестам клавиатурного слоя

- Помощники: `androidTest/.../ui/keys/ScreenKeyTestSupport.kt`
  (`pressScreenKey`, `focusScreenKeys`, `verticalScrollValue`).
- Классы с `focusScreenKeys()` обязаны иметь `@After closeSoftKeyboard()`
  (testing-flaky п.22/23).
- После чтения системного буфера обмена из instrumented-теста `waitUntil`/
  `assertIsDisplayed` «не досыпают» — чтение буфера ставить в конец теста.
- viewport меняется, пока IME поднимается по тапу: шаги страниц между
  нажатиями не обязаны совпадать — в тестах не сравнивать их точно.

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
- Деплой (R-DEPLOY): `:app:assembleDebug` → `cp` в
  `/Users/asriyanarthur/all/projects/2021-01-01 progs/` → sha256 → строка в
  [реестр](history/deployments.md).
