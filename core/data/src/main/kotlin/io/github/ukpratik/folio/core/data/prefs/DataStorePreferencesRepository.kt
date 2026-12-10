// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.ukpratik.folio.core.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.ukpratik.folio.core.domain.repository.PreferencesRepository
import io.github.ukpratik.folio.core.model.Adjustments
import io.github.ukpratik.folio.core.model.Enhancement
import io.github.ukpratik.folio.core.model.EnhancementMode
import io.github.ukpratik.folio.core.model.PageSize
import io.github.ukpratik.folio.core.model.QualityPreset
import io.github.ukpratik.folio.core.model.UpdateReminder
import io.github.ukpratik.folio.core.model.UserPreferences
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "folio_prefs")

@Singleton
internal class DataStorePreferencesRepository @Inject constructor(
    @ApplicationContext context: Context,
) : PreferencesRepository {
    private val store = context.dataStore

    override val preferences: Flow<UserPreferences> = store.data.map { it.toModel() }

    override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
        store.edit { prefs ->
            val next = transform(prefs.toModel())
            prefs.putOrRemove(PAGE_SIZE, next.defaultPageSize?.name)
            prefs[QUALITY] = next.defaultQuality.name
            prefs[CAMERA_ASKED] = next.cameraPermissionRequested
            prefs.putOrRemove(SAVE_FOLDER, next.lastSaveFolderUri)
            prefs[UPDATE_REMINDER] = next.updateReminder.name
            next.lastUpdatePromptAt.let { at -> if (at == null) prefs.remove(UPDATE_PROMPTED_AT) else prefs[UPDATE_PROMPTED_AT] = at }
            prefs[REMEMBER_LOOK] = next.rememberLastEnhancement
            val look = next.lastEnhancement
            if (look == null) {
                prefs.remove(LOOK_MODE)
                prefs.remove(LOOK_BRIGHTNESS)
                prefs.remove(LOOK_CONTRAST)
            } else {
                prefs[LOOK_MODE] = look.mode.name
                prefs[LOOK_BRIGHTNESS] = look.adjustments.brightness
                prefs[LOOK_CONTRAST] = look.adjustments.contrast
            }
        }
    }

    private fun Preferences.toModel() = UserPreferences(
        defaultPageSize = this[PAGE_SIZE]?.let { name -> PageSize.entries.firstOrNull { it.name == name } },
        defaultQuality = this[QUALITY]?.let { name -> QualityPreset.entries.firstOrNull { it.name == name } } ?: QualityPreset.BALANCED,
        cameraPermissionRequested = this[CAMERA_ASKED] ?: false,
        lastSaveFolderUri = this[SAVE_FOLDER],
        updateReminder = this[UPDATE_REMINDER]?.let { name -> UpdateReminder.entries.firstOrNull { it.name == name } }
            ?: UpdateReminder.EVERY_LAUNCH,
        lastUpdatePromptAt = this[UPDATE_PROMPTED_AT],
        rememberLastEnhancement = this[REMEMBER_LOOK] ?: false,
        lastEnhancement = lastLook(),
    )

    /** The saved look, or null if none is saved or it doesn't decode (an unknown mode or out-of-range value). */
    private fun Preferences.lastLook(): Enhancement? {
        val mode = this[LOOK_MODE]?.let { name -> EnhancementMode.entries.firstOrNull { it.name == name } } ?: return null
        return runCatching { Enhancement(mode, Adjustments(this[LOOK_BRIGHTNESS] ?: 0f, this[LOOK_CONTRAST] ?: 0f)) }.getOrNull()
    }

    private fun androidx.datastore.preferences.core.MutablePreferences.putOrRemove(key: Preferences.Key<String>, value: String?) {
        if (value == null) remove(key) else this[key] = value
    }

    private companion object {
        val PAGE_SIZE = stringPreferencesKey("default_page_size")
        val QUALITY = stringPreferencesKey("default_quality")
        val CAMERA_ASKED = booleanPreferencesKey("camera_permission_requested")
        val SAVE_FOLDER = stringPreferencesKey("last_save_folder")
        val UPDATE_REMINDER = stringPreferencesKey("update_reminder")
        val UPDATE_PROMPTED_AT = longPreferencesKey("update_prompted_at")
        val REMEMBER_LOOK = booleanPreferencesKey("remember_last_enhancement")
        val LOOK_MODE = stringPreferencesKey("last_enhancement_mode")
        val LOOK_BRIGHTNESS = floatPreferencesKey("last_enhancement_brightness")
        val LOOK_CONTRAST = floatPreferencesKey("last_enhancement_contrast")
    }
}
