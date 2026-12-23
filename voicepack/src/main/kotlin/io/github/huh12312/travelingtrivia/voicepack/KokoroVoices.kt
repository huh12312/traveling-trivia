package io.github.huh12312.travelingtrivia.voicepack

import java.util.Locale

/**
 * One of Kokoro's voices.
 *
 * @param id Kokoro's own name for it, which is also its name as an Android voice. Apps remember it, so it must not change.
 * @param speaker its number in the model
 * @param quality as in `android.speech.tts.Voice`; decides which one a language gets by default
 * @param gain Kokoro's voices are quiet, and not equally so. This brings them all to about the same loudness.
 */
data class KokoroVoice(val id: String, val speaker: Int, val name: String, val locale: Locale, val quality: Int, val gain: Float)

/** The voices in this pack: the best graded English ones in Kokoro's VOICES.md, two of each kind. The build ships only these. */
object KokoroVoices {
    val all = listOf(
        KokoroVoice("af_heart", 3, "Heart", Locale.US, 500, 1.9f),
        KokoroVoice("af_bella", 2, "Bella", Locale.US, 490, 1.8f),
        KokoroVoice("am_michael", 16, "Michael", Locale.US, 480, 2.0f),
        KokoroVoice("am_fenrir", 14, "Fenrir", Locale.US, 470, 1.3f),
        KokoroVoice("bf_emma", 21, "Emma", Locale.UK, 500, 1.5f),
        KokoroVoice("bf_isabella", 22, "Isabella", Locale.UK, 490, 1.1f),
        KokoroVoice("bm_george", 26, "George", Locale.UK, 480, 1.5f),
        KokoroVoice("bm_fable", 25, "Fable", Locale.UK, 470, 1.8f),
    )

    fun byId(id: String?): KokoroVoice? = all.firstOrNull { it.id == id }

    /** The voice for a language and country, as two- or three-letter codes; null if it is not English. */
    fun forLanguage(language: String?, country: String?): KokoroVoice? = when {
        !isEnglish(language) -> null
        isBritish(country) -> all.first { it.locale == Locale.UK }
        else -> all.first()
    }

    fun isEnglish(language: String?) = language.equals("eng", ignoreCase = true) || language.equals("en", ignoreCase = true)
    fun isBritish(country: String?) = country.equals("GBR", ignoreCase = true) || country.equals("GB", ignoreCase = true)
    fun isAmerican(country: String?) = country.equals("USA", ignoreCase = true) || country.equals("US", ignoreCase = true)
}
