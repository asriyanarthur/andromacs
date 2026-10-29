# T-058: Сборка — пиннинг, скачивание и упаковка встроенного Emacs

- **ID:** T-058
- **Статус:** `done`
- **Milestone:** M10
- **Связь со спецификацией:** S-010 (FR-1…FR-4, FR-11, AC-1, AC-2, AC-7)

## Контекст

Нужно детерминированно получать Emacs под Android/bionic на этапе сборки, не
коммитя чужие бинарники, и уложить его в APK так, чтобы Android разрешил `exec`
(`nativeLibraryDir`) и линкер нашёл библиотеки.

## Описание работы

- `app/emacs-dist/packages.tsv`: пиннинг Termux-пакетов (arch, package, version,
  url, sha256, size) — `emacs` 31.1-3 + замыкание зависимостей.
- `scripts/emacs-dist.py`:
  - скачивание в `~/.gradle/caches/emacs-dist/` с проверкой sha256/размера;
  - разбор `.deb` (ar + tar.xz) без внешних утилит;
  - замыкание ELF `DT_NEEDED`, нормализация имён в `lib*.so`, перезапись
    `DT_RUNPATH` → `$ORIGIN` и `DT_NEEDED`;
  - `jniLibs/<abi>/libemacs.so` + библиотеки; zip-asset lisp/etc (без `.el.gz`
    при наличии `.elc`, без GUI/help-ассетов);
  - штамп идемпотентности (`up to date`), `--offline`, `--force`.
- `app/build.gradle.kts`: задача `prepareEmacsDist` (Exec → python3), `srcDir`
  для jniLibs/assets, ABI-splits (`arm64-v8a`, `x86_64`),
  `jniLibs.useLegacyPackaging = true`, `noCompress += "zip"`,
  `buildConfigField` версии/флага, `-PskipEmacsDist` / `-PemacsDistOffline`.
- Лицензионный пакет: `app/emacs-dist/MANIFEST.md` (провенанс, NOTICE,
  offer of source) + `COPYING-GPL-3.0.txt`.

## Acceptance criteria

- AC-1: `assembleDebug` даёт arm64+x86_64 APK с `lib/<abi>/libemacs.so` и
  `assets/emacs/emacs-31.1-3-data.zip`.
- AC-2: sha256 проверяется; несовпадение → падение сборки с понятным текстом.
- AC-3: повторный запуск задачи не скачивает и не пересобирает («up to date»).
- AC-4: репозиторий не содержит бинарников (только манифест/лицензия/скрипт).
- AC-5: провенанс/лицензия зафиксированы в `MANIFEST.md` + `COPYING-GPL-3.0.txt`.

## Definition of done

- AC выполнены; `./gradlew assembleDebug` зелёный; STATE/BACKLOG/CHANGELOG
  обновлены.

## Необходимые тесты

- Проверка сборки: содержимое APK (`unzip -l`), идемпотентность скрипта,
  реальный запуск библиотек — в T-061 (эмулятор).

## Риски

- AGP пакует только `lib*.so` → нормализация имён + перезапись `DT_NEEDED`
  (проверено).
- `$ORIGIN` мог не поддерживаться линкером → проверено на эмуляторе (работает).
- Размер APK ≈45 MB на ABI — принято в ADR-0012.

## Зависимости

- От: T-057. На: T-059, T-061.

## Оценка сложности

M

## Затронутые файлы

- `scripts/emacs-dist.py`, `app/emacs-dist/*`, `app/build.gradle.kts`,
  `gradle/libs.versions.toml`, `.gitignore` (если нужно)

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано; выполнено в M10 (см. STATE/CHANGELOG) |
