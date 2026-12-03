# S-049: Единый реестр M-x и выравнивание составов палитр

- **ID:** S-049
- **Ред. S-051 (M68):** agenda-цель уточнена 16→15 — 8 строчных команд
  добавлены T-285, `org-clock-out` вынесен в S-052 (нужен глобальный резолвер
  активного CLOCK).
- **Ред. S-052 (M69):** `org-clock-out` добавлен в agenda/`*Occur*`/
  `*Clocktable*`, isearch — в `*Clocktable*`; целевая матрица
  **30/29/16/10/10** закрыта (AC ожидает dogfood).
- **Ред. S-050 (M67):** editor-цель уточнена 30→29 — `org-query` остаётся
  outline-only (результаты — outline-спаны; в редакторе есть
  isearch/occur/replace). Остальные 9 редакторских команд добавлены T-284.
- **Статус:** `implemented` (2026-12-03 — владелец выбрал вариант A; пакет
  M66–M69 принят «принимаю»; матрица **30/29/16/10/10** закрыта, AC-1…AC-5
  подтверждены)
- **Связанные ADR:** 0009 (чистые ядро/VM), 0019 (typed-навигация)
- **Milestone:** M66
- **Автор/дата:** primary, 2026-12-03
- **Правит/дополняет:** S-038 (реестр/составы M-x), S-041 (буферные команды),
  S-043 (FR-9/FR-10/FR-12/FR-13), S-044 (replace), S-045 (clocktable),
  S-048 (toggle-truncate-lines)

## 1. Проблема

M-x-палитра есть на пяти экранах: outline, редактор, agenda, `*Occur*`,
`*Clocktable*`. Реестр `MxCommands` собирался вручную: `ALL`, `EDITOR_FILE`,
`AGENDA_FILE` плюс `forEditor`/`forAgenda`/`forOccur`/`forClocktable`.
В результате:

- 35 уникальных команд, но во всех пяти режимах есть только две
  (`list-buffers`, `switch-to-buffer`);
- 18 команд существуют ровно в одном режиме;
- `byId()` ищет только по `ALL` и не находит editor-only/agenda-only записи;
- добавление команды требует правок в 4–6 местах и обновления захардкоженных
  чисел в `MxCommandsTest`;
- одинаковые по смыслу команды недоступны там, где они уже могли бы работать
  (например, `org-capture` в `*Occur*`, `org-clocktable` в `*Occur*`).

## 2. Цель

Один каталог команд и предсказуемое правило состава:

- каждая команда описана **один раз** — id, kind, описание, алиасы и набор
  режимов `MxMode`;
- палитра режима — чистая функция `forMode(mode)`, а не ручной список;
- порядок везде один: строчные команды, затем файловые/буферные, внутри групп
  по id;
- `byId()` резолвит весь реестр;
- состав каждого режима расширяется там, где команда осмысленна, и не
  захламляется там, где она заведомо неприменима.

Целевая матрица (полный ориентир, не всё входит в эту итерацию):

| Слой | Режимы | Команды |
|---|---|---|
| Глобальные | все 5 | `list-buffers`, `switch-to-buffer`, `org-capture`, `org-clock-out`, `org-clocktable`, `project-replace`, `project-query-replace-regexp` |
| Почти везде | все, кроме agenda | `kill-buffer`, `isearch-forward`, `org-agenda-list` |
| Org-контекст | O, E, A | `org-todo`, `org-schedule`, `org-deadline`, `org-id-get-create`, `org-clock-in`, `org-refile`, `org-set-property`, `org-narrow-to-subtree` |
| Редактируемый буфер | O, E | `occur`, `query-replace`, `query-replace-regexp`, `toggle-truncate-lines`, `widen`, `org-export`, `org-query`, `org-version-history` |
| Только outline | O | `org-cycle`, `org-match-sparse-tree`, `org-show-suball`, `outline-hide-suball` |
| Только один режим | E/A | `org-time-stamp`, `save-buffer`, `undo`, `undo-redo`, `agenda-help` |

## 3. Не-цели

- Показывать все 35 команд в каждом режиме с серыми недоступными пунктами —
  владелец выбрал вариант A (только применимые команды).
- Менять семантику существующих команд или их диспетчеры.
- Добавлять M-x на экраны без палитры (Capture/Refile/Properties/Search/
  Settings) — отдельное расширение.
- Глобальный `org-clock-out` для всех режимов в этой итерации: текущий
  `ClockRepository.clockOut(relativePath)` привязан к файлу, а у agenda/
  `*Clocktable*` (scope ALL) нет однозначного текущего файла. Нужен отдельный
  резолвер активного CLOCK через зеркало — отдельная задача.

## 4. Пользовательские сценарии

- **US-1.** Пользователь открыл `*Occur*` → M-x → `org-capture` → экран
  захвата открывается тем же путём, что из outline.
- **US-2.** Пользователь в `*Occur*` → M-x → `org-clocktable` → диалог
  scope/block открывается для файла, по которому построен occur-снапшот.
- **US-3.** Пользователь в `*Clocktable*` → M-x → `org-capture` или
  `org-agenda-list` → типизированная навигация работает без выхода в outline.
- **US-4.** Разработчик добавляет новую команду: одна запись в `REGISTRY` с
  набором `modes`; палитры режимов и тесты состава получают её автоматически.

## 5. Функциональные требования

- **FR-1 (реестр).** `MxCommands.REGISTRY` — единственный список из 35 команд;
  у каждой `MxCommand` есть непустой `modes: Set<MxMode>`. `MxMode` —
  `OUTLINE`, `EDITOR`, `AGENDA`, `OCCUR`, `CLOCKTABLE`.
- **FR-2 (выборка).** `forMode(mode)` возвращает команды режима в каноническом
  порядке (kind, затем id). `ALL` = `forMode(OUTLINE)`; `HEADING`/`FILE` —
  производные от `ALL`; `EDITOR_FILE`/`AGENDA_FILE` — производные
  (единственный режим). `byId()` ищет по всему `REGISTRY`.
- **FR-3 (поведение P1 не меняется).** После рефакторинга составы прежние:
  outline 30, editor 20, agenda 7 (при всех колбэках), occur 4, clocktable 4.
- **FR-4 (первая волна выравнивания).**
  - `*Occur*`: + `org-capture`, `org-clocktable`, `org-agenda-list`,
    `project-replace`, `project-query-replace-regexp` (4 → 9).
  - `*Clocktable*`: + `org-capture`, `org-agenda-list`, `project-replace`,
    `project-query-replace-regexp` (4 → 8).
  - Команды выполняются существующими диспетчерами AppRoot; новых экранов нет.
- **FR-5 (отложено).** Editor до 30 и Agenda до 16 — отдельные задачи после
  dogfood: нужны политика dirty-буфера для cross-screen команд и режим
  «тапни строку» на agenda. `org-clock-out` — после глобального резолвера
  активного CLOCK.
- **FR-6 (quick panels).** `QUICK_OUTLINE`/`QUICK_OCCUR` остаются как есть в
  этой итерации; общий `QUICK_CORE` — отдельное решение.

## 6. Нефункциональные требования

- `forMode` — чистая функция без Compose/Android; JVM-тестируема.
- Порядок стабилен: пустой запрос возвращает список в каноническом порядке.
- Никаких новых зависимостей.

## 7. UX/UI требования

- Палитра не меняется визуально; новые команды появляются в существующем
  списке по id с существующими описаниями/алиасами.
- В `*Occur*`/`*Clocktable*` новые команды видны только при живом колбэке
  (FR-T5-паттерн); `null` — команда скрыта.
- Запросы палитры не логируются (S-038 §9).

## 8. Edge cases

| Ситуация | Ожидание |
|---|---|
| `*Occur*`-снапшот отсутствует/устарел | `org-clocktable` использует `relativePath` снапшота; при `null` команда скрыта |
| `*Clocktable*` scope = ALL | `org-capture`/`org-agenda-list`/проект-замена работают; `org-clock-out` не показываем |
| Колбэк навигации `null` (прямые вызовы/тесты) | команда скрыта, мёртвого пункта нет |
| `byId` для editor/agenda-only | возвращает запись (раньше — `null`) |

## 9. Security / Privacy

- Новых данных не собираем; запросы M-x не логируются.
- `org-capture`/`org-clocktable` используют существующие маршруты и
  save-pipeline; прямых записей в файлы не добавляют.

## 10. Performance

- `forMode` — O(35), вызывается при открытии палитры; вне горячего пути.
- Новых фоновых задач нет.

## 11. Изменения в архитектуре

- `MxCommand.kt`: `MxMode`, `MxCommand.modes`.
- `MxCommands.kt`: `REGISTRY`, `forMode`, производные `ALL`/`HEADING`/`FILE`/
  `EDITOR_FILE`/`AGENDA_FILE`, `byId` по всему реестру.
- `OccurScreen.kt`/`OccurRoute`: колбэки `onOpenCapture`, `onClocktable`,
  `onOpenAgenda`, `onProjectReplace`.
- `ClocktableScreen.kt`/`ClocktableRoute`: колбэки `onOpenCapture`,
  `onOpenAgenda`, `onProjectReplace`.
- `AppRoot.kt`: проводка существующих диспетчеров в два буферных экрана.

## 12. План реализации

1. **T-282 (P1):** рефакторинг реестра, поведение без изменений.
2. **T-283 (P2):** первая волна команд в `*Occur*`/`*Clocktable*`.
3. После dogfood: editor/agenda-паритет (S-050), глобальный `org-clock-out`,
   `isearch` в `*Clocktable*`, общий `QUICK_CORE`.

## 13. Критерии приёмки

- **AC-1:** `REGISTRY` = 35 уникальных id; у каждой записи непустой `modes`.
- **AC-2:** `forMode`/`ALL`/`HEADING`/`FILE`/`EDITOR_FILE`/`AGENDA_FILE`/
  `byId` согласованы; канонический порядок во всех режимах.
- **AC-3:** после P1 составы 30/20/7/4/4 не изменились.
- **AC-4:** после P2 `*Occur*` = 9 команд, `*Clocktable*` = 8; каждая новая
  команда имеет живой диспетчер (нет мёртвых пунктов).
- **AC-5:** JVM-тесты реестра и затронутые instrumented-классы зелёные; сборка
  не сломана.

## 14. Тест-кейсы

- **TC-1 (unit):** `REGISTRY` 35, id уникальны, `modes` непустые, `byId`
  находит все записи.
- **TC-2 (unit):** `forMode`/`ALL`/`HEADING`/`FILE`/`EDITOR_FILE`/
  `AGENDA_FILE` — ожидаемые составы и порядок.
- **TC-3 (unit):** P1-составы 30/20/7/4/4.
- **TC-4 (unit):** P2-составы `*Occur*` 9, `*Clocktable*` 8; новые id входят
  в `forMode`, старые диспетчеры не потеряны.
- **TC-5 (instrumented):** палитры `*Occur*`/`*Clocktable*` показывают новые
  пункты; `mx-item-<id>` кликабельны; отсутствие колбэка скрывает пункт.

## 15. Зависимости

- От: S-038, S-041, S-043, S-044, S-045, S-048.
- На: S-050 (editor/agenda-паритет), задача глобального `org-clock-out`.

## 16. Open Questions

- OQ-S049-1: глобальный `org-clock-out` — как резолвить активный CLOCK между
  файлами (индекс/Room или скан зеркала)? Дефолт: отдельная задача, пока
  команда остаётся файловой.
- OQ-S049-2: нужен ли общий `QUICK_CORE` для быстрых меню outline/occur?
  Дефолт: после dogfood.
