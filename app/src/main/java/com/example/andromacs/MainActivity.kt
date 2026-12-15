package com.example.andromacs

import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.autofill.AutofillManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.core.view.ViewCompat
import androidx.lifecycle.ViewModelProvider
import com.example.andromacs.app.AppContainer
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventKind
import com.example.andromacs.core.settings.FontSize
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
        // T-151 (round 2): platform autofill must never see the editor.
        //
        // Compose pushes the whole document of a focused text field into the
        // platform autofill session on every semantics change
        // (`AndroidAutofillManager.onSemanticsChanged` -> `notifyValueChanged`
        // -> `AutofillManager.updateSessionLocked`); on a ~400 KiB `.org` file
        // the resulting Binder transaction exceeds the limit and the process is
        // killed with TransactionTooLargeException (T-150 audit, 2/2).
        //
        // Compose talks to the platform AutofillManager directly, with virtual
        // view ids, bypassing the View hierarchy, so `importantForAutofill` on
        // the decorView (set below) does NOT stop that path — verified on the
        // emulator, the round-1 flag alone left the crash. Disabling autofill
        // services for the app makes the framework ignore
        // `notifyValueChanged`/open no session at all, so the document parcel
        // is never built. The app does not use autofill: no login/payment/
        // credential forms, no `autofillHints`, no network (ADR-0010). IME,
        // typing, selection and date picker are untouched. Revisit if a
        // real autofill scenario (login/payment form) ever appears.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            getSystemService(AutofillManager::class.java)?.disableAutofillServices()
        }
        // Best effort only (API 26–27, where the call above is skipped): it
        // covers the classic View-based autofill path, NOT the Compose one.
        // The exclusion is set on the window's decorView with
        // NO_EXCLUDE_DESCENDANTS. A per-field opt-out is not expressible:
        // Compose's own root view hardcodes
        // `getImportantForAutofill() == IMPORTANT_FOR_AUTOFILL_YES` and
        // `BasicTextField` always publishes `ContentDataType.Text` /
        // `onFillData` semantics.
        ViewCompat.setImportantForAutofill(
            window.decorView,
            View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS,
        )
        enableEdgeToEdge()
        setContent {
            // S-043 FR-1 (T-251): the persisted font size rescales the whole
            // typography immediately; M until the DataStore emits (default look).
            val fontSize by container.fontSizeChanges.collectAsState(initial = FontSize.M)
            AndromacsTheme(fontSize = fontSize) {
                // T-094: expose Compose testTags as resource-ids so Maestro and
                // `uiautomator dump` can target controls (visual sanity, E2E).
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .semantics { testTagsAsResourceId = true },
                ) {
                    AppRoot(
                        container = container,
                        filesViewModel = filesViewModel,
                        diagnosticsLogPath = (application as AndromacsApplication).diagnosticsLogPath,
                        // T-335: хвост краш-лога в отчёте диагностики —
                        // стек краша уходит владельцу одним тапом.
                        diagnosticsCrashLogPath = (application as AndromacsApplication).crashLogPath,
                    )
                }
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
        // S-035 FR-B (T-193): уход в фон не должен терять отложенный коммит
        // истории (дебаунс 30 с) — фиксируем накопленные сохранения сразу.
        container.gitVersioning.flush()
        // S-046 FR-3: folding не ждёт свой дебаунс при уходе в фон.
        container.bufferRegistry.flushFolding()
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
