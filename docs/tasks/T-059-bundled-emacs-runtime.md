# T-059: Рантайм — распаковка данных, встроенный процесс, настройки

- **ID:** T-059
- **Статус:** `done`
- **Milestone:** M10
- **Связь со спецификацией:** S-010 (FR-5…FR-8, FR-10, AC-3, AC-4, AC-5)

## Контекст

После T-058 бинарник лежит в `nativeLibraryDir`, lisp — в zip-асете. Нужно
распаковать данные один раз, научить фабрику запускать встроенный движок и
честно показать режим в настройках.

## Описание работы

- `:core:emacs.BundledEmacs`/`BundledEmacsInstall`/`BundledEmacsStatus` — чистый
  JVM-резолв (`nativeLibraryDir/libemacs.so` + `filesDir/emacs/<version>`),
  argv `-Q --batch -l <bridge>`, env `EMACSLOADPATH`/`EMACSDATA`.
- `EmacsEngineConfig.bundled`; в `EmacsEngineFactory` пустая команда ⇒
  встроенный запуск, валидная команда ⇒ внешняя, невалидная ⇒ Noop (без
  молчаливого отката). `EMACSLOADPATH/EMACSDATA` добавлены в whitelist
  `ProcessSpecBuilder`; путь моста передаётся через `allowedArgumentPaths`.
- `:app.BundledEmacsInstaller` — распаковка zip-ассета в
  `filesDir/emacs/<version>` со штампом версии, защита от zip-slip, IO-диспетчер,
  `Mutex`; мост копируется рядом.
- `AppContainer`: при включённом флаге и пустой команде — `ensureInstalled()` и
  передача `BundledEmacsInstall` в конфиг; `hello` при активации с таймаутом
  `DEFAULT_TIMEOUT`; логи `AndromacsEmacs`.
- Настройки: строка режима (`emacs-mode`) «встроенный/внешний», сохранение при
  пустом поле, статус/версии; строки ресурсов.

## Acceptance criteria

- AC-1: включение с пустой командой распаковывает данные **один раз** (штамп) и
  запускает встроенный Emacs.
- AC-2: повторный старт приложения не пересоздаёт каталог данных (1–3 мс).
- AC-3: внешняя команда выигрывает; невалидная → Noop, в настройках ошибка.
- AC-4: при выключенном флаге ничего не распаковывается и не запускается.
- AC-5: JVM-тесты `BundledEmacsTest` (resolve/argv/env/приоритеты) зелёные.
- AC-6: настройки показывают режим и доступность; UI не блокируется распаковкой.

## Definition of done

- AC выполнены; `./gradlew test` и `assembleDebug` зелёные; документы обновлены.

## Необходимые тесты

- unit: `BundledEmacsTest` (9 тестов) в `:core:emacs`.
- E2E: T-061 (эмулятор).

## Риски

- Распаковка ~1900 файлов на медленном устройстве — выполняется в IO и один раз.
- `nativeLibraryDir` пуст при `useLegacyPackaging=false` — зафиксировано в T-058.

## Зависимости

- От: T-058. На: T-060, T-061.

## Оценка сложности

M

## Затронутые файлы

- `core/emacs/src/main/.../BundledEmacs.kt`, `EmacsEngineFactory.kt`,
  `ProcessSpec.kt`, `EmacsProcessLauncher.kt`
- `app/src/main/.../core/emacs/BundledEmacsInstaller.kt`,
  `app/src/main/.../app/AppContainer.kt`, `feature/settings/*`,
  `res/values/strings.xml`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано; выполнено в M10 (см. STATE/CHANGELOG) |
