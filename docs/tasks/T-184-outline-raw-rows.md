# T-184: Outline — строка задачи сырым org-текстом, как в редакторе

- **ID:** T-184
- **Статус:** `done` (2026-11-15)
- **Milestone:** M40
- **Связь со спецификацией:** [S-033](../specs/S-033-outline-raw-view-and-org-tables.md)
  FR-D1…FR-D6, NFR-1/2, TC-9, TC-11, edge cases 10–12
- **Зависимости:** T-182 (грань TABLE — для красивых таблиц в срезе; если
  T-182 ещё не слит, задача всё равно выполняется — scanBlock без TABLE не
  падает).

## Цель

Строка outline вместо структурированных частей (заголовок titleMedium, чип
приоритета, теги-Text, PlanningSummary, превью тела 3 строки, PropertiesSection)
рисует СЫРЫЕ строки файла `[headline.startLine, ownEnd)` моноширинно, с лицами
`OrgFaceScanner.scanBlock` и кликабельными ссылками — визуально как тот же
текст в редакторе. Интерактив строки (S-032: короткий тап = меню, долгий =
narrowing; шеврон = свёртка) и clock-итог сохраняются.

## Файлы

1. `app/src/main/java/com/example/andromacs/feature/outline/OutlineDocumentRepository.kt`
   — `OutlineLoadResult.Loaded(val document: OrgDocument, val rawText: String)`;
   в `MirrorOutlineDocumentRepository.load` декодировать ТЕ ЖЕ байты:
   `String(bytes, Charsets.UTF_8)` (срезать leading `\uFEFF` BOM, если есть) и
   положить в Loaded.
2. `app/src/main/java/com/example/andromacs/feature/outline/OutlineState.kt`
   — `Loaded(val document: OrgDocument, val rawText: String)`.
3. `app/src/main/java/com/example/andromacs/feature/outline/OutlineViewModel.kt`
   — прокинуть rawText из результата в state (grep `Loaded(` по VM и тестам).
4. `app/src/main/java/com/example/andromacs/feature/outline/OutlineFaceText.kt`
   — новые чистые функции:
   ```kotlin
   /** Срез строки: [startLine, ownEnd), ownEnd = min(firstChild.startLine, endLine). */
   fun rawSlice(rawLines: List<String>, headline: Headline): List<String>

   /** Соединённый "\n" срез + span'ы scanBlock + кликабельные ссылки. */
   fun rawRow(slice: List<String>, todoKeywords: TodoKeywordSet, faces: OrgFaces,
              onLinkClick: (OrgLink) -> Unit): AnnotatedString
   ```
   `rawRow`: text = slice.joinToString("\n"); span'ы — `scanInlineGuarded`-подобный
   guard вокруг `OrgFaceScanner.scanBlock(slice, todoKeywords)` (сбой → пустой
   список + событие SCANNER_ERROR_EVENT); ссылки — `OrgFaceScanner.links(line)`
   по каждой строке со сдвигом `lineStart` (паттерн `scanBlock`: `lineStart +=
   line.length + 1`), каждый диапазон → `LinkAnnotation.Clickable` со стилем
   `LINK` (образец — существующий `title(...)` в этом же файле; OrgLink →
   тот же экземпляр в onLinkClick). Диапазоны клиппить в [0, text.length].
5. `app/src/main/java/com/example/andromacs/feature/outline/OutlineScreen.kt`
   — `HeadlineRow` (строки ~771–1022):
   - пробросить `rawLines: List<String>` (из `OutlineState.Loaded.rawText.lines()`,
     `remember(rawText)` в месте, где state разворачивается — grep
     `OutlineState.Loaded` в файле; HeadlineRow получает список параметром);
   - в Column строки: шеврон/Spacer (строки 844–864) ОСТАВИТЬ; вместо блоков
     `headline.todoKeyword/title/priority/tags` (866–899), `PlanningSummary`
     (902–904), `BodySection` (923–927), `PropertiesSection` (929–931) —
     один `Text`:
     ```kotlin
     val slice = remember(rawLines, headline) { OutlineFaceText.rawSlice(rawLines, headline) }
     val currentOnLinkClick by rememberUpdatedState(onLinkClick) // уже есть
     val rawTextAnnotated = remember(slice, faces, todoKeywords) {
         OutlineFaceText.rawRow(slice, todoKeywords, faces) { currentOnLinkClick(it) }
     }
     Text(
         text = rawTextAnnotated,
         style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
         color = MaterialTheme.colorScheme.onSurfaceVariant,
         modifier = Modifier.testTag("outline-body-${headline.startLine}"),
     )
     ```
     (без maxLines/overflow — текст полный; color — как у редакторского поля
     можно onSurface, выбрать onSurfaceVariant и обосновать в отчёте);
   - clock-итог (909–921) ОСТАВИТЬ как есть (после сырого текста);
   - удалить `titleText`/`tagsText` remember-блоки и вызовы PlanningSummary/
     BodySection/PropertiesSection из строки; сами composables
     `PlanningSummary`, `BodySection`, `PropertiesSection`, `PropertyLine`,
     константу `BODY_PREVIEW_LINES` — удалить, если больше нигде не
     используются (проверить grep'ом по файлу/модулю);
   - DropdownMenu строки (refile/fold/clock/properties-пункты) НЕ трогать:
     пункт «Свойства» (onProperties) остаётся — Properties-ЭКРАН жив.
6. Строки ресурсов: `app/src/main/res/values*/strings.xml` — удалить
   `outline_body_show/hide`, `outline_properties_show/hide`,
   `outline_planning_*` и `outline_priority`, если после правок нигде не
   используются (grep по всему app/src, включая test/androidTest).
7. Тесты:
   - `app/src/test/java/com/example/andromacs/feature/outline/OutlineViewModelTest.kt`
     — фейк-репозиторий возвращает Loaded(document, rawText); state содержит
     rawText;
   - `app/src/test/java/com/example/andromacs/feature/outline/OutlineFaceTextTest.kt`
     — rawSlice: ownEnd = первый ребёнок / endLine / EOF; rawRow: текст =
     срезу, span'ы scanBlock присутствуют (заголовок → HEADING, таблица →
     TABLE если T-182 слит), диапазоны ссылок кликабельны (LinkAnnotation на
     ожидаемых оффсетах), guard: сбой сканера → текст без span'ов + событие;
   - `MirrorOutlineDocumentRepository` — если есть существующий тест репозитория
     (grep в app/src/test), обновить под новую сигнатуру.

## Acceptance criteria

- [x] `./gradlew :app:testDebugUnitTest` зелёный (JAVA_HOME=/opt/homebrew/opt/openjdk@17,
      ANDROID_HOME="$HOME/Library/Android/sdk").
- [x] TC-9 покрыт; срез строки не включает дочерние заголовки.
- [x] В строке нет обрезки тела, нет кнопок «Показать полностью/Скрыть» и
      «Свойства (N)»; testTag `outline-body-<startLine>` сохранён;
      `outline-row-*`, `outline-fold-*`, `outline-clock-*`, меню — без изменений.
- [x] `.maestro/30a_outline_body.yaml` по тексту флоу совместим (тело видно
      целиком); если какой-либо существующий флоу ссылается на удалённые
      элементы (grep `.maestro` на «Показать полностью», «Свойства (», 
      planning-подписи) — обновить флоу минимально и перечислить правки в отчёте.
- [x] NFR-1: скан строки только внутри `remember` по содержимому.

## Не делать

- Не трогать редактор (T-183), сканер/палитру (T-182), agenda, search.
- Не менять жесты S-032, narrowing, баннеры, error-состояния.
- Не запускать Maestro/эмулятор, не собирать APK, не коммитить.

## История изменений

- 2026-11-15: реализовано. `OutlineLoadResult.Loaded`/`OutlineState.Loaded`
  несут `rawText` (те же UTF-8 байты, BOM срезан); `OutlineFaceText.rawSlice`/
  `rawRow` (join `\n`, `scanBlock` под guard'ом, кликабельные ссылки со
  сдвигом на строку); строка outline — один моноширинный `Text` цвета
  `onSurface` (как поле редактора), без `maxLines`; структурированные части и
  их composables/строки ресурсов удалены; clock-итог, шеврон, отступ и меню
  оставлены; `outline-body-<startLine>` сохранён. Тесты: 442/442 `:app`
  JVM-набора зелёные; instrumented-тесты обновлены под новые сигнатуры
  (не запускались). Maestro-флоу не потребовали правок: 30a/30 проверяют
  видимость текста тела, а оно теперь видно целиком.
