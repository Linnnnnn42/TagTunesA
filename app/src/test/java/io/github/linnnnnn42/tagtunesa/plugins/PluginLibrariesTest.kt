package io.github.linnnnnn42.tagtunesa.plugins

import org.json.JSONObject
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The libraries plugins can require, as tools/plugin_libs.py packed them (assets/plugins/lib). */
class PluginLibrariesTest {
    private fun gives(expected: String, body: String) = assertEquals(expected, rig.evaluate(body))

    @Test
    fun cheerio() {
        gives(
            """["Song & more","/song/1","2","你好"]""",
            """
            const $ = require('cheerio').load('<ul id="l"><li class="a"><a href="/song/1">Song &amp; more</a><li>你好</ul>');
            return [$('#l > li.a a').text(), $('a').attr('href'), String($('li').length), $('li').last().text()];
            """.trimIndent(),
        )
        gives("<b>1</b>", "const c = require('cheerio'); return c.load('<x><b>1</b></x>', { xmlMode: true })('x').html()")
        gives("a,b", "const $ = require('cheerio').load('<p>a</p><p>b</p>'); return $('p').map((i, e) => $(e).text()).get().join()")
    }

    @Test
    fun cryptoJs() {
        gives("0cc175b9c0f1b6a831c399e269772661", "return require('crypto-js').MD5('a').toString()")
        gives("ca978112ca1bbdcafac231b39a23dc4da786eff8147c4e72b9807785afee48bb", "return String(require('crypto-js').SHA256('a'))")
        // The example of FIPS 197, appendix C.1
        gives(
            "69c4e0d86a7b0430d8cdb78070b4c55a",
            """
            const { AES, enc, mode, pad } = require('crypto-js');
            const key = enc.Hex.parse('000102030405060708090a0b0c0d0e0f');
            const text = enc.Hex.parse('00112233445566778899aabbccddeeff');
            return AES.encrypt(text, key, { mode: mode.ECB, padding: pad.NoPadding }).ciphertext.toString();
            """.trimIndent(),
        )
        gives(
            "你好",
            """
            const { AES, enc } = require('crypto-js');
            const key = enc.Utf8.parse('0123456789abcdef');
            return AES.decrypt(AES.encrypt('你好', key, { iv: key }).toString(), key, { iv: key }).toString(enc.Utf8);
            """.trimIndent(),
        )
        // With a password it needs random numbers.
        gives("text", "const C = require('crypto-js'); return C.AES.decrypt(C.AES.encrypt('text', 'pw').toString(), 'pw').toString(C.enc.Utf8)")
    }

    @Test
    fun dayjs() {
        gives("2024-02-29 05:07", "return require('dayjs')('2024-02-28T05:07:00').add(1, 'day').format('YYYY-MM-DD HH:mm')")
        gives("125", "return String(require('dayjs')('2024-01-01T00:02:05').diff('2024-01-01', 'second'))")
    }

    @Test
    fun heQsAndBigInteger() {
        gives("<é> &lt;", "const he = require('he'); return he.decode('&lt;&eacute;&#62;') + ' ' + he.escape('<')")
        gives("""["a%5Bb%5D=1&c=%E4%BD%A0",{"a":{"b":"1"},"d":["1","2"]}]""", "const qs = require('qs'); return [qs.stringify({ a: { b: 1 }, c: '你' }), qs.parse('a[b]=1&d[]=1&d[]=2')]")
        gives("36", "return require('big-integer')('3').modPow('644', '645').toString()")
        gives("121932631112635269", "return require('big-integer')('123456789').multiply('987654321').toString()")
    }

    @Test
    fun everyPackageComesWithItsLicence() {
        val lib = File("src/main/assets/plugins/lib")
        val packages = JSONObject(lib.resolve("index.json").readText()).getJSONArray("packages")
        val names = (0 until packages.length()).map { packages.getJSONObject(it) }
            .map { "${it.getString("name")}@${it.getString("version")}.js" }
        assertEquals(names.toSet(), lib.list()!!.toSet() - "index.json")
        for (name in names) {
            val header = lib.resolve(name).readText().substringBefore("*/")
            assertTrue(name, header.startsWith("/*!") && header.contains("registry.npmjs.org"))
            assertTrue(name, Regex("copyright|public domain", RegexOption.IGNORE_CASE).containsMatchIn(header))
        }
    }

    companion object {
        private val rig = PluginRig()

        @JvmStatic
        @AfterClass
        fun close() = rig.close()
    }
}
