# T-077: Проба производительности на реальном `.org`-файле

- **ID:** T-077
- **Статус:** `done`
- **Milestone:** M13
- **Связь со спецификацией:** S-013 (AC-4/AC-5), docs/11-performance.md

## Контекст

До M13 приложение умело логировать, но никто не измерял, **где именно** тормозит на
реальном файле. Для проверки нужен не синтетический `large.org`, а настоящий рабочий
файл: `home.org` (~400 KiB, 10 831 строка, 1 005 заголовков, уровни 1–7, 892 TODO/DONE,
684 строки planning, 854 drawer'а `:PROPERTIES:`).

Файл персональный, поэтому в git не попадает: лежит в `test-fixtures/perf/` (в
`.gitignore`), проба сама себя пропускает, если файла нет.

## Описание работы

1. **JVM-проба** `app/src/test/java/com/example/andromacs/perf/HomeOrgPerfTest.kt` —
   измеряет через тот же `EventLog`, что и приложение (S-013):
   - `perf.file.read` / `perf.file.hash` — чтение и SHA-256 (путь синка зеркала);
   - `perf.parse.full` / `perf.parse.from_disk` — полный разбор;
   - `perf.classify.lines` — классификация всех строк (самая частая операция парсера);
   - `perf.outline.flatten` / `perf.outline.collapse_all` / `perf.outline.narrow` —
     представление дерева;
   - `perf.reparse.incremental` — инкрементальный переразбор после правки;
   - `perf.editor.buffer` / `perf.editor.serialize` — буфер редактора.
   Путь к фикстуре — системное свойство `andromacs.perf.fixtures.dir` (прописан в
   `app/build.gradle.kts`), с запасными вариантами.
2. **Дробление замера на устройстве.** `perf.outline.load` не отвечает на вопрос
   «диск или разбор», поэтому в `MirrorOutlineDocumentRepository` добавлены
   `perf.outline.read` (байты из зеркала) и `perf.outline.parse` (разбор); в
   `OutlineViewModel` — `perf.outline.collapse_all` / `perf.outline.expand_all`; в
   `OutlineScreen` — `perf.outline.narrow` / `perf.outline.flatten`.
3. **E2E-флоу** `.maestro/40_perf_home_org.yaml`: открыть `home.org` на устройстве,
   открыть редактор, свернуть/развернуть всё, посмотреть агрегаты на экране
   «Диагностика». Раннер `.maestro/run.sh` теперь кладёт `test-fixtures/perf/*.org` на
   эмулятор рядом с фикстурами.
4. **Замеры и выводы** — в docs/11-performance.md (раздел «Замеры на реальном файле»).

## Acceptance criteria

- AC-1: JVM-проба печатает таблицу замеров и зелёная; без фикстуры — `skipped`, а не
  падение.
- AC-2: на устройстве видно, из чего складывается `perf.outline.load` (чтение/разбор) и
  сколько стоят folding/сужение/открытие редактора.
- AC-3: E2E-флоу с реальным файлом проходит.
- AC-4: персональный файл не попадает в git.

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: STATE.md, BACKLOG.md, этот файл, CHANGELOG.md, docs/11-performance.md.
- Коммиты — Conventional Commits.

## Необходимые тесты

- unit (`:app`, JVM): `HomeOrgPerfTest` — 1 тест (skipped без фикстуры).
- E2E (Maestro): `40_perf_home_org.yaml` — PASS.

## Риски

- Файл персональный → в `.gitignore`, проба с `assumeTrue` (в CI будет skipped).
- Замеры на эмуляторе сильно зависят от нагрузки машины → в выводах указаны и
  «холодный» (первый разбор, ~2 с), и «тёплый» (второй, ~0.5 с) разбор.

## Зависимости

- От: T-072…T-076. На: — .

## Оценка сложности

S (полдня)

## Затронутые файлы

- `app/src/test/java/com/example/andromacs/perf/HomeOrgPerfTest.kt`
- `app/src/main/java/com/example/andromacs/feature/outline/{OutlineDocumentRepository,OutlineViewModel,OutlineScreen}.kt`
- `.maestro/40_perf_home_org.yaml`, `.maestro/run.sh`
- `app/build.gradle.kts`, `.gitignore`
- `docs/11-performance.md`, `docs/STATE.md`, `docs/BACKLOG.md`, `CHANGELOG.md`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-11 | Создано |
| 2026-11-11 | Выполнено: JVM-проба (11 операций) + дробление `perf.outline.load` на чтение/разбор + E2E-флоу на реальном файле. Замеры: JVM — разбор 12–31 мс; эмулятор — холодный разбор ~1.9 с, тёплый ~0.5 с, чтение из зеркала 9–13 мс, folding/сужение 0–3 мс. Вывод: узкое место — разбор на медленном ART, а не диск и не представление. |
