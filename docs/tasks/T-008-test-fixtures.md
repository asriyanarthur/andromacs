# T-008: Корпус тестовых фикстур

- **ID:** T-008
- **Статус:** done
- **Milestone:** M0
- **Связь со спецификацией:** S-001, S-004 (golden files)

## Контекст

Тесты парсера и sync требуют единого корпуса `.org`-файлов.

## Описание работы

Создать в `test-fixtures/org/`:

- `simple.org`, `todo.org`, `properties.org`, `nested.org`, `planning.org`, `large.org` (детерминированно сгенерирован, ~2000 строк);
- edge cases: `empty.org`, `no-final-newline.org`, `crlf.org`, `unicode.org` (русский/юникод), `links-and-blocks.org` (ссылки, src-блок, drawer).

Покрытие: уровни заголовков, TODO/DONE/NEXT/WAITING, приоритеты, теги, свойства, SCHEDULED/DEADLINE/CLOSED, src-блок, drawer, ссылки, пустой файл, без финального `\n`, CRLF/LF, Unicode.

## Acceptance criteria

- AC-1: 11 файлов существуют; `large.org` ≥ 1000 строк.
- AC-2: `FixtureFileTest` (T-007) читает их через `andromacs.fixtures.dir`.
- AC-3: Изменение фикстур разрешено только вместе с обновлением тестов (записано в docs/13).

## Definition of done

Стандарт.

## Необходимые тесты

`FixtureFileTest` (существование, непустота, empty.org == 0 байт, crlf содержит `\r\n`).

## Риски

- Дрейф фикстур и снапшотов → правило из AC-3 + golden-тесты в M3.

## Зависимости

От: T-001. На: T-007, T-023.

## Оценка сложности

S

## Затронутые файлы

- `test-fixtures/org/*.org`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-28 | Создано и выполнено в рамках bootstrap |
