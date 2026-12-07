# HANDOFF — точка возобновления (2026-12-07, после T-330)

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
  хук); T-328 (повестка, `4101888`); T-329 (пять read-only поверхностей,
  `670e677`/деплой `bf6e832`; OQ-055 закрыт, d10-репро зелёный; фокус-каскад
  и instr-поток — найдено и закрыто); **T-330 (редактор-адаптер,
  `24b22de`/деплой `531c075`) — все команды редактора через общий Keymap
  (режим EDITOR, BasicTextField остаётся владельцем ввода);
  `EmacsKeys.kt`/`MetaPrefix.kt` удалены.**
- **Ждёт dogfood:** сборка `531c075` (реестр деплоев) — чек-лист
  [T-331 § Dogfood](tasks/T-331-m81-gate.md) п.1–6; редактор — п.4,
  хорды ЙЦУКЕН — п.5.
- **Долг подтверждения (R-DEBT): M80 + M81** — при старте нового milestone
  запросить dogfood M80+M81 у владельца.

## Порядок следующих шагов

1. **T-331 (гейт M81):** R-REVIEW-IND (свежий ревьюер: спека S-060 + контракты
   T-325…T-330 + diff `4101888..HEAD`) → полный регресс (check.sh →
   connected → Maestro полный → check-90 → перф: повестка 1413, outline
   400k) → деплой → dogfood-чек-лист T-331 § Dogfood (п.1–6; предыдущая
   сборка T-330 уже у владельца — сравнение поведения редактора).
2. По слову владельца — фикс дефекта M80 (описание запросить) и закрытие
   M80 с пакетным регрессом.
3. Фазы B/C (S-061/S-062) — спеки после dogfood M81.

## Памятка по тестам клавиатурного слоя

- Инъекция `performKeyInput(KeyCode…, ctrl/alt/shift)` — путь хоста
  read-only поверхностей; редактор (T-330) — тот же хук через
  `KeyHostRegistry` (контроллер без View, FR-11).
- Редактор (T-330): `performKeyPress`/`performTextInput` тоже остаются
  валидными — они идут по реальному пути (preview-адаптер / IME-коммит).
- **Анимации не мгновенные:** после инъекции страниц/движений —
  `composeRule.waitForIdle()` (урок VersionViewScreenTest.ctrlV).
- Ассерты геометрии страниц: viewport БЕЗ IME (инъекция клавиатуру не
  поднимает) — «конец списка» = `totalItemsCount − visible`.
- `assertHostFocused("…-key-host")` — фокус-ассерты host-поверхностей;
  теги: `outline/occur/clocktable/search/version-key-host`.
- Вью-уровень (окна ЙЦУКЕН, Back не потребляется) — `KeyHostTest`;
  `performImeText`/`performCyrillicChord` — коммиты через настоящий View
  (редактору не подходят: у него нет View-хоста).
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
- **Урок T-329 (фокус-каскад):** навигационный выход с host-экрана —
  сначала `hostController.releaseFocusForNavigation()`. Редактору это не
  нужно (нет host-View; вход в host-экраны берёт фокус сам).
- Деплой (R-DEPLOY): `:app:assembleDebug` → `cp` в
  `/Users/asriyanarthur/all/projects/2021-01-01 progs/` → sha256 → строка в
  [реестр](history/deployments.md). Сборка после коммита.
- ntfy-пуш и пути — машинная копия `~/.config/opencode/AGENTS.md`.
