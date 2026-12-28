package io.github.linnnnnn42.tagtunesa.ui.screens

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.R

/**
 * An open source library or font the app ships. [texts] are files in licenses/, shown one after
 * another: the library's copyright notice where the license text doesn't have it, then the license.
 */
internal class Library(val name: String, val license: String, val url: String, vararg val texts: String)

/**
 * Everything in the release build that isn't the app's own, libraries that come with others
 * included. To add one, put its notice and, if it isn't there yet, its license into licenses/, from
 * its repository or package at the version used; LibrariesTest checks the files. Kept in step with
 * the Acknowledgements in the READMEs.
 */
internal val libraries = listOf(
    Library(
        "Media3", "Apache-2.0", "https://developer.android.com/media/media3",
        "notices/Media3.txt", "Apache-2.0.txt",
    ),
    Library(
        "jaudiotagger", "LGPL-2.1-or-later", "https://bitbucket.org/ijabz/jaudiotagger",
        "notices/jaudiotagger.txt", "LGPL-2.1.txt",
    ),
    Library(
        "Coil", "Apache-2.0", "https://coil-kt.github.io/coil/",
        "notices/Coil.txt", "Apache-2.0.txt",
    ),
    Library(
        "Jetpack Compose, Room, DataStore, Palette & AndroidX", "Apache-2.0", "https://developer.android.com/jetpack/androidx",
        "notices/AndroidX.txt", "Apache-2.0.txt",
    ),
    // The module is under Google's license, says MaterialKolor's README; its package says MIT.
    Library(
        "MaterialKolor Material Color Utilities", "Apache-2.0, MIT", "https://github.com/jordond/materialkolor",
        "notices/MaterialColorUtilities.txt", "Apache-2.0.txt", "MIT-MaterialKolor.txt",
    ),
    Library(
        "kotlinx.coroutines", "Apache-2.0", "https://github.com/Kotlin/kotlinx.coroutines",
        "notices/kotlinx-coroutines.txt", "Apache-2.0.txt",
    ),
    Library(
        "Kotlin standard library", "Apache-2.0, BSD-3-Clause", "https://kotlinlang.org/",
        "notices/Kotlin.txt", "Apache-2.0.txt", "BSD-3-Clause-ThreeTenBP.txt",
    ),
    // Used by Media3.
    Library(
        "Guava", "Apache-2.0", "https://github.com/google/guava",
        "notices/Guava.txt", "Apache-2.0.txt",
    ),
    // Runs the plugins, with QuickJS and c-vector in its native library.
    Library(
        "quickjs-kt", "Apache-2.0", "https://github.com/dokar3/quickjs-kt",
        "notices/quickjs-kt.txt", "Apache-2.0.txt",
    ),
    Library(
        "QuickJS", "MIT", "https://bellard.org/quickjs/",
        "MIT-QuickJS.txt",
    ),
    Library(
        "c-vector", "MIT", "https://github.com/eteran/c-vector",
        "MIT-c-vector.txt",
    ),
    // The plugins' requests.
    Library(
        "OkHttp", "Apache-2.0", "https://square.github.io/okhttp/",
        "notices/OkHttp.txt", "Apache-2.0.txt",
    ),
    // Part of OkHttp.
    Library(
        "Public Suffix List", "MPL-2.0", "https://publicsuffix.org/",
        "notices/PublicSuffixList.txt", "MPL-2.0.txt",
    ),
    // The scripts plugins can use (assets/plugins/lib), each with those it needs itself.
    Library(
        "cheerio", "MIT, BSD-2-Clause, ISC", "https://cheerio.js.org/",
        "MIT-cheerio.txt", "BSD-2-Clause-cheerio.txt", "ISC-cheerio.txt",
    ),
    Library(
        "crypto-js", "MIT", "https://github.com/brix/crypto-js",
        "MIT-crypto-js.txt",
    ),
    Library(
        "Day.js", "MIT", "https://day.js.org/",
        "MIT-dayjs.txt",
    ),
    Library(
        "he", "MIT", "https://github.com/mathiasbynens/he",
        "MIT-he.txt",
    ),
    Library(
        "qs", "BSD-3-Clause, MIT", "https://github.com/ljharb/qs",
        "BSD-3-Clause-qs.txt", "MIT-qs.txt",
    ),
    Library(
        "big-integer", "Unlicense", "https://github.com/peterolson/BigInteger.js",
        "Unlicense-big-integer.txt",
    ),
    // Used by Coil, DataStore and OkHttp.
    Library(
        "Okio", "Apache-2.0", "https://square.github.io/okio/",
        "notices/Okio.txt", "Apache-2.0.txt",
    ),
    // Used by Coil.
    Library(
        "Accompanist Drawable Painter", "Apache-2.0", "https://google.github.io/accompanist/",
        "notices/Accompanist.txt", "Apache-2.0.txt",
    ),
    // A copy of it is part of DataStore.
    Library(
        "Protocol Buffers", "BSD-3-Clause", "https://protobuf.dev/",
        "BSD-3-Clause-Protobuf.txt",
    ),
    Library(
        "Noto Sans CJK (subset as TagiFace)", "OFL-1.1", "https://github.com/notofonts/noto-cjk",
        "OFL-TagiFace.txt",
    ),
    Library(
        "Source Han Serif (subset as TagiXiaohan)", "OFL-1.1", "https://github.com/adobe-fonts/source-han-serif",
        "OFL-TagiXiaohan.txt",
    ),
)

/** The blocks of all of the library's [Library.texts], with a rule between one text and the next. */
internal fun Context.readTexts(library: Library): List<LicenseBlock> = buildList {
    library.texts.forEach { file ->
        if (isNotEmpty()) add(LicenseBlock.Rule)
        addAll(licenseBlocks(assets.open(file).bufferedReader().use { it.readText() }))
    }
}

/** The libraries the app is built on, each opening its [LibraryLicensePage]. */
@Composable
internal fun LibrariesPage(onOpen: (Int) -> Unit) {
    SettingsSection(title = null) {
        libraries.forEachIndexed { index, library ->
            SettingsRow(
                icon = null,
                title = library.name,
                subtitle = library.license,
                modifier = Modifier.clickable { onOpen(index) },
                trailing = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null) },
            )
        }
    }
}

/** A library's website, copyright notice and license. It scrolls by itself: some texts are long. */
@Composable
internal fun LibraryLicensePage(library: Library) {
    val context = LocalContext.current
    // Read at once rather than in the background: the files are small, and the place in them is
    // restored only if the text is there from the start.
    val blocks = remember(library) { context.readTexts(library) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 8.dp,
            bottom = 24.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SettingsSection(title = null) {
                SettingsRow(
                    icon = Icons.AutoMirrored.Rounded.LibraryBooks,
                    title = library.name,
                    subtitle = library.license,
                )
                SettingsRow(
                    icon = Icons.Rounded.Public,
                    title = stringResource(R.string.about_library_website),
                    subtitle = library.url.removePrefix("https://").removeSuffix("/"),
                    modifier = Modifier.clickable { context.openUrl(library.url) },
                )
            }
        }
        items(blocks) { block ->
            when (block) {
                is LicenseBlock.Paragraph -> Text(
                    block.text,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                LicenseBlock.Rule -> HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            }
        }
    }
}
