# HANDOFF — точка возобновления (2026-12-13)

> Новая сессия: прочитать этот файл, затем [STATE.md](STATE.md),
> [BACKLOG.md](BACKLOG.md). Здесь только точка возобновления (R-HANDOFF, docs/15):
> уроки и подводные камни — журнал [lessons.md](lessons.md), закрытое — одной
> строкой со ссылкой.

## Статус

- **Дерево чистое, фоновых субагентов нет.** Последняя правка кода —
  итерация 2 T-387 (`0ab97ea8`): поле редактора переключено на State-based
  `BasicTextField`. Поведения, которые владелец 2026-12-13 оставил как есть,
  записаны багами: [T-390](tasks/T-390-clamped-caret-input-dropped.md),
  [T-391](tasks/T-391-find-last-match-clamped-at-end.md) (`todo`, старт — по
  его команде).
- **Активен M87** (P-012 / S-066): T-383…T-386 — done (одной строкой о каждом —
  [STATE.md](STATE.md)); [T-387](tasks/T-387-editor-state-projection-integration.md)
  — in-progress (итерации 1 и 2 закрыты); T-388, T-389 — созданы. R-DEBT = 0.
- **Зелёное (итерация 2):** JVM, `check.sh`, instrumented (15 классов редактора
  и проходящие через него экраны), Maestro smoke `00,30,30a`, visual light/dark,
  мутации M01–M14 — числа и логи в «Истории изменений» task-файла T-387.
- **Последний APK владельца** — T-384 `5e1974a`
  ([реестр](history/deployments.md)): в нём ещё legacy-поле. Первый APK с
  State-полем — гейт T-389 (итерация 2 не выпускалась).
- **Контур AVD/adb остановлен** (`scripts/avd.sh status`); холодный старт —
  `scripts/avd.sh start`.
- **Outline и кандидаты B/C НЕ восстанавливать** (P-012: cutover без legacy
  fallback, fix-forward).
- **Закрыто по dogfood 11.12:** M86 (гейт T-369) и вне-milestone задачи T-374…T-380
  — task-файлы в [docs/tasks/](tasks/), деплои в реестре.
- **Инциденты 12.12, ничего не потеряно:** столкновение сессий и смерть сессии по
  rate-limit в кругах T-386 — разбор и правила в [lessons.md](lessons.md)
  (раздел T-386) и docs/15 R-HANDOFF.

## Перед правками — живые сессии

`opencode api get '/api/session?limit=10'`: основная сессия (`agent: build`) с
дочерним `reviewer`/`architect`, который ещё работает (без `outcome`), жива — она
проснётся на его отчёт и может править те же файлы; не дублировать её работу.
`outcome` основной сессии: `failed` — умерла по ошибке, по ней продолжать нельзя;
`succeeded` — ход закончен. Гибель основной сессии ловит внешний наблюдатель
`scripts/session-watch.sh` (LaunchAgent, раз в 5 минут, пуш владельцу;
`--status` — показать без отправки).

## Активная работа — T-387 (продолжать отсюда)

- **Итерация 1 закрыта** (`b52e1e1f`, `477157f4`): адаптер, вход VM, JVM-тесты.
- **Итерация 2 закрыта** (`0ab97ea8`): `EditorScreen` на public
  `BasicTextField(TextFieldState, …)`; legacy `TextFieldValue`-путь удалён,
  feature-toggle нет. Как именно — «Как переключено» в п. 2 плана task-файла (это же вход
  ревьюера гейта); уроки — раздел T-387 в [lessons.md](lessons.md).
- **Не проверено на устройстве с реальным IME** (в integrated-поле): composition
  (update/commit/cancel, discard при потере фокуса), handwriting, TalkBack,
  память — это итерация 3.
- **Полный Maestro не гонялся** (только smoke `00,30,30a`). На гейте ждать
  конфликтов у флоу, зашивающих прежние поведения: «набор после листания идёт в
  каретку поля» (T-376, теперь баг T-390) и «последний матч find на 10% верха»
  (T-262, теперь баг T-391).

## Решения владельца 2026-12-13 и открытые вопросы

- **Решено (пока как есть, записано багами):** (1) ввод на клампнутый caret
  после листания окна отбрасывается — [T-390](tasks/T-390-clamped-caret-input-dropped.md)
  (варианты A — как сейчас / B — перенаправление T-376 / C — reveal + правка в
  истинном курсоре); (2) последний матч поиска не поднимается на 10% от верха —
  [T-391](tasks/T-391-find-last-match-clamped-at-end.md) (вариант A — визуальный
  хвост — или `won't fix`). Оба `todo`, старт — по команде владельца, гейт
  T-389 не блокируют; тесты и Maestro-флоу, зашивавшие прежнее поведение,
  переписаны в T-387 итерации 2 (полный Maestro — гейт).
- **OQ-S066-2 (composition при folding)** — слово исчезает целиком на commit при
  вводе на клампнутом caret; поведение — oracle ADR-0027 §5. Проверка — real IME
  в T-387 итерации 3; правка — по команде владельца (связана с T-390).
- **OQ-S066-1** — ввод в виртуальном конце документа и два следствия: composition,
  начатая в том же кадре, что вставка в виртуальный конец, отбрасывается;
  selection-only команда после свернувшей переносы строк команды того же кадра
  stale. Проверка на устройстве — в T-387.

## Следующие шаги (порядок)

1. **M87 / T-387 — итерация 3:** `EditorStateProjectionImeTest` (real Gboard
   Korean, UK Compose, TalkBack, handwriting — точный источник/hidden/caret),
   `EditorStateProjectionMemoryTest` (полный AC-6), именованные guards из блока
   «Проверки» task-файла; мутации для новых стражей. Composition-сценарии —
   одним блоком на UI-потоке (урок шага 0 в lessons.md).
2. **Итерация 4 — гейт:** `check.sh`, `connected-shard.sh` (полнота **541** —
   пересчитать: добавились тесты), полный Maestro (сначала точечно флоу
   редактора 30…111), `visual-sanity.sh`, R-REVIEW-IND (**не более 5 кругов на
   задачу**, minor после PASS — без нового круга), деплой + dogfood-чек-лист.
3. Если владелец выбирает другой пакет, кандидаты: OQ-S065-4…7, D-1 (фокус
   поля), OQ-S062-2. Жалоба на потерю импульса fling (T-376 m-2) → отдельная
   prefetch-задача.
4. Отложенные (по запросу): D7/N2/N3 T-373; OQ-S062-2, m-1/m-2(б)/T-2 ревью M84;
   наблюдения M83.
5. **Записанные баги (по команде владельца, не блокируют гейт):** T-390, T-391
   — см. «Решения владельца».
6. Инфраструктурные хвосты: GPLv3-разбор (до публичного релиза), подпись
   release-сборки; CI — «пока не надо» (владелец). Иконка — только по запросу.

## Машинные заметки

- `. scripts/env.sh` перед Gradle/adb/эмулятором. Эмулятор — только
  `scripts/avd.sh start` (headless); второй AVD — `AVD=andromacs_test2`.
- JVM: `./gradlew :app:testDebugUnitTest :core:editor:test`; Rust:
  `(cd rust/org-parser && cargo test)`.
- Instrumented точечно: `-Pandroid.testInstrumentationRunnerArguments.class=<FQCN,…>`
  — 20 классов итерации 2 перечислены в логе `build/T-387-iter2-instr-10.log`.
  Тесты читают layout поля только на UI-потоке из `waitUntil` (урок (6) в
  lessons.md) и переводят координаты касания через `fieldTouchPosition`.
- Мутационный контроль адаптера/VM: `python3 build/mutation-t387/mutate.py`
  (M01–M14; восстанавливает исходники и сверяет sha256; во время прогона не
  запускать gradle и не править app/core).
- Логи итерации 2: `build/T-387-iter2-{jvm-final,check,instr-10,maestro-smoke}.log`,
  снимки `build/visual-sanity/T-387-iter2/`.
- Отладочные `android.util.Log` в production-коде роняют plain-JVM тесты —
  не оставлять их до JVM-прогона (урок (10)).
- Полный гейт — `scripts/check.sh` + `scripts/connected-shard.sh` + Maestro
  шардингом ×2 (46 флоу, 47 прогонов с 00).
- Конец рабочего блока: `scripts/avd.sh stop` (оба AVD), `adb kill-server`,
  `./gradlew --stop` + kill демонов по jps (RAM-политика AGENTS.md).
- ntfy-пуш — строго последний tool-call хода (`~/.config/opencode/ntfy-attn.sh`).
