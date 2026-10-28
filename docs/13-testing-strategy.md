# 13. Testing Strategy

## Пирамида

```
        ▲  E2E / instrumented (эмулятор): smoke UI-флоу, SAF-интеграция
       ▲▲  Robolectric: Room DAO, Android-контекстные юниты
      ▲▲▲  JVM unit (главный объём): парсер, sync-логика, конфликты, протокол
     ▲▲▲▲  Golden-файлы + fuzz-lite: корпус test-fixtures/org
```

Приоритет: **JVM unit > Robolectric > instrumented**. Все тесты, которые можно прогнать без эмулятора, должны быть такими.

## Обязательные тесты на старте (M0–M3)

1. **Парсер `.org`** (JVM, golden files):
   - заголовки уровней 1..N, TODO/DONE/NEXT/WAITING, `[#A]`, теги;
   - `SCHEDULED:`/`DEADLINE:`/`CLOSED:`, `:PROPERTIES:`, drawers, src-блоки (непрозрачные);
   - позиции (startLine/endLine), CRLF/LF, без финального `\n`, Unicode/русский, пустой файл, большие файлы (не падаем, потоково).
2. **File state tracking** (`:core:io`, уже в M0 ✅):
   - hash changed / mtime changed / size changed / file deleted / file added / external conflict.
3. **Логика зеркала** (M2):
   - копируются только изменённые файлы; повторное копирование при изменении; неизменённые не трогаются.
4. **Room DAO** (Robolectric, M5): upsert по файлу, удаление строк файла, запросы поиска/agenda.
5. **EmacsBridge contract** (JVM, M7): serialization NDJSON, ошибки, таймауты, fake engine.
6. **Конфликт-детекция** (JVM, M2/M4): матрица состояний (внешнее изменение × локальные изменения).
7. **EditorBuffer** (`:core:editor`, JVM, M4): буфер строк, BOM/переносы/финальный newline,
   edit API и dirty; byte-exact round-trip фикстур (T-027/T-028).

## Golden-файлы (test-fixtures/org/)

| Файл | Покрывает |
|---|---|
| `simple.org` | базовые заголовки, текст |
| `todo.org` | TODO/DONE/NEXT/WAITING, приоритеты |
| `properties.org` | `:PROPERTIES:` |
| `nested.org` | глубокая вложенность |
| `planning.org` | SCHEDULED/DEADLINE/CLOSED |
| `large.org` | масштаб (сгенерирован детерминированно) |
| `unicode.org` | русский/юникод |
| `links-and-blocks.org` | ссылки, src-блоки, drawers |
| `empty.org` | пустой файл |
| `no-final-newline.org` | без финального `\n` |
| `crlf.org` | CRLF-переносы |

Правила: фикстуры — **только добавление/уточнение**, не переписывать произвольно (это снапшоты для тестов). Изменения фикстур — только с обновлением тестов в том же коммите.

### Golden-снапшоты outline (T-023)

- Эталоны: `core/parser/src/test/resources/snapshots/<fixture>.snap`.
- Формат — нормализованный JSON outline (**не сырой текст**): `lines`, дерево `roots`
  (`level`, `startLine`, `endLine`, `title`, TODO, приоритет, теги, planning, properties,
  children) и `blocks` (`kind`, позиции). `path` не пишется (имя файла = фикстура),
  ключи properties сортируются, переносы — LF. Кодек — `SnapshotCodec` без зависимостей;
  тесты сравнивают текст, снапшоты никогда не парсятся.
- Снапшоты есть для `simple`, `todo`, `properties`, `nested`, `planning`, `unicode`,
  `links-and-blocks` — 7 содержательных фикстур. `large.org` (1 200 заголовков) вместо
  огромного снапшота проверяется инвариантами (`LargeFixtureTest`): число секций/задач,
  max уровень, точные границы каждой секции и задачи, planning/tags/priority.
- Edge-фикстуры (`empty`, `no-final-newline`, `crlf`) — поведенческие ассерты
  (`EdgeFixtureTest`), не снапшоты. Структурные инварианты (вложенность диапазонов,
  endLine-семантика, блоки) проверяются на **всех** фикстурах (`OutlineInvariantTest`).

**Обновление снапшотов** (осознанно, вместе с изменением парсера/фикстуры):

```bash
./gradlew :core:parser:test --rerun-tasks -DupdateSnapshots=true
# или:
UPDATE_SNAPSHOTS=1 ./gradlew :core:parser:test --rerun-tasks
```

Затем просмотреть `git diff` снапшотов и закоммитить их **в том же коммите**. Вручную
снапшоты не редактируются. Обычный прогон сравнивает actual с файлом и при расхождении
падает с diff'ом (номер строки + контекст). `--rerun-tasks` нужен, потому что тест может
считаться up-to-date.


## Инструменты

- JUnit 4 (JVM и Robolectric; на JVM-модулях — `kotlin-test`).
- Robolectric (Android-контекст без эмулятора), `@Config(sdk=[34])` для стабильности.
- Compose UI tests (androidx compose ui-test) — **instrumented**, не обязательны на старте; заготовка в `app/src/androidTest/`.
- Fuzz-lite: простой генератор случайных строк для парсера (детерминированный seed).

## Что проверяется на эмуляторе позже (заготовка androidTest)

- `FolderSetupScreenTest` (M1, T-011): статичный экран выбора папки; сам системный SAF-пикер
  не автоматизируется (вендорские пикеры ведут себя по-разному).
- M1+: SAF-флоу (выбор папки — через test fixture provider), восстановление папки, список файлов.
- M3+: outline-экран: дерево, folding, переходы.
- M4+: редактирование → сохранение → проверка содержимого SAF-файла.

## CI

- Пока скрипты: `scripts/check.sh` (полная проверка) и `scripts/maybe-run-tests.sh` (JVM-тесты без SDK).
- GitHub Actions / иной CI — отдельная задача (backlog), потребует ADR о runner'ах с Android SDK.

## Критерий «тест принят»

- Тест детерминирован (без сна/сетевых данных), документирует поведение, падает при регрессии соответствующего инварианта.
- Новые фикстуры — с обоснованием в комментарии/доке.
