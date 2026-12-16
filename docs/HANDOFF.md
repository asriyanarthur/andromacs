# HANDOFF — точка возобновления (2026-12-16: T-400 — фикс внесён, идут 3 connected)

> Новая сессия: прочитать этот файл, затем [STATE.md](STATE.md) и
> [BACKLOG.md](BACKLOG.md). Здесь только точка возобновления (R-HANDOFF);
> уроки — [lessons.md](lessons.md), закрытое — одной строкой со ссылкой.

## Статус

- **M87 — закрыт 2026-12-16** ([архив](history/milestones/M87.md));
  [T-392](tasks/T-392-maestro-drawer-file-lookup.md) — закрыта и слита
  (ревью PASS 0/0/4). Push `main` — по команде.
- **Активная: [T-400](tasks/T-400-agenda-picker-ime-restore.md)** (Agenda
  picker/IME restore, п.54/R-E2E). Ветка **`task/T-400`** (от `main` @
  `fbd46179`), дерево чистое. Root-cause доказан стрессом ×30: `delay(120)`
  LaunchedEffect схлопывается часами композиции — ретраи restore за ~26 мс,
  окно берёт фокус позже → IME навсегда скрыт. Фикс: restore-ретраи по
  реальному `view.postDelayed` с гейтом `hasWindowFocus()` + тест-оракул
  `awaitImeShown()` (реальный поллинг dumpsys). **R-REVIEW-IND круг 1 —
  FAIL 0/1/0** (major: postDelayed переживает отмену LaunchedEffect →
  конкуренция циклов, T-292) → **круг 2 `51144fe8`:** restore на
  `DisposableEffect(dialogOpen)`, onDispose снимает postDelayed-колбэки
  (`view.removeCallbacks`). Проверено: стресс 3×30 — 0 сбоев, R-INSTR
  147/147; стресс-метод удалён — сьют 768.
- **Сейчас: повтор AC-2 — 3 полных connected** на финальном коде,
  `build/T-400-r2-connected-{1,2,3}.log`, статус —
  `build/T-400-connected.status`. Оба AVD живы. Затем `check.sh` и
  **R-REVIEW-IND круг 2** (та же сессия `ses_d7ff6de53ffek8KVTfgC6dwbJN`).

## Что дальше

1. Все 3 connected зелёные → `scripts/check.sh` (после, не параллельно) →
   ревью круг 2 → PASS → fast-forward в `main`.
2. Закрытие: task-файл (история), STATE/BACKLOG/HANDOFF; docs-коммит.
   Продукт-фикс → **debug-деплой в `~/all/small-proj/` после коммита в
   `main`** + реестр + dogfood-чек-лист владельцу (R-DEPLOY).
3. Остановка контура в конце блока: оба AVD, adb, демоны; ntfy-пуш —
   строго последний tool-call хода.
4. Очередь после T-400 — по команде: T-394 (memory-guard 400k);
   T-390/T-391 — только по команде.

## Машинные заметки

- `. scripts/env.sh`; полный connected — `scripts/connected-shard.sh`
  (`EXPECTED_TOTAL` = 768 — не менялся). Maestro — `.maestro/run.sh
  --shard N/M --device <id> --no-build --keep-emulator`.
- AVD `andromacs_test`: Gboard English (US) активна — не менять (п.51).
- ntfy-пуш — строго последний tool-call хода (`~/.config/opencode/ntfy-attn.sh`).

## Машинные заметки

- `. scripts/env.sh`; полный connected — `scripts/connected-shard.sh`
  (`EXPECTED_TOTAL` = 768 — не менялся; при новых instrumented-тестах
  обновлять в том же коммите). Maestro — `.maestro/run.sh --shard N/M
  --device <id> --no-build --keep-emulator`.
- AVD `andromacs_test`: Gboard English (US) активна — не менять (п.51).
- ntfy-пуш — строго последний tool-call хода (`~/.config/opencode/ntfy-attn.sh`).

