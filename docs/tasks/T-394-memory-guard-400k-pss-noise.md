# T-394: Memory-guard 400k — paired median PSS на грани шума (устойчивый вердикт)

- **ID:** T-394
- **Статус:** `todo` — заведена 2026-12-13 по R-E2E после пяти повторов одного
  класса падения ([testing-flaky.md](../testing-flaky.md) п.50); старт — по команде
  владельца.
- **Milestone / связь:** M87 / сопровождение гейта T-387 (S-066, ADR-0027);
  блокирует AC-11 T-393 и полный гейт T-389.
- **Движок:** `не применимо` (test-only, основной код не меняется).

## Цель

`EditorStateProjectionMemoryTest.state400k_stagePairedCycles_retainedHeapBudgetAndPssSafety`
вечером 2026-12-13 падает по paired median PSS на **базовой сборке T-387** (2/2
изолированно, 5 FAIL из 6 прогонов на двух сборках), хотя гейт в 19:16 и 19:55 был
зелёный. Дельта PSS одного цикла гуляет 0,07–2,05 МБ при запасе медианы до бюджета
(1 227 711) около 0,15 МБ. Сделать вердикт PSS воспроизводимым: измерение различает
реальную задержанную память редактора и шум native/graphics, не ослабляя стражи
heap и leak.

## Файлы

- `app/src/androidTest/java/com/example/andromacs/feature/editor/EditorStateProjectionMemoryTest.kt`
  — только он.
- Запрещены к правке: production-код, пороги heap/leak-guard, фикстуры
  `andromacs-t385-large-400k.org` и ≥1 МиБ.

## AC

- AC-1: На базовом коде 5 изолированных прогонов класса подряд и 2 полных
  `scripts/connected-shard.sh` — PASS по всем строкам обоих сценариев; ни одного
  SKIP/ослабленного ассерта.
- AC-2: Чувствительность сохранена: существующая leak-mutation («один удержанный
  large-редактор на цикл») остаётся RED; новая мутация — удержание ~1 МиБ native/
  heap на цикл в сценарии 400k — RED по PSS или heap-строке (сохранённый ассерт).
- AC-3: В тесте объяснено (комментарий) и в [testing-flaky.md](../testing-flaky.md)
  п.50 записано, что именно меряется и почему шум больше не меняет вердикт: метод
  выбирается исполнителем с владельцем — (a) больше циклов + медиана/усечённая
  медиана, (b) несколько проб PSS на стадию после settle (минимум/медиана проб),
  (c) пересмотр основания бюджета PSS для 400k. Порог 3×файла для heap не меняется.
- AC-4: Числа до/после (медианы и разброс по стадиям) — в истории задачи.

## Проверки

```bash
. scripts/env.sh
scripts/avd.sh start
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.editor.EditorStateProjectionMemoryTest  # ×5
# мутационный контроль AC-2 — временная правка теста/хоста, RED, затем откат
scripts/connected-shard.sh   # 2 раза
scripts/avd.sh stop
```

## Dogfood

- Не применимо (test-only, деплоя нет).

## Запреты

- Не менять main-код, фикстуры и пороги heap/leak-guard; не добавлять retry/skip.
- Не поднимать порог PSS точечно «до зелёного» без решения владельца (AC-3).

## История

| Дата | Что |
|---|---|
| 2026-12-13 | Создано по R-E2E: 5 FAIL из 6 прогонов на двух сборках, A/B и числа — testing-flaky п.50 |
