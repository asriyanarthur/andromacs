package com.example.andromacs.feature.capture

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.andromacs.core.editor.CaptureTemplate
import com.example.andromacs.core.editor.CaptureTemplateCodec
import com.example.andromacs.core.editor.CaptureTemplates
import kotlinx.coroutines.flow.first

/**
 * DataStore-backed capture templates (T-054).
 *
 * Custom templates are stored as one JSON string (`capture_templates`); the
 * built-in inbox template is always present and cannot be modified or deleted.
 * Corrupt JSON degrades to "no custom templates" and never blocks capture.
 */
class DataStoreCaptureTemplateRepository(
    private val dataStore: DataStore<Preferences>,
) : CaptureTemplateRepository {

    override suspend fun templates(): List<CaptureTemplate> {
        val stored = dataStore.data.first()[Keys.TEMPLATES]
        val custom = CaptureTemplateCodec.decode(stored)
            .filter { template -> template.id != CaptureTemplates.DEFAULT_ID }
        return listOf(CaptureTemplates.default()) + custom
    }

    override suspend fun save(template: CaptureTemplate) {
        if (template.id == CaptureTemplates.DEFAULT_ID) return
        mutate { current ->
            val index = current.indexOfFirst { existing -> existing.id == template.id }
            if (index >= 0) {
                current.toMutableList().also { it[index] = template }
            } else {
                current + template
            }
        }
    }

    override suspend fun delete(id: String) {
        if (id == CaptureTemplates.DEFAULT_ID) return
        mutate { current -> current.filterNot { template -> template.id == id } }
    }

    private suspend fun mutate(block: (List<CaptureTemplate>) -> List<CaptureTemplate>) {
        dataStore.edit { preferences ->
            val current = CaptureTemplateCodec.decode(preferences[Keys.TEMPLATES])
                .filter { template -> template.id != CaptureTemplates.DEFAULT_ID }
            preferences[Keys.TEMPLATES] = CaptureTemplateCodec.encode(block(current))
        }
    }

    private object Keys {
        val TEMPLATES: Preferences.Key<String> = stringPreferencesKey("capture_templates")
    }
}
