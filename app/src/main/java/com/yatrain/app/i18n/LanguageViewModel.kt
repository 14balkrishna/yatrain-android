package com.yatrain.app.i18n

import android.app.Application
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private val android.app.Application.dataStore by preferencesDataStore("yatrain_prefs")
private val KEY_LANGUAGE = stringPreferencesKey("language_code")

class LanguageViewModel(app: Application) : AndroidViewModel(app) {

    private val _languageCode = MutableStateFlow("en")
    val languageCode: StateFlow<String> = _languageCode.asStateFlow()

    /** Mirrors MlKitTranslator.state so any composable can observe download progress. */
    val translatorState: StateFlow<MlKitTranslator.State> = MlKitTranslator.state

    init {
        viewModelScope.launch {
            app.dataStore.data
                .map { it[KEY_LANGUAGE] ?: "en" }
                .collect { code ->
                    _languageCode.value = code
                    AppLanguagePrefs.set(app, code)   // readable from alarm receivers
                    MlKitTranslator.prepare(code)   // download model on startup if needed
                }
        }
    }

    fun setLanguage(code: String) {
        if (code == _languageCode.value) return
        _languageCode.value = code              // switch static strings immediately (behind overlay)
        MlKitTranslator.startOverlay(code)      // singleton — visible to MainActivity
        viewModelScope.launch {
            getApplication<Application>().dataStore.edit { prefs ->
                prefs[KEY_LANGUAGE] = code
            }
            // Keep overlay up for at least 1.3 s AND until model is ready
            val minDelay = async { kotlinx.coroutines.delay(1300L) }
            val download = async { MlKitTranslator.prepare(code) }
            awaitAll(minDelay, download)
            MlKitTranslator.stopOverlay()
        }
    }
}

/** The app language mirrored into SharedPreferences so background code (alarm
 *  receivers, notifications) can read it synchronously. */
object AppLanguagePrefs {
    private const val PREFS = "yatrain_app_language"
    fun set(c: android.content.Context, code: String) =
        c.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit().putString("code", code).apply()
    fun get(c: android.content.Context): String =
        c.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getString("code", "en") ?: "en"
}
