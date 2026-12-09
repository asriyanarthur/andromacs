# T-122: Повестка как домашний экран — спека и чистое правило

> ред. 2026-12-09: настройка выключения Emacs убрана (ADR-0024, P-008).
> Упоминания ключей `emacs_engine_*`, ADR-0005 и «включите движок» ниже —
> исторические: то, что было сделано тогда (убрано в P-008).


- **ID:** T-122
- **Статус:** `done`
- **Milestone:** M24
- **Связь со спецификацией:** S-022 (FR-A1, FR-B2, AC-9, TC-1, TC-2),
  amend S-020 FR-A1

## Контекст

Приложение открывается на экране «Файлы .org» (список файлов, папка, статус
синхронизации). Чтобы увидеть повестку, нужен лишний тап; при этом список
`.org`-файлов с M22 доступен и в панели слева (S-020).

Пользователь решил: **первый экран — повестка**, а выбор конкретного файла —
из панели слева (свайп с левого края, «как сейчас»); экран «Файлы .org»
остаётся и доступен из панели.

Правило «какой экран домашний» — это решение, которое легко сломать
незаметно (потерял флаг — и домашним стал список файлов). Значит, оно должно
быть **чистой функцией** с JVM-тестом, а не только «на глаз на устройстве».

## Описание работы

1. **Спека S-022** (`docs/specs/S-022-agenda-first-screen.md`): проблема,
   цель, FR-A (домашний экран), FR-B («Назад»), FR-C (панель), edge cases,
   критерии приёмки, тест-кейсы, OQ-041/OQ-042, решение пользователя.
2. **Чистое правило** `:app/ui/navigation/StartDestination.kt`:
   - `HomeScreen` — `AGENDA` | `FILES`;
   - `AgendaBack` — `HOME` | `FILES` | `FILE` (куда ведёт «Назад» из
     повестки);
   - `StartDestination.home(folderState, folderProblem)` — домашний экран по
     состоянию папки (`Loaded` → повестка; `NoFolder`/`FolderUnavailable`/
     `Error` → экран файлов; `Loading` → повестка, **но** если экран файлов
     уже показывался из-за проблемы с папкой — он удерживается до конца
     скана: пользователь не улетает на пустую повестку посреди «Повторить»
     или первого сканирования после выбора папки);
   - `StartDestination.home(folderReady: Boolean)` — тот же выбор по флагу;
   - `StartDestination.agendaBack(fileOpen: Boolean)` — цель «Назад».
3. **JVM-тесты** `:app/test/.../StartDestinationTest.kt` (TC-1, TC-2).

## Обоснование выбора движка (ADR-0017 §4)

**Нативно (UI-фича).** Правило выбора экрана — не семантика Org: Emacs не
участвует и не нужен (ADR-0005).

## Acceptance criteria

- AC-1: спека S-022 в `docs/specs/` со статусом `accepted`, ссылка из
  BACKLOG/STATE.
- AC-2: `StartDestination.home` даёт `AGENDA` для `Loaded` и `Loading`
  (без проблемы с папкой), `FILES` для `NoFolder`, `FolderUnavailable`,
  `Error`; `Loading` после проблемы с папкой — `FILES` (удержание экрана
  файлов до конца скана).
- AC-3: `StartDestination.agendaBack` различает «файл открыт» и «файл не
  открыт».
- AC-4: JVM-тесты `StartDestinationTest` — зелёные (9 тестов).
- AC-5: правило не зависит от Android (только `FolderSetupState` из `:app`).

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: этот файл, CHANGELOG.md, docs/BACKLOG.md, docs/STATE.md.

## Необходимые тесты

- unit (`:app`): `StartDestinationTest` — TC-1, TC-2.

## Риски

| Риск | Митигация |
|---|---|
| Правило «размазано» по `MainActivity` и сломается незаметно | Чистая функция + JVM-тест; `MainActivity` только вызывает её |
| `Loading` при старте показывает экран файлов и домашний экран «мигает» | Явное правило: `Loading` → повестка (тест TC-1) |

## Зависимости

- От: S-020 (панель), S-007 (повестка), S-002 (состояния папки).
- На: T-123 (UI), T-124 (E2E и документы).

## Оценка сложности

S (полдня)

## Затронутые файлы

- `docs/specs/S-022-agenda-first-screen.md` (новый)
- `app/src/main/java/com/example/andromacs/ui/navigation/StartDestination.kt` (новый)
- `app/src/test/java/com/example/andromacs/ui/navigation/StartDestinationTest.kt` (новый)
- `docs/BACKLOG.md`, `docs/STATE.md`, `CHANGELOG.md`

## Ход выполнения

- Спека S-022 принята (решение пользователя: повестка — первый экран, файлы —
  из панели; экран «Файлы .org» остаётся и доступен из панели).
- `StartDestination.kt`: `HomeScreen`, `AgendaBack`, `home(folderState,
  folderProblem)`, `home(folderReady)`, `agendaBack(fileOpen)`.
- `StartDestinationTest.kt` — 9 тестов, все зелёные.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-13 | Создано (спека S-022 принята) |
| 2026-11-13 | Реализовано: `StartDestination` + JVM-тесты; статус `done` |
