# T-208: Ядро M-x — `FuzzyMatch` (:core:parser) + `PlanningEdit` (:core:editor)

- **ID:** T-208
- **Статус:** `done` (2026-11-15 — реализовано, JVM `:core:parser:test`
  314/0 + `:core:editor:test` 273/0; коммит — primary)
- **Milestone:** M45
- **Связь со спецификацией:** S-038 (FR-M3 fuzzy, FR-P1 planning; TC-1, TC-2)

## Контекст

S-038: палитра M-x с fuzzy-поиском по командам и команды `org-schedule`/
`org-deadline`. Нужны два чистых компонента (ADR-0009/0005). Существующее:
`core/editor/.../PlanningDate.kt` — находит SCHEDULED/DEADLINE в строке и
переписывает дату с сохранением формы `<YYYY-MM-DD Day[ HH:MM]>` (прочитать
его API целиком: `find(line): List<Target>`, rewrite-функции);
`ClockEngine.kt` — образец (DAYS, локальные форматтеры, sealed-результаты);
`EditorBuffer` — `fromBytes/toBytes/[line]/lineCount/insertLine/replaceRange/
replaceLine`; `TextFind.kt` — образец чистого поискового объекта.

## Описание работы

1. **`FuzzyMatch`** — новый файл `core/parser/src/main/java/com/example/andromacs/core/parser/FuzzyMatch.kt`:

   ```kotlin
   /** Emacs-подобный fuzzy: query — подпоследовательность text (S-038 FR-M3). */
   object FuzzyMatch {
       /** null — не подпоследовательность; иначе скор (больше = лучше). */
       fun score(text: String, query: String): Int?
       /** Кандидаты, отранжированные по лучшему скору среди textOf(candidate);
        * без совпадений — пустой список; порядок стабильных равных — как во входе. */
       fun <T> rank(candidates: List<T>, query: String, textOf: (T) -> Iterable<String>): List<T>
   }
   ```

   Семантика score: регистронезависимо (Locale.ROOT); пустой query → 0
   (все подходят); подряд идущие совпадения бонусируются; совпадение в начале
   слова (индекс 0 или после `-`/`_`/пробела) бонусируется; префикс — максимальный
   бонус; более короткий text при равных прочих — выше (Emacs completion-подобно,
   конкретные веса — на усмотрение, зафиксировать тестами).
   Тесты `FuzzyMatchTest.kt` (≥8, TC-1): «osch»→«org-schedule» совпадает;
   «sched» выше «o-s»-подобных; регистр; не-подпоследовательность → null;
   пустой query; rank из нескольких кандидатов; стабильность равных.
2. **`PlanningEdit`** — новый файл `core/editor/src/main/java/com/example/andromacs/core/editor/PlanningEdit.kt`:

   ```kotlin
   sealed interface PlanningEditResult {
       data class Success(val buffer: EditorBuffer) : PlanningEditResult
       data object HeadlineMissing : PlanningEditResult   // startLine вне буфера / не «*»
   }
   object PlanningEdit {
       /** Ставит/заменяет дату типа [type] у заголовка (S-038 FR-P1). */
       fun set(buffer: EditorBuffer, headlineStartLine: Int, type: PlanningDate.Type, date: LocalDate): PlanningEditResult
       /** Удаляет keyword+timestamp типа [type]; строка опустела → удалить строку. */
       fun remove(buffer: EditorBuffer, headlineStartLine: Int, type: PlanningDate.Type): PlanningEditResult
   }
   ```

   Правила (S-038 FR-P1): planning-строка — ПЕРВАЯ строка сразу после
   заголовка, если она содержит `SCHEDULED:`/`DEADLINE:`/`CLOSED:` (regex
   PlanningDate.KEYWORD-подобный). `set`: тот же тип в строке → замена
   timestamp (механика/форма `PlanningDate`, время суток сохранять если было);
   другой тип → дописать ` TYPE: <…>` в ту же строку (после существующего,
   через пробел); нет planning-строки → вставить `SCHEDULED: <YYYY-MM-DD Day>`
   (или DEADLINE) новой строкой сразу после заголовка. Формат вставки:
   активная метка `<YYYY-MM-DD Day>` (день недели англ. 3 буквы — как
   ClockEngine.DAYS/PlanningDate). `remove`: убрать keyword+timestamp
   (и лишние пробелы); если в строке остался другой тип — строка живёт;
   опустела — удалить строку. Прочий текст байт-в-байт (CRLF/финальный
   перевод — как EditorBuffer сохраняет).
   Тесты `PlanningEditTest.kt` (≥10, TC-2): вставка новой строки; замена
   даты (форма/день недели сохраняются); SCHEDULED+DEADLINE в одной строке —
   замена одного не трогает другой; дописывание DEADLINE к SCHEDULED;
   remove одного из двух; remove единственного (строка удалена); метка со
   временем `\<2026-11-20 Thu 10:00\>` — время сохраняется при замене даты;
   HeadlineMissing (вне буфера / строка не «*»); байт-идентичность остального
   файла; CLOSED не трогаем.
3. **CHANGELOG** (Unreleased/Added): одна строка про ядро S-038.

## Acceptance criteria

- AC-1: TC-1 зелёный; `rank` детерминирован и стабилен.
- AC-2: TC-2 зелёный; остальной файл байт-в-байт (явный тест).
- AC-3: `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew :core:parser:test :core:editor:test` зелёные.
- AC-4: API чистые (без Android/app-зависимостей), существующие сигнатуры не изменены.

## Definition of done

- AC выполнены; обновлены этот файл, CHANGELOG; коммит primary:
  `feat(core): FuzzyMatch и PlanningEdit для M-x (S-038, T-208)`.

## Необходимые тесты

- JVM: FuzzyMatchTest ≥8, PlanningEditTest ≥10.

## Риски

- Форма timestamp в PlanningDate закрытая — при нехватке API добавить ВНУТРЬ
  PlanningEdit свой форматтер (не менять PlanningDate без нужды; если правка
  неизбежна — только аддитивная).

## Зависимости

- От: —; на: T-209 (fuzzy), T-210 (planning).

## Оценка сложности

M

## Затронутые файлы

- `core/parser/src/main/java/com/example/andromacs/core/parser/FuzzyMatch.kt` (новый)
- `core/parser/src/test/java/com/example/andromacs/core/parser/FuzzyMatchTest.kt` (новый)
- `core/editor/src/main/java/com/example/andromacs/core/editor/PlanningEdit.kt` (новый)
- `core/editor/src/test/java/com/example/andromacs/core/editor/PlanningEditTest.kt` (новый)
- `CHANGELOG.md`

## Запреты

- Не трогать :app, PlanningDate.kt (кроме чтения), TextFind.kt.
- Не запускать эмулятор/Maestro; НЕ коммитить; демоны Gradle остановить после проверок.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-15 | Создано (primary) |
| 2026-11-15 | Реализовано (executor): `FuzzyMatch` (+`FuzzyMatchTest`, 15 тестов), `PlanningEdit` (+`PlanningEditTest`, 15 тестов), CHANGELOG. Веса скоринга: base 1/символ, начало слова +8, подряд +4, префикс +20, штраф −длина text. День недели в тестах — фактический (2026-11-20 = Fri; в спеке/задаче было указано «Thu» ошибочно). `PlanningDate.kt`/`TextFind.kt`/`:app` не менялись, существующие API не тронуты. Проверка: `:core:parser:test` 314/0, `:core:editor:test` 273/0. |
