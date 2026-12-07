package com.ochilboy.keyboard.model

enum class UiLanguage(val code: String, val displayName: String) {
    SYSTEM("sys", "Tizim tili (Avtomatik)"),
    UZ_NEW("uz_new", "O‘zbek (Yangi: ÖĞŞÇ)"),
    UZ_OLD("uz_old", "O‘zbek (Eski lotin)"),
    UZ_CYR("uz_cyr", "Ўзбек (Кирилл)"),
    EN("en", "English"),
    RU("ru", "Русский"),
    TR("tr", "Türkçe")
}

enum class ScriptMode(val id: String, val shortLabel: String, val fullName: String) {
    UZ_NEW("uz_new", "ÖĞŞÇ", "Yangi o‘zbek lotini"),
    UZ_OLD("uz_old", "O‘G‘", "Eski o‘zbek lotini"),
    UZ_CYR("uz_cyr", "ЎҚҒҲ", "Kirill o‘zbek"),
    UZ_AUTO("uz_auto", "O‘→Ö", "Eski → Yangi (Avto-o‘girish)"),
    EN("en", "EN", "English"),
    RU("ru", "RU", "Русский"),
    TR("tr", "TR", "Türkçe")
}

enum class SoundPreset(val id: String, val label: String) {
    NONE("none", "O‘chirilgan 🔇"),
    COMPUTER("computer", "Kompyuter klaviaturasi 💻"),
    PEN_PAPER("pen", "Qalam va varaq effekti ✍️")
}

enum class ThemeMode(val id: String, val label: String) {
    DARK("dark", "Tungi 🌙"),
    LIGHT("light", "Yorug‘ ☀️"),
    HIGH_CONTRAST("contrast", "Yuqori kontrastli 👁️")
}

enum class VoiceEngineMode(val id: String, val label: String) {
    AUTO("auto", "Avtomatik (AI → Tizim)"),
    SYSTEM("system", "Faqat Android tizim ovozi"),
    OFFLINE("offline", "Offline dvigatel")
}

enum class AiProvider(val id: String, val label: String) {
    GEMINI("gemini", "Google Gemini"),
    OPENAI("openai", "OpenAI (ChatGPT / Whisper)")
}

enum class TextTone(val id: String, val label: String) {
    NORMAL("normal", "Oddiy"),
    FORMAL("formal", "Rasmiy"),
    FRIENDLY("friendly", "Do‘stona"),
    EMOTIONAL("emotional", "Emotsiyali (Emoji)")
}

data class ClipboardItem(
    val id: Long,
    val text: String = "",
    val imagePath: String? = null,
    val mimeType: String = "text/plain",
    val pinned: Boolean = false
)

data class DownloadableLanguage(
    val code: String,
    val name: String,
    val sizeKb: Int,
    val url: String,
    val sha256: String
)
