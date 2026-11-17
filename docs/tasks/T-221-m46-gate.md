# T-221: Гейт M46 — полный регресс S-039 + деплой

- **ID:** T-221
- **Статус:** `done` — гейт зелёный (круг 2, 2026-11-16, HEAD eefd9d2): AC-1…AC-4
  подтверждены, AC-2 dark исправлен; AC-5 (деплой) — за deployer'ом
- **Milestone:** M46
- **Связь со спецификацией:** S-039 AC-1…AC-7
- **Исполнитель:** tester (гейты) → deployer (APK)

## Контекст

M46 (S-039): полноэкранная agenda, правая панель фильтров, время дня.
Реализация: T-218 (модель), T-219 (UI), T-220 (флоу). Гейт — полный,
т.к. затронуты навигация/«Назад» и домашний экран.

## Описание работы (tester)

1. `scripts/check.sh` (JVM + lint + assemble) — SUCCESS.
2. Полный connected-сьют: `./gradlew :app:connectedDebugAndroidTest`.
3. Полный Maestro-сьют: `.maestro/run.sh --device emulator-5554 --no-build`
   (23 флоу: 22 + новый 85) + `check-90.sh`.
4. Перф: `perf.agenda.sections`/`agenda.query` не деградировали против базы
   (docs/11-performance.md; OQ-047 — холодный agenda.query 408 мс на
   устройстве — ориентир, не регресс-база эмулятора).
5. Скриншоты light/dark (AC-2/AC-4 спеки): полный экран, панель справа,
   TODAY с колонкой времени, NO_DATE списком — приложить к отчёту.
6. AC-7: установка поверх старого APK (без pm clear) — индекс не
   пересобирается, повестка наполнена сразу, время видно.
7. `memory_pressure -Q` (free %) в отчёте — режим наблюдения.

При падении: root-cause + гипотеза в отчёте, фикс — задачей executor'у
(правило 5), не править код.

## Описание работы (deployer, после зелёного гейта и коммита primary)

- Стандартная процедура деплоя (AGENTS.md «Деплой»): assembleDebug → cp
  `andromacs-app-debug-arm64-v8a.apk` в «/Users/asriyanarthur/all/projects/
  2021-01-01 progs/» → shasum → путь/имя/размер в отчёте.

## Acceptance criteria

- AC-1: check.sh SUCCESS; connected зелёный; Maestro 23/23 + check-90 10/10.
- AC-2: скриншоты light/dark соответствуют S-039 §5.2–5.4.
- AC-3: AC-7 спеки подтверждён (обновление без пересборки индекса).
- AC-4: перф без регресса; отчёт с free %.
- AC-5: APK в папке тестирования, sha256 совпадает, коммит запечён.

## Definition of done

- Отчёты tester/deployer приложены; STATE.md/BACKLOG.md/этот файл обновлены
  (primary); AC-8 (dogfood) — запрос владельцу после деплоя.

## Результаты прогона (tester, 2026-11-16, HEAD 0d883de)

- **check.sh — SUCCESS** (40.7 с): `./gradlew test` UP-TO-DATE на чистом дереве —
  JVM **1512 тестов, 0 fail** (core 982: parser 329, io 243, editor 273,
  emacs 99, logging 26, git 12; app 530) + lint + assembleDebug; cargo build/test OK.
- **connected — BUILD SUCCESSFUL** (9 мин 21 с): **133 теста, 132 PASS,
  1 SKIP** (`rustCoreOnDevice`, ABI-условный — docs/testing-flaky.md п.3),
  0 fail. Отчёт: `app/build/reports/androidTests/connected/`.
- **Maestro — PASS=23 FAIL=0** (~20 мин, `.maestro/out/20261116-221336`),
  флоу `85_agenda_time_panel` PASS; **check-90 10/10 PASS** (+ PSS
  116 914 КБ). Логи флоу — в том же каталоге.
- **AC-7 — подтверждён:** `install -r` поверх старого APK без `pm clear` →
  `perf.index.pass files=9 indexed=0 skipped=9` (индекс **не пересобран**),
  `perf.agenda.select candidates=3605 today=53`; повестка наполнена сразу,
  время в колонке видно («9:00», «10:30-11:30»).
  Скрин: `.maestro/out/t221-ac7/ac7-loaded.png`.
- **Перф (эмулятор — канон):** `perf.agenda.query` холодный 1256 мс,
  тёплые 159/211/248/340 мс (исторический эмуляторный разброс гейтов
  1018–2137 холодный / 160–400 тёплый, ср. прогон 20261116-214649 — не
  регресс); `perf.agenda.sections` 5× идентичны (today=53, this_week=290,
  overdue=727, no_date=305, total=1375); `perf.outline.load` 64–101 мс.
  OQ-047 (device 408 мс холодный) — ориентир, не база эмулятора.
- **AC-2 light — OK:** `.maestro/out/20261116-221336/shots/light-today.png`,
  `light-panel.png`, `light-nodate.png` (полный экран, панель справа,
  колонка времени, «Список»; шапка-дата, modeline).
- **AC-2 dark — FAIL (блокер):** при системной тёмной теме (`cmd uimode
  night yes`, settings=2, Activity перезапускалась) фон домашней повестки
  остаётся **белым**, а текст — из тёмной схемы (светлый): экран
  нечитаем. Панель фильтров и левый drawer при этом тёмные и корректные.
  ROOT-CAUSE: регресс T-219 (7617a11) — `AgendaScreen` без `Scaffold`,
  корневой `Box` без `Surface`/`background(MaterialTheme.colorScheme.background)`,
  а тема окна `android:Theme.Material.Light.NoActionBar` без `values-night`;
  до T-219 `Scaffold` закрашивал фон. Скрины:
  `shots/dark-today3.png`, `shots/dark-panel.png`, `shots/dark-nodate.png`,
  `shots/dark-files-drawer.png` (для сравнения — drawer тёмный).
- **Память:** free 64% → 54% (`memory_pressure -Q`, режим наблюдения).
- **Вердикт:** гейт **НЕ зелёный** — деплой заблокирован до фикса AC-2 dark
  (задача executor'у: фон `MaterialTheme.background` в AgendaScreen +
  `values-night` для темы окна; после фикса — точечный перепрогон
  `--only 00,85,90` + check-90 и повторные dark-скрины).

## Результаты прогона (tester, круг 2, 2026-11-16, HEAD eefd9d2)

- **check.sh — SUCCESS** (27.8 с): JVM тесты перезапущены принудительно
  (удалён каталог test-results; первый прогон check.sh был UP-TO-DATE на этом
  же коммите) — **1512 тестов, 0 fail** (parser 329, io 243, editor 273,
  emacs 99, logging 26, git 12; app 530) + lint + assembleDebug.
- **connected — BUILD SUCCESSFUL** (9 мин 13 с): **133 теста, 132 PASS,
  1 SKIP** (`rustCoreOnDevice`, ABI-условный — docs/testing-flaky.md п.3),
  0 fail; `AgendaScreenTest` 37/37 внутри. Отчёт:
  `app/build/reports/androidTests/connected/`.
- **Maestro — PASS=23 FAIL=0** (~25 мин, `.maestro/out/20261116-225723`),
  флоу `85_agenda_time_panel` PASS; **check-90 10/10 PASS**
  (PSS 114 239 КБ).
- **AC-7 — подтверждён после переустановки:** `install -r` свежего APK поверх
  данных без `pm clear` → `perf.index.pass files=9 indexed=0 skipped=9
  duration=232ms` (индекс **не пересобран**), `perf.agenda.select
  candidates=3605 today=53`; повестка наполнена сразу, время в колонке видно.
- **Перф (эмулятор — канон):** `perf.agenda.query` холодный **964 мс**
  (первые два запуска 2424/1084 мс — `outcome=failure`, это отмена
  предыдущего loadJob при тройном refresh на старте, не ошибка; холодные
  гейты 1018–2137 — не регресс), тёплые **332/312/303/302/283 мс**
  (историческая вилка 160–400 — в норме); `perf.agenda.sections` 5×
  идентичны (today=53, this_week=290, overdue=727, no_date=305, total=1375).
- **AC-2 light — OK:** `.maestro/out/t221-c2/shots/light-today.png`,
  `light-panel.png`, `light-nodate.png` (шапка-дата, колонка времени «9:00»,
  «10:30-11:30», панель справа, «Список», modeline «Agenda: нативная»).
- **AC-2 dark — OK (фикс eefd9d2 подтверждён):** при `cmd uimode night yes`
  фон **тёмный**, текст читаем на всех трёх экранах:
  `shots/dark-today.png`, `shots/dark-panel.png`, `shots/dark-nodate.png`
  (прочитаны визуально). `cmd uimode night no` возвращён после прогона.
- **Память:** free 56% → 54% (`memory_pressure -Q`, режим наблюдения;
  эмулятор и демоны оставлены тёплыми).
- **Вердикт:** гейт **зелёный** — деплой разблокирован (deployer: AC-5).


## Зависимости

- От: T-218, T-219, T-220. На: подтверждение владельца (AC-8).

## Оценка сложности

S (прогон)

## Затронутые файлы

- Код не правится (tester/deployer — только отчёты).

## Проверки

- См. «Описание работы»; эмулятор поднимается один раз на гейт
  (`--keep-emulator` при продолжении), тёплый контур до конца гейтов.

## Запреты

- Код не править; демоны между прогонами не останавливать; остановка —
  в конце рабочего блока (после деплоя/закрытия milestone).

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-16 | Создано (S-039 accepted) |
| 2026-11-16 | Гейт-прогон (tester): check.sh SUCCESS (JVM 1512/0), connected 132/133 +1 skip ABI, Maestro 23/23, check-90 10/10, AC-7 подтверждён, перф без регресса; **AC-2 dark FAIL** — фон повестки белый (регресс T-219), деплой заблокирован |
| 2026-11-16 | Круг 2 (tester, HEAD eefd9d2 после фикса фона): check.sh SUCCESS (JVM 1512/0 перезапуском), connected 132/133 +1 skip, Maestro 23/23, check-90 10/10, AC-7 подтверждён (`indexed=0`), перф без регресса (cold 964 мс, warm 283–332 мс), **AC-2 dark OK** (тёмный фон, читаемый текст) — гейт зелёный, статус `done` |
| 2026-11-17 | **AC-8 подтверждён владельцем** («принимаю») после dogfood-фиксов T-222…T-224 (деплой `098a9ce`); M46 закрыт, детали в архив |
