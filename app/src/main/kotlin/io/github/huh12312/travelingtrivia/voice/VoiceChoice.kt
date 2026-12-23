package io.github.huh12312.travelingtrivia.voice

import java.util.Locale

/** Choosing among an engine's voices, and what to call them. */
object VoiceChoice {
    /** The best English voice for someone from [home]: their own English if there is one, then American, then any. */
    fun best(voices: List<VoiceInfo>, home: Locale): VoiceInfo? = voices.minWithOrNull(
        compareBy<VoiceInfo> { voice ->
            when (Locale.forLanguageTag(voice.language).country) {
                home.country -> 0
                "US" -> 1
                "GB" -> 2
                else -> 3
            }
        }.thenByDescending { it.quality }.thenBy { it.id },
    )

    /**
     * A name for each voice, by id: the engine's own, or the country and a number if there are several ("United States 2").
     * In the order to list them.
     */
    fun names(voices: List<VoiceInfo>, home: Locale, display: Locale = home): List<Pair<VoiceInfo, String>> {
        fun place(voice: VoiceInfo) = Locale.forLanguageTag(voice.language).let { l ->
            l.getDisplayCountry(display).ifEmpty { l.getDisplayLanguage(display) }
        }
        val first = best(voices, home)?.let(::place)
        return voices.groupBy(::place).entries.sortedWith(compareBy({ it.key != first }, { it.key })).flatMap { (place, same) ->
            same.sortedWith(compareByDescending<VoiceInfo> { it.quality }.thenBy { it.id })
                .mapIndexed { i, voice -> voice to (voice.name ?: if (same.size > 1) "$place ${i + 1}" else place) }
        }
    }
}
