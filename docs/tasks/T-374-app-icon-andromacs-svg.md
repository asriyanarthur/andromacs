# T-374: Иконка приложения — по SVG владельца `andromacs-icon2.svg`

- **ID:** T-374
- **Статус:** `done` (2026-12-11, 1 круг; AC-4 не подтверждён — владелец прислал
  другой вариант, иконка заменена [T-375](T-375-app-icon-v3-andromacs-label.md))
- **Milestone / связь:** сопровождение (вне milestone) — прямая команда
  владельца 2026-12-11 «измени иконку приложения на andromacs-icon2.svg»;
  заменяет дизайн [S-043](../specs/S-043-dogfood-batch-2026-11-23.md) FR-6
  (T-250: зелёный андроид на фиолетовом).
- **Движок:** `не применимо` (UI-ресурсы, не Org-фича; R-ENGINE).

> Форма — укороченная (S-задача: только ресурсы, без логики, < полдня).
> Отклонение от критерия «≤3 файла»: 5 ресурсных XML (3–40 строк каждый)
> + 1 тест — зафиксировано честно, укрупнять/дробить нечего.

## Цель

Заменить adaptive icon на дизайн владельца — файл
`/Users/asriyanarthur/all/projects/2021-01-01 progs/andromacs-icon2.svg`
(512×512): тёмный фон с диагональным градиентом, emacs-круг (радиальный
градиент) с белым кольцом, белый телефон с буквой «E», значок Android в
правом верхнем углу. SVG → vector-drawable (без растровых PNG: minSdk 26,
legacy не нужны; подход T-250).

## Файлы

- `app/src/main/res/drawable/ic_launcher_background.xml` — **новый**:
  vector 108×108, диагональный градиент `#2D1F50 → #140B26` (фон SVG).
- `app/src/main/res/drawable/ic_launcher_foreground.xml` — вся графика SVG
  (emacs-круг, телефон с «E», значок Android) одним масштабом.
- `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml`,
  `ic_launcher_round.xml` — `background` → `@drawable/ic_launcher_background`
  (было `@color/ic_launcher_background`).
- `app/src/main/res/values/ic_launcher_background.xml` — **удалить** (цвет
  `#7F5AB6` больше не используется никем).
- `app/src/test/java/com/example/andromacs/LauncherIconTest.kt` — **новый**:
  страж проводки, safe-зоны и наличия элементов (Robolectric NATIVE-рендер).
- Запрещено: манифест, Kotlin-код приложения, остальные ресурсы.

## AC

- AC-1: слои воспроизводят все элементы SVG: фон — диагональный градиент
  `#2D1F50 → #140B26`; foreground — emacs-круг (радиальный градиент
  `#C3A4F0 / #7F4FC0 / #3E2168`, белое кольцо), телефон (белый корпус, экран/
  динамик/кнопка `#2A1846`), буква «E» (`#E9DCFF`), значок Android (тёмный
  круг, голова `#3DDC84`, глаза, антенны).
- AC-2: весь значимый контент — внутри safe-зоны ⌀66dp (маска любого
  launcher ничего не режет).
- AC-3: проводка: манифест → `@mipmap/ic_launcher` (+ `_round`) →
  adaptive-icon → новые слои; сборка зелёная, иконка видна в launcher.
- AC-4: внешний вид утверждён владельцем (dogfood-чек-лист ниже).

## Проверки

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest --tests com.example.andromacs.LauncherIconTest
./gradlew :app:assembleDebug
# visual sanity (docs/15, режимы п.2): scripts/avd.sh start →
# ./gradlew :app:installDebug → скриншоты app info + app drawer, прочитать
```

## Dogfood

- Установить APK → иконка andromacs в списке приложений / на домашнем
  экране: тёмная плитка launcher'а, внутри фиолетовый emacs-круг с белым
  кольцом, белый телефон с «E», зелёный андроид в тёмном кружке справа
  сверху — рисунок как в SVG, ничего не обрезано.
- Значок Android (голова, глаза, антенны) виден целиком — маска launcher'а
  его не режет.
- «О приложении» / настройки приложения: крупная иконка без артефактов —
  кольцо ровное, фон светлее слева сверху и темнее справа снизу.
- Иконка узнаваема при любом размере и в тёмной/светлой теме launcher'а
  (вектор, без пикселизации).
- Осознанное отличие от SVG: вокруг кольца тёмная рамка шире, чем в SVG
  (safe-zone adaptive icon), форму плитки задаёт launcher — скруглённый
  квадрат SVG намеренно не воспроизводится.
- При включённых «тематических иконках» остаётся цветной (monochrome-слой
  не делался) — если нужен, это отдельная правка.

## Запреты

- Не трогать файлы вне списка; legacy PNG не добавлять (minSdk 26);
  демоны/эмулятор не гасить до конца рабочего блока.

## Результат (2026-12-11, primary glm-5.4)

Что сделано:

- SVG → два vector-drawable 108×108. Background — диагональный градиент
  на весь слой. Foreground — весь рисунок одним масштабом **0.119** от
  холста 512×512 (центр холста → (54, 54)): дальняя точка — край значка
  Android, `(152·√2 + 64·0.94)·0.119 = 32.75dp < 33dp` (safe-зона ⌀66dp).
- Конвертация 1:1 в координатах SVG: `<rect rx>` → пути с дугами,
  `<circle>` → два полудуги, `transform` → `<group>` (pivot/scale/translate),
  `<radialGradient>`/`<linearGradient>` (objectBoundingBox) → `<gradient>`
  в пользовательских координатах.
- **Кольцо** — белый диск r=238 под градиентным диском r=226 (визуально =
  заливка r=232 + штрих 12), а не штрих у градиентного пути — см. урок.
- `mipmap-anydpi-v26/*` — background стал drawable; цвет `#7F5AB6` удалён.

**Урок (подводный камень).** Путь VectorDrawable, у которого градиентная
заливка **и** stroke: штрих рисуется градиентом заливки — кольцо
«исчезало». Причина в платформе: `FullPath::draw`
(`libs/hwui/VectorDrawable.cpp`, android-15) использует один `SkPaint` на
заливку и штрих, а в ветке «штрих цветом» шейдер заливки не сбрасывается.
Воспроизведено независимо на API 34 (Robolectric NATIVE) и API 35
(эмулятор). Первая версия (stroke 12 у градиентного круга) была поймана
`LauncherIconTest` до просмотра эмулятора (`white ring: expected #FFFFFF,
got #8557C4`). Правило: не совмещать в одном `<path>` градиент и stroke.

Тесты — `LauncherIconTest` (3, Robolectric `@GraphicsMode(NATIVE)`):

- проводка: `ApplicationInfo.icon` → `ic_launcher`; оба `mipmap` — корень
  `adaptive-icon` со слоями `ic_launcher_background`/`ic_launcher_foreground`;
  `getApplicationIcon` → `AdaptiveIconDrawable` (битый `pathData` падает тут);
- рендер слоёв (8 px/dp): 10 точечных проб плоских элементов в координатах
  SVG, 3 точки фона, 2 точки радиального градиента (блик слева сверху);
- safe-зона: дальняя непрозрачная точка ≤ 33dp от центра (факт 32.75dp).

Мутационный контроль: scale 0.14 → safe-зона red (38.5dp); удалён значок
Android → red; искажённая дуга головы → red (2 теста); исходная
stroke-версия кольца → red (естественный red→green). Снятый `Z` у замкнутой
из двух дуг окружности — эквивалентная мутация (форма та же), зелёный.

Visual sanity (emulator-5554, API 35, 1080×2400): app info, app drawer
light + dark (`uimode night`) — рисунок как в SVG, кольцо белое, ничего не
обрезано, в тёмной теме плитка читается за счёт кольца. Артефакты —
`build/visual-sanity/icon-t374/` (не коммитятся).

AC-самопроверка:

- AC-1 ✅ `every element of the source svg is rendered` + скриншоты.
- AC-2 ✅ `the artwork stays inside the 66dp safe zone` (32.75dp).
- AC-3 ✅ `both launcher icons are adaptive icons over the two vector layers`;
  `check.sh` SUCCESS; иконка в launcher/app info.
- AC-4 ⏳ ждёт dogfood владельца.

Проверки: `scripts/check.sh` — SUCCESS (cargo build/test, JVM, lint,
assembleDebug; `:app` JVM 1552/0 = 1549 + 3). Instrumented и Maestro —
честный SKIP: изменены только ресурсы иконки и добавлен JVM-тест, код и
экраны не тронуты. Ревью R-REVIEW-IND не запускалось (S-задача, только
ресурсы — по усмотрению primary).

Осознанные отличия от SVG: тёмная рамка вокруг кольца шире, чем в файле
(safe-zone), форму плитки задаёт launcher; monochrome-слой не добавлен
(lint `MonochromeLauncherIcon` — прежнее предупреждение, было и до T-374).

Деплой: код — `412fcd0` (сборка с чистого дерева, метка сборки в APK —
`412fcd0` без `+dirty`), `andromacs-app-debug-arm64-v8a.apk`, 49 554 944 Б,
sha256 `91c2bc6f4ac11cfe88299572508e1e46ca47f805ee0c9dd483a5d7e3af6de7bd`;
строка — в [реестре](../history/deployments.md). В сборку вошёл и код M86
(T-366…T-368, гейт T-369 ещё не шёл): прежний APK в папке был без occur-edit
apply. Деплойная сборка установлена на эмулятор и стартует (visual-sanity.sh).

## Точка возобновления

Задача закрыта, иконка T-374 заменена на вариант владельца icon3 —
[T-375](T-375-app-icon-v3-andromacs-label.md). Инфраструктура сохранена:
`LauncherIconTest` (пробы в координатах SVG, safe-зона), урок про stroke
поверх градиента — в HANDOFF. Деплой — строка в
[реестре](../history/deployments.md).

## История

| Дата | Что |
|---|---|
| 2026-12-11 | Создано (primary): команда владельца «измени иконку приложения на andromacs-icon2.svg» |
| 2026-12-11 | Реализовано (primary glm-5.4): 2 vector-слоя + `LauncherIconTest` (3), visual sanity, `check.sh` SUCCESS, код `412fcd0`, деплой — реестр. Круги: 1; правка внутри круга — урок платформы (stroke поверх градиента), пойман тестом |
| 2026-12-11 | AC-4 не подтверждён: владелец прислал новый вариант (`andromacs-icon3.svg` — робот со значком Emacs) и запросил имя с заглавной — [T-375](T-375-app-icon-v3-andromacs-label.md); иконка T-374 заменена |
