# T-068: Закрытие M11 — регресс, STATE/BACKLOG/CHANGELOG, S-011 → implemented

> ред. 2026-12-09: настройка выключения Emacs убрана (ADR-0024, P-008).
> Упоминания ключей `emacs_engine_*`, ADR-0005 и «включите движок» ниже —
> исторические: то, что было сделано тогда (убрано в P-008).


- **ID:** T-068
- **Статус:** `done`
- **Milestone:** M11
- **Связь со спецификацией:** S-011 (AC-1…AC-6)

## Контекст

Задачи T-062…T-067 реализованы и проверены на эмуляторе; нужно закрыть
майлстоун по правилам SDD (docs/15-agent-workflow.md §7).

## Описание работы

- Регресс: `./gradlew test` (все JVM+Robolectric), `./scripts/check.sh`
  (test + lint + assembleDebug), ABI-split APK, размеры.
- E2E-доказательства собраны в отчёт и [docs/09](../09-emacs-bridge.md):
  agenda/build (UI «Agenda: Emacs»), file/index+file/changed (logcat
  reconcile), outline/query (меню outline), fallback после kill движка.
- Обновлены S-011 (accepted → implemented, уточнения), OQ-016 (закрыт),
  docs/09, BACKLOG (M11), STATE, CHANGELOG, roadmap.
- Проверено, что базовый UX не изменился: флаг `emacs_engine_enabled` по
  умолчанию `false`, `INTERNET` не объявлен, нативные пути сохранены.

## Acceptance criteria

- AC-1: S-011 `implemented`, AC-1…AC-6 отмечены по факту — ✅.
- AC-2: OQ-016 закрыт с решением (3 s, byte budget, `truncated`) — ✅.
- AC-3: документы синхронизированы (BACKLOG/STATE/CHANGELOG/roadmap/tasks) — ✅.
- AC-4: `./gradlew test` и `check.sh` зелёные; APK собирается для arm64+x86_64,
  размер не вырос значимо — ✅.
- AC-5: дефолт движка выключен, сеть не объявлена — ✅ (манифест, настройки).

## Необходимые тесты

- Полный регресс `:core:*` + `:app` + `check.sh`.
- Elisp self-test (36 проверок) против реального `libemacs.so`.

## Риски

- Instrumented-тесты (Compose UI диалога outline-запроса) не запускались —
  зафиксировано в STATE как открытый пункт.

## Зависимости

- От: T-062…T-067. На: M12 (write-path после spike T-067).

## Затронутые файлы

- `docs/specs/S-011-engine-semantic-methods.md`, `docs/OPEN-QUESTIONS.md`,
  `docs/09-emacs-bridge.md`, `docs/BACKLOG.md`, `docs/STATE.md`,
  `docs/14-roadmap.md`, `CHANGELOG.md`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано; M11 закрыт (885+ тестов, check.sh SUCCESS) |
