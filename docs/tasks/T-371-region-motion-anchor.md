# T-371: выделения с клавиатуры — курсор застревает с mark (C-SPC → C-f/C-n)

- **ID:** T-371
- **Статус:** `done` (2026-12-10, 1 круг; дефект dogfood владельца на сборке
  `eb7fe78`; ревью пакета M85 — T-365)
- **Milestone:** M85 (дефект dogfood, паттерн T-360)
- **Связь со спецификацией:** [S-059](../specs/S-059-mark-copy-yank.md)
  FR-2/FR-3 (mark/регион, движения расширяют регион);
  [S-047](../specs/S-047-emacs-cursor-keys.md) FR-1 (движения);
  [S-029](../specs/S-029-windowed-editor.md)/ADR-0020 (оконный путь)
- **Обоснование выбора движка:** `не применимо` — синхронизация поля/VM
  редактора; Org-семантика не затрагивается (R-ENGINE).

## Контекст

Журнал владельца: команды `forward-char`/`next-line` (source=hardware)
журналируются, но курсор не идёт дальше первого шага при активном mark;
регион в оконном режиме не отображается вовсе. Репродьюсеры
(`EditorRegionMotionTest`, 6 кейсов: whole-file/оконный × быстрые/медленные
нажатия × C-f/C-n) подтвердили ДВА дефекта:

- **D-A (оконный + mark):** `EditorViewModel.publishPoint` публиковал
  `publishRegion(mark, target)` и СЛЕДОМ `publishSelection(target, target)` —
  StateFlow сливает значения, экран видел только collapsed-запрос → регион
  не отображался (курсор при этом шёл).
- **D-B (якорь движений):** `absoluteCursorOffset()` и визуальная ветка
  C-n/C-p брали `fieldValue.selection.start` — с активным mark поле держит
  РЕГИОН, и start = сторона MARK → каждое движение считалось от mark
  (target = mark+1) → курсор «застревал» на первом шаге; C-n/C-p — тот же
  якорь. Медленные нажатия воспроизводили стабильно; быстрые — через
  чередование collapsed/region и эхо IME (третий фактор, D-C ниже).
- **D-C (эхо IME):** один stale-слот `imeStaleSelection` не покрывал поздние
  эхо промежуточных программных выборок (collapsed/region чередуются) →
  эхо применялось как пользовательская выборка и откатывало курсор.

## Описание работы

1. VM `publishPoint` (оконный путь): при mark — только `publishRegion`,
   collapsed-запрос лишь без mark (D-A).
2. Экран `absoluteCursorOffset()`: сторона курсора выводится из `markState`
   (mark + сортированный регион): `mark == start → endExclusive`, иначе
   `start`; визуальная ветка C-n/C-p якорится тем же offset'ом (D-B).
3. Экран echo-guard: очередь `imeEchoSelections` (≤16) вместо одного
   stale-слота; каждая программная выборка поля (`issueFieldSelection`,
   синк-эффекты) кладёт старую+новую; эхо = совпадение с любой (+1-вариант);
   очередь чистится при смене текста (D-C).

## Acceptance criteria

- AC-1: `EditorRegionMotionTest` 6/6 (whole-file/оконный, быстрые/медленные
  C-f/C-n с mark): регион расширяется до [mark, point], курсор идёт.
- AC-2: регресс editor-классов (mark/kill-ring/mc/windowed/mx/find) зелёный
  без правок ожиданий; JVM editor + check.sh зелёные.
- AC-3: Maestro точечный (00,50,97,90 — оконный large-edit) PASS.
- AC-4: мутационный контроль: откат фикса D-A → оконные кейсы red; откат
  фикса D-B → медленные кейсы red.

## Definition of done

AC выполнены; docs обновлены; коммит Conventional; деплой итерационный
(владелец перепроверяет выделения); ревью пакета M85 (T-365) включает диапазон.

## Dogfood-чек-лист

Перепроверка владельцем на новом APK:
1. `C-SPC` → `C-f`×N — курсор идёт на каждый шаг, регион растёт от mark.
2. `C-SPC` → `C-n`×N — то же по строкам (в т.ч. быстрый темп).
3. Большой файл (>150 КиБ):.region виден и растёт при движениях с mark.
4. `C-S-c C-S-c` по региону, набранному клавишами → курсоры на строках
   (п.1 чек-листа T-365 клавиатурным путём).

## Необходимые тесты

- instrumented `EditorRegionMotionTest` (новый, 6 репродьюсеров);
- регресс: EditorKeysTest/EditorMarkKillRingTest/EditorMultiCursorTest/
  EditorMultiCursorWindowedTest/EditorWindowedNarrowedTest/EditorMxCommandsTest/
  EditorFindReplaceTest/EditorScreenStateTest;
- JVM `:app` editor-пакет; Maestro 00,50,97,90.

## Риски

- Очередь эхо может поглотить редкий пользовательский тап, совпавший с
  недавней программной выборкой (та же выборка — no-op, безопасно).
- Сторона курсора из markState: при рассинхроне кадра markState отстаёт на
  команду — движения последовательны на main, синхронно (урок T-353).

## Зависимости

- От: dogfood M85 (сборка eb7fe78); на: закрытие M85 (T-365).

## Оценка сложности

M (1 день)

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/editor/EditorViewModel.kt`
- `app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/editor/EditorRegionMotionTest.kt` (новый)

## Результат (2026-12-10, круг 1)

- Фиксы D-A/D-B/D-C (см. контекст); репродьюсеры `EditorRegionMotionTest`
  **6/6** (whole-file/оконный × быстрые/медленные × C-f/C-n с mark).
- Регресс: connected 9 editor-классов **110/110** без правок ожиданий;
  JVM `:app` editor-пакет green; check.sh SUCCESS.
- **Мутационный контроль (2 мутации, red→green):** D-A (collapsed-запрос
  поверх region) → 3 оконных кейса red; D-B (якорь от selection.start) →
  2 медленных кейса red (симптом владельца). Восстановлено, 6/6 green.
- Maestro 00,50,97,90 — **4/4 PASS**, check-90 FAIL=0 (оконный large-edit).
- Деплой итерационный — реестр деплоев; перепроверка владельцем по
  чек-листу выше.

## Точка возобновления

Задача закрыта 2026-12-10 (круг 1, `19d2a38`, деплой `862c265`).
**Подтверждена владельцем 2026-12-10 («дефект t-371 исправлен»)**.
Перепроверки п.3/п.7 M85 — в новой сессии; закрытие M85 — T-365 после них.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-10 | Создан по дефекту dogfood владельца (журнал eb7fe78); репродьюсеры 6 кейсов подтвердили D-A/D-B/D-C |
| 2026-12-10 | Круг 1 (primary, qwen4-max): фиксы D-A (publishPoint), D-B (якорь курсора), D-C (очередь эхо); репродьюсеры 6/6; регресс 110/110; мутации 2/2 red→green; Maestro 00/50/97/90 PASS; коммит `19d2a38`; статус done |