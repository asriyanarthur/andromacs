# T-329: Пять read-only поверхностей на KeyHostView (атомарные миграции)

- **ID:** T-329
- **Статус:** `done` (2026-12-08 — закрыт вместе с M81: dogfood п.3 «ок» по
  поверхностям + T-333 (isearch clocktable «починилось»), ревью 0/0)
- **Milestone:** M81
- **Связь со спецификацией:** [S-060](../specs/S-060-unified-input-layer.md)
  FR-8/FR-10, S-058
- **Движок:** `нативно`

## Цель

Outline, `*Occur*`, `*Clocktable*`, результаты поиска и просмотр версии
переходят с `EmacsKeyboardHost` на `KeyHostView` — по одному атомарному
коммиту на поверхность; после последней — удаление `EmacsKeyboardHost.kt`
и `EmacsScreenKey.kt`. OQ-055 закрывается полностью: репро d10 ревью
(`KeysReviewReproTest`) снимается с `@Ignore` и становится зелёным.

## Файлы (по поверхностям)

- `feature/outline/OutlineScreen.kt` (хост ~:1164),
  `feature/occur/OccurScreen.kt` (~:381), `feature/clocktable/ClocktableScreen.kt`
  (~:247), `feature/search/SearchScreen.kt` (~:173),
  `feature/versions/FileVersionsScreen.kt` (~:644) — `emacsHost` →
  `KeyHost` (T-327), биндинги Keymap своих режимов; теги `emacs-ime-field`
  умирают вместе с полями;
- `ui/keys/EmacsKeyboardHost.kt`, `ui/keys/EmacsScreenKey.kt` — удаляются
  финальным коммитом (grep: потребителей нет);
- `ui/keys/MetaPrefix.kt` — остаётся, если Keymap не поглощает его логику
  (решить при реализации; семантика T-313 сохраняется);
- тесты: `OutlineScreenTest.kt`, `OccurScreenTest.kt`,
  `ClocktableScreenTest.kt`, `SearchScreenTest.kt`,
  `VersionViewScreenTest.kt`, `feature/review/KeysReviewReproTest.kt` —
  миграция на `performKeyInput`; `d10_*` снять с `@Ignore`;
- Запрещённые к правке: панели «Найти» (поля — обычные TextField, FR-6),
  save-pipeline, `MxCommands`/`MxCommand` (составы режимов не меняются).

## Контракт

1. Порядок миграции: outline → occur → clocktable → поиск → версия;
   каждый шаг — атомарный коммит «KeyHostView + удаление поля/эффектов/
   таблицы поверхности + её тесты»; финальный коммит — удаление хоста.
2. Состав команд каждой поверхности не уже текущего (S-058): `C-v`/`M-v`,
   `C-s`/`C-r`/`C-g`, `M-x`, `M-s o` (outline/версия), движения списков
   (T-315 ч.1), point/mark версии (T-316).
3. Клавиатура — по тапу (P-003); фокус KeyHostView на входе без `show()`;
   `C-s`/`C-r`/`C-g` при фокусе в поле панели — форвардер (FR-6, S-058
   FR-7).
4. Back-гейт instrumented на КАЖДУЮ поверхность: панель закрывается первым
   Back, фокус жив, повторный — диспетчер.
5. Провал Back-гейта на поверхности (OQ-S060-2): поверхность остаётся на
   текущем хосте (решение владельца), остальные продолжают миграцию.

## AC

- AC-1: все пять поверхностей работают через Keymap; состав команд не уже
  текущего; `emacs-ime-field` в кодовой базе нет (grep).
- AC-2: клавиши на входе без тапа (д10-сценарий ревью): `KeysReviewReproTest`
  `d10_*` без `@Ignore`, зелёные.
- AC-3: Back-гейты пяти поверхностей зелёные (или зафиксированный провал
  → OQ-S060-2 и поверхность на старом хосте — решение владельца).
- AC-4: `EmacsKeyboardHost.kt`/`EmacsScreenKey.kt` удалены (или указано,
  какие поверхности остались на них и почему); JVM `:app` и затронутые
  instrumented зелёные; visual sanity.

## Проверки

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest          # зелёный (1266/0; EmacsScreenKeyTest удалён с классом)
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=<FQCN шага>   # все семь классов зелёные
grep -rn "emacs-ime-field\|EmacsKeyboardHost" app/src/main   # кодовых ссылок нет (упоминания в комментариях S-060 — осознанный остаток)
scripts/visual-sanity.sh                  # артефакты сняты
```

## Dogfood

Сводный чек-лист T-331 (пять поверхностей) — рабочая версия для сборки T-329:

1. Структура (outline): вход без тапа → `C-v` листает страницы; `C-s`
   открывает «Найти», повторный `C-s` — следующий матч; `C-g` закрывает
   панель, второй `C-g` гасит клавиатуру; `M-s o` открывает occur.
2. `*Occur*`: `C-v`/`M-v` листают матчи; тап по матчу → редактор открывается
   БЕЗ всплывающей клавиатуры, первый «Назад» возвращает к списку матчей.
3. `*Clocktable*`: `C-s` открывает панель поиска отчёта, набор сразу в поле;
   `C-v` листает отчёт.
4. Поиск: `C-s` — фокус в поле запроса; `C-v` в поле — системная вставка,
   вне поля — страница результатов; `C-g` гасит клавиатуру.
5. Версия: `C-SPC`, `M-f`, `M-w` — регион копируется как раньше; тап по
   снимку поднимает клавиатуру; первый `C-g` снимает регион, второй гасит
   клавиатуру.
6. Палитра M-x на любой из пяти: первый «Назад» закрывает палитру (не
   клавиатуру), фокус возвращается, клавиши продолжают работать без тапа.

## Запреты

- Не менять составы палитр M-x и поведение панелей.
- Атомарность: никакого сосуществования двух хостов на поверхности.

## История

| Дата | Что |
|---|---|
| 2026-12-07 | Создано по S-060 (P-006 фаза A, R-TASK). Разведка: пять инстансов `rememberEmacsKeyboardHost` + тег `emacs-ime-field` в `EmacsKeyboardHost.kt:254`. |
| 2026-12-07 | Круг 1 в работе (прерван по окончании сессии, точка возобновления — [HANDOFF](../HANDOFF.md)): общие хелперы `KeyHostController.showKeyboardFromTap`/`hideKeyboard` + `Modifier.panelKeysForward` (в `KeyHost.kt`, НЕ в коммите); **outline мигрирован и компилируется** (`OutlineScreen.kt`, НЕ в коммите): `rememberEmacsKeyboardHost` → `KeyHostController` + `outlineKeymap(occurAvailable)` (M-s поглощается без occur), `rootModifier` → `panelKeysForward`, `imeField()` → `KeyHost`, тап-список → `showKeyboardFromTap`. Осталось: миграция `OutlineScreenTest` (`focusScreenKeys` → удалить, `pressScreenKey` → `performKeyInput(KeyCode…)`), d10-репро снять с `@Ignore`, прогон, атомарный коммит; затем occur/clocktable/search/version по шаблону. |
| 2026-12-07 | Круг 1 завершён (коммит T-329, модель primary glm-5.3). Все пять поверхностей мигрированы, `EmacsKeyboardHost.kt`/`EmacsScreenKey.kt` (и JVM `EmacsScreenKeyTest`) удалены; `MetaPrefix.kt` остался (редактор, до T-330). Отклонение от «атомарно per-surface»: один коммит — `KeyHost.k` общие хелперы и `KeysReviewReproTest.kt` (d-тесты всех пяти поверхностей + осадок T-328: повестка в том же файле не мигрировала на хук — `RequestFocus` на не-focusable-корне, 6 тестов красные; промежуточные per-surface состояния оставляли бы красные деревья). **Два скрытых дефекта найдено и закрыто**: (1) утилизация сфокусированного KeyHostView при навигации передаёт Android-фокус корню → Compose выдаёт initial focus полю редактора → IME всплывает сам, первый Back съедается (ImeTracker `HIDE_SOFT_INPUT_BY_BACK_KEY`; фикс — `releaseFocusForNavigation()` в навигационных колбэках occur→матч и outline→✎); (2) хук инъекции шёл с instr-потока — команды поверхностей трогают View (`FocusRequester`) — `CalledFromWrongThreadException` (фикс — хук дожидается main, как настоящие события). Тестовая калибровка: ассерт страниц outline «>50» был под IME-сжатый viewport тапа — перекалиброван (конец = total−visible). Гейт: unit `:app` 1266/0 (EmacsScreenKeyTest удалён с классом), `:core:keys`/`:core:editor` зелёные; instrumented 183/183: KeyHost 10, Outline 81, Occur 36, Clocktable 15, Search 10, Version 12 (+1 новый фокус-гейт панели), KeysReviewRepro 19 (d10 без `@Ignore` — OQ-055 закрыт); visual sanity снят (PNG-инспекция недоступна модели сессии — bounds/иерархия в границах, визуальная дельта задачи нулевая по конструкции: невидимый 1 dp узел вместо невидимого 1 dp поля). AC: AC-1 (состав команд не уже, `emacs-ime-field` grep пуст), AC-2 (d10 зелёный), AC-3 (Back-гейты: nav-связанные — outline/occur systemBack-тесты зелёные; View не потребляет Back — KeyHostTest; mx-sheet удерживает фокус-гигиену — occurAltX; фокус-гейт версии — новый тест), AC-4 (хост/таблица удалены, grep потребителей пуст). Круги: 1. |