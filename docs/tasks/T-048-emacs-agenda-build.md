# T-048: `agenda/build` через движок (M8)

- **ID:** T-048
- **Статус:** todo
- **Milestone:** M8
- **Связь со спецификацией:** S-008

## Контекст

Первый реальный семантический сценарий: если движок AVAILABLE — запросить полный
agenda/build; иначе использовать нативный `AgendaSelector` (M6). Базовый UX не должен
зависеть от Emacs.

## Описание работы

1. `AgendaRepository`/`AgendaViewModel`: при `emacsEngine.availability == AVAILABLE`
   вызвать `agendaBuild(AgendaBuildParams(query), timeout)`, иначе нативный путь.
2. Маппинг `AgendaBuildResult` в `AgendaGroups`/`AgendaEntry` или отдельную модель;
   сохранить порядок/даты/позиции.
3. Fallback при ошибке/таймауте — нативный результат + пометка «Emacs недоступен».
4. Никаких полных файлов; только query/path/revision; payload guard.
5. Тесты: fake engine success/error/timeout, fallback, отсутствие файлов.

## Acceptance criteria

- AC-1: AVAILABLE → результат движка; иначе/ошибка → нативный.
- AC-2: Переход `filePath + startLine` сохраняется.
- AC-3: Ошибка движка не ломает agenda.
- AC-4: Payload не содержит содержимого файлов.

## Definition of done

- Стандарт; S-007/S-008/09/10; JVM-тесты; Android unverified.

## Необходимые тесты

- unit: выбор пути, fallback, mapping, timeout; fake engine.

## Риски

- Agenda-формат движка может отличаться; версия протокола.
- Дублирование native/engine путей.

## Зависимости

От: T-047. На: T-049.

## Оценка сложности

M

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M8 по S-008) |
