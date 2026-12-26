package com.carai.app.core

import com.carai.app.core.bridge.FakeNativeChannel
import com.carai.app.core.bridge.NativeStorageService
import com.carai.app.core.log.LogLevel
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.getOrNull
import com.carai.app.core.storage.FakeStorageService
import com.carai.app.core.storage.NativeStorageUsage
import com.carai.app.core.storage.StorageKind
import com.carai.app.core.util.Formats
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.builtins.serializer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StorageManagerTest {
    private val service = FakeStorageService(NativeStorageUsage(image = 100, web = 20, dirs = listOf(1, 2, 3, 4, 5, 40), app = 1_000, free = 5, total = 9))
    private val core = CoreGraph.forTest(storageService = service)

    @Test
    fun everythingThatIsNotACacheCountsAsOther() = runTest {
        core.cache.put("a", "x", String.serializer())
        val data = core.cache.stats().chars.toLong()
        val usage = core.storage.usage().getOrNull()!!
        assertEquals(15, usage.sizes[StorageKind.TEMP])
        assertEquals(40, usage.sizes[StorageKind.LOG])
        assertEquals(1_000 - 100 - 20 - 15 - 40 - data, usage.sizes[StorageKind.OTHER])
        assertEquals(1_000, usage.appBytes)
        assertEquals(120, usage.of(setOf(StorageKind.IMAGE, StorageKind.WEB)))
        assertFalse(StorageKind.OTHER.clearable)
    }

    @Test
    fun clearsOnlyWhatWasPicked() = runTest {
        core.cache.put("a", "x", String.serializer())
        core.fileLog.log(LogLevel.INFO, "T", "日志", null)
        core.fileLog.flush()
        core.storage.clear(setOf(StorageKind.TEMP, StorageKind.IMAGE))
        with(service.cleaned.single()) {
            assertTrue(image && !web && dirs.any { it.endsWith("/picked") })
            assertFalse(dirs.any { it == core.fileLog.dir })
        }
        assertNotNull(core.cache.getEntry("a", String.serializer()))
        core.storage.clear(setOf(StorageKind.DATA, StorageKind.LOG))
        assertEquals(1, service.cleaned.size, "这两类在共享层清，不用调原生")
        assertNull(core.cache.getEntry("a", String.serializer()))
        assertTrue(core.fileLog.export().isEmpty())
        core.storage.cleanOldTempFiles()
        assertTrue(service.cleaned.last().olderThanMs > 0)
    }

    @Test
    fun protocolRoundTrip() = runTest {
        val ch = FakeNativeChannel()
            .onAsync("KRStorageModule.usage") { _, emit -> emit("""{"ok":true,"image":1,"web":2,"dirs":[3,4],"app":5000000000,"free":6,"total":7}""") }
            .onAsync("KRStorageModule.clean") { _, emit -> emit("""{"ok":false,"code":"io","message":"忙"}""") }
        val s = NativeStorageService(ch)
        assertEquals(NativeStorageUsage(1, 2, listOf(3, 4), 5_000_000_000, 6, 7), s.usage(listOf("/a", "/b")).getOrNull())
        assertEquals("忙", s.clean(listOf("/a"), web = true).errorOrNull()?.message)
        assertTrue("\"web\":true" in ch.callsOf("KRStorageModule", "clean").single().params)
    }

    @Test
    fun fileSizeText() {
        assertEquals(listOf("0 KB", "1.5 KB", "5 MB", "120 MB", "2.3 GB"), listOf(0L, 1_536L, 5L shl 20, 120L shl 20, 2_469_606_195L).map { Formats.fileSize(it) })
    }
}
