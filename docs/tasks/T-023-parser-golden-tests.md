# T-023: Golden-тесты парсера на фикстурах

- **ID:** T-023
- **Статус:** done (JVM-тесты выполнены; Android не затрагивался)
- **Milestone:** M3
- **Связь со спецификацией:** S-004

## Контекст

Корпус фикстур есть (T-008); нужны снапшот-тесты, защищающие парсер от регрессий.

## Что сделано (2026-10-29)

### Формат и расположение снапшотов

- `core/parser/src/test/resources/snapshots/<fixture>.snap` — нормализованный JSON
  outline, **не сырой текст**:
  - `lines`;
  - `roots` — дерево заголовков: `level`, `startLine`, `endLine`, `title`, `todoKeyword`,
    `priority`, `tags`, `planning`, `properties`, `children`;
  - `blocks` — `kind`, `startLine`, `endLine`.
- `path` не сериализуется (имя файла = фикстура), ключи properties сортируются,
  переносы LF, файл заканчивается `\n`.
- Кодек `SnapshotCodec` — свой, без зависимостей; экранирование JSON-строк
  (`"`, `\`, control chars) покрыто unit-тестами. Снапшоты не парсятся — тесты
  сравнивают нормализованный текст.
- Снапшоты для 7 фикстур: `simple`, `todo`, `properties`, `nested`, `planning`,
  `unicode`, `links-and-blocks`.
- `large.org` (1 200 заголовков, 3 403 строки) — без полного снапшота (механическая
  повторяемость, огромный diff). Вместо него `LargeFixtureTest` фиксирует форму:
  200 секций × 5 задач, max уровень 2, точные `startLine`/`endLine` каждой секции и
  задачи, TODO/A/`:work:`/planning, первый и последний хвост.
- Edge-фикстуры — поведенческие ассерты (`EdgeFixtureTest`), не снапшоты:
  `empty` (0 roots/blocks), `no-final-newline` (2 строки, последняя без `\n`),
  `crlf` (7 строк, позиции 2/5/7, нет `\r` в значениях).
- Структурные инварианты на всех 11 фикстурах (`OutlineInvariantTest`):
  - заголовки в порядке исходника, `[startLine, endLine)`, вложенность/дизъюнктность
    диапазонов, дети уровня > родителя и внутри родителя;
  - endLine-семантика: внутри диапазона нет заголовков того же/меньшего уровня, а на
    `endLine` (если не EOF) начинается заголовок того же/меньшего уровня;
  - блоки упорядочены, не пересекаются, не выходят за EOF и за содержащий заголовок.

### Обновление снапшотов

```bash
./gradlew :core:parser:test --rerun-tasks -DupdateSnapshots=true
# или:
UPDATE_SNAPSHOTS=1 ./gradlew :core:parser:test --rerun-tasks
```

`core/parser/build.gradle.kts` прокидывает `andromacs.snapshots.dir` (исходный каталог,
не build output) и флаг `updateSnapshots` в test JVM. В обычном режиме при расхождении
тест падает с diff'ом (номер строки и контекст). Процесс задокументирован в docs/13.

### Тесты (JVM, выполнены)

- `GoldenSnapshotTest` (1 тест, 7 снапшотов).
- `LargeFixtureTest` (2) — shape + точные границы.
- `EdgeFixtureTest` (3) — empty/no-final-newline/crlf.
- `OutlineInvariantTest` (2) — диапазоны заголовков и блоков на 11 фикстурах.
- `SnapshotCodecTest` (3) — пустой документ, полный формат, escaping/сортировка свойств.
- **Итог:** `:core:parser:test` — **71 тест, 0 ошибок (15 классов)**, +11 к T-022.

## Acceptance criteria

- AC-1: Golden-тесты на 8 содержательных фикстурах — ✅ 7 снапшотов + `large.org` через
  инварианты (осознанно, чтобы не хранить гигантский механический снапшот).
- AC-2: Edge-тесты на 3 edge-фикстурах — ✅ `EdgeFixtureTest`.
- AC-3: Документирован процесс обновления снапшотов — ✅ docs/13.

## Definition of done

- AC реализованы; новых зависимостей/разрешений нет.
- `./gradlew :core:io:test :core:parser:test` — ✅ 160 + 71 тест, 0 ошибок.
- `./scripts/check.sh` — ✅ (гоняет оба JVM-модуля; Android SKIP — нет SDK).
- docs/13, T-023, STATE, BACKLOG, CHANGELOG, roadmap обновлены.
- Снапшоты сгенерированы через update mode и проверены обычным прогоном.

## Необходимые тесты

- golden: снапшоты — ✅; unit: edge cases — ✅; инварианты — ✅.

## Спорные места, зафиксированные снапшотами

- **Приоритет в конце title** (T-021-компромисс с фикстурами): `todo.org` даёт
  `Fix the door handle` + priority `A`, `Write project report` + `B`, `Groceries` + `C`.
  Это зафиксировано как есть; пересмотр — отдельное решение (см. риск в STATE).
- `links-and-blocks.org`: незакрытый drawer в конце — `DRAWER 27..29` (EOF); `:END:`
  вне drawer не создаёт блок.
- `properties.org`: `:PROPERTIES:` попадает в `blocks` как `DRAWER`, значения — в
  `Headline.properties` (ключи отсортированы в снапшоте).
- `nested.org`: точные endLine (30/27/24/24/24/24/24/24/27/30/32) — эталон для T-024/T-026.

## Риски

- Снапшоты хрупкие по природе: любое осознанное изменение модели требует update mode +
  review diff. Сравнивается нормализованная структура, не текст, поэтому косметика
  парсера не шумит.
- `large.org` не покрыт полным снапшотом; его форма закреплена инвариантами. Регрессия в
  конкретном заголовке середины файла ловится только инвариантами + smoke T-021.
- Тесты читают снапшоты из исходников через системное свойство; при запуске вне Gradle
  (IDE без конфигурации) свойство нужно задать вручную.
- Update mode перезаписывает все снапшоты: запускать только осознанно и проверять diff.

## Зависимости

От: T-021, T-022. На: T-024.

## Оценка сложности

M

## Затронутые файлы

- `core/parser/build.gradle.kts` (snapshots dir + update flag)
- `core/parser/src/test/resources/snapshots/*.snap` (7 файлов)
- `core/parser/src/test/java/.../SnapshotCodec.kt`, `SnapshotFiles.kt`,
  `GoldenSnapshotTest.kt`, `LargeFixtureTest.kt`, `EdgeFixtureTest.kt`,
  `OutlineInvariantTest.kt`, `SnapshotCodecTest.kt`
- `docs/13-testing-strategy.md`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-28 | Создано (bootstrap-декомпозиция M3) |
| 2026-10-29 | Реализовано: JSON-снапшоты 7 фикстур, large — инварианты, edge-тесты, структурные инварианты, update mode; 71 JVM-тест. |
