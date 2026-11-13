# T-126: Сворачиваемые разделы повестки

- **ID:** T-126
- **Статус:** `done`
- **Milestone:** M25
- **Связь со спецификацией:** S-023 (FR-A1…FR-A6, FR-B1, AC-1…AC-6, TC-1, TC-2),
  amend S-007 FR-3

## Контекст

Повестка разбита на разделы по датам (S-007 FR-3), но разделы всегда
развёрнуты: уставшее «Просрочено» на десятки строк выталкивает «Сегодня» за
экран. Пользователь попросил сделать разделы (даты) сворачиваемыми — в первую
очередь «Просроченные».

Состояние должно жить дольше одной рекомпозиции: повестка теперь домашний
экран (S-022), пользователь уходит в файл и возвращается — раздел должен
остаться свёрнутым.

## Описание работы

1. **Модель** (`AgendaViewModel`):
   - `AgendaUiState.collapsedSections: Set<AgendaSection>` — свёрнутые разделы;
   - `toggleSection(section)` — переключение + событие журнала
     `ui.agenda.toggle_section` (атрибут `section`).
2. **UI** (`AgendaScreen`):
   - заголовок раздела — строка с шевроном («▾»/«▸»), названием и счётчиком;
     тап по любой части заголовка сворачивает/разворачивает раздел;
   - в свёрнутом разделе строки не рисуются, заголовок со счётчиком остаётся;
   - шеврон с подписью для скринридера («Свернуть раздел» / «Развернуть
     раздел»), testTag `agenda-section-toggle-<раздел>`;
   - testTag заголовка прежний: `agenda-section-<раздел>`.
3. **Строки**: `agenda_collapse_section`, `agenda_expand_section`.
4. **Тесты**:
   - JVM (`AgendaViewModelTest`): переключение, независимость разделов,
     сохранение свёрнутого состояния при `refresh`;
   - instrumented (`AgendaScreenTest`): тап по заголовку сообщает раздел; в
     свёрнутом разделе строк нет, заголовок есть, другие разделы не тронуты.

## Обоснование выбора движка (ADR-0017 §4)

**Нативно (UI-фича).** Разделы и их содержимое уже есть в модели
(`AgendaSectionData`); сворачивание — чистый UI, Emacs не участвует.

## Acceptance criteria

- AC-1: тап по заголовку раздела сворачивает его (строки скрыты, заголовок со
  счётчиком остаётся), повторный — разворачивает.
- AC-2: шеврон отражает состояние и имеет подпись для скринридера.
- AC-3: сворачивание одного раздела не влияет на другие.
- AC-4: свёрнутое состояние переживает обновление данных (FR-A5).
- AC-5: счётчик показывает полное число задач раздела.
- AC-6: `scripts/check.sh` — SUCCESS; новых модулей и зависимостей нет.

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: этот файл, CHANGELOG.md, docs/10-ui-flows.md, docs/STATE.md,
  docs/BACKLOG.md, список событий в docs/tasks/T-074.

## Необходимые тесты

- unit (`:app`): `AgendaViewModelTest` — TC-1.
- instrumented (`:app`): `AgendaScreenTest` — TC-2.
- E2E: `.maestro/75_agenda_fold.yaml` — TC-3 (T-127).

## Риски

| Риск | Митигация |
|---|---|
| Состояние сбрасывается при обновлении данных | Состояние в `AgendaUiState`, `refresh()` только копирует его |
| Счётчик в свёрнутом разделе вводит в заблуждение | Счётчик всегда полный (FR-A3) — это осознанное решение |
| Сворачивание ломает переход к задаче | В свёрнутом разделе строк нет — открыть задачу оттуда нельзя; развернуть — тап по заголовку |

## Зависимости

- От: S-007 (повестка), S-022 (домашний экран). На: T-127 (E2E, документы).

## Оценка сложности

S (полдня)

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaViewModel.kt`
- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaScreen.kt`
- `app/src/main/res/values/strings.xml`
- `app/src/test/java/com/example/andromacs/feature/agenda/AgendaViewModelTest.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/agenda/AgendaScreenTest.kt`

## Ход выполнения

- `AgendaUiState.collapsedSections: Set<AgendaSection>`; `toggleSection()` в
  ViewModel + событие `ui.agenda.toggle_section`.
- `AgendaSectionHeader` → строка с шевроном, названием и счётчиком; тап по
  заголовку переключает раздел; строки раздела рисуются только когда раздел
  развёрнут.
- Строки `agenda_collapse_section` / `agenda_expand_section`.
- Тесты: `AgendaViewModelTest` (20 тестов, 0 failures), `AgendaScreenTest`
  (2 новые проверки), `:app:compileDebugAndroidTestKotlin` — SUCCESS.
- E2E: `.maestro/75_agenda_fold.yaml` (фикстура `agenda.org` с двумя
  просроченными задачами) — PASS на эмуляторе arm64.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-13 | Создано (спека S-023 принята) |
| 2026-11-13 | Реализовано: модель, UI, тесты; статус `done` |
