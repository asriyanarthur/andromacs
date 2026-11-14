# T-172: Room v2 — колонка plannedKind + проброс dateKind в agenda

- **ID:** T-172
- **Статус:** `done` (2026-11-15 — `HeadlineEntity.plannedKind` (TEXT null,
  дефолт), mapper toEntity/toRow, `AppDatabase` v2 (destructive fallback уже
  настроен; автопересборка — существующая цепочка S-025: scanFolder/onStart →
  indexScheduling.enqueue → IndexWorker → OrgIndexer с пустой БД → полный
  пасс; новый триггер не потребовался); IndexDao/RoomAgendaRepository без
  правок (SELECT */entity целиком); Emacs-fallback → dateKind=null;
  `:app:testDebugUnitTest` 384/0 (+7), lint 0 errors)
- **Milestone:** M39
- **Связь со спецификацией:** [S-031](../specs/S-031-emacs-like-agenda.md) FR-A3/FR-A4

## Контекст

`core/database/` (`:app`): `IndexEntities.kt` (`@Entity headlines`,
`plannedDate: String?`), `IndexEntityMapper.kt` (row↔entity),
`AppDatabase.kt` (version = 1, disposable cache — «incompatible version falls
back» → destructive), `IndexDao.kt`, `RoomAgendaRepository.kt` (строит
`HeadlineIndexRow` из entity и зовёт `AgendaEntryMapper.fromRow`). После T-171
в pure-модели есть `plannedKind`/`dateKind` (дефолты null).

## Описание работы

1. `IndexEntities.kt`: в entity `headlines` + `val plannedKind: String?`
   (колонка TEXT nullable).
2. `AppDatabase.kt`: `version = 2`; убедиться, что destructive-fallback
   настроен (`fallbackToDestructiveMigration` или эквивалент) — индекс
   пересобирается штатным механизмом S-025 (проверить: при пустой БД
   запускается reindex/`indexStale` — существующий код `AppContainer`/
   `IndexScheduling`; если авто-триггера нет — добавить enqueue при пустой
   таблице files, минимальным ханком).
3. `IndexEntityMapper.kt`: проброс `plannedKind` в обе стороны.
4. `RoomAgendaRepository.kt` (и другие места, строящие `HeadlineIndexRow` из
   entity/DAO-проекций): прокинуть `plannedKind`; `IndexDao` — если запросы
   проецируют колонки явно, добавить новую.
5. Emacs-fallback (`EmacsAgendaSource`/bridge-путь agenda): `dateKind`
   остаётся null (S-031 §8) — проверить, что конструкторы не сломаны.
6. Тесты `:app`: mapper row↔entity round-trip с kind; существующие
   database/agenda-тесты обновить под новую колонку (без потери смысла).

## Acceptance criteria

- AC-1: `:app:testDebugUnitTest` — 0 failures (mapper/агентство kind).
- AC-2: версия БД = 2; destructive-путь + автопересборка индекса существуют
  (код-ревью + существующие тесты контейнера/S-025).
- AC-3: `AgendaEntry.dateKind` доходит от Room-строки до UI-модели
  (проверить цепочку `RoomAgendaRepository → AgendaEntryMapper.fromRow`).
- AC-4: lint 0 errors (Room-схема/экспорт: если проект экспортирует schemas —
  обновить штатно).

## Definition of done

- AC-1…AC-4; статус `done`; коммит — primary. Проверка миграции на эмуляторе —
  tester (T-175, S-031 AC-2).

## Риски

- KSP/Room-аннотации: новая колонка без миграции допустима ТОЛЬКО благодаря
  destructive-fallback (cache, ADR-0003 — источник истины `.org`);
  пользовательские данные не затрагиваются.
- Не сломать `indexStale`-баннер и S-025 pipeline.

## Зависимости

- От: T-171; на: T-173.

## Оценка сложности

M

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/core/database/IndexEntities.kt`
- `app/src/main/java/com/example/andromacs/core/database/AppDatabase.kt`
- `app/src/main/java/com/example/andromacs/core/database/IndexEntityMapper.kt`
- `app/src/main/java/com/example/andromacs/core/database/IndexDao.kt` (при необходимости)
- `app/src/main/java/com/example/andromacs/core/database/RoomAgendaRepository.kt`
- `app/src/test/java/...` (тесты)

## Проверка

```bash
cd /Users/asriyanarthur/andromacs
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest :app:compileDebugKotlin :app:lintDebug
```

## Запреты

- Не коммитить. Не трогать UI (`AgendaScreen.kt` — T-173), `:core:parser`,
  `.maestro/`. Не запускать эмулятор.
