# S-052: Глобальный org-clock-out и isearch в *Clocktable*

- **ID:** S-052
- **Статус:** `implemented` (2026-12-03 — T-286 done; AC-1…AC-4
  подтверждены владельцем «принимаю», M69 закрыт)
- **Связанные ADR:** 0009 (чистые ядро/VM), 0019 (typed-навигация)
- **Milestone:** M69
- **Автор/дата:** primary, 2026-12-03
- **Правит/дополняет:** S-049 (целевая матрица), S-045 (clocktable),
  S-009 FR-3 (clocking), S-038 (M-x isearch)

## 1. Проблема

1. `org-clock-out` работает только в файле, открытом в outline/редакторе:
   `ClockRepository.clockOut(relativePath)` привязан к пути. На agenda,
   `*Occur*` и `*Clocktable*` активный CLOCK может быть в любом файле
   зеркала — команда недоступна.
2. `isearch-forward` в `*Clocktable*` не работает: отчёт — статичный
   read-only текст без панели поиска. Это последняя команда целевой матрицы,
   которой нет в `*Clocktable*` (8→10).

После S-052 целевая матрица S-049 закрыта: **30/29/16/10/10**.

## 2. Цель

- `org-clock-out` во всех пяти режимах: закрывает активный CLOCK в любом
  файле зеркала (один активный CLOCK на файл по контракту ClockEngine).
- `isearch-forward` в `*Clocktable*`: панель поиска по тексту отчёта,
  подсветка всех совпадений + текущего, счётчик и ‹ ›.
- Составы: agenda 15→16, `*Occur*` 9→10, `*Clocktable*` 8→10.

## 3. Не-цели

- Поиск с regex/заменой в отчёте — нет (read-only).
- Прокрутка отчёта к текущему совпадению — v1: подсветка + счётчик; скролл
  к матчу — возможный follow-up.
- Массовое закрытие нескольких CLOCK — контракт ClockEngine: один активный
  CLOCK на файл; `clockOutAny` закрывает первый найденный.

## 4. Пользовательские сценарии

- **US-1.** Идёт отсчёт в `work.org`; пользователь на повестке → M-x
  `org-clock-out` → CLOCK закрыт, повестка обновилась.
- **US-2.** Пользователь в `*Occur*` → M-x `org-clock-out` → активный CLOCK
  закрыт в своём файле (не обязательно в файле occur).
- **US-3.** Пользователь в `*Clocktable*` → M-x `isearch-forward` → панель
  поиска → «2/5», ‹ › переключают текущее совпадение, подсветка видна.

## 5. Функциональные требования

- **FR-1 (clockOutAny).** `ClockRepository.clockOutAny(): ClockOutcome`:
  - читает манифест зеркала (`FileStateStore`), перебирает файлы;
  - для каждого `ClockEngine.clockOut`; первый `Success` сохраняется через
    существующий `apply` (save-pipeline, conflict detection);
  - нет активного CLOCK → `Failed(NO_ACTIVE_CLOCK)`;
  - битый `:LOGBOOK:` хотя бы в одном файле → `Failed(MALFORMED_LOGBOOK)`
    (если валидного CLOCK не нашли).
  - Дефолт в интерфейсе — `Failed(NO_ACTIVE_CLOCK)` (фейки/тесты без
    реализации).
- **FR-2 (реестр).** `ORG_CLOCK_OUT` доступен во всех пяти режимах
  (`modes = ALL_MODES`); `forAgenda(..., clockOutAvailable)` включает его
  при живом колбэке; `forOccur`/`forClocktable` показывают его всегда
  (локальные колбэки экранов).
- **FR-3 (UI).** `AgendaScreen`/`OccurScreen`/`ClocktableScreen` выполняют
  `onClockOut`; agenda после успеха инкрементит `agendaRefresh`.
- **FR-4 (isearch Clocktable).** `ISEARCH_FORWARD` добавлен в `modes`
  `CLOCKTABLE`; `ClocktableScreen`:
  - состояние `findOpen`/`findQuery`/`currentIndex`;
  - `TextFind.matches(snapshot.table, query)` (substring, case-insensitive);
  - все совпадения подсвечены, текущее — другим цветом;
  - панель `clocktable-find-panel` с полем `clocktable-find-input`,
    счётчиком `clocktable-find-count` (`N/M`), ‹ ›, «✕»;
  - пустой запрос — панель открыта, счётчик скрыт; нет матчей — `0/0`.
- **FR-5 (журнал).** `ui.mx.command` (`target=file` для clock-out,
  `target=buffer` для isearch); запрос поиска не логируется.

## 6. Нефункциональные требования

- `clockOutAny` — O(файлов зеркала), последовательно в `ioDispatcher`;
  вызывается только по команде.
- isearch — O(длина отчёта) на запрос, отчёт ≤ лимита clocktable.
- Новых зависимостей нет.

## 7. UX/UI требования

- Панель поиска — под subtitle, над отчётом (не перекрывает FAB).
- Подсветка: все совпадения `primaryContainer`, текущее `primary`.
- Счётчик — `outline_find_count`; кнопки — существующие contentDescription.
- Clock-out без активного CLOCK — без диалога (v1), журнал/тишина;
  пересмотр — OQ-S052-1.

## 8. Edge cases

| Ситуация | Ожидание |
|---|---|
| Активный CLOCK в файле, которого нет в манифесте | не найден → NO_ACTIVE_CLOCK |
| Несколько файлов с открытым CLOCK (нарушение контракта) | закрывается первый по сортировке путей |
| Save conflict при закрытии | `Failed(CONFLICT)`, файл не тронут |
| Отчёт пуст | isearch не открывает панель/`0/0` |
| Поворот экрана в `*Clocktable*` | findOpen/query сохраняются (`rememberSaveable`) |

## 9. Security / Privacy

- Пути/текст отчёта не логируются; поиск не логируется.
- Запись CLOCK — существующий save-pipeline.

## 10. Performance

- `clockOutAny` — редкая команда; манифест читается один раз.
- isearch — локальный расчёт на каждый ввод (отчёт мал).

## 11. Изменения в архитектуре

- `ClockRepository` + `MirrorClockRepository`: `clockOutAny`.
- `MxCommands`: `ALL_MODES` для clock-out, `CLOCKTABLE` для isearch;
  `forAgenda(..., clockOutAvailable)`.
- `AgendaScreen`/`OccurScreen`/`ClocktableScreen` + AppRoot: `onClockOut`.
- `ClocktableScreen`: панель поиска/подсветка.
- `strings.xml` — без новых (переиспользуются outline_find_*).

## 12. План реализации

1. **T-286:** `clockOutAny` + проводка clock-out + isearch Clocktable + тесты.
2. Гейт/деплой; после dogfood — закрытие M69 и всей матрицы S-049.

## 13. Критерии приёмки

- **AC-1:** `clockOutAny` закрывает активный CLOCK в любом файле зеркала;
  нет CLOCK → NO_ACTIVE_CLOCK; conflict → CONFLICT.
- **AC-2:** agenda 16, `*Occur*` 10, `*Clocktable*` 10 при живых колбэках;
  outline 30, editor 29.
- **AC-3:** isearch в `*Clocktable*`: панель, счётчик, ‹ ›, подсветка,
  пустой запрос/нет матчей.
- **AC-4:** unit/instrumented зелёные; сборка не сломана.

## 14. Тест-кейсы

- **TC-1 (unit):** `MirrorClockRepository.clockOutAny` — один файл, нет
  CLOCK, конфликт, битый LOGBOOK, несколько файлов.
- **TC-2 (unit):** `forAgenda` 16, `forOccur` 10, `forClocktable` 10.
- **TC-3 (instrumented):** clock-out с agenda/occur/clocktable.
- **TC-4 (instrumented):** isearch Clocktable — счётчик, ‹ ›, подсветка,
  закрытие.
- **TC-5 (visual):** панель/подсветка light/dark.

## 15. Зависимости

- От: S-049/T-282, S-050/T-284, S-051/T-285.
- На: закрытие матрицы S-049.

## 16. Open Questions

- OQ-S052-1: обратная связь при clock-out без активного CLOCK — v1: молча/
  журнал; пересмотр — dogfood.
- OQ-S052-2: скролл к текущему матчу в `*Clocktable*` — v1: только подсветка;
  пересмотр — если отчёт длинный.
