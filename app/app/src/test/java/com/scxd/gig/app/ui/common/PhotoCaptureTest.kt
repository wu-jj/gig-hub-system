package com.scxd.gig.app.ui.common

import androidx.lifecycle.SavedStateHandle
import com.scxd.gig.app.ui.navigation.Routes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhotoCaptureTest {

    @Test
    fun `跨日恢复拍照页仍按快门时间生成草稿并保留原操作者`() {
        val source = SavedStateHandle()
        val path = "/photos/arrival.jpg"
        val shotAt = "2026-12-13T23:59:59"
        val request = CaptureRequest("维修到岗照", "ARRIVAL", "A-07", roundNo = 2, ownerUserId = 8L)
        source.prepareCapture(request)
        source.completeCapture(path, shotAt)

        val restored = SavedStateHandle(source.keys().associateWith { source.get<Any?>(it) })
        assertEquals(path, restored.get<String>(Routes.RESULT_CAPTURED_PATH))
        val result = requireNotNull(restored.consumeCapture(path))
        assertEquals(request.copy(shotAt = shotAt), result)
        val draft = requireNotNull(result.toPhotoDraft(path, "REPAIR", "R1", "https://example.test/"))
        assertEquals(shotAt, draft.shotAt)
        assertEquals(8L, draft.ownerUserId)
        assertEquals("A-07", draft.machineCode)
        assertNull(restored.consumeCapture(path))
    }

    @Test
    fun `重新拍摄后只使用新照片的快门时间`() {
        val source = SavedStateHandle()
        val request = CaptureRequest("调试工位照", "STATION", dispatchNo = 3)
        source.prepareCapture(request)
        source.completeCapture("/photos/old.jpg", "2026-12-13T23:59:59")
        source.prepareCapture(request)
        source.completeCapture("/photos/new.jpg", "2026-12-14T00:00:01")

        assertNull(source.consumeCapture("/photos/old.jpg"))
        assertEquals("2026-12-14T00:00:01", source.consumeCapture("/photos/new.jpg")?.shotAt)
    }

    @Test
    fun `返回后从发起页取回调试批次和轮次且仅消费一次`() {
        val source = SavedStateHandle()
        val request = CaptureRequest(
            caption = "工位照",
            stage = "STATION",
            machineCode = "M-01",
            roundNo = 2,
            dispatchNo = 3
        )
        source.prepareCapture(request)
        val path = "/photos/station.jpg"
        source[Routes.RESULT_CAPTURED_PATH] = path

        assertEquals(request, source.consumeCapture(path))
        assertNull(source.consumeCapture(path))
    }

    @Test
    fun `不同栈项和已替换路径不会消费原拍照目标`() {
        val source = SavedStateHandle()
        val otherScreen = SavedStateHandle()
        val request = CaptureRequest(caption = "维修到岗照", stage = "ARRIVAL", roundNo = 5)
        source.prepareCapture(request)
        val path = "/photos/arrival.jpg"
        source[Routes.RESULT_CAPTURED_PATH] = path

        assertNull(otherScreen.consumeCapture(path))
        assertNull(source.consumeCapture("/photos/other.jpg"))
        assertEquals(request, source.consumeCapture(path))
    }

    @Test
    fun `新拍摄会替换旧目标且保留采购版本`() {
        val source = SavedStateHandle()
        source.prepareCapture(CaptureRequest(caption = "采购佐证", stage = "PURCHASE_EVIDENCE", purchaseVersion = 1))
        val oldPath = "/photos/old.jpg"
        source[Routes.RESULT_CAPTURED_PATH] = oldPath
        val request = CaptureRequest(caption = "到货凭证", stage = "ARRIVED", purchaseVersion = 2)

        source.prepareCapture(request)
        assertNull(source.consumeCapture(oldPath))
        val path = "/photos/arrived.jpg"
        val shotAt = "2026-12-14T09:30:00"
        source.completeCapture(path, shotAt)

        val result = requireNotNull(source.consumeCapture(path))
        assertEquals(request.copy(shotAt = shotAt), result)
        val draft = requireNotNull(result.toPhotoDraft(path, "PURCHASE", "P1", "https://example.test/"))
        assertEquals(2, draft.purchaseVersion)
        assertEquals(shotAt, draft.shotAt)
    }

    @Test
    fun `补拍保留原附件与原因水印编号独立于上传字段`() {
        val source = SavedStateHandle()
        val request = CaptureRequest(
            caption = "补拍",
            stage = "SUPPLEMENT",
            machineCode = "M-01",
            uploadMachineCode = null,
            roundNo = 2,
            dispatchNo = 3,
            relatedOriginalNo = "A-20",
            supplementReason = "原图不清晰"
        )
        source.prepareCapture(request)
        val path = "/photos/supplement.jpg"
        val shotAt = "2026-12-14T09:45:00"
        source.completeCapture(path, shotAt)

        val result = requireNotNull(source.consumeCapture(path))
        assertEquals(request.copy(shotAt = shotAt), result)
        val draft = requireNotNull(result.toPhotoDraft(path, "DEBUG", "D1", "https://example.test/"))
        assertEquals("A-20", draft.relatedOriginalNo)
        assertEquals("原图不清晰", draft.supplementReason)
        assertNull(draft.machineCode)
        assertEquals(shotAt, draft.shotAt)
    }
}
