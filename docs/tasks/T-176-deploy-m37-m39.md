# T-176: Сборка и деплой debug-APK после M37–M39

- **ID:** T-176
- **Статус:** `done` (2026-11-15 — assembleDebug BUILD SUCCESSFUL (2s,
  packageDebug пересобран) на чистом дереве HEAD `8645848` (BuildConfig
  GIT_COMMIT без пометки грязи); APK `andromacs-app-debug-arm64-v8a.apk`
  (v0.1.0/1, arm64-v8a) скопирован в «/Users/asriyanarthur/all/projects/
  2021-01-01 progs/», 68 415 949 Б; sha256 src==dst
  `bf1cae1f7f5d7ed2413caab900b3cea145e978b081ad02ed1305166a341dddde`;
  демоны Gradle/Kotlin остановлены после копирования)
- **Milestone:** M37–M39
- **Исполнитель:** deployer (стандартная процедура AGENTS.md «Деплой»).

## Описание работы

1. Убедиться, что дерево чистое (всё закоммичено primary) — для корректного
   `BuildConfig.GIT_COMMIT` (M18/T-106).
2. Сборка:
   ```bash
   cd /Users/asriyanarthur/andromacs
   JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
     ./gradlew :app:assembleDebug
   ```
   (`:app:assembleRelease` НЕ запускать.)
3. Копирование:
   `app/build/outputs/apk/debug/andromacs-app-debug-arm64-v8a.apk` →
   `"/Users/asriyanarthur/all/projects/2021-01-01 progs/andromacs-app-debug-arm64-v8a.apk"`
   (путь с пробелом — в кавычках; имя фиксировано, T-125).
4. `shasum -a 256` исходника и копии — совпадают; в отчёте: путь, имя, размер,
   хеш, коммит сборки.
5. После копирования: остановить демоны (`./gradlew --stop` + kill
   GradleDaemon/KotlinCompileDaemon по jps) — правила RAM.

## Acceptance criteria

- AC-1: APK в целевой папке, хеши совпадают, отчёт содержит путь/имя/размер/хеш/коммит.

## Зависимости

- От: T-175 (зелёный регресс) и коммитов primary; на: закрытие M37–M39.

## Запреты

- Не править код. Не устанавливать на эмулятор (это не деплой). Не коммитить.
