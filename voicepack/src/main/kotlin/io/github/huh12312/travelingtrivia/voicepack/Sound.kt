package io.github.huh12312.travelingtrivia.voicepack

import kotlin.math.abs

/** What becomes of Kokoro's samples before they are handed over. */
object Sound {
    private const val AUDIBLE = 0.01f
    private const val LEAD_SECONDS = 0.05f
    private const val TAIL_SECONDS = 0.2f

    /** Kokoro leaves up to a second of silence around what it says. This keeps just enough for it not to sound clipped. */
    fun trim(samples: FloatArray, rate: Int): FloatArray {
        val first = samples.indexOfFirst { abs(it) > AUDIBLE }
        if (first < 0) return FloatArray(0)
        val last = samples.indexOfLast { abs(it) > AUDIBLE }
        val from = (first - (LEAD_SECONDS * rate).toInt()).coerceAtLeast(0)
        val to = (last + 1 + (TAIL_SECONDS * rate).toInt()).coerceAtMost(samples.size)
        return samples.copyOfRange(from, to)
    }

    /**
     * False for what is certainly not speech. Reduced versions of this model have been known to return nothing but
     * full-scale or not-a-number samples on some phones; nobody should get that in their ear.
     */
    fun isSpeech(samples: FloatArray): Boolean {
        if (samples.isEmpty()) return false
        var wild = 0
        for (x in samples) if (!(abs(x) < 0.99f)) wild++
        return wild <= samples.size / 100
    }

    /** 16-bit little-endian PCM. */
    fun pcm(samples: FloatArray, gain: Float): ByteArray {
        val bytes = ByteArray(samples.size * 2)
        for (i in samples.indices) {
            val x = (samples[i] * gain).coerceIn(-1f, 1f)
            val s = (x * Short.MAX_VALUE).toInt()
            bytes[2 * i] = s.toByte()
            bytes[2 * i + 1] = (s shr 8).toByte()
        }
        return bytes
    }
}
