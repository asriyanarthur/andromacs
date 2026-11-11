# T-083: Свойства и теги — паритет с Kotlin-парсером

- **ID:** T-083
- **Статус:** `done`
- **Milestone:** M15
- **Связь со спецификацией:** S-015 (§12 этап 2, FR-1, FR-3, AC-1), ADR-0016 (§2)

## Контекст

Планирование, `:PROPERTIES:` и теги — те же значения и позиции, что у
`:core:parser` (edge-кейсы v1: planning без даты, пустой и незакрытый drawer).
Этап завершён: правила портированы в тот же `scanner.rs`, покрыты golden-тестами.

## Описание работы

1. `scanner.rs` — порты `PlanningParser`/`PropertyParser`/`DrawerParser`/
   `SrcBlockParser`: сырые planning-значения, `:KEY: value` (trim, дубликат —
   последний побеждает), непрозрачные блоки, незакрытые — до EOF/заголовка.
2. `model.rs` — привязка planning/properties к ближайшему заголовку, карта
   свойств, теги; `:PROPERTIES:` в `blocks` как `DRAWER`.
3. Паритет — те же golden-снапшоты и все 11 фикстур (значения + позиции).

## Acceptance criteria

- AC-1 (свойства/теги): снапшоты побайтовы, edge-кейсы — как в Kotlin.
- FR-1/FR-3: значения, позиции и порядок свойств совпадают.

## Definition of done

- AC выполнены; cargo-тесты зелёные; сборка не сломана.
- Обновлены STATE/BACKLOG/этот файл/CHANGELOG; коммиты — Conventional Commits.

## Необходимые тесты

- cargo (host): `tests/golden_snapshots.rs` (properties/planning/
  links-and-blocks/unicode).

## Риски

- Тонкие правила (незакрытый properties перед заголовком, `::` в тегах) →
  митигация: механический порт правил + снапшоты как оракул.

## Зависимости

- От: T-082; на: T-084, T-085, T-086.

## Оценка сложности

M (1–2 дня)

## Затронутые файлы

- `rust/org-parser/src/{model,scanner}.rs`, `tests/golden_snapshots.rs`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-11 | Создано |
