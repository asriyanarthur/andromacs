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
- **M81 (P-006 фаза A)** — спека [S-060](specs/S-060-unified-input-layer.md),
  задачи T-325…T-331. **Закрыты: спайк T-325** (хорды ЙЦУКЕН подтверждены:
  коммит в окне DOWN→UP; TYPE_NULL не нужен; Back не потребляется;
  OQ-S060-1/2/3 закрыты); **T-326** (`:core:keys` — 33 JVM-теста);
  **T-327** (KeyHostView + адаптер + хук инъекции, `f0efa8e` — 6 JVM +
  10 instrumented); **T-328** (`4101888` — повестка атомарно на KeyHostView,
  dogfood владельца «работает 1-6 все пункты», 125 instrumented + Maestro
  00/70 зелёные).
- **T-329 В РАБОТЕ — точка возобновления (незакоммичено):**
  1. Рабочее дерево: `OutlineScreen.kt` — миграция outline на KeyHost
     **внесена и компилируется** (BUILD SUCCESSFUL); `KeyHost.kt` — общие
     хелперы (`showKeyboardFromTap`/`hideKeyboard`/`Modifier.panelKeysForward`
     — экранные C-s/C-r/C-g при фокусе поля панели). Оба файла НЕ в коммите.
  2. Осталось по outline: миграция тестов `OutlineScreenTest`
     (`focusScreenKeys()` → удалить вызовы — фокус у хоста с входа;
     `pressScreenKey(Key.X, ctrl=…)` → `performKeyInput(KeyCode.X, ctrl=…)`,
     хелпер `Key.toKeyCode()` уже есть в ScreenKeyTestSupport) +
     `KeysReviewReproTest`: d10-тесты снять с `@Ignore` (OQ-055 закрывается
     на read-only поверхностях); прогнать оба класса на эмуляторе; атомарный
     коммит outline.
  3. Затем по тому же шаблону: occur → clocktable → search (чистое
     наследование root; `M-s` погасить `Binding.Absorb` — у них occur не
     было); version (собственная таблица `runVersionKey` → биндинги, см.
     разведку в T-329); финальный коммит — удаление `EmacsKeyboardHost.kt`/
     `EmacsScreenKey.kt` (потребителей grep-проверить; `MetaPrefix.kt`
     остаётся — им пользуется редактор до T-330).
  4. Диалоги: при открытии гасить фокус хоста (`clearFocus()`) — иначе
     первый Back съедает IME-связь (урок T-328: ImeTracker
     HIDE_SOFT_INPUT_BY_BACK_KEY); повестка делает это в эффекте
     `dialogOpen` — для read-only поверхностей проверь их диалоги (mx-sheet
     есть везде).
- Спека + task-файлы по ADR-0024 (Emacs обязателен) — по команде владельца.

## Порядок следующих шагов

1. **T-329 (продолжение):** докоммитить outline (тесты → прогон → атомарный
   коммит) → occur/clocktable/search/version по шаблону → удаление старого
   хоста → T-330 (редактор-адаптер) → гейт T-331 (R-REVIEW-IND + полный
   регресс + деплой + dogfood).
2. По слову владельца — фикс дефекта M80 (описание запросить) и закрытие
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
