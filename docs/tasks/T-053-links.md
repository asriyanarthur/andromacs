# T-053: Org-ссылки и переходы (M9)

- **ID:** T-053
- **Статус:** done (парсер/резолвер проверены JVM; Compose/SAF не проверялись — нет SDK)
- **Milestone:** M9
- **Связь со спецификацией:** S-009

## Контекст

M9 (S-009): разбор `[[target][description]]` и переходы по ссылкам. Сеть и внешние
intent'ы запрещены (ADR-0010); движок не требуется (ADR-0005).

## Слой и API

- **Парсер** `:core:parser/OrgLinkParser.parse(text): List<OrgLink>`:
  - `OrgLink(raw, scheme, target, description, start, end)`, позиции — смещения в
    переданном тексте; `displayText = description ?: target`;
  - `[[target]]`, `[[target][description]]`, `][` — разделитель, описание может
    содержать пробелы/Unicode;
  - схема определяется `^[A-Za-z][A-Za-z0-9+.-]*:` и приводится к нижнему регистру;
    без схемы — `scheme = null`;
  - пустой target, незакрытый `[[` и вложенные/лишние скобки игнорируются как текст;
    парсинг продолжается после отвергнутого кандидата;
  - экранирование `\[` не поддерживается (v1).
- **Резолвер** `:core:io/link/LinkResolver.resolve(link, currentFilePath)` →
  `ResolvedLink`:
  - `File(path, line?, heading?)`, `Internal(heading)`, `External(url)`,
    `UnsupportedId(id)`, `Invalid(reason)`;
  - `file:` относительный путь считается от каталога текущего файла; `.`/`..`
    нормализуются, **пока не выходят из корня зеркала**; абсолютные пути, `~`,
    `\`, NUL и выход за корень → `UNSAFE_PATH` (ADR-0006);
  - `::NN` — Org нумерует строки с 1, приложение использует 0-based → `NN-1`;
  - `::*Heading` возвращается как `heading` (v1: целевой файл открывается сверху,
    поиск заголовка в другом файле отложен);
  - `[[file::42]]` — текущий файл, строка 42;
  - `id:` — `UnsupportedId` (OQ-015);
  - внешние схемы (`http(s):`, `mailto:`, прочие) — `External`, никогда не открываются;
  - некорректный search (`::0`, `::abc`, `::*`) → `MALFORMED_SEARCH`.
- `:core:io` получил внутреннюю зависимость `:core:parser` (модель ссылки); цикла нет.

## UI

- Outline: ссылки в **заголовках** рендерятся `AnnotatedString`/`LinkAnnotation.Clickable`
  (подчёркнуты, цвет primary); тело файлов outline не показывает.
- `OutlineViewModel.resolveLink(link)` + `headlineLine(title)` (точное совпадение, затем
  case-insensitive).
- Клик:
  - `file:` другой файл → `MainActivity` открывает его (и `::NN`, если задан); отсутствующий
    файл показывает существующий экран ошибки outline («нет в зеркале»);
  - `file:`/internal в текущем файле → прокрутка к найденному заголовку;
  - `external` → диалог с пояснением «сеть не используется» и кнопкой «Копировать»
    (Clipboard, без intent/браузера);
  - `id:`/invalid/не найдено → диалог с объяснением; без падений.
- Compose **не компилировался и не проверялся** (нет SDK); instrumented-тест диалога
  добавлен заготовкой.

## Тесты

- `OrgLinkParserTest` — **10** (JVM): без описания, описание/Unicode, несколько ссылок
  и позиции, lowercase схемы, internal/bare, `::line`/`::*heading` остаются в target,
  malformed/пустой target, вложенные скобки, продолжение после отказа, пустое описание.
- `LinkResolverTest` — **11** (JVM): относительные пути/подкаталоги/`./`, `..` внутри
  зеркала, корень, `::NN → 0-based`, `::*Heading`, malformed search, `file::42`,
  traversal/absolute/`~`/`\`/выход за корень, internal, external (`https`/`mailto`/
  `elisp`), `id:`.
- `:core:parser:test` — **167** (было 157; +10), `:core:io:test` — **218** (было 207; +11).
- `:app`: `OutlineViewModelTest` +3 (резолв file/internal/external) и instrumented
  `OutlineScreenTest` +1 (диалог внешней ссылки) — **не запускались** (нет SDK).

## Acceptance criteria

- AC-1: file-ссылки ведут к нужному файлу/строке; internal — к заголовку — ✅ JVM-резолв
  + UI-код; `id:` отложен (OQ-015), `::*heading` в другом файле — сверху.
- AC-2: внешние ссылки не открываются и не создают сетевых вызовов — ✅ `External` +
  диалог/копирование только; intent/браузер не используются.
- AC-3: битые/неизвестные ссылки — объяснение без падения — ✅ `Invalid`/
  `UnsupportedId`/«не найдено» → диалог.
- AC-4: JVM-тесты парсера/резолвера — ✅ 21; UI не проверен без SDK.

## Definition of done

- S-009/docs/08/docs/10/STATE/BACKLOG/CHANGELOG/OPEN-QUESTIONS обновлены.
- `./scripts/check.sh` ✅ (Android SKIP); дерево чистое.

## Риски

- Compose/SAF/устройство не проверялись.
- Ссылки отображаются только в заголовках; тело файла outline не рендерит (редактор —
  обычный текст).
- `id:`-резолв и поиск `::*Heading` в другом файле отложены (OQ-015).
- Вложенные/экранированные скобки не поддерживаются; ссылка внутри src-блока в
  заголовке не отличается от обычной.
- Пути с `%20`/URL-кодированием не декодируются; учитывается только `/`-разделитель.
- Переход по file-ссылке в тот же файл без заголовка/строки не скроллит (нет цели).

## Зависимости

От: T-052. На: T-054, T-056.

## Оценка сложности

M

## Затронутые файлы

- `core/parser/.../OrgLink.kt` (+тест)
- `core/io/.../link/LinkResolver.kt` (+тест), `core/io/build.gradle.kts`
- `app/.../feature/outline/{OutlineViewModel,OutlineScreen}.kt`
- `app/.../MainActivity.kt`, strings
- docs/tasks/T-053, S-009, docs/08, docs/10, STATE, BACKLOG, CHANGELOG, OPEN-QUESTIONS

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M9 по S-009) |
| 2026-10-29 | Реализовано: парсер ссылок, резолвер с безопасными путями, кликабельные заголовки/переходы/диалог внешних ссылок; +21 JVM-тест (parser 167, io 218). UI не проверен. |
