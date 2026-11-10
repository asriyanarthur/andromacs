package com.example.andromacs.feature.capture

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.andromacs.R
import com.example.andromacs.core.editor.CaptureTemplate
import com.example.andromacs.core.editor.CaptureTemplateValidation
import com.example.andromacs.core.editor.CaptureTemplates
import com.example.andromacs.core.logging.AppLog

/** Capture template manager route (T-054). */
@Composable
fun CaptureTemplatesRoute(
    repository: CaptureTemplateRepository,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: CaptureTemplatesViewModel = viewModel(
        key = "capture-templates",
        factory = CaptureTemplatesViewModel.factory(repository),
    )
    val state by viewModel.state.collectAsState()

    BackHandler(onBack = onBack)

    CaptureTemplatesScreen(
        state = state,
        onBack = {
            AppLog.event("ui.capture_templates.back")
            onBack()
        },
        onCreate = viewModel::startCreate,
        onEdit = viewModel::startEdit,
        onDelete = viewModel::delete,
        onUpdate = viewModel::update,
        onSave = viewModel::save,
        onCancelEdit = viewModel::cancelEdit,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CaptureTemplatesScreen(
    state: CaptureTemplatesUiState,
    onBack: () -> Unit = {},
    onCreate: () -> Unit = {},
    onEdit: (CaptureTemplate) -> Unit = {},
    onDelete: (CaptureTemplate) -> Unit = {},
    onUpdate: ((CaptureTemplate) -> CaptureTemplate) -> Unit = {},
    onSave: () -> Unit = {},
    onCancelEdit: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.capture_templates_title)) },
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text(text = stringResource(R.string.capture_templates_back))
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.loading) {
                CircularProgressIndicator()
                return@Column
            }

            val editing = state.editing
            if (editing == null) {
                TemplateList(
                    state = state,
                    onCreate = onCreate,
                    onEdit = onEdit,
                    onDelete = onDelete,
                )
            } else {
                TemplateForm(
                    editing = editing,
                    isNew = state.isNew,
                    validation = state.validation,
                    saving = state.saving,
                    onUpdate = onUpdate,
                    onSave = onSave,
                    onCancel = onCancelEdit,
                )
            }

            if (state.error) {
                Text(
                    text = stringResource(R.string.capture_templates_error),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("ct-error-storage"),
                )
            }
        }
    }
}

@Composable
private fun TemplateList(
    state: CaptureTemplatesUiState,
    onCreate: () -> Unit,
    onEdit: (CaptureTemplate) -> Unit,
    onDelete: (CaptureTemplate) -> Unit,
) {
    Text(
        text = stringResource(R.string.capture_templates_explanation),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Button(
        onClick = onCreate,
        modifier = Modifier.testTag("ct-add"),
    ) {
        Text(text = stringResource(R.string.capture_templates_add))
    }
    state.templates.forEach { template ->
        val builtIn = template.id == CaptureTemplates.DEFAULT_ID
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = template.name, style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = template.targetFile,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (builtIn) {
                        Text(
                            text = stringResource(R.string.capture_templates_builtin),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }
                if (!builtIn) {
                    TextButton(
                        onClick = { onEdit(template) },
                        modifier = Modifier.testTag("ct-edit-${template.id}"),
                    ) {
                        Text(text = stringResource(R.string.capture_templates_edit))
                    }
                    TextButton(
                        onClick = { onDelete(template) },
                        modifier = Modifier.testTag("ct-delete-${template.id}"),
                    ) {
                        Text(text = stringResource(R.string.capture_templates_delete))
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun TemplateForm(
    editing: CaptureTemplate,
    isNew: Boolean,
    validation: CaptureTemplateValidation?,
    saving: Boolean,
    onUpdate: ((CaptureTemplate) -> CaptureTemplate) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    Text(
        text = stringResource(
            if (isNew) R.string.capture_templates_new else R.string.capture_templates_edit_title,
        ),
        style = MaterialTheme.typography.titleSmall,
    )
    var tagsText by remember(editing.id) {
        mutableStateOf(editing.tags.joinToString(", "))
    }
    OutlinedTextField(
        value = editing.name,
        onValueChange = { value -> onUpdate { it.copy(name = value) } },
        label = { Text(stringResource(R.string.capture_templates_name)) },
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ct-name"),
        singleLine = true,
    )
    OutlinedTextField(
        value = editing.targetFile,
        onValueChange = { value -> onUpdate { it.copy(targetFile = value) } },
        label = { Text(stringResource(R.string.capture_templates_target)) },
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ct-target"),
        singleLine = true,
    )
    OutlinedTextField(
        value = editing.headline,
        onValueChange = { value -> onUpdate { it.copy(headline = value) } },
        label = { Text(stringResource(R.string.capture_templates_headline)) },
        supportingText = { Text(stringResource(R.string.capture_templates_placeholders)) },
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ct-headline"),
        singleLine = true,
    )
    OutlinedTextField(
        value = editing.todoKeyword.orEmpty(),
        onValueChange = { value ->
            onUpdate { it.copy(todoKeyword = value.trim().ifEmpty { null }) }
        },
        label = { Text(stringResource(R.string.capture_templates_todo)) },
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ct-todo"),
        singleLine = true,
    )
    OutlinedTextField(
        value = tagsText,
        onValueChange = { value ->
            tagsText = value
            onUpdate {
                it.copy(
                    tags = value.split(',')
                        .map(String::trim)
                        .filter(String::isNotEmpty),
                )
            }
        },
        label = { Text(stringResource(R.string.capture_templates_tags)) },
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ct-tags"),
        singleLine = true,
    )
    OutlinedTextField(
        value = editing.body,
        onValueChange = { value -> onUpdate { it.copy(body = value) } },
        label = { Text(stringResource(R.string.capture_templates_body)) },
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ct-body"),
        minLines = 3,
    )
    validation?.let { invalid ->
        if (invalid is CaptureTemplateValidation.Invalid) {
            Text(
                text = validationText(invalid),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag("ct-error"),
            )
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = onSave,
            enabled = !saving,
            modifier = Modifier.testTag("ct-save"),
        ) {
            Text(text = stringResource(R.string.capture_templates_save))
        }
        TextButton(onClick = onCancel) {
            Text(text = stringResource(R.string.capture_templates_cancel))
        }
    }
}

@Composable
private fun validationText(invalid: CaptureTemplateValidation.Invalid): String =
    stringResource(
        when (invalid.reason) {
            CaptureTemplateValidation.Reason.EMPTY_ID -> R.string.capture_templates_error_id
            CaptureTemplateValidation.Reason.EMPTY_NAME -> R.string.capture_templates_error_name
            CaptureTemplateValidation.Reason.UNSAFE_TARGET ->
                R.string.capture_templates_error_target

            CaptureTemplateValidation.Reason.EMPTY_HEADLINE ->
                R.string.capture_templates_error_headline

            CaptureTemplateValidation.Reason.INVALID_TAG -> R.string.capture_templates_error_tag
        },
    )
