package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.media.FakeMediaLibrary
import com.carai.app.core.media.MediaAsset
import com.carai.app.core.media.MediaLimits
import com.carai.app.core.media.PickedImage
import com.carai.app.core.media.PickedVideo
import com.carai.app.core.permission.FakePermissionService
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.getOrNull
import com.carai.app.domain.media.MediaPickerViewModel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MediaPickerViewModelTest {
    private val library = FakeMediaLibrary(List(200) { i -> MediaAsset("a$i", "u$i", isVideo = i % 10 == 9, durationMs = if (i % 10 == 9) i * 1_000L else 0) })
    private val permission = FakePermissionService()
    private val core = CoreGraph.forTest(mediaLibrary = library, permissionService = permission)

    private fun test(block: suspend TestScope.() -> Unit) = runTest(UnconfinedTestDispatcher()) { block() }
    private fun TestScope.mediaPickerViewModel(limits: MediaLimits = MediaLimits(maxImages = 3, maxVideos = 1, maxTotal = 3)) = MediaPickerViewModel(limits, backgroundScope, core.mediaLibrary)
    private val MediaPickerViewModel.items get() = assets.value.state.value.items
    private val MediaPickerViewModel.photos get() = items.filter { !it.isVideo }
    private val MediaPickerViewModel.selected get() = state.value.selected.map { it.id }

    @Test
    fun deniedThenAllowedInSettings() = test {
        permission.grantOnRequest = false
        val vm = mediaPickerViewModel()
        assertIs<AppError.PermissionDenied>(vm.state.value.error)
        assertNull(vm.state.value.album)
        permission.grantOnRequest = true
        vm.open()
        assertNull(vm.state.value.error)
        assertTrue(vm.items.isNotEmpty())
    }

    @Test
    fun photosVideosAndTotalAreLimitedSeparately() = test {
        val vm = mediaPickerViewModel()
        val videos = vm.items.filter { it.isVideo }
        assertNull(vm.toggle(videos[0]))
        assertNotNull(vm.toggle(videos[1]), "视频只能一个")
        assertFalse(vm.selectable(videos[1]))
        assertTrue(vm.selectable(videos[0]), "已选的要能取消")
        assertNull(vm.toggle(vm.photos[0]))
        assertNull(vm.toggle(vm.photos[1]))
        assertNotNull(vm.toggle(vm.photos[2]), "照片没满，但一共满了")
        assertEquals(listOf(videos[0].id, vm.photos[0].id, vm.photos[1].id), vm.selected)
        vm.toggle(videos[0])
        assertNull(vm.toggle(vm.photos[2]))
        assertNotNull(vm.toggle(vm.photos[3]), "照片也满了")
    }

    @Test
    fun longAndLargeVideosAreRefused() = test {
        val limits = MediaLimits(maxVideos = 9, maxVideoSeconds = 20, maxVideoBytes = 100)
        assertNull(limits.refuse(emptyList(), MediaAsset("a", "", true, 20_900, 100)))
        assertNotNull(limits.refuse(emptyList(), MediaAsset("a", "", true, 21_000)))
        assertNotNull(limits.refuse(emptyList(), MediaAsset("a", "", true, 1_000, 101)))
    }

    /** 换头像：点另一张就换过去，不用先取消 */
    @Test
    fun singleSelectionIsReplaced() = test {
        val vm = mediaPickerViewModel(MediaLimits(maxImages = 1))
        assertTrue(vm.items.none { it.isVideo }, "不能选视频时不显示视频")
        vm.toggle(vm.photos[0])
        assertTrue(vm.selectable(vm.photos[1]))
        assertNull(vm.toggle(vm.photos[1]))
        assertEquals(listOf(vm.photos[1].id), vm.selected)
    }

    @Test
    fun pagesAlbumsAndKeepsSelectionAcrossThem() = test {
        val vm = mediaPickerViewModel()
        vm.toggle(vm.photos[0])
        val first = vm.items.size
        vm.assets.value.loadMore()
        assertTrue(vm.items.size > first)
        assertEquals(vm.items.map { it.id }.distinct().size, vm.items.size)
        vm.show(vm.state.value.albums.first { it.id == "videos" })
        assertTrue(vm.items.isNotEmpty() && vm.items.all { it.isVideo })
        assertEquals(listOf("a0"), vm.selected, "换相册不影响已经选的")
    }

    @Test
    fun takenPhotoComesFirstAndIsNotExportedAgain() = test {
        val vm = mediaPickerViewModel()
        vm.toggle(vm.photos[1])
        val taken = PickedImage("/tmp/taken.jpg", 1, 1, 1)
        assertNull(vm.add(taken))
        vm.show(vm.state.value.albums.last())
        assertEquals("taken:/tmp/taken.jpg", vm.items.first().id, "换相册后还在，能取消")
        val progress = mutableListOf<Int>()
        val result = vm.finish { done, _ -> progress += done }.getOrNull()!!
        assertEquals(listOf("/tmp/a1.jpg", taken.path), result.map { it.path }, "按选的顺序")
        assertEquals(listOf("a1"), library.exported)
        assertEquals(listOf(0, 1), progress)
    }

    @Test
    fun failedExportContinuesFromWhereItStopped() = test {
        val vm = mediaPickerViewModel()
        vm.photos.take(2).forEach { vm.toggle(it) }
        vm.toggle(vm.items.first { it.isVideo })
        library.broken = "a1"
        assertIs<AppResult.Failure>(vm.finish { _, _ -> })
        library.broken = null
        assertIs<PickedVideo>(vm.finish { _, _ -> }.getOrNull()!!.last())
        assertEquals(listOf("a0", "a1", "a9"), library.exported, "已经复制好的不重来")
    }

    @Test
    fun choosingMoreReloads() = test {
        library.limited = true
        library.assets = library.assets.take(2)
        val vm = mediaPickerViewModel()
        assertTrue(vm.state.value.limited)
        library.assets = library.assets + MediaAsset("new", "n")
        vm.chooseMore()
        assertEquals(1, library.choseMore)
        assertEquals(3, vm.items.size)
    }

    @Test
    fun emptyAlbumIsNotAnError() = test {
        library.assets = emptyList()
        val vm = mediaPickerViewModel()
        assertNull(vm.state.value.error)
        assertTrue(vm.assets.value.state.value.isEmpty)
    }
}
