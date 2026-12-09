# T-359: Парсер — несколько planning-ключей в одной строке (дефект гейта M84)

- **ID:** T-359
- **Статус:** `done` (коммит `cf02f34`; 2 круга — круг 2: T-1/T-3/T-4 ревью;
  cargo test 23/0 (вкл. merged-reparse), JVM-страж deadline-wins, флоу 81 PASS;
  полный гейт M84 — T-357)
- **Milestone / связь:** M84 / [S-062](../specs/S-062-agenda-keymap-parity.md) AC-1
  (предсуществующий дефект эпохи S-038/T-208: `PlanningEdit.set` дописывает
  второй ключ в ту же строку «как Org», а сканер читал только первый)
- **Движок (R-ENGINE):** `нативно` (парсер Rust — модель v1, ADR-0017)

## Симптом (флоу 81, гейт M84)

`d` на строке с SCHEDULED пишет `SCHEDULED: 2019-06-01 Sat DEADLINE: <today>`
(файл/зеркало корректны), но индекс видит только SCHEDULED: строка НЕ переезжает
в «Сегодня» (deadline wins), повестка не отражает записанный DEADLINE.
`perf.index.file deadline=1` вместо 2; `ui.agenda.edit outcome=failed` нет —
запись «успешна», модель её теряет. Тот же дефект у outline/editor M-x
`org-deadline` поверх SCHEDULED и у `CLOSED: … SCHEDULED: …` (DONE-задачи).

## Root cause

`rust/org-parser/src/scanner.rs::parse_planning` возвращает ПЕРВОЕ ключевое
слово строки и весь остаток как значение; `Mode::Text` цикл ставит только его.
Org (и Emacs) допускают несколько planning-ключей в одной строке.

## Контракт фикса

- `parse_planning_all(line) -> Vec<(PlanningKind, String)>`: все ключи строки
  (SCHEDULED/DEADLINE/CLOSED, регистронезависимо), значение каждого — до
  следующего ключа (следующий ключ — только после whitespace, с ':'),
  trim как прежде. `parse_planning` = первый элемент (сигнатура прежняя).
- `Mode::Text` цикл: ставить все найденные поля (first-wins по полю — как
  сейчас). reparse использует тот же scanner — инвариант `reparse == parse`
  сохраняется без правок reparse.
- Запрещено: менять wire-контракт (поля scheduled/deadline/closed уже есть),
  golden-снапшоты (в golden-наборе `test-fixtures/org` объединённых
  planning-строк нет — проверено grep; T-1 ревью M84: две emacs-sidecar
  фикстуры `emacs/tests/fixtures/capture-olp.org`/`refile-target.org` содержат
  объединённую строку — вне golden-набора, их native-разбор меняется ожидаемо),
  поведение одиночных ключей (байт-в-байт прежний разбор).

## Файлы

- `rust/org-parser/src/scanner.rs` (+тесты в `rust/org-parser/tests/` или
  модульные — по канону crate);
- JVM-страж: `core/parser` тест — объединённая строка даёт оба поля;
  agenda-селекция выбирает DEADLINE (deadline wins);
- `.maestro/81_agenda_schedule_keys.yaml` — без правок (флоу корректен,
  упал на дефекте).

## AC

- AC-1: Rust-тесты parse_planning_all (оба ключа, CLOSED+SCHEDULED,
  регистр, одиночный ключ = прежнее поведение) зелёные; `cargo test` crate.
- AC-2: JVM-страж индекс/модели: `SCHEDULED: <old> DEADLINE: <today>` →
  planning.deadline = today; agenda-строка переезжает в «Сегодня».
- AC-3: флоу 81 проходит точечно (`--only 00,81`); инвариант reparse==parse
  и golden-снапшоты зелёные (`:core:parser:test`).

## Проверки

```bash
. scripts/env.sh
(cd rust/org-parser && cargo test)
./gradlew :core:parser:test :core:editor:test :app:testDebugUnitTest
.maestro/run.sh --only 00,81 --device emulator-5554 --no-build --keep-emulator
```

## История

| Дата | Что |
|---|---|
| 2026-12-10 | Создано по падению флоу 81 (R-E2E): root-cause — scanner читает первый planning-ключ. Круг 1 (qwen4-max). |
| 2026-12-10 | Круг 1: фикс scanner.rs (parse_planning_all + цикл Mode::Text), Rust-тесты 2 новых (cargo test crate зелёный, reparse-инвариант зелёный), JVM-страж OrgDocumentReaderTest (7/7). Доказательства падения: лог флоу 81 (шаг 21), logcat `perf.index.file deadline=1` при записанном DEADLINE, файл/зеркало на устройстве содержат объединённую строку. |
| 2026-12-10 | AC-3: флоу 81 PASS точечно (00,81; 26.9 с) после пересборки APK — строка переехала в «Сегодня», идемпотентный `s` подтверждён. Перф: index-pass 11–13 мс, agenda.query 32–34 мс. Ожидает ревью пакета и полного гейта T-357. |
| 2026-12-10 | Круг 2 (ревью M84, minor T-1/T-3/T-4): формулировка контракта про emacs-фикстуры; +6 Rust-ассертов границ (tab/leading/пустое/без colon/дубли) + first-wins тест + merged-кейс reparse-инварианта; CHANGELOG Fixed. T-2 отложен (предсуществующая асимметрия malformed-строк — отдельная задача). cargo test 23/0. |