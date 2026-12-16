# HANDOFF — точка возобновления (2026-12-16: T-388+T-398 закрыты, dogfood у владельца)

> Новая сессия: прочитать этот файл, затем [STATE.md](STATE.md) и
> [BACKLOG.md](BACKLOG.md). Здесь только точка возобновления (R-HANDOFF);
> уроки — [lessons.md](lessons.md) (разделы T-398/T-388 — folding/sparse,
> затем T-395, пункты 7–15), закрытое — одной строкой со ссылкой.

## Статус

- **T-388+T-398 закрыты и слиты в `main` одним пакетом** (`58558e92`,
  fast-forward от `53d82340`; **не запушено** — push по команде владельца).
  R-REVIEW-IND T-398: круг 1 FAIL 0/3/0 → круг 2 FAIL 0/3/0 → круг 3
  FAIL 0/2/0 → **круг 4 PASS 0/0/0**
  ([отчёт](reviews/T-398-review-round4.md)). **Dogfood финального APK
  подтверждён владельцем 2026-12-16: пп. 1–3 «ок»/«работает» — AC-5
  полный.** Код `b99a13e6`: C-3 windowed
  scroll mapping (visible↔source одного projection snapshot,
  identity+editCount, exhausted giant-fold intent) + ordinary guard всех
  шести write-path'ов на unclipped runs сужения (окно не барьер — паритет
  `mcOrgVisibility`; reveal+reject только для fold/sparse) + MC без hidden
  master/mark. Финальные гейты: app JVM **1597/1597**, core зелёные, device
  folding/sparse/windowed **34/34**, `check.sh` SUCCESS, connected
  **765/765**; RED → GREEN круга 3 — 4/4 (`build/T-398-review3-*.log`).
  Шестой круг не понадобился; «осознанные остатки круга 4 T-388» (лица через
  стык, якоря occur/MC до debounce-парса, Enter в свёрнутом заголовке) —
  вне AC, без заведённых задач.
- **Финальный debug-APK задеплоен** ([реестр](history/deployments.md),
  верхняя строка): `58558e92`, 49 554 885 Б, sha256 копии совпадает, путь
  `~/all/small-proj/andromacs-app-debug-arm64-v8a.apk`. **Dogfood пунктов
  1–3 финального APK — у владельца**
  ([T-398](tasks/T-398-hidden-yank-mc-windowed-scroll.md) § Dogfood);
  подтверждение закрывает AC-5 полностью. При FAIL — заводить отдельную
  дефект-задачу (не круг ревью T-398).
- **T-389 (полный гейт M87) — пройден 2026-12-16, ждёт dogfood владельца.**
  Гейт: `check.sh` SUCCESS ×2; connected **768/768** (1 environmental п.54 →
  таргет **108/108**; третье событие п.54 → по R-E2E заведена
  [T-400](tasks/T-400-agenda-picker-ime-restore.md), todo по команде);
  Maestro ×2 параллельно **37/37** — поймал и закрыл production-дефект
  `104_project_replace` (whole-file selection scroll: сетка caret-follow
  взводится whole-file запросом; RED×2 → GREEN, фикс `c28ecceb`); check-90
  все PASS (без крашей/ANR/binder, PSS 113768); visual light/dark;
  **R-REVIEW-IND гейт-пакета PASS 0/0/4**
  ([отчёт](reviews/T-389-gate-review.md)); observation-minor M-2/M-3/M-4 —
  осознанные остатки в task-файле. Финальный APK —
  [реестр](history/deployments.md) (верхняя строка). **Dogfood AC-4
  (6 пунктов home.org) — у владельца; подтверждение закрывает T-389 и M87.**
- **T-399 закрыта** (S-задача, dogfood-запрос из п.3 T-398, `b4acd0c0` в
  `main`): M-x `beginning-of-buffer`/`end-of-buffer` — границы буфера с
  любой софт-клавиатуры; клавишные `M-<`/`M->` не тронуты. Для литеральных
  хорд в UEWK — рецепт кастомной раскладки (макро-клавиша
  `M<:alt,shift,keyevent:55`) — [T-399](tasks/T-399-mx-buffer-boundaries-uewk.md)
  § Dogfood; код приложения не меняется. Гейты: MxCommandsTest 40/40,
  device 25/25, `check.sh` SUCCESS; **новый APK задеплоен**
  ([реестр](history/deployments.md), верхняя строка) — dogfood идёт по нему.
- T-396 (CI-гейт, ADR-0028) и T-397 (GPL-3.0-or-later, ADR-0029) закрыты
  ранее; release-подпись — по появлении keystore (OQ-059 «путь 3»).
- **M87 не закрыт.** Порядок: **T-389 — полный гейт M87, старт по команде**;
  T-394 — по команде; T-392 — harness follow-up; T-390/T-391 — только по
  команде.
- Фоновых субагентов нет. Дерево чистое на `main`; при расхождении сначала
  `git status`, ничего не откатывать без разбора. `main` локально опережает
  `origin/main` на пакет T-388+T-398 (pre-push гоняет полный `check.sh`).

## Проверки (что зелёное)

- **T-398/T-388, финальный код:** `check.sh` SUCCESS (core parser 462,
  app JVM 1597); полный connected (2 AVD) **765/765**; device
  `EditorFolding/Sparse/Windowed` **34/34**; круг 3 RED 4/4 → GREEN.
- **T-399:** `check.sh` SUCCESS (app JVM **1598**); MxCommandsTest
  **40/40**; device `EditorMxCommandsTest` **25/25**
  (`build/T-399-device-mx.log`); полный connected не гонялся (S-задача).
- Прежние базы (T-387: connected 2×700/700, Maestro 34/34; T-393/T-395
  dogfood принят) — [STATE.md](STATE.md) и task-файлы.

## Ограничения для продолжения

- Окно не уменьшать и пороги S-029/ADR-0020 не менять без решения владельца;
  faces S-030, find/replace, composition/reveal — без изменений.
- Спека S-030 — в редакции 2026-12-14; S-066/ADR-0027 — канон проекции;
  правки подсветки сверять с FR-C2/FR-C4/NFR-1.
- Остатки поля окна и остатки круга 4 T-388 не начинать без заведённой
  задачи и решения владельца.
- Смена платформенного interop поля (OQ-S066-5) — только R-ARCH.
- Деплой — только в `~/all/small-proj/`, имя фиксировано, сборка после
  коммита.

## Следующие шаги

1. **Dogfood владельца M87** (AC-4, 6 пунктов `home.org` в task-файле T-389) —
   APK из [реестра](history/deployments.md) (верхняя строка). Подтверждение →
   T-389 и M87 закрыты: BACKLOG-очистка, архив M87 в
   [истории](history/milestones/).
2. После M87: T-400 (picker/IME restore) и T-394 (memory-guard 400k) — по
   команде; T-392 — harness follow-up.
3. Push `main` — по команде владельца.

## Машинные заметки

- `. scripts/env.sh`; полный connected — `scripts/connected-shard.sh`
  (`EXPECTED_TOTAL` = 765; при новых instrumented-тестах обновить — он же
  ловит утерянные тесты); Maestro — `.maestro/run.sh --only <список>
  --device <id> --no-build --keep-emulator` (в `--only` обязателен `00`;
  одиночный `65` падает на первом прогоне — R-RERUN в паре с `00`).
- Проба перф: `EditorTypingPerfProbeTest` печатает PROBE-строки
  (`adb logcat -d | grep PROBE`); A/B — только на одной сессии эмулятора.
- **AVD `andromacs_test`:** `hw.keyboard=no`, Gboard — English (US) активная,
  языки English + 한국어; раскладку/языки не менять
  ([testing-flaky](testing-flaky.md) п.51).
- Instrumented-база editor: `EditorRouteImeTestBase` (hosting Activity,
  реальный `InputConnection`, `runMx`/`waitText`); при таймауте сначала
  читать сообщение падения, потом логи.
- Эмуляторы/adb/демоны: на момент handoff **оставлены запущенными** (тёплый
  контур — ждём dogfood/T-389); остановка — в конце рабочего блока по
  AGENTS.md. Syncthing — приложение — по команде владельца.
- Пуш: ключ задан в `core.sshCommand` клона; не задавать
  `GIT_SSH_COMMAND` без `-i`.
- ntfy-пуш — строго последний tool-call хода (`~/.config/opencode/ntfy-attn.sh`).
