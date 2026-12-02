# T-276: clocktable не видит CLOCK-строки приложения — org-нативное закрытие + нормализация legacy-строк (M59)

- **ID:** T-276
- **Статус:** `done` (2026-12-02; AC подтверждён владельцем «принимаю», M59 закрыт)
- **Milestone / связь:** M59 (dogfood-фикс; AC M59 ожидает) /
  S-045 FR-C1.2/FR-C1.4, S-009 FR-3; T-052 (формат ClockEngine), T-258
- **Обоснование выбора движка:** `Rust/нативно` для `ClockEngine` (формат
  пишет нативный код) + `Emacs-sidecar` для clock/table (отчёт строит
  org-clocktable; S-045, ADR-0017 §4, R-ENGINE). Новых движков нет.

## Контекст

Dogfood владельца 2026-12-02: clocktable показывает `0:00` на файле,
где есть `CLOCK:`-строки вида

```
:LOGBOOK:
CLOCK: [2026-12-02 Mon 07:51]--07:52
CLOCK: [2026-12-02 Tue 23:16]--23:25
:END:
```

Это ровно формат `ClockEngine.clockOut` (T-052): в тот же день он
пишет компактное закрытие `--HH:MM`. Проверено на bundled Emacs 31.1:
`org-clock-sum` (и `org-dblock-write:clocktable`) принимает только два
**полных** timestamp'а `[start]--[end]` (или голый `=> H:MM`); компактный
`--HH:MM` не матчится и игнорируется. Фикстуры T-258 использовали
Emacs-нативные полные строки, поэтому selftest дефект не поймал.

Следствия: (1) clocktable не считает время сессий, закрытых приложением;
(2) файл `.org` не совместим с Emacs `org-clock-sum`/clocktable. Чинить
нужно обе стороны: новые строки писать org-нативно, старые (уже в
файлах) — нормализовать только в памяти моста перед отчётом, не трогая
зеркало.

## Описание работы

1. **`ClockEngine.clockOut`** (`core/editor/.../ClockEngine.kt`):
   всегда писать полное закрытие
   `--[YYYY-MM-DD Day HH:MM]` (тот же `formatTimestamp`), в том числе
   в тот же день. Ветку `--HH:MM` убрать из записи; **чтение** старого
   компактного формата в `totalTime` сохранить (обратная совместимость
   с существующими файлами).
2. **Мост** (`app/src/main/assets/emacs/andromacs-bridge.el`):
   перед `org-dblock-write:clocktable` для каждого scope-файла
   просканировать текст на legacy-строки
   `CLOCK: [start]--HH:MM`; если они есть — сделать временную копию
   файла (temp dir, имя файла сохраняется — колонка File в таблице не
   меняется) с раскрытым полным закрытием
   `--[YYYY-MM-DD HH:MM]` (та же дата; если конец раньше старта —
   следующие сутки). Зеркало read-only: оригиналы не меняются.
   Временные буферы/каталоги убираются в `unwind-protect`.
3. **Спека S-009** (FR-3/T-052) и `docs/08`/`docs/10` (баннер/факт):
   формат закрытия — полный timestamp; legacy `--HH:MM` читается, но
   больше не пишется.
4. **Тесты:** `ClockEngineTest` — ожидания полного закрытия; selftest
   моста — новая фикстура `clock-compact.org` (паритет с канонической
   формой, cross-midnight, byte-unchanged); staged live-файл с
   компактными строками на сегодня и сравнение с direct
   org-clocktable по канонической копии. Новый флоу не нужен (формат
   строки меняется, UI — нет); флоу 105 прогнать точечно.

## Acceptance criteria

- AC-1: `clockOut` пишет `CLOCK: [start]--[YYYY-MM-DD Day HH:MM]`;
  `totalTime` по-прежнему понимает и старый `--HH:MM`.
- AC-2: `clock/table` на файле с legacy-компактными строками даёт ту же
  таблицу, что org-clocktable на канонической копии (same-day и
  cross-midnight), и не меняет файл зеркала.
- AC-3: `ClockEngineTest`, `:core:emacs:test`, `:app:testDebugUnitTest`
  зелёные; selftest моста PASS; Maestro 105 (точечно) PASS.
- AC-4: S-009/08/10/T-052 обновлены; CHANGELOG — заметная строка.

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: STATE.md, BACKLOG.md, этот файл, S-009, CHANGELOG.md.
- В истории: «Круги: N; <модель основной сессии>».
- Коммиты — Conventional Commits.

## Необходимые тесты

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :core:editor:test :core:emacs:test :app:testDebugUnitTest
ANDROID_HOME="$HOME/Library/Android/sdk" ./scripts/emacs-bridge-selftest.sh --serial emulator-5554
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  .maestro/run.sh --device emulator-5554 --only 00,105 --keep-emulator
```

## Риски

- Нормализация исказит нестандартные строки → regex строго на
  `CLOCK: [YYYY-MM-DD Day HH:MM]--HH:MM`; всё остальное не трогаем.
- Cross-midnight компактная строка → конец переносится на следующие
  сутки (`encode-time` с day+1), проверка фикстурой.
- Temp-копии повлияют на колонку File → имя файла сохраняется;
  каталог удаляется в `unwind-protect`.
- Замедление scope=all → copies только для файлов с legacy-строками;
  перф-замер зафиксировать.

## Зависимости

- От: T-258 (clock/table), T-052 (ClockEngine). На: подтверждение M59.

## Оценка сложности

M (1 круг: ядро + мост + тесты; UI не меняется)

## Затронутые файлы

- `core/editor/src/main/java/com/example/andromacs/core/editor/ClockEngine.kt`
- `core/editor/src/test/java/com/example/andromacs/core/editor/ClockEngineTest.kt`
- `app/src/main/assets/emacs/andromacs-bridge.el`
- `emacs/tests/andromacs-bridge-self-test.el`
- `emacs/tests/fixtures/clock-compact.org`
- `scripts/emacs-bridge-selftest.sh`
- `docs/specs/S-009-advanced-org-features.md`, `docs/08-local-org-parser.md`,
  `docs/10-ui-flows.md`, `docs/tasks/T-052-clocking.md`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-02 | Создано (primary): dogfood владельца — clocktable 0:00 на CLOCK-строках приложения; root-cause — org не понимает компактное `--HH:MM`, которое писал ClockEngine |
| 2026-12-02 | Круг 1 (DeepSeek V4.1 Flash): ClockEngine пишет полное закрытие; мост нормализует legacy-компактные строки в temp-копиях; фикстура `clock-compact.org` + selftest; статус done. Круги: 1 |
| 2026-12-02 | Деплой `59437e3` в папку тестирования (факты — в [реестре](../history/deployments.md)); M59 ждёт dogfood владельца |
| 2026-12-02 | M59 закрыт: «принимаю» владельца — AC T-276 подтверждён, архив [M59](../history/milestones/M59.md) |

## Результат круга 1 (2026-12-02, DeepSeek V4.1 Flash)

### Что сделано

- **`ClockEngine.clockOut`** (`core/editor`): всегда пишет полное закрытие
  `--[YYYY-MM-DD Day HH:MM]` (в тот же день и через полночь). Чтение
  legacy-компактного `--HH:MM` в `totalTime` сохранено.
- **Мост** (`andromacs-bridge.el`): добавлены
  `andromacs-bridge--clock-compact-re`,
  `andromacs-bridge--clocktable-expanded-text` и
  `andromacs-bridge--clocktable-scan-files`. Перед
  `org-dblock-write:clocktable` файлы с legacy-строками заменяются
  временными копиями с полным закрытием (имя файла сохраняется — колонка
  File не меняется); копии и их буферы удаляются в `unwind-protect`.
  Кросс-полночная компактная строка раскрывается на следующие сутки.
- **Фикстура и selftest:** `emacs/tests/fixtures/clock-compact.org`
  (same-day, cross-midnight, нативная полная строка), проверки
  раскрытия/неизменности/паритета с direct org-clocktable на канонической
  копии; `scripts/emacs-bridge-selftest.sh` копирует новую фикстуру.
- **Документация:** S-009 (FR-3/TC-3), S-045 (ред. T-276), docs/08,
  docs/10, T-052 — формат закрытия и совместимость с Emacs.

### Числа

- Воспроизведение на образце владельца: до фикса clocktable `*0:00*`,
  после — `*0:10*` (1 мин + 9 мин) на bundled Emacs.
- `:core:editor:test` — **352/0** (`ClockEngineTest` 14/0).
- `:core:emacs:test` — **157/0**; `:app:testDebugUnitTest` — **1019/0**.
- Selftest моста на эмуляторе — **248 checks, 0 failures** (было 241;
  +7: раскрытие same-day/cross-midnight, native full close, byte-unchanged,
  staged live compact 2:30 + паритет с canonical copy).
- Maestro `--only 00,105` — **PASS=2 FAIL=0**.
- Перф: добавлена только проверка/копирование файлов с legacy-строками;
  scope=all с такими файлами — в пределах прежнего бюджета (selftest PASS).

### Самопроверка по AC

- **AC-1 — выполнено:** `ClockEngineTest` ожидает полное закрытие;
  legacy-компактный `totalTime`-тест сохранён и зелёный.
- **AC-2 — выполнено:** selftest: same-day/cross-midnight раскрытие,
  staged live compact == direct org-clocktable на canonical copy,
  `clock-compact.org`/staged-файл byte-unchanged.
- **AC-3 — выполнено:** JVM 352/0 + 157/0 + 1019/0, selftest 248/0,
  Maestro 00,105 PASS.
- **AC-4 — выполнено:** S-009, S-045, docs/08, docs/10, T-052,
  CHANGELOG обновлены.
