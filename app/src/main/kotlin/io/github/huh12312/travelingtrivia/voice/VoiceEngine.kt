package io.github.huh12312.travelingtrivia.voice

import java.io.File

/** One voice an engine can speak with. */
data class VoiceInfo(
    /** The engine's own name for it; unique within the engine and stable, because it is what Settings remembers. */
    val id: String,
    /** BCP 47, such as "en-GB". */
    val language: String,
    /** Higher is better. Only compared between voices of the same engine. */
    val quality: Int = 0,
    /** What to call it in Settings; null lets the app name it after its language. */
    val name: String? = null,
)

/** What is in a [SpokenClip]'s file. */
data class ClipFormat(val mimeType: String, val sampleRateHz: Int, val channels: Int, val bitsPerSample: Int)

/** Finished speech: a complete audio file, and exactly how long it plays. */
data class SpokenClip(val file: File, val durationMs: Long, val format: ClipFormat)

/** Why an engine cannot speak. */
enum class VoiceProblem {
    /** There is nothing on this device that can speak, or it did not start. */
    NO_ENGINE,

    /** The engine is there but has no English voice installed. */
    NO_VOICE,

    /** It should work, but this time it did not. */
    FAILED,
}

class VoiceException(val problem: VoiceProblem, message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Turns text into audio files. What plays them is a [ClipOutput]. See docs/VOICE.md for how to add one.
 *
 * Every function may be called from any thread and must not block the caller. The app never asks for two clips at once.
 */
interface VoiceEngine {
    /** Short and stable: Settings remembers a voice as "engine/voice". No slash. */
    val id: String

    /** When to give up on a clip. Longer for an engine that cannot be interrupted: what it was working on would hold up the next one. */
    val clipTimeoutMs: Long get() = CLIP_TIMEOUT_MS

    /**
     * The voices that can speak English on this device right now, without a network. May be empty if the engine works
     * but only with a voice of its own choosing.
     * @throws VoiceException if the engine cannot speak at all
     */
    suspend fun voices(): List<VoiceInfo>

    /**
     * Speaks [text] into the file [into] and returns once it is complete. Cancelling it stops the work.
     *
     * @param text ready to be spoken: see [SpeechText]
     * @param voice one of [voices]; null for the engine's best
     * @param speed 1 is normal, 2 is twice as fast
     * @throws VoiceException when there is no clip
     */
    suspend fun synthesize(text: String, voice: VoiceInfo?, speed: Float, into: File): SpokenClip

    /** Nothing more to say for now: let go of memory and services. It may be used again later. */
    fun release() {}

    companion object {
        /** The first clip after a phone has started can take a few seconds. */
        const val CLIP_TIMEOUT_MS = 10_000L
    }
}

/** The voice Settings remembers, as "engine/voice". Empty: the first engine's best. */
data class VoiceRef(val engineId: String, val voiceId: String) {
    override fun toString(): String = "$engineId/$voiceId"

    companion object {
        fun parse(text: String): VoiceRef? =
            text.split('/', limit = 2).takeIf { it.size == 2 && it.all(String::isNotEmpty) }?.let { VoiceRef(it[0], it[1]) }
    }
}
