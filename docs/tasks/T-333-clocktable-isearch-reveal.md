# T-333: Clocktable — isearch: reveal текущего вхождения и адаптация под IME

- **ID:** T-333
- **Статус:** `done`
- **Milestone:** M81
- **Связь со спецификацией:** [S-052](../specs/S-052-clock-out-and-clocktable-find.md)
  FR-4 (isearch в *Clocktable*); [S-058](../specs/S-058-emacs-keys-all-modes.md)
  FR-5 (isearch на всех поверхностях — паритет reveal)
- **Обоснование выбора движка:** `не применимо` (UI-дефект Android-слоя)

## Контекст

Dogfood гейта M81 круг 2 ([T-331](T-331-m81-gate.md) § Dogfood п.3,
2026-12-08): владелец открыл isearch на `*Clocktable*` (`M-x` →
isearch-forward, поле запроса — экранная клавиатура поднялась) — текущее
вхождение осталось **за клавиатурой**, экран к нему не прокручивается
(«фокус не двигается под клавиатуру»). Журнал владельца: 8×
`ui.clocktable.key command=isearch-forward source=hardware`.

Факт по коду — reveal отсутствует вовсе, это единственная из пяти
read-only поверхностей T-329 без него и без IME-адаптации:

- `C-s`/`C-r`/`‹`/`›` меняют только `currentMatch`
  (`ClocktableScreen.kt:269–282`, `:481–501`); подсветка — SpanStyle в
  `buildAnnotatedString` (`:511–536`);
- `tableScroll` двигают только страницы `C-v`/`M-v` (T-311);
- `imePadding` в пакете `feature/clocktable` — ни одного использования.

Паритет (референсы для фикса):

- просмотр версии — reveal-эффект к текущему матчу:
  `FileVersionsScreen.kt:715–748` (`getLineForOffset` → `animateScrollTo`
  с зазором) + `imePadding` (`:791`);
- outline — `animateScrollToItem` + `imePadding` (`OutlineScreen.kt:1359`)
  + ступени viewport при IME (`:1672`);
- occur — `imePadding` (`OccurScreen.kt:546`) + комментарий про IME-ступени
  (`:293`).

## Описание работы

1. Reveal: при смене `currentMatch` (и при первом наборе — эффект уже
   сбрасывает индекс в 0) скроллить отчёт к строке текущего вхождения —
   паттерн `FileVersionsScreen.kt:715–748` **без зазора** (референс сам без
   него; 10%-зазор — паттерн LazyColumn-экранов, для единого Text
   осознанно не взят — см. историю круга 1), скролл мгновенный
   `scrollTo` (паритет find-scroll редактора).
2. `imePadding` на корне экрана `*Clocktable*` (паритет outline/occur/
   версия) — клавиатура не перекрывает отчёт.
3. Учесть ступени viewport при IME (класс T-262: `maxValue` дорастает на
   следующем measure — повтор эффекта по ключу, как в outline/occur).

## Acceptance criteria

- AC-1: `C-s` на `*Clocktable*` с уже открытой клавиатурой: текущее
  вхождение видно в видимой области — в т.ч. то, что было под клавиатурой.
- AC-2: `‹`/`›` и повторные `C-s`/`C-r` листают вхождения с reveal каждого.
- AC-3: экранная клавиатура не перекрывает отчёт (`imePadding`).
- AC-4: страницы `C-v`/`M-v` не пострадали; ручной скролл не сбивается
  reveal-эффектом.

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: STATE.md, BACKLOG.md, этот файл, CHANGELOG.md (заметное).
- Деплой владельцу — с dogfood-чек-листом (раздел «Dogfood», R-DEPLOY).
- Круги исполнения и модели зафиксированы в истории (R-MODEL).

## Dogfood-чек-лист

1. `M-x` → isearch-forward на `*Clocktable*` → набрать запрос: текущее
   вхождение видно, не прячется за клавиатуру.
2. Повторные `C-s` — каждое вхождение появляется в видимой области.
3. `C-v`/`M-v` — страницы как раньше; скролл пальцем не сбивается.
4. «Назад»/`C-g` — панель закрывается, поведение прежнее.

## Необходимые тесты

- Instrumented `ClocktableScreenTest`: открытие isearch по клавише →
  вхождение ниже первого экрана → scroll применён (значение `tableScroll`
  после reveal; учесть T-262-ступени — ждать measure, как в outline).
- Регресс: страницы `C-v`/`M-v` (существующие тесты) не падают.

## Риски

- Ступени viewport при IME (maxValue на следующем measure) → повтор
  эффекта по ключу viewport/maxValue (паттерн outline/occur, T-262).
- Широкая таблица с горизонтальным скроллом: reveal только по вертикали,
  горизонталь не трогать.

## Зависимости

- От: T-331 (dogfood-находка); блокирует закрытие M81 (по слову владельца).

## Оценка сложности

S (полдня)

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/clocktable/ClocktableScreen.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/clocktable/ClocktableScreenTest.kt`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-08 | Создано по dogfood T-331 п.3 (владелец: «фокус не двигается под клавиатуру»; журнал — 8× `isearch-forward` на clocktable). |
| 2026-12-08 | **Круг 1 реализован** (primary, glm-5.3): reveal-эффект к строке текущего вхождения (паттерн FileVersions 715–748, зазор — без него, скролл мгновенный `scrollTo` как в редакторе), `imePadding` на Scaffold, разметка отчёта сохраняется из `onTextLayout`; ключи эффекта viewport/maxValue — IME-ступени (T-262-класс). Тесты: `isearchReveal_scrollsToAMatchBelowTheFold` (вхождение на ~71-й строке из 82 — reveal прокручивает), `isearchReveal_cyclingKeepsEveryCurrentMatchVisible` (‹/› через край — доля скролла нормализуется по maxValue оси). Гейт круга: ClocktableScreenTest 17/17, EditorScreenTest 87/87 (с T-334-тестами) — 104/104 connected; check.sh SUCCESS; visual sanity light/dark — иерархии байт-в-байт как в круге 2 (imePadding без клавиатуры инертен). Круги: 1; glm-5.3#high. AC ждёт dogfood (чек-лист ниже — п.1–4). |
| 2026-12-08 | **Ревью круга 3** (R-REVIEW-IND, [отчёт](../reviews/T-333-T-334-round3-review.md)): 0 blocker / 1 major / 1 minor. D-2 (minor) — AC-4 в конфигурации «панель открыта + матч вне экрана» не покрыт → добавлен `isearchReveal_openPanel_manualScrollAndPages_notSnappedBack` (ручные свайпы к верху + C-v — reveal не перетягивает; регрессия: добавление `tableScroll.value` в ключи эффекта уронит тест) — зелёный. N-1 — формулировка «зазор ~10%» синхронизирована с реализацией (без зазора, паритет FileVersions). N-2 (устаревший `tableLayout` при re-run с открытой панелью) — паритетный наследственный паттерн, триггер редкий, оставлен наблюдением. Деплой разрешён ревью. |
| 2026-12-08 | **Закрыто по dogfood владельца** (сборка ee02cd1): «починилось» — исходный дефект (текущее вхождение за клавиатурой) подтверждён исправленным; AC-1…AC-4 покрыты тестами (reveal/cycling/AC-4) и ретестом. Круги: 1; glm-5.3#high. |
