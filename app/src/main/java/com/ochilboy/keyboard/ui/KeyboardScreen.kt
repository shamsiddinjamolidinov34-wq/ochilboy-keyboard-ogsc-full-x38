package com.ochilboy.keyboard.ui

import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

import android.content.res.Configuration
import android.view.MotionEvent
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ochilboy.keyboard.data.KeyboardSettings
import com.ochilboy.keyboard.ime.KeyboardLayouts
import com.ochilboy.keyboard.ime.OfflineDictionary
import com.ochilboy.keyboard.model.ClipboardItem
import com.ochilboy.keyboard.model.ScriptMode
import com.ochilboy.keyboard.model.ThemeMode

private enum class OverlayMode { NONE, CLIPBOARD, EMOJI }

@Composable
fun KeyboardScreen(
    sessionId: Int,
    settings: KeyboardSettings,
    isNumericField: Boolean,
    isPasswordField: Boolean,
    clipboardItems: List<ClipboardItem>,
    undoAvailable: Boolean,
    statusMessage: String?,
    isRecordingVoice: Boolean,
    enterActionLabel: String,
    enterActionIcon: String,
    showMissingVoiceKeyActions: Boolean,
    onKeyCommit: (String) -> Unit,
    onPasteClipboardText: (String) -> Unit,
    onPasteImage: (ClipboardItem) -> Unit,
    onBackspace: () -> Unit,
    onEnter: () -> Unit,
    onCycleScript: () -> Unit,
    onSelectScript: (ScriptMode) -> Unit,
    onCycleTone: () -> Unit,
    onAiTranslate: () -> Unit,
    onAiToneFix: () -> Unit,
    onUndoAi: () -> Unit,
    onToggleVoice: (Boolean) -> Unit,
    onOpenAiKeySettings: () -> Unit,
    onOpenOfflineVoiceSettings: () -> Unit,
    onSwitchToSystemVoice: () -> Unit,
    onTogglePinClipboard: (Long) -> Unit,
    onDeleteClipboard: (Long) -> Unit,
    onGetCurrentWordPrefix: () -> String,
    onReplaceCurrentWord: (String) -> Unit,
    onRefreshClipboard: () -> Unit,
    onHideKeyboard: () -> Unit,
    onOpenSettings: () -> Unit
) {
    var isUpperCase by remember { mutableStateOf(false) }
    var isSymbolsMode by remember { mutableStateOf(false) }
    var overlay by remember(sessionId) { mutableStateOf(OverlayMode.NONE) }
    var showScriptPicker by remember(sessionId) { mutableStateOf(false) }
    val hoverScope = rememberCoroutineScope()
    var pendingHoverJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }

    val config = LocalConfiguration.current
    val isLandscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE
    val isCompactWidth = config.screenWidthDp < 360

    val keyH = if (isLandscape) (settings.keyHeightDp * 0.72f).coerceAtLeast(32f).dp else settings.keyHeightDp.dp
    val fontSp = (if (isCompactWidth) settings.fontSizeSp * 0.9f else settings.fontSizeSp).sp
    val horizPad = if (isCompactWidth) 2.dp else 4.dp

    val bgColor = when (settings.themeMode) {
        ThemeMode.DARK -> Color(0xFF1C1C22)
        ThemeMode.LIGHT -> Color(0xFFE7E9EE)
        ThemeMode.HIGH_CONTRAST -> Color.Black
    }
    val keyBg = when (settings.themeMode) {
        ThemeMode.DARK -> Color(0xFF2E2E38)
        ThemeMode.LIGHT -> Color.White
        ThemeMode.HIGH_CONTRAST -> Color(0xFF1A1A1A)
    }
    val specialBg = when (settings.themeMode) {
        ThemeMode.DARK -> Color(0xFF3C3C48)
        ThemeMode.LIGHT -> Color(0xFFD0D4DC)
        ThemeMode.HIGH_CONTRAST -> Color(0xFF333333)
    }
    val keyFg = when (settings.themeMode) {
        ThemeMode.DARK -> Color.White
        ThemeMode.LIGHT -> Color(0xFF111111)
        ThemeMode.HIGH_CONTRAST -> Color(0xFFFFEB3B)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(bgColor)
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .padding(horizontal = horizPad, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(if (isLandscape) 3.dp else 5.dp)
        ) {
            statusMessage?.takeIf { it.isNotBlank() }?.let { msg ->
                Text(
                    text = msg,
                    color = Color(0xFF9EC5FF),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
            }
            if (showMissingVoiceKeyActions) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    QuickBarChip("🔑 Gemini kalitini kiritish", "Sun'iy intellekt sozlamalariga o'tish", Color(0xFF2D6CDF), Color.White, onOpenAiKeySettings)
                    QuickBarChip("📥 Oflayn dvigatel yuklash", "Oflayn ovoz sozlamalariga o'tish", specialBg, keyFg, onOpenOfflineVoiceSettings)
                    QuickBarChip("🎙 Tizim ovozini yoqish", "Kalitsiz tizim ovozli kiritishga o'tish", specialBg, keyFg, onSwitchToSystemVoice)
                }
            }

            // Dastlab kirganda klaviatura yuzida oxirgi bufer matni/skrinshoti darhol ko'rinadi
            if (settings.clipboardEnabled && overlay == OverlayMode.NONE && clipboardItems.isNotEmpty() && suggestions.isEmpty()) {
                val latest = clipboardItems.first()
                val preview = if (latest.imagePath != null) "🖼 Skrinshotni qo‘yish" else "📋 ${latest.text.replace("\n", " ").take(28)}"
                QuickBarChip(
                    label = preview,
                    description = "Buferdan oxirgi ma'lumotni qo'yish",
                    bg = Color(0xFF2D6CDF),
                    fg = Color.White
                ) {
                    if (latest.imagePath != null) onPasteImage(latest) else onPasteClipboardText(latest.text)
                }
            }

            // Yuqori panel: Tavsiyalar yoki Tezkor panel
            if (!isNumericField && suggestions.isNotEmpty() && overlay == OverlayMode.NONE) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    QuickBarChip("✕", "Tezkor panelga qaytish", specialBg, keyFg) {
                        suggestions = emptyList()
                    }
                    suggestions.forEach { word ->
                        QuickBarChip(word, word, keyBg, keyFg) {
                            onReplaceCurrentWord(word)
                            suggestions = emptyList()
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (!isNumericField && !isPasswordField) {
                        QuickBarChip("Tarjima", "Matnni tarjima qilish", specialBg, keyFg, onAiTranslate)
                        QuickBarChip(
                            if (isRecordingVoice) "■ Tugatish" else "🎙 Ovoz",
                            if (isRecordingVoice) "Ovozli kiritishni tugatish" else "Ovozli kiritishni boshlash",
                            if (isRecordingVoice) Color(0xFFC62828) else specialBg,
                            Color.White
                        ) { onToggleVoice(false) }
                        QuickBarChip("🎙→🌐", "Tarjimali ovozli kiritish", specialBg, keyFg) {
                            onToggleVoice(true)
                        }
                        QuickBarChip(
                            "📝 ${settings.currentScript.shortLabel}",
                            "Yozuv turini tanlash: ${settings.currentScript.fullName}",
                            if (showScriptPicker) Color(0xFF2D6CDF) else specialBg,
                            Color.White
                        ) { showScriptPicker = !showScriptPicker }
                        if (undoAvailable) {
                            QuickBarChip("↺ Bekor", "Oldingi matnga qaytarish", Color(0xFF2D6CDF), Color.White, onUndoAi)
                        }
                    }
                    if (settings.clipboardEnabled) {
                        QuickBarChip(
                            "📋 Bufer",
                            "Clipboard tarixi",
                            if (overlay == OverlayMode.CLIPBOARD) Color(0xFF2D6CDF) else specialBg,
                            Color.White
                        ) {
                            overlay = if (overlay == OverlayMode.CLIPBOARD) OverlayMode.NONE else OverlayMode.CLIPBOARD
                        }
                    }
                    if (!isNumericField) {
                        QuickBarChip("😊", "Emoji", specialBg, keyFg) {
                            overlay = if (overlay == OverlayMode.EMOJI) OverlayMode.NONE else OverlayMode.EMOJI
                        }
                    }
                    QuickBarChip("⚙", "Sozlamalar", specialBg, keyFg, onOpenSettings)
                    QuickBarChip("⬇", "Klaviaturani yopish", specialBg, keyFg, onHideKeyboard)
                }
            }

            if (showScriptPicker && overlay == OverlayMode.NONE && !isNumericField) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ScriptMode.entries.filter { it.id in settings.enabledScripts }.forEach { mode ->
                        val active = mode == settings.currentScript
                        QuickBarChip(
                            label = mode.fullName,
                            description = "Yozuv turini tanlash: ${mode.fullName}",
                            bg = if (active) Color(0xFF2D6CDF) else keyBg,
                            fg = if (active) Color.White else keyFg
                        ) {
                            onSelectScript(mode)
                            showScriptPicker = false
                        }
                    }
                }
            }

            when (overlay) {
                OverlayMode.CLIPBOARD -> {
                    ClipboardOverlay(
                        items = clipboardItems,
                        cardBg = keyBg,
                        fg = keyFg,
                        onPasteText = { txt ->
                            onPasteClipboardText(txt)
                            overlay = OverlayMode.NONE
                        },
                        onPasteImage = { item ->
                            onPasteImage(item)
                            overlay = OverlayMode.NONE
                        },
                        onPin = onTogglePinClipboard,
                        onDelete = onDeleteClipboard,
                        onClose = { overlay = OverlayMode.NONE }
                    )
                }
                OverlayMode.EMOJI -> {
                    EmojiOverlay(
                        cardBg = keyBg,
                        onSelect = { em -> onKeyCommit(em) }
                    )
                }
                OverlayMode.NONE -> {
                    if (isNumericField) {
                        val numGrid = listOf(
                            listOf("1", "2", "3"),
                            listOf("4", "5", "6"),
                            listOf("7", "8", "9"),
                            listOf(".", "0", "⌫")
                        )
                        numGrid.forEach { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                row.forEach { item ->
                                    KeyButton(
                                        label = item,
                                        description = if (item == "⌫") "O'chirish" else item,
                                        modifier = Modifier.weight(1f),
                                        height = keyH + 4.dp,
                                        fontSize = fontSp,
                                        containerColor = if (item == "⌫") specialBg else keyBg,
                                        textColor = keyFg
                                    ) {
                                        if (item == "⌫") onBackspace() else onKeyCommit(item)
                                    }
                                }
                                if (row.first() == "7") {
                                    KeyButton(
                                        label = "+",
                                        description = "Plyus",
                                        modifier = Modifier.weight(0.7f),
                                        height = keyH + 4.dp,
                                        fontSize = fontSp,
                                        containerColor = specialBg,
                                        textColor = keyFg
                                    ) { onKeyCommit("+") }
                                } else if (row.first() == ".") {
                                    KeyButton(
                                        label = enterActionIcon,
                                        description = enterActionLabel,
                                        modifier = Modifier.weight(0.7f),
                                        height = keyH + 4.dp,
                                        fontSize = fontSp,
                                        containerColor = Color(0xFF2D6CDF),
                                        textColor = Color.White
                                    ) { onEnter() }
                                }
                            }
                        }
                    } else {
                        if (settings.showNumberRow && !isSymbolsMode) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                KeyboardLayouts.numberRow.forEach { num ->
                                    KeyButton(
                                        label = num.label,
                                        description = num.description,
                                        modifier = Modifier.weight(1f),
                                        height = (keyH - 6.dp).coerceAtLeast(28.dp),
                                        fontSize = fontSp,
                                        containerColor = keyBg,
                                        textColor = keyFg
                                    ) { onKeyCommit(num.label) }
                                }
                            }
                        }

                        val rows = if (isSymbolsMode) KeyboardLayouts.symbolRows else KeyboardLayouts.getLetterRows(settings.currentScript)
                        rows.forEachIndexed { rowIdx, row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                if (rowIdx == rows.lastIndex) {
                                    KeyButton(
                                        label = if (isSymbolsMode) "ABC" else if (isUpperCase) "⬆" else "⇧",
                                        description = "Katta harf",
                                        modifier = Modifier.weight(1.35f),
                                        height = keyH,
                                        fontSize = fontSp,
                                        containerColor = specialBg,
                                        textColor = keyFg
                                    ) {
                                        if (isSymbolsMode) isSymbolsMode = false else isUpperCase = !isUpperCase
                                    }
                                }

                                row.forEach { key ->
                                    val out = if (!isSymbolsMode && isUpperCase) key.label.uppercase() else key.label
                                    KeyButton(
                                        label = out,
                                        description = if (key.description == key.label) out else key.description,
                                        modifier = Modifier.weight(1f),
                                        height = keyH,
                                        fontSize = fontSp,
                                        containerColor = keyBg,
                                        textColor = keyFg
                                    ) {
                                        onKeyCommit(out)
                                        val prefix = onGetCurrentWordPrefix()
                                        suggestions = OfflineDictionary.suggest(prefix)
                                    }
                                }

                                if (rowIdx == rows.lastIndex) {
                                    KeyButton(
                                        label = "⌫",
                                        description = "O'chirish",
                                        modifier = Modifier.weight(1.35f),
                                        height = keyH,
                                        fontSize = fontSp,
                                        containerColor = specialBg,
                                        textColor = keyFg
                                    ) {
                                        onBackspace()
                                        suggestions = OfflineDictionary.suggest(onGetCurrentWordPrefix())
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            KeyButton(
                                label = if (isSymbolsMode) "ABC" else "?123",
                                description = "Belgilar",
                                modifier = Modifier.weight(1.3f),
                                height = keyH,
                                fontSize = fontSp,
                                containerColor = specialBg,
                                textColor = keyFg
                            ) { isSymbolsMode = !isSymbolsMode }

                            KeyButton(
                                label = ",",
                                description = "Vergul",
                                modifier = Modifier.weight(0.9f),
                                height = keyH,
                                fontSize = fontSp,
                                containerColor = specialBg,
                                textColor = keyFg
                            ) { onKeyCommit(",") }

                            KeyButton(
                                label = settings.currentScript.fullName,
                                description = "Bo'sh joy (${settings.currentScript.fullName})",
                                modifier = Modifier.weight(3.8f),
                                height = keyH,
                                fontSize = 14.sp,
                                containerColor = keyBg,
                                textColor = keyFg
                            ) {
                                onKeyCommit(" ")
                                suggestions = emptyList()
                            }

                            KeyButton(
                                label = ".",
                                description = "Nuqta",
                                modifier = Modifier.weight(0.9f),
                                height = keyH,
                                fontSize = fontSp,
                                containerColor = specialBg,
                                textColor = keyFg
                            ) { onKeyCommit(".") }

                            KeyButton(
                                label = enterActionIcon,
                                description = enterActionLabel,
                                modifier = Modifier.weight(1.4f),
                                height = keyH,
                                fontSize = fontSp,
                                containerColor = Color(0xFF2D6CDF),
                                textColor = Color.White
                            ) { onEnter() }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ClipboardOverlay(
    items: List<ClipboardItem>,
    cardBg: Color,
    fg: Color,
    onPasteText: (String) -> Unit,
    onPasteImage: (ClipboardItem) -> Unit,
    onPin: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onClose: () -> Unit
) {
    val sorted = items.sortedByDescending { it.pinned }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Bufer tarixi", color = fg, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            QuickBarChip("✕ Yopish", "Buferni yopish", cardBg, fg, onClose)
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .height(200.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (sorted.isEmpty()) {
                item {
                    Text("Bufer hozircha bo‘sh", color = fg, modifier = Modifier.padding(12.dp))
                }
            }
            items(sorted, key = { it.id }) { item ->
                Surface(
                    color = cardBg,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .clickable {
                                if (item.imagePath != null) onPasteImage(item) else onPasteText(item.text)
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (item.imagePath != null) {
                            val bmp = remember(item.imagePath) {
                                BitmapFactory.decodeFile(item.imagePath)?.asImageBitmap()
                            }
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp,
                                    contentDescription = "Saqlangan skrinshot",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(56.dp)
                                        .padding(end = 10.dp)
                                )
                            }
                            Text(
                                text = "🖼 ${item.text}",
                                color = fg,
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            Text(
                                text = item.text,
                                color = fg,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Text(
                            text = if (item.pinned) "📌" else "📍",
                            modifier = Modifier
                                .semantics { contentDescription = "Qadash" }
                                .clickable { onPin(item.id) }
                                .padding(horizontal = 8.dp)
                        )
                        Text(
                            text = "🗑",
                            modifier = Modifier
                                .semantics { contentDescription = "O'chirish" }
                                .clickable { onDelete(item.id) }
                                .padding(horizontal = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmojiOverlay(cardBg: Color, onSelect: (String) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(200.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        KeyboardLayouts.emojis.chunked(8).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                row.forEach { em ->
                    Surface(
                        color = cardBg,
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .semantics { contentDescription = em }
                            .clickable { onSelect(em) }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(em, fontSize = 22.sp)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun KeyButton(
    label: String,
    description: String,
    modifier: Modifier,
    height: Dp,
    fontSize: TextUnit,
    containerColor: Color,
    textColor: Color,
    liftToType: Boolean = false,
    onHoverEnter: () -> Unit = {},
    onHoverExitCommit: () -> Unit = {},
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .height(height)
            .semantics { contentDescription = description }
            .then(
                if (liftToType) {
                    Modifier.pointerInteropFilter { event ->
                        when (event.actionMasked) {
                            MotionEvent.ACTION_HOVER_ENTER -> {
                                onHoverEnter()
                                false
                            }
                            MotionEvent.ACTION_HOVER_EXIT -> {
                                onHoverExitCommit()
                                false
                            }
                            else -> false
                        }
                    }
                } else Modifier
            )
            .clickable(role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(6.dp),
        color = containerColor
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                color = textColor,
                fontSize = fontSize,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun QuickBarChip(
    label: String,
    description: String,
    bg: Color,
    fg: Color,
    onClick: () -> Unit
) {
    Surface(
        color = bg,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .semantics { contentDescription = description }
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}
