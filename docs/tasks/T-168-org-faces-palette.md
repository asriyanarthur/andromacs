# T-168: Палитра OrgFaces + LocalOrgFaces (`:app/ui/theme`)

- **ID:** T-168
- **Статус:** `done` (2026-11-15 — `OrgFaces.kt`: data class (8 уровней + 17
  цветов), фабрики `light/dark(onSurface)`, `LocalOrgFaces`, чистая
  `spanStyle(face, level)` (exhaustive when, 25 лиц); `Theme.kt` —
  CompositionLocalProvider с реальным `colorScheme.onSurface`; цвета —
  один-в-один S-030 §5.5 (ревью diff); `:app:testDebugUnitTest` 377/0,
  OrgFacesTest 8/0)
- **Milestone:** M38
- **Связь со спецификацией:** [S-030](../specs/S-030-org-faces-and-highlighting.md) FR-B (§5.2), таблица лиц §5.5

## Контекст

Тема приложения минимальная (`ui/theme/Theme.kt`: `lightColorScheme()`/
`darkColorScheme()` без кастомных цветов). Нужен единый источник стилей лиц
для редактора (T-170), outline (T-169) и agenda (T-173). Enum `OrgFace` — из
T-167 (`:core:parser`).

## Описание работы

1. Новый файл `app/src/main/java/com/example/andromacs/ui/theme/OrgFaces.kt`:
   - `@Immutable data class OrgFaces(...)` — по `Color` на лицо + список из 8
     цветов уровней (`headingLevels: List<Color>`);
   - `val LightOrgFaces` / `val DarkOrgFaces` — точные hex из таблицы S-030
     §5.5 (light/dark); `AGENDA_STRUCTURE` — от `colorScheme.onSurface`
     (передать параметром фабрики или вычислять в провайдере);
   - `val LocalOrgFaces = staticCompositionLocalOf { LightOrgFaces }`;
   - `fun OrgFaces.spanStyle(face: OrgFace, level: Int = 0): SpanStyle` —
     exhaustive `when` по всем лицам (BOLD/ITALIC/UNDERLINE/STRIKE — стили без
     цвета; STRIKE + серый `#808080`; BLOCK_BODY/CODE/VERBATIM — цвет (+фон у
     BLOCK_BODY); TAGS/LIST_BULLET/PRIORITY — fontWeight.Bold, цвет наследуется
     (Color.Unspecified)).
2. `Theme.kt`: в `AndromacsTheme` — `CompositionLocalProvider(LocalOrgFaces
   provides if (darkTheme) DarkOrgFaces else LightOrgFaces)` вокруг
   `MaterialTheme`.
3. Unit-тест `app/src/test/java/.../ui/theme/OrgFacesTest.kt` (или рядом с
   app-тестами): `spanStyle` не бросает исключение для всех `OrgFace.entries`
   (светлая и тёмная палитра); `headingLevels.size == 8`.

## Acceptance criteria

- AC-1: `:app:testDebugUnitTest` — 0 failures (включая новый тест).
- AC-2: цвета — один-в-один таблица S-030 §5.5 (ревью по diff).
- AC-3: UI-файлы экранов НЕ изменены (палитра подключится в T-169/T-170/T-173).

## Definition of done

- AC-1…AC-3; статус `done`; коммит — primary.

## Зависимости

- От: T-167 (enum OrgFace); на: T-169, T-170, T-173.

## Оценка сложности

S

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/ui/theme/OrgFaces.kt` (новый)
- `app/src/main/java/com/example/andromacs/ui/theme/Theme.kt`
- `app/src/test/java/.../OrgFacesTest.kt` (новый)

## Проверка

```bash
cd /Users/asriyanarthur/andromacs
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest :app:compileDebugKotlin
```

## Запреты

- Не коммитить. Не трогать экраны (feature/*), navigation, `.maestro/`.
