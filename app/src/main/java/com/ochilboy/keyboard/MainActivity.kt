package com.ochilboy.keyboard

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ochilboy.keyboard.ai.AiClient
import com.ochilboy.keyboard.data.KeyboardSettings
import com.ochilboy.keyboard.data.LanguagePackManager
import com.ochilboy.keyboard.data.NetworkUtils
import com.ochilboy.keyboard.data.SettingsStore
import com.ochilboy.keyboard.model.*
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_REQUEST_MIC = "extra_request_mic"
        const val EXTRA_OPEN_TAB = "extra_open_tab"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = SettingsStore(this)
        val packManager = LanguagePackManager(this)
        val requestMicOnLaunch = intent?.getBooleanExtra(EXTRA_REQUEST_MIC, false) == true
        val initialTab = intent?.getIntExtra(EXTRA_OPEN_TAB, 0) ?: 0

        setContent {
            MaterialTheme {
                SettingsApp(
                    store = store,
                    packManager = packManager,
                    initialTab = initialTab,
                    requestMicOnLaunch = requestMicOnLaunch,
                    onMicPromptHandled = {
                        if (requestMicOnLaunch) finish()
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsApp(
    store: SettingsStore,
    packManager: LanguagePackManager,
    initialTab: Int = 0,
    requestMicOnLaunch: Boolean,
    onMicPromptHandled: () -> Unit
) {
    val context = LocalContext.current
    val settings by store.settingsFlow.collectAsState(initial = KeyboardSettings())
    var selectedTab by remember { mutableIntStateOf(initialTab.coerceIn(0, 2)) }

    val tabs = listOf(
        "Asosiy sozlamalar ⚙️",
        "Qo‘shimcha sozlamalar 🛠️",
        "Sun'iy intellekt sozlamalari 🤖"
    )

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        onMicPromptHandled()
    }

    LaunchedEffect(requestMicOnLaunch) {
        if (requestMicOnLaunch) {
            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val imm = remember { context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Oçilboy Keyboard") })
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    modifier = Modifier
                        .weight(1f)
                        .semantics { contentDescription = "Klaviaturani yoqish" },
                    onClick = { context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
                ) {
                    Text("Klaviaturani yoqish ⚙️", textAlign = TextAlign.Center, fontSize = 13.sp)
                }

                OutlinedButton(
                    modifier = Modifier
                        .weight(1f)
                        .semantics { contentDescription = "Klaviaturani tanlash yoki almashtirish" },
                    onClick = { imm.showInputMethodPicker() }
                ) {
                    Text("Klaviaturani tanlash / almashtirish 🔄", textAlign = TextAlign.Center, fontSize = 12.sp)
                }
            }

            ScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 8.dp) {
                tabs.forEachIndexed { i, title ->
                    Tab(
                        selected = selectedTab == i,
                        onClick = { selectedTab = i },
                        text = { Text(title, fontSize = 13.sp) }
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                when (selectedTab) {
                    0 -> MainSettingsTab(settings, store, packManager)
                    1 -> ExtraSettingsTab(settings, store)
                    2 -> AiSettingsTab(settings, store)
                }
            }
        }
    }
}

@Composable
private fun MainSettingsTab(
    settings: KeyboardSettings,
    store: SettingsStore,
    packManager: LanguagePackManager
) {
    val scope = rememberCoroutineScope()
    var downloadable by remember { mutableStateOf(packManager.builtInCatalog) }
    var downloadStatus by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        downloadable = packManager.fetchCatalog()
    }

    Text("Foydalanish tili (Ilova interfeysi)", style = MaterialTheme.typography.titleMedium)
    UiLanguage.entries.forEach { lang ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            RadioButton(
                selected = settings.uiLanguage == lang,
                onClick = { scope.launch { store.setUiLanguage(lang) } }
            )
            Text(lang.displayName)
        }
    }

    HorizontalDivider()
    Text("O‘zbek yozuv turlari (Standart)", style = MaterialTheme.typography.titleMedium)
    listOf(ScriptMode.UZ_NEW, ScriptMode.UZ_OLD, ScriptMode.UZ_CYR, ScriptMode.UZ_AUTO).forEach { mode ->
        val checked = mode.id in settings.enabledScripts
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(mode.fullName)
            Switch(
                checked = checked,
                onCheckedChange = { isOn ->
                    val next = settings.enabledScripts.toMutableSet()
                    if (isOn) next.add(mode.id) else if (next.size > 1) next.remove(mode.id)
                    scope.launch { store.setEnabledScripts(next) }
                }
            )
        }
    }

    HorizontalDivider()
    Text("Boshqa tillar (Internetdan yuklash)", style = MaterialTheme.typography.titleMedium)
    downloadStatus?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
    downloadable.forEach { pack ->
        val isDownloaded = remember(downloadStatus) { packManager.isPackDownloaded(pack.code) }
        val isEnabled = pack.code in settings.enabledScripts
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(pack.name)
                Text("${pack.sizeKb} KB", style = MaterialTheme.typography.bodySmall)
            }
            if (isDownloaded) {
                Switch(
                    checked = isEnabled,
                    onCheckedChange = { isOn ->
                        val next = settings.enabledScripts.toMutableSet()
                        if (isOn) next.add(pack.code) else next.remove(pack.code)
                        scope.launch { store.setEnabledScripts(next) }
                    }
                )
            } else {
                Button(onClick = {
                    downloadStatus = "${pack.name} yuklanmoqda..."
                    scope.launch {
                        packManager.downloadPack(pack)
                            .onSuccess {
                                val next = settings.enabledScripts + pack.code
                                store.setEnabledScripts(next)
                                downloadStatus = "${pack.name} yuklandi va yoqildi!"
                            }
                            .onFailure {
                                downloadStatus = "Yuklash xatosi: ${it.localizedMessage}"
                            }
                    }
                }) { Text("Yuklash") }
            }
        }
    }

    HorizontalDivider()
    Text("Standart tarjima tili: ${settings.targetTranslateLang}", style = MaterialTheme.typography.titleMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("English", "Русский", "Türkçe", "O‘zbek").forEach { lang ->
            FilterChip(
                selected = settings.targetTranslateLang == lang,
                onClick = { scope.launch { store.setTranslateLang(lang) } },
                label = { Text(lang) }
            )
        }
    }
}

@Composable
private fun ExtraSettingsTab(settings: KeyboardSettings, store: SettingsStore) {
    val scope = rememberCoroutineScope()

    Text("Klaviatura ovozlari 🔊", style = MaterialTheme.typography.titleMedium)
    SoundPreset.entries.forEach { preset ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            RadioButton(
                selected = settings.soundPreset == preset,
                onClick = { scope.launch { store.setSoundPreset(preset) } }
            )
            Text(preset.label)
        }
    }

    Text("Ovoz balandligi: ${(settings.soundVolume * 100).toInt()}%")
    Slider(
        value = settings.soundVolume,
        onValueChange = { v -> scope.launch { store.setSoundVolume(v) } }
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Tebranish (Haptic)")
        Switch(checked = settings.hapticEnabled, onCheckedChange = { scope.launch { store.setHaptic(it) } })
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("TalkBack: Barmoqni ko‘targanda yozish 👆", modifier = Modifier.weight(1f))
        Switch(checked = settings.liftToTypeEnabled, onCheckedChange = { scope.launch { store.setLiftToType(it) } })
    }

    HorizontalDivider()
    Text("Bufer (Clipboard) sozlamalari 📋", style = MaterialTheme.typography.titleMedium)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Bufer tarixini yoqish")
        Switch(checked = settings.clipboardEnabled, onCheckedChange = { scope.launch { store.setClipboardEnabled(it) } })
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Skrinshotlarni buferda saqlash")
        Switch(checked = settings.clipboardSaveScreenshots, onCheckedChange = { scope.launch { store.setClipboardScreenshots(it) } })
    }
    Text("Saqlanadigan elementlar soni: ${settings.clipboardMaxItems}")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(10, 25, 50).forEach { count ->
            FilterChip(
                selected = settings.clipboardMaxItems == count,
                onClick = { scope.launch { store.setClipboardMaxItems(count) } },
                label = { Text("$count ta") }
            )
        }
    }

    HorizontalDivider()
    Text("Shrift o‘lchami: ${settings.fontSizeSp.toInt()} sp (O‘rta: 17)", style = MaterialTheme.typography.titleMedium)
    Slider(
        value = settings.fontSizeSp,
        valueRange = 13f..26f,
        onValueChange = { v -> scope.launch { store.setFontSize(v) } }
    )

    Text("Tugma balandligi: ${settings.keyHeightDp.toInt()} dp")
    Slider(
        value = settings.keyHeightDp,
        valueRange = 36f..60f,
        onValueChange = { v -> scope.launch { store.setKeyHeight(v) } }
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Raqamlar qatorini (1–0) ko‘rsatish")
        Switch(checked = settings.showNumberRow, onCheckedChange = { scope.launch { store.setShowNumbers(it) } })
    }

    HorizontalDivider()
    Text("Mavzu va kontrast", style = MaterialTheme.typography.titleMedium)
    ThemeMode.entries.forEach { mode ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            RadioButton(
                selected = settings.themeMode == mode,
                onClick = { scope.launch { store.setThemeMode(mode) } }
            )
            Text(mode.label)
        }
    }

    HorizontalDivider()
    Text("Ovozli kiritish dvigateli 🎙", style = MaterialTheme.typography.titleMedium)
    VoiceEngineMode.entries.forEach { mode ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            RadioButton(
                selected = settings.voiceEngineMode == mode,
                onClick = { scope.launch { store.setVoiceEngine(mode) } }
            )
            Text(mode.label)
        }
    }
}

@Composable
private fun AiSettingsTab(settings: KeyboardSettings, store: SettingsStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val aiClient = remember { AiClient() }

    var geminiKey by remember { mutableStateOf(store.getApiKey(AiProvider.GEMINI)) }
    var openaiKey by remember { mutableStateOf(store.getApiKey(AiProvider.OPENAI)) }
    var testResult by remember { mutableStateOf<String?>(null) }

    fun announceStatus(msg: String) {
        testResult = msg
        view.announceForAccessibility(msg)
    }

    testResult?.let { statusMsg ->
        Surface(
            color = MaterialTheme.colorScheme.secondaryContainer,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    liveRegion = LiveRegionMode.Assertive
                    contentDescription = "Holat: $statusMsg"
                }
        ) {
            Text(
                text = statusMsg,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(12.dp)
            )
        }
    }

    Text("Ustuvor AI provayder", style = MaterialTheme.typography.titleMedium)
    AiProvider.entries.forEach { provider ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            RadioButton(
                selected = settings.preferredAi == provider,
                onClick = { scope.launch { store.setPreferredAi(provider) } }
            )
            Text(provider.label)
        }
    }

    HorizontalDivider()
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Gemini faol", style = MaterialTheme.typography.titleSmall)
        Switch(checked = settings.geminiEnabled, onCheckedChange = { scope.launch { store.setGeminiEnabled(it) } })
    }
    OutlinedTextField(
        value = geminiKey,
        onValueChange = { geminiKey = it },
        label = { Text("Gemini API kaliti") },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {
            store.saveApiKey(AiProvider.GEMINI, geminiKey)
            announceStatus("Gemini kaliti muvaffaqiyatli saqlandi")
        }) { Text("Saqlash") }
        OutlinedButton(onClick = {
            store.saveApiKey(AiProvider.GEMINI, geminiKey)
            if (!NetworkUtils.isOnline(context)) {
                announceStatus("Internet mavjud emas. Internetni yoqib, qayta urinib ko‘ring.")
                return@OutlinedButton
            }
            announceStatus("Kalit tekshirilmoqda...")
            scope.launch {
                aiClient.testApiKey(AiProvider.GEMINI, geminiKey) { m -> store.saveWorkingGeminiModel(m) }
                    .onSuccess { announceStatus("Muvaffaqiyatli: Gemini kaliti ishlayapti") }
                    .onFailure { announceStatus("Muvaffaqiyatsiz: Gemini kaliti ishlamadi (${it.localizedMessage})") }
            }
        }) { Text("Kalitni tekshirish") }
    }

    HorizontalDivider()
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("OpenAI faol", style = MaterialTheme.typography.titleSmall)
        Switch(checked = settings.openaiEnabled, onCheckedChange = { scope.launch { store.setOpenAiEnabled(it) } })
    }
    OutlinedTextField(
        value = openaiKey,
        onValueChange = { openaiKey = it },
        label = { Text("OpenAI API kaliti") },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {
            store.saveApiKey(AiProvider.OPENAI, openaiKey)
            announceStatus("OpenAI kaliti muvaffaqiyatli saqlandi")
        }) { Text("Saqlash") }
        OutlinedButton(onClick = {
            store.saveApiKey(AiProvider.OPENAI, openaiKey)
            if (!NetworkUtils.isOnline(context)) {
                announceStatus("Internet mavjud emas. Internetni yoqib, qayta urinib ko‘ring.")
                return@OutlinedButton
            }
            announceStatus("Kalit tekshirilmoqda...")
            scope.launch {
                aiClient.testApiKey(AiProvider.OPENAI, openaiKey)
                    .onSuccess { announceStatus("Muvaffaqiyatli: OpenAI kaliti ishlayapti") }
                    .onFailure { announceStatus("Muvaffaqiyatsiz: OpenAI kaliti ishlamadi (${it.localizedMessage})") }
            }
        }) { Text("Kalitni tekshirish") }
    }


}
