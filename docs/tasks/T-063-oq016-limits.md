# T-063: OQ-016 — таймаут agenda, лимит ответа, `truncated`

> ред. 2026-12-09: настройка выключения Emacs убрана (ADR-0024, P-008).
> Упоминания ключей `emacs_engine_*`, ADR-0005 и «включите движок» ниже —
> исторические: то, что было сделано тогда (убрано в P-008).


- **ID:** T-063
- **Статус:** `done`
- **Milestone:** M11
- **Связь со спецификацией:** S-011 (FR-3, NFR, OQ-016)

## Контекст

OQ-016: таймаут `agenda/build` был 1 s (T-048: «локальный IPC быстрее»), а
ответ с тысячами entries превышает лимит NDJSON-сообщения 64 KiB
(`PayloadGuard`/`JsonRpcCodec`), то есть такой ответ клиент отверг бы как
parse error. Нужно было решение до реализации Фазы 1.

## Описание работы

- **Таймаут:** 1 s → **3 s**, параметризован (`EmacsClientConfig.agendaTimeout`,
  `EmacsAgendaSource.DEFAULT_TIMEOUT`). Нативный fallback сохранён (ADR-0005).
  Причина: холодный движок грузит org (~0.2 s) и разбирает зеркало.
- **Лимит ответа:** два уровня —
  1) `andromacs-bridge-entry-limit` = 2000 entries (страховка от раздувания
     памяти);
  2) байтовый бюджет `andromacs-bridge-max-response-bytes` = 60000: перед
     ответом результат сериализуется и урезается до бюджета, флаг `truncated`.
  Так ответ всегда < 64 KiB и не превращается в parse error.
- **Клиент:** аддитивное поле `truncated` в `AgendaBuildResult`/
  `OutlineQueryResult` (протокол v1 не меняется: старые пиры поле не шлют,
  кодек по умолчанию `false`); `AgendaLoadResult.truncated` →
  `AgendaUiState.truncated` → строка «Движок вернул только первые записи».
- Отдельных codec-изменений не потребовалось (unknown fields игнорируются).

## Acceptance criteria

- AC-1: дефолтный таймаут 3 s и он параметризован — ✅ (тест
  `agenda timeout defaults to three seconds`).
- AC-2: ответ ≤ 60 000 байт, при усечении `truncated=true` — ✅ (self-test,
  проверки 16–18).
- AC-3: клиент декодирует `truncated` и по умолчанию `false` — ✅ (тест кодека).
- AC-4: UI показывает пометку об усечении — ✅ (`agenda-source-truncated`).

## Необходимые тесты

- `:core:emacs` — `EmacsAgendaTest` (+3).
- `:app` — `AgendaViewModelTest` (truncated → state).
- self-test — байтовый бюджет и entry-limit.

## Риски

- При очень длинных заголовках усечение съедает больше entries — приемлемо:
  ответ остаётся валидным, а пользователь видит пометку.
- 3 s — эвристика; при росте корпуса（>100 файлов）нужна пагинация (M12).

## Зависимости

- От: T-062. На: T-066 (использует тот же подход к `truncated`).

## Затронутые файлы

- `app/src/main/assets/emacs/andromacs-bridge.el`
- `core/emacs/.../EmacsProtocol.kt`, `EmacsResultCodec.kt`, `EmacsAgenda.kt`,
  `EmacsEngineFactory.kt`
- `app/.../feature/agenda/{AgendaViewModel,AgendaScreen}.kt`,
  `res/values/strings.xml`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано; OQ-016 закрыт (3 s + byte budget + truncated) |
