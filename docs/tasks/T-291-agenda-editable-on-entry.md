# T-291: Повестка открывается сразу в режиме ввода (курсор + клавиатура)

- **ID:** T-291
- **Статус:** `done` (2026-12-03)
- **Milestone / связь:** M70 / [S-053](../specs/S-053-agenda-editable-cursor.md)
  (FR-9, FR-10, AC-7 — ред. 2026-12-03 по dogfood владельца)
- **Движок:** `Rust/нативно` — UI-слой ввода; Org-семантика не затрагивается
  (ADR-0017 §4, R-ENGINE).

## Цель

Владелец ожидал, что повестка открывается **сразу в редактируемом режиме**:
курсор на первой строке и видимая клавиатура. Сейчас курсор появляется только
после первого `f`/`b`/`t`, а экранная клавиатура не поднимается вовсе
(S-053 §3 прямо исключал soft-ввод). Закрыть разрыв.

## Файлы

- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaViewModel.kt`
- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaScreen.kt`
- `app/src/test/java/com/example/andromacs/feature/agenda/AgendaViewModelTest.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/agenda/AgendaScreenTest.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/agenda/AgendaFocusRestorationTest.kt`

## AC

- **AC-1.** При первой непустой загрузке курсор стоит на первой строке
  (`cursorFirstRow` в ре-анкере VM); пустая повестка — без курсора.
- **AC-2.** На устройстве **без аппаратной клавиатуры** при входе поднимается
  системная клавиатура (невидимое `BasicTextField` `agenda-ime-field` получает
  фокус); на устройстве **с** аппаратной — экранная не навязывается
  (`hardwareKeyboard`).
- **AC-3.** Буквы `f`/`b`/`t` с экранной клавиатуры выполняют команды и не
  попадают в текст; прочие буквы игнорируются.
- **AC-4.** Клавиатура не ломает существующее: drawer/панель фильтров/диалоги
  её убирают; нижняя панель и modeline поднимаются над IME (`imePadding`);
  системный «Назад» снимает фильтр (S-039 FR-C7), а не закрывает IME.
- **AC-5.** Maestro `00,70,75,80,85` — 5/5 PASS; unit + agenda instrumented
  зелёные; visual на устройстве.

## Проверки

- `./gradlew :app:testDebugUnitTest`
- `./gradlew :app:connectedDebugAndroidTest
  -Pandroid.testInstrumentationRunnerArguments.package=com.example.andromacs.feature.agenda`
- `.maestro/run.sh --only 00,70,75,80,85 --device emulator-5554 --no-build`

## Запреты

- Не менять `AgendaLayout`/`AgendaCursor` (порядок строк и движение — T-288).
- Не менять save-pipeline, M-x-реестр, pending-row.

## История

| Дата | Что |
|---|---|
| 2026-12-03 | Создано по dogfood-запросу владельца: «как перейти в режим, чтобы клавиатура и курсор виднелись? я ожидал, что это будет сразу так». Выполнено: `cursorFirstRow` (FR-9), невидимое IME-поле + `runImeText` (FR-10), `imePadding`, подавление экранной клавиатуры при наличии аппаратной, авто-скролл только при шаге на соседнюю строку (иначе заголовки уезжали), снятие фокуса при открытии drawer. Проверки: unit 1078/0, agenda instrumented 86/0, Maestro 00,70,75,80,85 — 5/5. |

> Круги: 1; модель основной сессии (DeepSeek V4.1 Flash 1017).
