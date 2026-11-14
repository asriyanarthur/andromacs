package com.example.andromacs

import android.os.Bundle
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.lifecycle.ViewModelProvider
import com.example.andromacs.app.AppContainer
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventKind
import com.example.andromacs.feature.files.FolderSetupViewModel
import com.example.andromacs.ui.AppRoot
import com.example.andromacs.ui.theme.AndromacsTheme

/**
 * Single activity (docs/10-ui-flows.md).
 *
 * **Домашний экран — повестка** (S-022): приложение открывается на списке
 * дел («Сегодня»/«Неделя»), а выбор конкретного `.org`-файла делается из
 * панели слева (свайп с левого края или «☰»). Экран «Файлы .org» (папка,
 * синхронизация, быстрая заметка) остаётся доступен из той же панели и
 * показывается сам, когда папка ещё не выбрана или недоступна.
 *
 * Навигация — типизированный стек `NavState` (S-026, ADR-0019): роутинг
 * `when (navState.top)` и единственный обработчик «Назад» живут в [AppRoot];
 * экранных флагов нет, стек переживает поворот и смерть процесса.
 *
 * ViewModel — activity-scoped, чтобы `onResume` мог перепроверить доступ к
 * папке (T-015). Файлы и настройки при отзыве разрешения не удаляются: UI
 * показывает «Папка недоступна».
 */
class MainActivity : ComponentActivity() {

    private val container: AppContainer get() = (application as AndromacsApplication).container

    private val filesViewModel: FolderSetupViewModel by lazy {
        ViewModelProvider(
            this,
            FolderSetupViewModel.factory(
                settingsRepository = container.folderSettingsRepository,
                folderAccess = container.folderAccess,
                folderScanner = container.folderScanner,
                folderSync = container.mirrorSyncEngine,
                mirrorStatusStore = container.mirrorStatusStore,
                mirrorScheduling = container.mirrorScheduling,
                indexScheduling = container.indexScheduling,
            ),
        )[FolderSetupViewModel::class.java]
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // T-151: autofill must never touch the editor.
        //
        // Compose sends the whole document of a focused text field to the
        // platform autofill session on every semantics change
        // (`AndroidAutofillManager.onSemanticsChanged` ->
        // `AutofillManager.updateSessionLocked`); on a ~400 KiB `.org` file the
        // resulting Binder transaction exceeds the 1 MiB limit and the process
        // is killed with TransactionTooLargeException (T-150 audit, 2/2).
        //
        // The exclusion is set on the window's decorView with
        // NO_EXCLUDE_DESCENDANTS: the app has no field that could be autofilled
        // (no login/payment/credential forms, no `autofillHints`), so nothing
        // is lost. A per-field opt-out is not expressible: Compose's own root
        // view hardcodes `getImportantForAutofill() == IMPORTANT_FOR_AUTOFILL_YES`
        // and `BasicTextField` always publishes `ContentDataType.Text` /
        // `onFillData` semantics, so only the window root can exclude the
        // subtree. IME, typing, selection and the keybar (S-024) are untouched.
        ViewCompat.setImportantForAutofill(
            window.decorView,
            View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS,
        )
        enableEdgeToEdge()
        setContent {
            AndromacsTheme {
                AppRoot(
                    container = container,
                    filesViewModel = filesViewModel,
                    diagnosticsLogPath = (application as AndromacsApplication).diagnosticsLogPath,
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        AppLog.event("lifecycle.app.foreground", EventKind.LIFECYCLE)
        // T-128: правка .org-файла вне приложения видна повестке только после
        // sync — при выходе на передний план сверяем папку в фоне.
        filesViewModel.syncInBackground()
        // S-027 (T-148): пока приложение открыто, ContentObserver на папке
        // ловит внешние правки раньше поллинга. Наблюдатель — ускоритель:
        // сверка идёт тем же фоновым путём (T-128), поллинг не меняется.
        container.folderObserver.start { filesViewModel.syncInBackground(force = true) }
    }

    override fun onStop() {
        // S-027 FR-1/FR-5: без наблюдателя в фоне (WM/onStart-пути остаются).
        container.folderObserver.stop()
        super.onStop()
        AppLog.event("lifecycle.app.background", EventKind.LIFECYCLE)
    }

    override fun onResume() {
        super.onResume()
        // Cheap access re-check on returning to the app (S-002 US-19).
        // While the first scan is running the ViewModel ignores this call.
        filesViewModel.recheckAccess()
    }
}
