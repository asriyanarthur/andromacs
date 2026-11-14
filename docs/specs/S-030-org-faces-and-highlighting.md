# S-030: Org-лица — подсветка синтаксиса в редакторе и просмотре

- **ID:** S-030
- **Статус:** `accepted` (2026-11-14 — решения пользователя: вариант E1
  (Kotlin-сканер + `VisualTransformation`), чипы TODO/тегов заменяются
  Emacs-текстом, палитра — приближение дефолтов Emacs)
- **Связанные ADR:** 0009 (чистые JVM-модули — сканер живёт в `:core:parser`),
  0017 (Rust — единственный источник **модели**; лица — презентационный слой,
  модель не трогаем), 0014/0020 (производительность; подсветка не должна
  ломать оконный редактор), 0005 (Emacs опционален — подсветка работает без
  движка)
- **Milestone:** M38
- **Правит/дополняет:** S-005 (простая подсветка заголовков — реализуется
  полно), S-004 (outline: чипы → Emacs-текст), S-029 (подсветка была вне
  объёма оконного редактора — теперь включается), S-021 (TodoKeywordSet —
  источник «done/active» для цветов)
- **Автор/дата:** primary (agent), 2026-11-14

## 1. Проблема

Ни редактор, ни outline не красят Org-синтаксис: редактор — `BasicTextField`
одним цветом (`onSurface`), в outline TODO-ключевик и теги — Material-чипы,
body/planning/properties — одноцветный текст. Продукт рассчитан на пользователя
десктопного Emacs (docs/00-vision.md): без привычных org-лиц (красный жирный
`TODO`, зелёный `DONE`, синие заголовки, подчёркнутые даты) файл читается
заметно медленнее, а приложение выглядит «не как Emacs».

Редактор при этом оконный (ADR-0020): поле держит ограниченный фрагмент
(`max(4×вьюпорт, min)` строк) — красить нужно только текст окна, и любые
изменения оффсетов текста запрещены (урок T-162: десинк координат окна).

## 2. Цель

- Единый набор **org-лиц** (face enum + палитра light/dark, приближение к
  дефолтам Emacs), используемый редактором, outline и (S-031) agenda.
- Редактор: подсветка текста окна через `VisualTransformation` — текст и
  оффсеты не меняются, оконная механика не затрагивается.
- Outline: TODO-ключевик и теги — Emacs-текстом вместо чипов; заголовки —
  цветом уровня; emphasis/ссылки/даты в заголовке и body — лицами.

## 3. Не-цели (Non-goals)

- **Rust/tree-sitter не трогаем** (вариант E2 отложен; модель спанов стабильна,
  замена источника разбора — будущее решение, см. §16).
- **Emacs sidecar не источник лиц** (ADR-0005: всё работает без движка).
- **Не скрываем маркеры emphasis** (`*bold*` остаётся с звёздочками — дефолт
  Emacs, `org-hide-emphasis-markers = nil`); в редакторе это обязательно
  (текст неизменяем), в outline — единообразие.
- **Не меняем оконный механизм редактора** (ADR-0020), undo/redo, guard'ы,
  DatePicker-жесты (T-136/T-139) — только визуальный слой.
- **Нет пользовательской настройки цветов** в этой спеке (возможный OQ позже).
- **Новых Gradle-модулей нет**: сканер — в `:core:parser`, палитра — в
  `:app/ui/theme`.

## 4. Пользовательские сценарии

- **US-52 (новый).** Открыл файл в редакторе → заголовки цветные по уровням,
  `TODO` красный жирный, `DONE` зелёный, `SCHEDULED:` розово-коричневый, даты
  подчёркнуты, `*bold*` жирный, `=verbatim=` серый monospace, блоки
  `#+BEGIN_SRC` на сером фоне. Печатаю — подсветка обновляется без лагов,
  курсор и выделение работают как раньше.
- **US-53 (новый).** Открыл outline → вместо чипов вижу `TODO` красным жирным
  и `СДЕЛАНО` зелёным, теги `:tag1:tag2:` жирным в конце строки заголовка,
  заголовок уровня 1 синий жирный, в body — жирный/курсив/ссылки как в Emacs.
- **US-54 (новый).** Тёмная тема → те же лица в тёмном варианте палитры, всё
  читаемо (контраст ≥ 4.5:1 для текста).

## 5. Функциональные требования

### 5.1. Сканер лиц (FR-A, `:core:parser`, чистый JVM)

- **FR-A1.** Модель: `enum OrgFace` (таблица §5.5) и
  `data class OrgFaceSpan(val start: Int, val end: Int, val face: OrgFace,
  val level: Int = 0)` — полуинтервальный `[start, end)` в координатах
  входного текста; `level` значим только для `HEADING` (1…8).
- **FR-A2.** `OrgFaceScanner.scanBlock(lines: List<String>,
  todoKeywords: TodoKeywordSet): List<OrgFaceSpan>` — построчный конечный
  автомат по всему фрагменту (окно редактора = список строк): состояние
  «внутри блока» (`#+BEGIN_* … #+END_*`, регистронезависимо), «внутри drawer»
  (`:ИМЯ: … :END:`), «внутри PROPERTIES». Спаны — в координатах
  конкатенированного текста (offset = сумма длин предыдущих строк + 1 за `\n`);
  сканер принимает линии и возвращает спаны для текста
  `lines.joinToString("\n")` (оконный текст поля).
- **FR-A3.** Классификация строк (быстрый путь по первому символу, как T-078):
  - `*`+пробел/`*` → заголовок: звёзды+текст — `HEADING(level=min(n,8))`;
    TODO-ключевик из `todoKeywords` → `TODO_KEYWORD` (active) /
    `DONE_KEYWORD` (done); `[#A]` → `PRIORITY`; trailing `:tags:` → `TAGS`;
    остаток заголовка — inline-скан (FR-A4);
  - `#+BEGIN_/#+END_` → `BLOCK_DELIM` (+переключение состояния); строки внутри
    блока → `BLOCK_BODY`;
  - `#+` → `META_LINE`; `#` (не `#+`) → `COMMENT`;
  - `:ИМЯ:` drawer-делимиторы → `DRAWER`; внутри `:PROPERTIES:` пары
    `:KEY: value` → `DRAWER` (key) / текст value без лица;
  - planning-строки (`SCHEDULED:`/`DEADLINE:`/`CLOSED:`, регистронезависимо) →
    ключевое слово `SPECIAL_KEYWORD`, таймстампы `TIMESTAMP`;
  - маркеры списков (`- `, `+ `, `1. `, `1) `) → `LIST_BULLET` (только маркер);
  - прочее → inline-скан.
- **FR-A4.** `OrgFaceScanner.scanInline(text: String): List<OrgFaceSpan>` —
  inline-разметка внутри строки/фрагмента:
  - emphasis: `*bold*`→`BOLD`, `/italic/`→`ITALIC`, `_under_`→`UNDERLINE`,
    `+strike+`→`STRIKE`, `~code~`→`CODE`, `=verb=`→`VERBATIM`; границы — по
    правилам Org (открывающий маркер после начала строки/пробела/пунктуации,
    закрывающий — перед пробелом/пунктуацией/концом), маркеры в спан НЕ
    входят (красится только содержимое); вложенность не поддерживается
    (внешний спан выигрывает);
  - ссылки: `[[target][label]]`, `[[target]]`, `<http(s)://…>`, голый
    `http(s)://…` → `LINK` (спаны хранят target для кликабельности —
    `data class OrgLinkSpan(start, end, target)` отдельным списком либо
    расширение span'а — на усмотрение реализации, но API обязан отдать target);
  - таймстампы `<…>`/`[…]` с датой → `TIMESTAMP`.
- **FR-A5.** Инварианты (тестируются): спаны не пересекаются; все offsets в
  пределах текста; пустой/мусорный вход → пустой список, без исключений;
  результат детерминирован.
- **FR-A6.** Сканер не зависит от Android/Compose; `TodoKeywordSet` передаётся
  параметром (дефолт `TodoKeywordSet.DEFAULT`).

### 5.2. Палитра (FR-B, `:app/ui/theme`)

- **FR-B1.** `data class OrgFaces(...)` — по цвету/стилю на лицо (таблица
  §5.5); `LocalOrgFaces` (`staticCompositionLocalOf`) предоставляется в
  `AndromacsTheme` (light/dark от `darkTheme`).
- **FR-B2.** Маппинг `OrgFace → SpanStyle` — чистая функция
  `OrgFaces.spanStyle(face, level)` в `:app`, используется и редактором, и
  outline, и agenda (S-031) — единственный источник стилей.

### 5.3. Редактор (FR-C)

- **FR-C1.** `BasicTextField` в `EditorScreen` получает
  `visualTransformation` — `OrgHighlightTransformation(spans)`: возвращает
  `AnnotatedString` **той же длины** с `OffsetMapping.Identity` (текст не
  меняется — курсор, выделение, `getOffsetForPosition` в date-picker-жесте
  T-136, autofill, оконные координаты не затрагиваются).
- **FR-C2.** Спаны считаются от `fieldValue.text` (текст окна) через
  `remember(text, todoKeywords) { scanBlock(text.lines(), …) }`; пересчёт
  синхронный на рекомпозиции (окно ограничено ADR-0020). `TodoKeywordSet`
  пробрасывается в редактор из контейнера (как в OutlineRoute).
- **FR-C3.** Стиль поля остаётся monospace; **размер шрифта не меняется**
  (только цвет/жирность/курсив/подчёркивание/фон) — иначе плывёт раскладка и
  `lineHeightPx`.
- **FR-C4.** Guard патологий: строка окна длиннее 10 000 символов → эта строка
  без inline-скана (только блочное лицо); окно целиком > 20 000 строк →
  подсветка отключается (plain). Журнал: `perf.editor.highlight` (мс, число
  строк, число спанов) — `AppLog.measure`, не чаще 1 раза на публикацию окна
  и 1 раза на N=20 правок (не на каждый keystroke).
- **FR-C5.** Клавиатурный набор/оконная механика не изменяются: E2E-флоу 90
  (побайтовая проверка) обязан проходить без изменений текста.

### 5.4. Outline (FR-D)

- **FR-D1.** `TodoBadgeChip` заменяется текстом: ключевик —
  `TODO_KEYWORD`/`DONE_KEYWORD` лицо (жирный цветной текст, без Surface/чипа);
  done-задачи: текст заголовка — лицом `HEADLINE_DONE` (приглушённый
  оливковый, как org-agenda-done).
- **FR-D2.** `TagChip`/`FlowRow` тегов заменяются одним `Text` с
  `:tag1:tag2:` (жирный, лицо `TAGS`) в конце строки заголовка (после title,
  как в Emacs). Теги в outline — некликабельны (как сейчас).
- **FR-D3.** Заголовок (title): цвет уровня `HEADING(level)` (жирный) +
  inline-лици (emphasis, ссылки — кликабельность сохраняется текущим
  механизмом `linkedTitle`/`onLinkClick`; сканер отдаёт target'ы).
- **FR-D4.** `BodySection`: текст с inline-лицами (emphasis/ссылки —
  некликaбельны в body, только стиль; таймстампы — `TIMESTAMP`).
- **FR-D5.** `PlanningSummary`: `SCHEDULED:`/`DEADLINE:`/`CLOSED:` —
  `SPECIAL_KEYWORD`, даты — `TIMESTAMP`, подчёркивание; просроченный
  scheduled/deadline (дата < сегодня) — лицом `WARNING`.
- **FR-D6.** `PropertiesSection` (раскрытые свойства): ключи — `DRAWER`.
- **FR-D7.** Шеврон, отступы, folding, clock-итоги, testTag'и строк —
  сохраняются; testTag'и чипов не были публичным контрактом — удаляются вместе
  с чипами.

### 5.5. Таблица лиц и палитры

Стиль: B=bold, I=italic, U=underline, S=strikethrough, bg=фон. Значения —
приближение дефолтов Emacs (light — Emacs -Q на светлом фоне; dark — подбор
для контраста на тёмном), корректировка по скриншотам — в рамках задач M38.

| Face | Emacs-референс | Light | Dark | Стиль |
|---|---|---|---|---|
| `HEADING(1..8)` | org-level-1..8 (outline-1..8) | L1 `#0000CC`, L2 `#A0522D`, L3 `#7D26CD`, L4 `#B22222`, L5 `#228B22`, L6 `#8B4513`, L7 `#556B2F`, L8 `#2F4F4F` | L1 `#79A8FF`, L2 `#E0A878`, L3 `#C792EA`, L4 `#FF7B72`, L5 `#7EE787`, L6 `#D2A477`, L7 `#A3B95F`, L8 `#8FB8B8` | B |
| `TODO_KEYWORD` | org-todo (red1) | `#FF0000` | `#FF6B6B` | B |
| `DONE_KEYWORD` | org-done (forest green) | `#228B22` | `#7EE787` | B |
| `HEADLINE_DONE` | org-agenda-done (OliveDrab) | `#6B8E23` | `#98C379` | — |
| `TAGS` | org-tag | наследует fg | наследует fg | B |
| `TIMESTAMP` | org-date (underline) | `#A31515` | `#E3B341` | U |
| `SPECIAL_KEYWORD` | org-special-keyword (RosyBrown) | `#BC8F8F` | `#D4A5A5` | — |
| `LINK` | org-link (button) | `#0000EE` | `#79A8FF` | U |
| `COMMENT` | font-lock-comment (Firebrick) | `#B22222` | `#9AA5B1` | — |
| `META_LINE` | org-meta-line | `#B22222` | `#9AA5B1` | — |
| `DRAWER` | org-drawer (SlateBlue) | `#6A5ACD` | `#A9A3F2` | — |
| `BLOCK_DELIM` | org-meta-line | `#B22222` | `#9AA5B1` | — |
| `BLOCK_BODY` | org-block (grey bg) | fg default, bg `#F0F0F0` | fg default, bg `#26262C` | — |
| `CODE` | org-code (shadow) | `#595959` | `#9DA5B4` | — |
| `VERBATIM` | org-verbatim | `#595959` | `#9DA5B4` | — |
| `LIST_BULLET` | org-list-dt | наследует fg | наследует fg | B |
| `PRIORITY` | org-priority | наследует fg | наследует fg | — |
| `BOLD/ITALIC/UNDERLINE/STRIKE` | org-bold/-italic/… | наследует fg | наследует fg | B / I / U / S+`#808080` |
| `SCHED` | org-sched (Magenta3) | `#CD00CD` | `#E580E5` | — (S-031) |
| `UPCOMING_DEADLINE` | org-upcoming-deadline (firebrick) | `#B22222` | `#FF7B72` | — (S-031) |
| `WARNING` | org-warning (red1) | `#FF0000` | `#FF6B6B` | B |
| `AGENDA_STRUCTURE` | org-agenda-structure | onSurface | onSurface | B (S-031) |

## 6. Нефункциональные требования

- **NFR-1.** Подсветка окна в редакторе: пересчёт спанов ≤ 8 мс на типичном
  окне (≤ 400 строк) на эмуляторе arm64; кадр набора не теряет (≤ 16 мс
  суммарно на UI-потоке). Проверка — `perf.editor.highlight` + E2E 90.
- **NFR-2.** Сканер линейный O(символов), безcatastrophic backtracking в
  регулярках (вход — пользовательские файлы; fuzz-тест: 500 случайных строк —
  без зависаний > 100 мс).
- **NFR-3.** Работает без Rust-библиотеки и без Emacs: сканер — чистый Kotlin,
  не зависит от `NativeOrgParser` (NFR-14 в силе: подсветка не может стать
  причиной падения; любое исключение сканера в UI-слое гасится → plain-текст).
- **NFR-4.** Outline: спаны заголовка/body мемоизируются `remember(…)`;
  открытие `home.org` (10 831 строка) не деградирует относительно замеров M14
  (perf.outline.load ≤ 100 мс тёплый — лица не добавляют проходов по документу,
  красятся только видимые строки LazyColumn).

## 7. UX/UI требования

- Палитра — таблица §5.5; светлая/тёмная тема переключаются системно.
- Редактор: monospace сохраняется; фон блоков различим в обеих темах; маркеры
  emphasis не красятся (дефолт Emacs).
- Outline: строка заголовка — шеврон, ключевик-текст, приоритет `[#A]`,
  title цветом уровня, `:tags:` жирным в конце; body — под заголовком с
  лицами; planning-строка — лицами (§5.4).
- Доступность: цвет не единственный носитель смысла (жирность/подчёркивание
  дублируют); contentDescription шеврона сохраняется.

## 8. Edge cases

| Случай | Поведение |
|---|---|
| Незакрытый emphasis (`*bold` до конца строки) | спана нет, текст plain |
| Незакрытый `#+BEGIN_SRC` | всё до конца фрагмента — `BLOCK_BODY` |
| Drawer без `:END:` | до конца фрагмента — `DRAWER`-состояние (body внутри — plain) |
| Ключевик не из `TodoKeywordSet` | plain-текст (лица TODO/DONE нет) |
| Заголовок уровня > 8 | лицо `HEADING(8)` |
| Emphasis внутри ссылки/таймстампа | внешний спан выигрывает (без вложенности) |
| `*` в начале строки без пробела (`*bold*` как вся строка) | НЕ заголовок (правило Org: `**` + пробел/конец); inline |
| Строка > 10 000 символов (окно редактора) | inline-скан строки пропускается (FR-C4) |
| Пустой документ / пустые строки | пустые спаны, без исключений |
| CRLF в тексте окна | сканер работает по `\n`; `\r` входит в спаны как обычный символ (оффсеты не плывут) |
| Сканер бросил исключение | UI ловит → plain-текст + `AppLog.event("ui.faces.scanner_error")` |

## 9. Security / Privacy

- Сканер обрабатывает только текст, уже загруженный в зеркало/окно; никаких
  новых IO/сетевых путей. ReDoS-защита (NFR-2, fuzz-тест).

## 10. Performance

- `perf.editor.highlight` (мс/строки/спаны) — журнал; бюджет NFR-1.
- `perf.outline.*` не ухудшается (NFR-4); спаны строк outline считаются на
  связку ( LazyColumn) только для видимых элементов.

## 11. Изменения в архитектуре

- `:core:parser` (pure JVM): `OrgFace.kt` (enum+span), `OrgFaceScanner.kt`,
  тесты `OrgFaceScannerTest.kt` (+fuzz). Новых модулей нет.
- `:app/ui/theme`: `OrgFaces.kt` (палитра + `LocalOrgFaces` +
  `spanStyle(face, level)`), правка `Theme.kt`.
- `:app/feature/editor`: `EditorScreen.kt` (+`OrgHighlightTransformation` —
  новый файл в feature/editor), проброс `TodoKeywordSet`.
- `:app/feature/outline`: `OutlineScreen.kt` — чипы → лица.
- Модель (`OrgDocument`, Rust, индекс, Room) не меняется.

## 12. План реализации

1. **T-167** — сканер + модель спанов в `:core:parser`, JVM-тесты (incl.
   fuzz-инварианты). Независим, можно параллельно с M37.
2. **T-168** — палитра `OrgFaces` + `LocalOrgFaces` + `spanStyle()` в
   `:app/ui/theme` (зависит от T-167: enum лиц).
3. **T-169** — outline: чипы → Emacs-текст, лица заголовков/body/planning
   (зависит от T-168 и T-165 — OutlineScreen правится после жестов S-032).
4. **T-170** — редактор: `VisualTransformation` + guard'ы + perf-событие
   (зависит от T-167, T-168; EditorScreen не пересекается с T-169).
5. **T-175** — полный регресс (check.sh + Maestro) и визуальная проверка
   скриншотами на эмуляторе.

## 13. Критерии приёмки

- **AC-1.** `:core:parser:test` зелёный; ≥ 25 новых тестов сканера
  (классификация строк, inline, инварианты, fuzz, edge cases §8).
- **AC-2.** Редактор: E2E 90 (`90_editor_large_typing` + `check-90.sh`) PASS
  **без изменений** — побайтовость набора доказывает, что transformation не
  меняет текст; набор 20 символов без деградации латентности (журнал
  `perf.editor.highlight` ≤ 8 мс на окно 400 строк).
- **AC-3.** Outline: чипов нет; `TODO` красный жирный, done-ключевик зелёный,
  заголовок done-задачи оливковый, `:tags:` жирным в конце строки, title
  цветом уровня, emphasis в title/body отрисован (скриншоты light+dark).
- **AC-4.** Ссылки в заголовках outline кликабельны (регресс T-107/S-018).
- **AC-5.** `scripts/check.sh` — SUCCESS; lint 0 errors; существующие JVM-тесты
  не сломаны.
- **AC-6.** Тёмная тема: палитра dark применяется, контраст читаем
  (скриншоты).

## 14. Тест-кейсы

- TC-1 (unit): `* TODO Задача :tag:` → HEADING(1)+TODO_KEYWORD+TAGS-спаны.
- TC-2 (unit): `** DONE x` c `TodoKeywordSet.DEFAULT` → DONE_KEYWORD.
- TC-3 (unit): `#+BEGIN_SRC … #+END_SRC` → BLOCK_DELIM×2 + BLOCK_BODY между.
- TC-4 (unit): `*bold* /it/ _u_ +s+ ~c~ =v=` → 6 inline-спанов, маркеры вне.
- TC-5 (unit): `[[https://x][label]]` → LINK-спан(ы) + target в link-модели.
- TC-6 (unit): `SCHEDULED: <2026-11-14 Fri>` → SPECIAL_KEYWORD + TIMESTAMP.
- TC-7 (unit/fuzz): 500 случайных строк → инварианты FR-A5, < 100 мс.
- TC-8 (unit, `:app`): `OrgFaces.spanStyle` покрывает все лица без исключений.
- TC-9 (instrumented/E2E): флоу 90 — побайтовость (AC-2).
- TC-10 (E2E/ручная): скриншоты outline+редактор light/dark (AC-3/AC-6).

## 15. Зависимости

- От: S-032/T-165 (жесты — порядок правок `OutlineScreen.kt`), S-021
  (`TodoKeywordSet`), ADR-0020 (окно).
- Зависят: S-031 (agenda использует палитру и сканер), M39.

## 16. Open Questions

- **OQ-S030-1 (локальный).** Точные оттенки уровней 2–8 и dark-палитры —
  калибровка по скриншотам Emacs -Q; правки в пределах задач M38 без amend
  спеки (таблица — отправная точка).
- **OQ-S030-2 (локальный).** Переход на Rust tree-sitter-спаны (вариант E2):
  критерий пересмотра — если качества строчного сканера не хватит (вложенный
  emphasis, таблицы) или perf-бюджет NFR-1 будет систематически превышен.
- Настройка лиц пользователем (org-faces customization) — возможная будущая
  спека, здесь не планируется.
