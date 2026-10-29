# T-054: Шаблоны capture (M9)

- **ID:** T-054
- **Статус:** done (модель/рендеринг/кодек проверены JVM; Compose/SAF не проверялись — нет SDK)
- **Milestone:** M9
- **Связь со спецификацией:** S-009

## Контекст

M9 (S-009): настраиваемые быстрые заметки. До этого capture-lite всегда добавлял запись в
`inbox.org` с timestamp-заголовком. T-054 добавляет шаблоны: имя, файл назначения,
заголовок/TODO/теги/тело с плейсхолдерами.

## Модель и рендеринг (`:core:editor`)

- `CaptureTemplate(id, name, targetFile, headline, todoKeyword?, tags, body)`.
- `CaptureTemplates.default()` — встроенный `inbox`: `inbox.org`, заголовок `%t`.
- Плейсхолдеры: `%t` — `2026-10-29T14:05:33` (ISO local), `%T` — `2026-10-29`,
  `%U` — `14:05`, `%?` — маркер курсора (удаляется при нативном рендере),
  `%%` — литерал `%`. Неизвестные `%x` и `%(...)` **не вычисляются** и остаются
  текстом (v1).
- `render(template, timestamp, note)` → `RenderedCapture(headline, body)`:
  `TODO + заголовок + :tags:`; тело шаблона и заметка пользователя соединяются пустой
  строкой. Если заголовок после подстановки пуст — fallback на ISO timestamp, чтобы
  запись не осталась без заголовка.
- Валидация: непустые id/name/headline; `targetFile` — безопасный относительный путь
  (без `/`-в-начале, `~`, `\`, NUL, `.`/`..`-сегментов); теги без пробелов/двоеточий.
- `CaptureFormat.appendEntry(existing, heading, body)` — вставка записи с явным
  заголовком; `append` (capture-lite) теперь делегирует в него, поведение сохранено.
- `CaptureTemplateCodec` — ручной JSON (без новых зависимостей): детерминированное
  кодирование с экранированием (кавычки, `\`, `\n`, `\t`, control, Unicode),
  толерантное декодирование (битое значение → пустой список).

## Хранение (`:app`)

- `CaptureTemplateRepository` + `DataStoreCaptureTemplateRepository`: JSON-строка
  `capture_templates` в том же DataStore; встроенный inbox всегда первый и не
  редактируется/не удаляется; custom — upsert по id.
- Движковый `capture/run` **не используется**: сайдкар не реализован, а движок пишет
  файлы напрямую вне save-pipeline (mirror/SAF/ревизии). Нативный путь — единственный;
  fallback-механика не нужна (AC-3).

## Запись (`SafSavePipeline.captureTemplate`)

- `CaptureTemplateWriter` реализуется `SafSavePipeline`: рендер → `CapturePipeline` с
  `appendEntry`, один файл через `SavePipeline` (ревизии/конфликты как в M4), под общим
  mirror-mutex; после успеха — index invalidation + уведомление движка.
- **Политика отсутствующего файла**: custom-шаблоны требуют существующий файл
  (`createIfMissing = false`, `CapturePipeline` → `FILE_MISSING`, AC-2); встроенный
  inbox может создаваться, как capture-lite (иначе первый capture в пустой папке сломался
  бы).

## UI

- `CaptureScreen`: чипы шаблонов (`capture-template-<id>`), выбранный файл
  (`capture-target`), заметка; «Сохранить» активна и при пустой заметке, если выбран
  шаблон (тело задаёт шаблон).
- Менеджер шаблонов: `CaptureTemplatesRoute`/`Screen`/`ViewModel` — список (встроенный
  read-only), добавление/редактирование/удаление, поля имя/файл/заголовок/TODO/теги/тело,
  live-ошибки валидации; вход из «Настройки» → «Шаблоны capture…».
- Compose **не компилировался и не проверялся** (нет SDK); instrumented-заготовки
  добавлены.

## Тесты

- `CaptureTemplateTest` — **11** (JVM): default, плейсхолдеры/время, TODO+теги,
  `%%`/неизвестные, `%?`/fallback, валидация (все причины), безопасные пути, кодек
  roundtrip (Unicode/кавычки/переносы), битый JSON, `appendEntry` (heading/body/CRLF/BOM).
- `CapturePipelineTest` +1 (createIfMissing=false → FILE_MISSING без записи).
- `:core:editor:test` — **92** (было 81; +11), `:core:io:test` — **219** (было 218; +1).
- `:app`: `CaptureViewModelTest` +3, `CaptureTemplatesViewModelTest` 5,
  `DataStoreCaptureTemplateRepositoryTest` 3, instrumented `CaptureScreenTest` +1 и
  `CaptureTemplatesScreenTest` 3 — **не запускались** (нет SDK).

## Acceptance criteria

- AC-1: capture по шаблону создаёт ожидаемый фрагмент, остальной файл не меняется — ✅
  JVM (`appendEntry` + golden-стиль тесты); device не проверен.
- AC-2: отсутствующий файл назначения — ошибка без «висячих» файлов — ✅
  `createIfMissing=false` + тест; встроенный inbox — исключение (создаётся).
- AC-3: движок недоступен → нативный capture — ✅ движковый путь не используется;
  нативный всегда доступен.
- AC-4: JVM-тесты рендеринга — ✅ 12 новых; UI не проверен без SDK.

## Definition of done

- S-009/docs/06/docs/10/docs/09/STATE/BACKLOG/CHANGELOG обновлены.
- `./scripts/check.sh` ✅ (Android SKIP); дерево чистое.

## Риски

- Compose/SAF/устройство не проверялись.
- `%(...)`/произвольные sexp-выражения не вычисляются; неизвестные `%x` остаются текстом.
- Custom-шаблон не создаёт новый файл: пользователь должен сначала выбрать существующий
  (встроенный inbox — исключение).
- Теги/значения из UI нормализуются (trim, запятые как разделитель); дубликаты тегов
  не схлопываются (рендер сохраняет порядок).
- Шаблоны живут в DataStore: смена папки их не сбрасывает, но target-файл может
  отсутствовать в новой папке → `FILE_MISSING`.
- Движковый capture не реализован (осознанно), поэтому `captureRun` остаётся без UI.

## Зависимости

От: T-053. На: T-055, T-056.

## Оценка сложности

M

## Затронутые файлы

- `core/editor/.../{CaptureTemplate,CaptureTemplateCodec,CaptureFormat}.kt` (+тест),
  `core/io/.../CapturePipeline.kt` (+тест)
- `app/.../feature/capture/*` (репозиторий, DataStore, VM, экраны), `feature/settings`,
  `MainActivity`, `AppContainer`, strings
- docs/tasks/T-054, S-009, docs/06, docs/09, docs/10, STATE, BACKLOG, CHANGELOG

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M9 по S-009) |
| 2026-10-29 | Реализовано: модель/рендеринг/валидация/кодек шаблонов, DataStore CRUD, UI выбора и менеджер, запись через save-pipeline; +12 JVM-тестов (editor 92, io 219). UI не проверен. |
