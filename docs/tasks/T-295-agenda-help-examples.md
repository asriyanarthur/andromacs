# T-295: Справка по синтаксису org-запроса — примеры фильтра по файлу и другие

- **ID:** T-295
- **Статус:** done
- **Milestone / связь:** M73 / S-024 (FR-F, дополнение), продолжение T-135
- **Движок:** `Emacs-sidecar` — справка описывает синтаксис, исполняемый
  движком (`agenda/build` → `org-map-entries`); кода движка задача не меняет.

## Цель

В экране справки (`AgendaHelpScreen`) нет ни слова про фильтр по файлу —
частый вопрос пользователя («как показать задачи только из одного файла»).
Добавить разделы «Файл и категория», «Приоритет и уровень», «Текст
заголовка» и расширить блок примеров проверенными запросами.

## Файлы

- `app/src/main/res/values/strings.xml` — новые `agenda_help_*` строки,
  расширенный `agenda_help_examples_body`.
- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaHelpScreen.kt` —
  два новых `HelpSection` (файл/категория, приоритет/уровень), раздел
  «Текст заголовка».
- `app/src/androidTest/java/com/example/andromacs/feature/agenda/AgendaScreenTest.kt` —
  проверка новых секций в `helpScreen_showsTitleAndSyntax`.
- `docs/tasks/T-295-agenda-help-examples.md`, `docs/STATE.md`,
  `docs/BACKLOG.md`, `CHANGELOG.md` — по docs/15 п.7.

Запрещено: `AgendaFilter.kt`, `AgendaViewModel.kt`, мост
`andromacs-bridge.el`, навигация.

## AC

- AC-1: в справке есть раздел «Файл и категория» с `CATEGORY="work"`,
  `CATEGORY={work}`, `CATEGORY={work}...` (OR/исключение) и `FILE={...}`.
- AC-2: добавлены разделы «Приоритет и уровень» (`PRIORITY`, `LEVEL`) и
  «Текст заголовка» (`ITEM`).
- AC-3: каждый пример в справке проверен на живом org (Emacs 30.2,
  `org-map-entries`) — включая негативные (`CATEGORY="Work"` не совпадёт).
- AC-4: секции видны на экране справки (instrumented), read-only сохранён.

## Проверки

- `./gradlew :app:testDebugUnitTest` (затронутые unit).
- Instrumented: `AgendaScreenTest#helpScreen_showsTitleAndSyntax` на
  эмуляторе (`:app:connectedDebugAndroidTest -P...class=...`).
- Visual sanity: APK на эмуляторе, справка открыта, скролл до новых
  разделов; light+dark — скриншоты.
- `./scripts/docs-lint.sh`.

Не запускать: полный connected-сьют, Maestro-сьют (быстрый режим).

## Запреты

- Не менять поведение фильтрации и движка — только текст справки.
- Не добавлять интерактив на экран справки.
- Не трогать файлы вне списка.

## История

| Дата | Что |
|---|---|
| 2026-12-04 | Создано (вопрос владельца: «как в agenda фильтр по файлу?» — ответа в справке не было) |
| 2026-12-04 | Реализовано: 3 новых раздела + расширенные примеры; все примеры проверены через `agenda/build` локального моста (Emacs 30.2). Найден и исправлен дефект: aapt2 вырезал `"` и лишние пробелы из строк — кавычки экранированы `\"`, выравнивание убрано. `AgendaScreenTest` 77/77 connected, visual light+dark. Круги: 1; primary (DeepSeek V4.1 Flash 1017). |
