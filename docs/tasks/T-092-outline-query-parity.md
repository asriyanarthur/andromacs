# T-092: Outline-query тракт — паритет с S-016 (FR-8/FR-9) + selftest match-выражений

- **ID:** T-092
- **Статус:** `todo`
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
  с движковым (FR-8).
- AC-2: таймаут/ошибка → понятное сообщение, приложение живо (FR-9);
  выключенный движок → Unavailable с пояснением (FR-7).
- AC-3: selftest моста зелёный, включая новые match/planning кейсы
  (`scripts/emacs-bridge-selftest.sh`, эмулятор с установленным APK).
- AC-4: unit затронутых модулей зелёные; visual sanity (light+dark скриншоты
  секции запроса, bounds ниже статус-бара) — ДО отчёта.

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