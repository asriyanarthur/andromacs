# T-065: `outline/query` в мосте + клиентское декодирование

- **ID:** T-065
- **Статус:** `done`
- **Milestone:** M11
- **Связь со спецификацией:** S-011 (Фаза 3, FR-7)

## Контекст

Метод `outline/query` был описан в S-008, клиентский кодек
(`OutlineQueryResult{items}`, `OutlineItem{startLine,level,title}`) и типы
существовали, но мост отвечал `-32601`. Синтаксис запроса в S-008 не был
зафиксирован.

## Описание работы

- **Мост:** `outline/query{path,query}` → `{items:[{startLine,level,title}],
  truncated}`. Непустой query — org MATCH, интерпретируемый org
  (`org-map-entries`); пустой — все заголовки файла. Источник — индекс
  T-064, если файл в нём и mtime не изменился, иначе файл перечитывается.
  Заголовок без TODO/приоритета/тегов (тот же формат, что в agenda).
- **Ошибки:** traversal → `-32001`; нет файла / битый match →
  `-32602`; лимит (2000 entries и 60 KB) → `truncated`.
- **Клиент:** `OutlineQueryResult.truncated` (аддитивно), декодирование в
  `EmacsResultCodec`; неизвестные поля игнорируются.

## Acceptance criteria

- AC-1: `outline/query` отвечает по S-008-модели, пустой и MATCH-запрос — ✅
  (self-test 24–26, E2E ниже).
- AC-2: `LEVEL=2` в `unicode.org` → 2 элемента, в `todo.org` → 2 элемента — ✅.
- AC-3: клиентское декодирование и `truncated` — ✅ (`:core:emacs` тесты).
- AC-4: путь проверяется и на клиенте (`MirrorPath`), и в мосте — ✅.

## Необходимые тесты

- Elisp self-test: all-headlines/LEVEL/traversal.
- `:core:emacs`: косвенно через `OutlineQueryResult` (кодек) — поле
  `truncated` покрыто тестом `EmacsAgendaTest`.

## Риски

- Match-синтаксис — org MATCH, а не произвольный Elisp: это осознанно (безопасно
  и документируемо). Невалидный match org обычно просто ничего не находит.

## Зависимости

- От: T-064. На: T-066 (UI).

## Затронутые файлы

- `app/src/main/assets/emacs/andromacs-bridge.el`
- `core/emacs/.../EmacsProtocol.kt`, `EmacsResultCodec.kt`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано; реализовано и проверено (see T-066 E2E) |
