# T-190: Замена встроенного шрифта JetBrains Mono → Roboto Mono

- **ID:** T-190
- **Статус:** `ready`
- **Milestone:** M41 (ревизия по предпочтению владельца)
- **Связь со спецификацией:** [S-034](../specs/S-034-bundled-monospace-font.md)
  FR-A/FR-B (ред. 2026-11-15); [ADR-0021](../adr/0021-bundled-monospace-font.md)
  (ревизия); 6 точек применения `AppMono` НЕ меняются.

## Цель

Встроенное моноширинное семейство — Roboto Mono (Apache-2.0), 4 статических
TTF; файлы JetBrains Mono и OFL-текст удалены; README/CHANGELOG обновлены.

## Работа

1. **Скачать Roboto Mono — СТАТИЧЕСКИЕ TTF** (не variable!). Источники по
   порядку, первый сработавший:
   - A: `curl -sL -o rm.zip "https://gwfh.mranftl.com/api/fonts/roboto-mono?download=zip&subsets=cyrillic,latin&variants=regular,700,italic,700italic&formats=ttf"`
     (google-webfonts-helper; в zip — roboto-mono-regular.ttf, -700.ttf,
     -italic.ttf, -700italic.ttf или аналогичные имена);
   - B: `curl -sL -o rm.zip "https://fonts.google.com/download?family=Roboto%20Mono"`
     (официальный zip Google Fonts; статика в `static/`:
     RobotoMono-Regular.ttf, RobotoMono-Bold.ttf, RobotoMono-Italic.ttf,
     RobotoMono-BoldItalic.ttf; variable-файлы `RobotoMono[wght].ttf` НЕ брать);
   - C: репо `google/roboto-mono` / `google/fonts` (apache/robotomono) —
     если есть статические TTF.
   **Проверка «статичности» каждого файла** (обязательна): нет таблицы
   `fvar` —
   `python3 -c "import sys; d=open(sys.argv[1],'rb').read(); print(sys.argv[1], 'VARIABLE!' if b'fvar' in d[:4096] or b'fvar' in d else 'static', len(d))" <file>`
   (ожидание: `static`, размер > 50 КБ). Кириллица: в отчёте отметить
   источник и subsets (визуальная проверка кириллицы — на дыме T-191).
2. **Ресурсы:** положить 4 файла в `app/src/main/res/font/` как
   `roboto_mono_regular.ttf`, `roboto_mono_bold.ttf`, `roboto_mono_italic.ttf`,
   `roboto_mono_bold_italic.ttf`; **удалить** оттуда
   `jetbrains_mono_*.ttf` (4 файла).
3. **Лицензия:** скачать Apache-2.0 текст
   (`curl -sL https://raw.githubusercontent.com/google/roboto-mono/main/LICENSE`
   — проверить, что это именно Apache License 2.0; если 404 — взять
   `https://www.apache.org/licenses/LICENSE-2.0.txt`) →
   `third_party/RobotoMono-LICENSE.txt` (в начало добавить 2 строки комментария:
   к какому шрифту относится и ссылку на проект). **Удалить**
   `third_party/JetBrainsMono-OFL.txt`.
4. **AppMono.kt** (`app/src/main/java/com/example/andromacs/ui/theme/AppMono.kt`):
   заменить `R.font.jetbrains_mono_*` → `R.font.roboto_mono_*`; KDoc поправить
   (Roboto Mono, Apache-2.0, `third_party/RobotoMono-LICENSE.txt`, ревизия
   ADR-0021/S-034). Имя `AppMono` и состав 4 начертаний — без изменений;
   вызывающие файлы НЕ трогать.
5. **README.md** — раздел «Сторонние компоненты»: JetBrains Mono/OFL заменить
   на Roboto Mono (Apache-2.0, `third_party/RobotoMono-LICENSE.txt`).
6. **CHANGELOG.md** — запись в `[Unreleased] → Changed`: встроенный
   моноширинный шрифт — Roboto Mono вместо JetBrains Mono (предпочтение
   владельца; S-034 ред., ADR-0021 ревизия).
7. **docs/tasks/T-190-*.md** — статус/история по факту.

## Проверка (в отчёт — числа)

```bash
cd /Users/asriyanarthur/andromacs
grep -rn "jetbrains\|JetBrains\|OFL" app/src/main README.md third_party --include="*" -i   # ожидать 0 (кроме самого CHANGELOG-упоминания замены)
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
ls -l app/build/outputs/apk/debug/andromacs-app-debug-arm64-v8a.apk   # дельта к 68 416 273 Б — разумная (Roboto Mono обычно меньше JetBrains)
unzip -l app/build/outputs/apk/debug/andromacs-app-debug-arm64-v8a.apk | grep -i "\.ttf"  # 4 файла roboto_mono_*, jetbrains нет
```

## Не делать

- Не менять 6 точек применения AppMono, типографику, логику; не трогать
  OrgTable/OrgFaces/outline/editor.
- Не запускать эмулятор/Maestro (дым — T-191); НЕ коммитить; демоны не останавливать.
- Если ни один источник не дал статические TTF — СТОП, сообщить в отчёте
  (variable-шрифт не подставлять!).

## Отчёт

Источник скачивания, проверки «static» по 4 файлам (размеры), дельта APK,
grep-результат (0 jetbrains/OFL), тесты/lint числа, обновлённые README/CHANGELOG.
