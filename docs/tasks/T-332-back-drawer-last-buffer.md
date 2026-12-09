# T-332: Back поверх drawer после kill последнего буфера — расследование

> Форма S-задачи: падение полного connected на гейте M81 (T-331); итог —
> harness-фикс, продукт верифицируется гейтом (Maestro + dogfood-пункт).

- **ID:** T-332
- **Статус:** `done` (закрыт вместе с M81 — 2026-12-08, dogfood п.1–7
  подтверждены; [архив M81](../history/milestones/M81.md))
- **Milestone / связь:** M81 / гейт T-331 (S-060 AC-2/AC-5)
- **Движок:** `не применимо`

## Цель

`killCurrentLastBuffer_goesHome` (BufferDrawerFlowTest) стабильно падал на
гейте: после kill единственного буфера из открытой панели «Назад» не
закрывал её (таймаут `closeDrawerWithBack`). Требовался root-cause: регресс
продукта (M81-хосты в фокусе на входе) или harness-расхождение.

## Файлы

- `app/src/androidTest/java/com/example/andromacs/feature/buffer/BufferDrawerFlowTest.kt`
  — `killCurrentLastBuffer_goesHome`: явное гашение IME-состояния после
  kill (прецедент — `backFromDirtyEditor_…` в том же классе, S-026 FR-3);
- продукт — НЕ меняется (см. «Итог»).

## AC

- AC-1: `BufferDrawerFlowTest` 14/14 зелёные (один `pressBack` закрывает
  панель после явного гашения IME);
- AC-2: вывод о продукте зафиксирован (реальный путь kill→home: следующий
  экран перезабирает IME-соединение своим KeyHostView на входе — churn
  гасится до «Назада»); продукт-верификация — полный Maestro гейта (флоу
  буферов) + dogfood-пункт «kill последнего буфера → Назад».

## Проверки

- `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.buffer.BufferDrawerFlowTest`
- Диагностика (до фикса, 3/3 воспроизведения): ImeTracker —
  `show(ime(), fromIme=false)` + `SHOW_SOFT_INPUT` в момент смерти
  сфокусированного хоста, затем `HIDE_SOFT_INPUT_BY_BACK_KEY` на
  pressBack — «Назад» потреблён IME, `drawerState.isOpen` не меняется.

## Dogfood

- Пункт в сводном чек-листе T-331 § Dogfood: убить последний буфер из
  открытой панели → первый «Назад» закрывает панель (на реальном
  домашнем экране с KeyHostView).

## Запреты

- Не «чинить» продукт вслепую (пробный редирект `focusProperties { enter =
  … }` в drawer не изменил поведения и откачен; `canBeInitialFocus` в
  этой версии Compose не существует — проверено по классам артефакта);
- не менять диспетчер «Назад» (ADR-0019), `KeyHost*`, `DrawerHost`.

## История

| Дата | Что |
|---|---|
| 2026-12-07 | Создано по итогам T-331: полный connected упал на `killCurrentLastBuffer_goesHome` (3/3 изолированно). |
| 2026-12-07 | Root-cause (по ImeTracker-логу + сравнение зелёных соседей): смерть сфокусированного KeyHostView с ЖИВОЙ IME-сессией (T-329 — хост в фокусе на входе) оставляет churn insets-состояния; IME дорисовывается, первый «Назад» уходит на `HIDE_SOFT_INPUT_BY_BACK_KEY`. В реальном приложении следующий экран перезабирает соединение — его KeyHostView берёт фокус на входе, churn гасится ДО «Назада» (потому kill-тесты с живым outline зелёные; и потому же флоу «открыть файл из drawer → Назад» исторически зелёной). Harness-«домашний» экран — голый Box БЕЗ хоста, соединение не перезабирает — потому только этот тест красный. Пробный продуктовый редирект фокуса (enter→сток) поведения не изменил — откачен. Фикс — harness: явное `Espresso.closeSoftKeyboard()` после kill (прецедент в том же классе). Круги: 1 (расследование: glm-5.3, 2 гипотезы, обе проверены логом/соседями; эскалация не потребовалась). |
| 2026-12-09 | Статус в файле приведён к архиву: `done`, задача закрыта вместе с M81 (2026-12-08) |
