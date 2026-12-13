# HANDOFF — точка возобновления (2026-12-13)

> Новая сессия: прочитать этот файл, затем [STATE.md](STATE.md),
> [BACKLOG.md](BACKLOG.md). Здесь только точка возобновления (R-HANDOFF, docs/15):
> уроки и подводные камни — журнал [lessons.md](lessons.md), закрытое — одной
> строкой со ссылкой.

## Статус

- **Дерево чистое, фоновых субагентов нет.** Последняя правка кода —
  итерация 3 T-387 (`e6f21c55`): real IME/a11y + paired memory guards, lazy
  line-backed source и packed large-buffer storage.
- **Активен M87** (P-012 / S-066): T-383…T-386 — done; [T-387](tasks/T-387-editor-state-projection-integration.md)
  — in-progress, итерации 1–3 закрыты, **итерация 4 (гейт) — активна**;
  T-388, T-389 — созданы. R-DEBT = 0.
- **Зелёное итерации 3:** app JVM 1393/1393, core editor 652/652,
  T387_STATE_GUARDS 95/95 (включая real IME 16 и memory 2), `check.sh` SUCCESS,
  мутации M01–M14 14/14 + C02/C04 2/2 + C05–C09 5/5. Числа/логи — история T-387.
- **Последний APK владельца** — T-384 `5e1974a` ([реестр](history/deployments.md));
  итерация 3 по контракту APK не выпускала. Деплой State-поля — после гейта.
- **AVD/adb запущен** (`andromacs_test`, emulator-5554, headless); для полного
  connected-гейта `connected-shard.sh` сам холодно перезапустит оба AVD.
- **Outline и кандидаты B/C НЕ восстанавливать** (P-012: cutover без fallback).
- Закрытое по dogfood и прошлым итерациям — в STATE/task-файлах, здесь не повторяется.

## Перед правками — живые сессии

`opencode api get '/api/session?limit=10'`: основная сессия (`agent: build`) с
работающим дочерним `reviewer`/`architect` жива; не дублировать её правки.
`outcome: failed` — продолжать нельзя, `succeeded` — ход закончен. Гибель ловит
внешний наблюдатель `scripts/session-watch.sh`.

## Активная работа — T-387, итерация 4

- Итерации 1–2: адаптер, вход VM и переключение `EditorScreen` на public
  State-based `BasicTextField` — завершены ранее (`b52e1e1f`, `477157f4`,
  `0ab97ea8`), см. план T-387.
- **Итерация 3 (`e6f21c55`) закрыта:** production State harness,
  `EditorStateProjectionImeTest` (16), `EditorStateProjectionMemoryTest` (2).
  Реальные Gboard Korean update/commit/cancel, focus loss, UK Compose, TalkBack,
  handwriting, EOF, clamped fold/retry и EditorRoute→VM→save имеют exact oracles.
- **AC-6:** 400 КиБ и ≥1 МиБ проходят median retained heap/PSS ≤3× file на всех
  стадиях; raw positive/negative deltas и continuous samples сохранены в
  `build/T-387-iter3-memory-*-logcat.txt`. Не ослаблять критерий.
- **Layout guards:** `GetTextLayoutResult` — только через штатный
  `performSemanticsAction`; ручной вызов из test thread/`waitUntil` дал race,
  исправлено и проверено полным 95/95.
- **T-390/T-391 остаются как есть** по решению владельца, старт — только по его
  команде. Они не блокируют гейт.

## Решения владельца и открытые вопросы

- **OQ-S066-1:** real Gboard direct и Korean в виртуальном EOF сохраняют финальный
  перенос; same-frame selection-only остаётся core-пином. Dogfood — впереди.
- **OQ-S066-2:** real Korean на visibility-clamped fold joint отклоняет слово,
  reveal восстанавливает истинный point, retry пишет в него. Dogfood — впереди.
- **OQ-S066-3:** последний матч find клампится краем — владелец оставил как есть,
  баг [T-391](tasks/T-391-find-last-match-clamped-at-end.md).
- **OQ-S066-4 (новый):** bundled direct suffix в terminal composition при reveal
  отклоняется fail-closed; после reveal тот же suffix — отдельная live-команда.
  Не угадывать provenance по тексту; core paired + real Gboard guards зелёные.
  Пересмотр — вместе с OQ-S066-2/догфудом.

## Следующие шаги (порядок)

1. **T-387 итерация 4 — гейт и APK:** `check.sh`; `connected-shard.sh`
   (**EXPECTED_TOTAL=688**, raw @Test сверен); полный Maestro шардингом ×2,
   включая 00/90 и editor flows 30…111; `check-90`; `visual-sanity.sh`;
   R-PRE-REV и R-REVIEW-IND (**не более 5 кругов**, minor после PASS — без нового
   круга). После PASS — debug build на чистом HEAD, cp, sha256, deployments,
   dogfood-чек-лист T-387.
2. Если гейт падает — root-cause/fix-forward, точечные reruns по R-RERUN;
   обязательные SKIP/NOT-RUN не принимаются. Outline/B/C не восстанавливать.
3. После T-387 — [T-388](tasks/T-388-editor-folding-sparse-structural-parity.md),
   затем финальный M87 [T-389](tasks/T-389-m87-full-gate-dogfood.md).
4. Отложенные кандидаты — OQ-S065-4…7, D-1, OQ-S062-2; T-390/T-391 — только по
   команде владельца. Жалоба на fling — отдельная prefetch-задача.

## Машинные заметки

- `. scripts/env.sh`; эмулятор — только `scripts/avd.sh start`, второй —
  `AVD=andromacs_test2`. Для одиночных Gradle connected — `ANDROID_SERIAL=emulator-5554`.
- JVM: `./gradlew :app:testDebugUnitTest :core:editor:test`; fixture для memory:
  `adb -s emulator-5554 push test-fixtures/org/large-400k.org
  /data/local/tmp/andromacs-t385-large-400k.org`.
- Основные логи итерации 3: `build/T-387-iter3-{jvm-final,check}.log`,
  `build/T-387-iter3-guards-final-2.log`, `build/T-387-iter3-guards.xml`,
  raw memory `build/T-387-iter3-memory-*-logcat.txt`.
- Мутации: `python3 build/mutation-t387/mutate.py`,
  `mutate_connected.py`, `mutate_connected_iter3.py`. Они переписывают исходники:
  во время прогона не запускать Gradle и не править app/core; SHA-256 восстановление
  обязательно.
- Полный Maestro — `.maestro/run.sh --shard 1/2 --device ...` и `2/2`; 00 идёт
  первым на каждом шарде. Visual sanity не запускать во время connected.
- Конец рабочего блока: `scripts/avd.sh stop` (оба AVD), `adb kill-server`,
  `./gradlew --stop` + kill Gradle/Kotlin daemon по jps; `memory_pressure -Q`.
- ntfy-пуш — строго последний tool-call хода (`~/.config/opencode/ntfy-attn.sh`).
