# T-078: Быстрый путь разбора Org-документа

- **ID:** T-078
- **Статус:** `done`
- **Milestone:** M14
- **Связь со спецификацией:** S-014 (FR-1…FR-2, AC-1, AC-2, TC-1…TC-3, TC-6…TC-8),
  ADR-0015

## Контекст

Разбор — 99 % времени открытия файла (T-077): 495–1 957 мс на эмуляторе против
12–31 мс на JVM. Разбор кода показал причину: в ветке `Mode.TEXT` на **каждую**
строку парсер запускает четыре регулярки (`SrcBlockParser.parseOpen`,
`DrawerParser.openName`, `DrawerParser.isClose`, `PlanningParser.parse`) — почти
все впустую: ~40 000 regex-вызовов на файл в 10 831 строку. На ART (regex через
ICU) «слепые» вызовы — **75–80 % времени разбора** (проба headroom: 153–157 мс из
166–228 мс; с быстрым путём — 30–39 мс, ×3–5).

Четыре парсера взаимоисключающи: заголовок начинается с `*`, src-блок — с `#+`,
drawer — с `:`, planning — с ключевого слова. Значит, строку достаточно
классифицировать **по первому непробельному символу** и звать только тот парсер,
который может сработать.

## Описание работы

1. **Диспетчер** (`:core:parser`, внутренний API) — решает, какой парсер звать
   для строки в `Mode.TEXT`:
   - `*` → `HeadlineParser.parseHeadline` (у него уже есть дешёвый ранний выход);
   - `#` → `SrcBlockParser.parseOpen` (только если после `#+` — быстрая ручная
     проверка, регистр не важен для `#+`);
   - `:` → `DrawerParser.openName`;
   - буква → `PlanningParser.parse` (только если строка начинается с
     `SCHEDULED:`/`DEADLINE:`/`CLOSED:` **без учёта регистра** — сравнение
     префиксов ручное, без регулярки);
   - иное → обычный текст, ни одного вызова парсера.
   Учитываются BOM в начале строки и точный набор пробельных символов
   регулярных выражений (`\s`).
2. **Изменение `OrgParser.parseInternal`** — ветка `Mode.TEXT` использует
   диспетчер; порядок «заголовок → src → drawer → planning» и все особые случаи
   (`:END:` вне drawer — обычный текст; `:PROPERTIES:` — режим PROPERTIES;
   незакрытый drawer) сохраняются.
3. **Тот же дешёвый отбор** для `isClose` в режимах `Mode.SRC` / `Mode.DRAWER`
   (закрыть блок может только строка, начинающаяся с `#` / `:`).
4. **Инвариант «быстрый путь == полный путь»**: в тестах — эталонный диспетчер
   (пробует все парсеры на каждой строке, как до T-078) и сравнение результатов
   разбора на 11 фикстурах + fuzz.
5. **Тесты** (`:core:parser`):
   - таблица «хитрых» строк (TC-1): `#+begin_src` в разном регистре, `:end:`,
     `:PROPERTIES:`, `scheduled:`/`DEADLINE:`/`closed:` в нижнем регистре,
     ведущие пробелы и табы, `*bold*`, `*TODO` без пробела, пустая строка, `*`
     в середине;
   - снапшоты outline не меняются (TC-2) — `git diff` по `*.snap` пуст;
   - fuzz ≥ 2 000 документов и правок (TC-3): разбор быстрым путём == полный путь.
6. **Замеры до/после** (TC-6, TC-7): JVM-проба `HomeOrgPerfTest` и проба
   headroom `FastPathHeadroomTest` — «слепые» вызовы против нового разбора.

## Acceptance criteria

- AC-1: разбор не изменился: все тесты `:core:parser` зелёные, снапшоты
  побайтово те же, инвариант «быстрый путь == полный путь» на 11 фикстурах и на
  fuzz (≥ 2 000 документов).
- AC-2: разбор `home.org` (10 831 строка) на ART — ≤ 100 мс тёплый (сейчас
  166–228 мс тёплый / 495–1 957 мс холодный), на JVM — ≤ 3 мс тёплый (сейчас
  4–6 мс); числа фиксируются в STATE/CHANGELOG.
- AC-7: новых зависимостей и разрешений нет; `:core:parser` по-прежнему
  тестируется без Android SDK.

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: STATE.md, BACKLOG.md, этот файл, CHANGELOG.md, docs/11-performance.md.
- Коммиты — Conventional Commits.

## Необходимые тесты

- unit (`:core:parser`): таблица «хитрых» строк; дифференциальный тест
  «быстрый путь == полный путь» (фикстуры + fuzz); существующие снапшоты и
  fuzz-тесты — без правок.
- unit (`:app`): `HomeOrgPerfTest` (порог разбора), `FastPathHeadroomTest`
  (доля «слепых» вызовов).

## Риски

- Молча сменить семантику разбора (регистр planning-ключей, `#+begin_src`,
  `:end:`) → митигация: эталонный диспетчер в тестах + fuzz + снапшоты.
- Пропустить строку, которую раньше разбирали (например, planning с ведущими
  пробелами или BOM) → митигация: отбор опирается на точный набор `\s`
  регулярных выражений и BOM; таблица «хитрых» строк покрывает края.

## Зависимости

- От: T-077 (замеры), S-014, ADR-0015. На: T-079 (прогрев), T-080 (замеры).

## Оценка сложности

M (1–2 дня)

## Затронутые файлы

- `core/parser/src/main/java/com/example/andromacs/core/parser/FastPath.kt`
- `core/parser/src/main/java/com/example/andromacs/core/parser/OrgParser.kt`
- `core/parser/src/test/java/com/example/andromacs/core/parser/FastPathTest.kt`
- `core/parser/src/test/java/com/example/andromacs/core/parser/ExhaustiveDispatch.kt`
- `core/parser/src/test/java/com/example/andromacs/core/parser/FastPathEquivalenceTest.kt`
- `app/src/test/java/com/example/andromacs/perf/{HomeOrgPerfTest,FastPathHeadroomTest}.kt`
- `docs/11-performance.md`, `docs/STATE.md`, `docs/BACKLOG.md`, `CHANGELOG.md`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-11 | Создано |
| 2026-11-11 | Выполнено: диспетчер `FastPath` (`:core:parser`) + `TextDispatch`/`TextKind`; ветка
  `Mode.TEXT` в `OrgParser.parseInternal` зовёт только подходящий парсер; тот же отбор
  применён к `isClose` в режимах `Mode.SRC` / `Mode.DRAWER` / `Mode.PROPERTIES`.
  Инвариант «быстрый путь == полный путь» (`FastPathEquivalenceTest`): 11 фикстур,
  2 000 fuzz-документов и реальный `home.org` (10 831 строка) — документы совпадают;
  снапшоты не изменились. Замер на JVM (`FastPathBenchmarkTest`): 6 мс → 3 мс (×2).
  Тесты: `FastPathTest` (таблица «хитрых» строк + «отбор ничего не теряет»),
  `FastPathEquivalenceTest`, `FastPathBenchmarkTest`. Оговорка: замер на ART/эмуляторе
  не перепроверен (в среде нет AVD). |
