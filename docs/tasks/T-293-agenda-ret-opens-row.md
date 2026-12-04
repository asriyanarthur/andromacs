# T-293: Повестка — `RET`/Enter открывает строку под курсором

- **ID:** T-293
- **Статус:** `done` (2026-12-04; AC-1…AC-5 подтверждены тестами, AC
  пользовательского поведения — подтверждением владельца)
- **Milestone / связь:** M71 / [S-053](../specs/S-053-agenda-editable-cursor.md)
  (FR-11 — новое, AC-8; OQ-S053-2 закрыт; dogfood владельца 2026-12-04)
- **Движок:** `Rust/нативно` — UI-слой клавиш; навигация на существующий
  экран редактора, запись не затрагивается (ADR-0017 §4, R-ENGINE).

## Цель

В повестке `RET`/Enter делает то же, что короткий тап по строке: открывает
файл записи под курсором без сужения. Вкладка «Открыть с фокусом» из меню
долгого тапа и pending-row-команды работают как раньше.

## Файлы

- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaKeys.kt`
- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaScreen.kt`
- `app/src/test/java/com/example/andromacs/feature/agenda/AgendaKeysTest.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/agenda/AgendaScreenTest.kt`
- `docs/specs/S-053-agenda-editable-cursor.md` (FR-11/FR-12, §8, AC-8, TC-10/11)
- `docs/OPEN-QUESTIONS.md` (OQ-S053-2 закрыт)

## AC

- **AC-1.** Аппаратный `Enter`/`NumPadEnter` без модификаторов на строке под
  курсором вызывает тот же путь, что короткий тап:
  `onOpen(entry.filePath, entry.startLine, focus = false)`.
- **AC-2.** `RET` работает в обеих ветках `handleRowTap`: при активном
  pending-row исполняет выбранную команду на строке под курсором и снимает
  баннер (как тап); без pending — открывает файл.
- **AC-3.** Без курсора и на пустом списке `RET` инертен (нет колбэка, нет
  журнала); под M-x/панелью/DatePicker — тоже (FR-4).
- **AC-4.** С экранной клавиатуры Enter приходит невидимым полем:
  `'\n'` из IME-колбэка разбирается как `ret` и в текст не попадает.
- **AC-5.** Журнал `ui.agenda.key` (`command=ret`, `source=hardware|ime`) без
  путей/заголовков; `t`/`f`/`b` и pending-row не регрессировали.

## Проверки

- `./gradlew :app:testDebugUnitTest`
- R-INSTR (затронутые классы; эмулятор — по требованию):
  `./gradlew :app:connectedDebugAndroidTest
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.agenda.AgendaScreenTest`
- visual sanity: эмулятор — `RET` открывает строку, возврат на повестку
  оставляет курсор.

## Запреты

- Не менять `AgendaLayout`/`AgendaCursor`/`AgendaViewModel` (курсор T-288).
- Не менять save-pipeline, M-x-реестр, pending-row-логику S-051.
- Не менять поведение короткого/долгого тапа (S-043 FR-7).
- Не добавлять зависимости и строковые ресурсы.

## История

| Дата | Что |
|---|---|
| 2026-12-04 | Создано по запросу владельца: «в agenda по нажатию на enter открывалась заметка, также как и по тапу». Ревизия S-053: FR-11 вошёл в v1, OQ-S053-2 закрыт. Выполнено: `AgendaKey.OPEN` (`Enter`/`NumPadEnter`, `C-Enter` не потребляется), `IME '\n'`/`'\r'` → `ret`, общий путь с коротким тапом (включая pending-row), журнал `ui.agenda.key`. Проверки: unit 1086/0; `AgendaScreenTest` 76/76 instrumented. |
| 2026-12-04 | **AC подтверждён владельцем («подтверждаю»).** |

> Круги: 1; модель основной сессии (DeepSeek V4.1 Flash 1017).
