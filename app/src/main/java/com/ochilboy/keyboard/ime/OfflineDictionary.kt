package com.ochilboy.keyboard.ime

object OfflineDictionary {
    private val uzbekWords = listOf(
        "salom", "rahmat", "yaxşi", "yaxshi", "özbekiston", "o‘zbekiston",
        "kitob", "maktab", "öqituvçi", "o‘qituvchi", "şahar", "shahar",
        "çiroyli", "chiroyli", "boğ", "bog‘", "toğ", "tog‘", "vaqt", "iş",
        "xayr", "bugun", "ertaga", "keça", "kecha", "do‘st", "döst",
        "tölov", "karta", "raqam", "telefon", "ilova", "klaviatura",
        "салом", "раҳмат", "яхши", "ўзбекистон", "китоб", "мактаб", "шаҳар"
    )

    fun suggest(prefix: String, limit: Int = 4): List<String> {
        if (prefix.isBlank()) return emptyList()
        val low = prefix.lowercase()
        return uzbekWords
            .filter { it.startsWith(low) && it != low }
            .take(limit)
    }
}
