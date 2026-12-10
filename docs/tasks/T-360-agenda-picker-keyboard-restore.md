# T-360: Повестка — клавиатура возвращается после planning-picker (S-062 dogfood)

- **ID:** T-360
- **Статус:** `done` (закрыт 2026-12-10: фикс `6bb03cb`, деплой `fa76846`;
  dogfood владельца — повтор п.1–7 — «все работает, закрывай задачу»)
- **Milestone / связь:** M84 / [S-062](../specs/S-062-agenda-keymap-parity.md) FR-1
  (дефект dogfood п.1, [T-357](T-357-m84-gate.md) § Dogfood)
- **Движок:** `не применимо` (UI-слой фокуса/IME, Org-семантика не меняется)

## Цель

Dogfood M84 п.1: после `s`/`d` → picker → OK/Отмена экранная клавиатура НЕ
возвращается (`mInputShown=false` навсегда; повторный тап по строке её тоже не
поднимает — тап ставит point, но не зовёт IME). Владелец остаётся без клавиатуры
до выхода/входа на экран. Решение владельца (2026-12-10): клавиатура скрыта на
время picker (Back-гейт T-328 цел), но надёжно возвращается после OK/Отмена.

Корень (воспроизведено на эмуляторе, сборка `133a642`): restore-ветка
`LaunchedEffect(dialogOpen)` делает ОДИН `showSoftInput` без ретрая; запрос
гоняется с возвратом фокуса окна picker (отдельное окно) и перепривязкой IME —
отклоняется, клавиатура остаётся скрытой.

## Файлы

- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaScreen.kt` —
  restore-ветка `LaunchedEffect(dialogOpen)` (единственная правка main-кода).
- `app/src/androidTest/java/com/example/andromacs/feature/agenda/AgendaScreenTest.kt`
  — регресс-тесты (OK и Отмена), helper `imeShown()`.
- Запрещено: `KeyHostView.kt`, `KeyHost.kt`, Back-диспетчер, другие поверхности,
  seed-фикстуры, wire-контракты/спеки.

## AC

- AC-1: после `s` → picker → OK экранная клавиатура показана (`mInputShown=true`);
  то же после `d` и после «Отмена». Back-гейт не сломан (первый Back при открытом
  picker закрывает picker, а не гасит клавиатуру — поведение dialogOpen-ветки не
  меняется).
- AC-2: регресс-тесты красные ДО фикса, зелёные ПОСЛЕ (мутационный контроль).
- AC-3: существующие focus/IME-тесты повестки зелёные
  (`AgendaFocusRestorationTest`, `AgendaScreenTest`, `AgendaCursorFocusTest`);
  Maestro 81 (s/d) + 00 точечно зелёные.

## Проверки

```bash
. scripts/env.sh
# JVM затронутого модуля (UI-поведение — instrumented, JVM smoke):
./gradlew :app:testDebugUnitTest
# instrumented затронутые классы (R-INSTR), эмулятор scripts/avd.sh start:
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.agenda.AgendaScreenTest,com.example.andromacs.feature.agenda.AgendaFocusRestorationTest,com.example.andromacs.feature.agenda.AgendaCursorFocusTest
# Maestro точечно (R-RERUN, 00 обязателен):
.maestro/run.sh --only 00,81 --device emulator-5554
```

- НЕ запускать полный connected/Maestro (это гейт пакета, не S-фикс).
- Visual sanity: поведение IME, не layout — артефакты light/dark повестки по
  `scripts/visual-sanity.sh` (подтвердить отсутствие визуального регресса).

## Dogfood

- Для деплоя владельцу (R-DEPLOY): повтор п.1 [T-357](T-357-m84-gate.md) +
  регресс п.2–7.
1. Повестка: тап по строке → `s` → picker → OK → дата записана, повестка
   обновилась, **экранная клавиатура снова видима** (можно сразу набрать `d`/`t`
   без повторного тапа).
2. То же клавишей `d` → DEADLINE → OK → клавиатура видима.
3. `s` → «Отмена» → файл/повестка не изменились, клавиатура видима.
4. `RET` / `C-u RET` — открытие / сужение как раньше (п.4 T-357).
5. M-x `org-agenda-schedule`/`deadline`/`open` — сразу на point (п.5 T-357).
6. M-x старый `org-schedule` — баннер «тапните строку» → тап → picker (п.6 T-357).
7. При открытом picker первый «Назад» закрывает picker (Back-гейт не сломан).

## Запреты

- Не трогать файлы вне списка; не менять dialogOpen-ветку (hide/clearFocus при
  открытии) — Back-гейт T-328 санкционирован.
- Не менять seed-фикстуры и count-ожидания флоу.
- Не рефакторить соседний код «заодно» (R-DISCIPLINE).

## Точка возобновления

Фикс закоммичен (`6bb03cb` код + `fa76846` docs), деплой `fa76846`
(sha256 d42bd9558a195ac7…, 49 828 993 Б) в папке тестирования — [реестр](../history/deployments.md).
Ревью R-REVIEW-IND 0/0/2, minor закрыты. Все проверки зелёные (connected 136/0,
Maestro 00,81 2/2, check.sh SUCCESS, visual PASS, эмпирически adb mInputShown=true
после OK / Back закрывает picker). Ждём dogfood владельца: повтор п.1
[T-357](T-357-m84-gate.md) (§ Dogfood выше) + регресс п.2–7. «принимаю» →
закрыть T-360 и M84 (обновить STATE/BACKLOG/архив M84, R-DEBT=0); жалобы →
новый дефект-круг. Отложенные решения владельца (occur-edit-спека, OQ-S062-2,
m-1/m-2(б)/T-2 ревью M84) — без изменений.

## История

| Дата | Что |
|---|---|
| 2026-12-10 | Создано по dogfood M84 п.1 (T-357). Корень воспроизведён на эмуляторе. Круги: 0. |
| 2026-12-10 | Круг 1 (qwen4-max): фикс restore-ветки (wantsSoftInput до requestFocus + ретраи по результату). Мутационный контроль red→green (2 теста). Проверки: connected 3 класса 135/0 (2 м 10 с); check.sh SUCCESS (1 м 08 с); Maestro 00,81 2/2 (1 м 13 с); visual light/dark PASS; эмпирически adb: mInputShown=true после OK, первый Back закрывает picker (Back-гейт цел). |
| 2026-12-10 | Ревью R-REVIEW-IND **0/0/2** ([отчёт](../reviews/T-360-agenda-picker-keyboard-restore-review.md)): корень устранён, Back-гейт/T-292/смежные пути целы, запреты соблюдены; верификация ревьюера аналитическая (shell ограничен) — AC-2/AC-3 закрыты прогоном primary. Круг 2 (qwen4-max): m-1 — добавлен `d`-тест `deadline_keyD_keyboardReturnsAfterPickerConfirm`; m-2 — первый showKeyboard обёрнут в runCatching симметрично ретраям. Перепрогон: connected 3 класса **136/0** (2 м 23 с); check.sh SUCCESS; Maestro 00,81 2/2. |
| 2026-12-10 | Деплой `fa76846` (реестр). Dogfood владельца: п.5/6 уточнены (запуск из повестки, различать org-agenda-schedule/org-schedule по описанию палитры; перепроверено primary на эмуляторе — оба работают). Владелец: «все работает, закрывай задачу» → **T-360 закрыт**, M84 закрыт (R-DEBT=0). Круги: 2 (qwen4-max); причин доп. кругов нет (круг 2 — minor ревью). |