# Независимое ревью M81 — единый слой ввода S-060 (T-329 + T-330)

- **Дата:** 2026-12-07
- **Ревьюер:** независимый, свежий контекст (R-REVIEW-IND, docs/15-agent-workflow.md)
- **Диапазон:** `git diff 4101888..HEAD` — код T-329 (пять read-only поверхностей)
  + T-330 (редактор-адаптер). Коммиты кода: `670e677` (T-329), `24b22de` (T-330).
  T-328 (повестка) — предыдущий, dogfood-подтверждён владельцем; в диапазон не
  входит, читался только как контекст.
- **Вход (только это):**
  - спека `docs/specs/S-060-unified-input-layer.md` (accepted; FR-1…FR-11,
    AC-1…AC-6, edge cases §8);
  - контракты `docs/tasks/T-325…T-330` (T-327/T-329/T-330 — основные);
  - diff диапазона + текущее состояние файлов `ui/keys/`, `feature/editor/`,
    пяти экранов; `core/keys/` и старый код (`git show 4101888:…`) — как контекст
    для паритета.
  - История реализации и объяснения автора НЕ запрашивались; утверждения из
    task-истории проверялись по коду/diff, не принимались на веру.
- **Ограничения прогона:** JVM-тесты (`./gradlew`) — **запуск запрещён**
  сессии ревьюера (permission denied), НЕ прогонял. Instrumented — эмулятор занят,
  НЕ запускал (по условию задачи). Visual/perf/Maestro — не проверял. Отчёт —
  статический анализ diff + контекста.

## Итоговая оценка

Кодовых **blocker — 0**, **major — 0**. Пакет реализует FR-1…FR-11 в объёме
T-329/T-330; запрещённые зоны T-330 (`imeStaleSelection`/эхо-защиты, оконный
рендер ADR-0020, `core/editor/*`, save-pipeline, `MxCommands`, панели «Найти»,
Back-диспетчер) в diff **не тронуты** (проверено `git diff --stat` по путям —
пусто). Состав команд не сужен на уровне команд (паритет со старыми таблицами
`EmacsKey`/`EmacsScreenKey` подтверждён покадрово). Compose-дисциплина
(hoisting через `rememberUpdatedState`+`SideEffect`, фокус-гигиена
`releaseFocusForNavigation`/`onDispose`/`onRelease`) соблюдена. Находки —
minor и наблюдения; ни одна не блокирует закрытие M81 по коду. Закрытие M81
остаётся за гейтом T-331 (dogfood AC-6, instrumented Back-/фокус-гейты,
visual/perf/Maestro), который в этом ревью не прогонялся.

---

## Находки

### D-1 — minor — `outlineKeymap` в `remember` без ключа (латентное устаревание)

- **Файл:** `app/src/main/java/com/example/andromacs/feature/outline/OutlineScreen.kt:1173`
- **Описание:** `val outlineKm = remember { outlineKeymap(onOccur != null) }` —
  `remember` без ключа. Если nullность `onOccur` меняется за время композиции
  экрана, карта не пересобирается: доступность префикса `M-s` «замораживается»
  на первом значении. Редактор сделан корректно —
  `EditorScreen.kt:1257` `remember(onOccur != null) { editorKeymap(...) }` — и
  `SideEffect` обновляет `controller.keymap`. Outline — нет (R-DISCIPLINE:
  устаревшее замыкание/несоответствие ключа remember входам).
  **Триггеримость в проде:** сейчас НЕ триггерится — `AppRoot.kt:1213` передаёт
  `occurController = outlineOccurController` безусловно (`remember { OccurController() }`,
  всегда non-null), поэтому `onOccur != null` стабильно true. Дефект латентный:
  он «выстрелит», если wiring станет условным (как подразумевает комментарий
  «без буфера (onOccur == null)»), либо в тестовом harness с переменным `onOccur`.
- **Репродюсер (тест-сценарий):** harness, рекомпозирующий `OutlineScreen` с
  `onOccur = null` → затем non-null (без пересоздания экрана):
  1. `setContent { OutlineScreen(onOccur = null, …) }`; `performKeyInput(KeyCode.S, alt=true)`;
     `performKeyInput(KeyCode.O)` → occur НЕ открывается (M-s поглощён).
  2. Рекомпозиция с `onOccur = { occurs++ }` (тот же инстанс экрана).
  3. `performKeyInput(KeyCode.S, alt=true)`; `performKeyInput(KeyCode.O)`.
     **Ожидание:** occur открывается. **Факт:** `outlineKm` остался
     `outlineKeymap(false)` → `M-s` Absorb → occur не открывается.
  Для редактора аналогичный сценарий зелёный (ключed remember).
- **Фикс:** `remember(onOccur != null) { outlineKeymap(onOccur != null) }`
  (паритет с редактором). Либо передавать `keymap` в `KeyHost` вычисляемым
  от `onOccur != null` и полагаться на `SideEffect`-обновление контроллера.

### D-2 — minor — журнал версии пишет инертные команды на пустом снимке

- **Файл:** `app/src/main/java/com/example/andromacs/feature/versions/FileVersionsScreen.kt:562`
  (`onHostCommand`), guard `:598` `if (text.isEmpty()) return`; журнал —
  `KeyHost.kt:138-141` (`inject` пишет `journal(...)` ДО `onCommand`).
- **Описание:** контроллер версий журналирует `ui.version.key command=<name>`
  сразу при резолве Command, до диспетчера. На пустом снимке (`text.isEmpty()`)
  клавиши снимка (движение/mark/копия) инертны — `onHostCommand` делает early
  return, но запись в журнал уже произошла. Старый `runVersionKey` возвращал
  `false` при `text.isEmpty()` → хост НЕ журналировал (`consumed=false`).
  Дрейф верности журнала FR-9 на edge-case «пустой буфер» (спека §8: «команды
  инертны, без ошибок»). Формат журнала прежний; расхождение — только семантика
  «журналируется исполненное». Затрагивает ТОЛЬКО версию на пустом тексте
  (у остальных поверхностей old handler возвращал true → журнал был и прежде).
- **Репродюсер:** `setVersion("")` (пустой снимок) →
  `performKeyInput(KeyCode.F, ctrl = true)` → `composeRule.waitForIdle()`.
  **Ожидание (паритет старого):** в `AppLog` НЕТ `ui.version.key command=forward-char`
  (курсор не двигался, команда инертна). **Факт:** запись есть.
  Assert: снять лог `EventLog`, проверить отсутствие `ui.version.key` при
  пустом `text` и неизменном `selection()`.
- **Фикс:** либо (a) перенести журнал версии в обработчик (как у редактора
  `journalCommands=false` + журнал по факту исполнения), либо (b) в `onHostCommand`
  версии гасить журнал для инертных случаев. Минимально — (a): передать
  `journalCommands=false` в `KeyHost` версии и писать `ui.version.key` в
  `onHostCommand` после успешного действия (паритет старого `journal(...)`).

### D-3 — minor — тест-хук `performKeyInput` глотает исключения и возвращает true при таймауте

- **Файл:** `app/src/main/java/com/example/andromacs/ui/keys/KeyHost.kt:69-86`
- **Описание:** вне main-потока хук постит `runCatching { host.inject(input) }`
  и `done.await(5, SECONDS)`, затем безусловно `return true`. Исключение внутри
  `inject` (например, падение обработчика команды) проглатывается; таймаут
  latch тоже даёт `true`. FR-11 делает этот хук единственным путём инъекции —
  false-green риск для instrumented. **Практический impact низкий:** мигрированные
  тесты ассертят наблюдаемый результат (текст/фокус/панель) ПОСЛЕ инъекции, а не
  только return-значение, поэтому проглоченное падение всё равно уронит ассерт.
  Но хук, сообщающий «успех» при падении/таймауте, — хрупкость тест-инфраструктуры.
- **Репродюсер:** инструментальный тест, где обработчик команды кидает
  (например, подсунуть `onCommand`, бросающий IllegalStateException), вызвать
  `KeyHostRegistry.performKeyInput(...)` с instr-потока. **Ожидание:** хук
  сигнализирует провал (false/исключение). **Факт:** `return true`, падение
  скрыто `runCatching`.
- **Фикс:** не глотать исключение — пробрасывать из posted-runnable (например,
  сохранять throwable и rethrow после latch) либо возвращать false при
  таймауте/ошибке; `check(injected)` в хелпере уже есть, но `injected` всегда true.

### D-4 — minor — мёртвые тест-хелперы и остаток `emacs-ime-field` в тестах

- **Файлы:** `app/src/androidTest/java/com/example/andromacs/ui/keys/ScreenKeyTestSupport.kt:24-50`
  (`pressScreenKey`/`focusScreenKeys` — вызывающих нет);
  `app/src/androidTest/java/com/example/andromacs/feature/review/KeysReviewReproTest.kt:833-836`
  (`typeIntoFocusedField`, ветка `imeFocused` по тегу `emacs-ime-field`).
- **Описание:** T-327 контракт — старые хелперы «умрут с T-329»; T-329 AC-1 —
  «`emacs-ime-field` в кодовой базе нет (grep)». В `app/src/main` grep чист
  (только комментарии S-060 — осознанный остаток), но в тестах тег и хелперы
  остались. Ветка `imeFocused` безвредна: `focused("emacs-ime-field")` возвращает
  false (узла нет, `KeysReviewReproTest.kt:181-186`), управление уходит в
  `else → inputTag`. Мёртвый код/несоответствие контракту чистоты.
- **Репродюсер:** `grep -rn "emacs-ime-field\|pressScreenKey\|focusScreenKeys" app/src/androidTest`
  → ожидаемо пусто после T-329, фактически 3+ совпадения. Вызывающих
  `pressScreenKey`/`focusScreenKeys` нет (grep по `app/src` — только определения).
- **Фикс:** удалить `pressScreenKey`/`focusScreenKeys` из ScreenKeyTestSupport;
  в `typeIntoFocusedField` убрать ветку `imeFocused` (оставить `findFocused`/`else`).

### D-5 — minor (наблюдение, паритет) — `panelKeysForward` ярлычит source=hardware для IME-происхождения

- **Файл:** `app/src/main/java/com/example/andromacs/ui/keys/KeyHost.kt:234-254`
- **Описание:** форвардер экранных `C-s/C-r/C-g` из поля панели инъектит
  `KeyInput.key(...)` с source по умолчанию `HARDWARE`. Хорда экранной клавиатуры,
  пересланная из поля панели, журналируется `source=hardware`, тогда как та же
  хорда через `KeyHostView.sendKeyEvent` — `source=ime` (FR-9 «по источнику»).
  **Это паритет старого `EmacsKeyboardHost.rootModifier`** (old-host.kt:224 тоже
  хардкодил `"hardware"` для всех Compose key-событий) — НЕ регресс этого пакета,
  унаследованная неоднозначность. Compose `KeyEvent` не различает hardware/IME
  происхождение без `nativeKeyEvent.source`-анализа.
- **Репродюсер:** открыть панель «Найти» на outline, фокус в поле; подать
  экранную `Ctrl+s` (IME sendKeyEvent) → журнал `ui.outline.key command=isearch-forward
  source=hardware` (хотя источник IME). Сравнить с той же хордой при фокусе хоста
  (`KeyHostView.sendKeyEvent` → `source=ime`).
- **Фикс (не blocking, опционально):** различать происхождение по
  `event.nativeKeyEvent` (source/flags) в форвардере, либо принять как унаследованный
  паритет и зафиксировать в спеке FR-9, что Compose-путь панели = hardware.

### D-6 — minor (наблюдение, документировано) — точные аккорды сужают псевдонимы

- **Файлы:** `EditorKeys.kt` (MOTION_CHORDS), `EditorScreen.kt:2431` (`injectHardwareKey`),
  `Keymap.kt:108-119` (`chordFor`).
- **Описание:** модель FR-5 «Shift — часть аккорда, точные аккорды»:
  `C-S-f`/`C-M-f` больше не псевдонимы `C-f`; `Meta` ≠ `Alt`; коммит не несёт
  Shift-аккорд (`M-<` только key-событием); коммиты `<`/`>`/`@` раскладкой не
  переводятся (`Layouts.keyFor` — только буквы/цифры/пробел/enter). Старый
  `EmacsKey.forChar` давал Ctrl-приоритет и маппил `'<'/'>'/'@'`. **Состав КОМАНД
  не сужен** (все команды привязаны к своим точным аккордам); убраны лишь
  псевдонимные хорды. Изменение документировано в T-330 истории как
  спека-консистентное (FR-4/FR-5), паритет мигрированных поверхностей T-328/T-329.
  AC-4 «состав команд не сужается» выполняется на уровне команд.
- **Репродюсер (подтвердить на dogfood AC-6):** аппаратная `Ctrl+Shift+F` в
  редакторе → прежде forward-char, теперь Unbound (не команда, проходит в поле).
  `M-F` (Alt+Shift+F) → прежде forward-word (alt-ветка игнорировала shift), теперь
  Unbound. Коммит `@` с Ctrl на версии → прежде set-mark, теперь Unbound
  (реальный `C-@` — физическая `2`, привязана).
- **Фикс:** не требуется (спека-консистентно). Подтвердить на dogfood AC-6
  (Unexpected Keyboard латиница+ЙЦУКЕН, аппаратная), что удаление псевдонимов не
  ломает привычные сценарии владельца.

### D-7 — minor (процесс, документировано) — отклонение от атомарности per-surface (FR-8)

- **Коммит:** `670e677` (T-329) — один коммит на все пять поверхностей.
- **Описание:** спека FR-8 и контракт T-329 §Контракт п.1 требуют «один атомарный
  коммит на поверхность» (outline→occur→clocktable→search→version) + Back-гейт
  instrumented на каждую. Фактически T-329 landed одним коммитом. Отклонение
  документировано и обосновано в T-329 истории (промежуточные per-surface
  состояния оставляли бы красные деревья; общие хелперы `KeyHost.kt` и
  `KeysReviewReproTest.kt` затрагивают все поверхности сразу). **Функциональный
  результат FR-8 достигнут:** сосуществования двух хостов на поверхности нет,
  `EmacsKeyboardHost.kt`/`EmacsScreenKey.kt` удалены, grep потребителей в
  `app/src/main` пуст. Нарушена гранулярность коммитов (бисектабельность/изоляция
  Back-гейта), не атомарность удаления.
- **Репродюсер:** `git log --oneline 4101888..HEAD -- app/src/main/.../feature/{outline,occur,clocktable,search,versions}`
  → один коммит `670e677` вместо пяти.
- **Фикс:** не требуется для кода; зафиксировать отклонение как принятое владельцем
  (оно уже в истории). На будущее — per-surface коммиты, если красные промежуточные
  деревья решаемы (например, временный адаптер). Back-гейты пяти поверхностей
  подтвердить на T-331 (instrumented).

### D-8 — minor (наблюдение, спека-принято/паритет) — ЙЦУКЕН-хорды в редакторе деградируют до вставки

- **Файлы:** `EditorScreen.kt:2658` (`onValueChange`, armed-ветка), `:2511`
  (preview armed-ветка); контраст — `KeyHostView.kt` + `ModifierMachine.kt`
  (read-only поверхности).
- **Описание:** редактор (FR-7, `BasicTextField` — владелец InputConnection) НЕ
  использует `ModifierMachine`-окно: IME-коммиты идут в Keymap только при
  взведённом префиксе `M-s`/`C-x`, прочие — в `submitText`. Поэтому ЙЦУКЕН-хорда,
  деградировавшая до коммита в окно `DOWN Ctrl → commitText[а] → UP Ctrl`
  (факт спайка T-325), в редакторе **вставляет символ**, а не исполняет команду.
  Read-only поверхности (KeyHostView + ModifierMachine) ту же хорду резолвят
  позицией (`Layouts` 'а'→F → `C-f`). Асимметрия.
  **Это НЕ дефект против спеки:** (1) паритет СТАРОГО редактора (old `onValueChange`
  тоже маршрутизировал коммиты только через `MetaPrefix` при armed, иначе
  `submitText` — ЙЦУКЕН `Ctrl+а` и прежде вставлял 'а'); (2) спека §8 / OQ-S060-1
  явно принимает деградацию «хорда вне окна → обычный символ; AC понижается до
  латиница+аппаратная». Префиксный второй ключ `M-s o` на ЙЦУКЕН (`щ`) при этом
  резолвится (armed-ветка → `KeyInput.commit` → `Layouts` 'щ'→O → occur) —
  улучшение T-330 против старого `MetaPrefix.take('o')` (регистрозависимого).
- **Репродюсер (dogfood AC-6, Unexpected Keyboard ЙЦУКЕН):** в редакторе
  `Ctrl+ф` (физическая A-позиция, деградация до коммита 'а') → в буфер вставляется
  'а', beginning-of-line НЕ исполняется. На outline та же хорда → forward-char
  (через ModifierMachine). Подтвердить на устройстве владельца; при провале —
  AC понижается по OQ-S060-1 (архитектура не меняется).
- **Фикс:** не требуется в рамках этап-1 (FR-7 сохраняет BasicTextField; спека
  принимает деградацию). Если владелец захочет ЙЦУКЕН-хорды в редакторе — это
  этап-2 (свой InputConnection/ModifierMachine), вне плана P-006 §7.

---

## Вердикт

- **blocker: 0**
- **major: 0**
- **minor: 5** (D-1 латентный stale-remember; D-2 журнал инертных команд версии;
  D-3 хрупкость тест-хука; D-4 мёртвый тест-код/остаток тега; D-7 процесс-отклонение
  FR-8, документировано)
- **наблюдения (паритет/спека-принято/документировано): 3** (D-5 source-ярлык
  панели — унаследованный паритет; D-6 точные аккорды — документированное
  спека-консистентное изменение; D-8 ЙЦУКЕН-деградация редактора — паритет +
  OQ-S060-1 принято)

**Что blocking для закрытия M81:** по КОДУ — ничего (0 blocker/major). Minor
D-1…D-4 рекомендуется починить до/на гейте (D-1 — паритет с редактором, D-2 —
верность журнала FR-9, D-3/D-4 — тест-инфраструктура/чистота), но они не
блокируют. D-7 (гранулярность коммитов) — принятое отклонение, зафиксировать.
Закрытие M81 гейтится **T-331**: dogfood AC-6 (латиница+ЙЦУКЕН+аппарная,
подтвердить D-6/D-8), instrumented Back-/фокус-гейты пяти поверхностей +
редактора (AC-2/AC-3), `check.sh`/docs-lint/visual light-dark/перф-базы
docs/11/полный Maestro (AC-5). Эти прогоны в данном ревью НЕ выполнялись.

**Положительное (подтверждено по коду):**
- Запрещённые зоны T-330 не тронуты (`core/editor`, оконный рендер,
  `imeStaleSelection`/эхо-защиты, save-pipeline, `MxCommands`, панели, Back-диспетчер).
- Hoisting: `KeyHost` и редактор обновляют контроллер через
  `rememberUpdatedState`+`SideEffect` — колбэк видит свежее состояние.
- Фокус-гигиена: `releaseFocusForNavigation` на прямых тап-навигациях в редактор
  (occur→матч, outline→✎) + `onDispose`/`onRelease` `clearFocus`/`isFocusable=false`
  как backstop; диалог-эффекты гасят фокус/IME хоста (первый Back закрывает
  диалог, FR-10).
- Буквы не теряются: голые/Shift-буквы → Unbound → не потреблены → в поле;
  команды не вставляются: `M-x`/аккорды → Command/Prefix → потреблены
  (инвариант S-058 FR-4, тест `altXResolvesPaletteRootBinding` + EditorScreenTest).
- Префикс `M-s`/`C-x`: таймаут 2 с (lazy `active(now)`), сброс при
  панели/диалоге/навигации, `C-g` обходит префикс (QUIT-исключение Keymap) —
  залипание/утечка pending не воспроизводятся по коду.
- Покрытие тестов мигрировано без потерь: `EmacsKeysTest`→`EditorKeysTest`
  (24 теста: движения/раскладка/префикс/таймаут/C-g/insertedChar),
  `EditorScreenTest` +2 (хук `performKeyInput`, `M-s C-g`→quit),
  `KeysReviewReproTest` d10 снят с `@Ignore`, пять поверхностей на
  `performKeyInput`/`performImeText`/`performCyrillicChord`.

## Честно: что НЕ проверял

- **JVM-тесты** (`:app:testDebugUnitTest`, `:core:keys:test`, `:core:editor:test`)
  — НЕ прогонял: запуск `./gradlew` запрещён сессии ревьюера (permission
  denied). Зелёность unit-наборов принимается по task-истории как утверждение
  автора, НЕ верифицировано независимо.
- **Instrumented** (Back-гейты, фокус-гейты, `EditorScreenTest`, `KeyHostTest`,
  d10-репро, `KeysReviewReproTest`) — НЕ запускал (эмулятор занят по условию).
  Фокус-гонки/выживание фокуса через поворот/диалог проверены только статически
  (по коду), не эмпирически.
- **Visual light/dark, перф-базы docs/11 (повестка 1413 строк, outline 400k),
  полный Maestro, `check.sh`/docs-lint** — не проверял (гейт T-331).
- **`core/keys/` (T-326) и повестка (T-328)** — вне диапазона diff; читались
  как контекст. Замечания по ним (например, `Layouts.keyFor` /
  `Keymap.chordFor` — O(n) скан `KeyCode.entries` на коммит, не O(1) по NFR
  спеки §6; `KeyNormalizer.onKey` не гасит автоповтор НЕ-модификаторных клавиш)
  — это код T-326, НЕ дефекты T-329/T-330; вынесены за рамки находок пакета.
- **Реальное устройство / Unexpected Keyboard / ЙЦУКЕН-хорды** — не проверял
  (dogfood AC-6 владельца, T-331).
