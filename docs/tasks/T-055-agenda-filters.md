# T-055: Фильтры agenda и произвольный запрос (M9)

> ред. 2026-12-09: настройка выключения Emacs убрана (ADR-0024, P-008).
> Упоминания ключей `emacs_engine_*`, ADR-0005 и «включите движок» ниже —
> исторические: то, что было сделано тогда (убрано в P-008).


- **ID:** T-055
- **Статус:** done (фильтры/query-источник проверены JVM; Compose не проверялся — нет SDK)
- **Milestone:** M9
- **Связь со спецификацией:** S-009

## Контекст

M9 (S-009): сузить повестку по TODO/тегам и дать произвольный Org-запрос через
опциональный движок. Базовый agenda не должен зависеть от Emacs (ADR-0005), сеть не
используется (ADR-0010).

## Фильтры (`:core:parser`)

- `AgendaEntry` получил `tags: List<String>` (default empty); заполняется из
  `HeadlineIndexRow.tagsJson` (новый `TagJsonCodec.decode`) и `Headline.tags`.
  `TagJsonCodec.decode` толерантен: битый JSON → пустой список.
- `AgendaFilter(todoKeywords: Set<String>, tags: Set<String>)`:
  - пустой фильтр = поведение M6 (тот же экземпляр групп);
  - `todoKeywords`: пусто = без ограничения (DONE уже исключён селектором); иначе
    **OR** по ключам, регистронезависимо; `DONE` в фильтре никогда не совпадёт;
  - `tags`: пусто = без ограничения; иначе **OR** по тегам, регистронезависимо;
  - между TODO и тегами — **AND**; порядок внутри групп не меняется.
- `AgendaFilters.apply(groups, filter)`, `availableTodoKeywords(groups)` (без DONE,
  sorted), `availableTags(groups)` (sorted).
- Замечание: движок в `agenda/build` не возвращает теги, поэтому фильтр по тегам
  **принудительно использует нативный путь**; TODO-фильтр можно применять и к
  результатам движка.

## Custom query (`:core:emacs` + VM)

- `EmacsAgendaSource.loadQuery(query, today, weekEnd)` — тот же AVAILABLE/freshness-гейт
  (T-049), в запрос уходит **только** `{"query": "<строка>"}` (PayloadGuard, ADR-0006).
  Строка org-query передаётся как есть, без интерпретации (v1: ответственность sidecar).
- `AgendaViewModel.runQuery(text)`:
  - пусто → `clearQuery()` (нативный режим);
  - нет `emacsAgendaSource` → `ENGINE_REQUIRED` («нужен Emacs-движок»), список не меняется;
  - успех → группы движка, `source = EMACS`, `queryActive = true`, фильтры не
    применяются (query — источник истины);
  - `Unavailable`/`Stale`/`Failed` → соответствующее сообщение, нативный
    отфильтрованный список остаётся;
  - `refresh()`/sync-событие/смена фильтра по тегам выходят из query-режима (нативный
    список) — предсказуемо и без «залипшего» запроса.
- `clearQuery()` сбрасывает запрос и перезагружает нативный agenda.
- UI: поле `agenda-query-input`, «Выполнить», «Сбросить запрос», сообщение
  `agenda-query-message`; чипы фильтров `agenda-filter-todo-<kw>` /
  `agenda-filter-tag-<tag>` / «Сбросить фильтры».

## Тесты

- `AgendaFilterTest` — **9** (JVM): пустой фильтр (same instance), TODO один/несколько,
  теги OR/регистр, AND TODO+теги, нет совпадений, DONE, available-списки, декодер тегов
  (escaped/битый), теги в entry из row/headline.
- `EmacsAgendaTest` +2 (JVM): `loadQuery` шлёт query как есть и маппит результат;
  unavailable/stale/failure раздельно.
- `:core:parser:test` — **176** (было 167; +9), `:core:emacs:test` — **86** (было 84; +2).
- `:app`: `AgendaViewModelTest` +8 (TODO/теги/available, query success/required/
  unavailable/stale/clear) — **не запускались**; instrumented `AgendaScreenTest` +4
  (чипы, clear, сообщение, ввод query) — **не запускались**.

## Acceptance criteria

- AC-1: фильтры сужают выборку, счётчики секций соответствуют — ✅ JVM-фильтры;
  VM-тесты написаны.
- AC-2: query при недоступном движке не ломает экран — ✅ VM-контракт (сообщение +
  нативный список) и JVM-тесты источника.
- AC-3: базовый agenda без фильтров не изменился — ✅ пустой фильтр возвращает те же
  группы; при отсутствии движка path прежний.
- AC-4: VM/JVM-тесты — ✅ 11 новых JVM; UI не проверен без SDK.

## Definition of done

- S-009/docs/09/docs/10/STATE/BACKLOG/CHANGELOG обновлены.
- `./scripts/check.sh` ✅ (Android SKIP); дерево чистое.

## Риски

- Compose/SAF/устройство не проверялись.
- Теги отсутствуют в результатах движка → тег-фильтр всегда переключает на нативный
  путь (может терять «engine-only» возможности).
- org-query не интерпретируется приложением: некорректный запрос вернёт ошибку движка
  (`QUERY_FAILED`), без валидации на клиенте.
- В query-режиме клиентские фильтры не применяются; refresh сбрасывает query.
- `TagJsonCodec.decode` не поддерживает вложенные/нестроковые значения (индекс пишет
  только строки).
- В памяти экрана фильтры не сохраняются между запусками (по задаче — допустимо).

## Зависимости

От: T-054. На: T-056 (закрытие M9).

## Оценка сложности

M

## Затронутые файлы

- `core/parser/.../{AgendaDate,OrgIndexRows,AgendaFilter}.kt` (+тест)
- `core/emacs/.../EmacsAgenda.kt` (+тест)
- `app/.../feature/agenda/{AgendaViewModel,AgendaScreen}.kt`, strings
- docs/tasks/T-055, S-009, docs/09, docs/10, STATE, BACKLOG, CHANGELOG

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M9 по S-009) |
| 2026-10-29 | Реализовано: `AgendaFilter`/теги в entry, `loadQuery`, query-режим и сообщения, UI чипов/поля query; +11 JVM-тестов (parser 176, emacs 86). UI не проверен. |
