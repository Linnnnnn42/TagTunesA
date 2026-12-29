package io.github.linnnnnn42.tagtunesa.ui.player

import io.github.linnnnnn42.tagtunesa.data.match.CommentPlaces
import io.github.linnnnnn42.tagtunesa.data.match.PlatformCommentSource
import io.github.linnnnnn42.tagtunesa.plugins.PlatformComment
import io.github.linnnnnn42.tagtunesa.plugins.PlatformPlace
import io.github.linnnnnn42.tagtunesa.plugins.PluginException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A platform whose comments can be shown; [id] is its plugin's, and [name] what the song's match calls it. */
data class CommentPlatform(val id: String, val name: String)

/** A comment with a [key] that no other has while the page is open. */
data class KeyedComment(val key: String, val comment: PlatformComment)

/** What the page has of a platform. */
data class PlatformComments(
    /** Those to choose from, in the user's order. */
    val platforms: List<CommentPlatform> = emptyList(),
    /** The one the [comments] are from. */
    val current: CommentPlatform? = null,
    /** Goes up with everything that begins from the first page. */
    val round: Int = 0,
    val comments: List<KeyedComment> = emptyList(),
    val progress: Progress = Progress.Unknown,
    /** With [Progress.Unmatched]: where the song is to be matched, or null for anywhere. */
    val matchOn: String? = null,
) {
    enum class Progress {
        /** It isn't known yet whether there is anything to ask. */
        Unknown,

        /** No plugin can give comments on the song, however it is matched. */
        NoPlugin,

        /** One could, but the song has to be matched first, see [matchOn]. */
        Unmatched,

        /** Also before the page has come to rest, when nothing has been asked yet. */
        Loading,

        /** There are more pages. */
        More,

        /** The next page, which may be the first, couldn't be read. */
        Failed,

        /** That's all, which may be nothing. */
        End,
    }

    /** Whether there is anything of the platform on the page, or may be soon. */
    val hasPart: Boolean
        get() = comments.isNotEmpty() || when (progress) {
            Progress.Unmatched, Progress.Loading, Progress.More, Progress.Failed -> true
            Progress.Unknown, Progress.NoPlugin, Progress.End -> false
        }
}

/**
 * Loads the comments of platforms on one song at a time, page by page, from the first platform in the user's
 * order that can be asked, or the one that was chosen. Nothing is asked before [allow], and whatever is under
 * way is dropped by [close], another song or another platform. To be used on the main thread, as [scope].
 */
internal class PlatformCommentsLoader(private val scope: CoroutineScope, private val source: PlatformCommentSource) {
    private val _state = MutableStateFlow(PlatformComments())
    val state: StateFlow<PlatformComments> = _state.asStateFlow()

    private var watching: Job? = null
    private var loading: Job? = null
    private var isAllowed = false

    private var places = emptyList<PlatformPlace>()
    private var place: PlatformPlace? = null
    private var nextPage = 1
    private val said = HashSet<Said>()
    private var held = 0
    private var heldChars = 0

    /** What makes two comments the same. Their likes may change from one page to the next. */
    private data class Said(val user: String, val text: String, val time: Long?)

    /** From now on it is about this song. */
    fun open(songId: Long) {
        reset()
        watch(songId)
    }

    /** The open song has the id [songId] now; what was loaded stays. */
    fun follow(songId: Long) = watch(songId)

    /** The page is there to stay: now it may ask. */
    fun allow() {
        if (isAllowed) return
        isAllowed = true
        place?.let(::load)
    }

    fun close() {
        reset()
        isAllowed = false
    }

    private fun reset() {
        watching?.cancel()
        loading?.cancel()
        places = emptyList()
        place = null
        said.clear()
        _state.update { PlatformComments(round = it.round) }
    }

    private fun watch(songId: Long) {
        watching?.cancel()
        watching = scope.launch {
            source.placesOf(songId).catch { emit(CommentPlaces(emptyList())) }.collect(::found)
        }
    }

    private fun found(found: CommentPlaces) {
        places = found.places
        val old = place
        // What is being read stays, whatever comes before it now.
        val next = places.find { it.plugin.id == old?.plugin?.id } ?: places.firstOrNull()
        val isSame = next != null && next.plugin.id == old?.plugin?.id && next.platform == old.platform && next.song.id == old.song.id
        when {
            next == null -> {
                loading?.cancel()
                place = null
                val progress = if (found.missing != null) PlatformComments.Progress.Unmatched else PlatformComments.Progress.NoPlugin
                _state.update { PlatformComments(round = it.round, progress = progress, matchOn = found.missing?.on) }
            }

            isSame -> {
                place = next
                _state.update { it.copy(platforms = places.map(::platformOf)) }
            }

            else -> begin(next)
        }
    }

    /** Shows the comments of the platform with this [CommentPlatform.id]. */
    fun choose(id: String) {
        if (id != place?.plugin?.id) places.find { it.plugin.id == id }?.let(::begin)
    }

    /** The next page, if there is one and it isn't coming already. */
    fun loadMore() {
        if (_state.value.progress == PlatformComments.Progress.More) place?.let(::load)
    }

    /** Asks again for what couldn't be read. */
    fun retry() {
        if (_state.value.progress == PlatformComments.Progress.Failed) place?.let(::load)
    }

    private fun begin(new: PlatformPlace) {
        loading?.cancel()
        place = new
        nextPage = 1
        said.clear()
        held = 0
        heldChars = 0
        _state.update {
            PlatformComments(
                platforms = places.map(::platformOf),
                current = platformOf(new),
                round = it.round + 1,
                progress = PlatformComments.Progress.Loading,
            )
        }
        if (isAllowed) load(new)
    }

    private fun load(from: PlatformPlace) {
        loading?.cancel()
        _state.update { it.copy(progress = PlatformComments.Progress.Loading) }
        loading = scope.launch {
            try {
                loadNext(from)
            } catch (_: PluginException) {
                // One that was on its way already comes even when this has been cancelled.
                ensureActive()
                _state.update { it.copy(progress = PlatformComments.Progress.Failed) }
            }
        }
    }

    /** Goes on until there is something new, over pages without it, but not for ever. */
    private suspend fun loadNext(from: PlatformPlace) {
        repeat(MAX_EMPTY_PAGES) {
            val page = source.page(from, nextPage)
            nextPage++
            val new = page.items.filter { said.add(Said(it.user, it.text, it.time)) }
            val kept = new.takeWhile(::hold)
            if (new.isNotEmpty() || page.isLast) {
                val isAll = page.isLast || kept.size < new.size
                _state.update { state ->
                    val first = state.comments.size
                    state.copy(
                        comments = state.comments + kept.mapIndexed { index, it -> KeyedComment("${state.round}/${first + index}", it) },
                        progress = if (isAll) PlatformComments.Progress.End else PlatformComments.Progress.More,
                    )
                }
                return
            }
        }
        _state.update { it.copy(progress = PlatformComments.Progress.Failed) }
    }

    /** False when there is no room for [comment] any more, and so for none after it. */
    private fun hold(comment: PlatformComment): Boolean {
        held += 1 + comment.replies.size
        heldChars += lengthOf(comment) + comment.replies.sumOf(::lengthOf)
        return held <= MAX_HELD && heldChars <= MAX_HELD_CHARS
    }

    private fun lengthOf(comment: PlatformComment) = comment.user.length + comment.text.length

    private fun platformOf(place: PlatformPlace) = CommentPlatform(place.plugin.id, place.platform)

    companion object {
        /** In a row, before it is for the user to go on. */
        const val MAX_EMPTY_PAGES = 5

        /** Comments and replies that are kept in memory, more than anyone scrolls through. */
        const val MAX_HELD = 2_000

        /** Of these, at two bytes each. */
        const val MAX_HELD_CHARS = 1_000_000
    }
}
