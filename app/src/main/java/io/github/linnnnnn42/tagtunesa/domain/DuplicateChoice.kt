package io.github.linnnnnn42.tagtunesa.domain

import io.github.linnnnnn42.tagtunesa.data.db.Song

/** A song of a group, with what the library knows about it. */
data class SongCopy(val song: Song, val tagCount: Int = 0, val playCount: Int = 0)

/** Why a copy is the one to keep. */
enum class KeepReason { Lossless, Bitrate, Tags, Plays, Oldest }

/** The copy to keep, and what set it apart from the others, the weightiest first. */
data class Recommendation(val songId: Long, val reasons: List<KeepReason>)

/** Picks the copy worth keeping. */
object DuplicateRanking {
    private val losslessFormats = setOf("flac", "wav", "ape", "aiff", "aif", "aifc", "alac", "wv", "tta", "tak", "dsf", "dff")

    /** These hold either AAC or lossless ALAC; only the bitrate tells which. */
    private val eitherFormats = setOf("m4a", "mp4", "caf")
    private const val ALAC_MIN_KBPS = 500

    /** Bitrates are worked out from the file's size, cover included, so nearly equal ones are equal. */
    private const val SAME_BITRATE = 0.9

    fun format(song: Song): String = song.filename.ifEmpty { song.path }.substringAfterLast('.', "").lowercase()

    fun bitrateKbps(song: Song): Long = if (song.durationMs > 0) song.size * 8 / song.durationMs else 0

    fun isLossless(song: Song): Boolean = when (format(song)) {
        in losslessFormats -> true
        in eitherFormats -> bitrateKbps(song) >= ALAC_MIN_KBPS
        else -> false
    }

    /** Better quality first (lossless, then bitrate), then more tags, more plays, and longest in the library. */
    fun recommend(copies: List<SongCopy>): Recommendation {
        var left = copies
        val reasons = mutableListOf<KeepReason>()
        fun narrow(reason: KeepReason, keep: (SongCopy) -> Boolean) {
            val kept = left.filter(keep)
            if (kept.isEmpty() || kept.size == left.size) return
            left = kept
            reasons += reason
        }
        narrow(KeepReason.Lossless) { isLossless(it.song) }
        val bitrate = left.maxOf { bitrateKbps(it.song) }
        narrow(KeepReason.Bitrate) { bitrateKbps(it.song) >= bitrate * SAME_BITRATE }
        val tags = left.maxOf { it.tagCount }
        narrow(KeepReason.Tags) { it.tagCount == tags }
        val plays = left.maxOf { it.playCount }
        narrow(KeepReason.Plays) { it.playCount == plays }
        val added = left.minOf { it.song.dateAdded }
        narrow(KeepReason.Oldest) { it.song.dateAdded == added }
        return Recommendation(left.minOf { it.song.id }, reasons)
    }

    /** [copies] from the one most worth keeping to the least. */
    fun ranked(copies: List<SongCopy>): List<SongCopy> {
        val left = copies.toMutableList()
        return buildList {
            while (left.isNotEmpty()) {
                val best = recommend(left).songId
                add(left.removeAt(left.indexOfFirst { it.song.id == best }))
            }
        }
    }
}

/** A group with what it takes to choose between its songs. */
data class RatedGroup(val group: DuplicateGroup, val copies: List<SongCopy>, val recommended: Recommendation) {
    val kind: DuplicateKind get() = group.kind
    val ids: Set<Long> get() = group.ids

    companion object {
        fun of(group: DuplicateGroup, tagCounts: Map<Long, Int>, playCounts: Map<Long, Int>): RatedGroup {
            val copies = group.songs.map { SongCopy(it, tagCounts[it.id] ?: 0, playCounts[it.id] ?: 0) }
            return RatedGroup(group, copies, DuplicateRanking.recommend(copies))
        }
    }
}

/**
 * A song to delete and the songs that may take over its tags and plays: those that stay in its
 * group, the most worth keeping first. There are none only for a song deleted by itself, which goes
 * with its tags and plays.
 */
data class SongRemoval(val songId: Long, val keepers: List<Long>)

/** The rules for ticking songs to delete: of every group shown, at least one song stays. */
object DuplicateTicks {
    /** Whether [songId] can be ticked too, on top of [ticked]. */
    fun canTick(songId: Long, ticked: Set<Long>, groups: List<RatedGroup>): Boolean {
        val own = groups.filter { songId in it.ids }
        return own.isNotEmpty() && own.none { group -> group.ids.all { it == songId || it in ticked } }
    }

    /**
     * What of [ticked] still holds after the groups changed: songs in none of them are left out,
     * and a group with every song ticked gets its recommended one back.
     */
    fun valid(ticked: Set<Long>, groups: List<RatedGroup>): Set<Long> {
        val shown = groups.flatMapTo(HashSet()) { it.ids }
        val kept = ticked.filterTo(LinkedHashSet()) { it in shown }
        groups.forEach { if (kept.containsAll(it.ids)) kept -= it.recommended.songId }
        return kept
    }

    /** [ticked] with every certain group down to its recommended song. */
    fun extras(ticked: Set<Long>, groups: List<RatedGroup>): Set<Long> {
        val certain = groups.filter { it.kind == DuplicateKind.Certain }
        return valid(ticked + certain.flatMap { it.ids } - certain.mapTo(HashSet()) { it.recommended.songId }, groups)
    }

    /**
     * Who takes over from each of the [ticked] songs. The songs of its certain group come before
     * those that may be other versions.
     */
    fun removals(ticked: Set<Long>, groups: List<RatedGroup>): List<SongRemoval> {
        val going = valid(ticked, groups)
        val byKind = groups.sortedBy { it.kind }
        return going.map { id ->
            val keepers = byKind.filter { id in it.ids }.flatMap { group ->
                DuplicateRanking.ranked(group.copies.filter { it.song.id !in going }).map { it.song.id }
            }
            SongRemoval(id, keepers.distinct())
        }
    }
}

/**
 * The user's word that the songs [ids] are no duplicates of each other. It hides a group of its
 * kind as long as the group has no other song, so a new copy brings the group back.
 */
data class NotDuplicates(val kind: DuplicateKind, val ids: Set<Long>) {
    fun covers(group: DuplicateGroup): Boolean = group.kind == kind && ids.containsAll(group.ids)

    fun encode(): String = kind.key + ":" + ids.sorted().joinToString(",")

    companion object {
        fun decode(text: String): NotDuplicates? {
            val kind = DuplicateKind.entries.firstOrNull { it.key == text.substringBefore(':') } ?: return null
            val ids = text.substringAfter(':', "").split(',').mapNotNullTo(HashSet()) { it.toLongOrNull() }
            return NotDuplicates(kind, ids).takeIf { it.ids.size > 1 }
        }

        /** [marks] with [group] marked; what it was marked as with fewer songs is dropped. */
        fun add(marks: Set<NotDuplicates>, group: DuplicateGroup): Set<NotDuplicates> =
            marks.filterTo(HashSet()) { it.kind != group.kind || !group.ids.containsAll(it.ids) } +
                NotDuplicates(group.kind, group.ids)

        /** [marks] without those that hide [group]. */
        fun remove(marks: Set<NotDuplicates>, group: DuplicateGroup): Set<NotDuplicates> =
            marks.filterTo(HashSet()) { !it.covers(group) }
    }
}
