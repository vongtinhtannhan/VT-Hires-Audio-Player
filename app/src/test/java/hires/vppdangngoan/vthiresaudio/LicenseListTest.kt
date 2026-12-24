package hires.vppdangngoan.vthiresaudio

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LicenseListTest {
    private val assets = File("src/main/assets/licenses")

    @Test
    fun `groups libraries under their licence`() {
        val groups = parseLicenseList("[A|a.txt]\ng:one 1\ng:two 2\n\n[B|https://example.com]\ng:three 3\n")
        assertEquals(
            listOf(LicenseGroup("A", "a.txt", listOf("g:one 1", "g:two 2")), LicenseGroup("B", "https://example.com", listOf("g:three 3"))),
            groups,
        )
    }

    @Test
    fun `shipped list names jcifs as LGPL and every text exists`() {
        val groups = parseLicenseList(File(assets, "libraries.txt").readText())
        assertTrue(groups.single { it.name == "GNU LGPL 2.1" }.libraries.any { it.startsWith("eu.agno3.jcifs:jcifs-ng ") })
        groups.filterNot { it.source.startsWith("https://") }.forEach { assertTrue(it.source, File(assets, it.source).length() > 0) }
    }
}
