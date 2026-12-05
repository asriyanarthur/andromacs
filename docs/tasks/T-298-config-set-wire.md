# T-298: wire-метод config/set — список исключений в протокол (S-054 FR-4)

- **ID:** T-298
- **Статус:** `done` (2026-12-05; ревью R-REVIEW-IND пройдено —
  [отчёт](../reviews/S-054-review-tags-exclusion.md), 0 blocker/major)
- **Milestone:** M73
- **Связь со спецификацией:** [S-054](../specs/S-054-tags-exclude-from-inheritance.md) FR-4
- **Обоснование выбора движка:** `Emacs-sidecar` — метод конфигурирует
  org-переменную движка (`org-tags-exclude-from-inheritance`); семантика
  наследования вне модели v1 (ADR-0018 §2, R-ENGINE).

## Контекст

Протокол S-008 аддитивный: новые методы добавляются без смены версии
прецеденты capture/render (bridge 3), clock/table (bridge 7). Мост реализует
`config/set` в T-299; здесь — типизированный клиентский контракт.
`ConfigSetParams` валидирует теги через `OrgTagsExclusion` (T-297;
`:core:emacs` уже зависит от `:core:parser`).

## Описание работы

1. `core/emacs/.../EmacsProtocol.kt`:
   - `EmacsMethods.CONFIG_SET = "config/set"` (KDoc: S-054 FR-4, bridge v8);
   - `data class ConfigSetParams(val tags: List<String>)` — init: каждый тег
     проходит `OrgTagsExclusion.isValidTag` (`require` с понятным сообщением);
     пустой список допустим;
   - `EmacsCall.ConfigSet(params)` — `paramsJson()`:
     `"tagsExcludeFromInheritance" to JsonValue.Arr(params.tags.map(JsonValue::Str))`
     (паттерн `olp` в `CaptureRender`, EmacsProtocol.kt:377).
2. `core/emacs/.../EmacsEngine.kt`:
   `suspend fun configSet(request: ConfigSetParams, timeout: Duration = DEFAULT_TIMEOUT): EngineResult<AckResult>`.
3. `core/emacs/.../EmacsEngineClient.kt`:
   `call(EmacsCall.ConfigSet(request), timeout, idempotent = true, EmacsResultCodec::ack)`
   (паттерн `fileChanged`, строка 74).
4. `core/emacs/.../FakeEmacsEngine.kt` — `next(timeout)`;
   `core/emacs/.../NoopEmacsEngine.kt` — `unavailable()`.
5. `app/src/main/java/com/example/andromacs/core/emacs/InstrumentedEmacsEngine.kt` —
   `logged(EmacsMethods.CONFIG_SET) { delegate.configSet(request, timeout) }`.
6. Тесты: `JsonRpcCodecTest` (сериализация params, пустой массив),
   `EmacsEngineTest` (Fake/configSet), валидация `ConfigSetParams`
   (невалидный тег → IllegalArgumentException).

## Acceptance criteria

- AC-1: `EmacsCall.ConfigSet(ConfigSetParams(listOf("ARCHIVE","project"))).toRequest(1)`
  даёт method `config/set` и params
  `{"tagsExcludeFromInheritance":["ARCHIVE","project"]}`; пустой список → `[]`.
- AC-2: `ConfigSetParams(listOf("bad:tag"))` бросает IllegalArgumentException;
  пустой список валиден.
- AC-3: клиент отправляет config/set идемпотентно (retry допустим);
  Fake/Noop/Instrumented компилируются и ведут себя как прочие методы.
- AC-4: `:core:emacs:test` и `:app:testDebugUnitTest` зелёные.

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: STATE.md, BACKLOG.md, этот файл (статус/история/круги+модель).
- Коммит `feat(emacs): config/set wire-метод для org-tags-exclude-from-inheritance (S-054, T-298)`.
- M-задача: независимое ревью R-REVIEW-IND до закрытия M73 (организует primary).

## Dogfood-чек-лист

Не применимо (wire без UI; деплой — T-301).

## Необходимые тесты

- unit: JsonRpcCodecTest (+2 кейса), EmacsEngineTest (+1), ConfigSetParams
  validation (+2) — в существующих файлах `core/emacs/src/test/...`.

## Риски

- Расхождение имени ключа с мостом → контракт зафиксирован в спеке FR-4
  (`tagsExcludeFromInheritance`), T-299 обязан использовать то же имя.

## Зависимости

- От: T-297 (`OrgTagsExclusion.isValidTag`). На: T-299 (мост), T-300 (проводка).

## Оценка сложности

S/M (≤ полдня, 6 файлов — механическое расширение по паттерну).

## Затронутые файлы

- `core/emacs/src/main/java/com/example/andromacs/core/emacs/EmacsProtocol.kt`
- `core/emacs/src/main/java/com/example/andromacs/core/emacs/EmacsEngine.kt`
- `core/emacs/src/main/java/com/example/andromacs/core/emacs/EmacsEngineClient.kt`
- `core/emacs/src/main/java/com/example/andromacs/core/emacs/FakeEmacsEngine.kt`
- `core/emacs/src/main/java/com/example/andromacs/core/emacs/NoopEmacsEngine.kt`
- `app/src/main/java/com/example/andromacs/core/emacs/InstrumentedEmacsEngine.kt`
- `core/emacs/src/test/java/com/example/andromacs/core/emacs/JsonRpcCodecTest.kt`
- `core/emacs/src/test/java/com/example/andromacs/core/emacs/EmacsEngineTest.kt`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-04 | Создано (S-054 accepted; исполнитель — deepseek 4.1 flash, selectel) |
| 2026-12-04 | Реализовано (круг 1): `CONFIG_SET`, `ConfigSetParams` (валидация `OrgTagsExclusion.isValidTag`), `EmacsCall.ConfigSet`, `EmacsEngine.configSet` + Client/Fake/Noop/Instrumented; тесты: JsonRpcCodecTest (+2), EmacsEngineTest (+1), EmacsEngineClientTest (+1 идемпотентность/содержимое wire), InstrumentedEmacsEngineTest (расширен). `:core:emacs:test` 154+ тестов зелёный; `:app:testDebugUnitTest` зелёный. |

## Проверки (факт)

- `. scripts/env.sh && ./gradlew :core:emacs:test` — BUILD SUCCESSFUL (1 круг
  упал на JUnit-signature из-за тестового хелпера `assertIs` возвращающего
  значение — исправлено до коммита; см. ниже «самопроверка»).
- `. scripts/env.sh && ./gradlew :app:testDebugUnitTest` — BUILD SUCCESSFUL.
- Круги: 1 (дефект тестовой обвязки, не контракта); deepseek 4.1 flash (selectel).

## Самопроверка по AC (R-REVIEW)

- AC-1: `JsonRpcCodecTest.config set params use the wire key and allow an empty list` — method `config/set`, params `{"tagsExcludeFromInheritance":["ARCHIVE","project"]}`, пустой → `[]`.
- AC-2: `JsonRpcCodecTest.config set params reject an invalid tag` — `ConfigSetParams(listOf("bad:tag"))` → `IllegalArgumentException`; пустой список валиден.
- AC-3: `EmacsEngineClientTest.config set is sent idempotently and decodes ack` — CRASHED → retry (2 отправки), обе с `config/set` и тем же массивом; `EmacsEngineTest.fake runs config set successfully`; Noop покрыт `noop is unavailable and fails every method` (добавлен вызов); Instrumented — `every method logs its wire name and delegates results` (+ `CONFIG_SET` в списке методов).
- AC-4: `:core:emacs:test` и `:app:testDebugUnitTest` — BUILD SUCCESSFUL.

Отклонений от контракта нет; все 8 файлов из «Затронутые файлы» изменены
ровно по назначению (плюс `InstrumentedEmacsEngineTest.kt` — тестовое
покрытие изменения, разрешено разделом «Необходимые тесты»/R-INSTR).
