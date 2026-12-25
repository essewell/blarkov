package com.blarkov.game.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** CREDITS.md and the licence texts inside the app have to keep up with what Gradle and the fonts folder actually ship. */
class CreditsTest {
    private val root = File(System.getProperty("blarkov.repoRoot") ?: ".")

    @Test fun everyShippedLibraryIsNamedInCredits() {
        val credits = File(root, "CREDITS.md").readText()
        val shipped = Regex("""^\s*implementation\("([^"]+)"\)""", RegexOption.MULTILINE)
            .findAll(File(root, "app/build.gradle.kts").readText()).map { it.groupValues[1].split(":")[1] }.toList()
        assertTrue("no dependencies found", shipped.size > 5)
        for (artifact in shipped) assertTrue("CREDITS.md does not name $artifact", credits.contains(artifact))
    }

    @Test fun fontLicenceInTheAppIsTheOneInDocs() {
        fun text(path: String) = File(root, path).readText().replace("\r\n", "\n")
        assertEquals(text("docs/OFL-SofiaSans.txt"), text("app/src/main/assets/licenses/OFL-SofiaSans.txt"))
    }

    @Test fun everyFontInTheAppHasItsLicenceShipped() {
        val fonts = File(root, "app/src/main/res/font").listFiles { f -> f.extension == "ttf" }.orEmpty().map { it.name }
        assertTrue(fonts.isNotEmpty())
        assertTrue(fonts.all { it.startsWith("sofia_sans_") })
        assertTrue(File(root, "app/src/main/assets/licenses/OFL-SofiaSans.txt").readText().contains("SIL OPEN FONT LICENSE Version 1.1"))
        assertTrue(File(root, "app/src/main/assets/licenses/Apache-2.0.txt").readText().contains("Apache License"))
    }
}
