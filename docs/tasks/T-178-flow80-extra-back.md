# T-178: Фикс флоу 80 (лишний back) + устойчивость флоу 00 (SAF-пикер/seed)

- **ID:** T-178
- **Статус:** `done` (2026-11-15 — 80: убран один back (цепочка
  editor→outline→agenda, grep '^- back' = 2); 00: «Files (in|on)» в обеих
  ветках условия (взаимоисключаемость сохранена); run.sh: seed-гигиена —
  KEEP_ORG из fixtures + large-edit + perf-файлов, rm -f посторонних .org,
  идемпотентно, проверено офлайн-стабом adb; bash -n OK, YAML валиден (ruby);
  ограничение: имена с пробелами в seed не поддерживаются — в фикстурах их
  нет; прогон — T-180)
- **Milestone:** M37–M39 (фиксы по итогам T-175 раунд 1)
- **Связь со спецификацией:** S-032 (FR-D1 — «Открыть» = focus=false), S-031;
  root-cause — отчёт tester'а T-175 раунд 1

## Контекст

T-175 раунд 1: 15/16 PASS. Единственное падение — `80_agenda_edit_refresh`:
после «Сохранить» флоу делает `hideKeyboard` + `back`×3, но с S-032 «Открыть»
из повестки открывает файл БЕЗ сужения — цепочка стала короче
(editor → outline → agenda), третий `back` выводит приложение в лаунчер,
падает «Agenda is visible» (артефакт `.maestro/out/20261115-011409/screens/step-025-assertCondition-Agenda.png`).
Проверено tester'ом вручную: один back → Agenda.

Вторая находка (окружение, не код): флоу `00_setup_folder` ждёт заголовок
 SAF-пикера «Files in …», но пикер может стартовать в корне тома с заголовком
«Files on …»; и в seed-папке `/sdcard/Documents/org-e2e` остались файлы от
ручных прогонов (`large-manual.org`, `longline.org`) — 8 файлов в панели,
`demo.org` уезжает за экран.

## Описание работы

1. `.maestro/80_agenda_edit_refresh.yaml`: убрать ОДИН лишний `back` в цепочке
   после сохранения (было: hideKeyboard → back → wait «Редактировать» → back →
   back → wait «Agenda»; стало: hideKeyboard → back → wait «Редактировать» →
   back → wait «Agenda»); комментарии обновить (цепочка editor→outline→agenda
   короче с S-032: «Открыть» не сужает — второй back для отмены сужения не
   нужен).
2. `.maestro/00_setup_folder.yaml`: wait-шаг заголовка пикера — regex,
   допускающий оба варианта: `Files (in|on) .*` (или эквивалент по фактическому
   шагу; минимальная правка).
3. Seed-гигиена: в `.maestro/run.sh` (или 00-флоу, если чистка делается там) —
   перед прогоном удалять в `/sdcard/Documents/org-e2e` все `*.org`, кроме
   штатных фикстур проекта (список — по `.maestro/fixtures/`; реализация —
   `adb shell` rm по маске, идемпотентно). Если run.sh уже копирует фикстуры —
   добавить очистку ПЕРЕД копированием.
4. Больше ничего не менять: ассерты 80 (regex S-031/S-032) сохранены.

## Acceptance criteria

- AC-1: YAML 80/00 валиден; логика 80 — минус один back; wait пикера терпит
  «Files on …».
- AC-2: run.sh идемпотентно чистит seed-папку от посторонних `.org` (shellcheck
  не обязателен, `bash -n` проходит).
- AC-3: (tester, T-180) флоу 80 и 00 PASS.

## Definition of done

- AC-1/AC-2; статус `done`; коммит — primary. Прогон — T-180.

## Зависимости

- От: T-175 раунд 1 (root-cause); на: T-180.

## Оценка сложности

S

## Затронутые файлы

- `.maestro/80_agenda_edit_refresh.yaml`, `.maestro/00_setup_folder.yaml`,
  `.maestro/run.sh`

## Запреты

- Не запускать gradle/эмулятор/Maestro (прогон — tester T-180). Не коммитить.
  Не менять Kotlin-код и фикстуры `.org`. Не трогать `EditorScreen.kt`
  (параллельно работает T-179).
