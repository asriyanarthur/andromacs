# T-092: Outline-query тракт — паритет с S-016 (FR-8/FR-9) + selftest match-выражений

> ред. 2026-12-09: настройка выключения Emacs убрана (ADR-0024, P-008).
> Упоминания ключей `emacs_engine_*`, ADR-0005 и «включите движок» ниже —
> исторические: то, что было сделано тогда (убрано в P-008).


- **ID:** T-092
- **Статус:** `done`
- **Milestone:** M51
- **Связь со спецификацией:** S-016 (FR-2, FR-8, FR-9; AC-2…AC-4; этап 3 плана §12)
- **Обоснование выбора движка:** Emacs-sidecar (org-match вне модели v1;
  деградация «движок выключен → запрос недоступен» допустима).
- **Исполнитель:** executor-pro (M: UI-состояния + selftest на реальном Emacs)

## Контекст

`outline/query` работает: `OutlineViewModel.runEngineQuery:563-612`
(Loading/Results/Failed/Unavailable, таймаут 3 с), мост
`andromacs-bridge--outline-items` передаёт org-match verbatim (match-выражения
и planning-фильтры — семантика org-map-entries, расширений моста не требует).
Gaps против S-016: (1) FR-8 — результат outline-запроса должен быть явно помечен
«Emacs» (проверить текущий UI результатов, добавить метку если нет);
(2) FR-9 — таймаут/ошибка: понятный текст «Emacs не ответил» + предложение
перезапуска (строки переиспользовать из agenda-тракта); (3) selftest моста
не покрывает match-выражения/planning.

## Описание работы

1. UI результатов outline-запроса (экран outline, секция engine-query):
   метка источника «(Emacs)» (строка + testTag `outline-query-source`),
   сообщения таймаут/ошибка в терминологии S-016 FR-9; кнопка сброса запроса
   уже есть (`clearEngineQuery`) — проверить доступность из UI.
2. `emacs/tests/andromacs-bridge-self-test.el`: кейсы outline/query с
   match-выражениями (TODO-ключ, тег, property) и planning-фильтром
   (SCHEDULED/DEADLINE) на существующих фикстурах `test-fixtures/org`.
3. Затронутые Maestro-флоу/testTags — обновить в рамках задачи (R-TRACE:
   письменная трассировка обязательна при правке флоу); сьют НЕ гонять.

## Acceptance criteria

- AC-1: результат outline-запроса помечен «Emacs»; нативный outline не смешан
  с движковым (FR-8). ✅ Метка «Результаты (Emacs)» (`outline_query_source`,
  testTag `outline-query-source`) в секции Results диалога, включая пустой
  результат; нативный список остаётся за диалогом нетронутым. Проверено
  скриншотами light+dark (`T/opencode/t092-visual/`) и uiautomator-dump
  (метка [183,1010][497,1052], ниже статус-бара).
- AC-2: таймаут/ошибка → понятное сообщение, приложение живо (FR-9);
  выключенный движок → Unavailable с пояснением (FR-7). ✅ Строки
  `outline_query_failed[_detail]` → «Emacs не ответил… Перезапустите движок
  в настройках.» (сообщение Emacs сохраняется в detail-варианте); Unavailable
  переиспользует `agenda_query_engine_required` («Нужен Emacs-движок:
  включите его в настройках.») — проверено вживую с выключенным движком
  (скриншот `t092-dark-unavailable.png`, приложение живо, outline на месте).
  Loading → «Emacs отвечает…» (§7 UX). Семантика VM/таймаута не менялась;
  живой таймаут не воспроизводился (движок отвечает <3 с) — текст проверен
  по коду/строкам. Сброс: новая кнопка «Сбросить запрос» (testTag
  `outline-query-clear`, строка `agenda_query_clear`) чистит состояние и поле,
  не закрывая диалог (тап проверен: Results → Idle); «Закрыть» по-прежнему
  сбрасывает запрос.
- AC-3: selftest моста зелёный, включая новые match/planning кейсы
  (`scripts/emacs-bridge-selftest.sh`, эмулятор с установленным APK). ✅
  44/44 PASS на встроенном Emacs 31.1 через adb run-as (+8 новых кейсов:
  TODO-ключ, тег с наследованием, 2 property, DEADLINE, SCHEDULED,
  planning+TODO). Предварительно кейсы сверены с локальным Emacs 31.1.
  Попутно закрыт ПРЕ-СУЩЕСТВОВАВШИЙ дефект harness'а: agenda-голшены ломались
  с T-150 (large-400k.org + large.org ≈ 2310 активных TODO > лимита 2000,
  алфавитный скан обрывался до planning.org) — в golden-блоке поднят
  `andromacs-bridge-entry-limit` (только тест, по образцу уже поднятого там
  байтового бюджета); оригинальный selftest на HEAD давал те же 7 падений
  локально — регресса от T-092 нет.
- AC-4: unit затронутых модулей зелёные; visual sanity (light+dark скриншоты
  секции запроса, bounds ниже статус-бара) — ДО отчёта. ✅
  `:app:testDebugUnitTest` 581/0; `:app:assembleDebug` PASS; скриншоты
  `T/opencode/t092-visual/t092-{light-results,dark-results,dark-unavailable}.png`
  прочитаны (фон/читаемость в обеих темах, диалог ниже статус-бара); тапы
  «Выполнить», «Сбросить запрос», строки результата (закрытие диалога и
  возврат к нативному outline) проверены. `:core:emacs` не затронут.

## Ключевые решения

- **Только UI-слой и строки**: `OutlineViewModel.runEngineQuery`, мост,
  протокол, agenda-тракт, InstrumentedEmacsEngine/EngineChoice не тронуты.
  Failed-тексты меняются на уровне строк (detail сохраняет сообщение Emacs —
  edge case S-016 §8 «код и текст ошибки от Emacs — пользователю»).
- **Сброс без закрытия**: `EngineQueryDialog` получил `onReset` →
  `clearEngineQuery` (отменяет и выполняющийся запрос); кнопка видна во всех
  состояниях кроме Idle, диалог остаётся открытым.
- **Maestro-флоу не правились**: ни один флоу не обращается к диалогу
  engine-запроса и его тегам (grep по `.maestro/`); новые теги
  `outline-query-source`/`outline-query-clear` добавлены, существующие не
  менялись → R-TRACE-трассировка не требуется (правок флоу нет).
- **Selftest-кейсы на существующих фикстурах** (`todo.org`, `properties.org`,
  `planning.org`), ожидания сверены с реальным Emacs до записи в тест;
  невалидные match org tolerates (ошибки нет) — error-кейс не добавлялся.

## Проверки

- `./gradlew :app:testDebugUnitTest` (+ `:core:emacs:test` если задет).
- visual sanity: установка APK на эмулятор, скриншоты light+dark, тап.
- `scripts/emacs-bridge-selftest.sh` (единственный adb-сценарий задачи).
- НЕ запускать: полный Maestro/connected-сьют, check-90.

## Запреты

- Не коммитить. Не менять семантику моста/протокола. Не трогать agenda-тракт
  (общие строки — только переиспользование). Демоны не останавливать.

## Затронутые файлы

- `app/.../feature/outline/` (UI результатов запроса), `app/src/main/res/values/strings.xml`,
  `emacs/tests/andromacs-bridge-self-test.el`, затронутые `.maestro/*.yaml`.

## Зависимости

- От: T-091 (декоратор уже логирует вызовы); на: T-097 (гейт).

## Оценка сложности

M.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-22 | Создано (primary): match-выражения мост уже поддерживает, задача — паритет UX/диагностики и selftest |
| 2026-11-22 | Реализовано: метка «Результаты (Emacs)» (testTag `outline-query-source`), FR-9-строки «Emacs не ответил… перезапустите движок в настройках», Unavailable через `agenda_query_engine_required`, Loading «Emacs отвечает…», кнопка «Сбросить запрос» (`outline-query-clear`, сброс без закрытия диалога); +8 selftest-кейсов outline/query (TODO-ключ/тег/property×2/DEADLINE/SCHEDULED/planning+TODO) на существующих фикстурах; поднят entry-limit в golden-блоке selftest (пре-существ. поломка от T-150, 7 падений оригинала подтверждены локально). Проверки: `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew :app:testDebugUnitTest :app:assembleDebug` — BUILD SUCCESSFUL, app 581/0; `scripts/emacs-bridge-selftest.sh` — 44/44 PASS (эмулятор andromacs_test, встроенный Emacs 31.1, adb run-as); visual sanity light+dark+unavailable: `T/opencode/t092-visual/` (скриншоты прочитаны, bounds ниже статус-бара, тапы Выполнить/Сброс/строка результата проверены). Maestro-флоу не правились (диалог не покрыт флоу; R-TRACE не требуется). Отклонения: entry-limit в golden-блоке selftest — тест-онли фикс пре-существ. дефекта harness'а (AC-3 иначе недостижим); живой таймаут не воспроизводился (движок <3 с), FR-9-текст проверен по строкам/коду. Память free 43%, тёплый контур сохранён (демоны/эмулятор не останавливались). Круги: 1; executor-pro qwen4-max-preview |
