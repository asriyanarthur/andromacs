# T-343: Пилот Robolectric — OutlineScreenTest на JVM (P-007 мера B4)

- **ID:** T-343
- **Статус:** `todo`
- **Milestone / связь:** сопровождение (тест-инфраструктура) / [P-007](../proposals/P-007-test-speedup-stage2.md) §3 B4; пирамида [docs/13](../13-testing-strategy.md)
- **Движок:** `не применимо`

## Цель

Большинство instrumented-тестов — `createComposeRule()` + fake-репозитории,
реальное устройство не нужно. Пилот: перенести `OutlineScreenTest` (81 тест,
111 с — крупнейший класс) на Robolectric (RNG) в `:app` unit. Масштабирование —
только после успешного пилота (отдельное решение).

## Файлы

- `app/build.gradle.kts` — testImplementation compose ui-test-junit4 /
  ui-test-manifest (версии через BOM);
- `app/src/test/java/.../OutlineScreenRobolectricTest.kt` (новый, пилот);
- `app/src/androidTest/.../OutlineScreenTest.kt` — НЕ удалять до вердикта
  (двойное покрытие на время пилота);
- `gradle/libs.versions.toml` — если нужны новые алиасы (ADR не нужен:
  зависимость уже в проекте, другой source set);
- `docs/testing-timings.md`;
- запрещено: продуктовый код, остальные тесты.

## AC

- AC-1: пилот-класс на JVM: тот же список тестов (81), те же ассерты
  (перенос дословный, механическая сверка как T-337 AC-1); Robolectric
  `@GraphicsMode(NATIVE)`, sdk-конфиг проекта.
- AC-2: мутационный контроль: откат одного продукта-фикса outline роняет
  тесты пилота (чувствительность не потеряна); цифра в истории.
- AC-3: замер: время класса JVM vs instrumented (111 с) — в реестре; вердикт
  о масштабировании (какие классы переносимы, какие остаются instrumented:
  кадр-зависимые «прогулки», IME, SAF) — в истории.
- AC-4: `check.sh` SUCCESS; полный connected не сломан (класс остаётся).

## Проверки

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest --tests "*OutlineScreenRobolectricTest*"
./scripts/check.sh
```

## Dogfood

- не применимо (тест-онли).

## Запреты

- Не удалять instrumented-класс до вердикта владельца о масштабировании;
  не менять продукт; отрицательный результат пилота (расхождение кадр/час-
  поведения) — честный итог с фиксацией, без подгонки.

## История

| Дата | Что |
|---|---|
| 2026-12-08 | Создано по P-007 (принято владельцем: «5. делай»). Круги: 0. |
