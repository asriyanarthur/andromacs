# T-052: Clocking (учёт времени) (M9)

> ред. 2026-12-09: настройка выключения Emacs убрана (ADR-0024, P-008).
> Упоминания ключей `emacs_engine_*`, ADR-0005 и «включите движок» ниже —
> исторические: то, что было сделано тогда (убрано в P-008).


- **ID:** T-052
- **Статус:** done (чистая логика проверена JVM; Compose/SAF не проверялись — нет SDK)
- **Milestone:** M9
- **Связь со спецификацией:** S-009

## Контекст

M9 (S-009): clock-in/out и простая сводка времени в outline. Движок не требуется
(ADR-0005), сохранение — существующий pipeline (ревизии/конфликты), сеть не используется.

## API (`:core:editor/ClockEngine`)

- `clockIn(buffer, ClockTarget, timestamp: LocalDateTime): ClockResult` — добавляет
  `CLOCK: [YYYY-MM-DD Day HH:MM]` в `:LOGBOOK:` (создаёт drawer, если нет).
- `clockOut(buffer, timestamp): ClockResult` — закрывает активную строку.
- `totalTime(buffer, ClockTarget): Duration` — сумма **закрытых** интервалов в поддереве
  (`[start]--[end]` Org-стиля и компактного `[start]--HH:MM`).
- `formatTimestamp(LocalDateTime): String` — `[2026-10-29 Thu 14:05]`.
- `formatDuration(Duration): String` — `0m` / `45m` / `2h` / `1h 5m`.
- `ClockResult`: `Success(buffer)`, `AlreadyClocked`, `NoActiveClock`,
  `HeadlineMissing`, `MalformedLogbook`.

## Решения (зафиксированы)

- **Один активный clock на файл**: `clockIn` отказывает (`AlreadyClocked`), если в файле
  есть любая незакрытая `CLOCK:`-строка, даже под другим заголовком. Org при
  переключении задачи закрывает предыдущую; v1 безопаснее отказывает, чтобы не терять
  время незаметно. `clockOut` ищет активную строку по всему файлу (последнюю).
- **Формат**: открытие — `CLOCK: [YYYY-MM-DD Day HH:MM]`; закрытие в тот же день —
  `--HH:MM` (компактно, как просили в задаче); переход через полночь —
  `--[YYYY-MM-DD Day HH:MM]` (иначе `--HH:MM` неоднозначен). Сумма `=> H:MM` не
  дописывается — время считается по запросу.
  **Ред. T-276 (2026-12-02):** закрытие теперь всегда полным
  `--[YYYY-MM-DD Day HH:MM]`; компактный `--HH:MM` не понимает
  `org-clock-sum`/clocktable (Emacs 31.1), поэтому app-файлы были несовместимы
  с Emacs. Чтение legacy-компактных строк в `totalTime` сохранено.
- **День недели** — фиксированные английские сокращения (`Mon…Sun`), без зависимости
  от Locale/ICU.
- **Порядок drawer'ов**: заголовок → planning → ведущие drawers (PROPERTIES/NOTES…) →
  `:LOGBOOK:`. Новый LOGBOOK становится последним drawer'ом непосредственно под
  заголовком; существующий LOGBOOK в поддереве переиспользуется, строка вставляется
  перед его `:END:` с сохранением отступа.
- **totalTime**: только закрытые интервалы; открытые/невалидные строки игнорируются,
  исключений нет. Компактный `--HH:MM` раньше времени старта трактуется как переход
  через полночь (+1 день); Org-интервал с концом раньше старта игнорируется.
- Сканирование построчное (drawer'ы непрозрачны): литерал `CLOCK:` внутри src-блока
  может быть принят за clock — документированное ограничение v1.

## Android

- `feature.clock.ClockRepository` + `MirrorClockRepository(settings, mirrorStore,
  SafSavePipeline, now = { LocalDateTime.now() })`:
  - `clockIn(path, startLine)` / `clockOut(path)` читают зеркало, проверяют manifest
    (`MIRROR_STALE`), применяют `ClockEngine`, сохраняют один файл через
    `SafSavePipeline.save`;
  - `totals(path): Map<startLine, Duration>` — по каждому заголовку (нули не включены),
    без записи.
- `OutlineViewModel`: `clockTotals`/`clockFailure` flows, `clockIn(headline)` /
  `clockOut()`; после успеха документ перечитывается (обновляются и totals).
- `OutlineScreen`: в меню заголовка «Начать отсчёт» (`outline-clock-in-<line>`), в
  верхнем ⋮ — «Остановить отсчёт» (`outline-clock-out`); строка «Время: …» в
  outline-строке (`outline-clock-<line>`); ошибки — `outline-clock-error`.
- Compose/SAF **не компилировались и не проверялись** (нет SDK); instrumented-тесты
  добавлены как заготовки.

## Тесты

- `ClockEngineTest` — **14** (JVM, выполнены): создание LOGBOOK (planning+PROPERTIES),
  добавление в существующий LOGBOOK с отступом, отказ при активном clock, закрытие
  в тот же день `--HH:MM`, переход через полночь, отказ без активного, сумма
  (`=> H:MM` игнорируется), компактный переход через полночь, границы поддерева,
  форматирование duration, английские дни, CRLF/BOM, malformed drawer/invalid target,
  изменение только активной строки.
- `:core:editor:test` — **81** (было 67; +14).
- `:app`: `OutlineViewModelTest` +4 (totals, clockIn/clockOut и ошибка) — **не
  запускались**; instrumented `OutlineScreenTest` +2 (строка времени, меню clock out).

## Acceptance criteria

- AC-1: формат `CLOCK:` соответствует Org, локальное время, без сети — ✅ JVM
  (формат/дни), время из `LocalDateTime`.
- AC-2: повторный clock-in не создаёт две активные записи — ✅ JVM (глобальный отказ).
- AC-3: сохранение не ломает остальной файл, ошибки/конфликты как в редакторе —
  ✅ код/`SaveOutcome`-маппинг; device не проверен.
- AC-4: JVM-тесты — ✅ 14; UI не проверен без SDK.

## Definition of done

- S-009/docs/08/docs/10/STATE/BACKLOG/CHANGELOG обновлены.
- `./scripts/check.sh` ✅ (Android SKIP); дерево чистое.

## Риски

- Compose/SAF/устройство не проверялись.
- Один активный clock на **файл**, а не на папку: активный clock в другом файле не
  виден, `clockOut` в текущем файле ответит `NO_ACTIVE_CLOCK`.
- Построчный поиск `CLOCK:` может зацепить литерал внутри src-блока.
- Переход через полночь/ручные `--HH:MM` интерпретируются эвристически; отрицательные
  Org-интервалы игнорируются.
- Часовой пояс не фиксируется в строке (Org-формат без зоны); используется локальное
  время устройства.

## Зависимости

От: T-051. На: T-053, T-056.

## Оценка сложности

M

## Затронутые файлы

- `core/editor/.../ClockEngine.kt` (+тест)
- `app/.../feature/clock/{ClockRepository,MirrorClockRepository}.kt`
- `app/.../feature/outline/{OutlineViewModel,OutlineScreen}.kt`
- `app/.../app/AppContainer.kt`, `MainActivity.kt`, strings
- docs/tasks/T-052, S-009, docs/08, docs/10, STATE, BACKLOG, CHANGELOG

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M9 по S-009) |
| 2026-10-29 | Реализовано: `ClockEngine`, репозиторий/VM/UI clock-in/out и время в outline; +14 JVM-тестов (editor 81). Compose/SAF не проверены. |
