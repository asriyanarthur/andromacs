# HANDOFF — точка возобновления (2026-12-07, после закрытия M79 и старта M81)

> Для продолжения в **чистом контексте**: прочитать этот файл, затем
> [STATE.md](STATE.md), [BACKLOG.md](BACKLOG.md) и task-файл задачи.

## Где мы

- **M79 закрыт 2026-12-07 («ок» владельца по dogfood):** клавиатурный слой
  S-058 (T-310…T-313) — [архив M79](history/milestones/M79.md); ревью —
  [отчёт](reviews/M79-M80-keys-isearch-review.md) (круг 2 `127be29`:
  1 blocker/7 major закрыты; D-10 — частично → OQ-055).
- **M80 открыт:** T-314…T-324 реализованы, AC ожидает; **дефект dogfood у
  владельца (описание не записано — решение «чинить позже»)** — при старте
  фикса запросить описание, создать fix-задачу; полный регресс пакета
  M79/M80 и закрытие M80 — после фикса.
- **M81 (P-006 фаза A) стартовал** («приступай к следующим шагам»,
  2026-12-07): P-006 accepted, спека [S-060](specs/S-060-unified-input-layer.md),
  задачи [T-325](tasks/T-325-keyhost-spike.md)…[T-331](tasks/T-331-m81-gate.md)
  созданы (R-TASK). **Спайк T-325 закрыт 2026-12-07** — вердикты в
  [task-файле](tasks/T-325-keyhost-spike.md): хорды ЙЦУКЕН подтверждены
  (коммит в окне DOWN→UP), латиница — key-события с metaState (0x3000
  Ctrl / 0x12 Alt), TYPE_NULL не нужен (OQ-S060-1/3 закрыты), привязка
  живёт через поворот; Back-гейт — инструментированные тесты T-328/T-329;
  код спайка — ветка `spike/t-325-keyhost`, в main не вливается.
  Порядок дальше: **T-326 ядро `:core:keys`** (нормализатор: key-событие с
  metaState + коммит в окне) → T-327 KeyHostView → T-328 повестка →
  T-329 пять read-only → T-330 редактор → T-331 гейт. Фазы B/C
  (S-061/S-062, M82/M83) — спеки после dogfood M81.
- Спека + task-файлы по ADR-0024 (Emacs обязателен) — по команде
  владельца.

## Порядок следующих шагов

1. **T-329** — пять read-only поверхностей (outline → occur → clocktable →
   поиск → версия) атомарно per-surface на KeyHostView; Back-гейты —
   инструментированные; финальный коммит — удаление `EmacsKeyboardHost`/
   `EmacsScreenKey`. Затем T-330 (редактор-адаптер) и гейт T-331.
   Факты спайка T-325 + повестки T-328: латиница/аппаратная — key-события с
   metaState (0x3000 Ctrl, 0x12 Alt); ЙЦУКЕН — коммит в окне DOWN→UP;
   диалог/панель — `clearFocus()` хоста, иначе первый Back съедает IME.
2. T-330 KeyHost-адаптер редактора (BasicTextField остаётся), гейт T-331
   (R-REVIEW-IND + полный регресс + dogfood).
3. По слову владельца — фикс дефекта M80 (описание запросить) и закрытие
   M80 с пакетным регрессом.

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
- В M81 тесты мигрируют на хук инъекции `performKeyInput` (S-060 FR-11);
  `focusScreenKeys`/`emacs-ime-field` умирают вместе с полями.

## Машинные заметки

- `. scripts/env.sh` перед Gradle (JDK/SDK/adb/эмулятор).
- JVM: `./gradlew :app:testDebugUnitTest :core:editor:test`.
- Instrumented (R-INSTR), только затронутые классы:
  `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=<FQCN>`.
- **Известный флейк:** `AgendaScreenTest.systemBack_undoTodoFilter_keepsAgendaAlive`
  (IME/панель) и разово `weekView_showsAllSectionsWithDayHeaders` в
  мультиклассовом прогоне — [testing-flaky.md](testing-flaky.md).
- **Краш владельца без logcat** (dogfood T-322 п.2): сборки с T-323 пишут
  `diagnostics-crash.log` (стек + хвост журнала) рядом с
  `diagnostics.log` (append-файл, каталог `getExternalFilesDir(null)`);
  при разборе крашей владельца просить ФАЙЛ целиком, а не копию с экрана
  диагностики. Кнопки share файла на экране диагностики нет — только
  копия сводки в буфер.
- **Урок T-310:** не делать `focusable()` на корне экрана — Compose снимает
  фокус по системному «Назад» и потребляет событие; для View-хоста (S-060)
  проверяется Back-гейтом отдельно (спайк T-325).
- Деплой (R-DEPLOY): `:app:assembleDebug` → `cp` в
  `/Users/asriyanarthur/all/projects/2021-01-01 progs/` → sha256 → строка в
  [реестр](history/deployments.md). Спайк деплоится с ветки (коммит на
  ветке честный, в main не вливается).
