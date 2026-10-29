# T-060: Мост NDJSON/JSON-RPC для встроенного Emacs

- **ID:** T-060
- **Статус:** `done`
- **Milestone:** M10
- **Связь со спецификацией:** S-010 (FR-9), S-008

## Контекст

Встроенный Emacs запускается как `emacs -Q --batch -l <init>`. Нужен elisp-модуль,
который читает NDJSON-строки из stdin и отвечает JSON-RPC 2.0, не требуя GUI и не
загрязняя stdout диагностикой.

## Описание работы

- `app/src/main/assets/emacs/andromacs-bridge.el` (GPL-3.0-or-later, т.к.
  загружается внутрь Emacs):
  - чтение строки: `(read-string "")` (в batch-режиме читает stdin; `read-line`
    в Emacs 31 отсутствует — проверено на устройстве);
  - запись: `send-string-to-terminal` + `\n` (гарантированный flush, иначе
    пайп буферизуется);
  - `json-parse-string`/`json-serialize` (ключи — plain symbols), `:false`/`:null`
    для JSON-литералов;
  - методы `hello` (protocolVersion «1», engineVersion «GNU Emacs 31.1 /
    andromacs-bridge 1»), `status` (available/busy/tasks), `cancel` (no-op),
    `shutdown` (ответ + выход); остальные — `-32601`; битый JSON — `-32700`;
    внутренняя ошибка — `-32603` без падения цикла;
  - EOF → выход; диагностика только в stderr.
- Проверка с реальным бинарником Termux на эмуляторе (строки hello/status и
  интерактивная подача), затем — через приложение (T-061).

## Acceptance criteria

- AC-1: `hello` возвращает protocolVersion/engineVersion, которые декодирует
  `EmacsResultCodec.hello`.
- AC-2: `status` возвращает `available=true`, `busy=false`, `tasks=[]`
  (декодируется `EmacsResultCodec.status`).
- AC-3: неизвестный метод → `-32601`; невалидный JSON → `-32700`; процесс не
  падает.
- AC-4: stdout содержит только JSON-строки (по одной на запрос); EOF и
  `shutdown` завершают процесс с кодом 0.
- AC-5: проверено с настоящим `libemacs.so` (не только «на бумаге»).

## Definition of done

- AC выполнены; файл в асетах; документы обновлены.

## Необходимые тесты

- Ручная/E2E проверка на эмуляторе (adb push + pipe, затем через приложение).
  JVM-тест невозможен без эмулятора; поведение фиксируется в docs/09.

## Риски

- Batch-режим Emacs и stdin: разные версии/сборки ведут себя по-разному →
  проверено на реальном бинарнике 31.1; при обновлении версии — повторный прогон.
- Буферизация stdout → `send-string-to-terminal`.

## Зависимости

- От: T-058 (бинарник), T-059 (запуск). На: T-061.

## Оценка сложности

M

## Затронутые файлы

- `app/src/main/assets/emacs/andromacs-bridge.el`, `docs/09-emacs-bridge.md`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано; выполнено в M10 (см. STATE/CHANGELOG) |
