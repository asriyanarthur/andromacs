# HANDOFF — точка возобновления (2026-12-10; T-354 ЗАКРЫТ коммитом 87146e4)

> Новая сессия: прочитать этот файл, затем [STATE.md](STATE.md),
> [BACKLOG.md](BACKLOG.md), архив [M83](history/milestones/M83.md) и чек-лист
> [T-354 § Dogfood](tasks/T-354-m83-gate.md). Команда владельца для старта:
> «продолжай» / ответы по dogfood M82/M83.
> Дерево чистое (после handoff-коммита), worktree нет. T-354 закрыт
> (`87146e4`): гейт M83 зелёный (connected-shard 456 с 1 environmental-ретраем
> изолированно 2/2; Maestro 43/43 шардингом с ретраем 00,70 — п.34/37;
> check-90 PASS; перф в базах docs/11; visual light/dark повестка/outline/
> clocktable PASS). Деплой `87146e4` в папке тестирования (sha256
> 72ef8a4924cf57d0…, 49 352 820 Б) — [реестр](history/deployments.md).
> Пакетное ревью M83 0/3/3 — major F-1/F-2/D-1 + minor D-2/D-3 закрыты кругом 1
> (`f7896cd`), F-3 — amend S-061 FR-2; дефект гейта D-4 закрыт кругом 2
> (`a1c3655`). **M83 ждёт dogfood владельца** (чек-лист T-354 § Dogfood,
> 7 пунктов; п.1 — смена семантики тапа обязательна).

## Где мы

- **M83 (S-061) закрыт кодом и гейтом**, AC milestone — за владельцем:
  [архив M83](history/milestones/M83.md), [ревью](reviews/M83-S-061-buffer-lists-review.md),
  [гейт-задача T-354](tasks/T-354-m83-gate.md) (отчёт + история 2 кругов).
- **M82 (P-008) тоже ждёт dogfood** (чек-лист [T-349 § Dogfood](tasks/T-349-emacs-always-on-gate.md),
  7 пунктов; деплой `52e633f`). **R-DEBT: M82+M83 = 2 (лимит)** — M84
  (S-062, T-355/T-356 → T-357) НЕ стартовать до подтверждения владельцем
  хотя бы одного milestone; при жалобах — дефект-задачи, не новый milestone.
- Отложено с обоснованием (dogfood M83): **D-3/D-4 T-353 + D-8 T-352**
  (point/регион за ellipsis maxLines=1/2 невидимы; каретка при point==length/
  пустой строке) — пределы спан-каретки, при жалобе отдельная задача;
  **D-7 T-352** (гонка tapOn+ENTER с отложенным onClick ~300 мс) — мониторинг,
  на гейте не флейчила после D-4; **наблюдение 7 ревью M83** (mark повестки
  переживает навигацию — паритет старого кода) — решение владельца вне M83.
- **testing-flaky п.37** (новое): список файлов drawer — позиция переживает
  закрытие, в части scroll-состояний text строки выпадает из a11y-дерева
  (пиксели корректны). Флоу открывают файл через фильтр (`drawer-filter`);
  расследование семантики — отдельная задача по запросу владельца.

## Следующие шаги (порядок)

1. **Dogfood владельца M82 + M83** — чек-листы T-349/T-354 § Dogfood.
   Подтверждение («принимаю» по пунктам) → закрытие milestone: архив
   M82/M83 обновить, STATE/BACKLOG, R-DEBT пересчитать.
2. После подтверждения — **M84 (S-062)**: T-355 (`s`/`d` через save-pipeline),
   T-356 (RET-варианты, паритет M-x), гейт T-357 + решение по occur-edit.
3. При жалобах dogfood: ellipsis-класс / drawer-семантика (п.37) / mark-навигация
   (наблюдение 7) — отдельные S-задачи, не круги M83.

## Подводные камни (проверено этой сессией)

- **D-4-класс:** промежуточный ПУСТОЙ буфер (ветка Loading при reload) клампит
  point в 0 необратимо — guard `lineCount == 0` перед клампом; страж —
  Robolectric `reload_preservesPointRow_notResetToFirst` (rows в harness должны
  пустеть в Loading, иначе вакуумный).
- **Maestro-оркестрация:** шарды запускать ПАРАЛЛЕЛЬНО (`--shard 1/2 --device
  emulator-5554 & --shard 2/2 --device emulator-5556 & wait`); последовательный
  запуск = ×2 время. `--only` ОБЯЗАТЕЛЬНО включает 00 (pm clear в run.sh).
- **adb-навигация после uimode-тоггла ненадёжна** (Back съедается/уходит не
  туда) — для visual-снимков конкретных экранов использовать scratch zz-флоу
  (паттерн T-353/T-354: `build/visual-sanity/m83-gate/zz*.yaml`, вне сьюта).
- **Тест-стражи Compose:** тап ставит point отложенным onClick (~300 мс) —
  `waitUntil(Selected)`, не `waitForIdle`; теги строк outline = startLine, не
  ordinal; C-n идёт по визуальным строкам буфера (многострочный slice).
- **Мутационный контроль** репродьюсеров — канон пакета: откат фикса → красный,
  возврат → зелёный (JVM 7–16 с на класс).
- Прежние уроки (Maestro doubleTapOn→tapOn+ENTER, Gboard ест C-SPC → C-2,
  LazyColumn-стражи assertDoesNotExist, IME-сага, Robolectric ensureInstalled)
  — в [testing-flaky.md](testing-flaky.md) и истории T-352/T-353.

## Машинные заметки

- `. scripts/env.sh` перед Gradle/adb/эмулятором. Эмулятор — только
  `scripts/avd.sh start` (headless); второй AVD — `AVD=andromacs_test2`.
- JVM: `./gradlew :app:testDebugUnitTest :core:keys:test :core:editor:test
  :core:emacs:test`; полный гейт — `scripts/check.sh` + `scripts/connected-shard.sh`
  (полнота **456**, EXPECTED_TOTAL в скрипте) + Maestro шардингом ×2.
- Instrumented точечно: `-Pandroid.testInstrumentationRunnerArguments.class=<FQCN>`;
  тесты редактора — 6 классов, ключи только `pressKey` (OQ-056).
- Деплой (R-DEPLOY): сборка ПОСЛЕ коммита → `cp` в
  `/Users/asriyanarthur/all/projects/2021-01-01 progs/` → sha256 → строка в
  [реестр](history/deployments.md) + dogfood-чек-лист в task-файле.
- Конец рабочего блока: `scripts/avd.sh stop` (оба AVD), `adb kill-server`,
  `./gradlew --stop` + kill демонов по jps (RAM-политика AGENTS.md).
- Отчётность: таблица последнего хода `scripts/turn-report.sh` (полная история
  `--history` — по запросу владельца); ntfy-пуш — строго последний tool-call
  хода (`~/.config/opencode/ntfy-attn.sh`).