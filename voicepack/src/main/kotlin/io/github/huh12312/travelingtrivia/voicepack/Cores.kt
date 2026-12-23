package io.github.huh12312.travelingtrivia.voicepack

import java.io.File

/**
 * Most phones have a few fast cores and several slow ones. Work shared out evenly has to wait for the slowest,
 * so one core is left for whatever is on screen: sharing them all with an animation can make speech several times slower.
 */
object Cores {
    fun forSpeaking(): Int = count(
        (0 until Runtime.getRuntime().availableProcessors()).map { cpu ->
            runCatching { File("/sys/devices/system/cpu/cpu$cpu/cpufreq/cpuinfo_max_freq").readText().trim().toLong() }.getOrNull()
        },
    )

    /** @param speeds each core's top speed, null if the phone will not say */
    fun count(speeds: List<Long?>): Int {
        val most = (speeds.size - 1).coerceIn(1, 4)
        val top = speeds.filterNotNull().maxOrNull() ?: return (speeds.size / 2).coerceIn(1, most)
        return speeds.count { it != null && it >= top * 7 / 10 }.coerceIn(minOf(2, most), most)
    }
}
