# T-341: Шардинг connected и Maestro на 2 эмулятора (P-007 меры B2+C2)

- **ID:** T-341
- **Статус:** `todo`
- **Milestone / связь:** сопровождение (тест-инфраструктура) / [P-007](../proposals/P-007-test-speedup-stage2.md) §3 B2, §4 C2
- **Движок:** `не применимо`

## Цель

Полный connected 11.5 мин и Maestro 38.7 мин идут на одном эмуляторе.
Распараллелить на два headless-эмулятора: connected — шардинг раннера
(`numShards`/`shardIndex`), Maestro — шардинг флоу в `run.sh`. Владелец
разрешил пробу с контролем RAM («посмотрим, будет по рам держать или нет»).

## Файлы

- `scripts/avd.sh` — второй AVD (`andromacs_test2`, создать через avdmanager,
  hw.ramSize 1536M; система — та же android-35/google_apis/arm64-v8a);
- `.maestro/run.sh` — `--shard i/n`: деление списка флоу; `00` первым на
  каждом устройстве; `90`+check-90 и пост-проверка `50` — на устройстве своего
  шарда; свой `OUT_DIR` на шард;
- `scripts/connected-shard.sh` (новый) — два параллельных
  `connectedDebugAndroidTest` с `ANDROID_SERIAL` и
  `-Pandroid.testInstrumentationRunnerArguments.numShards=2,shardIndex=…`;
- `docs/15-agent-workflow.md` § «Инфраструктура проверок» — рецепт;
- `docs/testing-timings.md`, `docs/testing-flaky.md`;
- запрещено: тестовый/продуктовый код; одиночный режим (дефолт) должен
  остаться рабочим.

## AC

- AC-1: connected шардинг: 506 тестов, сумма шардов = полный список (без
  потерь/дублей), зелёный; время ≤7 мин (оценка ~6); RAM-отчёт
  (`memory_pressure -Q` до/во время/после, free ≥15% — иначе стоп и доклад
  владельцу, откат на один эмулятор).
- AC-2: Maestro шардинг: 43 флоу, сумма шардов = полный список, зелёный
  (после T-339); время ≤22 мин (оценка ~20); check-90 и пост-проверка 50
  работают в шардинге.
- AC-3: одиночный режим не сломан (`run.sh` без `--shard`, `avd.sh` как раньше);
  `check.sh` SUCCESS.
- AC-4: вердикт по RAM зафиксирован в истории с цифрами; при нестабильности —
  шардинг остаётся опцией, дефолт — один эмулятор.

## Проверки

```bash
. scripts/env.sh
scripts/connected-shard.sh                     # 2 эмулятора
.maestro/run.sh --shard 1/2 --keep-emulator &  # рецепт — в скрипте/доке
.maestro/run.sh --shard 2/2 --keep-emulator &
```

## Dogfood

- не применимо (тест-инфраструктура).

## Запреты

- Не трогать пользовательские приложения ради RAM; не запускать два
  visual-sanity/connected-батча на одном устройстве (flaky п.19);
  не шардить порядок-зависимые флоу (90/check-90, 50) по разным устройствам.

## История

| Дата | Что |
|---|---|
| 2026-12-08 | Создано по P-007 (владелец: «4. согласен, пробуй… по рам»). Круги: 0. |
| 2026-12-09 | **Реализация + функциональная проверка.** AVD `andromacs_test2` (pixel_7-паритет, RAM 1536M); `avd.sh` — AVD-aware start/stop (`adb emu avd name`, при двух эмуляторах чужой не трогается); `run.sh` — `--shard i/n` (00 первым на каждом устройстве, round-robin остальных, свой OUT_DIR) + ANDROID_SERIAL; `scripts/connected-shard.sh` — сборка один раз, установка на оба, `am instrument numShards=2` параллельно, разбор «OK (N tests)»/«FAILURES!!!», RAM-мониторинг. Прогон (фон): **272+234=506 — полнота шардинга ✓**; 1 падение `AgendaFocusRestorationTest.focusReturnsAfterTheMxSheetCloses` — IME-флейк под нагрузкой (flaky п.30), изолированно зелёный. **RAM free 37–41% — держит даже с параллельной сессией владельца.** Время ~11,2 мин — выигрыша под фон-нагрузкой нет (CPU-конкуренция); официальные замеры AC-1/AC-2 — в тихом контуре. Парсер итогов исправлен (формат am instrument без -r). Круги: 1; qwen4-max. |
