# T-082: Минимальный разбор: заголовки, уровни, TODO, golden-паритет

- **ID:** T-082
- **Статус:** `done`
- **Milestone:** M15
- **Связь со спецификацией:** S-015 (§12 этап 1, FR-1, FR-3, AC-1), ADR-0016 (§2, §3)

## Контекст

Семантику v1 определяет **сканер** — прямой порт построчных правил
`:core:parser` (ADR-0016 §2: «дерево решает структуру, сканер — значения»).
Оракул — golden-снапшоты Kotlin-парсера. Этап завершён: Rust-ядро
воспроизводит их **побайтово** (AC-1), все 11 фикстур разбираются.

## Описание работы

1. `model.rs` — двойники `OrgDocument`/`Headline`/`Planning`/`Block`: значения,
   позиции, полуинтервалы `[startLine, endLine)` (FR-3).
2. `scanner.rs` — порт `HeadlineParser`/`OrgLineClassifier`/`OrgTodoKeywords`:
   звёзды/уровни, TODO-ключи и `#+TODO:`, приоритет `[#A]`, title, теги
   (Unicode + `_@#%`), BOM/CRLF.
3. `snapshot.rs` — нормализованный JSON-энкодер, идентичный кодировщику
   Kotlin-парсера.
4. `tests/golden_snapshots.rs` — сравнение с
   `core/parser/src/test/resources/snapshots/*.snap` побайтово + разбор всех
   11 фикстур `test-fixtures/org/`.

## Acceptance criteria

- AC-1: все 7 golden-снапшотов воспроизведены побайтово.
- FR-1: правила те же, что у `:core:parser`; отличие поведения — дефект.

## Definition of done

- AC выполнены; cargo-тесты зелёные; сборка не сломана.
- Обновлены STATE/BACKLOG/этот файл/CHANGELOG; коммиты — Conventional Commits.

## Необходимые тесты

- cargo (host): `tests/golden_snapshots.rs` — снапшоты побайтово + 11 фикстур.

## Риски

- Семантический дрейф Kotlin↔Rust → митигация: сканер — порт без
  «улучшений»; расхождение = красный тест, а не изменение формата.

## Зависимости

- От: T-081; на: T-083, T-086.

## Оценка сложности

L (3+ дней)

## Затронутые файлы

- `rust/org-parser/src/{model.rs,scanner.rs,snapshot.rs}`
- `rust/org-parser/tests/golden_snapshots.rs`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-11 | Создано |
