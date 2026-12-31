package com.igonso.app

import android.graphics.Bitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.igonso.app.data.IgonsoEngine
import com.igonso.eh.model.EhAuthCookie
import com.igonso.eh.model.EhNetworkConfig
import com.igonso.eh.model.EhProxyConfig
import com.igonso.eh.model.EhProxyType
import com.igonso.eh.model.EhRoutingMode
import com.igonso.eh.model.EhSite
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

@RunWith(AndroidJUnit4::class)
class IgonsoAndroidEngineInstrumentedTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun browseHeaderSearchAndFilterEntryWork() {
        composeRule.onNodeWithText("热门").assertIsDisplayed()
        composeRule.onNodeWithText("最新").assertIsDisplayed()
        composeRule.onNodeWithText("榜单").assertIsDisplayed()
        composeRule.onNodeWithTag("browse_filter_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("browse_search_btn").performClick()
        composeRule.onNodeWithTag("search_input_field").assertIsDisplayed()
        composeRule.onNodeWithTag("search_image_lookup_btn").performClick()
        composeRule.onNodeWithText("官方以图搜本 (Image Lookup)").assertIsDisplayed()
    }

    @Test
    fun settingsStoreAndAndroidPageDecoderWorkOnDevice() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val engine = IgonsoEngine(ctx)
        val prevCfg = engine.settings.loadNetworkConfig()
        val prevCookie = engine.settings.loadAuthCookie()
        val tempImg = File(ctx.cacheDir, "test_decode_page.png")

        try {
            val expectedCfg = EhNetworkConfig(
                site = EhSite.EX_HENTAI,
                routingMode = EhRoutingMode.SPLIT_CONTROL_PROXY_HATH_DIRECT,
                proxy = EhProxyConfig(EhProxyType.SOCKS5, "127.0.0.1", 10808),
                dohEnabled = true,
                dohServerId = "alidns",
                customHostIps = mapOf("exhentai.org" to listOf("178.175.128.252")),
            )
            engine.updateNetworkConfig(expectedCfg)
            val reloaded = engine.settings.loadNetworkConfig()
            assertEquals(EhSite.EX_HENTAI, reloaded.site)
            assertEquals(EhRoutingMode.SPLIT_CONTROL_PROXY_HATH_DIRECT, reloaded.routingMode)
            assertEquals("10808", reloaded.proxy.port.toString())
            assertEquals(listOf("178.175.128.252"), reloaded.customHostIps["exhentai.org"])

            engine.updateAuthCookie(EhAuthCookie("999", "passhash", "ig_val"))
            assertTrue(engine.settings.loadAuthCookie().hasExAccess)

            // Verify ImageDecoder high-res hardware decoding on a synthetic 600x800 PNG
            val srcBmp = Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888)
            FileOutputStream(tempImg).use { srcBmp.compress(Bitmap.CompressFormat.PNG, 90, it) }
            srcBmp.recycle()

            val decoded = engine.decodeReaderMedia(12345L, 1, tempImg)
            assertNotNull(decoded)
            assertNotNull(decoded?.bitmap)
            assertEquals(600, decoded!!.sourceWidth)
            assertEquals(800, decoded.sourceHeight)
        } finally {
            tempImg.delete()
            engine.updateNetworkConfig(prevCfg)
            engine.updateAuthCookie(prevCookie)
        }
    }
}
