# T-173: Agenda UI — Emacs-раскладка (дневные заголовки, формат строки, лица)

- **ID:** T-173
- **Статус:** `done` (2026-11-15 — `AgendaRowText.kt` (чистые построители по
  образцу OutlineFaceText, guarded-сканер): строка `category: KEYWORD title
  Sched. Nx: <…>` + теги-хвост; AgendaScreen: дневные заголовки
  `AgendaDayHeader` (AgendaDays.header, AGENDA_STRUCTURE, testTag
  agenda-day-<date>, скрыты при свёртке), однострочная monospace-строка
  (weight/ellipsis + теги отдельным Text), «дата · путь» удалена; VM:
  today/todoKeywords в AgendaUiState (today — из todayProvider, без wall-clock
  в UI); AppRoot-проброс todoKeywords (попал в коммит 0c4cc25 из-за гонки
  add); жесты/меню/agenda-row-* не тронуты; `:app:testDebugUnitTest` 426/0
  (+14), lint 0, androidTest компилируется; ОТКЛОНЕНИЕ: сегмент `[#A]`
  пропущен — executor ошибся, priority НЕТ только в AgendaEntry
  (HeadlineIndexRow.priority и Headline.priority существуют) — закрытие
  задачей T-177)
- **Milestone:** M39
- **Связь со спецификацией:** [S-031](../specs/S-031-emacs-like-agenda.md) FR-C, FR-D; [S-030](../specs/S-030-org-faces-and-highlighting.md) (палитра)

## Контекст

`AgendaScreen.kt` (~648 строк после T-165): `AgendaSectionHeader` (свёртка
S-023 — сохраняется), `AgendaRow` (Row: keyword-колонка 64dp + Column(title
maxLines=2 + «дата · путь»)) + DropdownMenu (жесты — S-032, не трогать).
Данные: `AgendaEntry` (+`dateKind` после T-171/T-172), `AgendaView.sections`.
Инструменты: `AgendaDays` (T-171), `LocalOrgFaces`/`spanStyle` (T-168),
`OrgFaceScanner.scanInline` (T-167), `TodoKeywordSet` — пробросить из
`AppRoot` (как в `OutlineRoute`).

## Описание работы

1. `AgendaViewModel`/state: проброс `today: LocalDate` (уже есть для load —
   отдать в UI-state) и `todoKeywords` (параметр `AgendaRoute` из AppRoot,
   дефолт `TodoKeywordSet.DEFAULT`).
2. Секции: внутри каждой — `AgendaDays.group(entries)`; перед группой с
   `date != null` — дневной заголовок `Text(AgendaDays.header(date,
   Locale.getDefault()))`, лицо `AGENDA_STRUCTURE` (жирный, onSurface,
   titleSmall), testTag `agenda-day-<yyyy-MM-dd>`; NO_DATE — без заголовков.
   Свёртка секций (S-023) скрывает и дневные заголовки.
3. `AgendaRow` — новая раскладка (S-031 FR-C2/C3): один `Row`:
   - сегмент 1 (weight=1f, maxLines=1, ellipsis) — единый `AnnotatedString`:
     `"$category: "` (имя файла без `.org`, `AGENDA_STRUCTURE` + 60% alpha) →
     keyword+пробел (`TODO_KEYWORD`/`DONE_KEYWORD`; отсутствует — пропустить) →
     `"[#$priority] "` (если есть; `PRIORITY`) → title c inline-лицами
     (`scanInline`; done-задачи — базовый цвет `HEADLINE_DONE`) → суффикс
     (`"  " + AgendaDays.overdueSuffix(entry, today)` — только OVERDUE;
     лицо из suffix) ;
   - сегмент 2 — `Text(":tag1:tag2:")` (`TAGS`, жирный, maxLines=1), если теги
     есть; вторая строка «дата · путь» удалена;
   - шрифт строки — `FontFamily.Monospace`, размер bodySmall;
   - `remember(entry, today, todoKeywords)` для AnnotatedString;
   - жесты/testTag/DropdownMenu — БЕЗ изменений (T-165).
   - Категория = `filePath.substringAfterLast('/').removeSuffix(".org")`.
4. Исключение сканера → plain-строка + `AppLog.event("ui.faces.scanner_error")`.
5. `strings.xml`: новые строки не нужны, кроме суффиксов, если формат решено
   держать в ресурсах (предпочтительно: формат в `AgendaDays` — уже там;
   в UI только отображение). Комментарии экрана обновить (S-031).
6. Unit-тесты `:app`: хелпер строки (чистая функция `agendaRowText(entry,
   today, keywords)` → сегменты/спаны) — keyword-лица, суффикс OVERDUE
   (scheduled/deadline/null-kind), category, теги; дневные группы в state
   (если группировка в VM — тест VM).

## Acceptance criteria

- AC-1 (S-031 AC-3/AC-4): скриншоты (tester, T-175) — дневные заголовки,
  monospace-строка, лица, суффиксы; визуально соответствует §5.3/§5.4.
- AC-2: `:app:testDebugUnitTest` 0 failures; lint 0 errors.
- AC-3: режимы-чипы (S-024 FR-B), сворачивание секций (S-023), org-запрос,
  «?», empty/loading/error, баннер indexStale — без изменений (регресс
  флоу 70/75 — tester).
- AC-4: жесты строк (S-032) не изменены; `agenda-row-*` testTag сохранён.

## Definition of done

- AC-1…AC-4; статус `done`; коммит — primary.

## Риски

- Однострочность + длинный title: теги могут не помещаться — допустимо
  (ellipsis; S-031 §8). Не возвращать двухстрочность без решения primary.
- `AgendaScreen` также правили T-165 (жесты) — базой является состояние после
  T-165/T-166; конфликты решает primary при ревью.

## Зависимости

- От: T-165, T-167, T-168, T-171, T-172; на: T-174, T-175.

## Оценка сложности

L

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaScreen.kt`
- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaViewModel.kt`
- `app/src/main/java/com/example/andromacs/ui/AppRoot.kt` (проброс todoKeywords — точечно)
- `app/src/test/java/...` (новые тесты)

## Проверка

```bash
cd /Users/asriyanarthur/andromacs
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest :app:compileDebugKotlin :app:lintDebug
```

## Запреты

- Не коммитить. Не трогать жесты/меню строк (T-165), `:core:parser`,
  database, `.maestro/` (T-174). Не запускать эмулятор.
