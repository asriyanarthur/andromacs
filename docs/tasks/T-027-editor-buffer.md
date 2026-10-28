# T-027: Редактор: модель буфера и загрузка (JVM)

- **ID:** T-027
- **Статус:** done (JVM-тесты выполнены; Android не затрагивался)
- **Milestone:** M4
- **Связь со спецификацией:** S-005

## Контекст

Outline (M3) только читает документ. Для редактирования нужен отдельный **буфер строк**,
который хранит исходный текст, стиль переносов/BOM и dirty-состояние, не смешиваясь с
`OrgDocument` (парсер остаётся источником структуры).

## Что сделано (2026-10-29)

### Модуль

- Новый чистый JVM-модуль **`:core:editor`** (по образцу `:core:parser`, ADR-0009):
  Kotlin 17, `kotlin-test-junit`, фикстуры через `andromacs.fixtures.dir`; новых внешних
  зависимостей нет. Подключён в `settings.gradle.kts`.
- `EditorBuffer` — immutable line buffer:
  - `fromBytes(ByteArray)` / `fromText(String, hadBom)`;
  - `lines`, `lineCount`, `lineEndingStyle`, `hadBom`, `endsWithNewline`;
  - `text()` / `toBytes()` (UTF-8, BOM возвращается при наличии);
  - `range`, `replaceLine`, `insertLine`, `deleteLine`, `replaceRange`;
  - `isDirty` (сравнение сериализованных байт с последним снимком), `markSaved()`;
  - операции возвращают новый буфер (готово к undo/redo T-031).
- `LineEnding` — `LF`/`CRLF`.

### Решения по BOM/переносам (OQ-007)

- **Стиль** определяется по первому `\n` (если перед ним `\r` — CRLF, иначе LF; по
  умолчанию LF). Новые/вставленные строки используют этот стиль.
- **Существующие переносы сохраняются по-строчно**, включая смешанные LF/CRLF: buffer
  хранит разделители для каждой строки, поэтому `fromBytes → toBytes` без правок
  байт-идентичен. Это шире минимального требования задачи и защищает от «нормализации»
  чужого файла.
- **BOM**: если был — сохраняется при записи; если нет — не добавляется. `text()` BOM не
  содержит, `toBytes()` возвращает BOM.
- **Финальный newline**: наличие и точный стиль последнего переноса сохраняются при
  правках/вставке/удалении; файл без финального `\n` остаётся без него.
- **Dirty** — по содержимому, не по счётчику операций: правка «туда-обратно» снова clean;
  `markSaved()` фиксирует текущие байты. Это важно для undo (T-031).
- Кодировка — UTF-8 (как весь проект); невалидные UTF-8 байты не гарантируют round-trip
  (для `.org` предполагается UTF-8).

### Ограничения API

- Операции над строками принимают одну строку; встроенные `\n`/`\r` в `newLines`
  отклоняются — многострочные изменения делаются через `replaceRange`.
- Весь файл хранится как список строк (1 МБ/large.org — приемлемо); ленивые окна — при
  необходимости позже, API от этого не зависит.
- Android/SAF/ViewModel не трогались — это T-028/T-029.

### Тесты (JVM, выполнены)

`EditorBufferTest` — **20 тестов**:
- пустой файл, файл из одного `\n`, LF с/без финального newline;
- **все 11 фикстур byte-for-byte** (`fromBytes → toBytes`, включая `crlf.org`,
  `no-final-newline.org`, `unicode.org`, `large.org` 3 403 строки);
- BOM: обычный, BOM-only, BOM из `fromText`;
- CRLF-стиль, смешанные переносы, первый `\n` как стиль вставки;
- replace/insert/delete/replaceRange, сохранение границ и финального newline;
- dirty: правка, возврат к исходному → clean, `markSaved`, правка после save;
- ошибки диапазонов и embedded `\n`/`\r`;
- round-trip после вставки/замены с BOM/CRLF.

**Итог:** `:core:editor:test` — **20 тестов, 0 ошибок (1 класс)**.

### Инфраструктура

- `settings.gradle.kts`: `include(":core:editor")`.
- `core/editor/build.gradle.kts`: toolchain 17, `kotlin-test-junit`, fixtures system
  property.
- `scripts/check.sh` и `scripts/maybe-run-tests.sh`: JVM-прогон теперь
  `:core:io:test :core:parser:test :core:editor:test`.

## Acceptance criteria

- AC-1: round-trip LF/CRLF/no-final-newline/BOM сохраняет байты/стиль — ✅ все 11
  фикстур + BOM/смешанные синтетические кейсы.
- AC-2: `isDirty` корректен после правки, отмены правки и `markSaved` — ✅ content-based
  сравнение; тесты.
- AC-3: большой файл грузится построчно, без падений — ✅ `large.org` (3 403 строки)
  загружается и round-trip; unit-тесты JVM.

## Definition of done

- AC реализованы; новых внешних зависимостей/разрешений нет.
- `:core:editor:test` — ✅ 20 тестов, 0 ошибок; `:core:io:test` 160, `:core:parser:test` 106.
- `./scripts/check.sh` — ✅ (три JVM-модуля; Android SKIP — нет SDK).
- docs/07, OQ-007, STATE, BACKLOG, CHANGELOG, S-005 обновлены.

## Необходимые тесты

- unit JVM: загрузка/round-trip, переносы, BOM, dirty, замена диапазона, пустой файл,
  large.org — ✅.

## Риски / ограничения

- Хранится полный список строк (не streaming-to-UI). Для 1 МБ/large.org ок; ленивые окна
  — при необходимости в T-028/T-031.
- Смешанные переносы сохраняются, но вставленные строки используют стиль первого `\n` —
  осознанно и задокументировано.
- Невалидный UTF-8/очень большие файлы не проверялись; `.org` — UTF-8 по проекту.
- Undo/redo ещё нет (T-031); буфер immutable, история будет снаружи.
- Android-обвязка и SAF-запись — T-028/T-029; здесь только чистый модуль.

## Зависимости

От: T-026. На: T-028, T-029, T-031.

## Оценка сложности

M

## Затронутые файлы

- `settings.gradle.kts`, `core/editor/build.gradle.kts`
- `core/editor/src/main/java/.../EditorBuffer.kt`
- `core/editor/src/test/java/.../EditorBufferTest.kt`, `FixturePaths.kt`
- `scripts/check.sh`, `scripts/maybe-run-tests.sh`
- `docs/07`, `docs/OPEN-QUESTIONS.md`, S-005

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M4 по S-005) |
| 2026-10-29 | Реализовано: модуль `:core:editor`, `EditorBuffer` (BOM/переносы/финальный newline, edit API, dirty), 20 JVM-тестов, byte-exact round-trip всех фикстур; скрипты обновлены. |
