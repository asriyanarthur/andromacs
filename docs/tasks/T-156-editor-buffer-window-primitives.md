# T-156: Оконные примитивы EditorBuffer — O(window) чтение и правка с сохранением концов строк

- **ID:** T-156
- **Статус:** `done` (2026-11-14 — реализовано: O(window) `windowText`,
  `replaceWindowEditPreservingEndings`, тестовый seam счётчика чтений;
  `:core:editor:test` — 202 теста, 0 failures)
- **Milestone:** M36
- **Связь со спецификацией:** [S-029](../specs/S-029-windowed-editor.md) FR-2;
  [ADR-0020](../adr/0020-windowed-editor.md) §3; детали — T-155 §6
- **Обоснование выбора движка (ADR-0017 §4):** нативно — операция на модели
  редактора; Emacs не участвует.

## Контекст

Для оконного редактора нужны: `windowText`, собирающий строку **только**
диапазона (сейчас — `text().substring(...)`, O(документа) ~400 КиБ аллокаций
на сдвиг окна), и additive-правка окна, сохраняющая **исходные разделители
неизменённых строк внутри окна** (текущий `replaceWindow` нормализует концы
всех строк окна — тест `mixed endings outside…` это фиксирует; старый API не
меняем, S-017-тесты остаются).

## Описание работы

По T-155 §6 (T-156): `core/editor` — O(window) `windowText`; новый
`replaceWindowEditPreservingEndings` (имя уточнить): парсит новый текст окна,
неизменённым строкам — исходные endings, изменённым/новым — `lineEndingStyle`;
EOF/финальный newline — правила `replaceWindow`; empty-range вставка без
`text()`. Полный контракт и AC — в T-155 §6.

## Acceptance criteria (из T-155 §6)

- AC-1: `windowText` эквивалентен старому на 11 фикстурах (все/сэмпл окон).
- AC-2: mixed-endings — неизменённые строки окна байт-в-байт, изменённые —
  стиль документа, вне окна — байт-в-байт.
- AC-3: BOM/CRLF/no-final-newline/insert/delete/empty-at-EOF покрыты.
- AC-4: `:core:editor:test` и S-017-тесты зелёные; проба T-150 не меняется.
- AC-5: вставка в границу окна не строит `text()` (тест-счётчик чтений).

## Definition of done

- AC выполнены; обновлён только этот файл (STATE/BACKLOG/CHANGELOG — primary
  при закрытии M36); коммит — primary.

## Необходимые тесты

- `WindowEditingTest` (новый) + дополнения `EditorWindowTest` — по AC-1…AC-5.

## Риски

- Расхождение старого/нового пути на edge-кейсах концов строк → митигация:
  табличные тесты на 11 фикстурах × окна.

## Зависимости

- От: —; на: T-157 (семантика offset'ов), T-158/T-159.

## Оценка сложности

M

## Затронутые файлы

- `core/editor/src/main/.../EditorBuffer.kt`, тесты `core/editor/src/test/...`

## Запреты

- НЕ менять UI/VM; НЕ менять семантику существующего `replaceWindow`; НЕ
  добавлять зависимости; НЕ запускать check.sh/эмулятор (гейт — T-161);
  НЕ коммитить; docs — только свой task-файл.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-14 | Создано (спайк T-155, ADR-0020) |
| 2026-11-14 | Реализовано (T-156): см. отчёт ниже |

## Отчёт реализации (2026-11-14)

**Изменённые/новые API `EditorBuffer`:**

- `fun windowText(window: EditorWindow): String` — переписан на O(window):
  собирает строку из `lines`/`endings` диапазона (`StringBuilder`), без
  `text()`/`substring`. Байт-в-байт эквивалентен старому, включая одиночный
  `\r` в содержимом строки (нормализуется только при его наличии).
- `fun replaceWindowEditPreservingEndings(window: EditorWindow, text: String):
  WindowEdit` (новый) — additive-запись: неизменённые (по тексту строки) prefix/
  suffix-строки окна сохраняют исходные разделители; изменённые/новые — 
  `lineEndingStyle`; EOF/финальный newline — правила `replaceWindowEdit`;
  empty-range — вставка по списку строк без `text()`; возвращает `WindowEdit`
  (окно как у `replaceWindowEdit`, для T-157/T-159).
- `internal val EditorBuffer.textBuildCount: Int` + инкремент в `text()` —
  тестовый seam AC-5 (проверка, что оконные операции не сериализуют документ).
- KDoc `EditorWindow.kt` дополнен ссылкой на additive-API.

`replaceWindow`/`replaceWindowEdit` не менялись; S-017-тесты (`EditorWindowTest`)
и проба `EditorLargeFileProbeTest` — без правок.

**Тесты:** новый `WindowEditingTest` (20 тестов): эквивалентность `windowText`
старому алгоритму на 13 фикстурах × сэмпл окон + mixed/lone-CR синтетика;
mixed-endings внутри окна (prefix/suffix/удаление), BOM/CRLF/no-final-newline,
insert/delete/empty-at-EOF, счётчик чтений для window-операций, эквивалентность
нового API старому на однородных документах.

**Проверка:** `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew :core:editor:test`
— BUILD SUCCESSFUL, 202 теста, 0 failures.

**Отклонения:** нет. `:app`/`check.sh` не запускались (запрет задачи).
