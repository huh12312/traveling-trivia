package io.github.huh12312.travelingtrivia.voice

import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/** Reads what a WAV file says about itself, which is where the exact length of a clip comes from. */
object WavFile {
    const val MIME_TYPE = "audio/wav"

    /** @throws IOException if [file] is not a PCM WAV file with sound in it */
    fun read(file: File): SpokenClip = RandomAccessFile(file, "r").use { f ->
        try {
            if (f.tag() != "RIFF") throw IOException("Not a WAV file")
            f.int()
            if (f.tag() != "WAVE") throw IOException("Not a WAV file")
            var format: ClipFormat? = null
            while (true) {
                val chunk = f.tag()
                val size = f.int()
                val start = f.filePointer
                if (chunk == "fmt ") {
                    f.short() // PCM, or "extensible" for the same thing
                    val channels = f.short()
                    val rate = f.int().toInt()
                    f.int()
                    f.short()
                    format = ClipFormat(MIME_TYPE, rate, channels, f.short())
                } else if (chunk == "data") {
                    val known = format ?: throw IOException("No format before the sound")
                    val frame = known.channels * known.bitsPerSample / 8
                    if (frame <= 0 || known.sampleRateHz <= 0) throw IOException("Unusable format: $known")
                    // An engine that writes as it goes may have left the size open.
                    val bytes = minOf(size, f.length() - start)
                    if (bytes < frame) throw IOException("No sound in it")
                    return SpokenClip(file, bytes / frame * 1000 / known.sampleRateHz, known)
                }
                f.seek(start + size + size % 2)
            }
            @Suppress("UNREACHABLE_CODE")
            throw IOException("No sound in it")
        } catch (e: EOFException) {
            throw IOException("The file ends too soon", e)
        }
    }

    private fun RandomAccessFile.tag(): String = ByteArray(4).also(::readFully).toString(Charsets.ISO_8859_1)
    private fun RandomAccessFile.int(): Long = Integer.reverseBytes(readInt()).toLong() and 0xFFFFFFFFL
    private fun RandomAccessFile.short(): Int = java.lang.Short.reverseBytes(readShort()).toInt() and 0xFFFF
}
