# T-097: Гейт M51 — E2E/замеры/документы/деплой, закрытие «хвоста»

- **ID:** T-097
- **Статус:** `todo`
- **Milestone:** M51
- **Связь со спецификацией:** S-016 (AC-1…AC-10; этап 8)
- **Обоснование выбора движка:** не применимо (гейт-задача).
- **Исполнитель:** tester (прогоны) + primary (документы/реестр) + deployer (APK)

## Контекст

Write-path трогает чувствительные данные пользователя (правило 11 docs/15:
hash/revision/conflict — обязательные тесты), поэтому на закрытие M51 —
ПОЛНЫЙ гейт один раз (исключение из быстрого режима, решение primary:
логика записи изменилась). Read-only этапы проверены в T-091/T-092.

## Описание работы

1. **tester:** `scripts/check.sh` (JVM + lint + assembleDebug) → полный
   connected-сьют → полный Maestro (включая новые 86/87/88, `--only` не
   нужен — полный) → check-90 → `scripts/emacs-bridge-selftest.sh` →
   перф-замеры `perf.emacs.*` (холодный старт движка, render/plan/export;
   база — эмулятор, OQ-018) → скриншоты light/dark новых экранов.
   Отчёт: root-cause падений + гипотезы; фиксы — задачами executor'у (R-E2E).
2. **primary:** STATE/BACKLOG/CHANGELOG (≤3 строки на запись), файлы задач
   (круги/модели), реестр деплоев по отчёту deployer'а; перенос M51 в архив
   после «принимаю» владельца.
3. **deployer:** сборка после коммита (чистое дерево) → APK в папку
   тестирования → shasum/размер/коммит в отчёте.
4. **Владелец:** dogfood на устройстве (org-query agenda, outline-запрос,
   capture/refile/export с включённым движком; выключенный движок → пункты
   недоступны, базовый UX жив) → «принимаю» = AC milestone.

## Acceptance criteria

- AC-1: полный гейт зелёный (check.sh, connected, Maestro incl. 86/87/88,
  check-90, selftest моста).
- AC-2: замеры в бюджете S-016 NFR-10/11 (agenda/outline ≤3 с,
  capture/refile/export ≤10 с); холодный старт движка зафиксирован.
- AC-3: APK в папке тестирования, строка в реестре деплоев.
- AC-4: документы обновлены; M51 закрыт «принимаю» владельца (R-DEBT).

## Проверки

- tester: полный гейт (см. выше); primary/deployer код не правят.

## Запреты

- tester/deployer код не правят; primary эмулятор/Maestro/adb не трогает.

## Зависимости

- От: T-091…T-096; на: закрытие M51.

## Оценка сложности

M (гейт).

## Доказательства гейта

**Дата:** 2026-11-22. **Коммит:** `961a7c0` (код `a118c09`), дерево чистое на старте.
**Окружение:** эмулятор arm64 AVD `andromacs_test` (тёплый контур), JDK 17,
`ANDROID_HOME` задан. Артефакты прогона: `.maestro/out/20261122-200202/`.

| Шаг | Команда | Итог |
|---|---|---|
| 1. JVM+lint+assemble | `scripts/check.sh` | **SUCCESS**; cargo 19/0; JVM: emacs 143, io 247, parser 359, editor 299, logging 26, git 12, app 629 — 0 fail; lint OK; assembleDebug OK |
| 2. connected | `./gradlew :app:connectedDebugAndroidTest` | **BUILD SUCCESSFUL** 12 м 26 с; 166 тестов, 0 fail, 0 err, 1 skip (ABI arm64-only, known flaky №3) |
| 3. Maestro full | `.maestro/run.sh --device emulator-5554` | 29 флоу: **25 PASS**, **4 FAIL** (87, 88, 90, 92); check-90 **FAIL=5** (следствие падения 90) |
| 4. check-90 | внутри run.sh | FAIL=5: нет MARKER в large-edit.org, нет `perf.editor.window`/`ui.editor.save`; crash-буфер/ANR/PID — PASS (следствие: флоу 90 не дошёл до записи) |
| 5. selftest моста | `scripts/emacs-bridge-selftest.sh` | **PASS 190/0** (реальный Emacs на эмуляторе) |
| 6. перф `perf.emacs.*` | журнал «Диагностики» (эмулятор, OQ-018) | все методы в бюджете S-016 NFR-10/11 (таблица ниже) |
| 7. скриншоты light/dark | temp-флоу (вне репо) | 8 PNG, фон/читаемость OK, верхние контролы y≥183 px (статус-бар ≈63 px) |
| 8. память | `memory_pressure -Q` | free 63% до → 53% после (устойчиво >15%) |

**Перф (эмулятор, cold/warm одного процесса):**

| Метод | durationMs (все вызовы, success) | Бюджет | Итог |
|---|---|---|---|
| `agenda/build` | 1889 / 2292 / 2965 | ≤3000 (NFR-10) | ✔ |
| `outline/query` | 193 | ≤3000 (NFR-10) | ✔ |
| `capture/render` | 30 / 86 / 90 / 155 | ≤10000 (NFR-11) | ✔ |
| `refile/plan` | 26 / 61 | ≤10000 (NFR-11) | ✔ |
| `export/run` | 1183 | ≤10000 (NFR-11) | ✔ |

Холодный старт движка (`hello`, первый вызов после запуска процесса): 1329–3554 мс;
повторные `hello` — 1 мс. Первый `file/index` после старта 1868–4913 мс (холодный
ART/распаковка), прогретые — 11–90 мс. Все исходы `success`, ошибок/таймаутов нет.

**Скриншоты** (`.maestro/out/20261122-200202/screenshots/`):
`light_capture_form.png`, `light_capture_preview.png`, `light_refile_preview.png`,
`light_export_dialog.png`, `dark_capture_form.png`, `dark_capture_preview.png`,
`dark_refile_preview.png`, `dark_export_dialog.png`.
Проверено: светлый/тёмный фон консистентен, текст читаем, контент ниже статус-бара
(bounds верхних элементов: `Захват (Emacs)` y=183, `Перенести (Emacs)` y=183,
диалог `Экспорт (Emacs)` y=1052).

**Красные (root-cause, код/флоу НЕ правились — фикс задачей executor'у по R-E2E):**

1. **`87_emacs_refile`** — «`Emacs-движок: доступен` is visible» ложно; на скриншоте
   тумблер ВЫКЛ, статус «Движок выключен». Причина: флоу 86 оставляет движок
   включённым, а 87 безусловно тапает `emacs-enabled`, ожидая дефолт OFF →
   выключает. Порядковая зависимость флоу (не env). **Подтверждено**: контрольный
   `--only 00,87` (после `pm clear`, движок OFF) — **PASS**.
   Лог: `.maestro/out/20261122-200202/87_emacs_refile.log`.
2. **`88_emacs_export`** — «`Заголовок один` is visible» ложно на открытии demo.org;
   следствие №1: после выключения движка 87 флоу 88 включает его заново (холодный
   unpack) и outline не успевает за 30 с (на скриншоте к моменту снятия заголовок уже
   виден). Та же посылка «тумблер OFF по умолчанию».
   Лог: `.maestro/out/20261122-200202/88_emacs_export.log`.
3. **`90_editor_large_typing`** — «`large-edit.org` is visible» ложно: в панели
   15 файлов, `LazyColumn` показывает ~7 строк, `large-edit.org` ниже фолда (список
   сортируется по mtime desc; staging фикстур получает свежий mtime и уходит в
   алфавит, а large-edit пушится отдельно со старым mtime — в самый низ). Флоу
   ждёт `visible` без `scrollUntilVisible` (устарел после роста набора фикстур,
   паттерн T-196). Лог: `.maestro/out/20261122-200202/90_editor_large_typing.log`.
4. **`92_table_edit`** — «`tables.org` is visible» ложно, тот же класс: `tables.org`
   ниже фолда, скролла нет. **Подтверждено** контрольным `--only 00,92` — FAIL и в
   изоляции. Лог: `.maestro/out/20261122-205433/92_table_edit.log`.
5. **check-90 (FAIL=5)** — прямое следствие №3: флоу 90 не открыл/не сохранил файл,
   поэтому MARKER отсутствует и `perf.editor.window`/`ui.editor.save` в журнале нет.
   Самостоятельной регрессии записи не показывает.

**Вывод:** зелёные check.sh, connected, selftest, перф, скриншоты. Красные — 4
Maestro-флоу: 87/88 (порядковая зависимость от состояния тумблера движка) и 90/92
(файл ниже фолда в панели, нет scroll). Код и фикстуры гейт не валит.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-22 | Создано (primary): полный гейт обоснован write-path (чувствительные данные) |
| 2026-11-22 | Гейт прогнан (tester flash, Круги: 1): check.sh SUCCESS, connected 166/1 skip/0 fail, Maestro 25/29 + check-90, selftest 190/0, перф в бюджете; красные 87/88/90/92 — root-cause в «Доказательства гейта», код/флоу не правились |
