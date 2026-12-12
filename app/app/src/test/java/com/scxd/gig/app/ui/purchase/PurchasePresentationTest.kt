package com.scxd.gig.app.ui.purchase

import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.constant.Roles
import com.scxd.gig.app.data.model.AttachmentDto
import com.scxd.gig.app.data.model.PageResult
import com.scxd.gig.app.data.model.PurchaseOrderDetailDto
import com.scxd.gig.app.data.model.PurchaseOrderDto
import com.scxd.gig.app.data.model.UserVo
import com.scxd.gig.app.ui.common.PagedState
import com.scxd.gig.app.ui.common.withPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 验证主管列表跨状态合并、历史版本只读和交接后责任人变化。 */
class PurchasePresentationTest {
    private val original = PurchaseOrderDto(
        purchaseNo = "P1", requesterId = 1, currentReceiverId = 2, version = 1,
        status = "REJECTED", submittedAt = "2026-12-09T12:30:00"
    )

    @Test
    fun `旧详情刷新失败或在途时禁止继续操作`() {
        val ready = PurchaseDetailViewModel.UiState(loading = false, detail = PurchaseOrderDetailDto(order = original))
        assertTrue(ready.canAct)
        assertFalse(ready.copy(loading = true).canAct)
        assertFalse(ready.copy(error = "无查看权限").canAct)
        assertFalse(ready.copy(uploading = true).canAct)
        assertFalse(ready.copy(submitting = true).canAct)
        assertFalse(ready.copy(detail = null).canAct)
    }

    @Test
    fun `跟进全部按申请时间重排三组并保留最长分页`() {
        assertEquals(setOf("APPROVED", "PROCURING", "ARRIVED"), FOLLOW_STATUSES)
        val first = original.copy(status = "APPROVED")
        val second = original.copy(purchaseNo = "P2", status = "PROCURING", submittedAt = "2026-12-10T08:30:00")
        val third = original.copy(purchaseNo = "P3", status = "ARRIVED", submittedAt = "2026-12-08T08:30:00")
        val page = mergeFollowPage(listOf(
            PageResult(listOf(first), totalElements = 1, totalPages = 1),
            PageResult(listOf(second), totalElements = 2, totalPages = 2),
            PageResult(listOf(third), totalElements = 1, totalPages = 1)
        ), page = 1, pageSize = 1)
        val list = PagedState<PurchaseOrderDto>().withPage(page, 1).sortFollowOrders()
        assertEquals(4L, list.totalElements)
        assertTrue(list.hasMore)
        assertEquals(listOf(second, first, third), list.items)
        val updated = first.copy(status = "PROCURING")
        val next = mergeFollowPage(listOf(
            PageResult(emptyList(), totalElements = 0, totalPages = 0),
            PageResult(listOf(updated), totalElements = 2, totalPages = 2),
            PageResult(emptyList(), totalElements = 1, totalPages = 1)
        ), page = 2, pageSize = 1)
        val merged = list.withPage(next, 2).sortFollowOrders()
        assertEquals(listOf(second, updated, third), merged.items)
        assertFalse(merged.hasMore)
    }

    @Test
    fun `重提与领用随当前责任人转移且旧版本只读`() {
        val receiver = UserVo(userId = 2, roles = listOf(Roles.REPAIRER),
            permissionCodes = listOf(Perm.PURCHASE_APPLY, Perm.PURCHASE_RECEIVE))
        val requester = receiver.copy(userId = 1)
        val rejected = PurchaseOrderDetailDto(order = original)
        assertTrue(computeActions(rejected, receiver).resubmit)
        assertFalse(computeActions(rejected, requester).resubmit)
        val arrived = rejected.copy(order = original.copy(status = "ARRIVED"))
        assertTrue(computeActions(arrived, receiver).receive)
        assertFalse(computeActions(arrived, requester).receive)
        assertFalse(computeActions(arrived, receiver.copy(permissionCodes = emptyList())).receive)
        assertFalse(computeActions(arrived, receiver.copy(roles = emptyList())).receive)
        val history = rejected.copy(versions = listOf(original, original.copy(version = 2, purchaseNo = "P2")))
        assertEquals(PurchaseActions(), computeActions(history, receiver))
    }

    @Test
    fun `到货凭证确认前仅展示拍照入口`() {
        val supervisor = UserVo(userId = 3, roles = listOf(Roles.REPAIR_SUPERVISOR),
            permissionCodes = listOf(Perm.PURCHASE_ARRIVE, Perm.ATTACHMENT_UPLOAD))
        val detail = PurchaseOrderDetailDto(order = original.copy(status = "PROCURING"))
        assertTrue(computeActions(detail, supervisor).arrivedPhoto)
        assertFalse(computeActions(detail, supervisor).arrive)
        assertTrue(computeActions(detail.copy(attachments = listOf(AttachmentDto(stage = STAGE_ARRIVED))), supervisor).arrive)
    }

    @Test
    fun `交接暂停时原申请人不能上传佐证重提或领用`() {
        val user = UserVo(userId = 1, roles = listOf(Roles.REPAIRER),
            permissionCodes = listOf(Perm.PURCHASE_APPLY, Perm.PURCHASE_RECEIVE, Perm.ATTACHMENT_UPLOAD))
        for (status in listOf("PENDING_APPROVAL", "REJECTED", "ARRIVED")) {
            val detail = PurchaseOrderDetailDto(order = original.copy(status = status, currentReceiverId = null))
            assertEquals(PurchaseActions(), computeActions(detail, user))
        }
        val pending = PurchaseOrderDetailDto(order = original.copy(status = "PENDING_APPROVAL"))
        assertFalse(computeActions(pending, user).evidencePhoto)
        assertTrue(computeActions(pending, user.copy(userId = 2)).evidencePhoto)
    }

    @Test
    fun `摘要仅提取首项并保留精度与单位`() {
        val summary = original.copy(itemCount = 2, itemSummary = "轴承 6301 ×2.50 套；销钉 M6 ×3")
        assertEquals("轴承 6301 等 2 项" to "2.50 套", purchaseSummary(summary))
        assertEquals("采购申请" to null, purchaseSummary(original))
        assertEquals("轴承" to null, purchaseSummary(original.copy(itemSummary = "轴承")))
    }
}
