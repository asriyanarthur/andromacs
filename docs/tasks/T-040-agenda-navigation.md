# T-040: Навигация, обновление и закрытие M6 (M6)

- **ID:** T-040
- **Статус:** todo
- **Milestone:** M6
- **Связь со спецификацией:** S-007

## Контекст

Agenda должна открываться из списка, вести к заголовку и обновляться после sync/save.
Это последняя задача M6, связывающая экран с существующим back stack/индексом.

## Описание работы

1. Точка входа: действие «Agenda» на списке файлов (и/или меню), возврат по Back.
2. `MainActivity`: состояние agenda + `onOpen(filePath, startLine)` → outline с
   `openAtLine` (механизм T-035), back stack не ломает editor/outline.
3. Обновление: после foreground/background sync и успешного save/capture вызывать
   agenda refresh (или использовать общий `IndexStatus`/инвалидацию), с debounce.
4. Статус индекса/устаревание — понятная строка/баннер.
5. Финальная проверка M6 на фикстурах; docs/roadmap/STATE/BACKLOG/CHANGELOG.

## Acceptance criteria

- AC-1: Agenda открывается из Files, возврат работает.
- AC-2: Клик открывает Outline на `startLine`; editor/outline back stack не сломан.
- AC-3: После sync/save agenda обновляется автоматически.
- AC-4: Пустой/ошибочный индекс объясняется, UI не блокируется.

## Definition of done

- Стандарт; M6 закрыт с честной оговоркой об Android unverified; JVM-тесты.
- docs/10, S-007, BACKLOG, STATE, CHANGELOG, roadmap обновлены.

## Необходимые тесты

- JVM: navigation state/refresh decision.
- instrumented (заготовка): Files → Agenda → item → Outline.
- Ручная проверка на SDK.

## Риски

- Ручной back stack усложняется четвёртым экраном; следить за `openAtLine`/editing.
- Автообновление может дублировать запросы; debounce/unique work.
- Agenda зависит от актуальности индекса (T-034/T-035).

## Зависимости

От: T-039. На: M6 закрытие.

## Оценка сложности

M

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M6 по S-007) |
