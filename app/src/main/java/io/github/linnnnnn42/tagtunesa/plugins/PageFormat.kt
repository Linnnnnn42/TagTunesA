package io.github.linnnnnn42.tagtunesa.plugins

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * What the web pages of a platform's songs are called: [link] is the address of one with [PLACE] where the
 * song's [field] goes, which is its id or another field of the plugin's own object. The app knows no such
 * address by itself: the user shows it one, see [search].
 *
 * There are only ones that keep to what [of] asks, wherever they come from.
 */
@ConsistentCopyVisibility
data class PageFormat private constructor(val link: String, val field: String) {
    /** The address of the page of [song]; null if it lacks the field, as another song or a shortened object may. */
    fun addressOf(song: PlatformSong): String? {
        val value = (if (field == ID) song.id else PluginAnswers.plainFields(song.raw)[field])?.trim().orEmpty()
        // Dots alone would lead to another page, and many write 0 for none.
        if (value.isEmpty() || value == "0" || value.all { it == '.' }) return null
        return link.replace(PLACE, URLEncoder.encode(value, "UTF-8").replace("+", "%20"))
    }

    /** What there is in a text that should have the link of a song in it. */
    sealed interface Search {
        data class Found(val format: PageFormat) : Search
        data object NoLink : Search

        /** Short links don't have it, for one. */
        data object NoId : Search
    }

    companion object {
        const val PLACE = "{id}"
        private const val ID = "id"
        private const val MAX_LINK = 1_000
        private const val MAX_FIELD = 100
        private const val MAX_PASTED = 10_000
        private const val MAX_LINKS = 10

        /** Anything shorter may just as well be a page's number or a year. */
        private const val MIN_VALUE = 4
        private const val MAX_VALUE = 200

        /** What an address is made of. Other characters are encoded in it, and so end it in a text. */
        private val ADDRESS = Regex("https?://[!#-;=?-\\[\\]_a-z~]+", RegexOption.IGNORE_CASE)
        private const val AFTER_ADDRESS = ".,;:!?)]'*"
        private val ENDING = Regex("\\.[A-Za-z]{2,5}$")

        /** What the names of fields have in them that are about something else than which song it is. */
        private val OTHER_FIELDS = listOf(
            "album", "artist", "singer", "author", "title", "name", "duration", "interval", "time", "date", "year",
            "url", "link", "platform", "user", "type", "source", "quality", "language",
        )

        /** The format of these two, or null if they can't be one. */
        fun of(link: String, field: String = ID): PageFormat? = PageFormat(link, field).takeIf {
            PLACE in link && PLACE !in authority(link) && link.length <= MAX_LINK &&
                isAddress(link.replace(PLACE, "0")) && canBeId(field)
        }

        /** Finds the link to the page of [song] in what the user [pasted], which may have words around it, and its format. */
        fun search(pasted: String, song: PlatformSong): Search {
            val links = ADDRESS.findAll(pasted.take(MAX_PASTED)).map { it.value.trimEnd(*AFTER_ADDRESS.toCharArray()) }
                .filter(::isAddress).take(MAX_LINKS).toList()
            if (links.isEmpty()) return Search.NoLink
            // The id in any of the links goes before another field in the first.
            for ((field, value) in ids(song)) {
                for (link in links) {
                    of(withPlace(link, value) ?: continue, field)?.let { return Search.Found(it) }
                }
            }
            return Search.NoId
        }

        private fun isAddress(text: String): Boolean =
            ADDRESS.matches(text) && authority(text).let { it.isNotEmpty() && '@' !in it } && text.toHttpUrlOrNull() != null

        /** The host, and what may be around it. */
        private fun authority(link: String): String = link.substringAfter("://", "").takeWhile { it !in "/?#" }

        private fun canBeId(field: String): Boolean =
            field == ID || (field.isNotBlank() && field.length <= MAX_FIELD && OTHER_FIELDS.none { field.contains(it, ignoreCase = true) })

        /** What may be the id in the link, the likeliest first. */
        private fun ids(song: PlatformSong): List<Pair<String, String>> {
            val words = listOf(song.title, song.artist, song.album)
            val others = PluginAnswers.plainFields(song.raw).filter { (field, value) ->
                // A mere word, like "song", may be in the links of all songs.
                field != ID && canBeId(field) && value.any { it in '0'..'9' } && "//" !in value && words.none { it.equals(value, ignoreCase = true) }
            }
            return (listOf(ID to song.id) + others.toList().sortedWith(
                compareByDescending<Pair<String, String>> { it.second.length }
                    // One may be the same as the song's id here and not for other songs, such as that of its file.
                    .thenByDescending { it.first.contains("song", ignoreCase = true) },
            )).filter { (_, value) -> value.length in MIN_VALUE..MAX_VALUE && value.none(Char::isWhitespace) }
        }

        /**
         * [link] with [PLACE] for each part that is [value]: a segment of its path, the value of a parameter, or
         * the same in the fragment, which some pages have a path and parameters of their own in. The other
         * parameters are left out: they are about who shared the link and how. Null if [value] isn't there.
         */
        private fun withPlace(link: String, value: String): String? {
            val page = link.substringBefore('#')
            val front = page.substringBefore('?')
            val origin = front.substringBefore("://") + "://" + authority(front)
            val query = inQuery(page.substringAfter('?', ""), value)
            val fragment = inFragment(link.substringAfter('#', ""), value)
            val made = origin + inPath(front.removePrefix(origin), value) + query.after('?') + fragment.after('#')
            return made.takeIf { PLACE in it }
        }

        private fun String.after(mark: Char): String = if (isEmpty()) "" else "$mark$this"

        private fun inPath(path: String, value: String): String = path.split('/').joinToString("/") { segment ->
            // As in 123.html.
            val ending = ENDING.find(segment)?.value.orEmpty()
            when {
                isSame(segment, value) -> PLACE
                isSame(segment.removeSuffix(ending), value) -> PLACE + ending
                else -> segment
            }
        }

        private fun inQuery(query: String, value: String): String = query.split('&').mapNotNull { parameter ->
            val given = parameter.substringAfter('=')
            if (isSame(given, value)) parameter.removeSuffix(given) + PLACE else null
        }.joinToString("&")

        private fun inFragment(fragment: String, value: String): String {
            if ('?' !in fragment && '/' !in fragment && '=' in fragment) return inQuery(fragment, value)
            val path = inPath(fragment.substringBefore('?'), value)
            val made = path + inQuery(fragment.substringAfter('?', ""), value).after('?')
            // Without the id it only matters if it says which page it is, not where on it.
            return if (PLACE in made || path.startsWith("/") || path.startsWith("!/")) made else ""
        }

        private fun isSame(part: String, value: String): Boolean = part == value || try {
            URLDecoder.decode(part.replace("+", "%2B"), "UTF-8") == value
        } catch (_: IllegalArgumentException) {
            false
        }
    }
}
