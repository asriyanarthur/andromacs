# P-009: Multiple cursors — семантика Emacs-пакета multiple-cursors с его дефолтными клавишами

- **Дата:** 2026-12-10
- **Основание:** запрос владельца 2026-12-10: «проработай пропозал на
  реализацию multiple-cursors. чтобы работал с клавишами которые по умолчанию
  предлагаются в пакете». Под «клавишами по умолчанию» понимаются рекомендованные
  биндинги README пакета `multiple-cursors` (magnars/multiple-cursors.el):
  `C-S-c C-S-c`, `C->`, `C-<`, `C-c C-<` (§1).
- **Статус:** `proposed` — ждёт «ок» владельца и ответов по §10
  ([OQ-058](../OPEN-QUESTIONS.md)). Спека S-064 и task-файлы не создаются до
  решения (R-TASK); код не менялся.
- **Связано:** [P-004](P-004-mark-copy-yank.md) (mark/region/kill-ring),
  [P-005](P-005-unified-input-layer.md) / [P-006](P-006-everything-is-a-buffer.md)
  (слой ввода, «два писателя», этап 2 редактора),
  [S-047](../specs/S-047-emacs-cursor-keys.md),
  [S-059](../specs/S-059-mark-copy-yank.md),
  [S-060](../specs/S-060-unified-input-layer.md) (FR-5 Keymap, FR-7 адаптер
  редактора, FR-11 тест-хук), [S-029](../specs/S-029-windowed-editor.md),
  [S-017](../specs/S-017-narrowing-in-editor.md),
  [S-049](../specs/S-049-mx-unified-registry.md) /
  [S-062](../specs/S-062-agenda-keymap-parity.md) (реестр M-x и паритет-страж),
  [ADR-0020](../adr/0020-windowed-editor.md),
  [ADR-0009](../adr/0009-pure-jvm-core-modules.md),
  [ADR-0017](../adr/0017-rust-only-parser-emacs-for-the-tail.md),
  [ADR-0023](../adr/0023-engine-computes-app-writes.md),
  [ADR-0024](../adr/0024-emacs-mandatory-and-always-on.md).
  Эталон поведения — исходники пакета (master, сняты 2026-12-10):
  `mc-edit-lines.el`, `mc-mark-more.el`, `multiple-cursors-core.el`, README.
- **Движок (R-ENGINE):** `нативно/Kotlin` — семантика редактирования живёт в
  нативной модели редактора (`core/editor`) и UI. Emacs-sidecar — batch JSON-RPC
  (`EmacsProtocol.kt`), интерактивного буфера с overlays у него нет;
  `multiple-cursors.el` не бандлится и не может управлять `BasicTextField`.
  Rust-ядро, save-pipeline и ADR-0023/0024 не затрагиваются. Новых зависимостей
  нет. Поведение пакета воспроизводится по исходникам как по спецификации —
  elisp-код не копируется (§8, GPL).

## 1. Как это в Emacs (проверено по исходникам пакета 2026-12-10)

Пакет **не биндит клавиши сам** — README рекомендует четыре биндинга; это и есть
«клавиши по умолчанию» из запроса владельца:

| Клавиша | Команда | Смысл |
|---|---|---|
| `C-S-c C-S-c` | `mc/edit-lines` | по курсору на каждую строку активного региона |
| `C->` | `mc/mark-next-like-this` | следующее вхождение текста региона (или курсор на следующей строке без региона) |
| `C-<` | `mc/mark-previous-like-this` | предыдущее вхождение (зеркально) |
| `C-c C-<` | `mc/mark-all-like-this` | все вхождения текста региона в буфере |

Семантика команд (канон для спеки):

- **`mc/edit-lines`**: требует активный mark, иначе ошибка «Mark a set of lines
  first». Курсор на каждой строке от mark-строки к point-строке **в колонке
  point**; короткая строка — курсор в её конце (дефолт
  `mc/edit-lines-empty-lines=nil`, без добивки пробелами); mark снимается;
  режим включается. Курсоры вне окна видимости существуют в модели.
- **`mc/mark-next-like-this`**: с регионом — поиск **вперёд от самого дальнего
  курсора**, регистрозависимый (`case-fold-search nil`), подстрока (не whole
  word); новый курсор несёт тот же регион с сохранением ориентации point/mark;
  без региона — курсор на следующей строке в той же колонке
  (`mc/mark-lines`); совпадений больше нет — ошибка «no more matches found.»
  (поиск **не заворачивается** через конец буфера). Отрицательный аргумент
  (`C-u -1`) снимает самый дальний курсор, нулевой — пропускает вхождение.
- **`mc/mark-previous-like-this`**: зеркально назад.
- **`mc/mark-all-like-this`**: требует непустой регион («Mark a region to match
  first.»); снимает прежние fake-курсоры; помечает **все** вхождения от начала
  буфера, кроме позиции master-курсора; режим включается при >1 курсора.
- **`multiple-cursors-mode`**: minor-mode; modeline ` mc:N` (число курсоров).
  Команды делятся на три класса: **fan-out** (исполняются на каждом курсоре:
  `self-insert-command`, `newline`, `delete-backward-char`, `delete-char`,
  движения `forward/backward-char/word`, `next/previous-line`,
  `beginning/end-of-line`, `set-mark-command`, `kill-ring-save`, `yank`,
  `yank-pop`, kill-word/line и др.), **run-once** (один раз: сами mc-команды
  разметки, `save-buffer`, undo/redo, скролл, `M-x`), **unsupported**
  (`isearch-forward/backward`). Неизвестная команда — интерактивный вопрос о
  whitelist'е (у нас — безопасный дефолт run-once, §3.6).
- **Выход из режима**: `RET` — выйти **без вставки newline**; `C-g` —
  двухступенчатый `mc/keyboard-quit`: сначала снимает mark'и всех курсоров,
  повторный — выходит из режима; newline внутри режима — `C-j`
  (`newline-and-indent`, fan-out).
- У каждого курсора **свои** mark и kill-ring; при выходе mc собирает
  `killed-rectangle` для `C-x r y` (в v1 не делаем, §9).

## 2. Что есть сейчас (проверено по коду на HEAD `e307b0b`, 2026-12-10)

- **Мульти-курсоров нет**: поиск `multiple-cursors|multicaret|rectangle` по
  коду/docs/lisp — 0 совпадений. Прямоугольники — явная не-цель P-006 §7.5;
  этот пропозал их не возрождает (mc ≠ rectangular-region-mode).
- **Редактор** — `app/.../feature/editor/EditorScreen.kt`:
  `BasicTextField` (~L2703) в `verticalScroll`; блок-курсор рисуется
  `drawWithContent` под текстом (~L2769+); IME-путь `onValueChange`
  (~L2705–2743): префикс-инъекция, эхо-защита `imeStaleSelection` (T-272),
  `submitText`/`reportSelection`; одиночный символ — `insertedChar`
  (`EditorKeys.kt` L88), multi-char вставки/удаления/composition проходят
  мимо Keymap прямо в поле/VM.
- **Модель** — `core/editor/EditorBuffer.kt`: immutable line-based
  (`lines: List<String>`), `replaceRange`/`replaceWindowEdit`; point/mark —
  абсолютные LF-offset'ы в `EditorViewModel` (`MarkState`, `setMark`,
  `movePoint`); undo — `EditHistory`: whole-buffer снапшоты (100/16 МиБ),
  курсоры в снапшот не входят. Оконный режим >150 КиБ (ADR-0020),
  narrowing (S-017); edit-window ⊆ narrowing-window.
- **Клавиши** — `core/keys`: `Chord(key, ctrl, alt, shift)` — shift-хорды
  поддержаны (`M-<` = alt+shift+comma); префиксы `PrefixMap` (`C-x` пуст,
  `M-s o`), таймаут 2 с, `C-g` обходит префикс. EDITOR-карта
  (`EditorKeys.kt` L56–72): движения, `C-l`, `C-SPC` (Space/`2`/`@`),
  `M-w`, `C-y`, `M-y`. **Свободны**: `C-c`, `C-S-c`, `C->`, `C-<`, `C-d`;
  `RET`/`DEL` не биндятся — уходят в поле. Важная деталь `chordFor`
  (`Keymap.kt` L108–119): у IME-коммита Shift **отбрасывается** (регистр —
  шум раскладки); настоящие shift-хорды приходят key-событиями с metaState.
  Для `C->`/`C-S-c` с экранной клавиатуры это ключевой вопрос (§3.2, спайк).
- **M-x** — `feature/mx/MxCommands.kt` (реестр, `forEditor()`), исполнение
  `when(command.id)` в `EditorScreen` (~L1850+); журнал
  `ui.editor.key command=<имя> source=hardware|ime` (`KeyHost.kt`).
- **Поверхности**: `EditorBuffer` рендерит только редактор; повестка/outline/
  occur/clocktable/поиск — буферные списки (S-061, командно-редактируемые,
  свободного ввода нет); версия — read-only. mc применим **только к редактору**.
- **Emacs-sidecar** — batch JSON-RPC over stdio (`core/emacs/EmacsProtocol.kt`),
  бандл GNU Emacs 31.1 (`app/emacs-dist`), `multiple-cursors.el` в дереве нет;
  интерактивный Emacs в UI не участвует (P-005 приложение А — эксперимент).

## 3. Что предлагается

### 3.1. Модель: CursorSet + fan-out (`core/editor`, чистый JVM)

- Master-курсор — существующие point/mark VM. Fake-курсоры — список
  `(point, mark?)` в абсолютных LF-offset'ах; новое состояние
  `MultiCursorState` (имя уточнит спека) рядом с `MarkState`.
- Одна команда = одна fan-out-операция на всех курсорах: вставка
  символа/строки, удаление назад/вперёд, newline, движение, set-mark.
  Offset'ы пересчитываются под сдвиги; правки применяются от конца буфера к
  началу, чтобы более ранние offset'ы оставались валидными.
- **Additive batch-API** `EditorBuffer.replaceRanges(List<RangeEdit>)` — один
  проход O(документа) с сохранением разделителей строк (инвариант ADR-0020 §3).
  N последовательных `replaceRange` неприемлемы: копия списка строк
  ~0,8 мс на 10k строк × N курсоров на каждый keystroke.
- **Undo**: один снапшот `EditHistory` на fan-out-команду (правка всех
  курсоров — один шаг undo). Undo/redo в mc-режиме — run-once; fake-курсоры
  переживают undo с clamp к границам буфера (упрощение против
  undo-tree-интеграции mc — вопрос 5, §10).
- **Лимит курсоров** (дефолт 1000; у mc дефолтного лимита нет —
  `mc/max-cursors nil`): при превышении — сообщение, режим не входит.
  Продуктовое решение ради перф-безопасности (вопрос 4, §10).
- Поиск вхождений — регистрозависимая подстрока, без заворота через конец
  буфера; границы поиска — доступная часть буфера (narrowing, как Emacs).

### 3.2. Клавиши: четыре биндинга пакета + режим MC (`core/keys` + `EditorKeys`)

Новые биндинги EDITOR-режима (имена команд = реестр M-x):

| Аккорд | Команда | Примечание |
|---|---|---|
| `C-S-c` → `C-S-c` (префикс) | `mc/edit-lines` | `Chord(C, ctrl, shift)`; префикс — существующий `PrefixMap` |
| `C->` | `mc/mark-next-like-this` | `Chord(PERIOD, ctrl, shift)` |
| `C-<` | `mc/mark-previous-like-this` | `Chord(COMMA, ctrl, shift)` |
| `C-c` → `C-<` (префикс) | `mc/mark-all-like-this` | `C-c` в EDITOR свободен |

- Конфликтов с текущей EDITOR-картой нет: `M-<`/`M->` — alt-хорды, не ctrl.
  **Изменение поведения**: `C-c` становится префиксом (как в Emacs) и
  перестаёт уходить в поле — системный hardware-copy `Ctrl+C` в редакторе
  уступает место Emacs-семантике (копирование — `M-w`); поля панелей не
  затрагиваются (P-004 §5). Осознанное отступление, фиксируется в спеке.
- **Двойное представление хорд** (прецедент `C-SPC`/`C-@`, S-059 FR-2):
  аппаратная клавиатура — key-событие с `metaState` CTRL|SHIFT; Unexpected
  Keyboard — возможно `commitText('>'/'<'/'C')` в окне Ctrl. Уточнение
  нормализатора: **при активном Ctrl регистр/символ коммита значим**
  (`'>'` → shift+period, `'C'` → shift+c), без Ctrl — по-прежнему шум
  раскладки. Альтернатива-фолбэк: дополнительные биндинги ctrl+period/
  ctrl+comma (отступление: `C-.`/`C-,` становятся mc-командами). Вердикт —
  спайк (§5); архитектура от него не зависит.
- **Режим `KeyMode.MC`** — потомок EDITOR на время multiple-cursors-mode:
  - `C-g` → `mc/keyboard-quit` (двухступенчатый);
  - `RET` (key-событие и IME-коммит newline) → выход из режима **без вставки**;
  - `DEL`/Backspace → `delete-backward-char` (fan-out, событие потребляется);
  - `C-d` → `delete-char` (fan-out; вне mc-режима `C-d` не биндится — v1);
  - `C-j` → newline (fan-out);
  - `C-s`/`C-r` → `Binding.Absorb` + подсказка (isearch несовместим, как в mc);
  - остальные движения/`C-SPC`/`M-w`/`C-y`/`M-y` — наследуются и получают
    fan-out-семантику в VM (§3.6).
- **M-x-реестр** (паритет keymap↔registry, паттерн S-062): `mc/edit-lines`,
  `mc/mark-next-like-this`, `mc/mark-previous-like-this`,
  `mc/mark-all-like-this`, `mc/keyboard-quit`, `multiple-cursors-mode`,
  `mc/mark-next-lines`, `mc/mark-previous-lines` (последние две — только
  M-x, без клавиш; это и есть безрегионный путь `C->`/`C-<`). Журнал —
  прежнего формата `ui.editor.key command=mc/… source=…`.
- Вне EDITOR mc недоступен: на списковых поверхностях и версии команды не
  показываются в палитре (`forEditor`-паттерн), хорды не биндятся.

### 3.3. UI: fake-курсоры поверх `BasicTextField`

- Master-курсор — штатный курсор поля. Fake-курсоры и их регионы — спаны в
  существующем слое `drawWithContent` (блок-курсор уже рисуется там):
  offset → прямоугольник через `TextLayoutResult` (оконные координаты —
  существующий absolute↔local маппинг T-157/T-158).
- Курсоры вне edit-window/narrowing живут в модели, не рисуются; окно
  следует за master (`ensureVisible` не меняется).
- Modeline: индикатор `mc:N` рядом с `Mark`/`Регион` (S-059).
- Тап в mc-режиме двигает master-point (в mc `mouse-set-point` — run-once),
  fake-курсоры сохраняются; mark master снимается (семантика S-059 вне mc
  не меняется).
- Новых кнопок/панелей нет — только клавиши и M-x (стиль P-004 §3.4).

### 3.4. Ввод в mc-режиме: модель — единственный писатель fan-out-операций

Это главный технический риск пакета (место «двух писателей» P-006 §3):

- **Key-команды** (движения, `DEL`, `C-d`, `C-j`, `C-SPC`, `M-w`, `C-y`…) →
  fan-out в VM → поле переиздаётся из модели (master-курсор), `imeResyncTick`.
- **IME-коммиты**: адаптер перехватывает `onValueChange` **до** `submitText`:
  diff (старое поле → новое) в master-курсоре → операция (вставка
  символа/строки, удаление назад, замена региона) → fan-out в модели →
  поле из модели. Одиночный символ — существующий `insertedChar`;
  multi-char (вставка из буфера обмена, автокоррекция) — строка на всех
  курсорах; удаление — `delete-backward-char` на всех.
- **IME-composition**: fan-out — по коммиту (`composition != null` — поле
  держит композицию у master, fake-курсоры статичны). Отступление от Emacs:
  composing-регион не размножается; документируется.
- Эхо-защита `imeStaleSelection` сохраняется; в mc-режиме поток
  поле→модель односторонний для fan-out-операций (поле — view master-курсора,
  модель — истина). Это **contained-шаг к «этапу 2» редактора** (P-006 §3)
  без замены хоста: `BasicTextField`, IME, selection handles, a11y остаются.
- **Замена региона**: master с активным регионом — набор заменяет регион;
  fake-курсор со своим mark — заменяет свой регион, без mark — вставляет
  (transient-mark-семантика Emacs).

### 3.5. Жизненный цикл режима

- **Вход**: любая маркирующая команда, создавшая >1 курсора
  (`mc/maybe-multiple-cursors-mode`).
- **Выход**: `RET`; второй `C-g`; M-x `multiple-cursors-mode`; смена
  буфера/экрана; перезагрузка файла; изменение narrowing (безопасный дефолт;
  mc гаснет на `after-revert-hook`).
- `save-buffer` — run-once, режим переживает сохранение (save-pipeline
  ADR-0023 не меняется).
- Палитра M-x открывается один раз (run-once); клавиатура уходит панели
  (режим PANEL), mc-режим жив; вызванная из палитры команда классифицируется
  той же таблицей §3.6 (движение — fan-out, сохранение — once).

### 3.6. Классификация команд в mc-режиме (канон для спеки)

| Класс | Команды |
|---|---|
| **Fan-out** | self-insert (IME), newline (`C-j`), `delete-backward-char` (DEL), `delete-char` (`C-d`), `C-f`/`C-b`/`C-n`/`C-p`/`M-f`/`M-b`/`C-a`/`C-e`/`M-<`/`M->`, `set-mark-command` (`C-SPC` — mark на каждом курсоре), `kill-ring-save` (`M-w`), `yank` (`C-y`), `yank-pop` (`M-y`), `mc/keyboard-quit` (ступень 1) |
| **Run-once** | mc-команды разметки, `save-buffer`, undo/redo, `scroll-up/down-command` (`C-v`/`M-v`), `recenter-top-bottom` (`C-l`), `mx` |
| **Absorb + подсказка** | `isearch-forward/backward` (`C-s`/`C-r`) |
| **Не классифицирована** | run-once (безопасный дефолт; mc спрашивает whitelist интерактивно — у нас нет, отступление документируется) |

`M-w`/`C-y` в mc-режиме — вопрос 2 (§10). Дефолт: `M-w` копирует регионы
всех курсоров, соединённые `\n`, одним записью в общий kill-ring (OQ-053) +
системный буфер; `C-y` вставляет этот текст на всех курсорах. Per-cursor
kill-ring'и и `killed-rectangle` — не-цель (§9).

## 4. Технически (набросок; уточняется в спеке S-064)

```kotlin
/** Чистый JVM, core/editor. Master-курсор остаётся в VM (point/mark). */
data class FakeCursor(val point: Int, val mark: Int? = null)

data class MultiCursorState(val cursors: List<FakeCursor>) {
    fun fanOut(buffer: EditorBuffer, op: EditOp): FanOutResult
    // FanOutResult: новый буфер (replaceRanges, один проход),
    // новые offset'ы курсоров, новый master point/mark.
}

/** Additive API EditorBuffer: один проход, разделители строк сохранены. */
fun EditorBuffer.replaceRanges(edits: List<RangeEdit>): EditorBuffer
```

- Keymap: `KeyMode.MC` + префиксы `C-S-c`/`C-c` в EDITOR; уточнение
  `chordFor` для ctrl-коммитов (§3.2) — JVM-тесты `:core:keys`.
- UI: слой `drawWithContent` получает список offset'ов fake-курсоров/регионов
  в оконных координатах; адаптер `onValueChange` в mc-режиме — diff→операция
  (§3.4), публикация поля из модели.
- Новые файлы — спека/контракты задач; соседний код не рефакторится (R-DISCIPLINE).

## 5. Спайк (до массовой реализации, 0,5–1 дня; эмулятор + устройство владельца)

1. **Хорды** `C-S-c`, `C->`, `C-<`, `C-c C-<` на Unexpected Keyboard
   (латиница + ЙЦУКЕН) и аппаратной клавиатуре: key-событие с CTRL|SHIFT
   против коммита `'>'`/`'C'` в окне Ctrl; вердикт по уточнению `chordFor`
   (§3.2) и фолбэк-биндингам.
2. **Diff-fan-out** в mc-режиме: одиночный символ, multi-char вставка,
   Backspace, composition (Gboard) → коммит, эхо-гонки (`imeStaleSelection`),
   быстрый набор/автоповтор; журнал сырых событий — только в спайке.
3. **`C-c`-префикс**: подтвердить, что существующие флоу редактора не
   регрессируют (hardware-copy в редакторе осознанно уступает, §3.2).

- **Критерий провала хорд на UK**: AC понижается до «аппаратная + M-x»
  (все четыре команды и так в палитре), архитектура не меняется.
- **Критерий провала diff-fan-out**: mc-режим только на пути
  hardware/UK-коммитов; composition-ввод в mc-режиме блокируется с подсказкой
  (локализованная деградация, решение владельца).
- Отчёт — в task-файл спайка; код спайка не вливается (паттерн T-325).

## 6. План пакета (ID — после «ок»: M85, спека S-064, ADR-0025, T-361…T-365)

ADR-0025 «Multiple cursors: fan-out на модели, BasicTextField — view
master-курсора» фиксирует архитектурное решение (§3.1/§3.4); автор — primary,
консультация R-ARCH не требуется (спек-сессия на сильной модели).

| Задача | Содержание | Оценка |
|---|---|---|
| Спека S-064 + ADR-0025 | Требования §1–§3, edge cases (narrowing/окно/composition/undo), AC §7; независимое ревью спеки (R-REVIEW-IND) | 0,5–1 день |
| T-361. Спайк | §5, на устройстве/эмуляторе; вердикты по хордам и diff-fan-out | 0,5–1 день |
| T-362. Ядро | `MultiCursorState` + fan-out + `replaceRanges` + поиск/разметка; JVM-тесты `:core:editor` (мутационный контроль) | 1,5–2 дня |
| T-363. Клавиши | Хорды/префиксы, режим MC, уточнение нормализатора; реестр M-x + паритет-страж + журнал; JVM `:core:keys` + `:app` | 0,5–1 день |
| T-364. UI | Рендер fake-курсоров/регионов, modeline `mc:N`, IME-адаптер mc-режима, оконный/narrowed-режим; instrumented `EditorMultiCursorTest` (+оконный класс) | 2–3 дня |
| T-365. Гейт | Новый Maestro-флоу (номер — в спеке; одноразовый прогон автором, R-TRACE), перф-замер (набор со 100 курсорами на `large-400k.org`), visual light/dark, полный гейт, деплой, dogfood | 1 день |

Итого 6,5–9 дней — оценка, не замер. Один milestone M85 (R-DEBT сейчас 0);
подтверждение владельца по dogfood-чек-листу закрывает пакет (R-DEPLOY).

## 7. Приёмка (проект AC для спеки)

- **AC-1**: четыре клавиши пакета работают в редакторе с аппаратной
  клавиатуры (и UK — по вердикту спайка): `C-S-c C-S-c` по региону — курсор
  на каждой строке в колонке point (короткие — в конце); `C->` с регионом —
  следующее вхождение регистрозависимо, без региона — курсор на следующей
  строке в той же колонке; `C-<` зеркально; `C-c C-<` — все вхождения кроме
  master. Ошибки пакета («Mark a set of lines first», «no more matches
  found.») — подсказкой в modeline/banner.
- **AC-2**: набор (символ/вставка строки/Backspace/`C-j`) и движения
  применяются ко всем курсорам; `C-SPC` ставит mark на всех; первый `C-g`
  снимает mark'и, второй выходит; `RET` выходит без newline; undo — один
  шаг на fan-out-команду.
- **AC-3**: modeline `mc:N`; fake-курсоры/регионы видны и читаемы в light и
  dark; курсоры вне окна не рисуются, но правки их достигают (оконный режим).
- **AC-4**: сохранение — run-once, режим переживает; смена буфера/экрана,
  перезагрузка файла, изменение narrowing — выход из режима; данные вне
  правок побайтово сохранены (инвариант ADR-0020).
- **AC-5**: все mc-команды в реестре M-x и журнале `ui.editor.key
  command=mc/… source=…`; паритет-страж keymap↔registry зелёный; на
  read-only поверхностях mc недоступен.
- **AC-6**: JVM-тесты fan-out/`replaceRanges`/хорд/режима MC; instrumented
  `EditorMultiCursorTest` через тест-хук инъекции (S-060 FR-11); новый
  Maestro-флоу прогнан автором; `check.sh`, `docs-lint`, visual light/dark;
  перф-базы docs/11 не хуже (замер набора со 100 курсорами — в гейте).
- **AC-7**: dogfood на Unexpected Keyboard и аппаратной клавиатуре по
  чек-листу задачи гейта (R-DEPLOY).

Черновик dogfood-чек-листа (уточняется в T-365):

1. Открыть файл, выделить регион `C-SPC`+движение, `C-S-c C-S-c` — курсоры
   на каждой строке; набрать текст — появляется на всех строках.
2. Выделить слово, `C->` ×2 — ещё два вхождения с регионом; набор заменяет
   все; `C-g` — регионы снялись, курсоры остались; `C-g` — курсоры ушли.
3. `C-c C-<` по выделенному слову — все вхождения в буфере; modeline `mc:N`.
4. `RET` — режим вышел, newline не вставился; повторить вход, `C-j` —
   newline на всех курсорах.
5. Без региона `C->` — курсор на следующей строке в той же колонке; набор —
   на обеих строках.
6. Большой файл (>150 КиБ): курсоры за пределами окна получают правки;
   набор субъективно не тормозит.
7. Сохранить в mc-режиме — файл записан, режим жив; выйти из буфера —
   курсоры сброшены.

## 8. Риски

| Риск | Смягчение |
|---|---|
| Эхо-гонки diff-fan-out с IME (класс T-272/T-162) | Спайк первым (§5); эхо-защита сохраняется; деградация локализована (mc только на hardware/UK-коммитах), архитектура не меняется |
| Shift-хорды `C->`/`C-S-c` не доходят с UK | Спайк; уточнение `chordFor` для ctrl-коммитов; фолбэк — M-x + аппаратная (AC понижается, все команды в палитре) |
| Перф: N курсоров × правка на keystroke | Batch `replaceRanges` (один проход), лимит 1000, замер на 400k/100 курсоров в гейте; базы docs/11 |
| Оконный/narrowed маппинг offset'ов | Переиспользование маппинга T-157/T-158; instrumented оконный класс; правки вне окна — через модель (буфер — истина, ADR-0020) |
| «Два писателя» selection усугубляются | В mc-режиме модель — единственный писатель fan-out-операций, поле — view master; вне mc-режима поток не меняется |
| `C-c`-префикс ломает hardware-copy в редакторе | Осознанное Emacs-отступление (§3.2); копирование — `M-w`; поля панелей не затронуты; фиксируется в спеке и dogfood |
| GPLv3: пакет — GPL-код | Поведение/имена команд/клавиши воспроизводятся как API, elisp-код не копируется; юридический хвост бандла Emacs уже учтён (STATE, до публичного релиза) |

## 9. Не-цели v1

1. `rectangular-region-mode`, `C-x r y` (`killed-rectangle`), per-cursor
   kill-ring'и; прямоугольники остаются не-целью P-006 §7.5.
2. `mc/insert-numbers/letters`, `mc/sort-regions`, `mc/reverse-regions`,
   `mc/vertical-align`, `mc/mark-all-dwim`, `mc/mark-sgml-tag-pair`,
   `mc/add-cursor-on-click`, `mc-hide-unmatched-lines` (`C-'`),
   `mc/cycle-forward/backward`, `mc/mark-pop`,
   `mc/mark-more-like-this-extended`, word/symbol-варианты
   (`mc/mark-next-like-this-word` и т.п.).
3. `C-u`-аргументы mc-команд (отрицательный/нулевой arg — unmark/skip);
   `C-u` в редакторе вне скоупа.
4. mc на списковых поверхностях (повестка/outline/occur/clocktable/поиск) и
   в просмотре версии; кастомные биндинги; настройки/тумблеры.
5. Новые зависимости; изменения Rust-ядра, save-pipeline, типизированной
   навигации; замена хоста редактора («этап 2» P-006 — отдельное решение).
6. `C-d`/`C-k`/`M-d` вне mc-режима (в mc `C-d` биндится, §3.2).

## 10. Вопросы владельцу (снять «ок» по proposal; OQ-058)

| № | Вопрос | Дефолт |
|---|---|---|
| 1 | Порядок: M85 (multiple-cursors) против кандидата occur-edit-mode (P-006 §9.2) | решает владелец; пропозал готов к старту после «ок» |
| 2 | `M-w`/`C-y` в mc-режиме | `M-w` — регионы всех курсоров через `\n` одной записью в общий kill-ring + системный буфер; `C-y` — вставка на всех курсорах (отступление от per-cursor ring'ов mc документируется) |
| 3 | `RET` выходит из режима без newline (newline — `C-j`) | как в пакете |
| 4 | Лимит курсоров | 1000, при превышении — сообщение |
| 5 | Undo в mc-режиме | run-once, один шаг на fan-out-команду, курсоры clamp'ятся (упрощение против mc) |
| 6 | Фолбэк хорд на UK | спайк решает; провал → «аппаратная + M-x», AC понижается |

## 11. Точка возобновления для новой сессии

1. Прочитать этот файл, [STATE.md](../STATE.md), [HANDOFF.md](../HANDOFF.md),
   [BACKLOG.md](../BACKLOG.md); решение владельца по §10 (OQ-058).
2. После «ок»: спека S-064 + ADR-0025 по §1–§7, независимое ревью спеки
   (R-REVIEW-IND), затем ВСЕ задачи T-361…T-365 (R-TASK/R-CONTRACT), строки
   в BACKLOG.
3. Реализация по порядку: спайк T-361 → ядро T-362 → клавиши T-363 → UI
   T-364 → гейт T-365; тесты задачи обязательны, instrumented затронутых
   классов до коммита (R-INSTR), новый Maestro-флоу — одноразовый прогон
   автором (R-TRACE).
4. Гейт: полный регресс, перф-замер, visual light/dark, деплой после
   коммита + dogfood-чек-лист (§7); «принимаю» владельца закрывает M85.
