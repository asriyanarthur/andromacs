# T-066: Интеграция `outline/query` в UI (меню outline)

- **ID:** T-066
- **Статус:** `done`
- **Milestone:** M11
- **Связь со спецификацией:** S-011 (Фаза 3, FR-8, AC-1)

## Контекст

S-011 FR-8 требовал решения: подключать `outline/query` в UI или отложить.
Кандидаты были: расширенный поиск (S-006, кросс-файловый), фильтры agenda
(кросс-файловые) или отдельный экран.

## Решение

Подключено минимальным честным потребителем — **пункт меню «Emacs-запрос…» в
экране outline**:

- это ровно область действия протокола (`outline/query{path,query}` — один
  файл), без искусственного расширения;
- даёт то, чего нет у нативного outline: org MATCH по тегам/TODO/уровню внутри
  файла (нативный поиск S-006 ищет только заголовки по подстроке и только по
  Room-индексу);
- не дублирует поле org-запроса в agenda (то — `agenda/build`, кросс-файловый).

Отдельный экран/расширение поиска сознательно **не** делались: кросс-файловые
запросы — это `agenda/build` (уже в UI), а новый экран поиска потребовал бы
своего UX без новой семантики.

## Описание работы

- `OutlineViewModel`: `engine: (() -> EmacsEngine)?`, `queryState`
  (`Idle/Loading/Results/Unavailable/Failed`), `runEngineQuery(text)`,
  `clearEngineQuery()`; вызов в IO с таймаутом 3 s; при `-32601` →
  `Unavailable`. Документ (нативный outline) никогда не подменяется — запрос
  только ведёт к строке (ADR-0005).
- `OutlineScreen`: пункт меню (`outline-engine-query`) → диалог с полем и
  результатами (`title · строка N`), тап → закрытие и скролл к headline;
  сообщения «ничего не найдено», «движок недоступен», «запрос не выполнен»,
  «показаны первые результаты» (truncated).
- `OutlineRoute`/`MainActivity`: `engine = { container.emacsEngine }`.
- Тесты `:app` `OutlineViewModelTest`: успешный запрос (items/truncated,
  документ не тронут), отсутствие движка, ошибка + сброс.

## Acceptance criteria

- AC-1: запрос `LEVEL=2` в `todo.org` показывает «Buy replacement screws ·
  строка 6» и «Review by colleague · строка 15» — ✅ (эмулятор).
- AC-2: тап по результату закрывает диалог и переходит к строке — ✅.
- AC-3: без движка — сообщение, outline остаётся нативным — ✅ (unit-тест).
- AC-4: ошибка движка не ломает экран — ✅ (unit-тест).

## Необходимые тесты

- `OutlineViewModelTest` (+3 JVM).
- E2E на эмуляторе (uiautomator dump, см. отчёт).

## Риски

- Instrumented-тесты диалога не запускались (нет прогона androidTest в M11).
- Строка результата — 1-based в UI, 0-based `startLine` в протоколе.

## Зависимости

- От: T-065. На: T-068.

## Затронутые файлы

- `app/.../feature/outline/{OutlineViewModel,OutlineScreen}.kt`,
  `app/.../MainActivity.kt`, `res/values/strings.xml`,
  `app/src/test/.../OutlineViewModelTest.kt`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано; UI-интеграция сделана и проверена на эмуляторе |
