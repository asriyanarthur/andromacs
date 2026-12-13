# HANDOFF — точка возобновления (2026-12-13)

> Новая сессия: прочитать этот файл, затем [STATE.md](STATE.md),
> [BACKLOG.md](BACKLOG.md). Здесь только точка возобновления (R-HANDOFF, docs/15):
> уроки и подводные камни — журнал [lessons.md](lessons.md), закрытое — одной
> строкой со ссылкой.

## Статус

- **Дерево чистое, фоновых субагентов нет.** Код приложения не менялся с шага 0
  итерации 2 T-387 (`3d509784`); последняя итерация — процесс-ретро 11–13.12
  ([process-notes](history/process-notes.md)).
- **Активен M87** (P-012 / S-066): T-383, T-384, T-385, T-386 — done (одной
  строкой о каждом — [STATE.md](STATE.md));
  [T-387](tasks/T-387-editor-state-projection-integration.md) — in-progress;
  T-388, T-389 — созданы. R-DEBT = 0.
- **Зелёное:** итерация 1 T-387 — `:app:testDebugUnitTest` 1391/1391,
  `:core:editor:test` 647/647, `check.sh` SUCCESS, мутации JVM 12/12; шаг 0
  итерации 2 — зонды `EditorStateProjectionTest` 8/8, мутации C01–C04 4/4.
- **Последний APK владельца** — T-384 `5e1974a`
  ([реестр](history/deployments.md)): folding/sparse/query-команды в нём дают
  явный отказ. Первый осмысленный APK — после T-387, итоговый — T-389.
- **Контур AVD/adb остановлен** (`scripts/avd.sh status`); холодный старт —
  `scripts/avd.sh start`.
- **Outline и кандидаты B/C НЕ восстанавливать** (P-012: cutover без legacy
  fallback, fix-forward).
- **Закрыто по dogfood 11.12:** M86 (гейт T-369) и вне-milestone задачи T-374,
  T-375 (иконка), T-376, T-377, T-378, T-379 (скролл и свёртка редактора и
  Outline), T-380 (P-010) — task-файлы в [docs/tasks/](tasks/), деплои в реестре.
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

- **Итерация 1 закрыта** (`b52e1e1f`, `477157f4`): core — сессия открывается на
  счётчике правок буфера (`initialEditCount`), `ApplySourceEdit` несёт
  `selectionBefore`; app — адаптер `StateVisibleProjectionAdapter` (public
  `TextFieldState` + `ScrollState` + сессия), хост реальной VM
  `EditorProjectionHost`, `onProjectionEdit` — точный write-path (`replaceRanges`,
  один undo-шаг).
- **Шаг 0 итерации 2 закрыт — зонды на эмуляторе** (`3d509784`, Compose 1.10.2,
  API 35): composition tentative, публично завершается нулевой `replace`;
  `setSelection`/`SetText` идут через `InputTransformation`; отступ `decorator`
  статичен (viewport = поле − отступы).
- **НЕ сделано:** поле `EditorScreen.kt` ещё на legacy `TextFieldValue` —
  приложение для владельца не изменилось.
- **Дальше** — «Следующие шаги», п.1 (план интеграции и факты зондов — в контракте
  [T-387](tasks/T-387-editor-state-projection-integration.md)): переключение
  `EditorScreen.kt`, затем итерации 3 и 4.
- **Уроки итерации 1 и шага 0** — раздел T-387 в [lessons.md](lessons.md).

## Вопросы владельца (не блокируют T-387; детали — [OPEN-QUESTIONS](OPEN-QUESTIONS.md))

- **OQ-S066-3** — нижний отступ find-панели (S-043 FR-5): отступ `decorator`
  статичен; дефолт B (clamp к концу). **Решение нужно до гейта T-389.**
- **OQ-S066-1** — ввод в виртуальном конце документа и два следствия: composition,
  начатая в том же кадре, что вставка в виртуальный конец, отбрасывается;
  selection-only команда после свернувшей переносы строк команды того же кадра
  stale. Проверка на устройстве — в T-387.
- **OQ-S066-2** — ввод на клампнутом caret при folding (слово исчезает целиком на
  commit); поведение — oracle, ADR-0027 §5. Проверка — real IME в T-387 и dogfood
  T-388/T-389.

## Следующие шаги (порядок)

1. **M87 / T-387 — State integration, продолжать:** итерация 1 и шаг 0 итерации 2
   закрыты. Далее по плану интеграции в контракте
   [T-387](tasks/T-387-editor-state-projection-integration.md): переключение
   `EditorScreen.kt` на `BasicTextField(TextFieldState, scrollState=…)` (точки и
   факты зондов перечислены в контракте; отступы — статичный `decorator`;
   find-панель — дефолт B по OQ-S066-3), затем итерация 3
   (instrumented: `EditorStateProjection*Test` + именованные guards), итерация 4 (гейт,
   ревью, деплой). T-386 закрыт; вопросы владельца — OQ-S066-1/2, проверка на
   устройстве — внутри T-387. **Ревью — не более 5 кругов
   на задачу (решение владельца 2026-12-13): minor после PASS закрываются без нового
   круга; после пятого круга с blocker/major — доклад владельцу.** Первый осмысленный APK — после
   T-387 (до него T-386 в приложении ничего не меняет); итоговый — T-389.
2. Если владелец выбирает другой пакет, кандидаты: OQ-S065-4…7, D-1 (фокус
   поля), OQ-S062-2. Жалоба на потерю импульса fling (T-376 m-2) → отдельная
   prefetch-задача, без counter-scroll во время fling.
3. Отложенные (по запросу): D7/N2/N3 T-373 (хвосты M85); OQ-S062-2,
   m-1/m-2(б)/T-2 ревью M84; наблюдения M83.
4. Инфраструктурные хвосты: GPLv3-разбор (до публичного релиза), подпись
   release-сборки; CI — «пока не надо» (владелец). Иконка — новый SVG/monochrome
   только по запросу, через `LauncherIconTest` и проверку safe-зоны.

## Машинные заметки

- `. scripts/env.sh` перед Gradle/adb/эмулятором. Эмулятор — только
  `scripts/avd.sh start` (headless); второй AVD — `AVD=andromacs_test2`.
- JVM: `./gradlew :app:testDebugUnitTest :core:keys:test :core:editor:test
  :core:emacs:test :core:parser:test`; Rust: `(cd rust/org-parser && cargo test)`.
- Полный гейт — `scripts/check.sh` + `scripts/connected-shard.sh`
  (полнота **541** = raw @Test; EXPECTED_TOTAL в скрипте) + Maestro шардингом ×2
  (46 флоу, 47 прогонов с 00).
- Instrumented точечно: `-Pandroid.testInstrumentationRunnerArguments.class=<FQCN>`;
  тесты редактора — 12 классов, ключи только `pressKey` (OQ-056).
- T-387: мутационный контроль адаптера/VM — `python3 build/mutation-t387/mutate.py`
  (восстанавливает исходники и сверяет sha256; во время прогона не запускать gradle);
  итог итерации 1 — 12/12 (`build/mutation-t387/summary-iter1.log`); JVM-лог
  `build/T-387-iter1-jvm.log`, check.sh — `build/T-387-iter1-check.log`;
  instrumented-стражи — `python3 build/mutation-t387/mutate_connected.py`
  (нужен эмулятор `emulator-5554`; C01–C04 4/4,
  `build/mutation-t387/summary-connected-step0*.log`); зонд-XML
  `build/T-387-iter2-step0-probe.xml`.
- Чистые этапы M87 (T-386): `python3 build/mutation-t386/mutate.py` (те же
  предосторожности; во время прогона не править `core/editor`); логи
  `build/T-386-*.log`; пакет ревью — `build/review-t386/`.
- Конец рабочего блока: `scripts/avd.sh stop` (оба AVD), `adb kill-server`,
  `./gradlew --stop` + kill демонов по jps (RAM-политика AGENTS.md).
- ntfy-пуш — строго последний tool-call хода (`~/.config/opencode/ntfy-attn.sh`).
