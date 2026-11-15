# T-203: Ядро — цикл TODO-ключевиков, правка заголовка, подстрочный поиск

- **ID:** T-203
- **Статус:** `done` (2026-11-15)
- **Milestone:** M44
- **Связь со спецификацией:** S-037 (FR-T2/FR-T3, FR-S2, TC-1…TC-3)

## Контекст

Для S-037 нужны три чистых компонента (ADR-0009/0005): порядок цикла
`org-todo` по настроенному набору (S-021), движок правки строки заголовка
(паттерн `ClockEngine`/`PropertiesEditor` в `:core:editor`) и подстрочный
поиск для inplace-панели (FR-S2). Задача НЕ пересекается с T-202 — можно
параллельно.

Существует: `core/parser/.../TodoKeywords.kt` — `TodoKeywordSet(active, done)`,
`all = active + done`, `isDone/isActive/contains` (регистронезависимое
сравнение, `Locale.ROOT`); `core/editor/.../ClockEngine.kt` — образец
(`ClockTarget(startLine, endLineExclusive)`, sealed `ClockResult.Success(buffer)`,
`EditorBuffer.insertLine/replaceRange`); `EditorBuffer.fromBytes/toBytes/[line]`.

## Описание работы

1. **`TodoKeywordSet.nextOf` (файл TodoKeywords.kt, :core:parser):**

   ```kotlin
   /** Следующий ключевик цикла org-todo (S-037 FR-T2): порядок = all;
    * последний → null (удалить); null/неизвестный → all.first(). */
   fun nextOf(current: String?): String?
   ```

   Сравнение регистронезависимое (как `matches`). Тесты — в
   `TodoKeywordSetTest.kt`: полный цикл DEFAULT
   (TODO→NEXT→WAITING→DONE→CANCELLED→CANCEL→null→TODO), неизвестный → TODO,
   null → TODO, кастомный набор из `TodoKeywordSpec.parse`, регистр.
2. **`TextFind` (новый файл core/parser/.../TextFind.kt):**

   ```kotlin
   /** Непересекающиеся диапазоны подстроки [query] в [text],
    * регистронезависимо, слева направо (S-037 FR-S2). Пустой/blank query → []. */
   object TextFind { fun matches(text: String, query: String): List<IntRange> }
   ```

   Тесты `TextFindTest.kt` (новый): несколько вхождений, регистр,
   пересекающиеся кандидаты (「aaa」/「aa」 → [0..1, 2..3]), пустой запрос,
   совпадений нет, многострочный текст.
3. **`TodoKeywordEdit` (новый файл core/editor/.../TodoKeywordEdit.kt):**

   ```kotlin
   data class TodoTarget(val startLine: Int, val currentKeyword: String?)
   sealed interface TodoEditResult {
       data class Success(val buffer: EditorBuffer) : TodoEditResult
       data object HeadlineMissing : TodoEditResult   // строка вне буфера/не «*»
       data object MalformedHeadline : TodoEditResult // currentKeyword не найден после звёзд
   }
   object TodoKeywordEdit {
       /** Замена/вставка/удаление TODO-ключевика в строке заголовка (S-037 FR-T3):
        * «** KEYWORD [#A] Title :tags:» — порядок звёзды→ключевик→priority→заголовок;
        * nextKeyword == null — удалить; currentKeyword == null — вставить после звёзд.
        * Весь остальной текст — байт-в-байт. */
       fun apply(buffer: EditorBuffer, target: TodoTarget, nextKeyword: String?): TodoEditResult
   }
   ```

   Реализация построчная: строка `target.startLine` должна начинаться с `*`;
   токены: звёзды+пробел(ы), затем (если currentKeyword != null) ровно этот
   токен (регистр — как в файле? сравнивать case-insensitively, сохранять в
   файле написание из nextKeyword) → заменить/удалить (вместе с одним
   following пробелом) / вставить `nextKeyword + " "`. Priority `[#X]`,
   заголовок, теги, прочие строки — не трогать.
   Тесты `TodoKeywordEditTest.kt` (новый, ≥8): замена TODO→DONE; вставка
   (без ключевика, с priority — ключевик ПЕРЕД `[#A]`); удаление (null) —
   двойных пробелов не остаётся; HeadlineMissing (startLine вне буфера,
   строка не «*»); MalformedHeadline (currentKeyword отсутствует в строке);
   остальной файл байт-в-байт (тело, другие заголовки, tags, CRLF-терминаторы
   если EditorBuffer их сохраняет); регистронезависимый поиск текущего.
4. **CHANGELOG** (Unreleased): одна строка про ядро S-037 (T-203).

## Acceptance criteria

- AC-1: TC-1 — `nextOf` зелёный (включая удаление после последнего и кастомный набор).
- AC-2: TC-3 — `TextFind` зелёный.
- AC-3: TC-2 — `TodoKeywordEdit` зелёный; байт-идентичность остального текста доказана тестом.
- AC-4: `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew :core:parser:test :core:editor:test` — зелёные, существующие тесты не сломаны.
- AC-5: новые API не зависят от Android (чистый Kotlin), от `Headline`/`:app` — тоже (target-типы локальные, как ClockTarget).

## Definition of done

- AC выполнены; обновлены этот файл, CHANGELOG; коммит primary:
  `feat(core): цикл org-todo, TodoKeywordEdit и TextFind (S-037, T-203)`.

## Необходимые тесты

- JVM: TodoKeywordSetTest (+≥5), TextFindTest (≥6), TodoKeywordEditTest (≥8).

## Риски

- Двойные пробелы при удалении/вставке → явные тесты на «** Title» (один пробел).
- EditorBuffer-семантика строк (нумерация/переносы) — прочитать EditorBuffer.kt до кода.

## Зависимости

- От: —; на: T-204 (цикл), T-205 (поиск). Параллельно с T-202 (файлы не пересекаются).

## Оценка сложности

M

## Затронутые файлы

- `core/parser/src/main/java/com/example/andromacs/core/parser/{TodoKeywords.kt, TextFind.kt(новый)}`
- `core/parser/src/test/java/com/example/andromacs/core/parser/{TodoKeywordSetTest.kt, TextFindTest.kt(новый)}`
- `core/editor/src/main/java/com/example/andromacs/core/editor/TodoKeywordEdit.kt` (новый)
- `core/editor/src/test/java/com/example/andromacs/core/editor/TodoKeywordEditTest.kt` (новый)
- `CHANGELOG.md`

## Запреты

- Не трогать `:app`, `FoldingState.kt`, `OutlineSelection*` (зона T-202); не менять существующие API.
- Не запускать эмулятор/instrumented/Maestro; НЕ коммитить; демоны Gradle остановить после проверок.

## Результат (2026-11-15)

- [x] `TodoKeywordSet.nextOf` в `TodoKeywords.kt` (цикл по `all`, регистронезависимо,
      последний → `null`, null/неизвестный → `all.first()`).
- [x] `TextFind.matches` (`core/parser/.../TextFind.kt`, новый).
- [x] `TodoKeywordEdit.apply` + `TodoTarget`/`TodoEditResult`
      (`core/editor/.../TodoKeywordEdit.kt`, новый); правка только строки заголовка
      через `EditorBuffer.replaceLine` (остальные байты/терминаторы не меняются).
- [x] Тесты: `TodoKeywordSetTest` (+5 тестов, всего 15), `TextFindTest` (7),
      `TodoKeywordEditTest` (11).
- [x] `./gradlew :core:parser:test :core:editor:test` — зелёные
      (parser 299/0 fail, editor 258/0 fail).
- [ ] CHANGELOG — по указанию primary пропущен (запись делает primary).

Отклонения:
- В задаче пример «aaa»/«aa» → `[0..1, 2..3]`; в 3-символьной строке второй
  диапазон выходит за её длину, поэтому непересекающийся поиск даёт `[0..1]`.
  Требуемые диапазоны проверены на `"aaaa"` → `[0..1, 2..3]` (плюс явный тест
  `"aaa"` → `[0..1]`).
- `currentKeyword == null` и `nextKeyword == null` — no-op (`Success` с тем же
  буфером, иначе вставился бы лишний пробел).
- Удаление сворачивает пробелы вокруг бывшего ключевика до одного
  (`* TODO  Fix` → `* Fix`), чтобы «двойных пробелов не оставалось».

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-15 | Создано (primary) |
| 2026-11-15 | Реализовано: `nextOf`, `TextFind`, `TodoKeywordEdit` + тесты; статус `done` |
