# T-375: Иконка v3 (`andromacs-icon3.svg`) + имя приложения «Andromacs»

- **ID:** T-375
- **Статус:** `done` (2026-12-11, 1 круг; AC-4 — ждёт dogfood владельца)
- **Milestone / связь:** сопровождение (вне milestone) — команда владельца
  2026-12-11 «возьми вот этот файл для иконки: andromacs-icon3.svg. и сделай
  чтобы andromacs с большой буквы был в списке приложений»; продолжает
  [T-374](T-374-app-icon-andromacs-svg.md) (AC-4 не подтверждён — владелец
  прислал новый вариант).
- **Движок:** `не применимо` (UI-ресурсы, не Org-фича; R-ENGINE).

> Форма укороченная (S-задача: ресурсы + одна строка, без логики).

## Цель

1. Иконка — по `/Users/asriyanarthur/all/projects/2021-01-01 progs/andromacs-icon3.svg`
   (512×512): зелёный робот Android (голова, антенны, тело, конечности) держит
   emacs-значок (радиальный градиент, белое кольцо, белая «Ɛ», блик);
   фон — тот же диагональный градиент.
2. В списке приложений (и везде, где система показывает имя) — «Andromacs»
   с заглавной.

## Файлы

- `app/src/main/res/drawable/ic_launcher_foreground.xml` — рисунок icon3
  (фон `ic_launcher_background.xml` и оба `mipmap-anydpi-v26/*` не меняются).
- `app/src/main/res/values/strings.xml` — только `app_name`: `andromacs` →
  `Andromacs`. Остальные строки (проза со строчной «andromacs …») не трогать.
- `app/src/test/java/com/example/andromacs/LauncherIconTest.kt` — пробы под
  новый рисунок.
- Запрещено: манифест, Kotlin-код приложения (в т.ч. `BuildInfo.APP_NAME`),
  остальные ресурсы.

## AC

- AC-1: слои воспроизводят элементы icon3: фон-градиент; робот (`#3DDC84` с
  контуром `#140B26`: голова, глаза, антенны, тело, руки/ноги); emacs-значок
  (тёмное кольцо, белое кольцо, радиальный градиент `#B9A0EA / #7A4FBF /
  #40216E`, блик 12% белого, белая «Ɛ»); порядок слоёв — конечности за
  значком, кисти/ступни (область `clipPath#front`) поверх.
- AC-2: весь значимый контент — внутри safe-зоны ⌀66dp.
- AC-3: имя приложения в launcher'е — «Andromacs»; сборка зелёная.
- AC-4: внешний вид утверждён владельцем (dogfood).

## Проверки

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest --tests com.example.andromacs.LauncherIconTest
./gradlew :app:assembleDebug && ./gradlew :app:installDebug   # + скриншоты app drawer / app info
scripts/check.sh
```

## Dogfood

- Список приложений: имя **Andromacs** (с заглавной), иконка — зелёный робот
  с emacs-значком; ничего не обрезано маской launcher'а.
- Кисти и ступни робота лежат поверх значка, остальное — за ним; белое
  кольцо и тёмная окантовка значка ровные, «Ɛ» и блик на месте.
- «О приложении»: крупная иконка без артефактов, имя Andromacs.
- Осознанное отличие от SVG: тёмная рамка шире, чем в файле (safe-zone),
  форму плитки задаёт launcher; средний стоп градиента 0.55 → 0.5
  (VectorDrawable держит центральный стоп только на 0.5; расхождение ≤ 5/255).

## Запреты

- Не трогать файлы вне списка; legacy PNG не добавлять; демоны/эмулятор не
  гасить до конца рабочего блока.

## Результат (2026-12-11, primary glm-5.4)

Что сделано:

- `ic_launcher_foreground.xml` — рисунок icon3 в координатах исходника
  (внешний `translate(0 -10)` свёрнут во внешнюю группу): масштаб **0.146**,
  центр рисунка → (54, 54); дальняя точка — контур ступни,
  `223.1·0.146 = 32.6dp < 33dp` (safe-зона ⌀66dp). Значок: 284 единицы
  (⌀42dp), робот — 61dp в высоту.
- Не буквально, как в SVG: (1) кольцо значка — три диска (тёмный r=145,
  белый r=140.5, градиентный r=129.5) — штрих у градиентного пути не
  рисуется (урок T-374); (2) `<use href="#limbs">` выписан дважды — за
  значком и поверх через `clipPath#front` (стал `clip-path` из четырёх
  прямоугольников); (3) средний стоп градиента 0.55 → 0.5 (у градиента
  VectorDrawable только start/center/end; расхождение с исходником ≤ 5/255,
  у точек проб ≤ 6 — проверено расчётом); (4) контур/заливка заданы на
  каждом `<path>` (группы VectorDrawable не наследуют stroke/fill).
- `strings.xml`: `app_name` → `Andromacs` (метка launcher'а, «О приложении»,
  recents). Проза со строчным «andromacs …» и `BuildInfo.APP_NAME`
  (bootstrap-константа S-001) не тронуты.
- `LauncherIconTest` — 4 теста: проводка слоёв; **имя** (`R.string.app_name`
  и `ApplicationInfo.loadLabel` = Andromacs); рендер 11 плоских проб + 3
  фона + 4 пробы значка (блик, тень, глянец 12%, «нога за значком»);
  safe-зона. Точки проб — в координатах исходного SVG; отображение
  SVG → слой вычисляется из внешней группы (pivot/translate/scale).

Мутационный контроль (4/4 red→green): масштаб 0.16 → safe-зона red
(36.1dp); передние конечности удалены → «нога поверх значка» red;
`clip-path` удалён → «нога за значком» red; `app_name` в нижний регистр →
тест имени red.

Visual sanity (emulator-5554, API 35): app drawer — иконка-робот со
значком, подпись **Andromacs**; app info — то же. Артефакты —
`build/visual-sanity/icon-t375/` (не коммитятся).

AC-самопроверка:

- AC-1 ✅ `every element of the source svg is rendered` (15 проб) + скриншоты.
- AC-2 ✅ `the artwork stays inside the 66dp safe zone` (32.6dp).
- AC-3 ✅ `the launcher label is Andromacs`; скриншоты; `check.sh` SUCCESS.
- AC-4 ⏳ ждёт dogfood владельца.

Проверки: `scripts/check.sh` — SUCCESS (1 м 10 с; `:app` JVM 1553/0 =
1552 + 1). Instrumented и Maestro — честный SKIP: ресурсы иконки, одна
строка и JVM-тест; код и экраны не тронуты. Ревью R-REVIEW-IND не
запускалось (S-задача — по усмотрению primary).

Деплой: код — `d3c7ef0` (сборка с чистого дерева, метка в APK — `d3c7ef0`
без `+dirty`), `andromacs-app-debug-arm64-v8a.apk`, 49 554 944 Б, sha256
`a8dfa4e1a4be9067bcead987f60db98b4e11abcdc8d15d2a09458a3595af1f30`; строка —
в [реестре](../history/deployments.md). Состав — HEAD: код M86 (T-366…T-368,
гейт T-369 ещё не шёл) + T-374/T-375. Деплойная сборка установлена на
эмулятор и стартует (visual-sanity.sh).

## Точка возобновления

Закрыта, ждёт AC-4. Правки рисунка — `ic_launcher_foreground.xml` (пробы
теста в координатах SVG переживают масштаб/сдвиг внешней группы).

## История

| Дата | Что |
|---|---|
| 2026-12-11 | Создано (primary): команда владельца — icon3 + «Andromacs» с заглавной |
| 2026-12-11 | Реализовано (primary glm-5.4): vector по icon3 + `app_name` + `LauncherIconTest` (4), visual sanity, `check.sh` SUCCESS, код `d3c7ef0`, деплой — реестр. Круги: 1 |
