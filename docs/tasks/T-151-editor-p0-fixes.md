# T-151: P0-фиксы редактора — autofill-краш на больших файлах и двойной учёт EditHistory

- **ID:** T-151
- **Статус:** `done` (2026-11-14, **частично по первоначальному AC**):
  undo-фикс (одинарный учёт `EditHistory.totalBytes`) — реализован и
  верифицирован (connected `EditorScreenTest` 10/10, +3 теста); autofill-фиксы
  раундов 1–2 оставлены в коде как defense-in-depth (безвредны), но краш
  **не устраняют** (эмпирически, 2 раунда — детали ниже). AC-1 (набор на 400 КиБ
  без FATAL) **передан**: guard T-154 (предотвращение потери ввода) +
  S-029/M36 (оконный редактор — устранение корня). Решение пользователя
  2026-11-14: «Guard сейчас + фаза 2 планово» (2026-11-14, раунд 2 — ждёт проверки AC-1 tester'ом
  на эмуляторе и ревью primary; AC-2/AC-3/AC-4 — зелёные на JVM)
- **Milestone:** M34
- **Связь со спецификацией:** нет — два точечных багфикса (docs/15 §1: не крупная
  функциональность; прецедент — T-105). Источник: аудит T-150 + замеры tester'а
  на эмуляторе (2026-11-14).
- **Обоснование выбора движка (ADR-0017 §4):** не применимо — редактор,
  Org-семантика не меняется; Emacs не участвует.

## Контекст

Замеры T-150 (этап 2, эмулятор arm64 API 35, `large-400k.org` 399 КиБ /
10 831 строка):

1. **Фатальный краш при наборе (2/2, только большой файл):**
   `java.lang.RuntimeException: android.os.TransactionTooLargeException: data
   parcel size 409388 bytes` ← `AutofillManager.updateSessionLocked` ← Compose
   `AndroidAutofillManager.onSemanticsChanged`: на каждое изменение текста поле
   отдаёт **весь документ** в autofill-сессию; процесс убит SIG 9. Реальный файл
   пользователя (`home.org`, 402 КиБ) — того же размера: краш воспроизводим на
   пользовательских данных.
2. **Дефект undo-учёта (найден статически, JVM-проба):** `EditHistory.totalBytes`
   учитывает каждый снапшот **дважды** (101 снапшот × 3 893 Б = 393 КиБ, а
   `totalBytes` = 782 871). На 400 КиБ после ~40 правок undo-стек схлопывается
   до 1 шага (лимит 16 МиБ «съедается» вдвое быстрее); к ~100 правкам —
   переполнение Int.

Не лечится здесь (ждёт решения по S-028): ANR/блокировка main thread при
открытии и наборе (синхронная раскладка всех 10 831 строк одним
`BasicTextField`), ~90× памяти.

## Описание работы

1. **Autofill:** исключить редакторское текстовое поле из autofill так, чтобы
   изменение текста больше не отправляло документ в autofill-сессию. Baseline-
   вариант: `ViewCompat.setImportantForAutofill(decorView,
   IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS)` (minSdk 26 позволяет; форм,
   нуждающихся в autofill, в приложении нет — обосновать в задаче). Если найдётся
   точечный способ только для поля редактора (без отключения во всём приложении)
   — предпочесть его. IME/ввод/выделение должны работать как раньше.
2. **EditHistory:** `totalBytes` считает каждый снапшот один раз; при
   переполнении Int — перейти на Long (или ограничить раньше); семантика лимитов
   (100 шагов / 16 МиБ, save-rebase, текущий снапшот не вытесняется) сохраняется.
3. Регрессионные тесты (см. ниже). Поведенческих изменений кроме двух фиксов —
   никаких.

## Раунд 2 (2026-11-14, по итогам гейта T-153)

Раунд 1 (коммит `ce31acb`: `ViewCompat.setImportantForAutofill(decorView,
NO_EXCLUDE_DESCENDANTS)`) **на эмуляторе не сработал**: набор на
`large-400k.org` воспроизвёл `TransactionTooLargeException` 409 388 Б (1-й
символ, процесс убит, стек тот же: `AutofillManager.updateSessionLocked ←
notifyValueChanged ← AndroidAutofillManager.onSemanticsChanged`).

Root-cause (по стеку): Compose-`AndroidAutofillManager` общается с платформенным
`AutofillManager` **напрямую** (virtual-view `notifyValueChanged`), минуя
View-иерархию — флаг `importantForAutofill` на decorView на этот путь не
влияет. Robolectric-тест раунда 1 проверял установку флага, а не поведение, —
гейт на эмуляторе поймал расхождение (процесс сработал как задуман).

**Решение primary (раунд 2):**
1. `AutofillManager.disableAutofillServices()` — вызов в `MainActivity.onCreate`
   (до `setContent`) c guard `Build.VERSION.SDK_INT >= 28` (O+; minSdk 26).
   После отключения платформенный менеджер игнорирует `notifyValueChanged`/
   сессии — binder-посылка с документом не строится. Приложение autofill не
   использует (нет форм/`autofillHints`, ADR-0010 — без сети).
2. Флаг на decorView (раунд 1) — **оставить** как best-effort для API 26–27
   (остаточный риск на 26–27 зафиксировать в истории задачи и STATE).
3. Тест: Robolectric — `disableAutofillServices` вызывается (shadow/verify по
   возможности), флаг сохраняется; существующие тесты без ослаблений.
4. Верификация AC-1 — tester на эмуляторе: набор 20 символов на
   `large-400k.org` без FATAL + смоук-флоу 50/80 (редактор/повестка) и
   connected `EditorScreenTest`.

## Раунд 2 — результат верификации (tester, эмулятор arm64 API 35, HEAD 9c0dbe6)

- **AC-1 НЕ выполнен:** набор 20 символов в `large-400k.org` → FATAL
  `RuntimeException: TransactionTooLargeException: data parcel size 409388
  bytes`, стек: `AutofillManager.notifyValueChanged → updateSessionLocked ←
  compose.ui.autofill.PlatformAutofillManagerImpl.notifyValueChanged`;
  `ActivityManager: Process com.example.andromacs has died: fg TOP`. Смерть на
  2–3-й порции ввода (в раунде 1 — на 1-м символе) — единственное отличие.
- `disableAutofillServices()` (API 28+, вызван в `onCreate` до `setContent`)
  **не блокирует** Compose-путь: `PlatformAutofillManagerImpl` всё равно
  дёргает `notifyValueChanged` с полным текстом поля, и на API 35 это
  восстанавливает сессию/строит посылку.
- ANR: 2 (`Input dispatching timed out` KeyEvent 5004 мс, FocusEvent 5002 мс);
  набор 20 символов — 27.8 с ≈ **1.4 с/символ** (раскладка всего документа —
  фаза 2, S-028 §16).
- Save не выполнен (процесс умер при наборе) ⇒ **краш теряет несохранённые
  правки** — риск потери пользовательского ввода.
- Смоук-регресс чист: `50_narrow_edit` PASS (demo.org побайтово, без
  дубликата), `80_agenda_edit_refresh` PASS, connected `EditorScreenTest`
  10/10 — фиксы undo (раунд 1) и P1 (T-152) в силе.
- Вывод: краш **не лечится точечно** (View-исключение и platform-disable
  эмпирически не работают; публичного opt-out у Compose 1.10.2 нет —
  `TextFieldDecoratorModifierNode.applySemantics` публикует autofill-семантику
  безусловно, `LocalAutofill*` удалены). Реальные пути: (а) фазa 2 — оконный/
  виртуализированный редактор (поле держит только видимый диапазон → посылка
  autofill мала, ANR уходит); (б) промежуточный guard — не открывать в
  редакторе файлы выше порога (предупреждение/только чтение), чтобы исключить
  потерю ввода; (в) хак с гашением исключения — не рекомендуется.

## Acceptance criteria

- AC-1: набор текста в редакторе на документе ~400 КиБ не приводит к
  `TransactionTooLargeException`/крашу процесса (проверка tester'ом на
  эмуляторе: сценарий T-150 шаги 4–5 — без FATAL; ANR по раскладке может
  остаться — это S-028, не критерий этой задачи).
- AC-2: unit-тест: N снапшотов → `totalBytes` == сумма размеров снапшотов
  (без удвоения); на буфере ~400 КиБ ≥ 40 правок сохраняют undo-глубину ≥ 40
  (до лимита 100 шагов), переполнения нет.
- AC-3: `:core:editor:test` и `:app:testDebugUnitTest` — 0 failures, старые
  тесты `EditHistoryTest` без ослаблений.
- AC-4: `assembleDebug` собирается; продуктовых изменений вне двух фиксов нет.

## Definition of done

- AC-1…AC-4; обновлён только этот файл задачи (STATE/BACKLOG/CHANGELOG
  консолидирует primary); коммит — primary после ревью.

## Необходимые тесты

- `EditHistoryTest` (+): учёт снапшотов без удвоения; 40+ правок на 400 КиБ —
  глубина undo; лимиты не превышены; Long/отсутствие переполнения.
- `:app` unit: autofill-фикс — что применимо на JVM/Robolectric (как минимум
  компиляция + отсутствие регрессий; поведение autofill — за tester'ом на
  эмуляторе).

## Риски

- Отключение autofill на всё приложение → митигация: форм входа/платежей нет;
  зафиксировать решение в истории задачи (при появлении autofill-сценариев —
  пересмотр).
- Правка `totalBytes` меняет момент усечения стека (undo станет глубже) —
  это и есть цель; лимит 16 МиБ остаётся предохранителем.

## Зависимости

- От: T-150 (аудит); на: verification tester'ом (сценарий набора на
  `large-400k.org`); S-028 (если будет принята) строится поверх этих фиксов.

## Оценка сложности

S–M

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/MainActivity.kt` или
  `feature/editor/EditorScreen.kt` (autofill — по выбранному способу)
- `core/editor/src/main/java/com/example/andromacs/core/editor/EditHistory.kt`
- `core/editor/src/test/java/com/example/andromacs/core/editor/EditHistoryTest.kt`

## Запреты

- НЕ переписывать архитектуру редактора (ленивая отрисовка/TextFieldState —
  только через S-028); НЕ запускать эмулятор/Maestro/check.sh; НЕ править
  STATE/BACKLOG/CHANGELOG/docs; НЕ коммитить.

## Реализация (2026-11-14)

### 1. Autofill — выбранный способ и обоснование

`ViewCompat.setImportantForAutofill(window.decorView,
View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS)` в
`MainActivity.onCreate` **до** `setContent`.

Точечного способа «только для поля редактора» в текущих зависимостях нет, и это
проверено по байткоду фактических артефактов (Compose UI/foundation 1.10.2):

- `androidx.compose.ui.platform.AndroidComposeView.getImportantForAutofill()`
  **жёстко возвращает** `IMPORTANT_FOR_AUTOFILL_YES` (не читает значение,
  выставленное через `setImportantForAutofill`), поэтому любой `View`-флаг ниже
  по дереву для хоста Compose бесполезен;
- `TextFieldDecoratorModifierNode.applySemantics` **безусловно** публикует
  `contentDataType = ContentDataType.Text`, `fillableData` и `onFillData`
  (а `AndroidAutofillManager.isAutofillable/isRelatedToAutofill` считает узел
  autofill-целью именно по ним) — отключить autofill у `BasicTextField` через
  `Modifier.semantics { }`/`clearAndSetSemantics` нельзя без потери
  a11y-семантики поля;
- `AutofillManager` Compose берётся из `context.getSystemService(AutofillManager)`
  (null ⇒ `IllegalStateException`), а `LocalAutofill*` в 1.10 удалены — подменить
  менеджер дизайном нельзя.

Итог: работает только исключение на корне окна. Оно срабатывает потому, что
`ComposeView` под `decorView` не выставляет свой режим (raw `AUTO`) и
`isImportantForAutofill()` для него разрешается по родителю ⇒ всё поддерево
Compose исключается из `ViewStructure`; `notifyValueChanged` из
`onSemanticsChanged` приходит по id, которого нет в сессии, и документ больше не
уходит в Binder-транзакцию. Это закреплено JVM-тестом
`MainActivityAutofillTest` (decorView = NO_EXCLUDE_DESCENDANTS **и**
`isImportantForAutofill(host) == false`).

**Почему отключение на всё приложение приемлемо:** в приложении нет ни одной
формы, которую можно автозаполнить (нет полей логина/пароля/платежей, нет
`autofillHints` — проверено grep'ом по `app/src/main`), нет аккаунтов и нет сети
(ADR-0010). IME, ввод, выделение и keybar (S-024) не затрагиваются: флаг влияет
только на autofill-сессию. При появлении autofill-сценариев (вход, платёжные
формы) решение пересмотреть: тогда — точечное исключение поля редактора через
`ComposeView`, переопределяющий `getImportantForAutofill()` для окна редактора.

### 2. EditHistory.totalBytes — дифф

`record()` добавлял `current.bytes` при переносе текущего снапшота в undo-стек,
хотя эти байты уже были учтены при его создании (в `init`/предыдущем `record`):

```kotlin
undoStack.addLast(current)
-totalBytes += current.bytes      // ← двойной учёт
clearRedo()
current = Snapshot(next, next.toBytes().size)
totalBytes += current.bytes
```

Счётчик стал `Long` (`var totalBytes: Long`, `private set`, доступен только на
чтение — тест/диагностика); `Snapshot.bytes` остаётся `Int` (размер одного
документа). Семантика лимитов не изменилась: 100 шагов, 16 МиБ, save-rebase
(`markSaved`), текущий снапшот не вытесняется, минимум один undo-шаг,
`undo`/`redo` переносят снапшоты между стеками без пересчёта.

### 3. Тесты и результаты

- `EditHistoryTest` (+3):
  - `totalBytes counts every snapshot exactly once` — 5 правок, все снапшоты
    одного размера: `totalBytes == 6 × size` (до фикса было 11 × size), после
    3 undo / 2 redo — та же сумма; тип счётчика проверяется присваиванием в
    `Long`;
  - `forty edits on a 400 KiB buffer keep forty undo steps` — синтетический
    буфер 408 576 Б (399 КиБ, как `large-400k.org`): после 40 правок
    `undoCount == 40`, `totalBytes == 41 × size ≤ 16 МиБ`, все 40 шагов
    реально снимаются (`undo() != null` × 40);
  - `byte budget caps the depth instead of overflowing` — 60 правок: держится
    ровно 41 снапшот (40 undo + текущий), `totalBytes == 41 × size`, лимит не
    превышен.
  - `reset clears both stacks` дополнен проверкой `totalBytes` после `reset`.
  - Старые тесты не менялись и не ослаблялись.
- `MainActivityAutofillTest` (+2, Robolectric): флаг на `decorView` и
  `isImportantForAutofill(host) == false`.
- Прогон: `:core:editor:test` — 148 тестов, 0 failures; `:app:testDebugUnitTest`
  — 335 тестов, 0 failures; `:app:assembleDebug` — успешно.
- Эмулятор/Maestro/`check.sh` не запускались (запрет задачи): AC-1 целиком
  (набор на ~400 КиБ без FATAL) — за tester'ом.

### Отклонения и заметки

- Счётчик `totalBytes` сделан публичным read-only: иначе AC-2
  («`totalBytes` == сумма») ненаблюдаем из теста.
- Уточнение к формулировке контекста: переполнение `Int` у `totalBytes` не
  достигается «к ~100 правкам» — после `trim()` сумма всегда ≤ `maxBytes`
  (`Int`), т.е. ≤ 2 ГиБ. `Long` убирает риск только на промежуточных
  сложениях; взято как требует задача, поведение не меняет.
- CHANGELOG/STATE/BACKLOG не трогались (консолидирует primary).

### Раунд 2 — реализация (2026-11-14)

1. `MainActivity.onCreate`, до `setContent`:
   ```kotlin
   if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
       getSystemService(AutofillManager::class.java)?.disableAutofillServices()
   }
   ```
   Импорт `android.view.autofill.AutofillManager`. Комментарий переписан:
   объясняет, что Compose ходит в платформенный `AutofillManager` напрямую
   (virtual-view `notifyValueChanged`), минуя View-иерархию, поэтому флаг
   `importantForAutofill` на decorView этот путь не закрывает (проверено на
   эмуляторе — раунд 1 не помог); обоснование «autofill в приложении не
   используется» (нет форм/`autofillHints`, ADR-0010), IME/выделение/keybar не
   затронуты; условие пересмотра — появление реальных autofill-сценариев.
2. Флаг `ViewCompat.setImportantForAutofill(decorView,
   NO_EXCLUDE_DESCENDANTS)` оставлен; комментарий исправлен — теперь он прямо
   говорит «best effort для API 26–27 / классического View-пути, Compose-путь
   не покрывает» (прежняя формулировка «until that works only window root»
   больше не утверждает, что решает краш).
3. `MainActivityAutofillTest`: 2 существующие проверки (флаг + Compose-host)
   сохранены без ослаблений; +1 тест `autofill services are disabled for the
   app on create` — `RecordingAutofillManager`: локальный Robolectric-shadow
   `@Implements(AutofillManager::class)` с `@Implementation
   disableAutofillServices()`, считающий вызовы (один вызов на `onCreate`).
   Почему не stock-shadow: `ShadowAutofillManager` в Robolectric 4.17 не
   реализует `disableAutofillServices` (только `isEnabled`/`setEnabled`), а
   реальный метод при отсутствии привязанного autofill-сервиса делает ранний
   возврат (`hasAutofillFeature() == mService != null`) — на JVM ненаблюдаем.
   Все прочие методы shadow'а делегируются реальной (instrumented)
   реализации. Injection seam не вводился.
4. Прогон: `:app:testDebugUnitTest --tests "*Autofill*"` — 3 теста, 0 failures;
   `:app:testDebugUnitTest :app:assembleDebug` — 336 тестов, 0 failures, APK
   собирается. Эмулятор/Maestro/`check.sh` не запускались — AC-1 за tester'ом.

**Остаточный риск:** на API 26–27 `disableAutofillServices` не вызывается
(guard 28 по решению primary), там работает только флаг раунда 1, т.е.
Compose-путь на 26–27 не закрыт — риск тот же, что в раунде 1 (краш на ~400 КиБ
возможен). Зафиксировать в STATE (primary). Уточнение: сам
`disableAutofillServices()` появился в API 26, guard 28 взят как требует задача.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-14 | Создано по итогам аудита T-150 и замеров на эмуляторе |
| 2026-11-14 | Реализованы оба фикса (autofill — флаг на `decorView`; `EditHistory.totalBytes` — без двойного учёта, `Long`), тесты +5, прогон JVM/assembleDebug зелёный |
| 2026-11-14 | Раунд 2 (гейт T-153: флаг раунда 1 не остановил краш на эмуляторе): `AutofillManager.disableAutofillServices()` при `SDK_INT >= 28` до `setContent`; флаг на decorView оставлен как best-effort 26–27 с исправленным комментарием; тест `RecordingAutofillManager`-shadow на вызов disable, `:app` 336 тестов 0 failures, assembleDebug зелёный |
