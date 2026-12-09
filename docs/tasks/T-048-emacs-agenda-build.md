# T-048: `agenda/build` через движок (M8)

> ред. 2026-12-09: настройка выключения Emacs убрана (ADR-0024, P-008).
> Упоминания ключей `emacs_engine_*`, ADR-0005 и «включите движок» ниже —
> исторические: то, что было сделано тогда (убрано в P-008).


- **ID:** T-048
- **Статус:** done (JVM-маппинг/стратегия проверены; Compose/VM в `:app` не запускались — нет SDK)
- **Ред. S-042 (M55, 2026-11-23):** дизайн engine-first для дефолтного вида
  заменён native-first (нативный дефолт всегда; Emacs — только query-режим) —
  [S-042](../specs/S-042-fast-agenda.md) FR-2, amend §17.
- **Milestone:** M8
- **Связь со спецификацией:** S-008

## Контекст

Первый семантический сценарий M8: если движок AVAILABLE — `agenda/build`, иначе
нативный `AgendaSelector` (M6). Базовый UX не зависит от Emacs (ADR-0005), сеть не
используется (ADR-0010).

## Решение по слою

Маппинг и стратегия выбора источника живут в `:core:emacs` — там уже есть
`EmacsEngine`/`AgendaBuildResult`, и это чистый JVM (тесты реально выполняются).
`:core:emacs` получил внутреннюю зависимость `:core:parser` (модели agenda S-007);
внешних зависимостей нет, цикла нет (parser ни от чего не зависит).

## Что сделано (2026-10-29)

### Маппинг (`:core:emacs`, `EmacsAgenda.kt`)

- `EmacsAgendaMapper.toGroups(result, today, weekEnd)`:
  - плоские `AgendaItem` движка проецируются в `HeadlineIndexRow` и проходят через
    **тот же** `AgendaSelector`, что и нативный путь → одинаковые фильтрация DONE,
    парсинг дат (ISO/`<...>`/`[...]`), границы секций и сортировка;
  - небезопасные mirror-пути (`..`, absolute, `~`) отбрасываются (`MirrorPath.isValid`);
  - `path` + `startLine` сохраняются → навигация `filePath + startLine` работает (AC-2).
- Дат/времени движка не нормализуем: `date` — ISO/Org-строка, время/повторители
  игнорируются, как в OQ-002.

### Стратегия источника (`:core:emacs`)

- `EmacsAgendaSource(engine = { … }, timeout = 1000 ms, query = "")`:
  - сначала `availability.first()`; не AVAILABLE → `Unavailable` **без запроса**
    (выключенный движок не добавляет задержки);
  - AVAILABLE → `agendaBuild(AgendaBuildParams(query), timeout)` внутри
    `withTimeoutOrNull` (жёсткая граница ожидания);
  - `Success` → `Loaded(groups)`, `Failure`/исключение/таймаут → `Failed(reason)`.
- `AgendaLoader(native, engine)` — единая точка выбора:
  - `Loaded` → `AgendaSource.EMACS`;
  - `Unavailable` → нативный, без пометки об ошибке;
  - `Failed` → нативный + `engineError` для UI.
- **Таймаут 1 с** (обоснование): локальный IPC-agenda должен отвечать заметно быстрее;
  после секунды показываем нативный результат, чтобы экран не ждал Emacs (ADR-0005).
  Таймаут настраивается параметром; позже можно вынести в настройки.
- Payload: только `{"query": ""}` (полный agenda-вид), без содержимого файлов; запрос
  проходит через `PayloadGuard`/`EmacsCall.toRequest` (AC-4).

### `:app` интеграция

- `AgendaViewModel`: использует `AgendaLoader`; состояние дополнено
  `source: AgendaSource` и `engineError: Boolean`; ошибка движка не попадает в
  `errorMessage` (agenda показывается всегда).
- `AgendaUiState`: источник отображается строкой `agenda-source`
  («Agenda: Emacs» / «Agenda: нативная» / «нативная · Emacs не ответил»).
- `AgendaRoute`/`AgendaViewModel.factory` принимают `emacsAgendaSource`.
- `AppContainer.emacsAgendaSource` резолвит текущий движок на каждый вызов, поэтому
  смена настроек/`restart()` подхватывается без пересоздания экрана.
- `MainActivity` передаёт источник в `AgendaRoute`.

### Тесты

- `EmacsAgendaTest` — **12** (JVM, выполнены): группировка, порядок/пути/строки,
  DONE/без ключевого слова, ISO/active/inactive/ошибка даты, небезопасные пути,
  payload без содержимого, available→Emacs, unavailable/STARTING→native, ошибка→native
  с пометкой, таймаут (реальные 30 мс) → native, отсутствие движка → native.
- `:core:emacs:test` — **74 теста, 0 ошибок** (было 62; +12).
- `:core:io` 200, `:core:parser` 157, `:core:editor` 41.
- `:app`: `AgendaViewModelTest` +4 (Emacs source, error fallback, unavailable, native),
  instrumented `AgendaScreenTest` +2 (метка источника/fallback) — **не запускались**.

## Acceptance criteria

- AC-1: AVAILABLE → движок; иначе/ошибка → нативный — ✅ JVM.
- AC-2: `filePath + startLine` сохраняются — ✅ маппинг + JVM-тест.
- AC-3: ошибка движка не ломает agenda (нативный fallback + пометка) — ✅ JVM.
- AC-4: payload без содержимого файлов — ✅ только `query`, тест кодированного запроса.

## Definition of done

- S-008/docs/09/docs/10/STATE/BACKLOG/CHANGELOG/roadmap обновлены.
- `./scripts/check.sh` ✅ (Android SKIP); дерево чистое.

## Необходимые тесты

- unit: маппинг/порядок/фильтры/пути/payload — ✅ 12 JVM.
- стратегия источника и fallback — ✅ JVM (FakeEmacsEngine, включая реальный таймаут).
- `:app` VM/UI — написаны, не запускались (нет SDK).

## Риски

- Семантика `agenda/build` у будущего sidecar может отличаться; клиент группирует
  результат сам, поэтому расхождение сведётся к составу/полям `entries`.
- Каждый refresh при включённом, но медленном движке ждёт до 1 с перед fallback.
- `query = ""` — соглашение «полный agenda»; при появлении org-query в UI параметр
  нужно прокинуть.
- Маппинг зависит от `AgendaSelector` (parser); изменение нативных правил меняет и
  engine-путь (это осознанно — единая модель).
- `:core:emacs` теперь зависит от `:core:parser`; `:app` объявляет parser напрямую.

## Зависимости

От: T-047. На: T-049.

## Оценка сложности

M

## Затронутые файлы

- `core/emacs/.../EmacsAgenda.kt` (+тест), `core/emacs/build.gradle.kts`
- `app/.../feature/agenda/{AgendaViewModel,AgendaScreen}.kt`
- `app/.../app/AppContainer.kt`, `MainActivity.kt`
- `app/src/main/res/values/strings.xml`, тесты `:app`
- docs/09, docs/10, S-008, STATE/BACKLOG/CHANGELOG/roadmap

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M8 по S-008) |
| 2026-10-29 | Реализовано: маппинг agenda/build через AgendaSelector, стратегия Emacs→native fallback (1 с), метка источника в UI; +12 JVM-тестов (emacs 74). Compose не проверен. |
