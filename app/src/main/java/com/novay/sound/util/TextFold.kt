package com.novay.sound.util

import java.text.Normalizer
import java.util.Locale

/** Karşılaştırma için sadeleştirir: "Şımarık" -> "simarik". Büyük/küçük harf ve aksan farkı kalkar. */
object TextFold {
    private val marks = Regex("\\p{Mn}+")
    fun fold(s: String): String =
        Normalizer.normalize(s.replace('İ', 'i').replace('I', 'i').lowercase(Locale.ROOT).replace('ı', 'i'), Normalizer.Form.NFD)
            .replace(marks, "")
}
