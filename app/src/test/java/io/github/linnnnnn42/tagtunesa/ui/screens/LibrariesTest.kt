package io.github.linnnnnn42.tagtunesa.ui.screens

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** The license texts of the open source libraries, read from the assets as the app does. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LibrariesTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun read(file: String) = context.assets.open(file).bufferedReader().use { it.readText() }

    @Test
    fun everyLibraryHasItsCopyrightNoticeAndLicense() {
        libraries.forEach { library ->
            assertTrue("${library.name} has no texts", library.texts.isNotEmpty())
            library.texts.forEach { assertTrue("$it is empty", read(it).isNotBlank()) }
            // The shared license texts have none of a library's own, so it must come first.
            val first = read(library.texts.first())
            assertTrue("${library.name} starts without a copyright notice", "Copyright" in first || "public domain" in first)
            assertTrue("${library.name} has only a notice", library.texts.any { !it.startsWith("notices/") })
            library.license.split(", ").forEach { id ->
                val name = id.removeSuffix("-or-later").removeSuffix("-1.1")
                assertTrue("${library.name} lacks the text of $id", library.texts.any { it.startsWith(name) })
            }
        }
    }

    @Test
    fun everyFileInLicensesIsShown() {
        val dir = File("../licenses")
        val files = dir.walk().filter(File::isFile).map { it.relativeTo(dir).invariantSeparatorsPath }.toSet()
        assertEquals(files, libraries.flatMap { it.texts.asList() }.toSet())
    }

    @Test
    fun textsKeepTheirWording() {
        // Everything but spaces, line breaks and the lines drawn with = and -.
        fun String.wording() = filterNot { it.isWhitespace() || it == '=' || it == '-' }
        libraries.flatMap { it.texts.asList() }.distinct().forEach { file ->
            val shown = licenseBlocks(read(file)).filterIsInstance<LicenseBlock.Paragraph>().joinToString("") { it.text }
            assertEquals(file, read(file).wording(), shown.wording())
        }
    }

    @Test
    fun wrappedLinesAreJoinedAndOthersKept() {
        val text = """
            |===============================
            |==  NOTICE file              ==
            |===============================
            |
            |Name of it
            |Copyright 2020 Somebody
            |
            |  Redistribution and use in source and binary forms, with or without
            |modification, are permitted provided that the following conditions are
            |met:
            |    * One.
            |    * Two.
        """.trimMargin()
        assertEquals(
            listOf(
                LicenseBlock.Rule,
                LicenseBlock.Paragraph("NOTICE file"),
                LicenseBlock.Rule,
                LicenseBlock.Paragraph("Name of it\nCopyright 2020 Somebody"),
                LicenseBlock.Paragraph(
                    "Redistribution and use in source and binary forms, with or without modification, are permitted " +
                        "provided that the following conditions are met:\n* One.\n* Two.",
                ),
            ),
            licenseBlocks(text),
        )
    }
}
