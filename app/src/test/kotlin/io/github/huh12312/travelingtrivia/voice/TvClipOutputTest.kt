package io.github.huh12312.travelingtrivia.voice

import io.github.huh12312.travelingtrivia.core.tv.TvAudio
import io.github.huh12312.travelingtrivia.core.tv.TvClip
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class TvClipOutputTest {
    @get:Rule
    val folder = TemporaryFolder()

    private class FakeTvs : TvAudio {
        override val ready = MutableStateFlow(false)
        var takes = true
        var sendingMs = 300L
        val sent = mutableListOf<TvClip>()
        var stops = 0

        override suspend fun play(clip: TvClip): Boolean {
            delay(sendingMs)
            if (takes) sent += clip
            return takes
        }

        override fun stop() {
            stops++
        }
    }

    private fun clip(bytes: ByteArray = byteArrayOf(1, 2, 3), durationMs: Long = 2_000): SpokenClip {
        val file = File(folder.root, "abc123.wav").also { it.writeBytes(bytes) }
        return SpokenClip(file, durationMs, fakeFormat)
    }

    private fun TestScope.output(tvs: FakeTvs? = FakeTvs()): Pair<TvClipOutput, FakeTvs?> {
        val output = TvClipOutput(backgroundScope, StandardTestDispatcher(testScheduler))
        if (tvs != null) output.attach(tvs)
        return output to tvs
    }

    @Test
    fun `it is ready exactly when a TV can play sound`() = runTest {
        val (output, tvs) = output()
        runCurrent()
        assertFalse(output.ready.value)
        tvs!!.ready.value = true
        runCurrent()
        assertTrue(output.ready.value)
        tvs.ready.value = false
        runCurrent()
        assertFalse(output.ready.value)
    }

    @Test
    fun `before the TVs are attached nothing is ready or played`() = runTest {
        val (output, _) = output(tvs = null)
        assertFalse(output.ready.value)
        assertFalse(output.play(clip()))
        output.stop()
    }

    @Test
    fun `a clip is sent whole and play returns when it has been heard`() = runTest {
        val (output, tvs) = output()
        val playing = async { output.play(clip(byteArrayOf(9, 8, 7), durationMs = 2_000)) }
        advanceTimeBy(300 + 2_000)
        assertFalse(playing.isCompleted, "still sounding")
        advanceTimeBy(500)
        assertTrue(playing.await())
        val sent = tvs!!.sent.single()
        assertEquals("abc123", sent.id)
        assertEquals("audio/wav", sent.mime)
        assertContentEquals(byteArrayOf(9, 8, 7), sent.bytes)
        assertNull(sent.questionIndex, "the narrator decides when; the TV plays it at once")
        assertEquals(0, tvs.stops)
    }

    @Test
    fun `a clip no TV takes, or that is too big or gone, is not heard`() = runTest {
        val (output, tvs) = output()
        tvs!!.takes = false
        assertFalse(output.play(clip()))

        tvs.takes = true
        assertFalse(output.play(clip(ByteArray(TvClip.MAX_BYTES + 1))))
        val gone = clip().also { it.file.delete() }
        assertFalse(output.play(gone))
        assertTrue(tvs.sent.isEmpty())
    }

    @Test
    fun `cancelling takes the clip back from the TV`() = runTest {
        val (output, tvs) = output()
        val playing = async { output.play(clip(durationMs = 5_000)) }
        advanceTimeBy(1_000)
        playing.cancel()
        runCurrent()
        assertEquals(1, tvs!!.stops)
    }
}
