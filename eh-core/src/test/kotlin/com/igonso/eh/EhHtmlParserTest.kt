package com.igonso.eh

import com.igonso.eh.model.EhCategory
import com.igonso.eh.protocol.EhHtmlParser
import com.igonso.eh.protocol.EhIpBannedException
import com.igonso.eh.protocol.EhQuotaExceededException
import com.igonso.eh.protocol.EhSadPandaException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class EhHtmlParserTest {

    @Test
    fun parsesExtendedGalleryListAndNextCursor() {
        val html = """
            <html><body>
            <div class="searchtext"><p>Showing 25 results</p></div>
            <a id="unext" href="https://e-hentai.org/?next=2899100">Next &gt;</a>
            <table class="itg glte">
              <tr>
                <td class="gl1e"><div style="width:250px"><a href="https://e-hentai.org/g/3001234/abcdef1234/"><img src="https://ehgt.org/t/ab/cd/cover1.jpg" /></a></div></td>
                <td class="gl2e">
                  <div class="gl3e">
                    <div class="cn">Doujinshi</div>
                    <div id="posted_3001234">2026-12-20 12:30</div>
                    <div class="ir" style="background-position:-16px -1px"></div>
                    <div><a href="https://e-hentai.org/uploader/Alice">Alice</a></div>
                    <div>42 pages</div>
                  </div>
                  <div class="gl4e">
                    <a href="https://e-hentai.org/g/3001234/abcdef1234/"><div class="glink">[C108] Sample Doujinshi [Chinese]</div></a>
                    <div class="gt" title="language:chinese">chinese</div>
                    <div class="gt" title="female:stockings">stockings</div>
                  </div>
                </td>
              </tr>
            </table>
            </body></html>
        """.trimIndent()

        val page = EhHtmlParser.parseGalleryList(html)
        assertEquals(1, page.items.size)
        val item = page.items.first()
        assertEquals(3001234L, item.gid)
        assertEquals("abcdef1234", item.token)
        assertEquals(EhCategory.DOUJINSHI, item.category)
        assertEquals("Alice", item.uploader)
        assertEquals(42, item.pages)
        assertEquals(4.0f, item.rating, 0.01f)
        assertEquals("chinese", item.language)
        assertEquals("2899100", page.nextCursor)
        assertEquals(2, item.tags.size)
    }

    @Test
    fun parsesGalleryDetailWithSpriteThumbnailsAndTags() {
        val html = """
            <html><body>
              <h1 id="gn">Sample Gallery EN</h1>
              <h1 id="gj">サンプルギャラリー</h1>
              <div id="gdc"><div class="cs">Manga</div></div>
              <div id="gd1"><div style="width:250px;height:350px;background:transparent url(https://ehgt.org/cover.jpg) 0 0 no-repeat"></div></div>
              <div id="gdn"><a href="/uploader/Bob">Bob</a></div>
              <div id="gdd"><table>
                <tr><td class="gdt1">Posted:</td><td class="gdt2">2026-12-21 08:00</td></tr>
                <tr><td class="gdt1">Language:</td><td class="gdt2">Chinese &nbsp;TR</td></tr>
                <tr><td class="gdt1">File Size:</td><td class="gdt2">64.2 MiB</td></tr>
                <tr><td class="gdt1">Length:</td><td class="gdt2">35 pages</td></tr>
                <tr><td class="gdt1">Favorited:</td><td class="gdt2">1280 times</td></tr>
              </table></div>
              <table><tr><td id="rating_label">Average: 4.82</td></tr></table>
              <span id="rating_count">312</span>
              <div id="taglist"><table>
                <tr><td class="tc">language:</td><td><div class="gt"><a href="#">chinese</a></div><div class="gt"><a href="#">translated</a></div></td></tr>
                <tr><td class="tc">artist:</td><td><div class="gt"><a href="#">test_artist</a></div></td></tr>
              </table></div>
              <table class="ptt"><tr><td><a href="?p=0">1</a></td><td><a href="?p=1">2</a></td></tr></table>
              <div id="gdt">
                <a href="https://e-hentai.org/s/aa11bb22cc/3001234-1">
                  <div style="width:100px;height:144px;background:transparent url(https://ehgt.org/m/001/sprite_00.jpg) -0px 0 no-repeat"></div>
                </a>
                <a href="https://e-hentai.org/s/dd33ee44ff/3001234-2">
                  <div style="width:100px;height:144px;background:transparent url(https://ehgt.org/m/001/sprite_00.jpg) -100px 0 no-repeat"></div>
                </a>
              </div>
            </body></html>
        """.trimIndent()

        val detail = EhHtmlParser.parseGalleryDetail(html, 3001234L, "abcdef1234", 0)
        assertEquals("Sample Gallery EN", detail.title)
        assertEquals("サンプルギャラリー", detail.titleJpn)
        assertEquals(EhCategory.MANGA, detail.category)
        assertEquals("https://ehgt.org/cover.jpg", detail.coverUrl)
        assertEquals("Chinese", detail.language)
        assertEquals(35, detail.pages)
        assertEquals(4.82f, detail.rating, 0.01f)
        assertEquals(2, detail.previewPageCount)
        assertEquals(listOf("chinese", "translated"), detail.tagsByNamespace["language"])
        assertEquals(2, detail.pageTokens.size)
        val sprite2 = detail.pageTokens[1].sprite
        assertNotNull(sprite2)
        assertEquals(100, sprite2!!.x)
        assertEquals(0, sprite2.y)
        assertEquals(100, sprite2.width)
        assertEquals(144, sprite2.height)
    }

    @Test
    fun parsesSinglePageShowkeyNlAndImageLimits() {
        val pageHtml = """
            <html><head><script>var showkey="sk_998877";</script></head><body>
              <div id="i2"><div>001.jpg :: 1280 x 1800 :: 420.5 KiB</div></div>
              <img id="img" src="https://node1.hath.network:443/h/abc/keystamp=1/001.jpg" />
              <a id="loadfail" href="#" onclick="return nl('12345-67890')">Click here if the image fails loading</a>
              <div id="i7"><a href="https://e-hentai.org/fullimg/3001234/1/full.png">Download original</a></div>
            </body></html>
        """.trimIndent()

        val resolved = EhHtmlParser.parseSinglePageHtml(pageHtml, 3001234L, "aa11bb22cc", 1)
        assertEquals("sk_998877", resolved.showkey)
        assertEquals("12345-67890", resolved.reloadNl)
        assertEquals(1280, resolved.width)
        assertEquals(1800, resolved.height)
        assertEquals("https://e-hentai.org/fullimg/3001234/1/full.png", resolved.originUrl)

        val homeHtml = """
            <p>You are currently at <strong>125</strong> towards a limit of <strong>5000</strong>.</p>
            <p>Reset Cost: <strong>1,250</strong> GP</p>
        """.trimIndent()
        val limits = EhHtmlParser.parseImageLimits(homeHtml)
        assertNotNull(limits)
        assertEquals(125, limits!!.current)
        assertEquals(5000, limits.maximum)
        assertEquals(1250, limits.resetCost)
        assertEquals(4875, limits.remaining)
    }

    @Test
    fun detectsSadPandaIpBanAndQuota509() {
        assertThrows(EhSadPandaException::class.java) {
            EhHtmlParser.checkBlockingErrors("binary", "image/gif", isExHentai = true)
        }
        assertThrows(EhIpBannedException::class.java) {
            EhHtmlParser.checkBlockingErrors("Your IP address has been temporarily banned for excessive pageloads.", "text/html")
        }
        assertThrows(EhQuotaExceededException::class.java) {
            EhHtmlParser.checkBlockingErrors("You have exceeded your image viewing limits.", "text/html")
        }
        assertThrows(EhQuotaExceededException::class.java) {
            EhHtmlParser.parseSinglePageHtml(
                "<img id=\"img\" src=\"https://ehgt.org/g/509.gif\"/>",
                3001234L,
                "aa11bb22cc",
                1,
            )
        }
        // Comment mentioning 509.gif must NOT falsely trigger quota exception on gallery pages
        EhHtmlParser.checkBlockingErrors("<div>People talking about 509.gif limits</div>", "text/html")
        assertTrue(true)
    }

    @Test
    fun parsesCommentsApiKeyParentVersionsFavoritesFoldersAndTorrents() {
        val detailHtml = """
            <html><head><script>var apikey="deadbeef1234"; var apiuid=98765;</script></head><body>
              <h1 id="gn">Full Detail Test</h1>
              <div id="gdd"><table>
                <tr><td class="gdt1">Parent:</td><td class="gdt2"><a href="https://e-hentai.org/g/111222/aabbccdd11/">111222</a></td></tr>
                <tr><td class="gdt1">Length:</td><td class="gdt2">12 pages</td></tr>
              </table></div>
              <div id="gnd"><a href="https://e-hentai.org/g/333444/eeff001122/">Newer Version v2</a></div>
              <div id="gd5"><p class="g2"><a href="#">Torrent Download (2)</a></p></div>
              <div id="fav"><div class="i" style="background-position:0px -40px"></div></div>
              <a id="favoritelink">Best Collection</a>
              <div id="cdiv">
                <div class="c1">
                  <div class="c3">Posted on 27 December 2026, 12:00 by <a href="#">UploaderA</a></div>
                  <div class="c4">Uploader Comment</div>
                  <div class="c6" id="comment_0">Official Chinese translation note</div>
                </div>
                <div class="c1">
                  <div class="c3">Posted on 27 December 2026, 13:00 by <a href="#">ReaderB</a></div>
                  <div class="c4"><a href="#" onclick="vote_comment(556677, 1)">Vote+</a></div>
                  <div class="c5">Score <span id="comment_score_556677">+18</span></div>
                  <div class="c6" id="comment_556677">Amazing art quality!</div>
                </div>
              </div>
            </body></html>
        """.trimIndent()
        val detail = EhHtmlParser.parseGalleryDetail(detailHtml, 222333L, "tok222", 0)
        assertEquals("deadbeef1234", detail.apiKey)
        assertEquals(98765L, detail.apiUid)
        assertEquals(2, detail.torrentCount)
        assertEquals(2, detail.favoriteSlot)
        assertEquals("Best Collection", detail.favoriteName)
        assertEquals(111222L, detail.parentLink?.gid)
        assertEquals(1, detail.newerVersions.size)
        assertEquals(333444L, detail.newerVersions.first().gid)
        assertEquals(2, detail.comments.size)
        assertTrue(detail.comments[0].isUploader)
        assertEquals(556677L, detail.comments[1].id)
        assertEquals(18, detail.comments[1].score)
        assertTrue(detail.comments[1].canVote)

        val favHtml = """
            <html><body>
              <div class="fp"><div>42</div><div class="i"></div><div>Favorites 0</div></div>
              <div class="fp"><div>7</div><div class="i"></div><div>My Favorites</div></div>
              <table class="itg"></table>
            </body></html>
        """.trimIndent()
        val favPage = EhHtmlParser.parseFavoritesPage(favHtml)
        assertEquals(2, favPage.folders.size)
        assertEquals(42, favPage.folders[0].count)
        assertEquals("My Favorites", favPage.folders[1].name)

        val torrentHtml = """
            <html><body><table>
              <tr><td>Posted: 2026-12-27 10:00</td><td>Size: 120.5 MiB</td><td>Seeds: 14</td><td>Peers: 2</td><td>Downloads: 88</td></tr>
              <tr><td>Uploader: Alice</td><td><a href="https://ehtracker.org/get/123/0123456789abcdef0123456789abcdef01234567.torrent">Sample.zip</a></td></tr>
            </table></body></html>
        """.trimIndent()
        val torrents = EhHtmlParser.parseGalleryTorrents(torrentHtml)
        assertEquals(1, torrents.size)
        assertEquals("Sample.zip", torrents.first().name)
        assertEquals(14, torrents.first().seeds)
        assertTrue(torrents.first().magnetUri.startsWith("magnet:?xt=urn:btih:0123456789abcdef"))
    }
}
