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
  LaunchedEffect схлопывается часами композиции (виртуальное время) — все 6
  ретраев restore за ~26 мс, окно берёт фокус позже → IME навсегда скрыт.
  **Фикс `758dc598`:** restore-ретраи по реальному `view.postDelayed` с
  гейтом `hasWindowFocus()` + тест-оракул `awaitImeShown()` (реальный
  поллинг dumpsys). Проверено: стресс 3×30 — 0 сбоев; 3 оригинальных
  теста PASS; R-INSTR 146/146. Стресс-метод удалён — сьют 768.
- **Сейчас: 3 последовательных полных connected** (AC-2) —
  `build/T-400-connected-{1,2,3}.log`, статус —
  `build/T-400-connected.status`. Первый со сборкой, повторы
  `--warm --no-build`. Оба AVD живы.

## Что дальше

1. Все 3 connected зелёные → `scripts/check.sh` (после, не параллельно —
   нагрузка) → R-REVIEW-IND (контракт T-400 + diff `fbd46179..HEAD`) →
   PASS → fast-forward в `main`.
2. [testing-flaky.md](testing-flaky.md) п.54 — факт закрытия: механизм
   (виртуальные часы против реального Handler) + доказательства.
3. Закрытие: task-файл (история), STATE/BACKLOG/HANDOFF; docs-коммит.
   Продукт-фикс → **debug-деплой в `~/all/small-proj/` после коммита в
   `main`** + реестр + dogfood-чек-лист владельцу (R-DEPLOY).
4. Остановка контура в конце блока: оба AVD, adb, демоны; ntfy-пуш —
   строго последний tool-call хода.
5. Очередь после T-400 — по команде: T-394 (memory-guard 400k);
   T-390/T-391 — только по команде.

## Статус гейта (на момент запуска ревью)

- AC-2: **3 последовательных полных connected — 768/768 ×3**
  (`build/connected-shard/20261216-202230`, `-203526`, `-204808`;
  шарды 369+358 + real-IME 20+21 = 768).
- `check.sh` SUCCESS; п.54 дополнен фактом устранения (коммит `b97ecc64`).
- **R-REVIEW-IND запущен:** сессия `ses_d7ff6de53ffek8KVTfgC6dwbJN`,
  отчёт — docs/reviews/T-400-agenda-ime-restore-review.md. Если ход
  оборвался: отчёт есть → разобрать; нет — перезапустить тем же брифом.

## Машинные заметки

- `. scripts/env.sh`; полный connected — `scripts/connected-shard.sh`
  (`EXPECTED_TOTAL` = 768 — не менялся; при новых instrumented-тестах
  обновлять в том же коммите). Maestro — `.maestro/run.sh --shard N/M
  --device <id> --no-build --keep-emulator`.
- AVD `andromacs_test`: Gboard English (US) активна — не менять (п.51).
- ntfy-пуш — строго последний tool-call хода (`~/.config/opencode/ntfy-attn.sh`).

