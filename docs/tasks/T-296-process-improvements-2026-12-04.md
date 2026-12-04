# T-296: Улучшения агентского флоу по ревью 2026-12-04 (пункты 1, 3–7)

- **ID:** T-296
- **Статус:** done
- **Milestone / связь:** сопровождение процесса (ревью флоу 2026-12-04, продолжение T-216/T-225/T-226)
- **Движок:** не применимо (процесс/инфраструктура, app-код не меняется)

## Контекст

Ревью агентского флоу 2026-12-04 выявило слабые места: самопроверка вместо
независимого ревью (прецедент S-053: 6 дефектов, включая blocker), архив в
живых документах (BACKLOG с done-строками, STATE впритык к 120 строкам),
немеханизированные триггеры регресса (прецедент testing-flaky п.21), приёмка
без чек-листа, метрика кругов без анализа причин, машинное окружение вне
репозитория. Владелец согласовал пункты 1, 3, 4, 5, 6, 7; пункт 2 (бэкап-remote)
делает сам позже. Запрет субагентов (2026-11-25) владелец разрешил снять.

## Описание работы (чек-лист)

- [x] 1. Независимое ревью: docs/15 — новый R-REVIEW-IND (ревьюер со свежим
  контекстом: спека + контракт + diff, отчёт в docs/reviews/); запрет
  субагентов снят (R-MODEL/R-PARALLEL ред.); исторические справки — в
  docs/history/process-notes.md; машинный AGENTS.md синхронизирован.
- [x] 3. Диета документов: таблица milestone M0–M67 из STATE → архив
  milestones/README.md (в STATE последние 5); done-задачи и исторические
  решения из BACKLOG → архив; docs-lint: STATE ≤80 строк, BACKLOG без
  done-строк в таблицах.
- [x] 4. Триггеры регресса: (а) pre-commit fixture-guard — правка seed-фикстур
  требует трейлер `Fixture-Check:` в сообщении коммита; (б) еженедельный
  регресс-гейт по расписанию (automation); (в) pre-commit запускает docs-lint
  при правках docs/.
- [x] 5. Dogfood-чек-лист: R-DEPLOY дополнен; раздел «Dogfood» в TEMPLATE-S и
  TEMPLATE (5–7 пунктов «действие → ожидание», привязка к AC).
- [x] 6. Таксономия кругов: при N>1 в истории задачи — причина каждого круга
  (контракт / среда / дефект / спека); R-MODEL ред.
- [x] 7. scripts/env.sh (автодетект JDK/SDK/adb, sourceable; run.sh использует
  его); scripts/visual-sanity.sh (установка APK с ожиданием commit, скриншоты
  light+dark, uiautomator dump, артефакты в out).

## Acceptance criteria

- AC-1: docs/15 содержит R-REVIEW-IND; запрет субагентов снят; канон не
  содержит отменённых ролей как действующих; история — в архиве.
- AC-2: STATE ≤80 строк, таблица milestone ≤5 последних; BACKLOG без
  done-строк; docs-lint проверяет оба правила и зелёный.
- AC-3: pre-commit hook: docs-lint при правках docs/; fixture-guard блокирует
  коммит seed-фикстур без трейлера `Fixture-Check:` (проверено тестовым
  коммитом/имитацией); install-hooks ставит оба хука.
- AC-4: automation еженедельного регресс-гейта создана (cron, MSK).
- AC-5: R-DEPLOY требует dogfood-чек-лист; шаблоны содержат раздел «Dogfood»
  и таксономию кругов.
- AC-6: `bash -n` всех новых/правленых скриптов; env.sh корректно детектит
  окружение на этой машине; run.sh с env.sh синтаксически валиден;
  visual-sanity.sh проверен живым прогоном на эмуляторе (артефакты
  light/dark PNG + hierarchy XML).
- AC-7: app-код не менялся → деплой APK не требуется (в истории зафиксировано).

## Проверки

- `./scripts/docs-lint.sh` — зелёный (включая новые проверки).
- `bash -n` для scripts/env.sh, scripts/visual-sanity.sh, .githooks/pre-commit,
  scripts/install-hooks.sh, .maestro/run.sh.
- Живой прогон visual-sanity.sh на эмуляторе (тёплый контур поднять на время
  проверки, погасить в конце блока — RAM-политика).
- Fixture-guard: имитация staged-фикстуры без трейлера → hook блокирует.
- НЕ запускать: полный connected/Maestro-сьют (процессная задача, app-код не
  менялся; регресс — по расписанию/запросу).

## Запреты

- Не менять app/, core/, rust/ — только процесс/скрипты/docs.
- Не выпускать APK (нет изменений продукта).
- Не амандить тела снапшотов docs/00–14.

## Dogfood

Не применимо: процессная задача, деплоя APK нет (app-код не менялся).

## Риски

- docs-lint ≤80 может конфликтовать с будущим ростом STATE → правило: таблица
  milestone в STATE только последние 5, остальное в архиве.
- Fixture-guard добавляет трение коммитам фикстур → обход осознанный:
  `git commit --no-verify` (как для pre-push).

## Затронутые файлы

- docs/15-agent-workflow.md, docs/STATE.md, docs/BACKLOG.md,
  docs/history/process-notes.md (новый), docs/history/milestones/README.md,
  docs/tasks/TEMPLATE.md, docs/tasks/TEMPLATE-S.md, этот файл;
- scripts/docs-lint.sh, scripts/env.sh (новый), scripts/visual-sanity.sh
  (новый), scripts/install-hooks.sh, .githooks/pre-commit (новый),
  .maestro/run.sh;
- CHANGELOG.md; машинный ~/.config/opencode/AGENTS.md (не коммитится).

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-04 | Создано по итогам ревью агентского флоу; владелец согласовал пункты 1, 3–7 (п.2 remote — за владельцем) |
| 2026-12-04 | Реализовано. Самопроверка по AC: AC-1 — docs/15 § «Роли и исполнение» (R-REVIEW-IND, R-PARALLEL/R-MODEL ред.), история — history/process-notes.md, AGENTS.md синхронизирован; AC-2 — STATE 66 строк / 5 milestone-строк, BACKLOG без done-таблиц, docs-lint 7/7 OK; AC-3 — pre-commit (docs-lint при staged docs/) и commit-msg (fixture-guard) проверены имитацией: block без трейлера rc=1, pass с трейлером rc=0, pass без фикстур rc=0; install-hooks ставит все три; AC-4 — automation `aut_24254f616001o0MUtElfVL5g3I`, cron «0 10 * * 0» MSK, next 2026-12-06; AC-5 — R-DEPLOY + разделы «Dogfood» в TEMPLATE/TEMPLATE-S; AC-6 — bash -n всех скриптов OK, env.sh детектит JDK17/SDK/adb, visual-sanity.sh живой прогон на emulator-5554: install-commit wait, am start (monkey на headless-AVD rc=251 — заменён), wait_ui по маркеру вместо sleep (первая версия ловила splash/чёрный экран — исправлено до коммита), снимки light+dark прочитаны — читаемая agenda, hierarchy XML оба; AC-7 — app/core/rust не тронуты, деплой не требуется. Круги: 1; primary (Qwen4 Max). Эмулятор и adb-server остановлены в конце блока; free 63%. |