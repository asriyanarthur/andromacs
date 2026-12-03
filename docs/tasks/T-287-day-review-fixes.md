# T-287: Ревью пакета S-049…S-052 (2026-12-03) — исправление находок

- **ID:** T-287
- **Статус:** `done`
- **Milestone / связь:** сопровождение / S-049, S-050, S-051, S-052
- **Движок:** `Rust/нативно` — новых правил Org нет; правки в существующих
  репозиториях/диспетчерах, запись — существующий save-pipeline.

## Цель

Независимое ревью сегодняшних коммитов (`eeff620`, `d535711`, `bdd822b`,
`8f6fb80`) с чистым контекстом и исправление подтверждённых дефектов без
расширения функциональности.

## Файлы

- `app/src/main/java/com/example/andromacs/feature/clock/MirrorClockRepository.kt`
- `app/src/main/java/com/example/andromacs/feature/mx/MxCommands.kt`
- `app/src/main/java/com/example/andromacs/feature/clocktable/ClocktableScreen.kt`
- `app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt`
- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaScreen.kt`
- `app/src/main/java/com/example/andromacs/feature/occur/OccurScreen.kt` (комментарии)
- `app/src/main/java/com/example/andromacs/ui/AppRoot.kt`
- тесты: `MirrorClockRepositoryTest`, `MxCommandsTest`,
  `ClocktableScreenTest`
- docs: `STATE`, `BACKLOG`, `CHANGELOG`, S-049/S-052, M69/README,
  `deployments`, T-286 (счётчик матрицы 30/29).

## Находки и AC

- AC-1: `clockOutAny` не работает по устаревшему зеркалу (риск перезаписи) и
  реально не различает битый `:LOGBOOK:` — оба случая закрыты и покрыты
  JVM-тестами.
- AC-2: палитра `*Occur*` в правой панели не расширяется глобальными
  командами (S-049 FR-6), состав — прежние 4 буферные команды.
- AC-3: журнал M-x редактора пишет `target=file` для cross-screen/экспорта
  (S-050 FR-6), `target=buffer` — для локальных.
- AC-4: isearch в `*Clocktable*` скрывает счётчик при пустом запросе,
  использует строковый ресурс, кнопки ‹ › имеют contentDescription и
  недоступны при 0 совпадений (S-052 FR-4/§7).
- AC-5: ошибки agenda-edit и неуспешный `org-id-get-create` логируются
  `ui.agenda.edit` (`outcome=failed`), не роняют корутину; успешный ID не
  логируется как created при ошибке save.
- AC-6: pending `org-schedule`/`org-deadline` читает существующую дату
  запрошенного типа из файла (agenda-строка хранит только выбранную дату,
  deadline побеждает scheduled), а не только `entry.dueDate`.
- AC-7: матрица M-x в живых документах — `30/29/16/10/10` (editor 29, а не 30).

## Проверки

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest \
  --tests com.example.andromacs.feature.mx.MxCommandsTest \
  --tests com.example.andromacs.feature.clock.MirrorClockRepositoryTest

JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:assembleDebug :app:lintDebug
```

## Не исправлено (осознанно)

- Back в `*Clocktable*` не закрывает isearch-панель первой: S-052 хранит
  `findOpen` локально и не требует hoisting в `BackSignals`; изменение
  приоритета «Назад» — отдельная задача.
- `refresh()` повестки по-прежнему выходит из org-query: это явное поведение
  T-055 («refresh сбрасывает query»), а S-051 FR-4 говорит только о
  фильтрах/виде.
- whitelist `forAgenda()` (`else -> false`) — осознанная защита от показа
  команд без живого колбэка (FR-T5); полнота набора проверяется тестом
  диспетчеров.
- Тесты «реестр ↔ диспетчеры» остаются сопоставлением с ручными наборами:
  перенос диспетчеризации в общий JVM-объект — рефакторинг вне ревью.

## Запреты

- Не добавлять новые команды/экраны и не менять семантику `ClockEngine`.
- Не трогать файлы вне списка.
- Не расширять `QUICK_OUTLINE`/`QUICK_OCCUR` (S-049 FR-6).

## История

| Дата | Что |
|---|---|
| 2026-12-03 | Создано: ревью пакета S-049…S-052, исправление подтверждённых дефектов |
| 2026-12-03 | Готово: stale/malformed clockOutAny, DatePicker существующей даты, outcome/журнал agenda-edit, target журнала редактора, счётчик/a11y Clocktable, QUICK_OCCUR 4, матрица 30/29; unit + Clocktable 13/0 + Agenda 61/0 instrumented, Maestro 00,105 2/2, visual isearch light+dark, lint docs-lint SUCCESS; деплой — реестр (`44fed46`); Круги: 1; DeepSeek V4.1 Flash |
