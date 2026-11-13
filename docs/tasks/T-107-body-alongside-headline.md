# T-107: Тело заголовка в модели и в outline (S-018)

- **ID:** T-107
- **Статус:** `done` (2026-11-12 — реализовано, тесты и сборка зелёные)
- **Milestone:** M19
- **Связь со спецификацией:** S-018 (FR-1…FR-6, AC-1…AC-7)

## Контекст

Пользователь умеет читать заметку только в редакторе: outline показывает
заголовки и метаданные, текста нет. Чтобы прочитать содержимое, нужно открыть
режим правки (S-018 §1).

Решение по архитектуре принято в S-018: **тело считает Rust-ядро** (ADR-0017 —
единственный источник модели OrgDocument), Kotlin только показывает готовый
текст. Правило выбора движка — Rust: семантика тела описана в модели v1
(ADR-0017 §4).

## Описание работы

1. **Rust-ядро** (`rust/org-parser`):
   - `model.rs`: `Headline.body: String` — собственный текст заголовка;
   - `scanner.rs`: обычные текстовые строки (не headline, не planning, не
     drawer/src, не комментарий/ключевая строка) приписываются **ближайшему
     открытому заголовку**; тело обрезается по краям от пустых строк;
   - `flat.rs`: поле `body` в плоском блобе (последним полем заголовка) +
     проброс в `to_document`/`from_document`;
   - `api.rs`: поле в UniFFI-записи `HeadlineEntry` (описание интерфейса);
   - `cache.rs`: `CACHE_FORMAT_VERSION` 1 → 2 (layout изменился — старые записи
     кэша пересоздаются, ADR-0004);
   - `snapshot.rs`: тело в golden-снапшоте (оракул миграции покрывает новое поле).
2. **`:core:parser` (Kotlin)**:
   - `OrgDocument.kt`: поле `body` в `Headline` (значение по умолчанию — пустая
     строка, чтобы не ломать существующие конструкторы);
   - `FlatDocumentCodec.kt`: чтение поля `body` из блоба;
   - `OrgParserEngine.kt`: проброс `body` в модель;
   - `SnapshotCodec.kt` (тест): поле в снапшоте — **побайтово** как в Rust.
3. **`:app` (outline)**:
   - `OutlineScreen.kt`: блок тела под метаданными (стиль `bodyMedium`,
     `onSurfaceVariant`, отступ 18 dp), превью 3 строки с многоточием;
   - если тело длиннее превью — кнопка «Показать целиком» / «Свернуть»
     (раскрытие на месте, без перехода в редактор);
   - пустое тело не показывается;
   - `strings.xml`: строки `outline_body_show` / `outline_body_hide`.
4. **Тесты**:
   - Rust: тело принадлежит своему заголовку; planning/`:PROPERTIES:`/drawer/src/
     комментарии не попадают в тело; формат блоба (тело — последнее поле);
   - JVM: то же самое через JNI; снапшоты Rust ≡ Kotlin; инкрементальный разбор
     = полный (регрессия существующего `IncrementalReparseTest`);
   - instrumented: outline показывает текст и раскрывает длинный.

## Acceptance criteria

- **AC-1.** `Headline.body` — собственный текст заголовка; метаданные и
  непрозрачные блоки в тело не попадают (S-018 FR-1/FR-2). ✅
- **AC-2.** Rust и Kotlin дают побайтово одинаковые golden-снапшоты. ✅
- **AC-3.** `reparse` = полный разбор, включая тело. ✅
- **AC-4.** Старый кэш не декодируется новым декодером (версия увеличена). ✅
- **AC-5.** Outline показывает текст под заголовком, длинный раскрывается на
  месте, пустое тело не занимает место. ✅
- **AC-6.** Разбор в бюджете: 13 мс на `home.org` (было 12 мс). ✅
- **AC-7.** `scripts/check.sh` — SUCCESS; модули/зависимости не менялись;
  Emacs не участвует. ✅

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: STATE.md, BACKLOG.md, этот файл, CHANGELOG.md, docs/06-data-model.md,
  docs/10-ui-flows.md, ADR-0016 (формат блоба).
- Коммит — Conventional Commits.

## Необходимые тесты

- unit (Rust): `scanner.rs` — принадлежность тела и исключение метаданных;
  `flat_wire.rs` — позиция поля в формате.
- unit (JVM): `HeadlineBodyTest` — контракт модели на стороне приложения;
  `IncrementalReparseTest` — инвариант инкрементального разбора.
- golden: 7 снапшотов Rust ≡ Kotlin.
- instrumented: `OutlineScreenTest` — показ и раскрытие.

## Риски

| Риск | Митигация |
|---|---|
| Смена формата блоба ломает старый кэш | Версия кэша увеличена; кэш — производные данные (ADR-0004) |
| Тело «съедает» память на больших файлах | Тело — часть модели одного документа; файл целиком в RAM не держится (NFR-07) |
| Тело смешивается с метаданными | Отдельный блок и стиль; проверяется Compose-тестом и accessibility-ассертом Maestro |
| Rust и Kotlin разошлись в кодировке тела | Оракул — golden-снапшоты (AC-2) |

## Зависимости

- От: S-004 (модель), S-015 (Rust-ядро), ADR-0016, ADR-0017.
- На: T-108 (регресс и закрытие M19).

## Оценка сложности

M (1–2 дня).

## Затронутые файлы

- `rust/org-parser/src/{model,scanner,flat,api,cache,snapshot}.rs`
- `rust/org-parser/tests/flat_wire.rs`
- `core/parser/src/main/java/com/example/andromacs/core/parser/{OrgDocument,FlatDocumentCodec,OrgParserEngine}.kt`
- `core/parser/src/test/java/com/example/andromacs/core/parser/{SnapshotCodec,SnapshotCodecTest}.kt`
- `core/parser/src/test/java/com/example/andromacs/core/parser/HeadlineBodyTest.kt` (новый)
- `core/parser/src/test/resources/snapshots/*.snap`
- `app/src/main/java/com/example/andromacs/feature/outline/OutlineScreen.kt`
- `app/src/main/res/values/strings.xml`
- `app/src/androidTest/java/com/example/andromacs/feature/outline/OutlineScreenTest.kt`
- `docs/*`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-12 | Создано; реализовано по S-018: тело в Rust-модели и в outline, кэш разбора v2, снапшоты обновлены, тесты зелёные |
| 2026-11-12 | Проверено на устройстве: E2E-флоу `.maestro/30a_outline_body.yaml` — **PASS** (содержимое под заголовком, `:PROPERTIES:` не попал в текст, редактор не открывался). Регресс и закрытие M19 — в T-108 |
