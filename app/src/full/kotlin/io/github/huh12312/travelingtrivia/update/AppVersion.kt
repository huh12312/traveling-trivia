package io.github.huh12312.travelingtrivia.update

/**
 * A release number such as `0.10.0`, `v0.3.0` or `0.4.0-rc1`. Numbers compare as numbers, missing ones count as
 * zero, and a suffix sorts below the plain version.
 */
class AppVersion private constructor(private val numbers: List<Long>, private val suffix: List<String>) : Comparable<AppVersion> {

    override fun compareTo(other: AppVersion): Int {
        for (i in 0 until maxOf(numbers.size, other.numbers.size)) {
            val order = (numbers.getOrElse(i) { 0L }).compareTo(other.numbers.getOrElse(i) { 0L })
            if (order != 0) return order
        }
        if (suffix.isEmpty() || other.suffix.isEmpty()) return other.suffix.size.coerceAtMost(1) - suffix.size.coerceAtMost(1)
        for (i in 0 until minOf(suffix.size, other.suffix.size)) {
            val a = suffix[i]
            val b = other.suffix[i]
            val x = a.toLongOrNull()
            val y = b.toLongOrNull()
            val order = when {
                x != null && y != null -> x.compareTo(y)
                x != null -> -1
                y != null -> 1
                else -> a.compareTo(b)
            }
            if (order != 0) return order
        }
        return suffix.size - other.suffix.size
    }

    override fun equals(other: Any?): Boolean = other is AppVersion && compareTo(other) == 0

    override fun hashCode(): Int = 31 * numbers.dropLastWhile { it == 0L }.hashCode() + suffix.map { it.toLongOrNull() ?: it }.hashCode()

    companion object {
        private val Shape = Regex("""[vV]?(\d+(?:\.\d+)*)(?:-([0-9A-Za-z.-]+))?(?:\+[0-9A-Za-z.-]+)?""")
        private val SuffixPart = Regex("""\d+|[a-z]+""")

        /** Null when [text] is not a version number. */
        fun parse(text: String): AppVersion? {
            val match = Shape.matchEntire(text.trim()) ?: return null
            val numbers = match.groupValues[1].split('.').map { it.toLongOrNull() ?: return null }
            val suffix = SuffixPart.findAll(match.groupValues[2].lowercase()).map { it.value }.toList()
            return AppVersion(numbers, suffix)
        }

        /** True when [candidate] is a version number above [installed]. An unreadable [installed] counts as older. */
        fun isNewer(candidate: String, installed: String): Boolean {
            val new = parse(candidate) ?: return false
            val old = parse(installed) ?: return true
            return new > old
        }
    }
}
