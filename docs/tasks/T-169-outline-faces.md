# T-169: Outline — Emacs-лица вместо чипов (заголовки/теги/body/planning)

- **ID:** T-169
- **Статус:** `done` (2026-11-15 — чипы удалены (TodoBadgeChip/TagChip/
  linkedTitle): ключевик — Text лицом TODO/DONE_KEYWORD, done-заголовок —
  HEADLINE_DONE, теги — один Text `:a:b:` (TAGS) в конце строки заголовка,
  title — HEADING(min(level,8)) + inline-спаны, ссылки кликабельны
  (LinkAnnotation.Clickable + rememberUpdatedState, targets из OrgLinkParser —
  регресс S-018 закрыт тестом), body/planning/properties — лица
  (SPECIAL_KEYWORD/TIMESTAMP/WARNING/DRAWER, today-параметр); новый чистый
  `OutlineFaceText.kt` (единственная точка вызова сканера, guarded → plain +
  ui.faces.scanner_error); мемоизация remember(контент, faces);
  `:app:testDebugUnitTest` 402/0 (+18), lint 0 errors; жесты/testTag'и не
  тронуты; отклонения: ключевик titleMedium вместо labelSmall — как Emacs-текст)
- **Milestone:** M38
- **Связь со спецификацией:** [S-030](../specs/S-030-org-faces-and-highlighting.md) FR-D (§5.4)

## Контекст

`OutlineScreen.kt` (~1543 строк): `TodoBadgeChip` (Surface-чип, ~1034),
`TagChip`+`FlowRow` (~861–868, ~1067), title — `AnnotatedString`/`linkedTitle`
(кликaбельные ссылки, ~836–849, ~993), `BodySection` — plain Text (~1113),
`PlanningSummary` — одноцветный (~1082), `PropertiesSection` (~1148). Строка
уже получает `todoKeywords: TodoKeywordSet`. Жесты — после T-165 (короткий
тап = меню): **не трогать `combinedClickable`**.

Инструменты: `OrgFaceScanner.scanInline`/`links` (T-167, `:core:parser`),
`LocalOrgFaces`/`spanStyle` (T-168, `:app/ui/theme`).

## Описание работы

1. Ключевик: `TodoBadgeChip` → `Text(keyword)` со стилем
   `spanStyle(if (todoKeywords.isDone(keyword)) DONE_KEYWORD else TODO_KEYWORD)`
   (жирный цветной текст, без Surface). Для done-задач текст заголовка —
   лицом `HEADLINE_DONE`.
2. Теги: `FlowRow { TagChip… }` → один `Text(":tag1:tag2:")` лицом `TAGS`
   (жирный) **в конце строки заголовка** (в том же `Row`, после title, как в
   Emacs); оба чип-компазибла удалить.
3. Title: цвет уровня `HEADING(level=min(headline.level,8))` (жирный) как
   базовый стиль + inline-спаны `scanInline(title)` (emphasis) поверх;
   кликабельные ссылки сохранить существующим механизмом (`linkedTitle` —
   расширить: спаны сканера + link-аннотации; targets — из
   `OrgFaceScanner.links` или прежнего `OrgLinkParser`, поведение клика и
   `onLinkClick`/диалог — без изменений). Мемоизация:
   `remember(headline.title, …)`.
4. `BodySection`: `Text(buildAnnotatedString { … scanInline(body) … })` —
   лица BOLD/ITALIC/UNDERLINE/STRIKE/CODE/VERBATIM/LINK (без клика)/TIMESTAMP;
   базовый цвет — нынешний `onSurfaceVariant`; preview-логика (maxLines/
   «Показать всё») не меняется.
5. `PlanningSummary`: «SCHEDULED:»/«DEADLINE:»/«CLOSED:» — `SPECIAL_KEYWORD`;
   даты — `TIMESTAMP`; просрочка (дата < сегодня; `today: LocalDate` — параметр
   с дефолтом `LocalDate.now()`, для тестов) — `WARNING`.
6. `PropertiesSection` (раскрытые пары): ключ `:KEY:` — `DRAWER`.
7. Исключение сканера в любом месте → plain-текст +
   `AppLog.event("ui.faces.scanner_error")` (S-030 NFR-3), без падения экрана.
8. Unit-тесты (`:app`): хелпер построения AnnotatedString для title/body —
   спаны/цвета на фикстурах (если логика вынесена в чистую функцию —
   рекомендуется: `OutlineFaceText.kt` в feature/outline).

## Acceptance criteria

- AC-1 (S-030 AC-3/AC-4): чипов нет; ключевик/теги/уровни/emphasis/planning —
  лица из палитры; ссылки кликабельны (регресс S-018).
- AC-2: `:app:testDebugUnitTest` 0 failures; `:app:lintDebug` 0 errors.
- AC-3: testTag'и строк/fold/clock сохранены; жесты (T-165) не изменены.
- AC-4: производительность: спаны мемоизированы (remember по контенту),
  лишних проходов по документу нет (NFR-4).

## Definition of done

- AC-1…AC-4; статус `done`; коммит — primary. Визуальная проверка — tester
  (T-175, скриншоты light/dark).

## Риски

- `OutlineScreen` — god-composable (1543 строк): править точечно, без
  рефакторинга раскладки (декомпозиция — отдельный контур BACKLOG).
- AnnotatedString + maxLines=2: спаны не должны ломать ellipsis.

## Зависимости

- От: T-165 (жесты в том же файле), T-167 (сканер), T-168 (палитра);
  на: T-175.

## Оценка сложности

M

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/outline/OutlineScreen.kt`
- `app/src/main/java/com/example/andromacs/feature/outline/OutlineFaceText.kt` (новый, опц.)
- `app/src/test/java/...` (новые тесты)

## Проверка

```bash
cd /Users/asriyanarthur/andromacs
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest :app:compileDebugKotlin :app:lintDebug
```

## Запреты

- Не коммитить. Не трогать жесты/меню/шевроны (T-165), EditorScreen (T-170),
  AgendaScreen (T-173), `.maestro/`. Не запускать эмулятор.
