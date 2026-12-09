# S-045: org-clocktable — ASCII-таблица затраченного времени (детализация S-043 FR-11)

> ред. 2026-12-09: настройка выключения Emacs убрана (ADR-0024, P-008).
> Упоминания ключей `emacs_engine_*`, ADR-0005 и «включите движок» ниже —
> исторические: то, что было сделано тогда (убрано в P-008).


- **ID:** S-045
- **Ред. S-049 (M66, 2026-12-03):** палитра `*Clocktable*` выровнена с
  реестром — +`org-capture`, `org-agenda-list`, `project-replace`,
  `project-query-replace-regexp` (4 → 8 при живых колбэках); состав задаётся
  `forMode(CLOCKTABLE)`.
- **Статус:** `accepted` (2026-11-23 — детализация S-043 FR-11, принята
  владельцем в составе S-043; решения primary по делегации владельца)
- **Связанные ADR:** 0005 (Emacs опционален — clocktable требует движок,
  как org-query), 0017 §4 («хвост» семантики), 0023 (мост read-only)
- **Milestone:** M59
- **Ред. закрытия M59 (2026-12-02):** AC-1…AC-4 приняты владельцем
  («принимаю») — [M59](../history/milestones/M59.md); dogfood-фикс T-276
  подтверждён на устройстве.
- **Ред. dogfood (2026-12-02, T-276):** `clock/table` перед отчётом
  нормализует legacy-компактные закрытия `CLOCK: [start]--HH:MM` (старый
  формат T-052) в полные `[start]--[end]` во временных копиях (зеркало
  read-only); `ClockEngine.clockOut` теперь всегда пишет полный timestamp,
  потому что `org-clock-sum`/clocktable понимает только два полных
  timestamp'а.
- **Правит/дополняет:** S-009 FR-3 (clocking → отчёты), S-011 (методы
  моста +1), S-038 (реестр M-x +1), S-041 (буфер-модель *Clocktable*);
  OQ-014 закрывается (clock-отчёты реализуются)
- **Автор/дата:** primary (agent), 2026-11-23

## 1. Проблема

CLOCK-строки пишет/читает Kotlin ClockEngine (totals на файл), но
сводной таблицы времени нет; org-clocktable — семантика Emacs вне
модели v1 (Rust-парсер clock не знает). Владелец просит кнопку
org-clocktable (пункт 11).

## 2. Цель

M-x `org-clocktable` → диалог scope/block → буфер `*Clocktable*`
(read-only) с ASCII-таблицей org-clocktable. Движок: Emacs-sidecar,
новый read-only метод моста `clock/table` (версия моста 7).

## 3. Не-цели

- Вставка таблицы в файл (write-proposal ADR-0023) — не v1 (OQ-S043-8).
- Нативный clock-парсер в Rust-модели — не делаем (семантика «хвоста»,
  ADR-0017 §4; ClockEngine остаётся для clock-in/out).
- Time-grid/сложные :step/:properties org-clocktable — базовый набор
  (scope file/all, block today/thisweek, step day); расширение по
  запросу.
- Работа без движка — честное сообщение (как org-query, T-055).

## 4. Пользовательские сценарии

- US-86. M-x org-clocktable → диалог: scope (текущий файл / все файлы
  зеркала), block (сегодня / эта неделя) → «Построить» → буфер
  `*Clocktable*` с ASCII-таблицей (моноширинный, как occur).
- US-87. Движок выключен → сообщение «нужен Emacs-движок» (паттерн
  org-query), таблица не строится.
- US-88. Повторный вызов обновляет таблицу (новый запрос); буфер
  participates в buffer-модели S-041 (list-buffers/switch/kill).

## 5. Функциональные требования

### FR-C1. Мост (Emacs-sidecar)

- FR-C1.1. Метод `clock/table`, params: `scope` (path файла зеркала
  или `"all"`), `block` (`today` | `thisweek`), опц. `step` (`day`,
  дефолт). Ответ: `{table: string, truncated: bool}` — ASCII-текст
  org-clocktable (org-clocktable-write-default формат).
- FR-C1.2. Read-only: мост только читает зеркало (path-validation
  S-008); org-clock/org-clocktable require лениво; файлы посещаются
  как в agenda (stale-buffer паттерн T-245).
- FR-C1.3. Лимит ответа — byte-budget S-008 (60000), truncated-пометка;
  провод v1 не меняется, версия моста 6→7 (аддитивно).
- FR-C1.4. Пустые CLOCK-данные → таблица с нулями/пустая (org-семантика),
  не ошибка; битый scope → invalid-params.
- FR-C1.5. Selftest: фикстуры с CLOCK (bridge-only emacs/tests/fixtures/
  clock-*.org), паритет с прямым org-clocktable, scope/block, бюджет,
  версия 7.

### FR-C2. Приложение

- FR-C2.1. M-x `org-clocktable` (agenda/outline/editor — где есть
  движок-клиент); диалог scope/block (testTag clocktable-scope-*,
  clocktable-block-*, clocktable-run).
- FR-C2.2. Буфер `*Clocktable*` — read-only текст (буфер-модель S-041:
  MRU, kill, switch); моноширинный рендер (AppMono), горизонтальный
  скролл при широкой таблице.
- FR-C2.3. Ошибки движка (unavailable/timeout) — сообщение в буфере/
  диалоге (паттерн T-055); журнал perf.emacs.call clock/table.
- FR-C2.4. Без движка — сообщение «нужен Emacs-движок» до запроса.

## 6. Нефункциональные требования

- NFR-1: Emacs-sidecar (ADR-0017 §4 «хвост»); без движка базовый
  сценарий приложения не страдает (ADR-0005).
- NFR-2: без новых модулей/зависимостей; метод аддитивный.
- NFR-3: перф — cold-вызов может быть дорогим (org-clocktable скан);
  фиксировать в docs/11 § «Долг», не оптимизировать в круге.

## 7. Edge cases

| Ситуация | Поведение |
|---|---|
| CLOCK-строк нет | пустая таблица/нули (org-семантика) |
| Файл изменён снаружи | stale-buffer паттерн T-245 (перечитывание) |
| Таблица >60000 байт | truncated-пометка |
| Движок недоступен | сообщение, запрос не уходит |
| scope-файл удалён | invalid-params → сообщение |

## 8. Security / Privacy

Мост read-only, path-validation S-008; журнал содержимое не пишет
(ADR-0013).

## 9. Критерии приёмки

- AC-1: метод clock/table строит таблицу на фикстурах (паритет с
  org-clocktable Emacs), scope/block работают, selftest зелёный,
  версия моста 7.
- AC-2: M-x → диалог → буфер *Clocktable* с ASCII-таблицей; буфер в
  buffer-модели (switch/kill); без движка — сообщение.
- AC-3: JVM-тесты VM/диалога, instrumented точечно, Maestro новый флоу
  clocktable (одноразовый прогон автором) + 86/100 точечно.
- AC-4: перф-замер cold/warm зафиксирован (docs/11 § «Долг» при >100 мс).

## 10. План реализации

1. T-258 (L, executor-pro): FR-C1 мост + selftest; FR-C2 диалог/буфер/
   M-x; флоу. Одна задача (сквозная фича, файлы связаны).

## 11. Amendments

- S-009 FR-3: clock-отчёты через Emacs-sidecar (OQ-014 закрыт).
- S-011: +метод clock/table (версия моста 7).
- S-038: +org-clocktable.
- S-041: буфер *Clocktable* (read-only, как *Occur*).
