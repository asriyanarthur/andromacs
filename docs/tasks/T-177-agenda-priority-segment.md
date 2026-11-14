# T-177: Agenda-строка — сегмент приоритета `[#A]` (добор S-031 FR-C2)

- **ID:** T-177
- **Статус:** `done` (2026-11-15 — `AgendaEntry.priority: String? = null`
  (fromRow/fromHeadline/build), сегмент `[#A] ` лицом PRIORITY после keyword
  (спан на cookie, пробел plain; blank/null пропускается), KDoc row() обновлён;
  `:core:parser:test` 281/0 (+3), `:app:testDebugUnitTest` 430/0 (+4))
- **Milestone:** M39
- **Связь со спецификацией:** [S-031](../specs/S-031-emacs-like-agenda.md) FR-C2

## Контекст

T-173 пропустил сегмент `[#A] ` в Emacs-строке повестки, сославшись на
отсутствие priority в модели. Это неверно: `HeadlineIndexRow.priority: String?`
(OrgIndexRows.kt:39) и `Headline.priority: Char?` (OrgDocument.kt:65)
существуют — поля нет только в `AgendaEntry`. `AgendaRowText.row` уже
документирует формат `category: TODO [#A] title …` (KDoc), сегмент нужно
реализовать.

## Описание работы

1. `:core:parser` `AgendaDate.kt`: `AgendaEntry` + `val priority: String? = null`
   (дефолт в конце — call-sites не ломаются); `AgendaEntryMapper.fromRow` →
   `row.priority`; `fromHeadline` → `headline.priority?.toString()`; `build()`
   пробрасывает. Тесты в существующих `AgendaDateTest`/`OrgIndexMapperTest`-стиле:
   round-trip priority через мапперы (deadline-приоритет не затрагивается).
2. `:app` `AgendaRowText.kt`: в `row(...)` после keyword-сегмента вставить
   `"[#" + priority + "] "` с лицом `PRIORITY` (spanStyle), когда
   `entry.priority` не null/blank; порядок: category → keyword → `[#A] ` →
   title → суффикс. Тесты в `AgendaRowTextTest`: строка с priority (спаны/текст),
   строка без priority (сегмента нет), priority без keyword.
3. UI `AgendaScreen` не меняется (строится через `AgendaRowText.row`).

## Acceptance criteria

- AC-1: `:core:parser:test` и `:app:testDebugUnitTest` — 0 failures; ≥ 4 новых
  тестов суммарно.
- AC-2: KDoc `AgendaRowText` соответствует фактическому формату.

## Definition of done

- AC-1/AC-2; статус `done`; коммит — primary.

## Зависимости

- От: T-171/T-173 (влиты); на: T-175 (регресс).

## Оценка сложности

S

## Затронутые файлы

- `core/parser/src/main/java/com/example/andromacs/core/parser/AgendaDate.kt`
- `core/parser/src/test/java/.../AgendaDateTest.kt` (расширение)
- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaRowText.kt`
- `app/src/test/java/.../AgendaRowTextTest.kt` (расширение)

## Проверка

```bash
cd /Users/asriyanarthur/andromacs
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew :core:parser:test
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest
```

## Запреты

- Не коммитить. Не трогать AgendaScreen/AgendaViewModel, .maestro/ (параллельно
  работает T-174), другие модули. Не запускать эмулятор/check.sh/демонов.
