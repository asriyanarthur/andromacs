# T-277: Maestro-флоу 97/98/100 после удаления KeyBar (тест-онли, хвост T-274)

- **ID:** T-277
- **Статус:** `done` (2026-12-02; Maestro 00,97,98,100 — 4/4 PASS)
- **Milestone / связь:** сопровождение / хвост [T-274](T-274-remove-keybar.md)
  (M63, S-024/S-047 ред. 2026-12-02); S-038 §5.6 (M-x редактора)
- **Движок:** `не применимо` (тест-онли, main-код и Org-семантика не меняются)

## Цель

T-274 удалил панель KeyBar (кнопки `Tab`, `↑` и др.), но не обновил зависимые
Maestro-флоу: `97_mx_editor`, `98_id_create`, `100_buffers` ждут
`visible: "Tab"` (признак открытой IME), а 97 ещё и тапает `"↑"`×10 для
позиционирования курсора. Кнопок больше нет → флоу падают на гейте
(подтверждено: `00,97` → 97 FAIL «Assertion is false: "Tab" is visible»).
Долг регресса по docs/15 «быстрый режим» п.4 (затронутые флоу обновляются в
рамках задачи). Починить флоу, не меняя продукт.

## Файлы

- `.maestro/97_mx_editor.yaml` — заменить ожидание `Tab` (×2: стр. ~76, ~173)
  и 10×`tapOn: "↑"` (стр. ~83–92) на аппаратные `pressKey: "Remote Dpad Up"`;
  актуализировать комментарии про KeyBar.
- `.maestro/98_id_create.yaml` — заменить ожидание `Tab` (стр. ~153); курсор
  остаётся в конце буфера (резолв в «Сделано три»), движение не нужно.
- `.maestro/100_buffers.yaml` — заменить ожидание `Tab` (стр. ~138) перед
  `inputText: "ПРАВКА"`.
- запрещены: main-код (`app/`, `core/`), прочие флоу, фикстуры, run.sh.

## Контракт

- Признак готовности редактора вместо KeyBar `Tab`: ожидание `visible: "M-x"`
  (FAB видна всегда на экране редактора, FR-E1) — тап по полю уже фокусирует
  его; отдельного KeyBar-элемента больше нет.
- Движение курсора вверх (97): `pressKey: "Remote Dpad Up"` (DPAD_UP) ×10 —
  focused BasicTextField двигает курсор на строку вверх; Emacs-перехватчик
  (`onPreviewKeyEvent`) реагирует только на Ctrl/Alt, plain DPAD_UP проходит в
  поле. Старт — конец буфера (строка 15 demo.org), 10 вверх → строка 5 «* TODO
  Задача два» (резолв заголовка FR-E3, как и раньше). **Имя клавиши — по
  description Maestro** (`KeyCode.getByName` матчит lowercase description, не
  enum-имя): `UP`/`REMOTE_UP` не парсятся, верно `"Remote Dpad Up"`
  (проверено эмпирически, круг 1).
- Трассировка R-TRACE: комментарии «Состояние» обновить (без KeyBar).
- Семантика проверок не меняется: org-todo/org-schedule/save-buffer/
  org-time-stamp/undo (97), org-id-get-create (98), dirty-маркер (100).

## AC

- AC-1: `run.sh --only 00,97` — PASS (курсор на «Задача два», org-todo меняет
  ключевик, SCHEDULED/save/timestamp/undo как раньше).
- AC-2: `run.sh --only 00,98` — PASS (org-id-get-create под «Сделано три»).
- AC-3: `run.sh --only 00,100` — PASS (inputText «ПРАВКА» → dirty-маркер ●).
- AC-4: в трёх флоу нет `visible: "Tab"` и `tapOn: "↑"`; main-код не менялся.

## Проверки

- `.maestro/run.sh --device emulator-5554 --no-build --only 00,97,98,100 --keep-emulator`
- НЕ запускать: полный сьют, check.sh, connected (тест-онли Maestro).

## Запреты

- Не менять main-код, фикстуры, прочие флоу, run.sh.
- Не менять семантику проверок (что именно ассертится).
- Release-сборку не запускать.

## История

| Дата | Что |
|---|---|
| 2026-12-02 | Создано по итогам проверки разработок за 2 дня: T-274 удалил KeyBar, флоу 97/98/100 не обновлены (регресс-долг гейта). Подтверждено прогоном 00,97 → FAIL «Tab». |
| 2026-12-02 | Реализовано: ожидание `Tab`→`M-x` (97×2/98/100), 10×`tapOn:"↑"`→`pressKey:"Remote Dpad Up"` (97); комментарии актуализированы. Круг 1: `pressKey: UP`/`REMOTE_UP` не парсятся — Maestro `KeyCode.getByName` матчит по lowercase **description**, верно `"Remote Dpad Up"` (DPAD_UP). Проверки: `run.sh --only 00,97,98,100` — **PASS=4 FAIL=0**. main-код не менялся (git diff: только 3 флоу). Круги: 1; qwen4-max (primary) |

### Самопроверка по AC

- **AC-1:** `00,97` PASS — курсор поднят DPAD_UP×10 на «Задача два», org-todo
  сменил ключевик (NEXT), org-schedule/save-buffer/org-time-stamp/undo зелёные.
- **AC-2:** `00,98` PASS — org-id-get-create вставил UUID под «Сделано три»,
  повтор → «уже есть», dirty-маркер не появился.
- **AC-3:** `00,100` PASS — inputText «ПРАВКА» → dirty-маркер ●, kill/переключение
  буферов как раньше.
- **AC-4:** `grep -E 'visible: "Tab"|tapOn: "↑"'` по трём флоу — 0 совпадений;
  `git diff --stat` — только `.maestro/{97,98,100}*.yaml`, main-код не тронут.