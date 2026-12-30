package com.novay.sound.voice

/** Telefondaki bir konuşma sesi. [quality]: Android'in puanı (yüksek = doğal), [online]: internetten üretilir. */
data class SpeechVoice(val name: String, val quality: Int, val online: Boolean) {
    /** Google aynı konuşmacıyı iki kez verir: "tr-tr-x-ama-local" ve "tr-tr-x-ama-network". */
    val speaker get() = name.removeSuffix("-local").removeSuffix("-network")
}

/** Konuşma seslerini konuşmacılara ayırır ve en doğalını seçer. Saf mantık: test edilebilir. */
object WakeSpeakers {
    /** En doğal konuşmacı başta. */
    fun list(voices: List<SpeechVoice>): List<String> {
        val all = voices.groupBy { it.speaker }
        // "tr-TR-language" ayrı biri değil, varsayılanın kendisi
        val real = all.filterKeys { !it.endsWith("-language") }.ifEmpty { all }
        return real.entries.sortedWith(compareByDescending<Map.Entry<String, List<SpeechVoice>>> { e -> e.value.maxOf { it.quality } }
            .thenByDescending { e -> e.value.any { it.online } }.thenBy { it.key }).map { it.key }
    }

    /** [speaker] boşsa ya da artık yoksa en doğalı. İnternet yoksa yalnız telefondaki sesler. */
    fun pick(voices: List<SpeechVoice>, speaker: String, internet: Boolean): SpeechVoice? {
        val usable = voices.filter { internet || !it.online }
        val order = list(usable)
        val who = speaker.takeIf { it in order } ?: order.firstOrNull() ?: return null
        return usable.filter { it.speaker == who }.maxWithOrNull(compareBy<SpeechVoice> { it.quality }.thenBy { it.online })
    }
}
