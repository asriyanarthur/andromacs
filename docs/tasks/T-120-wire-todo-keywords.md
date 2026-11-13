# T-120: Проводка набора ключевых слов в приложении (S-021)

- **ID:** T-120
- **Статус:** `done`
- **Milestone:** M23
- **Связь со спецификацией:** S-021 (FR-5, FR-7, FR-9, FR-10)

## Контекст

Настройка (T-119) должна применяться во всех местах, где приложение решает, какая
задача активна: разбор документа (outline), индекс Room (по нему работает
повестка) и отбор строк повестки. Индекс — производные данные (ADR-0004), поэтому
при смене набора он обязан быть перестроен, иначе в повестке останутся старые
ключевые слова.

Спека: [S-021](../specs/S-021-todo-keywords-config.md).

## Описание работы

В `:app`:

1. **Получение набора из настроек:** чистая функция в `:core:parser`
   (`TodoKeywordSpec.fromTextOrDefault(text)`) + чтение
   `FolderSettings.todoKeywords` в местах, где нужен набор.
2. **Разбор документа (outline):** `MirrorOutlineDocumentRepository.load()` —
   читает настройки и передаёт `OrgParseConfig(todoKeywords = set.all)` в
   `OrgDocumentReader.read/readCached` (набор файла из `#+TODO:` имеет приоритет
   — это делает сам ридер, T-118).
3. **Индекс:** `SafOrgIndexer` — тот же набор при разборе документа для индекса.
4. **Повестка:** `RoomAgendaRepository` — читает настройки, получает набор и
   исключает завершённые слова при отборе строк. SQL-запрос
   `IndexDao.getAgendaCandidates` больше **не** фильтрует `DONE` в SQL
   (фильтрация — в чистой логике `AgendaSelector`, которая знает набор);
   лимит кандидатов (10 000) сохраняется.
5. **Сброс индекса при смене набора:** при сохранении нового набора
   (T-119) приложение сбрасывает индекс Room (производные данные, ADR-0004) и
   ставит переиндексацию в очередь (`IndexScheduling.enqueue()`).
   Точка сброса — `AppContainer`/`SafOrgIndexer` (например, новый метод
   `reset()` у `SafOrgIndexer`: очистка строк через `IndexDao.clear()`).
   Кэш разбора инвалидируется сам (ключ включает набор, T-118).
6. **Бейджи в outline:** `OutlineScreen` (`TodoBadgeChip`) использует
   `TodoBadges.badgeOf(keyword, keywords)` — `CANCELLED` рисуется как `DONE`.
   Набор передаётся в экран из маршрута (`OutlineRoute`), который берёт его из
   настроек.

## Acceptance criteria

- AC-1: настройка `TODO NEXT | DONE CANCELLED` применяется к разбору: в
  outline ключевым словом считается только слово из набора.
- AC-2: задача `* CANCELLED …` (и `* CANCEL …`) не попадает в повестку при
  настройке по умолчанию.
- AC-3: задача с завершённым словом из **своей** настройки не попадает в
  повестку.
- AC-4: после смены набора индекс перестраивается (старые ключевые слова в
  повестке исчезают после переиндексации).
- AC-5: бейдж `CANCELLED` в outline — серый, как у `DONE`.
- AC-6: поведение M5–M22 не сломано (поиск, сужение, редактор, панель файлов).

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: STATE.md, BACKLOG.md, этот файл, CHANGELOG.md.

## Необходимые тесты

- unit (`:app`): `RoomAgendaRepositoryTest` (завершённые слова исключаются по
  набору), `SafOrgIndexer`-уровень — сброс индекса (фейковый DAO),
  `MirrorOutlineDocumentRepository` — набор из настроек передаётся в ридер;
- unit (`:core:parser`): покрытие `AgendaSelector` с набором — в T-117.

## Риски

- Сброс индекса при смене набора = полный переиндекс (тот же путь, что обычный
  индексный проход); фоновая задача, UI не блокируется.
- Набор в экране outline — состояние, а не параметр: при смене настройки
  открытый файл покажет старые бейджи до перезагрузки — это явно (FR-9).

## Зависимости

- От: T-117 (модель), T-118 (ридер + приоритет `#+TODO:`), T-119 (настройка).
- На: T-121 (регресс/E2E).

## Оценка сложности

M (1–2 дня)

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/core/database/RoomAgendaRepository.kt`
- `app/src/main/java/com/example/andromacs/core/database/IndexDao.kt`
- `app/src/main/java/com/example/andromacs/core/index/SafOrgIndexer.kt`
- `app/src/main/java/com/example/andromacs/feature/outline/OutlineDocumentRepository.kt`
- `app/src/main/java/com/example/andromacs/feature/outline/OutlineScreen.kt`
- `app/src/main/java/com/example/andromacs/app/AppContainer.kt`
- `app/src/main/java/com/example/andromacs/feature/settings/SettingsViewModel.kt`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-13 | Создано |
| 2026-11-13 | **Сделано:** `MirrorOutlineDocumentRepository` и `SafOrgIndexer` берут набор из настроек; `RoomAgendaRepository` читает настройки и исключает завершённые (SQL больше не фильтрует `DONE`); `SafOrgIndexer.reset()` + `AppContainer.applyTodoKeywords()` — смена набора сбрасывает индекс Room и ставит переиндексацию в очередь; бейджи outline учитывают набор (`OutlineRoute`/`OutlineScreen`/`OutlineRow`/`TodoBadgeChip`). Тесты: `RoomAgendaRepositoryTest` (3, Robolectric). |
