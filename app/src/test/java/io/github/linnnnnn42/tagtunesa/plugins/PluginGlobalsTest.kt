package io.github.linnnnnn42.tagtunesa.plugins

import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Test

/** The global functions and classes plugins find (assets/plugins/globals.js and url.js). */
class PluginGlobalsTest {
    private fun gives(expected: String, body: String) = assertEquals(expected, rig.evaluate(body))

    @Test
    fun urls() {
        gives(
            """["https:","u","p","example.org:8080","example.org","8080","/a/c%20d","?x=1&y=%C3%A9","#h","https://example.org:8080"]""",
            "const u = new URL('https://u:p@EXAMPLE.org:8080/a/b/../c d?x=1&y=é#h'); " +
                "return [u.protocol, u.username, u.password, u.host, u.hostname, u.port, u.pathname, u.search, u.hash, u.origin];",
        )
        gives("https://example.org/", "return new URL('https://example.org:443').href")
        gives("https://example.org/d?q", "return new URL('../d?q', 'https://example.org/a/b/c').href.replace('/a/d', '/d')")
        gives("https://example.org/a/d", "return String(new URL('d', 'https://example.org/a/b?x#y'))")
        gives("https://example.org/a/b?z", "return String(new URL('?z', 'https://example.org/a/b?x#y'))")
        gives("https://other.example/x", "return String(new URL('//other.example/x', 'https://example.org/a'))")
        gives("orpheus://song/123?a=b", "return String(new URL('orpheus://song/123?a=b'))")
        gives("[false,false,true]", "return [URL.canParse('nothing'), URL.canParse('https://'), URL.canParse('http://a')]")
        gives(
            "https://example.org/?id=2&n=a+b",
            "const u = new URL('https://example.org/?id=1'); u.searchParams.set('id', 2); u.searchParams.append('n', 'a b'); return u.href",
        )
    }

    @Test
    fun searchParameters() {
        gives("""["1","é &",["1","3"],null,true]""", "const p = new URLSearchParams('?a=1&b=%C3%A9+%26&a=3'); return [p.get('a'), p.get('b'), p.getAll('a'), p.get('c'), p.has('b')]")
        gives("a=1&b=x%2By", "return new URLSearchParams({ a: 1, b: 'x+y' }).toString()")
        gives("""[["a","1"],["b",""]]""", "return Array.from(new URLSearchParams([['a', 1], ['b', '']]))")
        gives("100%", "return new URLSearchParams('p=100%').get('p')")
    }

    @Test
    fun base64AndText() {
        gives("aGVsbG8=", "return btoa('hello')")
        gives("hello", "return atob('aGVsbG8=')")
        gives("""[228,189,160,240,159,152,128]""", "return Array.from(new TextEncoder().encode('你😀'))")
        gives("你😀", "return new TextDecoder().decode(new TextEncoder().encode('你😀'))")
        gives("5L2g|e4bda0|你|你", "const b = Buffer.from('你'); return [b.toString('base64'), b.toString('hex'), Buffer.from('5L2g', 'base64').toString(), Buffer.from('e4bda0', 'hex')].join('|')")
        gives("abcd 4", "const b = Buffer.concat([Buffer.from('ab'), Buffer.from('cd')]); return b + ' ' + b.length")
    }

    @Test
    fun otherGlobals() {
        gives("[16,true]", "const a = crypto.getRandomValues(new Uint8Array(16)); return [a.length, a.some((it) => it !== 0)]")
        gives("""{"a":[1,{"b":2}]}""", "const o = { a: [1, { b: 2 }] }; const c = structuredClone(o); o.a[1].b = 3; return c")
        gives("ReactNative", "return navigator.product")
        gives("number", "return typeof performance.now()")
        gives("12", "let s = ''; await new Promise((done) => { queueMicrotask(() => { s += 1; }); setImmediate(() => { s += 2; done(); }); }); return s")
    }

    @Test
    fun modernSyntax() {
        gives("""[1,2]""", "async function* g() { yield 1; yield 2; } const all = []; for await (const x of g()) all.push(x); return all")
        gives("3", "const o = { a: { b: 3 } }; return String(o?.a?.b ?? 0)")
        gives("true", "return String(/(?<year>\\d{4})/u.exec('in 2024').groups.year === '2024' && 10n ** 20n > 5n)")
    }

    companion object {
        private val rig = PluginRig()

        @JvmStatic
        @AfterClass
        fun close() = rig.close()
    }
}
