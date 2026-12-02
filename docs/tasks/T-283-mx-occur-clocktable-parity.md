# T-283: M-x — первая волна выравнивания в *Occur* и *Clocktable* (S-049, P2)

- **ID:** T-283
- **Статус:** `done`
- **Milestone:** M66
- **Связь со спецификацией:** S-049 FR-4/AC-4
- **Обоснование выбора движка:** `Rust/нативно` — новых правил Org нет;
  используются существующие диспетчеры AppRoot (capture/agenda/clocktable/
  project-replace), записи в файлы не добавляются.

## Контекст

После T-282 реестр единый, но `*Occur*` и `*Clocktable*` показывают только
буферное ядро. Глобальные команды (`org-capture`, `org-agenda-list`,
`project-replace`-пара) уже имеют живые диспетчеры в AppRoot; `org-clocktable`
из `*Occur*` может работать по файлу снапшота.

## Описание работы

1. `MxCommands`: расширить `modes` у `ORG_CAPTURE`, `ORG_AGENDA_LIST`,
   `ORG_CLOCKTABLE`, `PROJECT_REPLACE`, `PROJECT_QUERY_REPLACE_REGEXP` на
   `OCCUR`/`CLOCKTABLE` (по применимости).
2. `OccurRoute`/`OccurScreen`: колбэки `onOpenCapture`, `onClocktable`,
   `onOpenAgenda`, `onProjectReplace`; фильтр состава по живым колбэкам
   (FR-T5); диспетчер выполняет команды; журнал `target=file` для глобальных,
   `target=buffer` для буферных.
3. `ClocktableRoute`/`ClocktableScreen`: колбэки `onOpenCapture`,
   `onOpenAgenda`, `onProjectReplace`; тот же фильтр/диспетчер.
4. `AppRoot`: провести существующие `captureSession`/`navState.openAgenda()`,
   `clocktable.openInput(path)` (путь из `OccurSnapshot.sourcePath`) и
   `projectReplace.openInput(regex)`.
5. Тесты: JVM-составы 9/8; instrumented — новые пункты видны и диспетчеризуются.

## Acceptance criteria

- AC-1: `*Occur*` при всех живых колбэках — 9 команд: isearch, kill/list/
  switch, `org-agenda-list`, `org-capture`, `org-clocktable`, project-пара.
- AC-2: `*Clocktable*` при всех живых колбэках — 8 команд: kill/list/switch,
  `org-clocktable`, `org-agenda-list`, `org-capture`, project-пара.
- AC-3: при `null`-колбэке команда скрыта; `org-clocktable` в `*Occur*`
  скрыт без `sourcePath`.
- AC-4: `OccurScreenTest`/`ClocktableScreenTest` и `MxCommandsTest` зелёные.

## Проверки

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest \
  --tests com.example.andromacs.feature.mx.MxCommandsTest

JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.occur.OccurScreenTest,com.example.andromacs.feature.clocktable.ClocktableScreenTest
```

## Запреты

- Не добавлять editor/agenda-паритет и `org-clock-out` (отложено в S-050).
- Не менять визуальный стиль палитры/теги.
- Не трогать файлы вне списка.

## Риски

- `org-clocktable` из `*Occur*` использует `sourcePath`; для снапшота без
  пути команда скрыта — это ожидаемо.
- Новые пункты меняют длину списка; тесты, завязанные на позицию, не должны
  использовать индексы (используем testTags).

## Зависимости

- От: T-282.
- На: S-050 (editor/agenda-паритет).

## Оценка сложности

M (1–2 дня, фактически — проводка существующих диспетчеров).

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/mx/MxCommands.kt`
- `app/src/main/java/com/example/andromacs/feature/occur/OccurScreen.kt`
- `app/src/main/java/com/example/andromacs/feature/clocktable/ClocktableScreen.kt`
- `app/src/main/java/com/example/andromacs/ui/AppRoot.kt`
- `app/src/test/java/com/example/andromacs/feature/mx/MxCommandsTest.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/occur/OccurScreenTest.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/clocktable/ClocktableScreenTest.kt`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-03 | Создано и реализовано: Occur 9, Clocktable 8 при живых колбэках; MxCommandsTest 41/0; OccurScreenTest+ClocktableScreenTest 44/0; Maestro 00,99,105 — 3/3 PASS; деплой — реестр (`eeff620`); Круги: 1; DeepSeek V4.1 Flash |
