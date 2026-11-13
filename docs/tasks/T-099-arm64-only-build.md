# T-099: Сборка только под arm64-v8a (современные телефоны) — x86_64 убираем

- **ID:** T-099
- **Статус:** `done` (2026-11-11)
- **Milestone:** M16
- **Связь со спецификацией:** ADR-0017 §2 (OQ-028), ADR-0012 (дистрибутив Emacs), ADR-0016 (Rust-ядро)

## Контекст

Сейчас приложение собирается под **два ABI**: `arm64-v8a` и `x86_64`.
`x86_64` был нужен только для «эмулятора/CI» (ADR-0012, Amendments §5) — рабочий
эмулятор в проекте **arm64** (`andromacs_test`, arm64-v8a, API 35), то есть x86_64
давно не используется, а платит за себя размером дистрибутива (≈14 МБ Emacs-библиотек
+ отдельная сборка `liborg_parser.so`) и временем сборки.

Решение пользователя (2026-11-11): **собираем только под современные телефоны —
arm64-v8a; x86_64 не нужны.** Это же закрывает OQ-028 («покрытие ABI нативной
библиотеки парсера»): после удаления Kotlin-парсера (T-098) устройства без
`liborg_parser.so` остались бы без разбора — теперь таких устройств в релизе нет.

## Описание работы

### 1. Gradle (`:app`)

`app/build.gradle.kts`:

- `emacsDistAbis = listOf("arm64-v8a", "x86_64")` → `listOf("arm64-v8a")`;
- `rustParserAbis = listOf("arm64-v8a", "x86_64")` → `listOf("arm64-v8a")`;
- `splits { abi { include(...) } }` — остаётся только `arm64-v8a`; `isUniversalApk = false`
  сохраняется (universal-APK не собираем);
- обновить комментарии (сейчас в них «x86_64 keeps the emulator/CI story working
  without an arm64 host» — это больше не так).

### 2. Скрипты

- `scripts/build-rust.sh`: `ABIS="arm64-v8a,x86_64"` → `ABIS="arm64-v8a"`; комментарий
  про x86_64 убрать. Ветки `case` для других ABI оставить (на будущее), но собрать их
  можно только явным `--abi`.
- `scripts/emacs-dist.py`: `DEFAULT_ABIS = "arm64-v8a,x86_64"` → `"arm64-v8a"`;
  `ABI_TO_ARCH` оставить как есть (поддержка других arch не мешает).
- `app/emacs-dist/packages.tsv`: строки `x86_64` **оставить** (манифест пиннинга —
  история проверенных sha256; скрипт берёт только запрошенные ABI). Добавить в шапку
  манифеста комментарий: «x86_64 не собирается с 2026-11-11 (T-099), строки оставлены
  для воспроизводимости пинов».
- `scripts/emacs-bridge-selftest.sh`: проверить, что он не завязан на x86_64 (ABI берётся
  с устройства) — если завязан, поправить.

### 3. Rust-крейт

- `rust/org-parser`: цель `x86_64-linux-android` больше не собирается — проверить
  `scripts/build-rust.sh` (там ветка по ABI) и `.cargo/config.toml` (если есть);
  `cargo build` для host остаётся (нужен для JVM-тестов).

### 4. Документация

Обновить упоминания x86_64 как поддерживаемой платформы:

- `README.md` (раздел про ABI/эмулятор);
- `docs/05-architecture.md`, `docs/11-performance.md` (если есть), `docs/STATE.md`,
  `docs/adr/0012-bundle-emacs-binary.md` (Amendments §5 — добавить поправку),
  `docs/adr/0017-...` (упомянуть решение по ABI), `docs/OPEN-QUESTIONS.md`
  (OQ-028 → решено: arm64-v8a), `CHANGELOG.md`, `docs/tasks/T-089-measure-and-close.md`
  (если там упомянут x86_64), `app/emacs-dist/MANIFEST.md`.

### 5. Что НЕ делать

- Не удалять строки `x86_64` из `packages.tsv` (пиннинг — история).
- Не менять `minSdk` (26) и не добавлять `armeabi-v7a`.
- Не коммитить (это делает основной агент).

## Acceptance criteria

- **AC-1.** `grep -rn "x86_64" app/build.gradle.kts scripts/build-rust.sh scripts/emacs-dist.py`
  не находит x86_64 как поддерживаемую цель (кроме перечисления в `case`/`ABI_TO_ARCH`
  как поддерживаемых, но не используемых по умолчанию). — ✅ остались только
  комментарии, `case`-ветка и `ABI_TO_ARCH`.
- **AC-2.** `./gradlew assembleDebug` собирает **один** APK (arm64-v8a) со
  `libemacs.so` и `liborg_parser.so` внутри; x86_64-варианта нет. — ✅
  `output-metadata.json` содержит единственный элемент `arm64-v8a`.
- **AC-3.** `unzip -l app/build/outputs/apk/debug/andromacs-app-debug-arm64-v8a.apk`
  (имя сборки зафиксировано в T-125) показывает
  `lib/arm64-v8a/liborg_parser.so` и `lib/arm64-v8a/libemacs.so`. — ✅
- **AC-4.** Размер APK arm64 не вырос; ожидается уменьшение (нет второй ABI-сборки). — ✅
  44 598 649 B (arm64-APK не изменился; исчез x86_64-APK 44 872 380 B, экономия ≈42.8 MiB
  на комплект артефактов).
- **AC-5.** `cargo test` — зелёные; JVM-тесты `:core:parser` — зелёные. — ✅
  cargo: 13 тестов, 0 failures; `:core:parser:test` 220, `:app:testDebugUnitTest` 188,
  0 failures.
- **AC-6.** E2E на эмуляторе arm64 (`andromacs_test`) — APK ставится и запускается
  (проверка — на деплойере/тестере, если эмулятор доступен; иначе — честный skip). —
  ⚠️ skip: AVD не запущен, чтобы не занимать память; APK проверен `aapt2 dump badging`
  (`native-code: 'arm64-v8a'`).
- **AC-7.** Документация обновлена (см. §4), OQ-028 закрыт. — ✅

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: STATE.md, BACKLOG.md, этот файл, CHANGELOG.md.

## Необходимые тесты

- Сборка: `assembleDebug` (arm64), `cargo test`, `:core:parser:test`, `:app:test`.
- E2E: установка APK на arm64-эмулятор + smoke (открыть файл, agenda).

## Риски

| Риск | Митигация |
|---|---|
| Нет образа x86_64-эмулятора для CI | рабочий AVD — arm64; x86_64-CI в проекте не используется |
| Старые 32-битные устройства (armeabi-v7a) не получат APK | решение владельца продукта: «современные телефоны» (arm64); отмечено в CHANGELOG/ADR |
| Забытые упоминания x86_64 в доках | grep-проверка в AC-1 + обновление в §4 |

## Зависимости

- От: ADR-0017 (решение по ABI).
- На: T-098 (независимы по коду; вместе уменьшают APK).

## Оценка сложности

S (полдня)

## Затронутые файлы

- `app/build.gradle.kts`, `scripts/build-rust.sh`, `scripts/emacs-dist.py`,
  `app/emacs-dist/packages.tsv`, `app/emacs-dist/MANIFEST.md`
- `README.md`, `docs/**`, `CHANGELOG.md`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-11 | Создано (решение пользователя: только arm64-v8a) |
| 2026-11-11 | Выполнено: Gradle (один ABI), скрипты (`build-rust.sh`, `emacs-dist.py`), комментарий в `packages.tsv`, документация (README, 05-architecture, STATE, ADR-0012 Amendments §5, ADR-0017, OPEN-QUESTIONS OQ-028, CHANGELOG, MANIFEST). Сборка: один APK `arm64-v8a` с `libemacs.so` + `liborg_parser.so`; `cargo test` (13) и `:core:parser:test`/`:app:test` (220/188) — 0 failures; E2E на AVD не запускался (честный skip). |
