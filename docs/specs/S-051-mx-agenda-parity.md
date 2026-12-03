# S-051: M-x agenda — org-действия по строке (pending-row)

- **ID:** S-051
- **Статус:** `implemented` (2026-12-03 — T-285 done; AC-1…AC-6
  подтверждены владельцем «принимаю», M68 закрыт)
- **Связанные ADR:** 0009 (чистые ядро/VM), 0019 (typed-навигация)
- **Milestone:** M68
- **Автор/дата:** primary, 2026-12-03
- **Правит/дополняет:** S-049 (целевая матрица), S-038 §5.5 (палитра agenda),
  S-037 (TODO-цикл), S-038 §5.3 (planning), S-009 §18 (ID)

## 1. Проблема

После M66 палитра agenda содержит 7 команд: help, list/switch, capture,
clocktable и проект-замену. 8 org-команд, которые осмысленны для строки
повестки (`org-todo`, `org-schedule`, `org-deadline`, `org-id-get-create`,
`org-clock-in`, `org-refile`, `org-set-property`, `org-narrow-to-subtree`),
доступны только из outline. Пользователь вынужден открывать файл, хотя строка
уже выбрана на экране.

## 2. Цель

Добавить в agenda **pending-row** — режим «выбери команду → тапни строку»,
как в outline FR-T2, и довести палитру до **15 команд**:

- строчные (8): `org-todo`, `org-schedule`, `org-deadline`,
  `org-id-get-create`, `org-clock-in`, `org-refile`, `org-set-property`,
  `org-narrow-to-subtree`;
- файловые/буферные (7, уже есть): `agenda-help`, `list-buffers`,
  `switch-to-buffer`, `org-capture`, `org-clocktable`, project-пара.

`org-clock-out` (16-я команда) вынесен в S-052: нужен глобальный резолвер
активного CLOCK между файлами (OQ-S049-1).

## 3. Не-цели

- `org-clock-out` на agenda — S-052.
- Горизонтальные жесты/панель фильтров не меняются.
- Новые экраны: используются `Screen.Refile`, `Screen.Properties`,
  `Screen.Outline(focus=true)`, capture/clocktable/agenda-навигация.
- Массовые операции по нескольким строкам — нет.

## 4. Пользовательские сценарии

- **US-1.** M-x → `org-todo` → баннер «org-todo: тапните строку» → тап по
  строке → ключевик циклически меняется, повестка обновляется.
- **US-2.** M-x → `org-schedule` → тап по строке → DatePicker (начальная дата —
  существующая SCHEDULED или сегодня) → «OK» → дата записана, строка
  обновилась; «Убрать дату» — если дата была.
- **US-3.** M-x → `org-refile` → тап по строке → экран «Перенести» с этой
  строкой.
- **US-4.** M-x → `org-narrow-to-subtree` → тап по строке → outline этого
  файла, сужённый на поддерево.
- **US-5.** «Отмена» в баннере или системная «Назад» — выход из pending без
  действий.

## 5. Функциональные требования

- **FR-1 (реестр).** В `modes` восьми строчных команд добавляется `AGENDA`;
  `forAgenda(..., headingAvailable = true)` = 15 в каноническом порядке.
  `headingAvailable = false` (прямые вызовы/старые тесты) = прежние 7.
- **FR-2 (pending-row).** Выбор строчной команды не выполняет её сразу:
  `AgendaRoute` хранит `pendingCommandId` (rememberSaveable), экран показывает
  баннер `agenda-mx-target-banner` («<id>: тапните строку» + «Отмена»,
  testTag `agenda-mx-target-cancel`). Короткий тап по строке выполняет
  команду на `AgendaEntry` (файл + startLine) и сбрасывает pending; обычный
  тап без pending работает как раньше.
- **FR-3 (строчные действия).**
  - `org-todo` → `TodoCycleRepository.cycle(path, line)`;
  - `org-clock-in` → `ClockRepository.clockIn(path, line)`;
  - `org-schedule`/`org-deadline` → DatePicker (FR-P4-паттерн) →
    `PlanningRepository.setPlanning(path, line, type, date)`; «Убрать дату» —
    `date = null`;
  - `org-id-get-create` → `PropertiesRepository.load/save`: `ID` добавляется
    только при отсутствии (ignoreCase), существующий не перезаписывается;
  - `org-refile` → `onRefile(path, line)`;
  - `org-set-property` → `onProperties(path, line)`;
  - `org-narrow-to-subtree` → `onOpen(path, line, focus = true)`.
- **FR-4 (обновление).** После успешной/неуспешной edit-команды AppRoot
  инкрементит `agendaRefresh`; `AgendaRoute` перезагружает повестку
  (`viewModel.refresh()`), сохраняя фильтры/вид (refresh их не сбрасывает).
- **FR-5 (Back).** Pending — первый приоритет `ScreenBackGuard` agenda:
  «Назад» снимает его до query/filter/выхода. «Отмена» — тот же сброс.
- **FR-6 (журнал).** `ui.mx.command` (`id`, `target=row`) при выборе команды;
  `ui.agenda.pending.cancel` при отмене; запросы палитры не логируются.
- **FR-7 (порядок).** Канонический: heading-группа, затем file/buffer по id.

## 6. Нефункциональные требования

- Pending state — `rememberSaveable`, переживает поворот.
- Никаких новых фоновых задач; edit-команды — существующие suspend-репозитории
  в `settingsScope`/AppRoot.
- Ошибки репозиториев не роняют экран: refresh + запись `ui.agenda.edit`
  (`outcome=failed`), без диалогов в v1.

## 7. UX/UI требования

- Баннер — над списком, `primaryContainer`, текст + «Отмена»; не перекрывает
  FAB/нижнюю панель.
- DatePicker — `agenda-mx-date-picker`, кнопки OK/Cancel/«Убрать дату»
  (`agenda-mx-planning-remove`); тексты — существующие `outline_*`/`editor_*`.
- Row tap в pending не открывает файл; long-press меню остаётся.

## 8. Edge cases

| Ситуация | Ожидание |
|---|---|
| Строка исчезла между выбором и тапом | pending сбрасывается после тапа; строка не найдена → refresh |
| Нет колбэка edit-действия | соответствующая команда скрыта (`headingAvailable=false`) |
| `org-id-get-create`: ID уже есть | save не вызывается, журнал `outcome=exists` |
| DatePicker Cancel | pending уже сброшен, дата не меняется |
| «Назад» при pending+query | pending снимается первым |
| Поворот экрана | pending сохраняется |

## 9. Security / Privacy

- UUID/даты/пути не логируются; query палитры не логируется.
- Edit-команды идут через существующие save-pipeline/conflict detection.

## 10. Performance

- `forAgenda` O(35); pending tap — один repo-вызов; refresh — существующий
  коалесинг AgendaViewModel.

## 11. Изменения в архитектуре

- `MxCommands`: `AGENDA` в `modes` 8 команд; `forAgenda(..., headingAvailable)`.
- `AgendaRoute`/`AgendaScreen`: pending state/banner, execution dispatcher,
  DatePicker, новые колбэки edit-действий.
- `AppRoot`: `agendaRefresh`, `onCycleTodo`/`onClockIn`/`onCreateId`/
  `onSetPlanning`.
- `strings.xml`: `agenda_mx_target` (шаблон баннера).

## 12. План реализации

1. **T-285:** реестр + pending-row + edit-действия + DatePicker + тесты.
2. **S-052:** `org-clock-out` (глобальный резолвер) + clocktable isearch.

## 13. Критерии приёмки

- **AC-1:** `forAgenda(..., headingAvailable=true)` = 15, канонический порядок.
- **AC-2:** pending-row: выбор строчной команды → баннер → тап по строке
  выполняет команду; обычный тап без pending не меняется.
- **AC-3:** `org-todo`/`org-clock-in`/`org-schedule`/`org-deadline`/
  `org-id-get-create` пишут через репозитории и обновляют повестку.
- **AC-4:** `org-refile`/`org-set-property`/`org-narrow-to-subtree` открывают
  существующие экраны/фокус.
- **AC-5:** «Назад»/«Отмена» снимают pending первым; query/filter не ломаются.
- **AC-6:** unit/instrumented зелёные; сборка не сломана.

## 14. Тест-кейсы

- **TC-1 (unit):** `forAgenda` 7/15, порядок, диспетчеры.
- **TC-2 (unit):** `AgendaRoute` pending state/back priority (если вынесен в
  чистую модель; иначе instrumented).
- **TC-3 (instrumented):** выбор `org-todo` → баннер → тап строки → callback;
  «Отмена»; обычный тап без pending.
- **TC-4 (instrumented):** DatePicker schedule/deadline, remove.
- **TC-5 (visual):** баннер light/dark.

## 15. Зависимости

- От: S-049/T-282, S-050/T-284.
- На: S-052.

## 16. Open Questions

- OQ-S051-1: `org-clock-out` на agenda — S-052 (нужен глобальный резолвер).
- OQ-S051-2: ошибки edit-команд — v1: refresh + журнал, без диалога; пересмотр
  по dogfood.
