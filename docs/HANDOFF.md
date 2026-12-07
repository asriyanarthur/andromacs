# HANDOFF — точка возобновления (2026-12-07, после T-329)

> Для продолжения в **чистом контексте**: прочитать этот файл, затем
> [STATE.md](STATE.md), [BACKLOG.md](BACKLOG.md) и task-файл задачи.

## Где мы

- **M79 закрыт 2026-12-07 («ок» владельца по dogfood):** клавиатурный слой
  S-058 (T-310…T-313) — [архив M79](history/milestones/M79.md); ревью —
  [отчёт](reviews/M79-M80-keys-isearch-review.md).
- **M80 открыт:** T-314…T-324 реализованы, AC ожидает; **дефект dogfood у
  владельца (описание не записано — решение «чинить позже»)** — при старте
  фикса запросить описание, создать fix-задачу; полный регресс пакета
  M79/M80 и закрытие M80 — после фикса.
- **M81 (P-006 фаза A)** — спека [S-060](specs/S-060-unified-input-layer.md),
  задачи T-325…T-331. **Закрыты:** спайк T-325 (хорды ЙЦУКЕН, Back,
  TYPE_NULL — OQ-S060-1/2/3); T-326 (`:core:keys`); T-327 (KeyHostView +
  хук); T-328 (повестка, `4101888`, dogfood «работает 1-6 все пункты»);
  **T-329 (`670e677`, деплой `bf6e832`) — все пять read-only поверхностей
  на KeyHostView, `EmacsKeyboardHost`/`EmacsScreenKey` удалены, OQ-055
  закрыт (d10-репро зелёный), осадок T-328 (KeysReviewReproTest повестки)
  закрыт; два скрытых дефекта найдено и закрыто: фокус-каскад при
  навигации (initial focus полю редактора → IME сам + первый Back съеден;
  фикс `releaseFocusForNavigation()`) и инъекция с instr-потока
  (`CalledFromWrongThreadException`; хук теперь ждёт main).**
- **Ждёт dogfood:** сборка `bf6e832` (реестр деплоев) — чек-лист пяти
  поверхностей: [T-329 § Dogfood](tasks/T-329-readonly-surfaces-migration.md).
- **Долг подтверждения (R-DEBT): M80** — при старте нового milestone после
  T-330/T-331 запросить dogfood M80+M81 у владельца.

## Порядок следующих шагов

1. **T-330 (редактор-адаптер):** задача
   [T-330-editor-keymap-adapter.md](tasks/T-330-editor-keymap-adapter.md).
   `BasicTextField` остаётся; его key-события
   и вставки — через адаптер в общий Keymap (S-060 FR-7); `MetaPrefix` уйдёт
   с миграцией редактора; редакторские заплатки
   `imeStaleSelection`/эхо-защиты остаются (P-006 §3). Готовые точки:
   `releaseFocusForNavigation()` — паттерн для навигационных выходов
   редактора; `panelKeysForward` уже используется его панелями?
   (проверить: у редактора свои поля панелей, FR-6).
2. **T-331 (гейт M81):** R-REVIEW-IND (свежий ревьюер: спека S-060 + контракт
   T-325…T-331 + diff `4101888..HEAD`) → полный регресс (check.sh →
   connected → Maestro полный → check-90 → перф: повестка 1413, outline
   400k) → деплой → dogfood-чек-лист T-329 § Dogfood (пять поверхностей).
3. По слову владельца — фикс дефекта M80 (описание запросить) и закрытие
   M80 с пакетным регрессом.
4. Фазы B/C (S-061/S-062) — спеки после dogfood M81.

## Памятка по тестам клавиатурного слоя

- Инъекция `performKeyInput(KeyCode…, ctrl/alt/shift)` — единственный путь
  в instrumented-тестах мигрированных поверхностей (S-060 FR-11); хук сам
  дожидается main (урок SearchScreenTest.ctrlS).
- **Анимации не мгновенные:** после инъекции страниц/движений —
  `composeRule.waitForIdle()` (урок VersionViewScreenTest.ctrlV).
- Ассерты геометрии страниц: viewport БЕЗ IME (инъекция клавиатуру не
  поднимает) — «конец списка» = `totalItemsCount − visible`; прежние
  калибровки «на глаз» (">50") держали IME-сжатый вьюпорт тапа.
- `assertHostFocused("…-key-host")` — фокус-ассерты; теги хостов:
  `outline/occur/clocktable/search/version-key-host`.
- Вью-уровень (окна ЙЦУКЕН, Back не потребляется) — `KeyHostTest`;
  `performImeText`/`performCyrillicChord` — коммиты через настоящий View.
- Чтение системного буфера — последним в тесте (testing-flaky п.22).

## Машинные заметки

- `. scripts/env.sh` перед Gradle (JDK/SDK/adb/эмулятор).
- JVM: `./gradlew :app:testDebugUnitTest :core:keys:test :core:editor:test`.
- Instrumented (R-INSTR), только затронутые классы:
  `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=<FQCN>`.
- **Флейк-реестр:** [testing-flaky.md](testing-flaky.md) — сверяться ДО
  расследования падений; известный флейк
  `AgendaScreenTest.systemBack_undoTodoFilter_keepsAgendaAlive`.
- **Краш владельца без logcat:** просить `diagnostics-crash.log` ФАЙЛОМ
  (стек + хвост журнала, T-323).
- **Урок T-329 (фокус-каскад):** утилизация сфокусированного View при
  навигации передаёт Android-фокус корню → Compose выдаёт initial focus
  первому фокусируемому узлу следующего экрана → IME сам + первый Back
  съеден. Любой навигационный выход с host-экрана — сначала
  `hostController.releaseFocusForNavigation()`.
- Деплой (R-DEPLOY): `:app:assembleDebug` → `cp` в
  `/Users/asriyanarthur/all/projects/2021-01-01 progs/` → sha256 → строка в
  [реестр](history/deployments.md). Сборка после коммита.
- ntfy-пуш и пути — машинная копия `~/.config/opencode/AGENTS.md`.
