# HANDOFF — точка возобновления (2026-12-17: T-394 в работе)

> Новая сессия: прочитать этот файл, затем [STATE.md](STATE.md) и
> [BACKLOG.md](BACKLOG.md). Здесь только точка возобновления (R-HANDOFF);
> уроки — [lessons.md](lessons.md), закрытое — одной строкой со ссылкой.

## Статус

- **M87 — закрыт 2026-12-16** ([архив](history/milestones/M87.md));
  [T-392](tasks/T-392-maestro-drawer-file-lookup.md) — закрыта и слита
  (ревью PASS 0/0/4).
- **[T-400](tasks/T-400-agenda-picker-ime-restore.md) — ЗАКРЫТА
  2026-12-16** (Agenda picker/IME restore, п.54/R-E2E). Root-cause
  стрессом ×30: `delay(120)` LaunchedEffect схлопывается виртуальным
  временем композиции — ретраи restore за ~26 мс, окно берёт фокус позже →
  IME навсегда скрыт. Фикс: restore-ретраи по реальному
  `view.postDelayed` с гейтом `hasWindowFocus()` + `DisposableEffect`
  (onDispose снимает postDelayed-колбэки, T-292 сохранён) + тест-оракул
  `awaitImeShown()` (реальный поллинг dumpsys). Гейты: стресс 3×30 — 0
  сбоев, R-INSTR 147/147, `check.sh` SUCCESS, **4 полных connected — ни
  одного падения picker/IME-класса** (RUN1/RUN2 — 768/768 ×2; RUN3/RUN4 —
  красные только по п.50 PSS-шуму, A/B на `main`: красный-на-базе),
  **R-REVIEW-IND круг 2 PASS 0/0/0**
  ([отчёт](reviews/T-400-agenda-ime-restore-review.md)). Слито в `main`
  fast-forward `3f83875a`, ветка удалена. П.54 закрыт; debug-деплой —
  [реестр](history/deployments.md) (верхняя строка); **dogfood-чек-лист
  ожидает владельца** (T-400 § Dogfood).
- **[T-394](tasks/T-394-memory-guard-400k-pss-noise.md) — IN-PROGRESS
  2026-12-17**, ветка `task/T-394`: test-only стабилизация PSS 400k/1MiB+
  согласованным методом (пробы после settle + 9 measured cycles), production и
  пороги не меняются. Сейчас снимается исходный замер; код ещё не изменён.
- T-390/T-391 — только по команде. Push `main` — по команде. Канал релиза —
  F-Droid (OQ-059 «путь 3»), release — после подписи.

## Следующие шаги

1. T-394: исходный замер → реализация (b)+(a) → mutation controls → 5
   изолированных прогонов и 2 `connected-shard.sh` → R-REVIEW-IND.
2. Push `main` — по команде.

## Машинные заметки

- Дерево чистое на `main`; при расхождении сначала `git status`, ничего не
  откатывать без разбора. Pre-push гоняет полный `check.sh` (ключ — в
  `core.sshCommand` клона; `GIT_SSH_COMMAND` без `-i` не задавать).
- Эмуляторы/adb/демоны — **остановлены** (конец рабочего блока): оба AVD
  (`andromacs_test`, `andromacs_test2`), adb-сервер, Gradle/Kotlin-даемоны.
- `. scripts/env.sh`; полный connected — `scripts/connected-shard.sh`
  (`EXPECTED_TOTAL` = 768 — не менялся; при новых instrumented-тестах
  обновлять в том же коммите). Maestro — `.maestro/run.sh --shard N/M
  --device <id> --no-build --keep-emulator`.
- Уроки итерации: restore-подъёмы IME НЕ делать через `delay()` в
  LaunchedEffect — в instrumented-тестах виртуальное время схлопывает
  бюджет (реальный Handler `view.postDelayed` + гейт `hasWindowFocus()`);
  postDelayed-колбэки — через `DisposableEffect`+`onDispose`
  (`view.removeCallbacks`), НЕ LaunchedEffect+invokeOnCompletion (тот
  снял бы их сразу после постановки). П.50 paired median PSS — шумит на
  обоих сценариях (400k/1MiB+), область T-394.
- ntfy-пуш — строго последний tool-call хода (`~/.config/opencode/ntfy-attn.sh`).
