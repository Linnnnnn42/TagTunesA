package io.github.linnnnnn42.tagtunesa.plugins

import io.github.linnnnnn42.tagtunesa.plugins.PluginException.Kind
import io.github.linnnnnn42.tagtunesa.plugins.script.ScriptLimits
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Plugins written for these tests, run by the real engine; see [PluginRig]. */
class PluginEngineTest {
    private var rig = PluginRig()

    @After
    fun close() = rig.close()

    private fun rig(limits: ScriptLimits, idleMs: Long = 60_000): PluginRig {
        rig.close()
        return PluginRig(limits, idleMs = idleMs).also { rig = it }
    }

    private fun failure(block: suspend () -> Any?): PluginException {
        try {
            val answer = runBlocking { block() }
            fail("It answered $answer")
        } catch (e: PluginException) {
            return e
        }
        throw AssertionError()
    }

    @Test
    fun aPluginSaysWhatItIs() {
        val info = rig.plugin(
            """
            module.exports = {
                platform: 'Test', version: '1.2.0', author: 'Me', srcUrl: 'https://example.org/a.js',
                supportedSearchType: ['music', 'sheet', 'nonsense'],
                userVariables: [{ key: 'cookie', name: 'Cookie', hint: 'From the site' }, { key: 'x' }, { name: 'no key' }],
                hints: { importMusicSheet: ['Paste a link'], importMusicItem: 'not a list' },
                search() {}, importMusicSheet() {}, getMediaSource() {}, getTopLists() {},
            };
            """.trimIndent(),
        ).info
        assertEquals("Test", info.platform)
        assertEquals("1.2.0", info.version)
        assertEquals("https://example.org/a.js", info.sourceUrl)
        assertEquals(setOf(PlatformType.Song, PlatformType.Playlist), info.searchTypes)
        assertEquals(
            listOf(PluginVariable("cookie", "Cookie", "From the site"), PluginVariable("x", "x", null)),
            info.variables,
        )
        assertEquals(listOf("Paste a link"), info.playlistHints)
        assertEquals(emptyList<String>(), info.songHints)
        // The old name counts, and what the app never asks for isn't there.
        assertEquals(setOf(PluginMethod.Search, PluginMethod.ImportPlaylist), info.methods)
    }

    @Test
    fun aSearchGoesPageByPage() = runBlocking {
        val plugin = rig.plugin(
            """
            const pages = { 1: ['a', 'b'], 2: ['c'] };
            async function search(query, page, type) {
                if (type !== 'music') return { data: [] };
                return {
                    isEnd: page >= 2,
                    data: pages[page].map((it) => ({ id: it, title: query + ' ' + it, artist: 'Someone', duration: 61.5, own: 7 })),
                };
            }
            module.exports = { platform: 'Pages', search };
            """.trimIndent(),
        )
        val first = plugin.search("song", PlatformType.Song)
        assertEquals(listOf("song a", "song b"), first.items.map { (it as PlatformSong).title })
        assertFalse(first.isLast)
        val song = first.items[0] as PlatformSong
        assertEquals(61_500L, song.durationMs)
        assertTrue(song.raw, song.raw.contains("\"own\":7"))
        val second = plugin.search("song", PlatformType.Song, page = 2)
        assertEquals(1, second.items.size)
        assertTrue(second.isLast)
        assertTrue(plugin.search("song", PlatformType.Album).items.isEmpty())
    }

    @Test
    fun anItemGoesBackToThePluginAsItCame() = runBlocking {
        val plugin = rig.plugin(
            """
            module.exports = {
                platform: 'Back',
                search: async () => ({ data: [{ id: 5, title: 'T', platform: 'Forged', secret: { deep: [1, 2] } }] }),
                getLyric: async (it) => ({ rawLrc: [typeof it.id, it.platform, it.secret.deep[1]].join() }),
                getMusicInfo: async (it) => ({ id: 'other', platform: 'other', album: 'Album of ' + it.id, artwork: '//a.example/c.jpg' }),
            };
            """.trimIndent(),
        )
        val song = plugin.search("", PlatformType.Song).items.single() as PlatformSong
        assertEquals("5", song.id)
        assertEquals("number,Back,2", plugin.lyrics(song)?.text)
        val more = plugin.songInfo(song)
        assertEquals("5", more?.id)
        assertEquals("T", more?.title)
        assertEquals("Album of 5", more?.album)
        assertEquals("https://a.example/c.jpg", more?.coverUrl)
    }

    @Test
    fun oldPluginsKnowPlaylistsAsSheets() = runBlocking {
        val plugin = rig.plugin(
            """
            const asked = [];
            module.exports = {
                platform: 'Old',
                search: async (query, page, type) => {
                    asked.push(type);
                    if (type === 'playlist') throw new Error('unknown type');
                    return { data: [{ id: 's', title: asked.join() }] };
                },
                getMusicSheetInfo: async (sheet, page) => ({
                    isEnd: page > 1, sheetItem: { description: 'About' }, musicList: [{ id: 1, title: 'In ' + sheet.id }],
                }),
            };
            """.trimIndent(),
        )
        assertEquals("playlist,sheet", (plugin.search("", PlatformType.Playlist).items.single() as PlatformPlaylist).title)
        val playlist = plugin.search("", PlatformType.Playlist).items.single() as PlatformPlaylist
        assertEquals("playlist,sheet,sheet", playlist.title)
        val opened = plugin.playlist(playlist)
        assertEquals("About", opened.about?.description)
        assertEquals("s", opened.about?.id)
        assertEquals("In s", opened.songs.items.single().title)
        assertFalse(opened.songs.isLast)
    }

    @Test
    fun whatThePluginThrowsIsReported() {
        val plugin = rig.plugin(
            """
            module.exports = {
                platform: 'Throws',
                search() { throw new Error('at once'); },
                getLyric: async () => { throw new TypeError('later'); },
                getMusicInfo: () => Promise.reject('just text'),
                getMusicComments: () => Promise.reject(undefined),
            };
            """.trimIndent(),
        )
        val song = PluginAnswers.song(org.json.JSONObject().put("id", "1").put("title", "T"))!!
        failure { plugin.search("", PlatformType.Song) }.let {
            assertEquals(Kind.Failed, it.kind)
            assertEquals("Error: at once", it.message)
        }
        assertEquals("TypeError: later", failure { plugin.lyrics(song) }.message)
        assertEquals("just text", failure { plugin.songInfo(song) }.message)
        assertEquals(Kind.Failed, failure { plugin.comments(song) }.kind)
        assertEquals(Kind.Unsupported, failure { plugin.importSong("x") }.kind)
        // None of it cost more than the call.
        assertEquals(1, rig.starts)
    }

    @Test
    fun whatIsNoPluginIsRefused() {
        assertEquals(Kind.NotLoaded, failure { rig.plugin("this is not JavaScript") }.kind)
        assertEquals(Kind.NotLoaded, failure { rig.plugin("module.exports = {};") }.kind)
        assertEquals(Kind.NotLoaded, failure { rig.plugin("module.exports = 5;") }.kind)
        assertEquals(Kind.NotLoaded, failure { rig.plugin("throw new Error('no')") }.kind)
        assertEquals(Kind.NotLoaded, failure { rig.plugin("undeclared = 1; module.exports = { platform: 'Strict' };") }.kind)
        assertEquals("Fine", rig.plugin("exports.platform = 'Fine';").info.platform)
        assertEquals("Compiled", rig.plugin("exports.default = { platform: 'Compiled' };").info.platform)
    }

    @Test
    fun anEndlessLoopIsStoppedAndThePluginGoesOnAfterwards() = runBlocking {
        val rig = rig(ScriptLimits(computeMs = 300))
        val plugin = rig.plugin(
            """
            let calls = 0;
            module.exports = {
                platform: 'Loop',
                search: async (query) => {
                    calls++;
                    if (query === 'loop') while (true) {}
                    if (query === 'promises') { const again = () => Promise.resolve().then(again); await again(); }
                    if (query === 'catch') while (true) { try { while (true) {} } catch (e) {} }
                    return { data: [{ id: 1, title: 'call ' + calls }] };
                },
            };
            """.trimIndent(),
        )
        for (query in listOf("loop", "promises", "catch")) {
            val failure = failure { plugin.search(query, PlatformType.Song) }
            // Promises without end may fill the memory before the time is up.
            assertTrue("$query: $failure ${rig.log}", failure.kind in setOf(Kind.TimedOut, Kind.OutOfMemory))
            // Loaded anew, so it counts from the start.
            assertEquals("call 1", (plugin.search("", PlatformType.Song).items.single() as PlatformSong).title)
        }
        assertEquals(1, rig.starts)
        assertFalse(rig.stuck.get())
    }

    @Test
    fun aLoopWhileLoadingIsStopped() {
        val rig = rig(ScriptLimits(loadMs = 500))
        assertEquals(Kind.TimedOut, failure { rig.plugin("while (true) {}") }.kind)
    }

    @Test
    fun aCallThatNeverAnswersEndsAtItsTime() = runBlocking {
        val plugin = rig.plugin(
            "module.exports = { platform: 'Never', search: (query) => new Promise((done) => { if (query) done({ data: [] }); }) };",
        )
        val script = plugin.script
        assertEquals(Kind.TimedOut, failure { rig.engine.call(script, PluginMethod.Search, "[]", timeoutMs = 200) }.kind)
        assertTrue(plugin.search("x", PlatformType.Song).items.isEmpty())
    }

    @Test
    fun aCancelledCallStopsItsScript() = runBlocking {
        val rig = rig(ScriptLimits(computeMs = 60_000))
        val plugin = rig.plugin("module.exports = { platform: 'Cancel', search: async (q) => { while (q) {} return { data: [] }; } };")
        val call = launch(Dispatchers.Default) { plugin.search("loop", PlatformType.Song) }
        delay(300)
        call.cancel()
        call.join()
        // Were it still in the loop, this would wait for a minute.
        withTimeout(5_000) { plugin.search("", PlatformType.Song) }
        Unit
    }

    @Test
    fun tooMuchMemoryEndsTheCallOnly() = runBlocking {
        val rig = rig(ScriptLimits(memoryBytes = 16L shl 20))
        val plugin = rig.plugin(
            """
            const kept = [];
            module.exports = {
                platform: 'Memory',
                search: async (query) => {
                    if (query === 'caught') { try { while (true) kept.push(new Array(10000).fill(query)); } catch (e) {} }
                    while (query === 'much') kept.push(new Array(10000).fill(kept.length));
                    if (query === 'text') { let text = 'x'; while (true) text += text; }
                    return { data: [{ id: 1, title: 'kept ' + kept.length }] };
                },
            };
            """.trimIndent(),
        )
        assertEquals(Kind.OutOfMemory, failure { plugin.search("much", PlatformType.Song) }.kind)
        assertEquals("kept 0", (plugin.search("", PlatformType.Song).items.single() as PlatformSong).title)
        // One text can't be longer than the engine allows, which it says in its own words.
        assertTrue(failure { plugin.search("text", PlatformType.Song) }.kind in setOf(Kind.OutOfMemory, Kind.Failed))
        // Whatever becomes of a plugin that hides it, the app gets an answer or an error.
        try {
            plugin.search("caught", PlatformType.Song)
        } catch (_: PluginException) {
        }
        plugin.search("", PlatformType.Song)
        assertEquals(1, rig.starts)
    }

    @Test
    fun endlessRecursionIsAnErrorOfThePlugin() {
        val plugin = rig.plugin(
            "module.exports = { platform: 'Deep', search: async function search(q) { return [search.call(this, q)]; }," +
                "getLyric() { return (function f() { return f() + 1; })(); } };",
        )
        val song = PluginAnswers.song(org.json.JSONObject().put("id", "1").put("title", "T"))!!
        assertEquals(Kind.Failed, failure { plugin.lyrics(song) }.kind)
    }

    @Test
    fun garbageIsLeftOut() = runBlocking {
        val plugin = rig.plugin(
            """
            const deep = []; let at = deep; for (let i = 0; i < 100; i++) { at.push([]); at = at[0]; }
            const round = {}; round.self = round;
            const answers = {
                mixed: { isEnd: 'yes', data: [
                    null, 5, 'text', [], {}, { id: 1 }, { title: 'no id' }, { id: {}, title: 'odd id' },
                    { id: 2, title: 'Good', artist: ['a'], duration: 'long', artwork: 'javascript:alert(1)', album: 12 },
                    { id: 3, title: 'x'.repeat(100000), big: 'y'.repeat(100000), small: 1 },
                    { id: 4, title: 'Line\nbreak\u0000\u202e', duration: -5, artwork: 'http://a.example/ä b' },
                ] },
                list: [{ id: 9, title: 'Only a list' }],
                nothing: undefined, number: 5, noList: { data: 'none' }, deep, round,
                fn: { data: [{ id: 1, title: 'F', f() {}, date: new Date(0) }] },
                huge: { data: [{ id: 1, title: 'H', text: 'z'.repeat(5 << 20) }] },
            };
            module.exports = { platform: 'Garbage', search: async (name) => answers[name] };
            """.trimIndent(),
        )
        suspend fun songs(name: String) = plugin.search(name, PlatformType.Song).items.map { it as PlatformSong }
        val mixed = songs("mixed")
        assertEquals(listOf("2", "3", "4"), mixed.map { it.id })
        assertEquals("", mixed[0].artist)
        assertEquals("12", mixed[0].album)
        assertEquals(null, mixed[0].durationMs)
        assertEquals(null, mixed[0].coverUrl)
        assertEquals(500, mixed[1].title.length)
        assertTrue(mixed[1].raw.length < 1_000)
        assertTrue(mixed[1].raw.contains("\"small\":1"))
        assertEquals("Line break", mixed[2].title)
        assertEquals(null, mixed[2].coverUrl)
        assertEquals("Only a list", songs("list").single().title)
        assertTrue(songs("nothing").isEmpty())
        assertTrue(songs("noList").isEmpty())
        assertEquals("F", songs("fn").single().title)
        assertEquals(Kind.BadAnswer, failure { songs("number") }.kind)
        assertEquals(Kind.BadAnswer, failure { songs("deep") }.kind)
        assertEquals(Kind.Failed, failure { songs("round") }.kind)
        assertEquals(Kind.BadAnswer, failure { songs("huge") }.kind)
    }

    @Test
    fun lyricsComeWithTheirWordsTimes() = runBlocking {
        val plugin = rig.plugin(
            """
            module.exports = {
                platform: 'Lyrics',
                getLyric: async (it) => it.id === '0' ? { translation: 'alone' } : ({
                    rawLrc: '[00:01.00]Hello', translation: '[00:01.00]你好',
                    lines: [
                        { start: 2000, original: 'Plain' },
                        { start: 1000, end: 2000, original: [{ start: 1000, text: 'Hel' }, { start: 1500, end: 1900, text: 'lo' }], translation: '你好' },
                        { start: 3000, original: [{ start: 3500, text: 'back' }, { start: 3000, text: 'wards' }], isBackground: true },
                        { start: 'x', original: 'no time' }, { start: 4000 },
                    ],
                }),
            };
            """.trimIndent(),
        )
        fun song(id: String) = PluginAnswers.song(org.json.JSONObject().put("id", id).put("title", "T"))!!
        val lyrics = plugin.lyrics(song("1"))!!
        assertEquals("[00:01.00]Hello", lyrics.text)
        assertEquals(listOf("Hello", "Plain", "backwards"), lyrics.lines.map { it.text.text })
        assertEquals(listOf(1000L, 1500L), lyrics.lines[0].text.parts.map { it.startMs })
        assertEquals("你好", lyrics.lines[0].translation?.text)
        assertTrue(lyrics.lines[2].text.parts.isEmpty())
        assertTrue(lyrics.lines[2].isBackground)
        assertEquals(null, plugin.lyrics(song("0")))
    }

    @Test
    fun commentsHaveOneLevelOfReplies() = runBlocking {
        val plugin = rig.plugin(
            """
            const reply = { nickName: 'B', comment: 'Reply', replies: [{ nickName: 'C', comment: 'Deeper' }] };
            module.exports = {
                platform: 'Comments',
                getMusicComments: async (song, page) => ({ isEnd: false, data: [
                    { nickName: 'A', comment: 'Page ' + page, like: '12', createAt: 1700000000000, replies: [reply] }, { nickName: 'D' },
                ] }),
            };
            """.trimIndent(),
        )
        val page = plugin.comments(PluginAnswers.song(org.json.JSONObject().put("id", "1").put("title", "T"))!!, page = 3)
        val comment = page.items.single()
        assertEquals("Page 3", comment.text)
        assertEquals(12L, comment.likes)
        assertEquals(1_700_000_000_000L, comment.time)
        assertEquals("Reply", comment.replies.single().text)
        assertTrue(comment.replies.single().replies.isEmpty())
        assertFalse(page.isLast)
    }

    @Test
    fun onlyTheKnownLibrariesCanBeRequired() {
        assertEquals("function", rig.evaluate("return typeof require('axios').get"))
        for (name in listOf("fs", "webdav", "./other", "react-native", "__proto__", "constructor")) {
            assertTrue(
                name,
                rig.evaluate("try { require('$name'); return 'there'; } catch (e) { return e.message; }").contains("Cannot find module"),
            )
        }
    }

    @Test
    fun librariesAreLoadedWhenRequired() {
        val files = mapOf(
            "lib/index.json" to """{ "entries": { "he": { "files": ["he.js", "part.js"], "main": "he/index.js" } } }""",
            "lib/he.js" to """
                define('he/index.js', { './b': 'he/b.js', part: 'part/index.js', crypto: false }, function (require, module, exports) {
                    exports.parts = [require('./b').b, require('part'), typeof require('crypto')]; exports.runs = (globalThis.runs = (globalThis.runs || 0) + 1);
                });
                define('he/b.js', { './index': 'he/index.js' }, function (require, module, exports) { exports.b = typeof require('./index'); });
            """.trimIndent(),
            "lib/part.js" to "define('part/index.js', {}, function (require, module, exports) { module.exports = 'part'; });",
        )
        PluginRig(assets = { files[it] ?: PluginRig.asset(it) }).use { rig ->
            assertEquals("""[["object","part","object"],1]""", rig.evaluate("require('he'); return [require('he').parts, require('he').runs]"))
            assertTrue(rig.evaluate("try { require('qs'); } catch (e) { return e.message; }").contains("Cannot find module"))
        }
    }

    @Test
    fun pluginsSeeTheirVariablesAndNothingOfTheApp() = runBlocking {
        val plugin = rig.plugin(
            """
            module.exports = {
                platform: 'Env',
                importMusicItem: async () => ({ id: 1, title: [
                    env.getUserVariables().cookie, env.userVariables.cookie, env.os, env.appVersion, env.lang,
                    process.env.os, typeof __host, typeof internal, typeof Java, typeof std, typeof WebAssembly,
                ].join() }),
            };
            """.trimIndent(),
            variables = mapOf("cookie" to "a=b"),
        )
        assertEquals(
            "a=b,a=b,android,1.2.3,zh-CN,android,undefined,undefined,undefined,undefined,undefined",
            plugin.importSong("")?.title,
        )
        // Other variables, and it's loaded with them.
        val changed = MusicPlugin.load(rig.engine, plugin.script.copy(variables = mapOf("cookie" to "new")))
        assertTrue(changed.importSong("")!!.title.startsWith("new,new,"))
    }

    @Test
    fun pluginsKeepTheirData() = runBlocking {
        val source = """
            const storage = require('musicfree/storage');
            module.exports = {
                platform: 'Storage',
                importMusicItem: async (value) => {
                    const before = storage.getItem('key');
                    if (value === 'full') storage.setItem('key', 'x'.repeat(2 << 20));
                    else if (value) storage.setItem('key', value); else storage.removeItem('key');
                    return { id: 1, title: String(before) };
                },
            };
        """.trimIndent()
        val plugin = rig.plugin(source)
        assertEquals("null", plugin.importSong("first")?.title)
        assertEquals("first", plugin.importSong("full")?.title)
        rig.kill()
        assertEquals("first", plugin.importSong("second")?.title)
        assertEquals(mapOf("key" to "second"), rig.store.stored("test"))
        // Each has its own.
        assertEquals("null", rig.plugin(source, id = "other").importSong("")?.title)
        assertEquals(mapOf("key" to "second"), PluginStore(rig.directory) { it() }.stored("test"))
        plugin.importSong("")
        assertEquals(emptyMap<String, String>(), rig.store.stored("test"))
    }

    @Test
    fun aProcessThatDiesFailsTheCallAndStartsAgain() = runBlocking {
        val plugin = rig.plugin(
            "module.exports = { platform: 'Dies', search: (q) => q ? new Promise(() => {}) : Promise.resolve({ data: [{ id: 1, title: 'Back' }] }) };",
        )
        val call = async(Dispatchers.Default) { failure { plugin.search("wait", PlatformType.Song) } }
        delay(300)
        rig.kill()
        assertEquals(Kind.Crashed, call.await().kind)
        assertEquals("Back", (plugin.search("", PlatformType.Song).items.single() as PlatformSong).title)
        assertEquals(2, rig.starts)
    }

    @Test
    fun theProcessEndsWhenItIsIdle() = runBlocking {
        val rig = rig(ScriptLimits(), idleMs = 200)
        val plugin = rig.plugin("module.exports = { platform: 'Idle', search: async () => ({ data: [] }) };")
        assertTrue(rig.isRunning)
        withTimeout(5_000) { while (rig.isRunning) delay(20) }
        plugin.search("", PlatformType.Song)
        assertEquals(2, rig.starts)
    }

    @Test
    fun manyPluginsTakeTurnsWithoutTouchingEachOther() = runBlocking {
        val plugins = (1..9).map {
            rig.plugin(
                """
                let count = 0;
                Array.prototype.mine = $it;
                module.exports = { platform: 'P$it', search: async (q) => {
                    await new Promise((done) => setTimeout(done, 20));
                    return { data: [{ id: 1, title: ['$it', [].mine, q].join() }] };
                } };
                """.trimIndent(),
                id = "p$it",
            )
        }
        val answers = plugins.flatMap { plugin -> (1..4).map { plugin to it } }.map { (plugin, n) ->
            async(Dispatchers.Default) { (plugin.search("$n", PlatformType.Song).items.single() as PlatformSong).title }
        }.awaitAll()
        assertEquals((1..9).flatMap { p -> (1..4).map { "$p,$p,$it" } }, answers)
        assertEquals(1, rig.starts)
    }

    @Test
    fun timersAndStrayErrorsDontHurt() {
        assertEquals(
            "[1,2,3]",
            rig.evaluate(
                """
                const seen = [];
                setTimeout(() => { throw new Error('in a timer'); }, 1);
                Promise.reject(new Error('nobody cares'));
                clearTimeout(setTimeout(() => seen.push(9), 5));
                await new Promise((done) => {
                    const id = setInterval(() => { seen.push(seen.length + 1); if (seen.length === 3) { clearInterval(id); done(); } }, 5);
                });
                return seen;
                """.trimIndent(),
            ),
        )
        assertTrue(rig.log.toString(), rig.log.any { it.contains("in a timer") })
        assertTrue(rig.log.toString(), rig.log.any { it.contains("nobody cares") })
        assertTrue(rig.evaluate("for (;;) setTimeout(() => {}, 1000);".let { "try { $it } catch (e) { return e.message; }" }).contains("Too many timers"))
    }
}
