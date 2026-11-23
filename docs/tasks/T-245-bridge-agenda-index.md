# T-245: agenda/build моста из in-memory индекса (пустой query) + selftest-паритет (M55)

- **ID:** T-245
- **Статус:** `todo`
- **Milestone:** M55
- **Связь со спецификацией:** S-042 FR-1 (AC-2 спеки); amend S-011
- **Обоснование выбора движка:** `Emacs-sidecar` — внутренняя оптимизация
  моста (индекс уже существует), провод S-008 v1 не меняется (ADR-0017 §4,
  R-ENGINE).

## Контекст

Дефолтный вид agenda после T-246 становится нативным, но метод `agenda/build`
моста остаётся дорогим: `andromacs-bridge--agenda`
(`app/src/main/assets/emacs/andromacs-bridge.el` :980-997) на каждый вызов
заново прогоняет `org-map-entries` по всем файлам зеркала (`--headlines`
:301-328), затем JSON-кодирует до 2000 записей (177–346 мс на корпусе
владельца). In-memory индекс моста (`--index` :109-110, `file/index`/
`file/changed`) для agenda не используется.

Готовый паттерн — `--outline-items` (:999-1021): пустой query →
`--cached-headlines` (:355-364, mtime-свежесть: файл изменён снаружи →
перечитывается через `--index-file`), непустой MATCH → прежний скан.

Версия моста сейчас **5** (:81-89); становится **6** (аддитивно, протокол
`protocolVersion "1"` не меняется). В draft S-042 ошибочно указана «3» —
исправлено при acceptance.

## Описание работы

1. **`andromacs-bridge--agenda`**: при `match = nil` брать заголовки из
   `(andromacs-bridge--cached-headlines path)` вместо
   `(andromacs-bridge--headlines (andromacs-bridge--file-name path) nil)`.
   Непустой MATCH — прежний путь (`--headlines file match`), семантика org
   не воспроизводится из индекса (FR-1.2). Фильтр `--active-p`, формат
   `--agenda-entry` (:971-978), лимиты (2000/60000), `--bounded`,
   `truncated` — БЕЗ изменений (FR-1.3).
2. **Версия моста 5→6**: `andromacs-bridge-version` + строка истории в
   docstring: «6 = agenda/build (empty query) from the in-memory index
   (S-042 FR-1, T-245)».
3. **Selftest** (`emacs/tests/andromacs-bridge-self-test.el`):
   - проверка версии :344-345 → `andromacs-bridge 6`;
   - **паритет индекс/скан** (FR-1.4): entries `agenda/build` (пустой query,
     лимиты подняты как в golden-блоке :354-355) == entries, построенные
     прямым сканом (`--headlines` + `--active-p` + `--agenda-entry` по
     `--org-files`) — состав/порядок/даты/todo;
   - **mtime-свежесть**: новый bridge-only фикстура
     `emacs/tests/fixtures/agenda-mtime.org` (+ строка `cp` в
     `scripts/emacs-bridge-selftest.sh` по образцу capture/refile-фикстур
     :86-91): первый `agenda/build` → правка staged-копии (дописать активный
     TODO-заголовок; mtime должен отличаться — `set-file-times` или пауза) →
     второй `agenda/build` содержит новую запись;
   - **бюджет FR-1.5**: тёплый (второй, индекс горячий) `agenda/build`
     ≤50 мс — замер `float-time` вокруг вызова, assert; холодный первый
     вызов может быть дольше (бюджет только тёплый). Числа холодный/тёплый —
     в отчёт этого файла.
   - существующие блоки (golden agenda, byte budget, MATCH-запросы,
     file/index+changed, лимиты) — зелёные без изменений семантики.
4. **Прогон selftest на эмуляторе** до зелёного (команда ниже). Требуется
   установленный debug-APK и распакованные данные Emacs («open the app,
   enable engine once»): если данных нет — `.maestro/run.sh --device
   emulator-5554 --only 00,86 --keep-emulator` (флоу 86 включает движок),
   затем selftest. Эмулятор: переиспользовать поднятый (тёплый контур);
   если не поднят — поднимает run.sh.

## Acceptance criteria

- AC-1: пустой query → индекс; паритет с прямым сканом на фикстурах
  (selftest-проверка зелёная).
- AC-2: mtime-свежесть подтверждена selftest (внешняя правка → запись
  обновилась); `file/index`/`file/changed` работают как раньше.
- AC-3: MATCH-путь не изменился (существующие query-проверки зелёные).
- AC-4: тёплый `agenda/build` ≤50 мс на эмуляторе (число в task-файле);
  лимиты/truncated без изменений (существующие проверки зелёные).
- AC-5: `hello`/`status` сообщают `andromacs-bridge 6`; `protocolVersion`
  остался `"1"`.

## Definition of done

- AC выполнены; selftest зелёный; сборка не сломана.
- Обновлены: этот файл (отчёт, замеры, «Круги: N; модель»), STATE/BACKLOG/
  CHANGELOG — primary.
- Коммиты — Conventional Commits (исполняет primary после ревью).

## Необходимые тесты

- selftest моста (все существующие + новые проверки паритета/mtime/бюджета).
- Kotlin-код НЕ меняется → JVM-тесты не требуются (страховка:
  `:app:testDebugUnitTest` по желанию, если задет assets-пайплайн).

## Команды проверки

```bash
# эмулятор + установленный APK + данные движка (если ещё нет):
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  .maestro/run.sh --device emulator-5554 --only 00,86 --keep-emulator
ANDROID_HOME="$HOME/Library/Android/sdk" ./scripts/emacs-bridge-selftest.sh --serial emulator-5554
```

## Риски

- Параллельная T-246 гоняет Maestro на том же эмуляторе (`run.sh` делает
  `pm clear` перед каждым флоу — стирает данные движка и установленный APK).
  Если selftest падает с «not installed»/«data is not extracted» — это
  environmental: повторить установку/включение движка и прогон, НЕ править
  код ради этого (docs/testing-flaky.md).
- mtime-проверка: гранулярность mtime файловых систем — использовать
  `set-file-times` с явным сдвигом, не надеяться на sleep.

## Запреты

- Провод-протокол S-008, формат записей, лимиты, MATCH-семантику — не менять.
- Kotlin-код приложения/модулей — не менять (задача bridge-only).
- Новые фикстуры в `test-fixtures/org/` НЕ добавлять (Rust golden-тесты
  сканируют всю директорию) — только `emacs/tests/fixtures/`.
- Не коммитить; не останавливать демоны/эмулятор (тёплый контур).
- В отчёте: `memory_pressure -Q` (free %).

## Зависимости

- От: S-011 (мост), T-232 (`:done`-флаг индекса). На: — (параллельна T-246,
  файлы не пересекаются, R-PARALLEL).

## Оценка сложности

M (elisp + selftest + замер на эмуляторе — executor-pro, R-MODEL)

## Затронутые файлы

- `app/src/main/assets/emacs/andromacs-bridge.el`
- `emacs/tests/andromacs-bridge-self-test.el`
- `emacs/tests/fixtures/agenda-mtime.org` (новый)
- `scripts/emacs-bridge-selftest.sh` (cp новой фикстуры)

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-23 | Создано (primary): S-042 accepted («apply»), план §12 п.1 |
