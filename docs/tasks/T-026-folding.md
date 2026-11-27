# T-026: Folding: состояние и взаимодействие

- **ID:** T-026
- **Статус:** done (JVM-часть выполнена; `:app`/UI не собирались — нет SDK). Закрывает M3.
- **Milestone:** M3
- **Связь со спецификацией:** S-004

## Контекст

Сворачивание/разворачивание заголовков — ключевой UX (US-06). В T-025 был только
локальный toggle в composable; нужна чистая модель, «свернуть/развернуть все» и
состояние в ViewModel.

## Что сделано (2026-10-29)

### Модель (`:core:parser`, чистая)

- `FoldingKey(startLine, level)` — стабильный ключ узла:
  - `startLine` уникален в разобранном документе и не меняется, пока он открыт;
  - `level` — дешёвая структурная защита: при перезагрузке/переиспользовании позиций
    строка с другим уровнем не будет молча считаться тем же узлом.
  - Состояние — на открытый документ, сбрасывается при загрузке; **в-сессии не персистится**
    (OQ-006). Между сессиями — **персистится** решением владельца 2026-11-27
    (S-046 `accepted`, реализация T-264): `filesDir/andromacs-folding.el`
    (формат как в Emacs), запись побеждает `#+STARTUP:`, пустая запись = «всё развёрнуто».
    Узкие места (viewport/scroll) не персистятся (OQ-017 закрыт).
- `FoldingState(collapsed: Set<FoldingKey>)`:
  - `toggle(headline)` / `toggle(key)`, `isCollapsed(headline)`;
  - `collapseAll(document)` — только заголовки с детьми; `expandAll()` — пустое состояние;
  - `visible(document): List<Headline>` — порядок исходника, поддеревья свёрнутых скрыты,
    без перепарсинга;
  - независимые toggle'и сохраняются: свернуть родителя → развернуть → ранее свёрнутый
    ребёнок остаётся свёрнутым.
- `OutlineTree.flatten` теперь принимает `Set<FoldingKey>` (обновлены T-025-тесты).

### UI (`:app`)

- `OutlineViewModel`: `folding: StateFlow<FoldingState>` (в памяти), `toggleFolding`,
  `collapseAll`, `expandAll`; `load()` сбрасывает folding (новая версия документа).
- `OutlineScreen`: получает folding/callbacks от ViewModel; шеврон/тап — toggle.
  TopAppBar-меню `⋮` → «Свернуть все» / «Развернуть все».
- Без новых зависимостей/разрешений; OQ-006 соблюдён (персистентности нет).

### Тесты

- `:core:parser` (JVM, **выполнены**):
  - `FoldingStateTest` (6): toggle/expand, независимые вложенные toggle, collapseAll/
    expandAll, leaf, `nested.org` (11→2), `large.org` (1200→200, один root →1195);
  - `OutlineTreeTest` обновлён под `FoldingKey`;
  - **`:core:parser:test` — 106 тестов, 0 ошибок (20 классов)**, +6.
- `:app` unit (написаны, **не запускались** — нужен SDK):
  - `OutlineViewModelTest` +2: folding/toggle/collapseAll/expandAll и сброс при reload
    (всего 7 тестов в классе).
- Instrumented (написан, **не запускался** — нужен эмулятор):
  - `OutlineScreenTest` +1: меню «Свернуть все» скрывает поддерево (всего 5 тестов).

## Acceptance criteria

- AC-1: Toggle сворачивает/разворачивает поддерево; состояние консистентно — ✅ чистая
  модель покрыта JVM-тестами; UI-интеграция написана, но не запускалась.
- AC-2: unit-тесты модели folding — ✅ 6 JVM-тестов + обновлённый OutlineTree (итого 106).
- AC-3: Сворачивание большого поддерева не вызывает перепарсинг — ✅ `visible`/flatten
  фильтруют готовое дерево; на `large.org` 1200→200 строк без `OrgParser`.

## Definition of done

- AC реализованы (UI не проверен без SDK); новых зависимостей/разрешений нет.
- `:core:io:test` — ✅ 160; `:core:parser:test` — ✅ 106 тестов, 0 ошибок.
- `./scripts/check.sh` — ✅ (оба JVM-модуля; Android SKIP).
- docs/STATE, BACKLOG, CHANGELOG, roadmap, S-004, docs/10, OQ-006 обновлены; M3 закрыт
  с оговоркой.
- Декомпозиция M4 (T-027…T-032) добавлена; реализация M4 не начиналась.

## Необходимые тесты

- unit: folding-модель (toggle, collapse-all, видимость) — ✅ JVM.
- unit ViewModel — написан (не запускался); instrumented — написан (не запускался).

## Риски

- Ключ `startLine+level` рассчитан на открытый документ; после reload/reparse состояние
  сбрасывается (так и задумано). Если позже понадобится persistence — нужен устойчивый id
  заголовка (позиция/путь), отдельное решение OQ-006.
- `:app`/Compose-часть не компилировалась без SDK; первый прогон может выявить
  API/импорт-ошибки.
- `visible` каждый toggle строит список O(n) — для 10k заголовков приемлемо (без
  перепарсинга), но на устройстве не измерялось.
- Folding не переживает уход с экрана/перезапуск — осознанно (OQ-006).

## Зависимости

От: T-025. Закрывает M3. На: M4 (редактор не зависит от folding).

## Оценка сложности

M

## Затронутые файлы

- `core/parser/src/main/java/.../FoldingState.kt`, `OutlinePresentation.kt`
- `core/parser/src/test/java/.../FoldingStateTest.kt`, `OutlineTreeTest.kt`
- `app/src/main/java/.../feature/outline/{OutlineViewModel,OutlineScreen}.kt`
- `app/src/test/.../OutlineViewModelTest.kt`,
  `app/src/androidTest/.../OutlineScreenTest.kt`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-28 | Создано (bootstrap-декомпозиция M3) |
| 2026-10-29 | Реализовано: `FoldingKey`/`FoldingState` (+6 JVM-тестов, всего 106), folding в ViewModel, меню «Свернуть/Развернуть все»; M3 закрыт с оговоркой (UI не собран без SDK); подготовлена декомпозиция M4. |
