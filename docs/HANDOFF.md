# HANDOFF — точка возобновления (2026-12-16: T-400 — AC-2 по классу, ревью круг 2)

> Новая сессия: прочитать этот файл, затем [STATE.md](STATE.md) и
> [BACKLOG.md](BACKLOG.md). Здесь только точка возобновления (R-HANDOFF);
> уроки — [lessons.md](lessons.md), закрытое — одной строкой со ссылкой.

## Статус

- **M87 — закрыт 2026-12-16** ([архив](history/milestones/M87.md));
  [T-392](tasks/T-392-maestro-drawer-file-lookup.md) — закрыта и слита
  (ревью PASS 0/0/4). Push `main` — по команде.
- **Активная: [T-400](tasks/T-400-agenda-picker-ime-restore.md)** (Agenda
  picker/IME restore, п.54/R-E2E). Ветка **`task/T-400`** (от `main` @
  `fbd46179`), дерево чистое. Root-cause: `delay(120)` LaunchedEffect
  схлопывается часами композиции — ретраи restore за ~26 мс, окно берёт
  фокус позже → IME навсегда скрыт (стресс ×30, итерации 24/15).
  Фикс: restore-ретраи по реальному `view.postDelayed` с гейтом
  `hasWindowFocus()` + оракул `awaitImeShown()`. **Ревью круг 1 — FAIL
  0/1/0** (postDelayed переживает отмену LaunchedEffect → T-292) →
  **круг 2 `51144fe8`:** `DisposableEffect(dialogOpen)`, onDispose снимает
  postDelayed-колбэки. Проверено: стресс 3×30 — 0 сбоев, R-INSTR 147/147;
  стресс-метод удалён — сьют 768; `check.sh` SUCCESS.
- **AC-2 по классу п.54:** 4 полных connected — **ни одного падения
  picker/IME-класса**. Полностью зелёные: RUN1/RUN2 (768/768 ×2);
  RUN3/RUN4 — красные ТОЛЬКО по п.50 paired median PSS (1MiB+ впервые,
  затем 400k) — A/B на `main`: красный-на-базе на обоих AVD, T-400 не
  причастен; п.50 дополнен событием 1MiB+ (область T-394).
- **Сейчас: R-REVIEW-IND круг 2** — сессия `ses_d7ff6de53ffek8KVTfgC6dwbJN`,
  отчёт — docs/reviews/T-400-agenda-ime-restore-review.md (раздел «Круг 2»).
  Если ход оборвался: отчёт есть → разобрать; нет — перезапустить тем же
  брифом. Оба AVD живы.

## Что дальше

1. Ревью круг 2 PASS → fast-forward в `main`; FAIL → правки класса.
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
