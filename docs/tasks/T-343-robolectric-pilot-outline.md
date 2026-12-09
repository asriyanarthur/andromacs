# T-343: Пилот Robolectric — OutlineScreenTest на JVM (P-007 мера B4)

- **ID:** T-343
- **Статус:** `done`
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
| 2026-12-09 | **Пилот реализован, вердикт — частичная переносимость.** Механическая копия 81 теста в `app/src/testDebug/.../OutlineScreenRobolectricTest.kt` (тела дословны; отличия: имя, `@Config(sdk=[34], qualifiers="w411dp-h914dp")` — паритет с AVD 1080x2400@420, `@GraphicsMode(NATIVE)`; хелперы `ScreenKeyTestSupport` скопированы в testDebug). Зависимости: testImplementation compose ui-test-junit4/manifest (BOM), test core-ktx/ext-junit/espresso. **Результат: 79/81 зелёные за 8–11 с против 111 с instrumented (×10–14), мутационный контроль красный→зелёный (expandAll=no-op роняет show-suball-тест).** Граница: 2 IME-смежных теста (`occurScan_includesCollapsedBodies`, `mxOrgQuery_opensTheEngineDialog`) при паритетном viewport входят в бесконечный composition-loop (AppNotIdle 60 с; org-query — OOM test-JVM после 41 мин; sdk 34/35, с density и без — одинаково); на дефолтном viewport Robolectric они проходят, но тогда падает палитра-за-фолдом — viewport-зависимая fidelity-дыра IME/insets-эффектов продукта, НЕ дефект продукта (instrumented на том же viewport эмулятора зелёный). Оба — `@Ignore` с причиной; instrumented-класс покрыт полностью и остаётся каноном. Release-unit-вариант пилот не содержит (testDebug source set; «Unable to resolve ComponentActivity» в release — манифест ui-test-manifest только debug). check.sh SUCCESS. **Вердикт о масштабировании:** вслепую не масштабировать; кандидаты следующих пилотов — классы без IME-смежных панелей (Settings/FileDrawer/versions); либо отдельное исследование loop (insets-эффекты под Robolectric). Судьба пилот-копии (оставить/удалить) — решение владельца при закрытии пакета. Круги: 1; qwen4-max. |
| 2026-12-09 | **Судьба пилот-копии — решение владельца: «оставить те что быстрее, два в игнор или удалить».** Решено: быстрый класс — канон, `@Ignore` не нужен, дублей нет. Итог: JVM-Robolectric `OutlineScreenRobolectricTest` = **79 тестов** (два IME-смежных удалены — их не воспроизводит RNG), instrumented `OutlineScreenTest` сокращён до **2 тестов** (`mxOrgQuery_opensTheEngineDialog`, `occurScan_includesCollapsedBodies`) — покрытие полное, 79+2 = прежние 81. Connected-сьют 506 → **427** (константа `connected-shard.sh` и docs/15 обновлены). |
| 2026-12-09 | **Перепроверка по запросу владельца.** Константа `EXPECTED_TOTAL=427` была выставлена по счёту `@Test` без прогона гейта — прогнал: полный connected шардинг ×2 на `d8d064f`, **427/0** (231 + 196; 228 с + 183 с; весь скрипт ~4 м 15 с), строка в реестре таймингов. Кандидаты на дальнейший перенос измерены (connected, изолированно, headless): Settings 12 — 5,9 с; FileDrawer 13 — 7,7 с; FolderSetup 14 — 4,5 с; VersionView 12 — 12,9 с; MxBufferSheet 6 — 4,7 с (итого 57 тестов, 35,7 с); Clocktable 18 — 19,3 с; BufferDrawer 14 — 27,9 с; Occur 36 — 65,8 с; Agenda 89 — 70,0 с. Перенос цельных IME-насыщенных классов (Agenda/Occur) — непроверенная гипотеза риска, не факт. Вердикт о масштабировании — за владельцем. |
| 2026-12-09 | **Вердикт владельца о масштабировании: «не масштабируем».** Пилот остаётся единственным перенесённым классом: перенос безопасных 57 тестов из пяти классов дал бы около полминуты (35,7 с на эмуляторе), а перенос IME-насыщенных классов не проверен. Пересмотр — по запросу владельца при росте времени connected-сьюта. |
