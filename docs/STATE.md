# STATE — текущее состояние проекта

> Обновлять после каждой задачи ([docs/15-agent-workflow.md](15-agent-workflow.md) п.7).
> Этот файл — только **текущее** состояние (≤80 строк, проверяет docs-lint):
> статусные строки и ссылки, без пересказа фактов (п.7б). Milestone M0–M67 —
> [единый архив](history/milestones/README.md) (сводная таблица + один файл на
> milestone); активные задачи — [docs/BACKLOG.md](BACKLOG.md); деплои —
> [реестр](history/deployments.md); environmental-падения —
> [docs/testing-flaky.md](testing-flaky.md).
> Дата последнего обновления: 2026-12-16 (M87/P-012/S-066: T-383…T-386 done, ADR-0027 accepted; T-387 done — connected 2×700/700, Maestro 34/34, ревью PASS и debug deploy в реестре; Dogfood подтверждён 2026-12-14 («t-387 ок»); dogfood T-387 2026-12-13: дефект — набор в большом файле O(строк); [T-393](tasks/T-393-large-file-typing-keystroke-path.md) done — dogfood T-395 принят: задержки нет, потери символов внутри редактора нет; [T-394](tasks/T-394-memory-guard-400k-pss-noise.md) done 2026-12-17 — PSS 4×file + воспроизводимый ≥8/9 verdict; 5 isolated, 2 connected 768/768, ревью PASS 0/0/0; [T-395](tasks/T-395-editor-window-field-keystroke-markup.md) done — поле окна: полоса подсветки вокруг вьюпорта с гистерезисом; эмулятор 115 → 35 мс/клавишу (A/B одной сессии), телефон 78 → 23–44 мс на команду; ревью PASS (2 круга), гейт и деплой в реестре, dogfood принят; OQ-S066-5 открыт; [T-396](tasks/T-396-ci-gate-process-mechanization.md) done — CI-гейт/хуки/ADR-0028, ревью круг 2 PASS 0/0/0; [T-388](tasks/T-388-editor-folding-sparse-structural-parity.md) blocked — R-REVIEW-IND round 5 FAIL 1/2/0: ordinary yank hidden replace, MC motion/NEW offsets, windowed visible/source lines; пятикратный лимит исчерпан, шестой круг запрещён; app JVM 1570/1570, folding+sparse device 22/22, Maestro regression 8/8, check.sh SUCCESS; connected 760 полнота + Agenda DEADLINE FAIL → targeted PASS (п.54); ветка task/T-388 не слита, не запушена; код после FAIL не менялся; решение владельца 2026-12-16 — новая [T-398](tasks/T-398-hidden-yank-mc-windowed-scroll.md) + R-ESC: четыре круга ревью (FAIL 0/3/0 → FAIL 0/3/0 → FAIL 0/2/0 → **PASS 0/0/0**), код `b99a13e6` (C-3 scroll mapping + guard всех write-path'ов, окно не барьер); **T-388+T-398 закрыты и слиты в `main`** (fast-forward, не запушено), app JVM 1597/1597, device 34/34, connected 765/765; финальный debug-деплой — [реестр](history/deployments.md), dogfood подтверждён владельцем 2026-12-16 (пп. 1–3 «ок»/«работает», AC-5 полный); далее T-389. T-399 done 2026-12-16 — M-x начала/конца буфера (S-задача по dogfood-запросу из п.3 T-398; деплой — реестр, верхняя строка). T-389 in-progress 2026-12-16 — полный гейт M87 пройден: connected 768/768 (п.54 environmental → таргет 108/108; третье событие → T-400 по R-E2E), Maestro ×2 37/37 (production-фикс whole-file selection scroll, RED×2 → GREEN), check-90/visual зелёные, R-REVIEW-IND гейт-пакета PASS 0/0/4, финальный деплой — реестр (верхняя строка); **ждёт dogfood владельца (AC-4, 6 пунктов home.org) — после подтверждения M87 закрыт**; подтверждён 2026-12-16 — **M87 закрыт** (архив — [M87](history/milestones/M87.md)). **T-392 done 2026-12-16** (команда владельца): 27 drawer-выборов/24 флоу Maestro на каноническом фильтр-блоке с hideKeyboard; гейт 24/24 + 37/37×2, `check.sh` SUCCESS, R-REVIEW-IND PASS 0/0/4, слито в `main`; п.37/43 устранены, residual 104 → п.55; [task](tasks/T-392-maestro-drawer-file-lookup.md). **T-400 done 2026-12-16** (команда владельца «продолжай разработку»): Agenda picker/IME restore (п.54) — root-cause стрессом ×30 (виртуальные часы композиции схлопывают delay-бюджет), restore-ретраи по реальному `view.postDelayed` + `hasWindowFocus()` + `DisposableEffect`; 4 полных connected без падения класса, `check.sh` SUCCESS, R-REVIEW-IND круг 2 PASS 0/0/0, слито в `main`; п.54 закрыт; PSS-шум — п.50/A/B (не продукт); [task](tasks/T-400-agenda-picker-ime-restore.md).)

## Сейчас

- **M84 закрыт 2026-12-10 (dogfood п.1–7, «все работает, закрывай задачу»):** S-062, T-355/T-356 + T-359 + дефект dogfood [T-360](tasks/T-360-agenda-picker-keyboard-restore.md); гейт — [T-357](tasks/T-357-m84-gate.md), [архив](history/milestones/M84.md).
- **M79 закрыт 2026-12-07 («ок»):** S-058 — [архив](history/milestones/M79.md), [ревью](reviews/M79-M80-keys-isearch-review.md).
- **M80 закрыт 2026-12-08 («работает»/«подтверждаю»):** mark/kill-ring S-059 (T-314…T-324)
  + дефект dogfood [T-335](tasks/T-335-yank-narrowed-crash.md) — [архив](history/milestones/M80.md); гейт [T-336](tasks/T-336-m80-gate.md).
- **M81 закрыт 2026-12-08 (dogfood п.1–7 все подтверждены):** единый слой
  ввода S-060 (P-006 фаза A) — [архив](history/milestones/M81.md); дефекты
  T-333/T-334 закрыты, ревью — [пакет](reviews/M81-S-060-input-layer-review.md),
  [дельты](reviews/T-333-T-334-round3-review.md).
- **M83 закрыт 2026-12-10 (dogfood п.1–7, «принимаю оба, закрывай»):** S-061,
  T-351…T-354; гейт/деплой `87146e4` ([T-354](tasks/T-354-m83-gate.md)) — [архив](history/milestones/M83.md).
- **M82 закрыт 2026-12-10 (dogfood п.1–7 все подтверждены):** P-008, T-347…T-350 + T-358;
  гейт/деплой `52e633f` (T-349) — [архив](history/milestones/M82.md); спека [S-063](specs/S-063-emacs-always-on.md), [ADR-0024](adr/0024-emacs-mandatory-and-always-on.md).
- **Процесс (T-296, T-318…T-320):** быстрый режим убран (T-320) — тесты
  задачи обязательны, полный гейт — на пакет и по запросу; R-REVIEW-IND;
  субагенты разрешены; маршрутизация — R-DELEG/R-ESC/R-VARIANT/R-CTX/R-PRE-REV/R-ARCH (модели — `.opencode/`). Долг (R-DEBT): 0.
- **P-007 закрыт 2026-12-09:** JVM 26 с, connected ~5 мин, Maestro 43/43 ~19 мин
  (шардинг ×2); ревью 0/2/12 — M-1/M-2 закрыты ([отчёт](reviews/P-007-test-speedup-review.md));
  T-343: Robolectric — канон (79 JVM, connected 2 IME-теста; 506 → 427).
- **M85 закрыт 2026-12-10 (dogfood п.1–7 подтверждён, «сработало, оба пункта»/«все работает»):** multiple-cursors S-064/ADR-0025, T-361…T-365 + дефекты dogfood T-370 (`C-x C-s`)/T-371 (выделения)/T-372 (тач)/T-373 (сужение EGV, пост-закрытие, «принимаю») — [архив](history/milestones/M85.md); гейт [T-365](tasks/T-365-m85-gate.md) (486/0, Maestro 45/45, перф 1.2), ревью 0/7/8 закрыты (`40ca4ff`); T-373 — 4 круга ревью PASS ([отчёт](reviews/T-373-narrowed-yank-boundary-review.md)). R-DEBT = 0.
- **M86 (S-065 occur-edit) — ЗАКРЫТ 2026-12-11 (dogfood п.1–7 «принимаю догфуд»):** T-366…T-369
  ([гейт T-369](tasks/T-369-m86-gate.md): connected 541/541, Maestro 46/46 флоу; ревью 2 круга
  [0/2/12 → 0/1/5](reviews/M86-S-065-review.md), закрыты), деплой — [реестр](history/deployments.md); [архив](history/milestones/M86.md). R-DEBT = 0.
- **M87 / P-012 / [S-066](specs/S-066-editor-only-org-buffer.md) — ЗАКРЫТ 2026-12-16 (dogfood гейта «подтверждаю»):** [архив](history/milestones/M87.md); [editor-only](proposals/P-012-unified-file-buffer.md), **Outline удаляется первым implementation-этапом без fallback**, затем fix-forward; локальные правки dirty + общий undo + явный save. [T-383](tasks/T-383-editor-only-inventory-characterization.md) done (481/481 core, 126/126 connected, [ревью PASS](reviews/S-066-stage0-review-round2.md)); [T-384](tasks/T-384-editor-only-cutover.md) done (Dogfood подтверждён владельцем, ревью PASS, деплой — [реестр](history/deployments.md)); [T-385](tasks/T-385-visible-projection-spike.md) **done** (GO R11 0/0/0; полный legacy+State 122/122, real IME, stage-paired heap/PSS, guards/check-90 зелёные; test `c71db147`); [ADR-0027](adr/0027-editor-only-visible-projection.md) **accepted** (ADR R2 0/0/0). [T-386](tasks/T-386-visible-projection-core.md) **done** (шесть кругов, итог — [PASS 0/0/0](reviews/T-386-visible-projection-core-review-round6.md)). [T-387](tasks/T-387-editor-state-projection-integration.md) **done** (connected 2×700/700, Maestro 34/34, check-90 и visual PASS, независимый круг 2 PASS 0/0/0, debug deploy — [реестр](history/deployments.md); Dogfood подтверждён владельцем 2026-12-14; OQ-S066-1/2/3/4 открыты; T-390/T-391 — «пока как есть», drawer follow-up — T-392); [T-393](tasks/T-393-large-file-typing-keystroke-path.md) done и [T-395](tasks/T-395-editor-window-field-keystroke-markup.md) done (dogfood 2026-12-14 принят: телефон 23–44 мс на команду, эмулятор 115 → 35; остатки поля окна — в T-395, вне AC); OQ-S066-5 открыт; T-388 закрыт через fix-forward [T-398](tasks/T-398-hidden-yank-mc-windowed-scroll.md) (ревью круг 4 PASS, dogfood пп.1–3); [T-399](tasks/T-399-mx-buffer-boundaries-uewk.md) done; [T-389](tasks/T-389-m87-full-gate-dogfood.md) done — гейт 2026-12-16: connected 768/768, Maestro 37/37, fix-круг whole-file scroll, ревью гейт-пакета PASS 0/0/4, dogfood 6/6. [P-011](proposals/P-011-outline-immediate-point.md)/T-381…T-382 — cancelled. R-DEBT = 0.
- **P-010 / [T-380](tasks/T-380-outline-status-line.md) — ЗАКРЫТЫ 2026-12-11 («принимаю»):** [пропозал](proposals/P-010-outline-editor-chrome.md) освободил верх outline от TopAppBar/action row; статус, ⌨/✎/⤢, сужение и mark — в нижней mode line. S-043/S-036/S-020/S-019 обновлены; реализация, независимое ревью и dogfood подтверждены. Последний деплой — [реестр](history/deployments.md).

## Milestones (последние 5; ранние — в архиве)

Детали каждого milestone — в [едином архиве](history/milestones/README.md)
(сводная таблица M0–M67 + один milestone — один файл).

| Milestone | Суть | Спека/ADR | Статус |
|---|---|---|---|
| M87 | Editor-only Org-буфер: folding/sparse/narrowing в проекции (S-066, T-383…T-389 + T-393/T-395/T-398/T-399) | S-066/ADR-0027 | закрыт 2026-12-16 (dogfood гейта «подтверждаю») — [архив](history/milestones/M87.md) |
| M86 | occur-edit: правка строк `*Occur*` с переносом в источник (T-366…T-369) | S-065/ADR-0026 | закрыт 2026-12-11 (dogfood п.1–7, «принимаю догфуд») — [архив](history/milestones/M86.md) |
| M85 | Multiple-cursors: курсоры на строках/вхождениях (S-064, T-361…T-365 + T-370/T-371/T-372) | S-064/ADR-0025 | закрыт 2026-12-10 (dogfood п.1–7, «сработало, оба пункта»/«все работает») — [архив](history/milestones/M85.md) |
| M84 | Keymap повестки: командный паритет org-agenda (S-062, T-355/T-356 + T-359 + T-360) | S-062 | закрыт 2026-12-10 (dogfood п.1–7, «все работает, закрывай задачу») — [архив](history/milestones/M84.md) |
| M83 | Буферные списки: символьный point/mark на всех поверхностях (S-061, T-351…T-354) | S-061 | закрыт 2026-12-10 (dogfood п.1–7, «принимаю оба, закрывай») — [архив](history/milestones/M83.md) |

## Инфраструктура и процесс (текущее)

- **Роли и правила:** docs/15 § «Роли и исполнение» — primary исполнитель по
  умолчанию; субагенты разрешены (2026-12-04), независимое ревью R-REVIEW-IND;
  машинное (пути, RAM, ntfy) — `~/.config/opencode/AGENTS.md` (не коммитится).
- **Гейты и проверки:** docs/15 § «Инфраструктура проверок»; эмулятор —
  `scripts/avd.sh` (headless, T-337). Хуки: pre-commit (docs-lint), commit-msg
  (Conventional+task-guard+fixture-guard), pre-push (check.sh+docs-lint); CI — второй гейт (T-296/T-396, ADR-0028).
- **Окружение:** `scripts/env.sh` — автодетект JDK/SDK/adb; visual sanity —
  `scripts/visual-sanity.sh` (артефакты light/dark + hierarchy).
- **Перф-базы:** канон — эмулятор (OQ-018 закрыт); цифры —
  [docs/11-performance.md](11-performance.md) § «Гейт-базы»; разброс —
  [testing-flaky.md](testing-flaky.md) п.11. Эталонный замер владельца
  (`home.org`, outline.load 38 мс) — docs/11 § «Замер на реальном устройстве».

## Открытые хвосты (честно)

- **Лицензия проекта — GPL-3.0-or-later** ([ADR-0029](adr/0029-license-gpl3-or-later.md), решение владельца 2026-12-14, T-397). До публичного релиза остаётся аудит сторонних лицензий дистрибутива Emacs/Termux (поправка ADR-0018).
- **Release-сборка не подписана** — выпускается только debug; keystore создаёт владелец (KeePassXC), цель канала — F-Droid, барьер — Emacs-бинарь ([OQ-059](OPEN-QUESTIONS.md), «путь 3»).
- **Бэкап/CI:** remote GitHub есть (SSH, 2026-12-06); CI **включён** как второй гейт (ADR-0028/T-396 — отмена «пока не надо» от 2026-12-09). Пуш 2026-12-14 (по команде владельца): 252 коммита до `61c4c133` включительно отправлены, pre-push `check.sh` SUCCESS без skip.
- Полный список: [docs/OPEN-QUESTIONS.md](OPEN-QUESTIONS.md).

## Текущие решения, которые можно отменить позже (temporary)

- `targetSdk/compileSdk = 36`, `minSdk = 26` — см. ADR-0008.
- Фикстуры дублируются: канон в `test-fixtures/org/`, JVM-тесты читают их через `andromacs.fixtures.dir` (без копий) — пересмотреть при появлении instrumented-тестов.
- DI вручную; Dagger/Hilt — только с ADR, когда возникнет боль (OQ-009).
- E2E-флоу независимы по фикстурам: `run.sh` делает reseed seed-папки перед каждым флоу (T-215); `large-edit.org` — исключение (check-90 после сьюта).
