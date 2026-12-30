package io.github.linnnnnn42.tagtunesa.data

import android.app.Application
import android.os.Looper
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.AppTag
import io.github.linnnnnn42.tagtunesa.domain.ArtistIds
import io.github.linnnnnn42.tagtunesa.domain.ArtistNames
import io.github.linnnnnn42.tagtunesa.domain.ArtistSplit
import io.github.linnnnnn42.tagtunesa.domain.TagFilterState
import io.github.linnnnnn42.tagtunesa.ui.PlayingViewModel
import io.github.linnnnnn42.tagtunesa.ui.PresetsViewModel
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Artists in the filter and in a preset's rule, from the database up to what the tabs show. */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class ArtistRepositoryTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private var container = AppContainer(app)
    private var playing = PlayingViewModel(container, container.library.songs)
    private var presets = PresetsViewModel(container, container.library.songs)

    @After
    fun tearDown() {
        writeSettings { container.settings.updateArtistNames { ArtistNames.Automatic } }
        close()
    }

    private fun close() {
        playing.viewModelScope.cancel()
        presets.viewModelScope.cancel()
        container.appScope.cancel()
        container.database.close()
    }

    /** As when the app is opened again. */
    private fun reopen() {
        close()
        container = AppContainer(app)
        playing = PlayingViewModel(container, container.library.songs)
        presets = PresetsViewModel(container, container.library.songs)
    }

    /** Lets what runs in the background come to [done]. */
    private fun waitFor(what: String, done: () -> Boolean) {
        val end = System.nanoTime() + 15_000_000_000L
        while (!done()) {
            check(System.nanoTime() < end) { "Not done in time: $what" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
    }

    private fun waitForList(vararg ids: Long) =
        waitFor("${ids.toList()}, not ${playing.playlist.value.map { it.id }}") { playing.playlist.value.map { it.id }.toSet() == ids.toSet() }

    private fun addSongs(vararg artists: String) = runBlocking {
        container.database.songDao().upsert(
            artists.mapIndexed { i, artist ->
                Song(id = i + 1L, uri = "content://$i", title = "Song $i", artist = artist, path = "/m/$i.mp3", inMusicDir = true)
            },
        )
    }

    private fun artist(name: String) = playing.artists.value.firstOrNull { it.name == name }

    @Test
    fun artistsFilterTogetherWithTagsAndComeBackWhenTheAppIsOpened() {
        addSongs("罗大佑", "罗大佑/周华健", "Aimer", "接个吻，开一枪")
        val live = runBlocking {
            container.tags.addTag("Live", songId = 2)
            container.tags.tags.first { it.isNotEmpty() }.single().id
        }
        playing.moveArtist("罗大佑", long = false)
        waitForList(1, 2)
        runBlocking { container.tags.setFilterState(live, TagFilterState.Exclude) }
        waitForList(1)
        assertEquals("no tag of the user's", listOf("Live"), runBlocking { container.tags.tags.first() }.map { it.name })
        assertEquals("not on songs", setOf(live), runBlocking { container.tags.songIdsByAnyTag.first() }.keys)

        waitFor("included") { artist("罗大佑")?.state == TagFilterState.Include }
        // Tapped round: it stays listed, neutral, so that it can be taken back.
        playing.cycle(artist("罗大佑")!!)
        waitFor("required") { artist("罗大佑")?.state == TagFilterState.Require }
        playing.longPress(artist("罗大佑")!!)
        waitFor("neutral") { artist("罗大佑")?.state == TagFilterState.Neutral }
        playing.moveArtist("aimer", long = true)
        waitForList(3)

        reopen()
        waitForList(3)
        // Read apart from the list.
        waitFor("the artist") { playing.artists.value.map { it.name } == listOf("aimer") }
    }

    @Test
    fun oneArtistIsStoredOnceAndOnlyWhenItIsUsed() = runBlocking {
        addSongs("Aimer", "ＡＩＭＥＲ", "Key")
        assertEquals(emptyList<Any>(), container.artists.stored.first())
        val id = container.artists.idOf("Aimer")
        assertEquals(id, container.artists.idOf("ａｉｍｅｒ"))
        assertEquals(ArtistIds.FIRST, id)
        assertEquals(mapOf(id to setOf(1L, 2L)), container.artists.songIdsByArtist.first())
        val nobody = container.artists.idOf("Nobody")
        assertEquals(setOf(id, nobody), container.artists.stored.first().map { it.id }.toSet())
        assertEquals(emptySet<Long>(), container.artists.songIdsByArtist.first { nobody in it }[nobody])
        // It is no tag that songs could carry.
        container.tags.setTagOnSong(3, id, attached = true)
        assertNull(container.tags.songIdsByAnyTag.first()[id])
    }

    private fun stored() = runBlocking { container.artists.stored.first() }
    private fun namesOf(name: String) = stored().single { it.name == name }.names

    @Test
    fun namesArePutUnderAnArtistAndTakenOutAgain() {
        addSongs("罗大佑", "Lo Ta-You/张艾嘉", "Luo Da You", "罗大佑/Lo Ta-You", "B")
        runBlocking { container.artists.putUnder("罗大佑", listOf("Lo Ta-You", "Ｌo Ta-you", "罗大佑")) }
        assertEquals(listOf("罗大佑", "Lo Ta-You"), namesOf("罗大佑"))
        val id = stored().single().id
        assertEquals("each song once", setOf(1L, 2L, 4L), runBlocking { container.artists.songIdsByArtist.first { id in it } }[id])

        // One with names of its own brings them along, and nobody is under two artists.
        runBlocking {
            container.artists.putUnder("Luo Da You", listOf("Da You Luo"))
            container.artists.putUnder("罗大佑", listOf("Luo Da You"))
        }
        assertEquals(setOf("罗大佑", "Lo Ta-You", "Luo Da You", "Da You Luo"), namesOf("罗大佑").toSet())
        assertEquals(1, stored().size)

        // What the artist is shown as can't be taken out, only changed.
        runBlocking {
            container.artists.takeOut("罗大佑")
            container.artists.showAs("Luo Da You")
            container.artists.takeOut("罗大佑")
            container.artists.takeOut("da you luo")
        }
        assertEquals(setOf("Lo Ta-You", "Luo Da You"), namesOf("Luo Da You").toSet())

        // It is kept without a filter or a rule, as long as it has several names.
        reopen()
        assertEquals(setOf("Lo Ta-You", "Luo Da You"), namesOf("Luo Da You").toSet())
        waitFor("shown") { container.shownArtists.value.nameOf("lo ta-you") == "Luo Da You" }
        runBlocking { container.artists.takeOut("Lo Ta-You") }
        waitFor("shown as in the file") { container.shownArtists.value.isPlain }
        reopen()
        assertEquals(emptyList<Any>(), stored())
    }

    @Test
    fun rulesAndTheFilterFollowWithTheParentsState() {
        addSongs("罗大佑", "Lo Ta-You", "Luo Da You", "B")
        val parent = runBlocking { container.artists.idOf("罗大佑") }
        val alias = runBlocking { container.artists.idOf("Lo Ta-You") }
        presets.create("Both", mapOf(parent to TagFilterState.Require, alias to TagFilterState.Exclude)) {}
        presets.create("Alias", mapOf(alias to TagFilterState.Exclude)) {}
        presets.create("Gone", mapOf(alias to TagFilterState.Include)) {}
        waitFor("the presets") { presets.presets.value.size == 3 }
        playing.moveArtist("Lo Ta-You", long = false)
        waitForList(2)
        val gone = runBlocking { container.presets.delete(presets.presets.value.single { it.name == "Gone" }.id)!! }

        runBlocking { container.artists.putUnder("罗大佑", listOf("Lo Ta-You", "Luo Da You")) }
        waitForList(1, 2, 3)
        fun rule(name: String) = presets.presets.value.single { it.name == name }.rule
        waitFor("the rules") { rule("Alias") == mapOf(parent to TagFilterState.Exclude) }
        assertEquals(mapOf(parent to TagFilterState.Require), rule("Both"))
        // Whatever still has the old id can't bring it back, nor does another artist get it.
        runBlocking {
            container.tags.setFilterState(alias, TagFilterState.Exclude)
            assertEquals(parent, container.artists.idOf("Lo Ta-You"))
            assertEquals(alias - 1, container.artists.idOf("C"))
            assertEquals(true, container.presets.restore(gone))
        }
        assertEquals(listOf(parent), runBlocking { container.database.tagDao().getActiveFilterStates() }.map { it.id })
        waitFor("back with the parent") { presets.presets.value.any { it.name == "Gone" && it.rule == mapOf(parent to TagFilterState.Include) } }
    }

    @Test
    fun aDeletedPresetWithBothComesBackWithTheParentsState() = runBlocking {
        // Whichever of them was stored first: the rule's order goes by that.
        for ((parent, alias, first) in listOf(Triple("罗大佑", "Lo Ta-You", "罗大佑"), Triple("Zed", "Alias", "Alias"))) {
            container.artists.idOf(first)
            val rule = mapOf(
                container.artists.idOf(parent) to TagFilterState.Require,
                container.artists.idOf(alias) to TagFilterState.Exclude,
            )
            val id = (container.presets.create(parent, rule) as PresetResult.Created).id
            val deleted = container.presets.delete(id)!!
            container.artists.putUnder(parent, listOf(alias))
            assertEquals(true, container.presets.restore(deleted))
            val back = container.presets.presets.first().single { it.name == parent }
            assertEquals(mapOf(container.artists.idOf(parent) to TagFilterState.Require), back.rule)
        }
    }

    @Test
    fun aReplacedFilterComesBackWithTheParentInPlaceOfItsNames() = runBlocking {
        addSongs("罗大佑", "Lo Ta-You", "B")
        val alias = container.artists.idOf("Lo Ta-You")
        val other = container.artists.idOf("B")
        container.tags.setFilterState(alias, TagFilterState.Exclude)
        container.tags.setFilterState(other, TagFilterState.Include)
        val previous = container.tags.setFilter(emptyMap())
        container.artists.putUnder("罗大佑", listOf("Lo Ta-You"))
        val parent = container.artists.idOf("罗大佑")
        suspend fun filter() = container.database.tagDao().getActiveFilterStates().associate { it.id to TagFilterState.fromCode(it.filterState) }

        container.tags.restoreFilterStates(previous)
        assertEquals(mapOf(parent to TagFilterState.Exclude, other to TagFilterState.Include), filter())
        // The parent's own state counts, whatever order they come in.
        container.tags.restoreFilterStates(mapOf(parent to TagFilterState.Require, alias to TagFilterState.Exclude))
        assertEquals(mapOf(parent to TagFilterState.Require), filter())
    }

    private suspend fun filter() =
        container.database.tagDao().getActiveFilterStates().associate { it.id to TagFilterState.fromCode(it.filterState) }

    private suspend fun rules() = container.presets.presets.first().associate { it.name to it.rule }

    private suspend fun createPreset(name: String, rule: Map<Long, TagFilterState>) =
        (container.presets.create(name, rule) as PresetResult.Created).id

    @Test
    fun undoingAMergeBringsBackNamesAndStates() = runBlocking {
        val artists = container.artists
        val miku = artists.idOf("初音ミク")
        artists.putUnder("Luo", listOf("Lo", "Da You"))
        artists.showAs("Lo")
        val luo = artists.idOf("Luo")
        val tag = container.tags.addTag("Live").let { container.database.tagDao().getIdByName("Live")!! }
        createPreset("Both", mapOf(miku to TagFilterState.Require, luo to TagFilterState.Exclude, tag to TagFilterState.Include))
        createPreset("Other", mapOf(luo to TagFilterState.Exclude))
        container.tags.setFilterState(luo, TagFilterState.Exclude)
        container.tags.setFilterState(tag, TagFilterState.Include)
        val before = Triple(stored(), filter(), rules())

        // One that nothing is known of yet takes in both, and one more.
        val merged = artists.putUnder("初音未来", listOf("初音ミク", "Lo", "Miku", "初音未来"))!!
        val parent = stored().single()
        assertEquals("初音未来", parent.name)
        assertEquals(setOf("初音未来", "初音ミク", "Luo", "Lo", "Da You", "Miku"), parent.names.toSet())
        assertEquals(mapOf(parent.id to TagFilterState.Exclude, tag to TagFilterState.Include), filter())
        assertNull("nothing left to do", artists.putUnder("初音未来", listOf("Lo", "Miku")))

        assertEquals(true, artists.takeApart(merged))
        assertEquals(before, Triple(stored(), filter(), rules()))
        assertEquals("once only", false, artists.takeApart(merged))
        // The parent's id isn't given to anyone else.
        assertEquals(parent.id - 1, artists.idOf("New"))
    }

    @Test
    fun undoingAMergeLeavesWhatWasChangedSince() = runBlocking {
        val artists = container.artists
        val (a, b) = artists.idOf("A") to artists.idOf("B")
        val kept = createPreset("Kept", mapOf(b to TagFilterState.Exclude))
        val changed = createPreset("Changed", mapOf(b to TagFilterState.Exclude))
        val gone = createPreset("Gone", mapOf(b to TagFilterState.Include))
        container.tags.setFilterState(b, TagFilterState.Include)

        val merged = artists.putUnder("A", listOf("B", "C"))!!
        container.presets.setTagState(changed, a, TagFilterState.Require)
        val deleted = container.presets.delete(gone)!!
        container.tags.setFilterState(a, TagFilterState.Require)
        artists.showAs("C")
        assertEquals(true, artists.takeApart(merged))
        assertEquals(listOf("A" to listOf("A"), "B" to listOf("B")), stored().map { it.name to it.names })
        assertEquals(mapOf(a to TagFilterState.Require), filter())
        assertEquals(mapOf("Kept" to mapOf(b to TagFilterState.Exclude), "Changed" to mapOf(a to TagFilterState.Require)), rules())
        assertEquals(kept, container.presets.presets.first().single { it.name == "Kept" }.id)
        assertEquals(true, container.presets.restore(deleted))
        assertEquals("deleted while they were one", mapOf(a to TagFilterState.Include), rules()["Gone"])

        // Together with others since, or not all together any more: that counts.
        val first = artists.putUnder("A", listOf("B"))!!
        val second = artists.putUnder("D", listOf("A"))!!
        assertEquals(false, artists.takeApart(first))
        assertEquals(setOf("A", "B", "D"), stored().single().names.toSet())
        assertEquals("the later one first", listOf(true, true), listOf(artists.takeApart(second), artists.takeApart(first)))
        assertEquals(setOf("A", "B"), stored().map { it.name }.toSet())
        val third = artists.putUnder("A", listOf("B"))!!
        artists.takeOut("B")
        assertEquals(false, artists.takeApart(third))
        assertEquals(listOf("A"), stored().single().names)
    }

    @Test
    fun whatStillKnowsAnUndoneMergeFindsTheSameArtist() = runBlocking {
        val artists = container.artists
        val alias = artists.idOf("B")
        container.tags.setFilterState(alias, TagFilterState.Exclude)
        val merged = artists.putUnder("A", listOf("B"))!!
        val parent = artists.idOf("A")
        // The filter with the parent is replaced, and comes back after the merge is undone.
        val replaced = container.tags.setFilter(emptyMap())
        assertEquals(mapOf(parent to TagFilterState.Exclude), replaced)
        assertEquals(true, artists.takeApart(merged))
        assertEquals(emptyMap<Long, TagFilterState>(), filter())
        assertEquals(listOf("B"), stored().map { it.name })
        container.tags.restoreFilterStates(replaced)
        assertEquals(mapOf(artists.idOf("A") to TagFilterState.Exclude), filter())
        assertEquals(alias, artists.idOf("B"))
    }

    @Test
    fun aPresetKeepsAnArtistWhoseSongsAreGoneOrWhoIsSplitOtherwise() {
        addSongs("罗大佑", "接个吻，开一枪", "Aimer")
        val id = runBlocking { container.artists.idOf("开一枪") }
        presets.create("Kiss", mapOf(id to TagFilterState.Include)) {}
        fun card() = presets.presets.value.singleOrNull()
        waitFor("its song") { card()?.songs?.map { it.id } == listOf(2L) }

        val text = "接个吻，开一枪"
        writeSettings { container.settings.updateArtistNames { ArtistNames(listOf(ArtistSplit(text, listOf(text)))) } }
        waitFor("no song") { card()?.songs?.isEmpty() == true }
        assertEquals(listOf("开一枪"), card()!!.ruleTags.map { it.name })
        reopen()
        waitFor("still there") { presets.loaded.value != null && card()?.ruleTags?.map { it.name } == listOf("开一枪") }
        writeSettings { container.settings.updateArtistNames { ArtistNames.Automatic } }
        waitFor("the song is back") { card()?.songs?.map { it.id } == listOf(2L) }

        presets.cycle(card()!!.id, card()!!.ruleTags.single().copy(state = TagFilterState.Exclude))
        waitFor("taken out") { card()?.rule?.isEmpty() == true }
        // In use by nothing now, it goes the next time the app is opened.
        reopen()
        waitFor("gone") { presets.loaded.value != null }
        assertEquals(emptyList<Any>(), runBlocking { container.artists.stored.first() })
        assertEquals(AppTag.entries.size, runBlocking { container.tags.appTagStates.first() }.size)
    }
}
