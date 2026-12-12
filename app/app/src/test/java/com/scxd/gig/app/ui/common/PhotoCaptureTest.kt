package com.scxd.gig.app.ui.common

import androidx.lifecycle.SavedStateHandle
import com.scxd.gig.app.ui.navigation.Routes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhotoCaptureTest {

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
        source[Routes.RESULT_CAPTURED_PATH] = path

        assertEquals(request, source.consumeCapture(path))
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
        source[Routes.RESULT_CAPTURED_PATH] = path

        assertEquals(request, source.consumeCapture(path))
    }
}
