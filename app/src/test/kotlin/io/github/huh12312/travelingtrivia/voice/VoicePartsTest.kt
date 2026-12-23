package io.github.huh12312.travelingtrivia.voice

import io.github.huh12312.travelingtrivia.core.session.PlayerState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What is said, WAV files, choosing a voice, and the shelf of clips. */
@OptIn(ExperimentalCoroutinesApi::class)
class VoicePartsTest {
    @get:Rule
    val tmp = TemporaryFolder()

    // ---- script ----

    private val script = Script(testLines)

    @Test
    fun `the script says what is on screen`() {
        assertEquals("Who said \"Hi\" (1999)?".let { "Who said Hi, 1999?" }, script.prompt("Who said \"Hi\" (1999)?"))
        assertEquals("A: Mister White. B: Who? C: Axis and Allies.", script.options(listOf("Mr. White", "Who?", "Axis & Allies")))
        assertEquals("", script.options(emptyList()))
        assertEquals("The answer is Donkey Kong Junior.", script.answer("Donkey Kong Jr."))
        assertEquals("The answer is Yu-Gi-Oh!", script.answer("Yu-Gi-Oh!"))
        assertEquals("", script.explanation(""))
    }

    @Test
    fun `the winner is named, unless there is none or it cannot be said`() {
        fun result(vararg players: Pair<String, Int>) = script.result(players.map { (name, score) -> PlayerState(name, name, score = score) })
        assertEquals("Ann wins!", result("Sam" to 100, "Ann ✨" to 200))
        assertEquals("It's a tie!", result("Sam" to 200, "Ann" to 200, "Bo" to 10))
        assertEquals("We have a winner!", result("🦊" to 5, "Sam" to 0))
        assertEquals("", result())
    }

    @Test
    fun `a lead-in covers the voice, and an estimate follows length and speed`() {
        assertEquals(5_000 + SpeechTiming.BEFORE_PROMPT + SpeechTiming.AFTER_PROMPT + 100, SpeechTiming.leadIn(5_000, 100))
        assertEquals(0, SpeechTiming.estimate("", 1f))
        val normal = SpeechTiming.estimate("x".repeat(80), 1f)
        assertTrue(normal in 4_000..8_000)
        assertEquals(normal / 2, SpeechTiming.estimate("x".repeat(80), 2f))
    }

    // ---- WAV ----

    private fun wav(samples: Int, rate: Int = 24_000, claimed: Int = samples * 2, extra: Boolean = false): File {
        val list = if (extra) 8 + 3 + 1 else 0
        val b = ByteBuffer.allocate(44 + list + samples * 2).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(b.capacity() - 8).put("WAVE".toByteArray())
        b.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
        if (extra) b.put("LIST".toByteArray()).putInt(3).put(ByteArray(4))
        b.put("data".toByteArray()).putInt(claimed)
        return tmp.newFile().apply { writeBytes(b.array()) }
    }

    @Test
    fun `the length of a clip comes from its file`() {
        val clip = WavFile.read(wav(36_000))
        assertEquals(1_500, clip.durationMs)
        assertEquals(ClipFormat("audio/wav", 24_000, 1, 16), clip.format)
        assertEquals(1_000, WavFile.read(wav(16_000, rate = 16_000, extra = true)).durationMs)
        assertEquals(1_500, WavFile.read(wav(36_000, claimed = -1)).durationMs, "a size that was never filled in")
    }

    @Test
    fun `what is not a clip is refused`() {
        val files = listOf(wav(0), tmp.newFile(), tmp.newFile().apply { writeText("ID3 something else entirely, but long enough") }, File(tmp.root, "missing"))
        for (file in files) assertFailsWith<IOException> { WavFile.read(file) }
    }

    // ---- choosing ----

    private val voices = listOf(
        VoiceInfo("en-us-a", "en-US", 300), VoiceInfo("en-us-b", "en-US", 400), VoiceInfo("en-gb-a", "en-GB", 500), VoiceInfo("en-in-a", "en-IN", 400),
    )

    @Test
    fun `the best voice is from home, then the best of its kind`() {
        assertEquals("en-gb-a", VoiceChoice.best(voices, Locale.UK)?.id)
        assertEquals("en-us-b", VoiceChoice.best(voices, Locale.US)?.id)
        assertEquals("en-us-b", VoiceChoice.best(voices, Locale.GERMANY)?.id)
        assertNull(VoiceChoice.best(emptyList(), Locale.US))
    }

    @Test
    fun `voices are listed by country, home first`() {
        assertEquals(
            listOf("en-us-b" to "United States 1", "en-us-a" to "United States 2", "en-in-a" to "India", "en-gb-a" to "United Kingdom").map { it.first to it.second },
            VoiceChoice.names(voices, Locale.US).map { (v, name) -> v.id to name },
        )
        assertEquals("Bella", VoiceChoice.names(listOf(VoiceInfo("af_bella", "en-US", name = "Bella")), Locale.US).single().second)
    }

    @Test
    fun `a remembered voice survives being written down`() {
        val ref = VoiceRef("android", "en-us-x-tpf-local")
        assertEquals(ref, VoiceRef.parse(ref.toString()))
        for (bad in listOf("", "android", "/x", "android/")) assertNull(VoiceRef.parse(bad))
    }

    // ---- shelf ----

    private fun TestScope.shelf(vararg engines: FakeEngine, capacity: Int = 3) =
        ClipShelf(backgroundScope, engines.toList(), tmp.root, StandardTestDispatcher(testScheduler), capacity)

    @Test
    fun `clips are made once, one at a time, and the oldest make way`() = runTest {
        val engine = FakeEngine()
        val shelf = shelf(engine)
        val style = SpeakingStyle()
        val all = listOf("one", "two", "one", "three").map { shelf.get(it, style) }
        all.forEach { it.await()!!.file.writeText("x") }
        assertEquals(listOf("one", "two", "three"), engine.made)
        val two = shelf.get("two", style).await()!!.file
        shelf.get("four", style).await()
        advanceTimeBy(100)
        assertTrue(two.exists())
        assertEquals(all[1].await(), shelf.get("two", style).await())
        shelf.get("one", style).await()
        assertEquals(listOf("one", "two", "three", "four", "one"), engine.made)
        shelf.get("two", style.copy(speed = 2f)).await()
        assertEquals("two", engine.made.last())
        shelf.clear()
        advanceTimeBy(100)
        assertEquals(false, two.exists())
        assertNull(shelf.get("", style).await())
    }

    @Test
    fun `a failure is null, is explained and is tried again`() = runTest {
        val engine = FakeEngine().apply { broken = VoiceProblem.FAILED }
        val shelf = shelf(engine)
        assertNull(shelf.get("one", SpeakingStyle()).await())
        assertEquals(VoiceProblem.FAILED, shelf.problem.value)
        engine.stuck = true
        assertNull(shelf.get("one", SpeakingStyle()).await(), "and one that hangs is given up on")
        engine.stuck = false
        engine.broken = VoiceProblem.NO_VOICE
        assertEquals(VoiceProblem.NO_VOICE, shelf.check(SpeakingStyle()))
        engine.broken = null
        assertEquals(3L * 50, shelf.get("one", SpeakingStyle()).await()?.durationMs)
        assertNull(shelf.problem.value)
    }

    @Test
    fun `the chosen voice picks the engine, and one that is gone gives way to the best`() = runTest {
        val android = FakeEngine("android")
        val kokoro = FakeEngine("kokoro").apply { installed = listOf(VoiceInfo("bella", "en-US")) }
        val shelf = shelf(android, kokoro, capacity = 9)
        for (voice in listOf("", "kokoro/bella", "kokoro/gone", "removed/one", "android/one")) shelf.get("Hi", SpeakingStyle(voice)).await()
        assertEquals(listOf<String?>("bella", null), kokoro.voicesUsed)
        assertEquals(listOf<String?>(null, null, "one"), android.voicesUsed)
    }

    @Test
    fun `without the voice pack the phone's own voice speaks, and the other way round`() = runTest {
        val android = FakeEngine("android")
        val kokoro = FakeEngine("kokoro").apply { broken = VoiceProblem.NO_ENGINE }
        val shelf = shelf(android, kokoro, capacity = 9)
        val chosen = SpeakingStyle("kokoro/af_heart")
        assertEquals(3L * 50, shelf.get("one", chosen).await()?.durationMs)
        assertEquals(listOf<String?>(null), android.voicesUsed)
        assertNull(shelf.problem.value)
        android.broken = VoiceProblem.NO_VOICE
        assertNull(shelf.get("two", chosen).await())
        assertEquals(VoiceProblem.NO_VOICE, shelf.problem.value, "the one that can be put right in Android's settings")
        kokoro.broken = null
        shelf.get("three", SpeakingStyle()).await()
        assertEquals(listOf("three"), kokoro.made)
    }

    @Test
    fun `an engine that needs longer gets it`() = runTest {
        val android = FakeEngine("android").apply { workMs = 20_000 }
        val kokoro = FakeEngine("kokoro", clipTimeoutMs = 30_000).apply { workMs = 20_000 }
        val shelf = shelf(android, kokoro, capacity = 9)
        assertNotNull(shelf.get("one", SpeakingStyle("kokoro/one")).await())
        assertNull(shelf.get("one", SpeakingStyle("android/one")).await())
    }

    @Test
    fun `voices of the pack go by their own names`() {
        assertEquals("Heart", VoicePack.nameOf("af_heart"))
        assertEquals("George", VoicePack.nameOf("bm_george"))
        for (other in listOf("en-us-x-tpf-local", "af_heart2", "xx_heart", "")) assertNull(VoicePack.nameOf(other))
        assertEquals("Heart", VoicePack.nameOf(VoiceRef.parse(VoicePack.FIRST_VOICE)!!.voiceId))
        assertEquals(VoicePack.ENGINE_ID, VoiceRef.parse(VoicePack.FIRST_VOICE)!!.engineId)
    }

    @Test
    fun `files of an unfinished game are cleared away`() = runTest {
        val old = tmp.newFile("clip-old-0.wav")
        shelf(FakeEngine())
        advanceTimeBy(100)
        assertEquals(false, old.exists())
    }
}
