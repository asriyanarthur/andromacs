# T-306: Моноширинный шрифт во всём интерфейсе

- **ID:** T-306
- **Статус:** `done` (2026-12-06; AC-7 — dogfood владельца «подтверждаю»;
  деплой `1e9ac40`)
- **Milestone / связь:** M77 / [S-056](../specs/S-056-monospace-everywhere.md)
- **Движок:** `не применимо` — чистая тема Compose (R-ENGINE)

## Цель

Наложить встроенный Roboto Mono (`AppMono`, ADR-0021) на всю M3-типографику
приложения — все экраны, компоненты и диалоги, безусловно. Иконки-глифы,
которых нет в шрифте, остаются на системном семействе.

## Файлы

- `app/src/main/java/com/example/andromacs/ui/theme/FontScale.kt` — новый
  `Typography.withFamily`;
- `app/src/main/java/com/example/andromacs/ui/theme/Theme.kt` — проводка;
- иконочные `Text` (FR-2 спеки), 19 мест в 9 файлах:
  `feature/agenda/AgendaFilterPanel.kt`, `feature/agenda/AgendaScreen.kt`,
  `feature/clocktable/ClocktableScreen.kt`,
  `feature/editor/EditorScreen.kt`, `feature/files/FileDrawerContent.kt`,
  `feature/mx/MxQuickPanel.kt`,
  `feature/occur/OccurScreen.kt`,
  `feature/outline/OutlineScreen.kt`, `feature/search/SearchScreen.kt`;
- `feature/capture/EmacsCaptureScreen.kt`, `feature/refile/RefileScreen.kt` —
  `FontFamily.Monospace` → `AppMono`;
- тесты: `app/src/test/java/com/example/andromacs/ui/theme/FontScaleTest.kt`
  (+ новый тест семейства), прогон `AgendaScreenTest`, cursor/focus;
- docs: S-056, STATE/BACKLOG/CHANGELOG, реестр деплоев.

Запрещены к правке: `AppMono.kt` (сам шрифт), размеры/отступы/`lineHeight`,
лица S-030, Org-модель и движок.

## Контракт

1. `Typography.withFamily(family)` возвращает копию всех 15 стилей с
   `fontFamily = family`; прочие атрибуты (`fontSize`, `lineHeight`,
   `fontWeight`, `letterSpacing`, `fontStyle`) не меняются.
2. `AndromacsTheme`: `scaledTypography(Typography(), fontSize.scale)
   .withFamily(AppMono)` — семейство после масштаба.
3. Каждый `Text`, рисующий глиф из списка `☰ ✕ ⌕ ← ✎ ⤢`, получает
   `fontFamily = FontFamily.Default`. `‹ › … · /` остаются как есть.
4. `FontFamily.Monospace` в коде отсутствует (превью захвата/переноса →
   `AppMono`).
5. Настроек и переключателей не добавляется.

## AC

- AC-1: JVM-тест — все 15 стилей `AppMono`, размеры соответствуют масштабу
  (XS/M/L).
- AC-2: JVM-тест — `withFamily` не меняет не-шрифтовые атрибуты.
- AC-3: `grep -r "FontFamily.Monospace" app/src/main` пуст; иконочные `Text`
  явно системные.
- AC-4: `AgendaScreenTest` 83/83, `AgendaCursorFocusTest` +
  `AgendaFocusRestorationTest` 20/20.
- AC-5: `scripts/check.sh`, `docs-lint` зелёные.
- AC-6: визуальный прогон light+dark (настройки, выбор папки, повестка ×3,
  редактор, outline, M-x, поиск, диалог).
- AC-7: dogfood владельца.

## Проверки

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.agenda.AgendaScreenTest
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.agenda.AgendaCursorFocusTest,com.example.andromacs.feature.agenda.AgendaFocusRestorationTest
. scripts/check.sh
. scripts/docs-lint.sh
```

## Dogfood

1. Настройки → весь текст моноширинный, размер XS/S/M/L переключается и
   применяется сразу.
2. Первый запуск (выбор папки) → кнопка и пояснение моноширинные, ничего не
   обрезано в «…».
3. Повестка, все три вида → строки выровнены, как раньше; иконки `‹ › /`
   того же размера.
4. Редактор и outline → вид не изменился (там шрифт уже был).
5. Меню (`☰`), закрытие (`✕`), поиск (`⌕`), назад (`←`) → выглядят как до
   изменения, не «прыгают» по размеру.
6. Диалоги (подтверждение, свойства) и M-x → текст и кнопки моноширинные.
7. Тёмная тема → то же самое, читаемость не хуже.

## Запреты

- Не менять сам шрифт и его начертания; не переводить иконки на `Icons.*`.
- Не трогать размеры, отступы, `lineHeight`, цвета лиц.
- Не добавлять настройку «моно/пропорциональный».

## История

| Дата | Что |
|---|---|
| 2026-12-05 | Создано по решению владельца (P-001: системные иконки, все экраны, безусловно) |
| 2026-12-05 | Независимое ревью: 0 blocker, 1 major (5 глифов вне шрифта) — исправлен в `1e9ac40` (+ `IconGlyphCoverageTest`); D-2 — документированное исключение, D-3…D-6 закрыты. Отчёт: [S-056-review](../reviews/S-056-review-monospace-everywhere.md) |

| 2026-12-06 | Dogfood подтверждён владельцем («подтверждаю»): моноширинный весь интерфейс, иконки без подмены, размеры XS…L; M77 закрыт, [архив](../history/milestones/M77.md) |

Круги: 1; DeepSeek V4.1 Flash 1017 (primary).
