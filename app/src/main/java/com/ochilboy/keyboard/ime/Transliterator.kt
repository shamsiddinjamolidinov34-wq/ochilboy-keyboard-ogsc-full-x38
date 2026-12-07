package com.ochilboy.keyboard.ime

import android.view.inputmethod.InputConnection

object Transliterator {
    fun commitWithAutoConvert(ic: InputConnection, input: String) {
        val before = ic.getTextBeforeCursor(1, 0)?.toString() ?: ""

        if (input == "'" || input == "ʻ" || input == "’") {
            when (before) {
                "o" -> { ic.deleteSurroundingText(1, 0); ic.commitText("ö", 1); return }
                "O" -> { ic.deleteSurroundingText(1, 0); ic.commitText("Ö", 1); return }
                "g" -> { ic.deleteSurroundingText(1, 0); ic.commitText("ğ", 1); return }
                "G" -> { ic.deleteSurroundingText(1, 0); ic.commitText("Ğ", 1); return }
            }
        }

        if (input == "h" || input == "H") {
            when (before) {
                "s" -> { ic.deleteSurroundingText(1, 0); ic.commitText("ş", 1); return }
                "S" -> { ic.deleteSurroundingText(1, 0); ic.commitText("Ş", 1); return }
                "c" -> { ic.deleteSurroundingText(1, 0); ic.commitText("ç", 1); return }
                "C" -> { ic.deleteSurroundingText(1, 0); ic.commitText("Ç", 1); return }
            }
        }

        ic.commitText(input, 1)
    }
}
