# HANDOFF — точка возобновления (2026-12-14, ночь)

> Новая сессия: прочитать этот файл, затем [STATE.md](STATE.md) и
> [BACKLOG.md](BACKLOG.md). Здесь только точка возобновления (R-HANDOFF);
> уроки — [lessons.md](lessons.md) (раздел T-395, пункты 7–15), закрытое —
> одной строкой со ссылкой.

## Статус

- **T-396 закрыта** ([ADR-0028](adr/0028-ci-second-gate-and-task-branches.md)):
  CI — второй гейт (concurrency, cargo-кэш, docs-lint в `check.sh`);
  commit-msg — Conventional Commits + task-guard + fixture-guard (ревью
  закрыло три обхода: служебные subject'ы, deletions, `.githooks/`);
  ветки `task/T-xxx` для M/L; `task-close.sh`; [START-HERE.md](START-HERE.md);
  minor после PASS — дефолт без круга. Ревью: круг 1 FAIL 0/3/2
  ([отчёт](reviews/T-396-review.md)) → круг правок (репродьюсеры RED→GREEN,
  латентный `${APK_SHA}…` unbound закрыт) → круг 2 PASS 0/0/0
  ([отчёт](reviews/T-396-review-round2.md)). Полный `check.sh` SUCCESS.
- **T-397 закрыта:** лицензия проекта — **GPL-3.0-or-later**
  ([ADR-0029](adr/0029-license-gpl3-or-later.md), решение владельца
  2026-12-14 «лицензию берём предложенную»); `LICENSE` — канонический GPLv3,
  README/CHANGELOG/DECISIONS обновлены; аудит сторонних лицензий — до
  публичного релиза. **Release-подпись / канал:** цель — F-Droid; решение
  владельца 2026-12-14 — «путь 3» ([OQ-059](OPEN-QUESTIONS.md)): keystore
  создаём всё равно (хранение — KeePassXC; в F-Droid он не участвует),
  трек «Emacs из исходников для fdroid-рецепта» — отдельной задачей по
  команде. Конфигурация подписи в Gradle — когда keystore появится.
- **T-395 закрыта — dogfood владельца принят 2026-12-14 («да, теперь
  хорошо»).** Задержка печати была в стилях подсветки: поле рисует все строки
  окна на каждом кадре, а раскраска шла отдельным кадром. Теперь лица считаются
  в той же раскладке, что и текст, и только для полосы вокруг вьюпорта
  (гистерезис: перестройка раз в ≈46 строк прокрутки). **Телефон, `home.org`:**
  78 → **23–44 мс на команду**, 1,0–1,6 кадра (было 1,36), sync 6 мс, скан
  полосы 0–3 мс — NFR-08 с трёхкратным запасом. **Эмулятор, A/B на одной
  сессии:** home-подобный 115 → 35 мс/клавишу, мелкий 117 → 35, `C-y` 121 → 53
  мс/команду, окно 65 КиБ 124/136 → 129/134. Числа, журнал и остатки — в
  [T-395](tasks/T-395-editor-window-field-keystroke-markup.md) («Dogfood круга
  2 — телефон», «Наблюдения»). Сборка — [реестр](history/deployments.md),
  верхняя строка. Ревью: round 1 FAIL → round 2 PASS 0/0/5, minor закрыты.
- **T-393 закрыта** тем же dogfood: задержки нет, потери символов внутри
  редактора нет (`stale = 0`, при наборе `rewr = 0`; владелец подтвердил).
  [OQ-S066-5](OPEN-QUESTIONS.md) (перезапуск IME-сессии State-полем) остаётся
  открытым вопросом — для пути владельца не подтверждён; AC-11 — за T-394.
- **Остатки поля окна — вне AC, задачи не заведены** (по решению владельца):
  второй кадр с любым `outputTransformation` на эмуляторе (на телефоне его
  нет); окно 65 КиБ — дорога сама раскладка длинных строк; окна из тысяч
  ссылок — раскладка секундами, как и до T-395; полоса в визуальных строках
  для длинных абзацев; один кадр 132 мс в серии из шести `C-v` за 2 с.
- M87 не закрыт. Порядок: T-388 → T-389 (старт — по команде). T-394 — по
  команде. T-392 — harness follow-up; T-390/T-391 — только по команде.
- **T-387 закрыта** — dogfood из 7 пунктов подтверждён владельцем 2026-12-14
  («t-387 ок»); OQ-S066-1…4 и T-390/T-391 — без изменений;
  [T-387](tasks/T-387-editor-state-projection-integration.md).
- Фоновых субагентов нет. Дерево чистое; при расхождении сначала проверить
  `git status`, ничего не откатывать без разбора. Main запушен 2026-12-14:
  12 коммитов T-396/T-397/OQ-059 до `32847ae7` включительно, pre-push
  `check.sh` SUCCESS; CI (ADR-0028) запущится на пуше автоматически.

## Проверки (что зелёное)

- **T-395, финальный код:** `check.sh` SUCCESS (core parser 461, app JVM
  1458); полный connected (2 AVD) **721/721**; Maestro редактора **16/16**
  (65 — со второго прогона, [testing-flaky](testing-flaky.md) п.52);
  visual sanity — светлая/тёмная (`build/spike/t395-c4-light.png`,
  `t395-c4-dark.png`); пакет `feature.editor` instrumented на одном AVD —
  315/315; A/B пробы — `build/t395-circle2r2/`; dogfood телефона — журнал в
  T-395.
- **T-393:** код круга 2 — `check.sh` SUCCESS, connected 710/710, ревью
  PASS; круг 3 (диагностика) — затронутые классы 44/44.
- **T-387:** `check.sh` SUCCESS; connected 2×700/700; 34 Maestro PASS; ревью
  PASS 0/0/0.

## Ограничения для продолжения

- Окно не уменьшать и пороги S-029/ADR-0020 не менять без решения владельца;
  faces S-030, find/replace, composition/reveal — без изменений.
- Спека S-030 — в редакции 2026-12-14 (лица в раскладке, полоса): правки
  кода подсветки сверять с FR-C2/FR-C4/NFR-1 в этой редакции.
- Остатки поля окна не начинать без заведённой задачи и решения владельца.
- Смена платформенного interop поля (OQ-S066-5) — только R-ARCH.
- Outline и legacy fallback не восстанавливать; второго renderer/write-path нет.
- Деплой — только в `~/all/small-proj/`, имя `andromacs-app-debug-arm64-v8a.apk`,
  сборка после коммита.

## Следующие шаги

1. **T-388 in-progress (ветка `task/T-388`, круги 1–2):** ядро folding
   готово — anchors/edit-deltas/reconcile, парс вне main, projection runs,
   org-cycle/глобальный цикл/show/hide, STARTUP + `.el`-персистентность;
   decoration «…» (три точки в drawWithContent вне поля, visual light/dark
   подтверждён). Следующие круги: sparse + targeted reveal (AC-2),
   структурные команды (AC-5), instrumented 4 класса + Maestro + visual
   финального гейта; merge в main — после
   `check.sh` + R-REVIEW-IND PASS (ADR-0028). Затем T-389 (полный гейт
   M87 + dogfood); T-394 — по команде (блокирует гейт T-389). Push — по команде.
2. Если владелец захочет остатки поля окна — завести задачу (кандидаты в
   «Статусе»); для кадра 132 мс — сначала журнал с `perf.editor.frames` и
   `perf.editor.window` серии быстрых `C-v`.

## Машинные заметки

- `. scripts/env.sh`; полный connected — `scripts/connected-shard.sh`
  (`EXPECTED_TOTAL` = 721; при добавлении instrumented-тестов обновить — он
  же ловит утерянные тесты); Maestro — `.maestro/run.sh --only <список>
  --device <id> --no-build --keep-emulator` (в `--only` обязателен `00`;
  `65` на первом прогоне списка падает на шаге 13 — R-RERUN в паре с `00`).
- Проба: `EditorTypingPerfProbeTest` печатает PROBE-строки с фазами и
  временем полосного скана (`adb logcat -d | grep PROBE`); варианты `k`/`l` —
  поле без transformation (эталон одного кадра), `i`/`j` — патологические
  строки. **A/B только на одной сессии эмулятора и в одном порядке
  вариантов** (базовый коммит — в отдельном worktree); числа разных
  прогонов несравнимы.
- Журнал телефона: «перезаписей поля» (`rewr`) при прокрутке — сдвиги окна
  (`perf.editor.window`), не потеря; смотреть вместе с сессией набора.
- **AVD `andromacs_test`:** `hw.keyboard=no`, Gboard — English (US) активная,
  языки English + 한국어; раскладку/языки не менять
  ([testing-flaky](testing-flaky.md) п.51).
- Пуш: ключ задан в `core.sshCommand` клона (`git config`, не коммитится),
  работает штатно. Не задавать `GIT_SSH_COMMAND` без `-i`: override без ключа
  даёт ложный `Permission denied (publickey)`. Хук pre-push гоняет полный
  `check.sh` (`. scripts/env.sh` перед `git push`).
- Эмуляторы, adb и демоны Gradle остановлены в конце рабочего блока по AGENTS.md.
  Syncthing — приложение `/Applications/Syncthing.app` по команде владельца.
- ntfy-пуш — строго последний tool-call хода (`~/.config/opencode/ntfy-attn.sh`).
