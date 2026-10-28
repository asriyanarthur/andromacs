package com.example.andromacs.feature.files

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.andromacs.R
import com.example.andromacs.core.io.FolderAccess
import com.example.andromacs.core.settings.FolderSettingsRepository
import com.example.andromacs.ui.theme.AndromacsTheme

/**
 * Entry point of the M1 folder flow (docs/10-ui-flows.md, flow 1):
 * no folder → "Выберите папку" → system picker; a saved folder → placeholder
 * until the file list lands in T-014.
 */
@Composable
fun FolderSetupRoute(
    settingsRepository: FolderSettingsRepository,
    folderAccess: FolderAccess,
    modifier: Modifier = Modifier,
) {
    val viewModel: FolderSetupViewModel = viewModel(
        factory = FolderSetupViewModel.factory(settingsRepository, folderAccess),
    )
    FolderSetupRoute(viewModel = viewModel, modifier = modifier)
}

@Composable
fun FolderSetupRoute(
    viewModel: FolderSetupViewModel,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsState()

    // OpenDocumentTree returns `null` when the user cancels: the ViewModel
    // deliberately keeps the current state in that case (S-002 edge case).
    val pickFolder = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        viewModel.onFolderPicked(uri?.toString())
    }

    FolderSetupScreen(
        state = state,
        onChooseFolder = { pickFolder.launch(null) },
        modifier = modifier,
    )
}

@Composable
fun FolderSetupScreen(
    state: FolderSetupState,
    onChooseFolder: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(modifier = modifier.fillMaxSize()) { innerPadding ->
        val contentModifier = Modifier.padding(innerPadding)

        when (state) {
            FolderSetupState.Loading -> LoadingContent(modifier = contentModifier)
            is FolderSetupState.NoFolder -> PickerContent(
                accessFailed = state.accessFailed,
                onChooseFolder = onChooseFolder,
                modifier = contentModifier,
            )

            is FolderSetupState.Loaded -> SelectedContent(
                folderUri = state.folderUri,
                onChooseFolder = onChooseFolder,
                modifier = contentModifier,
            )
        }
    }
}

@Composable
private fun LoadingContent(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.folder_loading),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun PickerContent(
    accessFailed: Boolean,
    onChooseFolder: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.folder_picker_title),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.folder_picker_explanation),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
        if (accessFailed) {
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.folder_access_failed),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(32.dp))
        Button(
            onClick = onChooseFolder,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(text = stringResource(R.string.folder_picker_choose))
        }
    }
}

@Composable
private fun SelectedContent(
    folderUri: String,
    onChooseFolder: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.folder_selected_title),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.folder_selected_explanation),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.folder_selected_uri_label),
            style = MaterialTheme.typography.labelMedium,
        )
        Text(
            text = folderUri,
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(32.dp))
        Button(
            onClick = onChooseFolder,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(text = stringResource(R.string.folder_selected_choose_another))
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun FolderPickerPreview() {
    AndromacsTheme {
        FolderSetupScreen(
            state = FolderSetupState.NoFolder(),
            onChooseFolder = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun FolderSelectedPreview() {
    AndromacsTheme {
        FolderSetupScreen(
            state = FolderSetupState.Loaded("content://com.android.externalstorage.documents/tree/primary%3AOrg"),
            onChooseFolder = {},
        )
    }
}
