package com.igonso.app

import com.igonso.app.data.DownloadGalleryTask
import com.igonso.app.data.DownloadStatus
import com.igonso.app.data.RefCountedLruPool
import com.igonso.app.data.store.AtomicJsonFileStore
import com.igonso.app.data.store.DownloadGalleryTaskDto
import com.igonso.app.data.store.OfflineGalleryDetailDto
import com.igonso.app.data.store.StoreEnvelope
import com.igonso.eh.model.EhCategory
import com.igonso.eh.model.GalleryComment
import com.igonso.eh.model.GalleryDetail
import com.igonso.eh.model.GalleryVersionLink
import com.igonso.eh.model.PageTokenEntry
import com.igonso.eh.model.SpriteRegion
import kotlinx.serialization.builtins.ListSerializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class IgonsoV052HardeningTest {

    private class FakeNativeDecoder(val id: Int) {
        private val recycledFlag = AtomicBoolean(false)
        val recycleCount = AtomicInteger(0)
        val isRecycled: Boolean get() = recycledFlag.get()

        fun decodeOrThrow(): Int {
            check(!isRecycled) { "Use-after-recycle on decoder #$id" }
            return id
        }

        fun recycle() {
            recycledFlag.set(true)
            recycleCount.incrementAndGet()
        }
    }

    @Test
    fun `ref counted pool defers recycle on eviction and clear until active leases close`() {
        val pool = RefCountedLruPool<String, FakeNativeDecoder>(
            maxEntries = 2,
            isAlive = { !it.isRecycled },
            onRecycle = { it.recycle() },
        )

        val d1 = FakeNativeDecoder(1)
        val d2 = FakeNativeDecoder(2)
        val d3 = FakeNativeDecoder(3)

        val lease1 = pool.putAndAcquire("k1", d1)
        val lease2 = pool.putAndAcquire("k2", d2)
        // Evicts k1 while lease1 is STILL actively held!
        val lease3 = pool.putAndAcquire("k3", d3)

        assertFalse("Active decoder #1 must NOT be recycled while leased", d1.isRecycled)
        assertEquals(1, lease1.value.decodeOrThrow())

        // Closing lease1 must now immediately recycle evicted decoder #1 exactly once
        lease1.close()
        assertTrue("Evicted decoder #1 must recycle once last lease closes", d1.isRecycled)
        assertEquals(1, d1.recycleCount.get())

        // Clear pool while lease2 & lease3 are still held
        pool.clear()
        assertFalse(d2.isRecycled)
        assertFalse(d3.isRecycled)
        assertEquals(2, lease2.value.decodeOrThrow())
        assertEquals(3, lease3.value.decodeOrThrow())

        lease2.close()
        lease3.close()
        assertTrue(d2.isRecycled)
        assertTrue(d3.isRecycled)
        assertEquals(1, d2.recycleCount.get())
        assertEquals(1, d3.recycleCount.get())
    }

    @Test
    fun `ref counted pool survives 12-thread concurrent eviction and trim stress with zero use-after-recycle`() {
        val created = CopyOnWriteArrayList<FakeNativeDecoder>()
        val nextId = AtomicInteger(0)
        val pool = RefCountedLruPool<String, FakeNativeDecoder>(
            maxEntries = 4,
            isAlive = { !it.isRecycled },
            onRecycle = { it.recycle() },
        )

        val threadCount = 12
        val executor = Executors.newFixedThreadPool(threadCount)
        val latch = CountDownLatch(threadCount)
        val errors = CopyOnWriteArrayList<Throwable>()

        repeat(threadCount) { tid ->
            executor.execute {
                try {
                    for (i in 0 until 250) {
                        val key = "file_${(tid + i) % 9}"
                        val lease = pool.acquire(key) ?: run {
                            val fresh = FakeNativeDecoder(nextId.incrementAndGet())
                            created.add(fresh)
                            pool.putAndAcquire(key, fresh)
                        }
                        lease.use {
                            // Simulate native decodeRegion work while other threads evict & clear
                            it.value.decodeOrThrow()
                            if (i % 17 == 0) Thread.yield()
                            it.value.decodeOrThrow()
                        }
                        if (i % 40 == 0) {
                            pool.clear()
                        }
                    }
                } catch (t: Throwable) {
                    errors.add(t)
                } finally {
                    latch.countDown()
                }
            }
        }

        assertTrue("Stress test timed out", latch.await(20, TimeUnit.SECONDS))
        executor.shutdownNow()
        pool.clear()

        assertTrue("Expected zero concurrency errors, got: ${errors.firstOrNull()}", errors.isEmpty())
        assertTrue("Expected decoders to be created", created.isNotEmpty())
        created.forEach { d ->
            assertTrue("Decoder #${d.id} leaked without recycle", d.isRecycled)
            assertEquals("Decoder #${d.id} recycled != 1 times", 1, d.recycleCount.get())
        }
    }

    @Test
    fun `atomic download index store recovers cleanly from rolling bak when primary is corrupted`() {
        val dir = Files.createTempDirectory("igonso_dl_store_test").toFile()
        try {
            val file = File(dir, "index.json")
            val store = AtomicJsonFileStore(
                targetFile = file,
                serializer = StoreEnvelope.serializer(ListSerializer(DownloadGalleryTaskDto.serializer())),
            )
            val task1 = DownloadGalleryTask(
                gid = 123456L,
                token = "abcdef1234",
                title = "Offline Gallery 1",
                coverUrl = "https://ehgt.org/1.webp",
                categoryName = EhCategory.DOUJINSHI.name,
                rating = 4.5f,
                language = "中文",
                totalPages = 42,
                downloadedPages = 42,
                status = DownloadStatus.COMPLETED,
                updatedAtMs = 1_700_000_000_000L,
            )
            val task2 = task1.copy(gid = 789012L, title = "Offline Gallery 2", status = DownloadStatus.PAUSED, downloadedPages = 10)

            assertTrue(store.write(StoreEnvelope(1, 100L, listOf(DownloadGalleryTaskDto.fromDomain(task1)))))
            assertTrue(store.write(StoreEnvelope(1, 200L, listOf(DownloadGalleryTaskDto.fromDomain(task1), DownloadGalleryTaskDto.fromDomain(task2)))))

            // Corrupt primary index.json -> must fall back seamlessly to index.json.bak!
            file.writeText("{corrupted_half_write")
            val recovered = store.readOrNull()
            assertNotNull(recovered)
            assertEquals(1, recovered!!.data.size)
            assertEquals(123456L, recovered.data.first().toDomain()?.gid)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `offline gallery detail dto round-trips full gallery metadata losslessly`() {
        val dir = Files.createTempDirectory("igonso_dl_detail_test").toFile()
        try {
            val store = AtomicJsonFileStore(
                targetFile = File(dir, "detail.json"),
                serializer = StoreEnvelope.serializer(OfflineGalleryDetailDto.serializer()),
            )
            val detail = GalleryDetail(
                gid = 4435506L,
                token = "deadbeef01",
                title = "Test EN",
                titleJpn = "テスト本",
                category = EhCategory.MANGA,
                coverUrl = "https://ehgt.org/c.webp",
                uploader = "tester",
                posted = "2026-12-29 12:00",
                language = "chinese",
                fileSize = "24.5 MB",
                pages = 32,
                rating = 4.75f,
                ratingCount = 88,
                favoriteCount = 512,
                tagsByNamespace = mapOf("language" to listOf("chinese", "translated")),
                previewPageCount = 2,
                previewsPerPage = 20,
                currentPreviewPage = 0,
                pageTokens = listOf(
                    PageTokenEntry(
                        pageIndex = 1,
                        ptoken = "aabbccddee",
                        sprite = SpriteRegion("https://zurswtyclg.hath.network/cm/1.jpg", 0, 0, 200, 300),
                    ),
                ),
                favoriteSlot = 2,
                favoriteName = "精选",
                parentLink = GalleryVersionLink(111L, "parenttok", "Parent", "2025-01-01", isParent = true),
                newerVersions = listOf(GalleryVersionLink(222L, "newertok", "Newer", "2026-12-29", isParent = false)),
                torrentCount = 3,
                comments = listOf(GalleryComment(99L, "alice", "2026-12-29", 10, true, "Great!", true, 1)),
            )

            assertTrue(store.write(StoreEnvelope(1, 300L, OfflineGalleryDetailDto.fromDomain(detail))))
            val restored = store.readOrNull()?.data?.toDomain()
            assertEquals(detail, restored)
        } finally {
            dir.deleteRecursively()
        }
    }
}
