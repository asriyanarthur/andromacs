# HANDOFF — точка возобновления (2026-12-13)

> Новая сессия: прочитать этот файл, затем [STATE.md](STATE.md),
> [BACKLOG.md](BACKLOG.md). Здесь только точка возобновления (R-HANDOFF, docs/15):
> уроки — [lessons.md](lessons.md), закрытое — по ссылкам в task-файлах.

## Статус дерева

- HEAD — `c7870c6e` (отчёт T-387 ревью 1). Поверх — **незакоммиченный fix-пакет**:
  production `EditorScreen.kt`/`StateVisibleProjectionAdapter.kt`, instrumented/JVM
  guards, `scripts/connected-shard.sh` и docs. `DeferredCommandTest.kt` отмечен
  intent-to-add для полного diff. Не откатывать эти изменения.
- Активен [T-387](tasks/T-387-editor-state-projection-integration.md), итерация 4.
  **Запущен независимый круг 2:** reviewer session `ses_d8fb03623ffeYD87viRjzq7LWZ`;
  ожидаемый отчёт — `docs/reviews/T-387-state-projection-review-round2.md`.
  Не запускать дублирующего reviewer и не менять входной diff, пока он работает.
- После отчёта сначала закоммитить его отдельно. При findings — fix-forward;
  при PASS — код/тесты на чистый HEAD, затем debug deploy по R-DEPLOY.
- T-390/T-391 не менять. Outline и legacy fallback не восстанавливать.

## Что уже зелёное на текущем коде

- `check.sh` SUCCESS, app JVM 1396 + core editor 652:
  `build/T-387-review2-check-main-fix.log`.
- Полный connected **700/700**, канонические main + отдельный real-IME процесс,
  без SKIP/NOT-RUN: `build/connected-shard/20261213-191603/`, лог
  `build/T-387-review2-connected-main-fix.log`. Raw `@Test` = 700.
- Полный Maestro на production Main-fix: шард 1 — 18/18 + check-90 PASS;
  шард 2 — 16/17, затем исходный `00,30a` — 2/2 PASS. Все **34 уникальных флоу**
  имеют PASS; логи `build/T-387-review2-maestro-main-fix-*` и
  `…-rerun-30a.log`. Drawer-класс вынесен в [T-392](tasks/T-392-maestro-drawer-file-lookup.md).
- Visual State-редактора light/dark прочитан, bounds/читаемость PASS:
  `build/visual-sanity/T-387-review2-main-fix-editor/`.
- M-4 absolute heap leak normal 400 КиБ/≥1 МиБ PASS; mutation одного retained
  large editor RED именно на новом guard. Логи — в истории T-387.

## Закрытые дефекты текущего fix-пакета

- M-1: FIFO deferred candidates + повторная классификация и live MC/keymap;
  RET→ordinary, RET→RET, ordinary→RET, prefix→prefix имеют exact source/undo guards.
- M-2: explicit collapsed/reversed selection маппится после terminal reissue;
  скрытый endpoint проходит reveal policy.
- M-3: обе M-w ветки используют canonical absolute range; copy/point и cut
  reject→retry/paste покрыты exact oracles.
- M-4: absolute large-side settled heap slope на каждом stage; PSS slope —
  диагностика, прежние paired median/monotonic критерии сохранены.
- m-1: уже установленный Unexpected Keyboard проверяется по APK SHA-256.
- Gate race: highlight scanner остаётся на Default, а чтение State/публикация
  `readyHighlight` — на `Main.immediate`. Temporary Looper-check дал RED на worker;
  после фикса narrowed 2/2 и fling 1/1 зелёные. Подробный урок — lessons T-387.

## Следующие шаги

1. Дождаться круг 2, сохранить/закоммитить отчёт. Blocker/major/minor либо
   исправить с red→green и повторить нужные проверки, либо получить PASS.
2. После PASS: self-review + коммит кода/тестов; проверить чистое дерево.
3. Собрать `:app:assembleDebug`, скопировать APK в папку тестирования как
   `andromacs-app-debug-arm64-v8a.apk`, сверить полный SHA-256 и размер; добавить
   строку в [deployments.md](history/deployments.md). Выдать 7 пунктов Dogfood
   из T-387. M87 не закрыт до T-388/T-389 и подтверждения владельца.
4. Затем [T-388](tasks/T-388-editor-folding-sparse-structural-parity.md), после
   него T-389. T-392 — test-harness follow-up; T-390/T-391 только по команде.

## Открытые вопросы

- OQ-S066-1/2/4 — решения при dogfood; OQ-S066-3 оставлен как T-391.
- Не менять установленное решение bundled direct suffix fail-closed; после reveal
  suffix — отдельная live-команда. Текстовые эвристики provenance запрещены.

## Машинные заметки

- `. scripts/env.sh`; одиночные connected — `ANDROID_SERIAL=emulator-5554`;
  полный connected — `scripts/connected-shard.sh` (сам холодно поднимает оба AVD).
- Полный Maestro: `.maestro/run.sh --shard 1/2 --device <id> --no-build
  --keep-emulator` и `2/2`; 00 идёт первым на каждом шарде.
- Visual editor capture — `build/T-387-editor-visual.yaml` (временный setup),
  затем screencap/uiautomator без повторного перехода на home.
- Мутации перезаписывают исходники: не запускать при второй живой сессии;
  сейчас mutation-маркеров в `app/src` нет.
- RAM после гейта ~55% free. В конце рабочего блока остановить оба AVD через
  `scripts/avd.sh stop`, затем adb/Gradle/Kotlin daemons по AGENTS.md.
- ntfy-пуш — строго последний tool-call хода (`~/.config/opencode/ntfy-attn.sh`).
