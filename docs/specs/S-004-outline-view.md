# S-004: Outline view and local org parser v1 (M3)

- **ID:** S-004
- **Статус:** implemented (с оговоркой: `:app`/Compose/UI на устройстве не проверены —
  нет SDK; JVM-парсер/reader/folding покрыты тестами)
- **Связанные ADR:** 0009
- **Milestone:** M3

## 1. Проблема

Нет нативного разбора `.org` и навигации по заголовкам — ядро UX Org-клиента.

## 2. Цель

Построчный быстрый парсер (v1) и экран outline: дерево заголовков с уровнями, TODO, приоритетами, тегами, планированием, свойствами; folding.

## 3. Не-цель

- Таблицы/формулы, экспорт, babel, полное наследование свойств, clock table, тонкости ссылок, сложные даты (см. [docs/08-local-org-parser.md](../08-local-org-parser.md)).
- Редактирование (M4).

## 4. Пользовательские сценарии

- US-05: открыть файл → дерево заголовков.
- US-06: свернуть/развернуть заголовок.
- US-07: файл на тысячи строк — плавно.
- US-08: видеть планирование/свойства у заголовка.

## 5. Функциональные требования

- FR-1: Парсер заголовков: уровень `*+`, TODO-ключ, приоритет `[#A]`, текст, теги `:a:b:`.
  T-021: реализован `HeadlineParser.parseHeadline` в `:core:parser` с позициями; приоритет
  принимается после TODO и (совместимость с фикстурами) последним токеном title; теги —
  Unicode-буквы/цифры + `_@#%`, пустые `::` невалидны (docs/08).
- FR-2: Планирование `SCHEDULED:`/`DEADLINE:`/`CLOSED:` (даты — сырой текст в v1).
  T-022: `PlanningParser` + `Planning`; ключи case-insensitive, значение trim.
- FR-3: `:PROPERTIES:` → map ключ-значение. T-022: `PropertyParser` + `Headline.properties`;
  значения trim, дубликат ключа → последнее значение, без наследования.
- FR-4: Drawers и `#+BEGIN_SRC`…`#+END_SRC` — непрозрачные блоки (содержимое не парсится).
  T-022: `OrgParser` + `Block`; незакрытые до EOF, `:END:` вне drawer — текст; вложенность
  вне v1.
- FR-5: Позиции: `startLine`/`endLine` (0-based) у каждого заголовка. T-022: `endLine`
  эксклюзивный (следующий заголовок того же/меньшего уровня или EOF); `Block` —
  `[startLine, endLine)`.
- FR-6: Модель `Headline`/`OrgDocument` из [docs/06-data-model.md](../06-data-model.md).
  T-022: реализована (+ `blocks`), `OrgParser` строит дерево потоково.
- FR-7: Экран outline: отступ по уровню, бейджи TODO, чипы тегов, строка планирования; переход к содержимому (раскрытие).
  T-025: `OutlineScreen`/`OutlineViewModel` в `:app` (Material3, LazyColumn, свойства,
  пустое состояние); навигация Files→Outline без Compose Navigation.
- FR-8: Folding: свернуть/развернуть любой заголовок (состояние в памяти, M3).
  T-025: базовый toggle; T-026: `FoldingState` (ключ `startLine+level`),
  toggle/collapseAll/expandAll/visible, состояние в `OutlineViewModel` (in-memory,
  OQ-006), меню «Свернуть/Развернуть все».
- FR-9: Парсинг вне main thread; большие файлы — построчно, без полной загрузки.
  T-024: `OrgDocumentReader` (Path/InputStream/BufferedReader) + `OrgDocumentSource` с
  ленивыми `readLines(range)`; парсер строит весь `OrgDocument` построчно, полная
  ленивость модели — позже.

## 6. Нефункциональные требования

- 100k строк ≤ 2 с (JVM-benchmark); открытие 1 МБ ≤ 300 мс до UI.
- Не падать ни на каком входе (fuzz-lite).

## 7. UX/UI требования

- Пустой файл → «нет заголовков».
- Индикация загрузки больших файлов.
- LazyColumn с ключами; анимация folding — по возможности.

## 8. Edge cases

- Файл без финального `\n`; CRLF; BOM; Unicode/русский.
- Заголовок без пробела после звёздочек (`*TODO` не валиден → текст).
- `:END:` вне drawer; незакрытый drawer до EOF; src-блок без закрытия до EOF.
- Теги с `:`, свойства с пустым значением.
- Очень глубокое дерево (уровень 100) — не ломаемся, отступ ограничиваем визуально.

## 9. Security / Privacy

- Парсер не исполняет содержимое (src-блоки — данные, не код).

## 10. Performance

- См. [docs/11-performance.md](../11-performance.md); регрессионный порог на `large.org`.

## 11. Изменения в архитектуре

- Новый JVM-модуль `:core:parser` (ADR-0009): `OrgLineClassifier`, `HeadlineParser`, `OrgParser`, `OrgDocument`/`Headline` модели.
- `feature.outline`: ViewModel + экран.
- `core.common`: хелперы позиций.

## 12. План реализации

T-021 (заголовки) → T-022 (планирование/свойства/блоки) → T-023 (golden-тесты) → T-024 (модель/читатель) → T-025 (UI) → T-026 (folding).

## 13. Критерии приёмки

- AC-1: Golden-тесты на всех 11 фикстурах зелёные. T-023: 7 outline-снапшотов
  (`simple/todo/properties/nested/planning/unicode/links-and-blocks`), `large.org` —
  инварианты формы, 3 edge-фикстуры — поведенческие ассерты.
- AC-2: Позиции заголовков стабильны и верны (проверка на fixture со «сложным» содержимым).
- AC-3: Outline-экран показывает дерево с метаданными; folding работает.
  T-025/T-026: экран/переход Files→Outline/бейджи/теги/планирование/свойства и folding
  (`FoldingState`, toggle/collapseAll/expandAll) реализованы; `:app`/UI на устройстве
  не проверены (нет SDK). T-024: reparse равен полному разбору (фикстуры, диапазоны,
  612 случайных правок).
- AC-4: 10k заголовков — прокрутка плавная.
- AC-5: Парсер не бросает исключений на fuzz-входе.

## 14. Тест-кейсы

- TC-1 (unit): `parseHeadline` — таблица: уровни, TODO, `[#A]`, теги, пустые части.
- TC-2 (unit): планирование/свойства/drawer/src — на фикстурах.
- TC-3 (golden): снапшоты outline для `simple/todo/properties/nested/planning/unicode/links-and-blocks` — T-023 ✅ (large — инварианты).
- TC-4 (unit): edge: no-final-newline, crlf, empty, BOM.
- TC-5 (perf, JVM): `large.org` ≤ порога.
- TC-6 (unit): инкрементальный reparse диапазона строк (API v1) — T-024 ✅ (окно level-1 секции, fallback; 612 случайных правок).
- TC-7 (instrumented, позже): outline-экран: отрисовка + folding.

## 15. Зависимости

- От: S-003 (зеркало — источник чтения). На: S-005 (редактор использует позиции), S-006 (индекс), S-007 (agenda).

## 16. Open Questions

- OQ-006 (персистентность folding), OQ-007 (BOM/переносы).
