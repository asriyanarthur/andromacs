# T-095: Emacs-refile — `refile/plan` + двухфайловый commit через RefileCommit

- **ID:** T-095
- **Статус:** `todo`
- **Milestone:** M51
- **Связь со спецификацией:** S-016 (US-22, FR-3…FR-6; AC-6; TC-5; этап 6)
- **Обоснование выбора движка:** Emacs-sidecar — перенос поддерева по правилам
  Org вне модели v1 (ADR-0017 §4); запись — только приложением (ADR-0023 §1).
- **Исполнитель:** executor-pro (L: мост + протокол + UI + двухфайловый commit)

## Контекст

ADR-0023: движок возвращает план `{source:{rangeStart,rangeEnd},
target:{line,text}}`; приложение вычисляет новые байты обоих файлов (чистая
функция) и применяет существующим `SafSavePipeline.refile` → `RefileCommit`
(preflight обоих, rollback исходника при провале target). Нативный refile
(`RefileEngine`) не меняется. CAS — по ревизиям ОБОИХ файлов (механизм T-094).
Поддерево >16 КиБ (payload guard) → честная ошибка, нативный путь доступен
(OQ-046).

## Описание работы

1. **Мост**: обработчик `refile/plan` — проверка обоих путей, CAS обоих
   (`sourceRevision`/`targetRevision` vs `state.tsv` → `-32604`, механизм
   `--check-cas`/`--state-entry` уже есть от T-094), извлечение поддерева по
   правилам Org и план перестановки с **паритетом реального `org-refile`**
   (урок T-094: позицию И уровни гарантирует сам org — симуляция в read-only
   temp-buffer функциями org, матрица фактов на реальном Emacs 31.1 обязательна:
   цель-заголовок → запись ребёнком (уровень цель+1, `org-paste-subtree`),
   цель-корень файла → уровень 1; позиция вставки и удаляемый регионsource —
   как в org-refile, включая пустые строки). Guard: план >16 КиБ → ошибка
   `-32602` с понятным текстом (OQ-046). Записи в `.org` НЕТ.
   **source == target (перенос внутри одного файла) в v1 не поддерживается**:
   честная ошибка с подсказкой «используйте нативный перенос» (нативный
   `RefileEngine` это умеет; решение primary 2026-11-22 — не плодить
   двухфайловый commit на один путь).
2. **Протокол**: `RefilePlanParams/Result`, метод `refilePlan` (заменяет
   `refileRun` — удалить), Noop/Fake/client (без retry), PayloadGuard.
   `EmacsRefileSource` — предложение + маппинг ошибок.
3. **Чистая функция применения** (`:core:io` или `:core:editor`): план →
   `(newSourceBytes, newTargetBytes)`; byte-exact вне переноса; unit-тесты
   (пустой target-файл, guard, отказ same-file).
4. **UI**: M-x команда `org-refile` (HEADING, «(Emacs)») из контекста
   заголовка-источника → target-режим «тапните заголовок-цель» (инфраструктура
   M-x target mode T-209 уже есть) → предпросмотр ДВУХ файлов (что уйдёт /
   что придёт) → «Записать»/«Отмена». Запись — `SafSavePipeline.refile`
   (rollback штатный); конфликт — штатный диалог.
5. **Тесты**: JVM — source (fake), применение плана, TC-5 (CAS-отказ → оба
   файла не тронуты), rollback-сценарии `RefileCommit` с планом; instrumented —
   preview→cancel→файлы не изменены + затронутые классы (R-INSTR); selftest —
   plan-кейсы (поддерево с детьми, CAS-отказ, guard, unsafe path); Maestro —
   `87_emacs_refile.yaml` + трассировка (R-TRACE), сьют НЕ гонять.

## Acceptance criteria

- AC-1: план переноса соответствует реальному `org-refile` (поддерево,
  позиция, уровни — матрица фактов + кросс-чеки на Emacs 31.1); движок не
  пишет в `.org`.
- AC-2: CAS любого из двух файлов → отказ, оба файла байт-в-байт прежние.
- AC-3: запись атомарна по `RefileCommit`: при провале target исходник
  откатывается (существующий механизм, проверен тестом с планом).
- AC-4: предпросмотр двух файлов; «Отмена» ничего не пишет; выключенный
  движок → пункт недоступен с пояснением.
- AC-5: поддерево >16 КиБ → понятная ошибка без записи (OQ-046 дефолт).
- AC-6: JVM + затронутые instrumented + selftest зелёные; visual sanity.
- AC-7: source == target → честная ошибка с подсказкой про нативный перенос,
  файлы не тронуты.

## Проверки

- `./gradlew :core:emacs:test :core:io:test :core:editor:test :app:testDebugUnitTest`.
- connected затронутых классов (R-INSTR); visual sanity; `scripts/emacs-bridge-selftest.sh`.
- НЕ запускать: полный Maestro/connected-сьют, check-90.

## Запреты

- Не коммитить. Не менять нативный `RefileEngine`/`RefileCommit` семантику
  (только переиспользование). Не писать из elisp в `.org`. Демоны не останавливать.

## Затронутые файлы

- `andromacs-bridge.el`, `andromacs-bridge-self-test.el`;
- `core/emacs/.../EmacsEngine.kt`, `EmacsProtocol.kt`, Noop/Fake/client +
  новый `EmacsRefile.kt`; `core/io/.../save/` (чистая функция плана);
- `feature/mx/MxCommands.kt`, `feature/outline/OutlineScreen.kt` (ветка +
  target-режим), UI предпросмотра, `strings.xml`, `.maestro/87_emacs_refile.yaml`.

## Зависимости

- От: T-094 (CAS-механизм моста, протокол-паттерн); на: T-097.

## Оценка сложности

L.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-22 | Создано (primary) по ADR-0023 |