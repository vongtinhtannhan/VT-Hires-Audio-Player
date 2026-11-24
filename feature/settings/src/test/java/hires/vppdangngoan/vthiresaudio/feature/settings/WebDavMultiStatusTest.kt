package hires.vppdangngoan.vthiresaudio.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.StringReader

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class WebDavMultiStatusTest {
    private fun parse(xml: String) = parseMultiStatus(StringReader(xml))

    @Test fun readsFilesFoldersAndEntitiesThatTheOldRegexMissed() {
        val items = parse("""
            <?xml version="1.0" encoding="utf-8"?>
            <d:multistatus xmlns:d="DAV:">
              <d:response><d:href>/music/</d:href>
                <d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat></d:response>
              <d:response><d:href>/music/Rock%20&amp;%20Roll/It&apos;s.flac</d:href>
                <d:propstat><d:prop><d:getcontentlength>1234</d:getcontentlength>
                  <d:getlastmodified>Tue, 10 Nov 2026 10:00:00 GMT</d:getlastmodified><d:resourcetype/></d:prop></d:propstat></d:response>
              <d:response><d:href><![CDATA[/music/Café/a&b.flac]]></d:href>
                <d:propstat><d:prop><d:getcontentlength>7</d:getcontentlength></d:prop></d:propstat></d:response>
            </d:multistatus>""".trimIndent())
        assertEquals(3, items.size)
        assertTrue(items[0].isCollection)
        assertEquals("/music/Rock%20&%20Roll/It's.flac", items[1].href)
        assertEquals(1234L, items[1].size)
        assertFalse(items[1].isCollection)
        assertEquals("Tue, 10 Nov 2026 10:00:00 GMT", items[1].modified)
        assertEquals("/music/Café/a&b.flac", items[2].href)
    }

    @Test fun acceptsAnyNamespacePrefixAndLeadingWhitespace() {
        val items = parse("\n  <?xml version=\"1.0\"?><multistatus xmlns=\"DAV:\"><response><href>/a/</href>" +
            "<propstat><prop><resourcetype><collection/></resourcetype></prop></propstat></response></multistatus>")
        assertEquals(1, items.size)
        assertTrue(items.single().isCollection)
    }

    @Test fun malformedBodyIsReportedNotSwallowed() {
        try { parse("<html><body>login</body"); fail("Expected an error") }
        catch (error: IllegalStateException) { assertTrue(error.message.orEmpty().contains("multistatus")) }
    }
}
