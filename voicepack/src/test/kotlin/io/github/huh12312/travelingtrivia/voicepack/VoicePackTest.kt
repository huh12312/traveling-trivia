package io.github.huh12312.travelingtrivia.voicepack

import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VoicePackTest {
    // ---- phonemes; the inputs are what espeak-ng 1.52 really says ----

    @Test
    fun `espeak's phonemes become Kokoro's`() {
        assertEquals("wˌɪʧ plˈænɪt ɪz nˈOn æz ðə ɹˈɛd plˈænɪt?", Phonemes.toKokoro("wˌɪtʃ plˈænɪt ɪz nˈoʊn æz ðə ɹˈɛd plˈænɪt?", british = false))
        assertEquals("ʃɹˈɛk ænd pˈɑkAmən wɜɹ kɹiˈATᵻd", Phonemes.toKokoro("ʃɹˈɛk ænd pˈɑːkeɪmən wɜː kɹiːˈeɪɾᵻd", british = false))
        assertEquals("ðə bˈɜːd ðˈɛː, hˈQm.", Phonemes.toKokoro("ðə bˈɜːd ðˈeə, hˈəʊm.", british = true))
        assertEquals("hˈapi, sˈɪti", Phonemes.toKokoro("hˈæpɪ, sˈɪtɪ", british = true))
        assertEquals("nˈIntin nˈIntiz ænd", Phonemes.toKokoro("nˈaɪntiːn nˈaɪnti z ænd", british = false))
    }

    @Test
    fun `nothing is left that Kokoro has no token for`() {
        val known = " ;:,.!?—…\"()“”ʣʥʦʨᵝꭧAIOQSTWYᵊabcdefhijklmnopqrstuvwxyzɑɐɒæβɔɕçɖðʤəɚɛɜɟɡɥɨɪʝɯɰŋɳɲɴøɸθœɹɾɻʁɽʂʃʈʧʊʋʌɣɤχʎʒʔˈˌːʰʲᵻ".toSet()
        // "façade" and "garçon" the way espeak-ng returns them: decomposed.
        for (ipa in listOf("fac\u0327ˈɑːd", "bˈʌʔn\u0329", "bˈɒtl\u0329", "ɔ\u0303", "lˈɒx", "kəmˈæ")) for (british in listOf(true, false)) {
            val left = Phonemes.toKokoro(ipa, british).filterNot(known::contains)
            assertEquals("", left, ipa)
        }
    }

    @Test
    fun `years are read as years, other numbers left alone`() {
        assertEquals("In 19 96, 19 oh 5 and the 19 90s", Phonemes.readable("In 1996, 1905 and the 1990s"))
        assertEquals("in 20 24.", Phonemes.readable("in 2024."))
        for (same in listOf("1900", "2000", "2001", "12500", "1,996", "1.996", "1996.5", "$1996", "31996", "R2D2 1080p")) assertEquals(same, Phonemes.readable(same))
    }

    @Test
    fun `short sentences are spoken together and long ones in parts`() {
        assertEquals(listOf("ˈA: vˈinəs. bˈi: mˈɑɹz."), Phonemes.pieces(listOf("ˈA: vˈinəs.", "bˈi: mˈɑɹz.")))
        val sentence = "x".repeat(100)
        assertEquals(listOf(sentence, sentence), Phonemes.pieces(listOf(sentence, sentence)))
        val long = List(60) { "word" }.joinToString(" ")
        val parts = Phonemes.pieces(listOf("$long, $long."))
        assertEquals("$long, $long.", parts.joinToString(" "))
        assertTrue(parts.all { it.length <= 180 })
        assertTrue(Phonemes.pieces(listOf("y".repeat(500))).all { it.length <= 180 })
        assertEquals(emptyList(), Phonemes.pieces(listOf("", " ")))
    }

    // ---- memory ----

    @Test
    fun `runs on phones sold with 3 GB, which report less, and not on those with 2`() {
        assertTrue(Kokoro.isEnough(2_800L shl 20))
        assertFalse(Kokoro.isEnough(1_900L shl 20))
    }

    // ---- sound ----

    @Test
    fun `silence around speech goes, silence in it stays`() {
        val speech = FloatArray(1000) { if (it in 100..900) 0.5f else 0f }.also { it.fill(0f, 300, 500) }
        assertEquals(0, Sound.trim(FloatArray(100), 24_000).size)
        val trimmed = Sound.trim(FloatArray(10_000) + speech + FloatArray(10_000), 24_000)
        assertEquals(1_200 + 801 + 4_800, trimmed.size)
        assertEquals(0.5f, trimmed[1_200])
        assertEquals(0f, trimmed[1_200 + 250])
        assertContentEquals(speech, Sound.trim(speech, 24_000))
    }

    @Test
    fun `garbage is not speech`() {
        assertTrue(Sound.isSpeech(FloatArray(1000) { if (it == 5) 1f else 0.3f }))
        assertFalse(Sound.isSpeech(FloatArray(0)))
        assertFalse(Sound.isSpeech(FloatArray(1000) { Float.NaN }))
        assertFalse(Sound.isSpeech(FloatArray(1000) { if (it < 500) 1f else 0.1f }))
    }

    @Test
    fun `samples become 16-bit little-endian, louder but never wrapping around`() {
        assertContentEquals(byteArrayOf(0, 0, -1, 127, 1, -128), Sound.pcm(floatArrayOf(0f, 0.9f, -0.9f), 2f))
        assertContentEquals(byteArrayOf(-1, 63), Sound.pcm(floatArrayOf(0.25f), 2f))
    }

    // ---- voices ----

    @Test
    fun `each language gets the best of its voices`() {
        assertEquals("af_heart", KokoroVoices.forLanguage("eng", "USA")?.id)
        assertEquals("af_heart", KokoroVoices.forLanguage("en", "AU")?.id)
        assertEquals("bf_emma", KokoroVoices.forLanguage("eng", "GBR")?.id)
        assertNull(KokoroVoices.forLanguage("deu", "DEU"))
        assertNull(KokoroVoices.forLanguage(null, null))
        assertEquals(KokoroVoices.all.size, KokoroVoices.all.map { it.speaker }.toSet().size)
        for (voice in KokoroVoices.all) assertEquals(voice.id.startsWith("b"), voice.locale == Locale.UK, voice.id)
    }

    @Test
    fun `only the fast cores count`() {
        assertEquals(4, Cores.count(List(4) { 1_800L } + List(4) { 2_800L }))
        assertEquals(4, Cores.count(List(8) { 2_000L }))
        assertEquals(3, Cores.count(listOf(3_300, 2_500, 2_500, 1_800, 1_800, 1_800)))
        assertEquals(2, Cores.count(listOf(3_300, 1_800, 1_800, 1_800)))
        assertEquals(4, Cores.count(List(8) { null }))
        assertEquals(1, Cores.count(listOf(null)))
        assertEquals(3, Cores.count(List(4) { 2_000L }), "one is left for the screen")
    }
}
