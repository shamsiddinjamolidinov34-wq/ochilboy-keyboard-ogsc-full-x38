package com.ochilboy.keyboard.ime

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.net.Uri
import android.os.Build
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.compose.runtime.*
import androidx.compose.ui.platform.AbstractComposeView
import androidx.core.content.FileProvider
import androidx.core.view.inputmethod.EditorInfoCompat
import androidx.core.view.inputmethod.InputConnectionCompat
import androidx.core.view.inputmethod.InputContentInfoCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.ochilboy.keyboard.MainActivity
import com.ochilboy.keyboard.ai.AiClient
import com.ochilboy.keyboard.audio.SoundEngine
import com.ochilboy.keyboard.audio.VoiceInputManager
import com.ochilboy.keyboard.data.KeyboardSettings
import com.ochilboy.keyboard.data.NetworkUtils
import com.ochilboy.keyboard.data.SettingsStore
import com.ochilboy.keyboard.model.AiProvider
import com.ochilboy.keyboard.model.ClipboardItem
import com.ochilboy.keyboard.model.ScriptMode
import com.ochilboy.keyboard.model.VoiceEngineMode
import com.ochilboy.keyboard.ui.KeyboardScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class OchilboyImeService : InputMethodService(),
    LifecycleOwner,
    SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private lateinit var settingsStore: SettingsStore
    private lateinit var soundEngine: SoundEngine
    private lateinit var voiceManager: VoiceInputManager
    private lateinit var clipImagesDir: File
    private lateinit var clipHistoryFile: File
    @Volatile private var cachedSettings: KeyboardSettings = KeyboardSettings()
    private val aiClient = AiClient()
    private var rootComposeView: View? = null

    private var isNumericField by mutableStateOf(false)
    private var isPasswordField by mutableStateOf(false)
    private var currentImeAction by mutableIntStateOf(EditorInfo.IME_ACTION_NONE)
    private var isMultiLineField by mutableStateOf(false)
    private var clipboardHistory = mutableStateListOf<ClipboardItem>()
    private var lastUndoSnapshot by mutableStateOf<String?>(null)
    private var statusMessage by mutableStateOf<String?>(null)
    private var isRecordingVoice by mutableStateOf(false)
    private var voiceTranslateMode by mutableStateOf(false)
    private var keyboardSessionId by mutableIntStateOf(0)
    private var showMissingVoiceKeyActions by mutableStateOf(false)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    override fun onCreate() {
        super.onCreate()
        savedStateController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)

        settingsStore = SettingsStore(this)
        soundEngine = SoundEngine(this)
        voiceManager = VoiceInputManager(this)
        clipImagesDir = File(filesDir, "clipboard_images").apply { mkdirs() }
        clipHistoryFile = File(filesDir, "clipboard_history.json")
        loadSavedClipboard()

        scope.launch {
            settingsStore.settingsFlow.collect { cfg ->
                cachedSettings = cfg
            }
        }

        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.addPrimaryClipChangedListener {
            capturePrimaryClipSync(cm)
        }
        capturePrimaryClipSync(cm)
    }

    private fun announce(msg: String) {
        statusMessage = msg
        rootComposeView?.announceForAccessibility(msg)
    }

    private fun loadSavedClipboard() {
        try {
            if (!clipHistoryFile.exists()) return
            val arr = JSONArray(clipHistoryFile.readText())
            clipboardHistory.clear()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val imgPath = obj.optString("imagePath", "").takeIf { it.isNotBlank() && File(it).exists() }
                clipboardHistory.add(
                    ClipboardItem(
                        id = obj.getLong("id"),
                        text = obj.optString("text", ""),
                        imagePath = imgPath,
                        mimeType = obj.optString("mimeType", "text/plain"),
                        pinned = obj.optBoolean("pinned", false)
                    )
                )
            }
        } catch (_: Exception) {
        }
    }

    private fun saveClipboardToDisk() {
        try {
            val arr = JSONArray()
            clipboardHistory.forEach { item ->
                arr.put(
                    JSONObject()
                        .put("id", item.id)
                        .put("text", item.text)
                        .put("imagePath", item.imagePath ?: "")
                        .put("mimeType", item.mimeType)
                        .put("pinned", item.pinned)
                )
            }
            clipHistoryFile.writeText(arr.toString())
        } catch (_: Exception) {
        }
    }

    private fun capturePrimaryClipSync(cm: ClipboardManager) {
        val settings = cachedSettings
        if (!settings.clipboardEnabled) return
        try {
            val clip = cm.primaryClip ?: return
            if (clip.itemCount == 0) return
            val item = clip.getItemAt(0)
            val mime = clip.description?.getMimeType(0) ?: "text/plain"

            if (item.uri != null && mime.startsWith("image/")) {
                if (settings.clipboardSaveScreenshots) {
                    saveClipboardImage(item.uri, mime, settings.clipboardMaxItems)
                }
                return
            }

            val text = (item.text ?: item.coerceToText(this))?.toString()
            if (!text.isNullOrBlank() && clipboardHistory.none { it.imagePath == null && it.text == text }) {
                addClipboardItem(
                    ClipboardItem(id = System.currentTimeMillis(), text = text),
                    settings.clipboardMaxItems
                )
            }
        } catch (_: Exception) {
        }
    }

    private fun saveClipboardImage(uri: Uri, mimeType: String, maxItems: Int) {
        try {
            val ext = if (mimeType.contains("png")) "png" else "jpg"
            val id = System.currentTimeMillis()
            val outFile = File(clipImagesDir, "clip_$id.$ext")
            contentResolver.openInputStream(uri)?.use { input ->
                outFile.outputStream().use { output -> input.copyTo(output) }
            } ?: return
            if (outFile.length() > 0) {
                addClipboardItem(
                    ClipboardItem(
                        id = id,
                        text = "Skrinshot / Rasm",
                        imagePath = outFile.absolutePath,
                        mimeType = mimeType
                    ),
                    maxItems
                )
            }
        } catch (_: Exception) {
        }
    }

    private fun addClipboardItem(item: ClipboardItem, maxItems: Int) {
        clipboardHistory.add(0, item)
        while (clipboardHistory.size > maxItems.coerceAtLeast(5)) {
            val lastUnpinned = clipboardHistory.indexOfLast { !it.pinned }
            if (lastUnpinned >= 0) {
                val removed = clipboardHistory.removeAt(lastUnpinned)
                removed.imagePath?.let { File(it).delete() }
            } else break
        }
        saveClipboardToDisk()
    }

    private fun commitClipboardText(text: String) {
        currentInputConnection?.commitText(text, 1)
        soundEngine.vibrateClipboardPaste()
        announce("Matn qo‘yildi")
    }

    private fun commitClipboardImage(item: ClipboardItem) {
        val path = item.imagePath ?: return
        val file = File(path)
        if (!file.exists()) {
            announce("Rasm fayli topilmadi")
            return
        }
        val ic = currentInputConnection ?: return
        val editorInfo = currentInputEditorInfo ?: return
        val mimeTypes = EditorInfoCompat.getContentMimeTypes(editorInfo)
        val supportsImage = mimeTypes.any { ClipDescription.compareMimeTypes(it, item.mimeType) || it == "image/*" }
        if (!supportsImage) {
            announce("Bu maydon rasm/skrinshot qabul qilmaydi")
            return
        }

        try {
            val contentUri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val contentInfo = InputContentInfoCompat(
                contentUri,
                ClipDescription("Ochilboy Clipboard Image", arrayOf(item.mimeType)),
                null
            )
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
                InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION
            } else 0
            InputConnectionCompat.commitContent(ic, editorInfo, contentInfo, flags, null)
            soundEngine.vibrateClipboardPaste()
            announce("Skrinshot qo‘yildi")
        } catch (_: Exception) {
            announce("Rasmni qo‘yib bo‘lmadi")
        }
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        val inputType = info?.inputType ?: 0
        val klass = inputType and InputType.TYPE_MASK_CLASS
        val variation = inputType and InputType.TYPE_MASK_VARIATION

        isNumericField = klass == InputType.TYPE_CLASS_NUMBER || klass == InputType.TYPE_CLASS_PHONE
        isMultiLineField = (inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0
        val imeOpts = info?.imeOptions ?: 0
        val noEnter = (imeOpts and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
        currentImeAction = if (noEnter || isMultiLineField) EditorInfo.IME_ACTION_NONE else (imeOpts and EditorInfo.IME_MASK_ACTION)
        isPasswordField = klass == InputType.TYPE_CLASS_TEXT && (
            variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            ) || (klass == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
        statusMessage = null
        showMissingVoiceKeyActions = false
        keyboardSessionId++

        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        capturePrimaryClipSync(cm)
    }

    override fun onCreateInputView(): View {
        val composeView = object : AbstractComposeView(this) {
            @Composable
            override fun Content() {
                val settings by settingsStore.settingsFlow.collectAsState(initial = KeyboardSettings())

                KeyboardScreen(
                    sessionId = keyboardSessionId,
                    settings = settings,
                    isNumericField = isNumericField,
                    isPasswordField = isPasswordField,
                    clipboardItems = clipboardHistory,
                    undoAvailable = lastUndoSnapshot != null,
                    statusMessage = statusMessage,
                    isRecordingVoice = isRecordingVoice,
                    enterActionLabel = resolveEnterLabel(),
                    enterActionIcon = resolveEnterIcon(),
                    showMissingVoiceKeyActions = showMissingVoiceKeyActions,
                    onOpenAiKeySettings = {
                        showMissingVoiceKeyActions = false
                        val intent = Intent(this@OchilboyImeService, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            putExtra(MainActivity.EXTRA_OPEN_TAB, 2)
                        }
                        startActivity(intent)
                    },
                    onOpenOfflineVoiceSettings = {
                        showMissingVoiceKeyActions = false
                        val intent = Intent(this@OchilboyImeService, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            putExtra(MainActivity.EXTRA_OPEN_TAB, 1)
                        }
                        startActivity(intent)
                    },
                    onSwitchToSystemVoice = {
                        showMissingVoiceKeyActions = false
                        scope.launch {
                            settingsStore.setVoiceEngine(VoiceEngineMode.SYSTEM)
                            val updated = settingsStore.settingsFlow.first()
                            handleVoiceToggle(updated, voiceTranslateMode)
                        }
                    },
                    onKeyCommit = { text ->
                        soundEngine.playKeyFeedback(settings.soundPreset, settings.soundVolume, settings.hapticEnabled)
                        val ic = currentInputConnection ?: return@KeyboardScreen
                        if (!isNumericField && settings.currentScript == ScriptMode.UZ_AUTO) {
                            Transliterator.commitWithAutoConvert(ic, text)
                        } else {
                            ic.commitText(text, 1)
                        }
                    },
                    onPasteClipboardText = { txt -> commitClipboardText(txt) },
                    onPasteImage = { item -> commitClipboardImage(item) },
                    onBackspace = {
                        soundEngine.playKeyFeedback(settings.soundPreset, settings.soundVolume, settings.hapticEnabled)
                        currentInputConnection?.deleteSurroundingText(1, 0)
                    },
                    onEnter = {
                        soundEngine.playKeyFeedback(settings.soundPreset, settings.soundVolume, settings.hapticEnabled)
                        val ic = currentInputConnection
                        if (ic != null && currentImeAction != EditorInfo.IME_ACTION_NONE && currentImeAction != EditorInfo.IME_ACTION_UNSPECIFIED) {
                            ic.performEditorAction(currentImeAction)
                        } else {
                            ic?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
                            ic?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
                        }
                    },
                    onSelectScript = { chosen ->
                        scope.launch { settingsStore.setCurrentScript(chosen) }
                        announce("Yozuv turi: ${chosen.fullName}")
                    },
                    onCycleScript = {
                        val enabled = ScriptMode.entries.filter { it.id in settings.enabledScripts }
                        if (enabled.isNotEmpty()) {
                            val idx = enabled.indexOf(settings.currentScript)
                            val next = enabled[(idx + 1) % enabled.size]
                            scope.launch { settingsStore.setCurrentScript(next) }
                        }
                    },
                    onCycleTone = {
                        val tones = com.ochilboy.keyboard.model.TextTone.entries
                        val next = tones[(tones.indexOf(settings.textTone) + 1) % tones.size]
                        scope.launch { settingsStore.setTextTone(next) }
                    },
                    onAiTranslate = {
                        runAiOnCurrentText(settings) { provider, key, text ->
                            aiClient.translateText(provider, key, text, settings.targetTranslateLang, settingsStore.getWorkingGeminiModel()) { m -> settingsStore.saveWorkingGeminiModel(m) }
                        }
                    },
                    onAiToneFix = {
                        runAiOnCurrentText(settings) { provider, key, text ->
                            aiClient.applyToneAndFix(provider, key, text, settings.textTone, settingsStore.getWorkingGeminiModel()) { m -> settingsStore.saveWorkingGeminiModel(m) }
                        }
                    },
                    onUndoAi = {
                        val prev = lastUndoSnapshot ?: return@KeyboardScreen
                        replaceAllInputText(prev)
                        lastUndoSnapshot = null
                        announce("Asl matn qaytarildi")
                    },
                    onToggleVoice = { withTranslate ->
                        handleVoiceToggle(settings, withTranslate)
                    },
                    onTogglePinClipboard = { id ->
                        val idx = clipboardHistory.indexOfFirst { it.id == id }
                        if (idx >= 0) {
                            clipboardHistory[idx] = clipboardHistory[idx].copy(pinned = !clipboardHistory[idx].pinned)
                            saveClipboardToDisk()
                        }
                    },
                    onDeleteClipboard = { id ->
                        val idx = clipboardHistory.indexOfFirst { it.id == id }
                        if (idx >= 0) {
                            clipboardHistory[idx].imagePath?.let { File(it).delete() }
                            clipboardHistory.removeAt(idx)
                            saveClipboardToDisk()
                        }
                    },
                    onGetCurrentWordPrefix = {
                        val before = currentInputConnection?.getTextBeforeCursor(24, 0)?.toString() ?: ""
                        before.takeLastWhile { !it.isWhitespace() }
                    },
                    onReplaceCurrentWord = { word ->
                        val ic = currentInputConnection ?: return@KeyboardScreen
                        val before = ic.getTextBeforeCursor(24, 0)?.toString() ?: ""
                        val prefix = before.takeLastWhile { !it.isWhitespace() }
                        if (prefix.isNotEmpty()) ic.deleteSurroundingText(prefix.length, 0)
                        ic.commitText("$word ", 1)
                    },
                    onRefreshClipboard = {
                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        capturePrimaryClipSync(cm)
                        announce(if (clipboardHistory.isEmpty()) "Bufer bo‘sh" else "Bufer ochildi, ${clipboardHistory.size} ta yozuv")
                    },
                    onHideKeyboard = {
                        requestHideSelf(0)
                    },
                    onOpenSettings = {
                        val intent = Intent(this@OchilboyImeService, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        startActivity(intent)
                    }
                )
            }
        }

        rootComposeView = composeView
        composeView.setViewTreeLifecycleOwner(this)
        composeView.setViewTreeSavedStateRegistryOwner(this)
        window?.window?.decorView?.let { decor ->
            decor.setViewTreeLifecycleOwner(this)
            decor.setViewTreeSavedStateRegistryOwner(this)
        }
        return composeView
    }

    private fun resolveActiveAi(settings: KeyboardSettings): Pair<AiProvider, String>? {
        val prefKey = settingsStore.getApiKey(settings.preferredAi)
        val prefEnabled = if (settings.preferredAi == AiProvider.GEMINI) settings.geminiEnabled else settings.openaiEnabled
        if (prefEnabled && prefKey.isNotBlank()) return settings.preferredAi to prefKey

        val alt = if (settings.preferredAi == AiProvider.GEMINI) AiProvider.OPENAI else AiProvider.GEMINI
        val altKey = settingsStore.getApiKey(alt)
        val altEnabled = if (alt == AiProvider.GEMINI) settings.geminiEnabled else settings.openaiEnabled
        if (altEnabled && altKey.isNotBlank()) return alt to altKey
        return null
    }

    private fun resolveEnterLabel(): String {
        return when (currentImeAction) {
            EditorInfo.IME_ACTION_SEARCH -> "Qidirish"
            EditorInfo.IME_ACTION_SEND -> "Yuborish"
            EditorInfo.IME_ACTION_NEXT -> "Keyingi"
            EditorInfo.IME_ACTION_DONE -> "Tayyor"
            EditorInfo.IME_ACTION_GO -> "O‘tish"
            else -> "Yangi qator"
        }
    }

    private fun resolveEnterIcon(): String {
        return when (currentImeAction) {
            EditorInfo.IME_ACTION_SEARCH -> "🔍"
            EditorInfo.IME_ACTION_SEND -> "➤"
            EditorInfo.IME_ACTION_NEXT -> "⇥"
            EditorInfo.IME_ACTION_DONE -> "✓"
            else -> "↵"
        }
    }

    private fun runAiOnCurrentText(
        settings: KeyboardSettings,
        action: suspend (AiProvider, String, String) -> Result<String>
    ) {
        if (isPasswordField || isNumericField) return
        if (!NetworkUtils.isOnline(this)) {
            announce("Internet mavjud emas. Internetni yoqib, qayta urinib ko‘ring.")
            return
        }
        val ai = resolveActiveAi(settings)
        if (ai == null) {
            announce("AI kaliti kiritilmagan (Sun'iy intellekt sozlamalari)")
            return
        }
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(1500, 0)?.toString() ?: ""
        val after = ic.getTextAfterCursor(500, 0)?.toString() ?: ""
        val full = before + after
        if (full.isBlank()) {
            announce("Avval matn kiriting")
            return
        }
        lastUndoSnapshot = full
        announce("AI ishlamoqda...")
        scope.launch {
            val res = action(ai.first, ai.second, full)
            res.onSuccess { updated ->
                replaceAllInputText(updated)
                soundEngine.vibrateVoiceResult()
                announce("Tayyor (Bekor qilish uchun ↺)")
            }.onFailure { err ->
                announce("Xato: ${err.localizedMessage ?: "ulanib bo'lmadi"}")
            }
        }
    }

    private fun replaceAllInputText(newText: String) {
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(2000, 0)?.length ?: 0
        val after = ic.getTextAfterCursor(2000, 0)?.length ?: 0
        ic.deleteSurroundingText(before, after)
        ic.commitText(newText, 1)
    }

    private fun handleVoiceToggle(settings: KeyboardSettings, withTranslate: Boolean) {
        if (!voiceManager.hasRecordPermission()) {
            announce("Mikrofon ruxsati so‘ralmoqda...")
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(MainActivity.EXTRA_REQUEST_MIC, true)
            }
            startActivity(intent)
            return
        }

        if (isRecordingVoice) {
            isRecordingVoice = false
            soundEngine.playVoiceStop()
            val ai = resolveActiveAi(settings)
            if (settings.voiceEngineMode != VoiceEngineMode.SYSTEM && ai != null) {
                val file = voiceManager.stopWavRecording()
                if (file == null) {
                    announce("Audio yozilmadi, qayta urinib ko‘ring")
                    return
                }
                announce(if (voiceTranslateMode) "Tarjima qilinmoqda..." else "Matnga aylantirilmoqda...")
                scope.launch {
                    val target = if (voiceTranslateMode) settings.targetTranslateLang else null
                    aiClient.transcribeAudio(ai.first, ai.second, file, target, settingsStore.getWorkingGeminiModel()) { m -> settingsStore.saveWorkingGeminiModel(m) }
                        .onSuccess { txt ->
                            currentInputConnection?.commitText("$txt ", 1)
                            soundEngine.vibrateVoiceResult()
                            announce("Yozildi")
                        }
                        .onFailure {
                            announce("AI ovoz xatosi: ${it.localizedMessage}")
                        }
                }
            } else {
                voiceManager.stopSystemSpeechRecognizer()
                announce("To‘xtatildi")
            }
            return
        }

        voiceTranslateMode = withTranslate
        val ai = resolveActiveAi(settings)
        if (settings.voiceEngineMode != VoiceEngineMode.SYSTEM && ai == null) {
            showMissingVoiceKeyActions = true
            announce("Sizda Gemini kaliti yo‘q — Gemini kalitini kiriting yoki oflayn yozish uchun dvigatelni yuklang.")
            return
        }

        showMissingVoiceKeyActions = false
        if (settings.voiceEngineMode != VoiceEngineMode.SYSTEM && ai != null) {
            if (!NetworkUtils.isOnline(this)) {
                announce("Internet mavjud emas. Internetni yoqib, qayta urinib ko‘ring.")
                return
            }
            voiceManager.startWavRecording()
                .onSuccess {
                    isRecordingVoice = true
                    soundEngine.playVoiceStart()
                    announce(if (withTranslate) "Eshitmoqdaman (Tarjima: ${settings.targetTranslateLang})..." else "Eshitmoqdaman, gapiring...")
                }
                .onFailure { announce(it.localizedMessage ?: "Mikrofon xatosi") }
        } else {
            isRecordingVoice = true
            soundEngine.playVoiceStart()
            announce("Eshitmoqdaman, gapiring...")
            voiceManager.startSystemSpeechRecognizer(
                onResult = { txt ->
                    isRecordingVoice = false
                    soundEngine.playVoiceStop()
                    currentInputConnection?.commitText("$txt ", 1)
                    soundEngine.vibrateVoiceResult()
                    announce("Yozildi")
                },
                onError = { err ->
                    isRecordingVoice = false
                    soundEngine.playVoiceStop()
                    announce(err)
                }
            )
        }
    }

    override fun onWindowShown() {
        super.onWindowShown()
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        capturePrimaryClipSync(cm)
    }

    override fun onWindowHidden() {
        super.onWindowHidden()
        keyboardSessionId++
    }

    override fun onDestroy() {
        super.onDestroy()
        soundEngine.release()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
    }
}
