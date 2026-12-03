# T-286: Глобальный org-clock-out + isearch в *Clocktable* (S-052)

- **ID:** T-286
- **Статус:** `done`
- **Milestone:** M69
- **Связь со спецификацией:** S-052
- **Обоснование выбора движка:** `Rust/нативно` — clock-out использует
  существующий `ClockEngine`/save-pipeline; isearch — чистый текстовый поиск
  (`TextFind`), без Emacs-семантики.

## Контекст

`org-clock-out` привязан к файлу; на agenda/Occur/Clocktable активный CLOCK
может быть в другом файле зеркала. `*Clocktable*` — единственный режим без
isearch. Нужно закрыть целевую матрицу S-049: 30/30/16/10/10.

## Описание работы

1. `ClockRepository`: `clockOutAny()` с дефолтом `NO_ACTIVE_CLOCK`.
2. `MirrorClockRepository`: перебор `FileStateStore` манифеста, первый
   `ClockEngine.clockOut` Success → `apply`; иначе NO_ACTIVE/MALFORMED.
3. `MxCommands`: `ORG_CLOCK_OUT` → `ALL_MODES`; `ISEARCH_FORWARD` →
   `CLOCKTABLE`; `forAgenda(..., clockOutAvailable = false)`.
4. Экраны:
   - `AgendaScreen`: `onClockOut` (file-команда), `clockOutAvailable`;
   - `OccurScreen`: `onClockOut` + фильтр;
   - `ClocktableScreen`: `onClockOut` + `isearch-forward` (панель поиска,
     подсветка, счётчик, ‹ ›).
5. `AppRoot`: `onClockOut` для agenda/occur/clocktable через
   `settingsScope.launch { clockRepository.clockOutAny() }`; agenda refresh.
6. Тесты: unit repository/registry; instrumented Clocktable find/clock-out.

## Acceptance criteria

- AC-1: `clockOutAny` закрывает CLOCK в любом файле; NO_ACTIVE/CONFLICT/
  MALFORMED обрабатываются.
- AC-2: agenda 16, Occur 10, Clocktable 10; outline 30, editor 29.
- AC-3: isearch в Clocktable — панель/счётчик/‹ ›/подсветка/закрытие.
- AC-4: unit/instrumented зелёные; сборка не сломана.

## Проверки

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest \
  --tests com.example.andromacs.feature.mx.MxCommandsTest \
  --tests com.example.andromacs.feature.clock.MirrorClockRepositoryTest

JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.clocktable.ClocktableScreenTest
```

## Запреты

- Не менять семантику `ClockEngine` (один активный CLOCK на файл).
- Не добавлять regex/замену в отчёт.
- Не трогать файлы вне списка.

## Риски

- Перебор всех файлов зеркала на каждый clock-out — редкая команда, приемлемо.
- Несколько открытых CLOCK (нарушение контракта) — закрывается первый по
  сортировке; журнал фиксирует путь? нет (приватность).

## Зависимости

- От: T-282, T-284, T-285.
- На: закрытие S-049 (матрица).

## Оценка сложности

M (1–2 дня).

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/clock/ClockRepository.kt`
- `app/src/main/java/com/example/andromacs/feature/clock/MirrorClockRepository.kt`
- `app/src/main/java/com/example/andromacs/feature/mx/MxCommands.kt`
- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaScreen.kt`
- `app/src/main/java/com/example/andromacs/feature/occur/OccurScreen.kt`
- `app/src/main/java/com/example/andromacs/feature/clocktable/ClocktableScreen.kt`
- `app/src/main/java/com/example/andromacs/ui/AppRoot.kt`
- `app/src/test/java/com/example/andromacs/feature/mx/MxCommandsTest.kt`
- `app/src/test/java/com/example/andromacs/feature/clock/MirrorClockRepositoryTest.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/clocktable/ClocktableScreenTest.kt`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-03 | Создано и реализовано: `clockOutAny` + clock-out в agenda/Occur/Clocktable + isearch Clocktable; MxCommandsTest 42/0, MirrorClockRepositoryTest 2/0, ClocktableScreenTest 12/0, Maestro 00,99,105 3/3; деплой — реестр (`8f6fb80`); AC принят владельцем; Круги: 1; DeepSeek V4.1 Flash |
