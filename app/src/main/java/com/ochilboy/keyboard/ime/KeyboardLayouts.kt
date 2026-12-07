package com.ochilboy.keyboard.ime

import com.ochilboy.keyboard.model.ScriptMode

data class KeySpec(
    val label: String,
    val description: String = label
)

object KeyboardLayouts {

    val numberRow = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0").map { KeySpec(it) }

    fun getLetterRows(script: ScriptMode): List<List<KeySpec>> {
        return when (script) {
            ScriptMode.UZ_NEW -> listOf(
                listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "ö", "p").map { KeySpec(it) },
                listOf("a", "s", "ş", "d", "f", "g", "ğ", "h", "j", "k", "l").map { KeySpec(it) },
                listOf("z", "ç", "x", "c", "v", "b", "n", "m", "'").map {
                    if (it == "'") KeySpec("'", "Tutuq belgisi") else KeySpec(it)
                }
            )
            ScriptMode.UZ_OLD, ScriptMode.UZ_AUTO, ScriptMode.EN -> listOf(
                listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p").map { KeySpec(it) },
                listOf("a", "s", "d", "f", "g", "h", "j", "k", "l").map { KeySpec(it) },
                listOf("z", "x", "c", "v", "b", "n", "m", "'").map {
                    if (it == "'") KeySpec("'", "Tutuq belgisi") else KeySpec(it)
                }
            )
            ScriptMode.TR -> listOf(
                listOf("q", "w", "e", "r", "t", "y", "u", "ü", "i", "o", "ö", "p").map { KeySpec(it) },
                listOf("a", "s", "ş", "d", "f", "g", "ğ", "h", "j", "k", "l").map { KeySpec(it) },
                listOf("z", "ç", "x", "c", "v", "b", "n", "m").map { KeySpec(it) }
            )
            ScriptMode.UZ_CYR -> listOf(
                listOf("й", "ц", "у", "к", "е", "н", "г", "ш", "ў", "з", "х", "қ").map { KeySpec(it) },
                listOf("ф", "ы", "в", "а", "п", "р", "о", "л", "д", "ж", "э", "ғ").map { KeySpec(it) },
                listOf("я", "ч", "с", "м", "и", "т", "ь", "б", "ю", "ҳ").map { KeySpec(it) }
            )
            ScriptMode.RU -> listOf(
                listOf("й", "ц", "у", "к", "е", "н", "г", "ш", "щ", "з", "х").map { KeySpec(it) },
                listOf("ф", "ы", "в", "а", "п", "р", "о", "л", "д", "ж", "э").map { KeySpec(it) },
                listOf("я", "ч", "с", "м", "и", "т", "ь", "б", "ю").map { KeySpec(it) }
            )
        }
    }

    val symbolRows: List<List<KeySpec>> = listOf(
        listOf("@", "#", "$", "%", "&", "-", "+", "(", ")", "/").map { KeySpec(it) },
        listOf("*", "\"", "'", ":", ";", "!", "?", "_", "=").map { KeySpec(it) },
        listOf("~", "`", "|", "[", "]", "{", "}", "€", "₽").map { KeySpec(it) }
    )

    val emojis: List<String> = listOf(
        "😊", "😂", "❤️", "👍", "🙏", "🔥", "🎉", "✨",
        "🤝", "😎", "🤔", "👏", "💯", "📌", "💻", "📱"
    )
}
