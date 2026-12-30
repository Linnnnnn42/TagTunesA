package io.github.linnnnnn42.tagtunesa.ui

import android.app.Application
import android.os.Bundle
import android.os.Looper
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.ArtistOrder
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.writeSettings
import io.github.linnnnnn42.tagtunesa.domain.NotSameArtists
import io.github.linnnnnn42.tagtunesa.domain.TagFilterState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The list of all artists: its two orders, its search, and how it knows which of them a filter has. */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class ArtistsViewModelTest {
    private val container = AppContainer(ApplicationProvider.getApplicationContext<Application>())
    private val savedState = SavedStateHandle()
    private val viewModel = ArtistsViewModel(container, savedState)

    @After
    fun tearDown() {
        writeSettings { container.settings.setArtistOrder(ArtistOrder.SongCount) }
        viewModel.viewModelScope.cancel()
        container.appScope.cancel()
        container.database.close()
    }

    private fun waitFor(what: String, done: () -> Boolean) {
        val end = System.nanoTime() + 15_000_000_000L
        while (!done()) {
            check(System.nanoTime() < end) { "Not done in time: $what" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
    }

    private fun look(vararg artists: String) {
        runBlocking {
            container.database.songDao().upsert(
                artists.mapIndexed { i, artist ->
                    Song(id = i + 1L, uri = "content://$i", title = "Song $i", artist = artist, path = "/m/$i.mp3", inMusicDir = true)
                },
            )
        }
        viewModel.viewModelScope.launch { viewModel.rows.collect {} }
        viewModel.viewModelScope.launch { viewModel.storedIds.collect {} }
        waitFor("the artists") { viewModel.rows.value?.list?.isNotEmpty() == true }
    }

    private fun names() = viewModel.rows.value!!.list.map { it.name }

    @Test
    fun `those with the most songs come first, or A to Z with Chinese names by pinyin`() {
        look("罗大佑", "罗大佑", "罗大佑", "Zard", "Zard", "陈奕迅", "Beyond", "1975")
        assertEquals(ArtistOrder.SongCount, viewModel.rows.value!!.order)
        // As many songs: by name.
        assertEquals(listOf("罗大佑", "Zard", "1975", "Beyond", "陈奕迅"), names())

        viewModel.setOrder(ArtistOrder.Name)
        waitFor("the other order") { viewModel.rows.value?.order == ArtistOrder.Name }
        assertEquals(listOf("1975", "Beyond", "陈奕迅", "罗大佑", "Zard"), names())
        assertEquals(listOf("#", "B", "C", "L", "Z"), viewModel.rows.value!!.list.map { it.letter })
    }

    @Test
    fun `a search finds a name however it is written`() {
        look("Lo Ta-You", "ＡＢＣ", "Zard")
        val rows = viewModel.rows.value!!
        assertEquals(listOf("Lo Ta-You"), rows.find("ta you").map { it.name })
        assertEquals(listOf("ＡＢＣ"), rows.find(" abc ").map { it.name })
        assertTrue(rows.find("nobody").isEmpty())
        assertEquals(3, rows.find("  ").size)
    }

    @Test
    fun `an artist with several names is there once, and is found by each of them`() {
        look("罗大佑", "罗大佑", "Lo Ta-You", "罗大佑/Lo Ta-You", "Luo Da You (罗大佑)", "Zard", "Zard", "Beyond")
        viewModel.viewModelScope.launch { viewModel.count.collect {} }
        fun row(name: String) = viewModel.rows.value!!.list.single { it.name == name }
        waitFor("the count") { viewModel.count.value == 5 }
        assertEquals(
            "only what may be the same",
            listOf("Luo Da You (罗大佑)"),
            runBlocking { viewModel.likelySame(row("罗大佑"), viewModel.rows.value!!) }.map { it.name },
        )

        viewModel.putUnder(row("罗大佑"), listOf(row("Lo Ta-You"), row("Luo Da You (罗大佑)")))
        waitFor("all as one") { viewModel.count.value == 3 && names() == listOf("罗大佑", "Zard", "Beyond") }
        val luo = row("罗大佑")
        assertEquals("a song with two of the names counts once", 5, luo.songCount)
        assertEquals(listOf("罗大佑" to 3, "Lo Ta-You" to 2, "Luo Da You (罗大佑)" to 1), luo.names.map { it.name to it.songCount })
        val rows = viewModel.rows.value!!
        assertEquals(listOf(luo), rows.find("ta you"))
        assertEquals("Lo Ta-You", luo.aliasFoundBy("ta you"))
        assertEquals(null, luo.aliasFoundBy("罗大佑"))
        assertTrue(runBlocking { viewModel.likelySame(luo, rows) }.isEmpty())

        viewModel.showAs(luo.aliases.first())
        waitFor("the other name") { names() == listOf("Lo Ta-You", "Zard", "Beyond") }
        assertEquals("L", row("Lo Ta-You").letter)
        assertTrue("whoever had it open finds it again", row("Lo Ta-You").hasKey(luo.key))
        viewModel.takeOut(row("Lo Ta-You").names.single { it.name == "罗大佑" })
        waitFor("two artists") { viewModel.count.value == 4 && viewModel.rows.value!!.list.any { it.name == "罗大佑" && it.songCount == 3 } }
        assertEquals(listOf("Luo Da You (罗大佑)"), row("Lo Ta-You").aliases.map { it.name })
    }

    private val events = mutableListOf<LikelyEvent>()

    private fun lookAtLikely(vararg artists: String) {
        look(*artists)
        viewModel.viewModelScope.launch { viewModel.likely.collect {} }
        viewModel.viewModelScope.launch { viewModel.likelyEvents.collect { events += it } }
        waitFor("the groups") { viewModel.likely.value != null }
    }

    private fun groups() = viewModel.likely.value!!.groups.map { group -> group.artists.map { it.name } }
    private fun ignored() = viewModel.likely.value!!.ignored.map { group -> group.artists.map { it.name } }
    private fun group(name: String) = viewModel.likely.value!!.groups.single { group -> group.artists.any { it.name == name } }
    private fun LikelyGroup.artist(name: String) = artists.single { it.name == name }
    private fun shown(group: LikelyGroup) = viewModel.likelyChoices.value.shownOf(group)?.name

    private val miku = arrayOf("初音ミク", "初音未来", "初音未来", "初音未来 (初音ミク)", "罗大佑", "罗大佑（Lo Ta-You）", "B")

    @Test
    fun `the name with the most songs is shown, unless there is one of an artist with other names, or another is chosen`() {
        lookAtLikely(*miku)
        assertEquals("most songs first", listOf(listOf("初音未来", "初音ミク", "初音未来 (初音ミク)"), listOf("罗大佑", "罗大佑（Lo Ta-You）")), groups())
        val group = group("初音ミク")
        assertEquals("初音未来", shown(group))
        assertTrue("all ticked", group.artists.all(viewModel.likelyChoices.value::isTicked))
        viewModel.tickLikely(group.artist("初音未来"), false)
        assertEquals("one that isn't put with them can't be shown", "初音ミク", shown(group))
        viewModel.showLikely(group, group.artist("初音未来 (初音ミク)"))
        assertEquals("初音未来 (初音ミク)", shown(group))
        viewModel.showLikely(group, group.artist("初音未来"))
        assertEquals("初音未来", shown(group))
        assertTrue("and so it is ticked", viewModel.likelyChoices.value.isTicked(group.artist("初音未来")))

        viewModel.putUnder(group.artist("初音ミク"), listOf(viewModel.rows.value!!.list.single { it.name == "B" }))
        waitFor("the artist with two names") { groups().firstOrNull() == listOf("初音ミク", "初音未来", "初音未来 (初音ミク)") }
        assertEquals("chosen before", "初音未来", shown(group("初音ミク")))
        assertEquals("初音ミク", LikelyChoices().shownOf(group("初音ミク"))?.name)
    }

    @Test
    fun `what was chosen outlives the process, until the groups are opened anew`() {
        lookAtLikely(*miku)
        val group = group("初音ミク")
        viewModel.tickLikely(group.artist("初音ミク"), false)
        viewModel.showLikely(group, group.artist("初音未来 (初音ミク)"))
        // What goes into a file and comes out of it.
        val saved = Bundle(savedState.savedStateProvider().saveState())
        val later = ArtistsViewModel(container, SavedStateHandle.createHandle(saved, null))
        assertEquals(viewModel.likelyChoices.value, later.likelyChoices.value)
        assertEquals(listOf("初音未来", "初音未来 (初音ミク)"), later.likelyChoices.value.tickedOf(group).map { it.name })
        assertEquals("初音未来 (初音ミク)", later.likelyChoices.value.shownOf(group)?.name)

        later.openLikely()
        assertEquals(LikelyChoices(), later.likelyChoices.value)
        later.viewModelScope.cancel()
    }

    @Test
    fun `the ticked names are put together, and undone as they were`() {
        lookAtLikely(*miku)
        val group = group("初音ミク")
        viewModel.showLikely(group, group.artist("初音未来 (初音ミク)"))
        // Twice, as with a double tap.
        viewModel.mergeLikely(group)
        viewModel.mergeLikely(group)
        viewModel.mergeLikely(group("罗大佑"))
        waitFor("together") { groups().isEmpty() && events.size == 2 }
        assertEquals(listOf("初音未来 (初音ミク)", "罗大佑"), events.map { (it as LikelyEvent.Merged).name })
        assertTrue("nothing is ignored when all are ticked", events.none { (it as LikelyEvent.Merged).ignoresRest })
        assertEquals(emptySet<Any>(), marks())

        val (first, second) = events.toList()
        viewModel.undoLikely(first)
        waitFor("undone") { groups() == listOf(listOf("初音未来", "初音ミク", "初音未来 (初音ミク)")) }
        viewModel.undoLikely(second)
        waitFor("both undone") { groups().size == 2 }
        assertEquals(emptyList<Any>(), runBlocking { container.artists.stored.first() })
        viewModel.undoLikely(second)
        waitFor("nothing to undo any more") { events.last() == LikelyEvent.UndoFailed }
    }

    private fun marks() = writeSettings { container.settings.notSameArtists.first() }

    @Test
    fun `what isn't ticked is ignored with the merge, and comes back with the undo or a new name`() {
        try {
            // Said of two of them before, which hides neither the three nor what is left after the merge.
            val before = setOf(NotSameArtists(setOf("初音未来", "初音未来 (初音ミク)")))
            writeSettings { container.settings.updateNotSameArtists { before } }
            lookAtLikely(*miku)
            val all = groups()
            // Whether the merged artist is ever offered with the name left out.
            var flashed = false
            viewModel.viewModelScope.launch(Dispatchers.Unconfined) {
                viewModel.likely.collect { now -> if (now!!.groups.any { group -> group.artists.any { it.names.size > 1 } }) flashed = true }
            }
            val group = group("初音ミク")
            viewModel.tickLikely(group.artist("初音ミク"), false)
            viewModel.showLikely(group, group.artist("初音未来 (初音ミク)"))
            viewModel.mergeLikely(group)
            viewModel.mergeLikely(group)
            val rest = listOf(listOf("初音未来 (初音ミク)", "初音ミク"))
            waitFor("merged, and the rest ignored") { ignored() == rest && groups() == all.drop(1) }
            waitFor("told") { events.size == 1 }
            assertTrue((events.single() as LikelyEvent.Merged).ignoresRest)
            assertEquals(setOf("初音未来 (初音ミク)", "初音未来"), viewModel.likely.value!!.ignored.single().artists.first().allNames.toSet())

            viewModel.undoLikely(events.single())
            waitFor("both undone") { groups() == all && ignored().isEmpty() }
            assertEquals("what was said before too", before, marks())
            assertEquals(1, events.size)
            assertTrue("nothing shows for a moment", !flashed)

            // They are together already when the merge of an old group comes: nothing is left behind.
            viewModel.putUnder(group.artist("初音未来 (初音ミク)"), listOf(group.artist("初音未来")))
            waitFor("put together elsewhere") { groups().firstOrNull() == rest.single() }
            viewModel.mergeLikely(group)
            viewModel.ignoreLikely(group("罗大佑"))
            waitFor("the next one") { events.size == 2 }
            assertEquals(before + NotSameArtists(setOf("罗大佑", "罗大佑（Lo Ta-You）")), marks())
            viewModel.takeOut(group("初音ミク").artists.first().names.single { it.name == "初音未来" })
            waitFor("as at first") { groups() == all.take(1) }

            // The merge can't be undone any more: what is ignored stays so.
            viewModel.mergeLikely(group)
            waitFor("merged again") { events.size == 3 && rest.single() in ignored() }
            viewModel.putUnder(viewModel.likely.value!!.ignored.flatMap { it.artists }.first { it.names.size > 1 }, listOf(viewModel.rows.value!!.list.single { it.name == "B" }))
            waitFor("a third name") { viewModel.likely.value!!.ignored.any { group -> group.artists.any { it.names.size == 3 } } }
            viewModel.undoLikely(events.last())
            waitFor("not undone") { events.last() == LikelyEvent.UndoFailed }
            assertEquals(2, marks().size)

            fun restNow() = viewModel.likely.value!!.ignored.single { group -> group.artists.any { it.name == "初音ミク" } }
            viewModel.bringBackLikely(restNow())
            waitFor("brought back") { groups() == rest }
            assertTrue("still not ticked", !viewModel.likelyChoices.value.isTicked(group("初音ミク").artist("初音ミク")))
            viewModel.ignoreLikely(group("初音ミク"))
            waitFor("ignored") { groups().isEmpty() }
            runBlocking {
                container.database.songDao().upsert(
                    listOf(Song(id = 99, uri = "content://99", title = "New", artist = "初音ミク (初音未来)", path = "/m/99.mp3", inMusicDir = true)),
                )
            }
            waitFor("a new name") { groups().singleOrNull()?.toSet() == rest.single().toSet() + "初音ミク (初音未来)" }
        } finally {
            writeSettings { container.settings.updateNotSameArtists { emptySet() } }
        }
    }

    @Test
    fun `an ignored group stays away until a new name is in it`() {
        try {
            lookAtLikely(*miku)
            viewModel.ignoreLikely(group("罗大佑"))
            waitFor("ignored") { groups().size == 1 && ignored() == listOf(listOf("罗大佑", "罗大佑（Lo Ta-You）")) && events.size == 1 }
            viewModel.undoLikely(events.single())
            waitFor("back") { groups().size == 2 && ignored().isEmpty() }
            assertEquals(emptySet<Any>(), writeSettings { container.settings.notSameArtists.first() })

            viewModel.ignoreLikely(group("罗大佑"))
            waitFor("ignored again") { ignored().size == 1 && events.size == 2 }
            writeSettings { container.settings.resetToDefaults() }
            // One of them has another name now, and then there is somebody new.
            viewModel.putUnder(viewModel.likely.value!!.ignored.single().artists.first(), listOf(viewModel.rows.value!!.list.single { it.name == "B" }))
            waitFor("the other name") { viewModel.likely.value!!.ignored.singleOrNull()?.artists?.any { it.names.size == 2 } == true }
            runBlocking {
                container.database.songDao().upsert(
                    listOf(Song(id = 99, uri = "content://99", title = "New", artist = "Lo Ta-You", path = "/m/99.mp3", inMusicDir = true)),
                )
            }
            waitFor("the group with the new name") { ignored().isEmpty() && groups().any { it.size == 3 && "Lo Ta-You" in it } }

            // Said of all three; an undo leaves what was said before.
            viewModel.ignoreLikely(group("Lo Ta-You"))
            waitFor("all three") { ignored().singleOrNull()?.size == 3 && events.size == 3 }
            viewModel.undoLikely(events.last())
            waitFor("as before") { ignored().isEmpty() }
            assertEquals(1, writeSettings { container.settings.notSameArtists.first() }.size)
            viewModel.ignoreLikely(group("Lo Ta-You"))
            waitFor("ignored once more") { ignored().size == 1 }
            viewModel.bringBackLikely(viewModel.likely.value!!.ignored.single())
            waitFor("brought back") { ignored().isEmpty() && groups().size == 2 }
        } finally {
            writeSettings { container.settings.updateNotSameArtists { emptySet() } }
        }
    }

    @Test
    fun `an artist in the filter is known by its row, and moves on with each tap there`() {
        look("Zard", "Beyond")
        val playing = PlayingViewModel(container, container.library.songs)
        val row = viewModel.rows.value!!.list.first { it.name == "Zard" }
        fun state() = viewModel.storedIds.value[row.key]?.let { playing.states.value[it] } ?: TagFilterState.Neutral
        try {
            listOf(
                false to TagFilterState.Include,
                false to TagFilterState.Require,
                false to TagFilterState.Exclude,
                false to TagFilterState.Neutral,
                true to TagFilterState.Require,
                true to TagFilterState.Neutral,
            ).forEach { (long, expected) ->
                assertTrue(state() != expected)
                playing.moveArtist(row.name, long)
                waitFor("$expected") { state() == expected }
            }
        } finally {
            playing.viewModelScope.cancel()
        }
    }
}
