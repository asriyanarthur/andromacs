# com.example.andromacs.feature.settings

Экран настроек и статуса: папка, синхронизация, пересканирование, флаги движка (M8+).

- Спеки: S-002, S-003, S-008.
- Статус (T-047): экран настроек Emacs-движка — `SettingsViewModel` (загрузка/сохранение
  флага и абсолютного пути, live-валидация `EmacsCommandValidator`, availability/версии
  после `hello`, retry через `restart()`, shutdown) и `SettingsScreen`/`SettingsRoute`.
  Вход — кнопка «Настройки» в шапке Files; Back возвращает к списку.
- Compose/навигация **не проверялись**: `:app` не компилировался (нет Android SDK).
  Настройки папки/синхронизации на этом экране пока не вынесены — остаются в Files.
