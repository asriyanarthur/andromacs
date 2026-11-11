# T-083: Свойства и теги — паритет с Kotlin-парсером

- **ID:** T-083
- **Статус:** `done`
- **Milestone:** M15
- **Связь со спецификацией:** S-015 (§12 этап 2, FR-1, FR-3, AC-1), ADR-0016 (§2)

## Контекст

Этап 2 — планирование, `:PROPERTIES:` и теги с теми же значениями и
позициями, что у `:core:parser` (edge-кейсы v1: planning без даты, пустой и
незакрытый drawer, регистронезависимые ключи). Этап завершён: правила
портированы в тот же `scanner.rs` и покрыты golden-тестами.

## Описание работы

1. `scanner.rs` — порты `PlanningParser` (`SCHEDULED:`/`DEADLINE:`/`CLOSED:`,
   сырые значения), `PropertyParser` (`:KEY: value`, trim, последний ключ
   побеждает), `DrawerParser`/`SrcBlockParser` (непрозрачные блоки,
   незакрытые — до EOF/заголовка).
2. `model.rs` — привязка planning/properties к ближайшему заголовку, карта
   свойств, теги; `:PROPERTIES:` попадает в `blocks` как `DRAWER`.
3. Паритет — те же golden-снапшоты и все 11 фикстур (значения + позиции).

## Acceptance criteria

- AC-1 (в части свойств/тегов): снапшоты побайтовы, edge-кейсы — как в Kotlin.
- FR-1/FR-3: значения, позиции и порядок свойств совпадают с `:core:parser`.

## Definition of done

- AC выполнены; cargo-тесты зелёные; сборка не сломана.
- Обновлены STATE/BACKLOG/этот файл/CHANGELOG; коммиты — Conventional Commits.

## Необходимые тесты

- cargo (host): `tests/golden_snapshots.rs` — фикстуры `properties.org`,
  `planning.org`, `links-and-blocks.org`, `unicode.org`.

## Риски

- Тонкие правила (незакрытый properties перед заголовком, `::` в тегах) →
  митигация: механический порт правил + снапшоты как оракул.

## Зависимости

- От: T-082; на: T-084, T-085, T-086.

## Оценка сложности

M (1–2 дня)

## Затронутые файлы

- `rust/org-parser/src/{model.rs,scanner.rs}`
- `rust/org-parser/tests/golden_snapshots.rs`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-11 | Создано |
