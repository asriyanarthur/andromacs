# S-007: Simple agenda without Emacs (M6)

- **ID:** S-007
- **Статус:** implemented (M6: T-037…T-040 done; T-048 добавляет engine-путь с
  fallback на эту же логику; Android/Room/UI не проверены — нет SDK)
- **Связанные ADR:** 0004, 0005
- **Milestone:** M6

## 1. Проблема

Пользователь хочет простую повестку (сегодня/неделя) без полной мощи Emacs.

## 2. Цель

Нативная простая agenda: задачи с TODO/DEADLINE/SCHEDULED на сегодня и неделю, с переходом к задаче.

## 3. Не-цель

- Полный org-agenda с произвольными запросами и custom-командами (M8+, через движок).
- Сложные даты/sexp (OQ-002).

## 4. Пользовательские сценарии

- US-14: «Сегодня»: TODO-задачи с DEADLINE/SCHEDULED на сегодня.
- US-15: «Неделя»; тап → файл на позиции заголовка.

## 5. Функциональные требования

- FR-1: Выборка из индекса (S-006): `todo != null && todo != "DONE"` и `scheduled/deadline` в диапазоне.
- FR-2: Парсинг дат v1: ISO `YYYY-MM-DD` и `<YYYY-MM-DD …>` (OQ-002); остальное — сырой текст.
  T-037: `AgendaDateParser` — active `<...>`, inactive `[...]`, ISO; weekday/time/repeater
  игнорируются, нестандартное → `null`; DEADLINE > SCHEDULED, CLOSED игнорируется.
  `AgendaEntry` предикаты overdue/today/week с инъекцией `today`.
- FR-3: Группировка: «Просрочено», «Сегодня», «На этой неделе», «Без даты» (TODO без даты).
  T-038: `AgendaSelector` — TODO без DONE (CANCELLED и другие workflow-ключи считаются
  активными; DONE исключается case-insensitive); overdue/today/week (weekEnd exclusive
  +7), no-date; сортировка dueDate→filePath→startLine. Кандидаты Room:
  `todoKeyword != null && UPPER(todoKeyword) != 'DONE'`.
- FR-4: Переход: файл + `startLine` → outline-экран.
- FR-5: Пересчёт при изменении файлов (по индексу/событиям sync).

## 6. Нефункциональные требования

- Agenda-выборка ≤ 100 мс (индекс).

## 7. UX/UI требования

- Экраны «Сегодня»/«Неделя» (переключатель), строки: TODO-бейдж, заголовок, дата, файл.

## 8. Edge cases

- Задача с DEADLINE в прошлом и TODO → «Просрочено».
- Даты в нестандартном формате → без даты (не ломаемся).
- Пустой agenda → пустое состояние.

## 9. Security / Privacy

- Только локальные данные.

## 10. Performance

- См. бюджеты docs/11.

## 11. Изменения в архитектуре

- `feature.agenda`: AgendaViewModel, query-слой над DAO.

## 12. План реализации

T-037 (нормализация дат/OQ-002) ✅ → T-038 (выборка и группировка agenda) ✅ →
T-039 (AgendaViewModel + экран «Сегодня/Неделя») ✅ → T-040 (навигация, refresh и
интеграция с индексом) ✅. M6 закрыт; Android-часть не проверена без SDK.

## 13. Критерии приёмки

- AC-1: «Сегодня»/«Неделя» показывают корректные задачи на фикстурах `todo.org`/`planning.org`.
- AC-2: Переход к заголовку работает.
- AC-3: Agenda обновляется после внешнего изменения файла (после sync).

## 14. Тест-кейсы

- TC-1 (unit): парсер дат v1 (ISO, timestamp, нестандарт).
- TC-2 (unit/Robolectric): выборка по диапазонам.
- TC-3 (instrumented): agenda-экран на fixture-данных.

## 15. Зависимости

- От: S-006 (индекс). На: M8 (T-048: `agenda/build` через движок с fallback на эту же
  native-логику; группировка/сортировка общие через `AgendaSelector`).

## 16. Open Questions

- OQ-002 (форматы дат).
