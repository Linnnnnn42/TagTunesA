package io.github.linnnnnn42.tagtunesa.plugins

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.data.backup.BackupPlugin
import io.github.linnnnnn42.tagtunesa.data.backup.BackupPluginSource
import io.github.linnnnnn42.tagtunesa.data.backup.BackupPlugins
import io.github.linnnnnn42.tagtunesa.data.backup.PluginPreview
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.InetAddress
import java.nio.file.Files
import java.util.concurrent.ConcurrentHashMap

/**
 * Adding, syncing, updating and deleting, with a server in this test and real files. The engine here
 * only takes a plugin's code for what the plugin says about itself.
 */
@RunWith(AndroidJUnit4::class)
class PluginManagerTest {
    private class InfoEngine : PluginEngine {
        /** Loading waits for this. */
        @Volatile
        var gate: CompletableDeferred<Unit>? = null

        @Volatile
        var last: PluginScript? = null

        override suspend fun load(script: PluginScript): String {
            gate?.await()
            last = script
            check("bug" != script.source)
            if ("fail" in script.source) throw PluginException(PluginException.Kind.NotLoaded, "SyntaxError")
            return script.source
        }

        override suspend fun call(script: PluginScript, method: PluginMethod, arguments: String, timeoutMs: Long) = "null"
        override fun unload(id: String) = Unit
        override fun close() = Unit
    }

    private val directory = Files.createTempDirectory("plugins").toFile()
    private val server = MockWebServer()
    private val files = ConcurrentHashMap<String, String>()

    @Volatile
    private var onRequest: (String) -> Unit = {}
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val store = PluginStore(File(directory, "data")) { it() }
    private val engine = InfoEngine()
    private val plugins = manager()

    private fun manager(): PluginManager {
        val network = PluginNetwork("Test", store::contacted, httpsOnly = { false }, isAllowed = { true })
        return PluginManager(scope, PluginLibrary(directory), engine, network, store, httpsOnly = { false })
    }

    @Before
    fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                onRequest(request.url.encodedPath)
                return files[request.url.encodedPath]?.let { MockResponse(body = it) } ?: MockResponse(code = 404)
            }
        }
        server.start(InetAddress.getByName("127.0.0.1"), 0)
    }

    @After
    fun close() {
        scope.cancel()
        server.close()
        directory.deleteRecursively()
    }

    private fun url(path: String) = server.url(path).toString()

    private fun code(platform: String, version: String, more: String = "") = """{"platform":"$platform","version":"$version"$more}"""

    private fun list(vararg entries: Triple<String, String, String>) = entries.joinToString(",", """{"plugins":[""", "]}") { (name, path, version) ->
        """{"name":"$name","url":"${url(path)}","version":"$version"}"""
    }

    private suspend inline fun <reified T : PluginWork> next(): T = withTimeout(20_000) { plugins.work.first { it is T } as T }

    private suspend inline fun <reified T : PluginResult> result(): T = (next<PluginWork.Done>().result as T).also { plugins.dismiss() }

    private suspend fun state(condition: (PluginsState) -> Boolean): PluginsState =
        withTimeout(20_000) { plugins.state.first { it != null && condition(it) }!! }

    private suspend fun add(path: String): InstalledPlugin {
        plugins.addFromLink(url(path))
        val asked = next<PluginWork.ConfirmPlugin>()
        plugins.confirm()
        result<PluginResult.Added>()
        return state { true }.ofPlatform(asked.info.platform)!!
    }

    private suspend fun source(path: String) {
        plugins.saveSource("", url(path))
        state { state -> state.sources.any { it.url == url(path) } }
    }

    private suspend fun sync(choose: (List<PluginOffer>) -> List<PluginOffer> = { all -> all.filter { it.isTicked } }): PluginResult.Summary {
        plugins.sync()
        val found = next<PluginWork.ChooseOffers>()
        plugins.install(choose(found.offers).map { it.listed.url }.toSet())
        return result()
    }

    @Test
    fun thereIsOnePluginPerPlatformAndReplacingKeepsWhatIsItsOwn() = runBlocking {
        files["/a.js"] = code("A", "2.0")
        files["/other.js"] = code("A", "1.0")
        val first = add("/a.js")
        plugins.setVariable(first.id, "key", "secret")
        store.store(first.id, "kept", "yes")
        state { it.plugin(first.id)!!.variables.isNotEmpty() }

        plugins.addFromLink(url("/other.js"))
        assertEquals(first.id, next<PluginWork.ConfirmPlugin>().replaced?.id)
        plugins.dismiss()
        assertEquals("nothing is replaced unasked", "2.0", state { true }.plugins.single().info.version)

        val second = add("/other.js")
        assertEquals("by hand it may be an older one", "1.0", second.info.version)
        assertEquals(first.id, second.id)
        assertEquals(mapOf("key" to "secret"), second.variables)
        assertEquals(mapOf("kept" to "yes"), store.stored(second.id))
        assertEquals(listOf(url("/other.js")), second.links)
        assertEquals(1, File(directory, "code").list()?.size)
        assertFalse("secret" in File(directory, "plugins.json").readText())
        assertEquals("another start reads the same", state { true }, PluginLibrary(directory).current())
    }

    @Test
    fun aLinkToAListIsOfferedAsASource() = runBlocking {
        files["/list.json"] = list(Triple("A", "/a.js", "1.0"), Triple("B", "/b.js", "1.0"))
        plugins.addFromLink(url("/list.json"))
        assertEquals(2, next<PluginWork.ConfirmSource>().count)
        plugins.confirm()
        result<PluginResult.SourceAdded>()
        assertEquals(url("/list.json"), state { true }.sources.single().url)
        assertEquals(PluginManager.SourceProblem.Known, plugins.sourceProblem(url("/list.json")))
        assertNull("itself, while it's edited", plugins.sourceProblem(url("/list.json"), edited = url("/list.json")))
        assertEquals(PluginManager.SourceProblem.BadLink, plugins.sourceProblem("ftp://a.example"))

        plugins.addFromLink(url("/list.json"))
        assertEquals(PluginFailure.KnownSource, result<PluginResult.Failed>().problem.failure)
    }

    @Test
    fun whatCannotBeAddedSaysWhy() = runBlocking {
        files["/page"] = "\n<!DOCTYPE html><html></html>"
        files["/odd.js"] = "fail"
        suspend fun failure(link: String): PluginProblem {
            plugins.addFromLink(link)
            return result<PluginResult.Failed>().problem
        }
        assertEquals(PluginFailure.BadLink, failure("ftp://a.example/x").failure)
        assertEquals(PluginFailure.WebPage, failure(url("/page")).failure)
        assertEquals(PluginFailure.NotPlugin, failure(url("/odd.js")).failure)
        assertEquals(PluginFailure.ServerError to 404, failure(url("/none")).let { it.failure to it.status })
        plugins.addFromFile("x.js") { null }
        assertEquals(PluginFailure.Unreadable, result<PluginResult.Failed>().problem.failure)
        plugins.addFromFile("x.js") { ByteArray(3 shl 20).inputStream() }
        assertEquals(PluginFailure.TooLarge, result<PluginResult.Failed>().problem.failure)
        assertEquals(emptyList<InstalledPlugin>(), state { true }.plugins)
        assertEquals("nothing of a try is kept", emptyList<String>(), File(directory, "data").list().orEmpty().toList())
    }

    @Test
    fun aSyncRemembersWhatWasLeftOutAndGoesOnPastFailures() = runBlocking {
        files["/list.json"] = list(
            Triple("A", "/a.js", "1.0"), Triple("B", "/b.js", "1.0"), Triple("C", "/c.js", "1.0"), Triple("Gone", "/gone.js", "1.0"),
        )
        listOf("A", "B", "C").forEach { files["/${it.lowercase()}.js"] = code(it, "1.0") }
        source("/broken.json")
        source("/list.json")

        plugins.sync()
        assertEquals(listOf(server.hostName), next<PluginWork.ChooseOffers>().problems.map { it.name })
        plugins.dismiss()
        assertEquals("nothing is remembered of a sync that was cancelled", emptySet<String>(), state { true }.leftOut)

        val first = sync { offers -> offers.filter { it.isTicked && it.listed.name != "B" } }
        assertEquals(listOf("A", "C"), first.added)
        assertEquals(listOf(server.hostName, "Gone"), first.problems.map { it.name })

        plugins.delete(state { true }.ofPlatform("C")!!.id)
        state { it.ofPlatform("C") == null }
        plugins.sync()
        assertEquals(
            listOf("B" to false, "C" to false, "Gone" to true),
            next<PluginWork.ChooseOffers>().offers.map { it.listed.name to it.isTicked },
        )
        plugins.install(setOf(url("/b.js")))
        assertEquals(listOf("B"), result<PluginResult.Summary>().added)
    }

    @Test
    fun aListedPluginForAPlatformThatIsThereIsNotPutInItsPlace() = runBlocking {
        files["/mine.js"] = code("A", "1.0")
        files["/list.json"] = list(Triple("Other name", "/a.js", "3.0"))
        files["/a.js"] = code("A", "3.0")
        val mine = add("/mine.js")
        source("/list.json")
        assertEquals(listOf("A"), sync().kept)
        assertEquals("1.0", state { true }.plugin(mine.id)?.info?.version)
        plugins.sync()
        assertEquals("nor offered again", 1, result<PluginResult.Summary>().upToDate)

        // A newer version of the other one is no newer version of this one.
        files["/list.json"] = list(Triple("Other name", "/a.js", "3.1"))
        files["/a.js"] = code("A", "3.1")
        plugins.update()
        assertEquals(PluginResult.Summary(upToDate = 1), result<PluginResult.Summary>())
        plugins.sync()
        val offer = next<PluginWork.ChooseOffers>().offers.single()
        assertNull(offer.installed)
        assertFalse("it was the user's once already to say no", offer.isTicked)
        plugins.install(setOf(offer.listed.url))
        assertEquals(listOf("A"), result<PluginResult.Summary>().kept)
        assertEquals("1.0", state { true }.plugin(mine.id)?.info?.version)
        plugins.sync()
        assertEquals(1, result<PluginResult.Summary>().upToDate)
    }

    @Test
    fun aListThatPromisesMoreThanThereIsOffersItOnce() = runBlocking {
        files["/list.json"] = list(Triple("A", "/a.js", "2.0"), Triple("B", "/b.js", "2.0"))
        files["/a.js"] = code("A", "1.8")
        files["/b.js"] = code("B", "1.9")
        source("/list.json")
        assertEquals(listOf("A", "B"), sync().added)
        plugins.sync()
        assertEquals("after adding", 2, result<PluginResult.Summary>().upToDate)

        files["/list.json"] = list(Triple("A", "/a.js", "2.1"), Triple("B", "/b.js", "2.1"))
        files["/a.js"] = code("A", "1.9")
        files["/b.js"] = code("Other", "2.1")
        val second = sync()
        assertEquals(listOf("A"), second.updated)
        assertEquals(PluginFailure.OtherPlatform, second.problems.single().failure)
        plugins.sync()
        assertEquals("after updating or finding another plugin there", 2, result<PluginResult.Summary>().upToDate)
    }

    @Test
    fun onlyAddressesOfThePluginAreAskedForAnUpdateTheMostPromisingFirst() = runBlocking {
        files["/a.js"] = code("A", "1.0", ""","srcUrl":"${url("/src.js")}"""")
        files["/src.js"] = code("A", "1.0")
        add("/a.js")
        val asked = java.util.concurrent.ConcurrentLinkedQueue<String>()
        onRequest = { asked += it }
        files["/list.json"] = list(
            Triple("A", "/other.js", "9.0"), Triple("A", "/src.js", "1.1"), Triple("Any name", "/a.js", "1.2"),
        )
        files["/other.js"] = code("A", "9.0")
        source("/list.json")
        plugins.update()
        assertEquals("a name alone makes no update", 1, result<PluginResult.Summary>().upToDate)
        assertEquals(listOf("/list.json", "/a.js", "/src.js"), asked.toList())
    }

    @Test
    fun anotherPluginOfTheSameNameOnlyReplacesWhenTicked() = runBlocking {
        files["/mine.js"] = code("A", "1.0")
        files["/other.js"] = code("A", "3.1")
        files["/list.json"] = list(Triple("A", "/other.js", "3.1"))
        val id = add("/mine.js").id
        plugins.setVariable(id, "key", "secret")
        state { it.plugin(id)!!.variables.isNotEmpty() }
        store.store(id, "kept", "yes")
        source("/list.json")

        repeat(2) {
            plugins.sync()
            val offer = next<PluginWork.ChooseOffers>().offers.single()
            assertEquals("A", offer.installed?.platform)
            assertTrue(offer.isReplacing)
            assertFalse("never by itself", offer.isTicked)
            plugins.install(emptySet())
            result<PluginResult.Summary>()
        }
        assertEquals("1.0", state { true }.plugin(id)?.info?.version)

        assertEquals(listOf("A"), sync { it }.updated)
        val replaced = state { true }.plugins.single()
        assertEquals(id to "3.1", replaced.id to replaced.info.version)
        assertEquals("the old one's address goes", listOf(url("/other.js")), replaced.links)
        assertEquals(mapOf("key" to "secret"), replaced.variables)
        assertEquals(mapOf("kept" to "yes"), store.stored(id))

        // From now on it's updated from there, and no more from where the old one was.
        files["/mine.js"] = code("A", "5.0")
        files["/other.js"] = code("A", "3.2")
        files["/list.json"] = list(Triple("A", "/other.js", "3.2"), Triple("A", "/mine.js", "5.0"))
        plugins.sync()
        val offer = next<PluginWork.ChooseOffers>().offers.single()
        assertEquals("the update wins", Triple(url("/other.js"), false, true), Triple(offer.listed.url, offer.isReplacing, offer.isTicked))
        plugins.dismiss()
        plugins.update()
        assertEquals(listOf("A"), result<PluginResult.Summary>().updated)
        assertEquals("3.2", state { true }.plugin(id)?.info?.version)
    }

    @Test
    fun aReplacementThatIsNoNewerAfterAllIsNotPutIn() = runBlocking {
        files["/mine.js"] = code("A", "2.0")
        files["/other.js"] = code("A", "1.0")
        files["/list.json"] = list(Triple("A", "/other.js", "3.0"))
        val mine = add("/mine.js")
        source("/list.json")
        assertEquals(1, sync { it }.upToDate)
        assertEquals("2.0" to mine.links, state { true }.plugin(mine.id)!!.let { it.info.version to it.links })
        plugins.sync()
        assertEquals("nor offered again", 1, result<PluginResult.Summary>().upToDate)
    }

    @Test
    fun syncingAndUpdatingAgreeAndNeverGoBack() = runBlocking {
        files["/a.js"] = code("A", "1.0", ""","srcUrl":"${url("/src.js")}"""")
        files["/src.js"] = code("A", "0.9")
        // The list promises more than there is.
        files["/list.json"] = list(Triple("A", "/src.js", "1.5"))
        val id = add("/a.js").id
        source("/list.json")
        assertEquals(1, sync().upToDate)
        plugins.sync()
        assertEquals("not offered twice", emptyList<String>(), result<PluginResult.Summary>().updated)
        plugins.update()
        assertEquals(1, result<PluginResult.Summary>().upToDate)
        assertEquals("1.0", state { true }.plugin(id)?.info?.version)

        // Of all places the newest version is taken, and then there is nothing left to offer.
        files["/a.js"] = code("A", "1.6")
        files["/src.js"] = code("A", "1.7")
        files["/list.json"] = list(Triple("A", "/a.js", "1.6"), Triple("A", "/src.js", "1.7"))
        plugins.update(id)
        assertEquals(listOf("A"), result<PluginResult.Summary>().updated)
        assertEquals("1.7", state { true }.plugin(id)?.info?.version)
        plugins.sync()
        assertEquals(1, result<PluginResult.Summary>().upToDate)

        // Another platform's plugin at the address isn't taken for an update.
        listOf("/a.js", "/src.js").forEach { files[it] = code("B", "9.0") }
        plugins.update(id)
        assertEquals(PluginFailure.OtherPlatform, result<PluginResult.Summary>().problems.single().failure)
        assertEquals("A", state { true }.plugins.single().platform)
    }

    @Test
    fun onlyOneThingIsAtATimeAndItCanBeStopped() = runBlocking {
        files["/a.js"] = code("A", "1.0")
        val gate = CompletableDeferred<Unit>()
        engine.gate = gate
        plugins.addFromLink(url("/a.js"))
        next<PluginWork.Running>()
        plugins.sync()
        plugins.addFromLink("ftp://a.example")
        assertEquals(PluginTask.Adding, next<PluginWork.Running>().task)
        plugins.cancel()
        assertEquals(PluginWork.Idle, plugins.work.value)
        engine.gate = null
        gate.complete(Unit)
        assertEquals("A", add("/a.js").platform)
    }

    @Test
    fun whyAPluginDoesNotLoadIsKnownUntilThatIsMended() = runBlocking {
        files["/a.js"] = code("A", "1.0")
        val id = add("/a.js").id
        plugins.open(id)
        assertEquals(emptyMap<String, Any>(), plugins.errors.value)
        val file = File(directory, "code").listFiles()!!.single()
        file.delete()
        plugins.setEnabled(id, false)
        state { !it.plugin(id)!!.isEnabled }
        assertEquals("one that is off isn't tried", emptyMap<String, Any>(), plugins.errors.value)
        plugins.setEnabled(id, true)
        assertEquals(PluginException.Kind.Missing, withTimeout(20_000) { plugins.errors.first { it.isNotEmpty() } }[id])
        assertEquals(
            "known from the start on",
            PluginException.Kind.Missing,
            withTimeout(20_000) { manager().errors.first { it.isNotEmpty() } }[id],
        )

        // The same version again puts it back.
        plugins.update()
        assertEquals(listOf("A"), result<PluginResult.Summary>().updated)
        assertEquals(files.getValue("/a.js"), file.readText())
        plugins.open(id)
        assertEquals(emptyMap<String, Any>(), plugins.errors.value)
        val backup = plugins.collect()
        file.delete()
        assertEquals(listOf("A"), plugins.restore(backup).updated)
        assertTrue(file.exists())
        plugins.update()
        assertEquals("and only then", PluginResult.Summary(upToDate = 1), result<PluginResult.Summary>())
    }

    @Test
    fun aPluginThatIsOffIsNotOpenedAndOnlyGetsWhatItAsksFor() = runBlocking {
        val asks = { key: String -> ""","userVariables":[{"key":"$key"}]""" }
        files["/a.js"] = code("A", "1.0", asks("old"))
        files["/b.js"] = code("A", "2.0", asks("new"))
        val id = add("/a.js").id
        plugins.setVariable(id, "old", "secret")
        state { it.plugin(id)!!.variables.isNotEmpty() }
        plugins.open(id)
        assertEquals(mapOf("old" to "secret"), engine.last?.variables)
        add("/b.js")
        plugins.open(id)
        assertEquals("kept, but another one's", emptyMap<String, String>(), engine.last?.variables)

        plugins.setEnabled(id, false)
        state { !it.plugin(id)!!.isEnabled }
        val refused = try {
            plugins.open(id)
            null
        } catch (e: PluginException) {
            e.kind
        }
        assertEquals(PluginException.Kind.Off, refused)
        assertEquals("nothing is wrong with it", emptyMap<String, Any>(), plugins.errors.value)
    }

    @Test
    fun aPluginWithoutAnAddressIsNoProblemAmongOthers() = runBlocking {
        plugins.addFromFile("x.js") { code("File", "1.0").byteInputStream() }
        next<PluginWork.ConfirmPlugin>()
        plugins.confirm()
        result<PluginResult.Added>()
        files["/a.js"] = code("A", "1.0")
        add("/a.js")
        plugins.update()
        assertEquals(PluginResult.Summary(upToDate = 1, withoutLink = listOf("File")), result<PluginResult.Summary>())
        plugins.update(state { true }.ofPlatform("File")!!.id)
        assertEquals(PluginFailure.NoLink, result<PluginResult.Summary>().problems.single().failure)
    }

    @Test
    fun whateverGoesWrongIsAResult() = runBlocking {
        plugins.addFromFile("x.js") { error("The other app has a bug") }
        assertEquals(PluginFailure.Unreadable, result<PluginResult.Failed>().problem.failure)
        files["/a.js"] = "bug"
        plugins.addFromLink(url("/a.js"))
        assertEquals(PluginFailure.Unforeseen, result<PluginResult.Failed>().problem.failure)

        files["/a.js"] = code("A", "1.0")
        val id = add("/a.js").id
        File(directory, "code").listFiles()!!.single().writeText("bug")
        plugins.setEnabled(id, true)
        assertEquals(PluginFailure.Unforeseen, result<PluginResult.Failed>().problem.failure)
    }

    @Test
    fun deletingLeavesNothing() = runBlocking {
        files["/a.js"] = code("A", "1.0")
        val id = add("/a.js").id
        plugins.setVariable(id, "key", "secret")
        state { it.plugin(id)!!.variables.isNotEmpty() }
        store.store(id, "kept", "yes")
        store.contacted(id, "a.example")
        plugins.delete(id)
        state { it.plugins.isEmpty() }
        withTimeout(20_000) { while (plugins.hosts(id).isNotEmpty()) kotlinx.coroutines.delay(10) }
        assertEquals(emptyList<String>(), File(directory, "code").list().orEmpty().toList())
        assertFalse("secret" in File(directory, "variables.json").readText())
        assertEquals(emptyMap<String, String>(), store.stored(id))
    }

    @Test
    fun aDamagedListIsKeptAside() = runBlocking {
        val other = Files.createTempDirectory("plugins").toFile()
        try {
            File(other, "plugins.json").writeText("{\"plugins\": [")
            assertEquals(PluginsState(), PluginLibrary(other).current())
            assertTrue(File(other, "plugins.json.damaged").exists())
        } finally {
            other.deleteRecursively()
        }
    }

    @Test
    fun afterADamagedListTheCodeOfTheOthersStays() = runBlocking {
        state { true }
        val library = PluginLibrary(directory)
        fun plugin(name: String, hash: String) = InstalledPlugin("id$name", PluginAnswers.info(code(name, "1.0")), hash = hash)
        library.put("a") { plugin("A", "1") }
        File(directory, "plugins.json").writeText("")
        store.store("idA", "kept", "yes")
        repeat(2) { start ->
            // Also after the next start
            val now = PluginLibrary(directory)
            // Before the other one, which puts a damaged list aside as well.
            now.current()
            manager()
            now.put("b") { plugin("B", "$start") }
            assertEquals(setOf("idA-1.js", "idB-$start.js"), File(directory, "code").list()!!.toSet())
        }
        assertEquals(mapOf("kept" to "yes"), PluginStore(File(directory, "data")) { it() }.stored("idA"))
    }

    @Test
    fun whatIsLeftOfPluginsThatAreGoneIsClearedAtTheStart() = runBlocking {
        files["/a.js"] = code("A", "1.0")
        val id = add("/a.js").id
        plugins.setVariable(id, "key", "mine")
        state { it.plugin(id)!!.variables.isNotEmpty() }
        store.store(id, "kept", "yes")
        // As if the app had ended in the middle of deleting this one
        store.store("gone", "token", "secret")
        File(directory, "variables.json").writeText("""{"$id": {"key": "mine"}, "gone": {"password": "secret"}}""")

        assertEquals(mapOf("key" to "mine"), PluginLibrary(directory).current().plugin(id)?.variables)
        assertFalse("secret" in File(directory, "variables.json").readText())
        manager()
        withTimeout(20_000) { while (File(directory, "data/gone.json").exists()) kotlinx.coroutines.delay(10) }
        assertTrue(File(directory, "data/$id.json").exists())
    }

    @Test
    fun nothingIsKeptForAPluginThatWasRemoved() {
        store.contacted("a", "one.example")
        store.remove("a")
        store.contacted("a", "two.example")
        store.store("a", "token", "secret")
        assertEquals(emptyList<String>(), store.hosts("a").map { it.first })
        assertEquals(emptyList<String>(), File(directory, "data").list().orEmpty().toList())
    }

    @Test
    fun whatWasLeftOutDoesNotGrowWithoutEnd() {
        val state = PluginsState(leftOut = setOf("first", "second")).leavingOut(List(5_000) { "$it" } + "second")
        assertEquals(4_000, state.leftOut.size)
        assertEquals(listOf("4999", "second"), state.leftOut.toList().takeLast(2))
    }

    @Test
    fun theOrderAndOtherNamesOfPlatformsAreKeptAndInTheBackup() = runBlocking {
        for (name in listOf("A", "B", "C")) {
            files["/$name.js"] = code(name, "1.0")
            add("/$name.js")
        }
        val (a, b, c) = state { true }.plugins.map { it.id }
        plugins.setOrder(listOf(c, a, b))
        state { state -> state.plugins.map { it.id } == listOf(c, a, b) }
        plugins.addAlias("A音乐", "A")
        plugins.addAlias("Sea", "C")
        state { it.aliases["Sea"] == "C" && "A音乐" in it.aliases }
        plugins.addAlias("Sea", "B")
        state { it.aliases["Sea"] == "B" }
        files["/A.js"] = code("A", "1.1")
        plugins.update(a)
        result<PluginResult.Summary>()

        val read = PluginLibrary(directory).current()
        assertEquals("an update keeps the place", listOf("C", "A", "B"), read.plugins.map { it.platform })
        assertEquals(mapOf("A音乐" to "A", "Sea" to "B"), read.aliases)

        val backup = plugins.collect()
        plugins.removeAlias("A音乐")
        state { it.aliases.size == 1 }
        plugins.addAlias("Sea", "A")
        state { it.aliases == mapOf("Sea" to "A") }
        plugins.delete(c)
        plugins.delete(b)
        state { it.plugins.size == 1 }
        plugins.restore(backup.copy(aliases = backup.aliases + ("line\nbreak" to "A")))
        val now = state { true }
        assertEquals("what is here stays in front", listOf("A", "C", "B"), now.plugins.map { it.platform })
        assertEquals("and so does what was said here", mapOf("Sea" to "A", "A音乐" to "A"), now.aliases)
    }

    @Test
    fun aListFromBeforeThereWereOtherNamesIsRead() = runBlocking {
        files["/a.js"] = code("A", "1.0")
        add("/a.js")
        val index = File(directory, "plugins.json")
        index.writeText(org.json.JSONObject(index.readText()).apply { remove("aliases") }.toString())
        val read = PluginLibrary(directory).current()
        assertEquals(listOf("A"), read.plugins.map { it.platform })
        assertEquals(emptyMap<String, String>(), read.aliases)
    }

    @Test
    fun whatPagesAreCalledIsKeptWithoutThePluginAndInTheBackup() = runBlocking {
        val (one, other) = listOf("one", "other").map { PageFormat.of("https://a.example/$it?x={id}", "songmid")!! }
        files["/a.js"] = code("A", "1.0")
        val a = add("/a.js")
        plugins.setPage("A", one)
        plugins.setPage("Gone", other)
        state { it.pages.size == 2 }
        plugins.delete(a.id)
        state { it.plugins.isEmpty() }
        assertEquals(mapOf("A" to one, "Gone" to other), PluginLibrary(directory).current().pages)

        val backup = plugins.collect()
        plugins.setPage("A", null)
        plugins.setPage("Gone", one)
        state { it.pages == mapOf("Gone" to one) }
        plugins.restore(backup.copy(pages = backup.pages + (" " to one)))
        assertEquals("what is here stays", mapOf("Gone" to one, "A" to one), state { true }.pages)

        // Whatever is in the file, only what may be used is taken.
        val index = File(directory, "plugins.json")
        val json = org.json.JSONObject(index.readText())
        json.getJSONArray("pages").put(5).put(org.json.JSONObject())
            .put(org.json.JSONObject().put("platform", "B").put("link", "javascript:{id}").put("field", "id"))
            .put(org.json.JSONObject().put("platform", "C").put("link", "https://a.example/{id}").put("field", "title"))
        index.writeText(json.toString())
        assertEquals(setOf("Gone", "A"), PluginLibrary(directory).current().pages.keys)
        index.writeText(json.apply { remove("pages") }.toString())
        assertEquals(emptyMap<String, PageFormat>(), PluginLibrary(directory).current().pages)
    }

    @Test
    fun aBackupAddsWhatIsMissingAndReplacesNothingByAnOlderVersion() = runBlocking {
        files["/a.js"] = code("A", "1.0")
        files["/b.js"] = code("B", "2.0")
        add("/a.js")
        val b = add("/b.js")
        plugins.setVariable(b.id, "key", "secret")
        plugins.setEnabled(b.id, false)
        state { state -> state.plugin(b.id)!!.let { !it.isEnabled && it.variables.isNotEmpty() } }
        source("/list.json")
        val backup = plugins.collect()
        assertFalse("secret" in backup.toString())

        plugins.delete(b.id)
        state { it.plugins.size == 1 }
        files["/a.js"] = code("A", "1.1")
        plugins.update()
        result<PluginResult.Summary>()
        plugins.deleteSource(url("/list.json"))
        state { it.sources.isEmpty() }

        val restored = plugins.restore(backup.copy(plugins = backup.plugins + backup.plugins.first().copy(platform = "Broken", code = "fail")))
        assertEquals(listOf("B"), restored.added)
        assertEquals(emptyList<String>(), restored.updated)
        assertEquals(listOf("Broken"), restored.failed)
        assertEquals(1, restored.sources)
        val now = state { true }
        assertEquals("1.1", now.ofPlatform("A")?.info?.version)
        assertFalse(now.ofPlatform("B")!!.isEnabled)
        assertNotEquals("a new one, without the old one's data", b.id, now.ofPlatform("B")?.id)

        val newer = backup.copy(plugins = listOf(backup.plugins.first().copy(isEnabled = false, version = "1.2", code = code("A", "1.2"))))
        assertEquals(listOf("A"), plugins.restore(newer).updated)
        assertTrue("the switch here stays", state { true }.ofPlatform("A")!!.isEnabled)
    }

    @Test
    fun aBackupDoesWhatWasShownBefore() = runBlocking {
        files["/a.js"] = code("A", "1.0")
        files["/b.js"] = code("B", "2.0")
        add("/a.js")
        add("/b.js")
        fun plugin(platform: String, version: String, code: String = code(platform, version)) =
            BackupPlugin(platform, version, isEnabled = true, links = emptyList(), code = code)
        val backup = BackupPlugins(
            listOf(
                plugin("A", "1.1"),
                plugin("B", "1.9"),
                plugin("C", "1.0"),
                // These say one thing and are another.
                plugin("Harmless", "1.0", code("B", "9.0")),
            ),
            emptyList(),
        )
        assertEquals(
            listOf(
                PluginPreview("A", "1.1", installed = "1.0", isTaken = true),
                PluginPreview("B", "1.9", installed = "2.0", isTaken = false),
                PluginPreview("C", "1.0", installed = null, isTaken = true),
                PluginPreview("Harmless", "1.0", installed = null, isTaken = true),
            ),
            plugins.preview(backup),
        )
        val restored = plugins.restore(backup)
        assertEquals(listOf("A"), restored.updated)
        assertEquals(listOf("C"), restored.added)
        assertEquals(listOf("Harmless"), restored.failed)

        val hidden = BackupPlugins(listOf(plugin("B", "1.9", code("B", "9.0"))), emptyList())
        assertFalse(plugins.preview(hidden).single().isTaken)
        plugins.restore(hidden)
        assertEquals("2.0", state { true }.ofPlatform("B")?.info?.version)
    }

    @Test
    fun aBackupKeepsWhereAPluginCameFromOnlyIfItIsTheSame() = runBlocking {
        files["/mine.js"] = code("A", "1.0")
        add("/mine.js")
        suspend fun restored(version: String, vararg paths: String): List<String> {
            val plugin = BackupPlugin("A", version, isEnabled = true, links = paths.map(::url), code = code("A", version))
            assertEquals(listOf("A"), plugins.restore(BackupPlugins(listOf(plugin), emptyList())).updated)
            return state { true }.plugins.single().links
        }
        assertEquals(listOf(url("/new.js"), url("/mine.js")), restored("1.1", "/new.js", "/mine.js"))
        assertEquals(listOf(url("/other.js")), restored("1.2", "/other.js"))
    }

    @Test
    fun aBackupFromAStrangerHasItsLimits() = runBlocking {
        val backup = BackupPlugins(
            plugins = List(150) { BackupPlugin("P$it", "1.0", isEnabled = true, links = emptyList(), code = code("P$it", "1.0")) } +
                BackupPlugin("Odd\u202e\n" + "x".repeat(5_000), "1\n2", isEnabled = true, links = emptyList(), code = "fail"),
            sources = listOf(BackupPluginSource("Two\nlines\u202e" + "x".repeat(5_000), "https://a.example/long")) +
                List(150) { BackupPluginSource("", "https://a.example/$it") } +
                BackupPluginSource("Long", "https://a.example/" + "x".repeat(5_000)),
        )
        assertEquals(100, plugins.preview(backup).size)
        val restored = plugins.restore(backup)
        assertEquals(100, restored.added.size)
        assertEquals(100, restored.sources)
        assertEquals(51 + 51, restored.failed.size)
        assertTrue(restored.failed.all { it.length <= 200 && '\n' !in it && '\u202e' !in it })
        val sources = state { it.sources.size == 100 }.sources
        assertTrue(sources[0].name.startsWith("Two linesx") && sources[0].name.length <= 200)
        assertEquals("a.example", sources[1].name)
    }
}
