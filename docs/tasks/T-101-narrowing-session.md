# T-101: `NarrowingSession` — состояние сужения в сессии

- **ID:** T-101
- **Статус:** `done`
- **Milestone:** M17
- **Связь со спецификацией:** S-017 (FR-1, FR-9, AC-2, TC-4, TC-5), amend S-012 FR-10

## Контекст

Сужение живёт в `OutlineViewModel.narrowing` и **обнуляется при каждой
загрузке документа** (S-012 FR-10): ушёл в редактор — вернулся — сужения нет.
S-017 FR-1 требует, чтобы состояние сужения переживало переходы между
экранами и повторную загрузку документа, но не персистилось между запусками
приложения (OQ-017).

Решение: общепроцессное per-path хранилище в `:app` (рядом с `MirrorStatusStore`
/ `IndexStatusStore` в `AppContainer`) — тот же паттерн, что уже есть в проекте.

## Описание работы

1. В `:app` добавить хранилище состояния сужения:
   ```kotlin
   data class FileNarrowing(
       val filter: OutlineFilter = OutlineFilter(),
       val focus: OutlineFocus? = null,
       val focusRange: IntRange? = null,   // разрешённый диапазон строк поддерева
   )
   ```
   - per-path (`relativePath` → состояние);
   - `StateFlow`-наблюдаемость (как `MirrorStatusStore`);
   - операции: `setFilter(path, filter)`, `setFocus(path, focus, range)`,
     `clear(path)` (сброс всего), `clearFocus(path)` (сброс только фокуса);
   - хранится в памяти процесса, **не** персистится (OQ-017).
2. `AppContainer`: провалидировать хранилище (один экземпляр на процесс).
3. `OutlineViewModel`:
   - состояние сужения читается из хранилища (публичный `narrowing` StateFlow
     остаётся — UI не меняется);
   - `setFilter`/`focusTo`/`toggleFocus`/`clearNarrowing` пишут в хранилище;
   - `load()` **больше не обнуляет** сужение, а пере-разрешает якорь по
     FR-2 S-017: если якорь разрешился — обновить диапазон в хранилище; если
     нет — сбросить фокус (фильтр оставить) и показать пояснение
     («фокус не найден»);
   - авто-фокус из `initialStartLine` (S-012 FR-9) по-прежнему применяется, если
     фокус ещё не задан для файла.
4. `MainActivity`/роуты: состояние не теряется при смене экранов; проверить,
   что `outlineRefresh` (перечитывание после refile/properties) не сбрасывает
   сужение «всё подряд», а пере-разрешает якорь.
5. Пояснение о потере фокуса — через уже существующий баннер сужения в outline
   (без нового модального окна).

## Обоснование выбора движка (ADR-0017 §4)

**Rust/нативно.** Хранилище состояния — не Org-семантика; диапазоны берутся из
модели Rust-ядра. Emacs не участвует.

## Acceptance criteria

- AC-2: сужение переживает переход Outline → Editor → Outline и повторную
  загрузку документа; «Показать весь файл» его сбрасывает (FR-1, FR-7, FR-9).
- TC-4 покрыт unit-тестами `:app`: set/clear, per-path изоляция (сужение файла A
  не влияет на файл B), переживает пересоздание VM.
- TC-5 покрыт: `load()` не обнуляет сужение, а пере-разрешает якорь; потерянный
  фокус → сброс + пояснение; фильтр widen'ом не трогается.
- Фильтр и фокус по-прежнему сочетаются (S-012 FR-4), баннер outline прежний.
- Существующие тесты `:app` зелёные; поведение outline для пользователя не
  изменилось (кроме того, что сужение теперь переживает перезагрузку).

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: этот файл, CHANGELOG.md (если заметное).
- Коммиты — Conventional Commits.

## Необходимые тесты

- unit `:app`: `OutlineViewModelTest` — новые кейсты (сессионное состояние,
  пере-разрешение якоря, потеря фокуса).
- unit `:app`: тест хранилища (per-path изоляция, clear/clearFocus).
- JVM-прогон: `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew :app:testDebugUnitTest`.

## Риски

- Хранилище живёт дольше экрана ⇒ состояние «протухает», если файл изменился
  снаружи → митигация: якорь пере-разрешается при каждой загрузке документа,
  неразрешимый → фокус сбрасывается (FR-2).
- Общее состояние усложняет тесты ⇒ митигация: хранилище — простой класс без
  Android-зависимостей, покрывается unit-тестами.

## Зависимости

- От: T-100 (якорь `OutlineFocus`). На: T-103.

## Оценка сложности

M (1–2 дня)

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/outline/NarrowingSession.kt`
  (новый)
- `app/src/main/java/com/example/andromacs/app/AppContainer.kt`
- `app/src/main/java/com/example/andromacs/feature/outline/OutlineViewModel.kt`
- `app/src/main/java/com/example/andromacs/MainActivity.kt`
- `app/src/test/java/com/example/andromacs/feature/outline/OutlineViewModelTest.kt`

## Выполнение (2026-11-11)

- **Сделано:** `NarrowingSession`/`FileNarrowing` в `:app` (per-path,
  `StateFlow`, RAM-only), один экземпляр в `AppContainer`; `OutlineViewModel`
  читает/пишет в хранилище, `load()` пере-разрешает якорь и обновляет
  `focusRange`, потерянный фокус сбрасывается с пояснением, авто-фокус из
  `initialStartLine` сохранён; `OutlineRoute`/`MainActivity` передают
  process-wide хранилище, поэтому переходы экранов и `outlineRefresh` сужение
  не теряют; пояснение выводится строкой в outline
  (`outline_narrow_focus_lost`, тег `outline-focus-lost`).
- **Тесты:** новый `NarrowingSessionTest` (TC-4: set/clear/clearFocus,
  per-path изоляция, проекция в `OutlineNarrowing`); `OutlineViewModelTest`
  (TC-5: `load()` не обнуляет сужение, пере-разрешение якоря после сдвига
  строк, потерянный фокус → сброс + пояснение + сохранённый фильтр, widen не
  трогает фильтр, переживание пересоздания VM, изоляция путей).
- **Прогон:** `./gradlew :app:testDebugUnitTest :core:parser:test` — SUCCESS
  (`:app` 203 теста, 0 failures/errors/skipped; `:core:parser` 170, 0).
- **Отклонений от задачи нет.** `docs/STATE.md`/`docs/BACKLOG.md` не
  трогались (обновляет primary).

## Чеклист

- [x] `FileNarrowing` + `NarrowingSession` (setFilter/setFocus/clearFocus/clear,
      per-path, `StateFlow`, не персистится)
- [x] `AppContainer`: один экземпляр хранилища
- [x] `OutlineViewModel`: чтение/запись через хранилище, публичный `narrowing`
      без изменений для UI
- [x] `load()` не обнуляет сужение, пере-разрешает якорь и диапазон
- [x] потерянный фокус → сброс фокуса + пояснение, фильтр сохранён
- [x] авто-фокус `initialStartLine`, если фокус ещё не задан
- [x] `OutlineRoute`/`MainActivity`: состояние переживает переходы и
      `outlineRefresh`
- [x] unit-тесты TC-4/TC-5 зелёные

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-11 | Создано (спека S-017 принята) |
| 2026-11-11 | Реализовано: `NarrowingSession` + `OutlineViewModel` на сессионном состоянии; тесты TC-4/TC-5; статус `done` |
