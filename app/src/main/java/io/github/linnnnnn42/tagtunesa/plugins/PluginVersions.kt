package io.github.linnnnnn42.tagtunesa.plugins

/** Compares the versions plugins and lists of plugins give, which are mostly like `1.2.3`. */
object PluginVersions {
    private class Version(val numbers: List<String>, val preRelease: List<String>)

    private val FORM = Regex("""[vV]?(\d+(?:\.\d+)*)(?:-([0-9A-Za-z.-]+))?(?:\+.*)?""")

    /** Whether [version] is later than [than]; never if one of them can't be read as a version. */
    fun isNewer(version: String?, than: String?): Boolean {
        val a = parse(version) ?: return false
        val b = parse(than) ?: return false
        return compare(a, b) > 0
    }

    /** The larger of two, or 0 if that can't be told. */
    fun compare(a: String?, b: String?): Int {
        return compare(parse(a) ?: return 0, parse(b) ?: return 0)
    }

    private fun parse(text: String?): Version? {
        val (numbers, preRelease) = FORM.matchEntire(text?.trim().orEmpty())?.destructured ?: return null
        return Version(numbers.split('.'), preRelease.split('.').filter { it.isNotEmpty() })
    }

    private fun compare(a: Version, b: Version): Int {
        for (i in 0 until maxOf(a.numbers.size, b.numbers.size)) {
            val difference = compareNumbers(a.numbers.getOrElse(i) { "0" }, b.numbers.getOrElse(i) { "0" })
            if (difference != 0) return difference
        }
        // 1.0.0-beta comes before 1.0.0.
        if (a.preRelease.isEmpty() || b.preRelease.isEmpty()) return b.preRelease.size.compareTo(a.preRelease.size)
        for ((one, other) in a.preRelease.zip(b.preRelease)) {
            val areNumbers = one.all(Char::isDigit) to other.all(Char::isDigit)
            val difference = when (areNumbers) {
                true to true -> compareNumbers(one, other)
                true to false -> -1
                false to true -> 1
                else -> one.compareTo(other)
            }
            if (difference != 0) return difference
        }
        return a.preRelease.size.compareTo(b.preRelease.size)
    }

    /** Of any length, such as a date with the time. */
    private fun compareNumbers(a: String, b: String): Int {
        val one = a.trimStart('0')
        val other = b.trimStart('0')
        return if (one.length != other.length) one.length.compareTo(other.length) else one.compareTo(other)
    }
}
