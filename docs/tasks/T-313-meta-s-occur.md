# T-313: `M-s o` — occur из Emacs

- **ID:** T-313
- **Статус:** `done` (2026-12-07 — «ок» владельца по dogfood, закрытие M79)
- **Milestone:** M79
- **Связь со спецификацией:** [S-058](../specs/S-058-emacs-keys-all-modes.md)
  FR-6
- **Движок:** `нативно`

## Цель

`M-s o` открывает существующий диалог occur в outline и редакторе; префикс
`M-s` работает на аппаратной и экранной клавиатуре.

## Файлы (факт)

- `ui/keys/MetaPrefix.kt` (новый) — `MetaPrefix` (`arm`/`take`/`reset`,
  `Take.PASS|ABSORBED|OCCUR`, таймаут 2 с), `isMetaS`;
- `ui/keys/EmacsKeyboardHost.kt` — параметр `onMetaSOccur`: хост держит
  префикс между key-событием и IME-коммитом, сбрасывает при открытой
  панели/диалоге;
- `feature/outline/OutlineScreen.kt` — `onMetaSOccur = onOccur`;
- `feature/editor/EditorScreen.kt` — префикс в аппаратном пути (preview на
  корне экрана) и в IME-пути (`EmacsKey.insertedChar` до вставки, с
  ресинхронизацией value-based поля после отклонённого коммита);
- тесты: JVM `MetaPrefixTest` (7); instrumented `OutlineScreenTest`
  `metaS_o_*` (оба пути ввода, `M-s x`, M-x occur), `EditorScreenTest`
  `metaS_*` (3).

## Контракт (как реализовано)

1. `M-s` (Alt+s / Meta+s) не вставляется в текст; следующий символ `o`
   открывает occur (тот же диалог, что M-x `occur`); любой другой символ
   поглощается и сбрасывает префикс («undefined key»), служебная клавиша —
   тоже.
2. Префикс переживает переход key-событие → IME-коммит: read-only экраны —
   хост, редактор — `insertedChar` до вставки.
3. Смена экрана убивает префикс (composition); открытая панель/диалог —
   сбрасывают; таймаут 2 с: опоздавший символ — обычный (сам `M-s` в текст
   не попадает никогда).
4. `M-x occur` продолжает работать. `M-s` в полях ввода панелей не
   перехватывается (панель владеет клавиатурой, FR-7).
5. Подсказки `M-s …` в modeline нет — спека (S-058 FR-6) её не требует.

## AC — статус

- AC-1: JVM `MetaPrefixTest` — переходы, вторая клавиша, поглощение, таймаут
  (граница), сброс, перевзвод — 7/7. **Выполнено.**
- AC-2: instrumented — `M-s o` в outline (`metaS_o_opensOccur_onBothKeyPaths…`)
  и редакторе (`metaS_o_opensOccur_hardwarePath…`, `…imePath…`) открывает
  диалог; `M-s x` ничего не делает и не вставляет (в т.ч. «зависший» символ
  после IME-коммита). **Выполнено.**
- AC-3: `:app:testDebugUnitTest` зелёный (1269/0); затронутые instrumented:
  `EditorScreenTest` 82, `OutlineScreenTest` 81, occur 36, clocktable 15,
  search 10, `VersionViewScreenTest` 10 — зелёные; dogfood — ожидает.

## Проверки (факт)

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest --tests "*MetaPrefix*"
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=<FQCN>
```

## Dogfood (R-DEPLOY)

1. Outline → тап по списку (клавиатура) → `Alt+s`, затем `o` → диалог occur
   (как M-x «occur»); буквы в файл не попали.
2. `Alt+s`, затем `x` → ничего не произошло, `s`/`x` нигде не вставились;
   следующая буква — обычный ввод.
3. Редактор → `Alt+s` + `o` → тот же диалог; буфер без `s`/`o`.
4. `Alt+s`, подождать 3 с, набрать `o` → обычная буква `o` (префикс истёк).
5. M-x → occur — работает как раньше.

## Запреты (соблюдены; после круга 2 — по факту)

- Второго диалога occur нет — тот же, что M-x.
- `M-s` в полях ввода панелей не перехватывается — с круга 2 (ревью D-6 нашло
  нарушение, исправлено тестом `d6_editor_metaS_isNotInterceptedInTheFindPanelField`).

## История

| Дата | Что |
|---|---|
| 2026-12-06 | Создано по S-058 (решения владельца в P-003) |
| 2026-12-07 | Круг 1: `MetaPrefix`, хост (`onMetaSOccur`), outline, редактор (два пути ввода, ресинхронизация поля); JVM 7 + instrumented 4. Круги: 1. Модель: primary (GLM-5.4). |
| 2026-12-07 | Круг 2 — независимое ревью ([отчёт](../reviews/M79-M80-keys-isearch-review.md)): D-6 — `M-s` перехватывался в поле панели «Найти» редактора (нарушение запрета), исправлен: префикс только при фокусе у поля редактора, открытие панели сбрасывает. Круги: 2, `дефект`. |
| 2026-12-07 | Закрыто с M79: dogfood владельца «ок»; архив — [M79](../history/milestones/M79.md). |
