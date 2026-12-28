package io.github.huh12312.travelingtrivia.data

import io.github.huh12312.travelingtrivia.core.model.Pack
import java.net.URLEncoder

/** One flagged question with everything worth reporting about it. */
data class FlaggedQuestion(
    /** `packId/questionId`, as stored in [QuestionProgress]. */
    val key: String,
    val packId: String,
    /** Null when it was flagged on a device that did not know the id. */
    val questionId: String?,
    val packName: String,
    val prompt: String,
    /** Null for flags made before reasons were asked for. */
    val reason: FlagReason?,
    val typed: String?,
    val stats: QuestionStats,
)

/**
 * The plain-text report behind "Share report" and the button below it. It is only ever built when the player asks for
 * it and holds nothing about them: no names, no device details.
 */
class FlagReport(private val labels: Labels) {
    val title: String get() = labels.title

    /** The report's wording, from the app's string resources. */
    data class Labels(
        val title: String,
        val questionId: String,
        val reason: String,
        val typed: String,
        val unknownReason: String,
        /** Arguments: times seen, times right. */
        val stats: (seen: Int, correct: Int) -> String,
        val allStats: String,
        val more: (count: Int) -> String,
        val reasonName: (FlagReason) -> String,
    )

    private fun block(q: FlaggedQuestion): String = buildString {
        appendLine("${q.packName}: ${q.prompt}")
        appendLine("  ${labels.questionId}: ${q.packId}/${q.questionId ?: "?"}")
        appendLine("  ${labels.reason}: ${q.reason?.let(labels.reasonName) ?: labels.unknownReason}")
        if (!q.typed.isNullOrBlank()) appendLine("  ${labels.typed}: ${q.typed}")
        appendLine("  ${labels.stats(q.stats.seen, q.stats.correct)}")
    }

    /** The full report: every flagged question, then this device's numbers for every question it has asked. */
    fun text(flagged: List<FlaggedQuestion>, stats: Map<String, QuestionStats>): String = buildString {
        appendLine(labels.title)
        flagged.forEach {
            appendLine()
            append(block(it))
        }
        if (stats.isNotEmpty()) {
            appendLine()
            appendLine(labels.allStats)
            stats.toSortedMap().forEach { (key, s) -> appendLine("$key: ${s.seen}, ${s.correct}") }
        }
    }.trimEnd()

    /**
     * [address] with the report's title and the flagged questions filled in, as the parameters [titleKey] and `body`. Whole
     * questions are left out (and counted) once the link would pass [MAX_URL] characters; a single oversized one is cut short.
     */
    fun link(address: String, titleKey: String, flagged: List<FlaggedQuestion>): String {
        val head = "$address?$titleKey=${encode(labels.title)}&body="
        val room = MAX_URL - head.length
        var body = ""
        var used = 0
        for (q in flagged) {
            val rest = flagged.size - used - 1
            val next = (if (body.isEmpty()) "" else body + "\n") + block(q)
            val tail = if (rest > 0) "\n" + labels.more(rest) else ""
            if (encode(next + tail).length > room) break
            body = next
            used++
        }
        val rest = flagged.size - used
        if (used == 0 && flagged.isNotEmpty()) {
            val tail = if (rest > 1) "\n" + labels.more(rest - 1) else ""
            body = fitting(block(flagged.first()), room - encode(tail).length) + tail
        } else if (rest > 0) {
            body += "\n" + labels.more(rest)
        }
        return head + encode(body)
    }

    /** The longest start of [text] that encodes to at most [room] characters, never half a character. */
    private fun fitting(text: String, room: Int): String {
        val out = StringBuilder()
        var left = room
        var i = 0
        while (i < text.length) {
            val point = String(Character.toChars(text.codePointAt(i)))
            left -= encode(point).length
            if (left < 0) break
            out.append(point)
            i += point.length
        }
        return out.toString()
    }

    companion object {
        /** Browsers, GitHub and email apps all take links this long. */
        const val MAX_URL = 5_900

        /** Percent-encoded, spaces included. */
        fun encode(text: String): String = URLEncoder.encode(text, "UTF-8").replace("+", "%20")

        /** Everything flagged on this device, with prompts and names from [packs] where they are still installed. */
        fun collect(state: QuestionProgress.State, packs: List<Pack>): List<FlaggedQuestion> {
            val byId = packs.associateBy { it.id }
            return state.flagged.map { key ->
                val packId = key.substringBefore('/')
                val rest = key.substringAfter('/')
                val byPrompt = rest.startsWith("~")
                val note = state.notes[key]
                val pack = byId[packId]
                FlaggedQuestion(
                    key = key,
                    packId = packId,
                    questionId = rest.takeUnless { byPrompt },
                    packName = pack?.name ?: note?.packName?.takeIf { it.isNotBlank() } ?: packId,
                    prompt = note?.prompt?.takeIf { it.isNotBlank() }
                        ?: pack?.questions?.firstOrNull { it.id == rest }?.prompt
                        ?: rest.removePrefix("~"),
                    reason = note?.reason,
                    typed = note?.typed,
                    stats = state.stats[key] ?: QuestionStats(),
                )
            }.sortedWith(compareBy({ it.packName.lowercase() }, { it.key }))
        }
    }
}
