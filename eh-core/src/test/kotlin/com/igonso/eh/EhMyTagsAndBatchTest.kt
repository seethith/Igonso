package com.igonso.eh

import com.igonso.eh.protocol.EhHtmlParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EhMyTagsAndBatchTest {

    @Test
    fun parseMyTagsPageExtractsApiCredsAndWatchedHiddenWeights() {
        val sampleHtml = """
            <html>
            <head><script>
              var apiuid = 123456;
              var apikey = "deadbeef0123456789";
            </script></head>
            <body>
              <div id="usertags_outer">
                <div id="usertag_4001">
                  <div class="gt" title="parody:goddess of victory nikke">parody:goddess of victory nikke</div>
                  <input id="tagwatch_4001" type="checkbox" checked="checked" />
                  <input id="taghide_4001" type="checkbox" />
                  <input id="tagweight_4001" type="text" value="15" />
                </div>
                <div id="usertag_4002">
                  <div class="gtl" title="other:ai generated">other:ai generated</div>
                  <input id="tagwatch_4002" type="checkbox" />
                  <input id="taghide_4002" type="checkbox" checked="checked" />
                  <input id="tagweight_4002" type="text" value="-50" />
                </div>
              </div>
            </body>
            </html>
        """.trimIndent()

        val parsed = EhHtmlParser.parseMyTagsPage(sampleHtml)
        assertEquals(123456L, parsed.apiUid)
        assertEquals("deadbeef0123456789", parsed.apiKey)
        assertEquals(2, parsed.tags.size)

        assertEquals(4001L, parsed.tags[0].tagId)
        assertEquals("parody:goddess of victory nikke", parsed.tags[0].tagName)
        assertTrue(parsed.tags[0].watched)
        assertFalse(parsed.tags[0].hidden)
        assertEquals(15, parsed.tags[0].weight)

        assertEquals(4002L, parsed.tags[1].tagId)
        assertEquals("other:ai generated", parsed.tags[1].tagName)
        assertFalse(parsed.tags[1].watched)
        assertTrue(parsed.tags[1].hidden)
        assertEquals(-50, parsed.tags[1].weight)
    }
}
