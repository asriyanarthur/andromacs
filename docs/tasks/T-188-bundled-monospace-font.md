# T-188: Встроенный моноширинный шрифт JetBrains Mono (ресурсы + AppMono + замена)

- **ID:** T-188
- **Статус:** `done` (2026-11-15; JVM-тесты `:app` — 447/447, lint 0 errors,
  APK 68 416 273 Б, прирост ≤ 1.1 МБ несжатого шрифта)
- **Milestone:** M41
- **Связь со спецификацией:** [S-034](../specs/S-034-bundled-monospace-font.md)
  FR-A…FR-D, NFR-1/3, TC-1/TC-2; [ADR-0021](../adr/0021-bundled-monospace-font.md)

## Цель

Приложение рисует все моноширинные поверхности встроенным JetBrains Mono
(4 статических TTF), а не системным `FontFamily.Monospace`: org-таблицы
ровные на любом устройстве.

## Работа

1. **Скачать шрифт** (v2.304, OFL-1.1):
   ```bash
   cd /tmp && curl -sL -o jbmono.zip \
     https://github.com/JetBrains/JetBrainsMono/releases/download/v2.304/JetBrainsMono-2.304.zip
   unzip -o jbmono.zip -d jbmono
   ```
   Из `jbmono/fonts/ttf/` взять 4 файла в `app/src/main/res/font/`
   (имена ресурсов — только строчные/цифры/подчёркивания):
   - `JetBrainsMono-Regular.ttf`   → `jetbrains_mono_regular.ttf`
   - `JetBrainsMono-Bold.ttf`      → `jetbrains_mono_bold.ttf`
   - `JetBrainsMono-Italic.ttf`    → `jetbrains_mono_italic.ttf`
   - `JetBrainsMono-BoldItalic.ttf`→ `jetbrains_mono_bold_italic.ttf`
   Лицензия: `jbmono/OFL.txt` (или LICENSE.txt из zip — взять OFL-текст) →
   `third_party/JetBrainsMono-OFL.txt` (создать каталог). Проверить, что
   скачались именно статические TTF (размер каждого ~0.4–0.8 МБ; variable
   `JetBrainsMono[wght].ttf` НЕ брать).
2. **Семейство** — новый файл `app/src/main/java/com/example/andromacs/ui/theme/AppMono.kt`:
   ```kotlin
   val AppMono: FontFamily = FontFamily(
       Font(R.font.jetbrains_mono_regular, FontWeight.Normal, FontStyle.Normal),
       Font(R.font.jetbrains_mono_bold, FontWeight.Bold, FontStyle.Normal),
       Font(R.font.jetbrains_mono_italic, FontWeight.Normal, FontStyle.Italic),
       Font(R.font.jetbrains_mono_bold_italic, FontWeight.Bold, FontStyle.Italic),
   )
   ```
   KDoc: почему встроенный (ADR-0021, S-034), OFL.
3. **Замена** `FontFamily.Monospace` → `AppMono` (импорт `com.example.andromacs.ui.theme.AppMono`;
   неиспользуемый импорт `androidx.compose.ui.text.font.FontFamily` убрать,
   если больше не нужен в файле). Точки (grep-сверка обязательна):
   - `feature/editor/EditorScreen.kt` (~943, textStyle поля);
   - `feature/outline/OutlineScreen.kt` (~864, сырая строка);
   - `feature/agenda/AgendaScreen.kt` (~584, ~592);
   - `feature/agenda/AgendaHelpScreen.kt` (~103);
   - `feature/editor/KeyBar.kt` (~177).
   Ничего кроме семейства не менять (FR-D: размеры/lineHeight/letterSpacing
   прежние).
4. **README.md** — в раздел лицензий/сведений (найти подходящий; если нет —
   добавить «## Сторонние компоненты»): JetBrains Mono, OFL-1.1, ссылка
   `third_party/JetBrainsMono-OFL.txt`.
5. **CHANGELOG.md** — запись в `[Unreleased] → Fixed` (или Added): неровные
   org-таблицы на устройствах с подменённым системным моноширинным шрифтом —
   все моноширинные поверхности переведены на встроенный JetBrains Mono
   (S-034, ADR-0021).
6. **docs/tasks/T-188-*.md** — статус/история по факту.

## Проверка (в отчёт — числа)

```bash
cd /Users/asriyanarthur/andromacs
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
grep -rn "FontFamily.Monospace" app/src/main --include="*.kt"   # ожидать 0
ls -l app/build/outputs/apk/debug/andromacs-app-debug-arm64-v8a.apk  # до/после: дельта ≤ 3.5 МБ
```
Размер APK «до» — 68 415 949 Б (сборка ce90178).

## Не делать

- Не трогать типографику (размеры/цвета/темы), OrgFaces, OrgTable, outline/editor-логику.
- Не запускать эмулятор/Maestro (дым — T-189); не коммитить; демоны не останавливать.

## Отчёт

Список файлов (включая размеры 4 TTF), дельта размера APK, grep-результат
(0 вхождений), числа тестов/lint, куда добавлены упоминания лицензии.

## История изменений

- 2026-11-15: реализовано. Шрифт JetBrainsMono-2.304.zip (GitHub releases)
  распакован, взяты статические TTF из `fonts/ttf/`
  (Regular 273 900 Б, Bold 277 828 Б, Italic 276 840 Б,
  BoldItalic 279 832 Б; variable `[wght]` не брались) →
  `app/src/main/res/font/jetbrains_mono_{regular,bold,italic,bold_italic}.ttf`;
  `OFL.txt` → `third_party/JetBrainsMono-OFL.txt` (4 399 Б). Новый
  `app/.../ui/theme/AppMono.kt` — `FontFamily` из 4 начертаний (все
  комбинации weight×style). `FontFamily.Monospace` → `AppMono` в 6 точках:
  EditorScreen:943, OutlineScreen:864, AgendaScreen:584/592,
  AgendaHelpScreen:103, KeyBar:177; импорт `FontFamily` удалён (больше не
  используется), добавлен импорт `AppMono`. Метрики поверхностей не менялись
  (FR-D). README — новый раздел «Сторонние компоненты» (JetBrains Mono,
  OFL-1.1, ссылка на текст лицензии); CHANGELOG — запись в
  `[Unreleased] → Fixed`.
  Проверки: `:app:testDebugUnitTest` 447/447 PASS, `:app:lintDebug` 0 errors
  (39 warnings / 5 hints — без font-замечаний), `:app:assembleDebug` зелёный;
  `grep -rn "FontFamily.Monospace" app/src/main` — 0. APK 68 416 273 Б против
  «до» 68 415 949 Б (сборка без шрифта — ровно 68 415 949 Б, т.е. эталон
  воспроизведён): шрифт в APK занимает 527 КБ в сжатом виде (1 108 400 Б
  несжатых), NFR-1 (≤ 3.5 МБ) выполнен. APK подписан, `unzip -t` — без
  ошибок. Эмулятор/Maestro не запускались (T-189); коммит не делался.
