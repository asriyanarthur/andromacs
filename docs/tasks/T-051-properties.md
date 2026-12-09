# T-051: Редактор свойств (PROPERTIES) (M9)

> ред. 2026-12-09: настройка выключения Emacs убрана (ADR-0024, P-008).
> Упоминания ключей `emacs_engine_*`, ADR-0005 и «включите движок» ниже —
> исторические: то, что было сделано тогда (убрано в P-008).


- **ID:** T-051
- **Статус:** done (чистая логика проверена JVM; Compose/SAF не проверялись — нет SDK)
- **Milestone:** M9
- **Связь со спецификацией:** S-009

## Контекст

M9 (S-009): редактирование drawer'а `:PROPERTIES:` заголовка. Движок не требуется
(ADR-0005), сохранение — существующий mirror→SAF pipeline (ревизии/конфликты).

## Решение по слоям

- **Чистая логика** — `:core:editor/PropertiesEditor` над `EditorBuffer` (строки,
  CRLF/BOM/final-newline сохраняются). `:core:editor` в main не зависит от
  `:core:parser`; тесты используют настоящий парсер для поиска диапазонов.
- **Android** — `feature.properties.MirrorPropertiesRepository` (чтение зеркала,
  применение диффа, один `SafSavePipeline.save`), `PropertiesViewModel`,
  `PropertiesScreen`/`PropertiesRoute`.
- **UI-вход** — долгий тап в outline → «Свойства…» (рядом с «Перенести…»).

## Правила (зафиксированы)

- **Порядок**: заголовок → planning-строка (`SCHEDULED:/DEADLINE:/CLOSED:`) →
  `:PROPERTIES:` → остальное. Это порядок Org (planning сразу под заголовком, drawer —
  первым drawer'ом после него); наш парсер тоже ожидает planning рядом с заголовком.
  Примечание к задаче: вариант «PROPERTIES перед planning» отклонён, чтобы не ломать
  планирование.
- Отсутствующий drawer создаётся как `:PROPERTIES:` / `:KEY: value` / `:END:` без
  отступа (новые строки в существующем drawer'е наследуют его отступ).
- Ключ: непустой, без пробелов/табов/двоеточий/NUL, не `END` (case-insensitive).
  Поиск ключа регистронезависимый; существующая строка заменяется канонично
  `:KEY: value`, неизменённые строки остаются байт-в-байт.
- Значения сохраняются как есть; пустое → `:KEY:` (без хвостового пробела).
  Multiline-значения в v1 отклоняются (`InvalidValue`).
- Idempotent set (то же значение) возвращает тот же буфер.
- Удаление последнего свойства удаляет весь drawer; `clear` удаляет drawer.
- Невалидный/незакрытый drawer (`:PROPERTIES:` без `:END:`) → `MalformedBlock`
  (запись не выполняется).
- Позиции ниже drawer'а не пересчитываются в модели; после сохранения UI перечитывает
  файл (в `MainActivity` — `outlineRefresh`), это проще и надёжнее ручного сдвига.

## Сохранение

- `MirrorPropertiesRepository.save` берёт **исходный снапшот** (`raw`), применяет
  удаления отсутствующих ключей и `setProperty` для каждой строки, затем один
  `SafSavePipeline.save`. Перед записью проверяется manifest fingerprint против
  зеркала (`MIRROR_STALE`), конфликт SAF → `PropertiesFailure.CONFLICT` (как в M4).
- Между операциями диапазон заголовка пересчитывается по текущему тексту — удаление
  строк сдвигает `endLine` (важно для заголовка в конце файла).
- Ошибки маппятся в `PropertiesFailure` для UI; ничего не пишется при невалидном ключе
  или malformed drawer.

## UI

- `feature.properties`: список строк ключ/значение, «+», удаление, live-валидация
  (невалидные/дублирующиеся строки подсвечены, «Сохранить» выключено), ошибки
  загрузки/конфликта/stale, «Назад».
- После успешного сохранения — назад в outline с `refreshKey` (файл перечитывается).
- Compose **не компилировался и не проверялся** (нет SDK); instrumented-заготовка
  `PropertiesScreenTest` (4 теста).

## Тесты

- `PropertiesEditorTest` — **16** (JVM, выполнены): чтение фикстуры, замена только
  одной строки, idempotent set, регистронезависимый ключ/порядок, вставка перед `:END:`,
  создание drawer'а, порядок с planning, удаление до последнего, no-op, `clear`,
  валидация ключей/значений, пустое значение, CRLF/BOM/final-newline, malformed,
  invalid target, golden round-trip `properties.org`.
- `:core:editor:test` — **67** (было 51; +16).
- `:app`: `PropertiesViewModelTest` (8) и instrumented `PropertiesScreenTest` (4) —
  **не запускались** (нет SDK).

## Acceptance criteria

- AC-1: round-trip не меняет остальной файл — ✅ JVM (golden, меняется ровно одна строка).
- AC-2: невалидный ключ/дубликат блокирует запись — ✅ JVM (editor) + VM-логика
  (не запускалась).
- AC-3: сохранение через существующий pipeline (ревизии/конфликты) — ✅ код/`SaveOutcome`
  mapping; device не проверен.
- AC-4: JVM-тесты — ✅ 16; UI не проверен без SDK.

## Definition of done

- S-009/docs/10/STATE/BACKLOG/CHANGELOG обновлены.
- `./scripts/check.sh` ✅ (Android SKIP); дерево чистое.

## Риски

- Compose/SAF/устройство не проверялись (нет SDK).
- Сканирование drawer'а эвристическое (первый `:PROPERTIES:` в поддереве); вложенный
  `:PROPERTIES:` внутри src-блока теоретически может быть принят за drawer.
- Значения с ведущими/хвостовыми пробелами нормализуются (trim при чтении/записи);
  многострочные значения не поддерживаются в v1.
- Дубликаты ключей читаются «last wins» (как парсер), отображение схлопывает их;
  при сохранении дубликаты запрещены.
- Изменение drawer'а сдвигает строки ниже в файле — UI перечитывает документ, но
  открытый редактор того же файла (если он был) может содержать старый буфер
  (сохранение покажет конфликт через ревизии).

## Зависимости

От: T-050. На: T-052, T-056.

## Оценка сложности

M

## Затронутые файлы

- `core/editor/.../PropertiesEditor.kt` (+тест)
- `app/.../feature/properties/*`
- `app/.../feature/outline/OutlineScreen.kt`, `MainActivity.kt`, `AppContainer.kt`, strings
- docs/tasks/T-051, S-009, docs/10, STATE, BACKLOG, CHANGELOG

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M9 по S-009) |
| 2026-10-29 | Реализовано: `PropertiesEditor` (get/set/remove/clear, валидация, CRLF/BOM), репозиторий/VM/экран, вход из outline; +16 JVM-тестов (editor 67). Compose/SAF не проверены. |
