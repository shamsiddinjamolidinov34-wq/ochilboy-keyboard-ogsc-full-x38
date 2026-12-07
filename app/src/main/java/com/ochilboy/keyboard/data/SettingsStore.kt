package com.ochilboy.keyboard.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.ochilboy.keyboard.model.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "ochilboy_settings")

data class KeyboardSettings(
    val uiLanguage: UiLanguage = UiLanguage.SYSTEM,
    val enabledScripts: Set<String> = setOf(ScriptMode.UZ_NEW.id, ScriptMode.UZ_OLD.id, ScriptMode.UZ_CYR.id, ScriptMode.UZ_AUTO.id),
    val currentScript: ScriptMode = ScriptMode.UZ_NEW,
    val targetTranslateLang: String = "English",
    val soundPreset: SoundPreset = SoundPreset.COMPUTER,
    val soundVolume: Float = 0.8f,
    val hapticEnabled: Boolean = true,
    val fontSizeSp: Float = 17f,
    val keyHeightDp: Float = 46f,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val showNumberRow: Boolean = true,
    val clipboardEnabled: Boolean = true,
    val clipboardSaveScreenshots: Boolean = true,
    val clipboardMaxItems: Int = 25,
    val voiceEngineMode: VoiceEngineMode = VoiceEngineMode.AUTO,
    val preferredAi: AiProvider = AiProvider.GEMINI,
    val geminiEnabled: Boolean = true,
    val openaiEnabled: Boolean = false,
    val textTone: TextTone = TextTone.NORMAL,
    val liftToTypeEnabled: Boolean = false
)

class SettingsStore(private val context: Context) {

    private object Keys {
        val UI_LANG = stringPreferencesKey("ui_lang")
        val ENABLED_SCRIPTS = stringSetPreferencesKey("enabled_scripts")
        val CURRENT_SCRIPT = stringPreferencesKey("current_script")
        val TRANSLATE_LANG = stringPreferencesKey("translate_lang")
        val SOUND_PRESET = stringPreferencesKey("sound_preset")
        val SOUND_VOLUME = floatPreferencesKey("sound_volume")
        val HAPTIC = booleanPreferencesKey("haptic")
        val FONT_SIZE = floatPreferencesKey("font_size")
        val KEY_HEIGHT = floatPreferencesKey("key_height")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val SHOW_NUMBERS = booleanPreferencesKey("show_numbers")
        val CLIPBOARD_ENABLED = booleanPreferencesKey("clipboard_enabled")
        val CLIPBOARD_SCREENSHOTS = booleanPreferencesKey("clipboard_screenshots")
        val CLIPBOARD_MAX = intPreferencesKey("clipboard_max")
        val VOICE_ENGINE = stringPreferencesKey("voice_engine")
        val PREFERRED_AI = stringPreferencesKey("preferred_ai")
        val GEMINI_ENABLED = booleanPreferencesKey("gemini_enabled")
        val OPENAI_ENABLED = booleanPreferencesKey("openai_enabled")
        val TEXT_TONE = stringPreferencesKey("text_tone")
        val LIFT_TO_TYPE = booleanPreferencesKey("lift_to_type")
    }

    private val encryptedPrefs by lazy {
        try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                "ochilboy_secure_keys",
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (_: Exception) {
            context.getSharedPreferences("ochilboy_keys_fallback", Context.MODE_PRIVATE)
        }
    }

    val settingsFlow: Flow<KeyboardSettings> = context.dataStore.data.map { prefs ->
        KeyboardSettings(
            uiLanguage = UiLanguage.entries.find { it.code == prefs[Keys.UI_LANG] } ?: UiLanguage.SYSTEM,
            enabledScripts = prefs[Keys.ENABLED_SCRIPTS] ?: setOf(ScriptMode.UZ_NEW.id, ScriptMode.UZ_OLD.id, ScriptMode.UZ_CYR.id, ScriptMode.UZ_AUTO.id),
            currentScript = ScriptMode.entries.find { it.id == prefs[Keys.CURRENT_SCRIPT] } ?: ScriptMode.UZ_NEW,
            targetTranslateLang = prefs[Keys.TRANSLATE_LANG] ?: "English",
            soundPreset = SoundPreset.entries.find { it.id == prefs[Keys.SOUND_PRESET] } ?: SoundPreset.COMPUTER,
            soundVolume = prefs[Keys.SOUND_VOLUME] ?: 0.8f,
            hapticEnabled = prefs[Keys.HAPTIC] ?: true,
            fontSizeSp = prefs[Keys.FONT_SIZE] ?: 17f,
            keyHeightDp = prefs[Keys.KEY_HEIGHT] ?: 46f,
            themeMode = ThemeMode.entries.find { it.id == prefs[Keys.THEME_MODE] } ?: ThemeMode.DARK,
            showNumberRow = prefs[Keys.SHOW_NUMBERS] ?: true,
            clipboardEnabled = prefs[Keys.CLIPBOARD_ENABLED] ?: true,
            clipboardSaveScreenshots = prefs[Keys.CLIPBOARD_SCREENSHOTS] ?: true,
            clipboardMaxItems = prefs[Keys.CLIPBOARD_MAX] ?: 25,
            voiceEngineMode = VoiceEngineMode.entries.find { it.id == prefs[Keys.VOICE_ENGINE] } ?: VoiceEngineMode.AUTO,
            preferredAi = AiProvider.entries.find { it.id == prefs[Keys.PREFERRED_AI] } ?: AiProvider.GEMINI,
            geminiEnabled = prefs[Keys.GEMINI_ENABLED] ?: true,
            openaiEnabled = prefs[Keys.OPENAI_ENABLED] ?: false,
            textTone = TextTone.entries.find { it.id == prefs[Keys.TEXT_TONE] } ?: TextTone.NORMAL,
            liftToTypeEnabled = prefs[Keys.LIFT_TO_TYPE] ?: false
        )
    }

    suspend fun update(block: (MutablePreferences) -> Unit) {
        context.dataStore.edit(block)
    }

    suspend fun setUiLanguage(lang: UiLanguage) = update { it[Keys.UI_LANG] = lang.code }
    suspend fun setCurrentScript(script: ScriptMode) = update { it[Keys.CURRENT_SCRIPT] = script.id }
    suspend fun setEnabledScripts(scripts: Set<String>) = update { it[Keys.ENABLED_SCRIPTS] = scripts }
    suspend fun setTranslateLang(lang: String) = update { it[Keys.TRANSLATE_LANG] = lang }
    suspend fun setSoundPreset(preset: SoundPreset) = update { it[Keys.SOUND_PRESET] = preset.id }
    suspend fun setSoundVolume(vol: Float) = update { it[Keys.SOUND_VOLUME] = vol }
    suspend fun setHaptic(enabled: Boolean) = update { it[Keys.HAPTIC] = enabled }
    suspend fun setFontSize(size: Float) = update { it[Keys.FONT_SIZE] = size }
    suspend fun setKeyHeight(height: Float) = update { it[Keys.KEY_HEIGHT] = height }
    suspend fun setThemeMode(mode: ThemeMode) = update { it[Keys.THEME_MODE] = mode.id }
    suspend fun setShowNumbers(show: Boolean) = update { it[Keys.SHOW_NUMBERS] = show }
    suspend fun setClipboardEnabled(enabled: Boolean) = update { it[Keys.CLIPBOARD_ENABLED] = enabled }
    suspend fun setClipboardScreenshots(enabled: Boolean) = update { it[Keys.CLIPBOARD_SCREENSHOTS] = enabled }
    suspend fun setClipboardMaxItems(max: Int) = update { it[Keys.CLIPBOARD_MAX] = max }
    suspend fun setVoiceEngine(mode: VoiceEngineMode) = update { it[Keys.VOICE_ENGINE] = mode.id }
    suspend fun setPreferredAi(ai: AiProvider) = update { it[Keys.PREFERRED_AI] = ai.id }
    suspend fun setGeminiEnabled(enabled: Boolean) = update { it[Keys.GEMINI_ENABLED] = enabled }
    suspend fun setOpenAiEnabled(enabled: Boolean) = update { it[Keys.OPENAI_ENABLED] = enabled }
    suspend fun setTextTone(tone: TextTone) = update { it[Keys.TEXT_TONE] = tone.id }
    suspend fun setLiftToType(enabled: Boolean) = update { it[Keys.LIFT_TO_TYPE] = enabled }

    fun getApiKey(provider: AiProvider): String {
        return encryptedPrefs.getString("key_${provider.id}", "") ?: ""
    }

    fun getWorkingGeminiModel(): String? {
        return encryptedPrefs.getString("working_gemini_model", null)
    }

    fun saveWorkingGeminiModel(model: String) {
        encryptedPrefs.edit().putString("working_gemini_model", model).apply()
    }

    fun saveApiKey(provider: AiProvider, key: String) {
        encryptedPrefs.edit().putString("key_${provider.id}", key.trim()).apply()
    }
}
