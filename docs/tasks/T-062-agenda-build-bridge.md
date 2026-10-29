# T-062: `agenda/build` в мосте + self-test + E2E

- **ID:** T-062
- **Статус:** `done`
- **Milestone:** M11
- **Связь со спецификацией:** S-011 (Фаза 1, FR-1…FR-4, AC-1, AC-2, AC-4)

## Контекст

Мост реализовывал только `hello`/`status`/`cancel`/`shutdown` (S-010), поэтому
agenda всегда строилась нативно. Клиент (`EmacsAgendaSource`, `AgendaLoader`,
метка «Agenda: Emacs», fallback) был готов ещё в T-048/T-049.

## Описание работы

- `andromacs-bridge.el`: обход зеркала (`filesDir/mirror`, корень = каталог с
  `state.tsv`), пути на проводе — относительно корня; org загружается лениво
  (первый запрос), `org-map-entries` с MATCH из запроса.
- Заголовки: `path`, `startLine` (0-based, как нативный парсер), `title` (без
  TODO/приоритета/тегов; хвостовой `[#A]` срезается как в T-021), `todo`,
  `date` (ISO `YYYY-MM-DD`; DEADLINE важнее SCHEDULED, в т.ч. когда они на
  разных строках planning-блока), `truncated`.
- Пустой query = «все активные TODO» (не DONE), как нативный путь; непустой —
  org MATCH без клиентской интерпретации.
- Self-test `emacs/tests/andromacs-bridge-self-test.el` (36 проверок, golden на
  `test-fixtures/org/`, кириллица, ошибки, лимиты) + раннер
  `scripts/emacs-bridge-selftest.sh` (run-as, реальный `libemacs.so`).
- E2E на эмуляторе: agenda в приложении помечена «Agenda: Emacs», записи
  совпадают с fixtures; после kill движка — «нативная · Emacs не ответил».

## Acceptance criteria

- AC-1: `agenda/build` возвращает `AgendaBuildResult` с корректными entries для
  fixtures — ✅ (self-test + UI).
- AC-2: UI показывает «Agenda: Emacs» — ✅.
- AC-3: падение движка → нативный agenda с пометкой — ✅.
- AC-4: `hello`/`status` не сломаны — ✅ (self-test, регресс).

## Необходимые тесты

- Elisp self-test (36 проверок) на эмуляторе против реального бинарника.
- Клиентские JVM-тесты (T-063) — без изменений протокола.

## Риски

- Скорость org в batch: измерено 0.52 s на холодную (старт + org + 2 запроса,
  3 файла), 0.83 s на fixture-корпусе с 1009 entries.
- Не-ASCII: покрыто `unicode.org` (заголовок «Написать отчёт» проходит
  JSON-сериализацию).

## Зависимости

- От: S-010 (инфраструктура). На: T-063…T-068.

## Затронутые файлы

- `app/src/main/assets/emacs/andromacs-bridge.el`,
  `emacs/tests/andromacs-bridge-self-test.el`,
  `scripts/emacs-bridge-selftest.sh`, `docs/09-emacs-bridge.md`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано; реализовано и проверено на эмуляторе arm64 |
