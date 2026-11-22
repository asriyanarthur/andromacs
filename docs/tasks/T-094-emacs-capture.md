# T-094: Emacs-capture — `capture/render` + предпросмотр + запись через save-pipeline

- **ID:** T-094
- **Статус:** `todo`
- **Milestone:** M51
- **Связь со спецификацией:** S-016 (US-21, FR-3…FR-6, FR-11; AC-6; TC-5, TC-6; этап 5)
- **Обоснование выбора движка:** Emacs-sidecar — семантика org-capture шаблонов
  вне модели v1 (ADR-0017 §4); запись — только приложением (ADR-0023 §1).
- **Исполнитель:** executor-pro (L: мост + протокол + UI + pipeline)

## Контекст

ADR-0023: движок возвращает предложение `{insert, line}`, приложение пишет
через существующий `SafSavePipeline` (`captureTemplate(targetPath, rendered, ts)`
уже есть; для OLP-вставки может понадобиться точечное расширение — вставка по
строке, тем же pipeline под `mirrorMutex`). Нативный capture (inbox.org, T-054)
не меняется. Мост: `andromacs-bridge.el`, версия 2 → 3; CAS по `state.tsv`.

## Описание работы

1. **Мост** (`app/src/main/assets/emacs/andromacs-bridge.el`): обработчик
   `capture/render` — проверка пути, CAS (`revision`/`hash` vs `state.tsv`,
   несовпадение → `-32604`), заполнение шаблона `org-capture-fill-template`
   (`%t`/`%u`/`%U`/`%a`/`%A`; v1 без datetree/`%^{}`/sexp — OQ-045), позиция
   вставки: конец файла или OLP-заголовок (поиск по точному пути заголовков).
   Результат `{insert, line}`. Записи в `.org` НЕТ.
2. **Протокол** (`:core:emacs`): `CaptureRenderParams/Result`, метод
   `captureRender` в `EmacsEngine` (заменяет `captureRun` — удалить, вызовов нет),
   Noop/Fake/client (без retry), PayloadGuard. `EmacsCaptureSource` — получение
   предложения + маппинг ошибок (конфликт CAS → отдельный тип).
3. **UI**: точка входа — СУЩЕСТВУЮЩИЙ capture-экран (M-x `org-capture` уже есть,
   `MxCommands.ORG_CAPTURE`; нативный путь не ломать). По US-21 добавить режим
   «Emacs-шаблон»: шаблон (текст), title, целевой файл (текущий/из панели/inbox),
   опциональный OLP-заголовок → предпросмотр фрагмента и позиции →
   «Записать»/«Отмена». Режим доступен только при включённом движке; выключен →
   недоступен с пояснением (FR-7, строка `agenda_query_engine_required`).
   Запись — через `SafSavePipeline` (конфликт-диалог штатный). Отмена ничего не
   пишет. Новую M-x команду НЕ плодить (если решишь иначе — обоснуй в отчёте).
4. **Тесты**: JVM — source с FakeEmacsEngine (success/CAS-conflict/timeout/
   unavailable), чистая функция вставки по строке (byte-exact вне вставки),
   TC-5 (CAS-отказ → файл не тронут); instrumented — TC-6 (preview→cancel→файл
   не изменён) + затронутые классы прогнать ДО отчёта (R-INSTR); selftest моста —
   кейсы render (шаблон, OLP, CAS-отказ, unsafe path); Maestro — новый флоу
   `85_emacs_capture.yaml` + письменная трассировка (R-TRACE), сьют НЕ гонять.

## Acceptance criteria

- AC-1: `capture/render` возвращает предложение; движок не пишет в `.org`
  (selftest проверяет неизменность файла).
- AC-2: CAS-несовпадение → отказ без записи; предпросмотр помечается
  «устарел», перезапрос (S-016 §8).
- AC-3: предпросмотр → «Записать» пишет через save-pipeline (ревизия растёт,
  recovery-копия, конфликт-диалог); «Отмена» — файл байт-в-байт прежний.
- AC-4: выключенный движок → пункт недоступен с пояснением; базовый UX жив.
- AC-5: JVM + затронутые instrumented + selftest зелёные; visual sanity light+dark.
- AC-6: `error.emacs.*`/`perf.emacs.call` логируют операцию (декоратор T-091).

## Проверки

- `./gradlew :core:emacs:test :core:io:test :app:testDebugUnitTest`.
- `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=<новые/затронутые FQCN>` (R-INSTR).
- visual sanity + `scripts/emacs-bridge-selftest.sh` на эмуляторе.
- НЕ запускать: полный Maestro/connected-сьют, check-90.

## Запреты

- Не коммитить. Не менять нативный capture-путь. Не писать из elisp в `.org`.
- Не трогать `SafSavePipeline` сигнатуры существующих методов (только аддитивно).
- Демоны/эмулятор не останавливать (тёплый контур).

## Затронутые файлы

- `app/src/main/assets/emacs/andromacs-bridge.el`, `emacs/tests/andromacs-bridge-self-test.el`;
- `core/emacs/.../EmacsEngine.kt`, `EmacsProtocol.kt`, `NoopEmacsEngine.kt`,
  `FakeEmacsEngine.kt`, `EmacsEngineClient.kt` + новый `EmacsCapture.kt`;
- `app/.../feature/capture/` (режим «Emacs-шаблон» существующего capture-экрана),
  `SafSavePipeline.kt` (аддитивно), `strings.xml`, `.maestro/85_emacs_capture.yaml`;
  `feature/mx/MxCommands.kt`/`OutlineScreen.kt` — только если потребуется проводка.

## Зависимости

- От: T-091 (декоратор), T-093 (ADR-0023); на: T-095 (общий CAS-механизм моста), T-097.

## Оценка сложности

L.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-22 | Создано (primary) по ADR-0023 |