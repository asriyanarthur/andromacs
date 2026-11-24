# T-260: Фикс BufferDrawerFlowTest после T-255 (иконка ✎ вместо текста)

- **ID:** T-260
- **Статус:** `todo`
- **Milestone / связь:** M57 хвост / S-043 FR-9 (T-255); тест-онли фикс
- **Исполнитель:** executor (S: тест-онли, R-MODEL)
- **Движок:** `не применимо`.

## Цель

T-255 заменил текстовую кнопку «Редактировать» иконкой ✎
(testTag `outline-edit-action`) в ряду действий OutlineScreen.
`BufferDrawerFlowTest` (6 тестов) ищет старый текст и сломан
(подтверждено T-258 на чистом baseline через stash). Починить тесты
под новый UI, продакшн-код НЕ менять.

## Файлы

- `app/src/androidTest/.../BufferDrawerFlowTest.kt` (и смежные, если
  ищут «Редактировать»/⋮/⌕ outline — grep по androidTest).
- Запрещено: main-код, другие тесты без необходимости, флоу.

## AC

- AC-1: BufferDrawerFlowTest зелёный (6/6 или актуальное число);
  смежные затронутые классы зелёные.
- AC-2: продакшн-код не менялся (diff только тесты).

## Проверки

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.files.BufferDrawerFlowTest
```

(Уточни FQCN по дереву.) Эмулятор emulator-5554 тёплый — переиспользуй,
не гаси; демоны не останавливай.

## Запреты

- Не коммитить; STATE/BACKLOG/CHANGELOG — primary.
- В отчёте: memory_pressure -Q (free %).

## История

| Дата | Что |
|---|---|
| 2026-11-24 | Создано (primary): регресс T-255 найден T-258 на baseline |
