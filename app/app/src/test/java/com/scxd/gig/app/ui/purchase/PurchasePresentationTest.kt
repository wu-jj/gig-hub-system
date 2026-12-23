package com.scxd.gig.app.ui.purchase

import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.constant.Roles
import com.scxd.gig.app.data.model.AttachmentDto
import com.scxd.gig.app.data.model.PageResult
import com.scxd.gig.app.data.model.PurchaseItemDto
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
    @Test
    fun `数量去掉小数尾零并保留历史精度`() {
        assertEquals("2", displayPurchaseQuantity("2.000"))
        assertEquals("1000", displayPurchaseQuantity("1000.000"))
        assertEquals("2.015", displayPurchaseQuantity("2.0150"))
        assertEquals("0.00001", displayPurchaseQuantity("0.00001"))
        assertEquals("—", displayPurchaseQuantity(null))
    }

    private val original = PurchaseOrderDto(
        purchaseNo = "P1", workshopId = 8, requesterId = 1, currentReceiverId = 2, version = 1,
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
        val receiver = UserVo(workshopId = 8, userId = 2, roles = listOf(Roles.REPAIRER),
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
        val supervisor = UserVo(workshopId = 8, userId = 3, roles = listOf(Roles.REPAIR_SUPERVISOR),
            permissionCodes = listOf(Perm.PURCHASE_ARRIVE, Perm.ATTACHMENT_UPLOAD))
        val detail = PurchaseOrderDetailDto(order = original.copy(status = "PROCURING"))
        assertTrue(computeActions(detail, supervisor).arrivedPhoto)
        assertFalse(computeActions(detail, supervisor).arrive)
        val photo = AttachmentDto(stage = STAGE_ARRIVED, bizNo = "P1", purchaseVersion = 1, syncStatus = "CONFIRMED")
        val ready = detail.copy(attachments = listOf(photo))
        assertTrue(computeActions(ready, supervisor).arrive)
        assertFalse(computeActions(ready.copy(managementActions = emptyList()), supervisor).arrive)
        assertFalse(computeActions(ready.copy(managementActions = listOf("ARRIVE")), supervisor).arrivedPhoto)
        for (other in listOf(photo.copy(bizNo = "P2"), photo.copy(purchaseVersion = 2), photo.copy(syncStatus = "PENDING"))) {
            assertFalse(computeActions(detail.copy(attachments = listOf(other)), supervisor).arrive)
        }
    }

    @Test
    fun `交接暂停时原申请人不能上传佐证重提或领用`() {
        val user = UserVo(workshopId = 8, userId = 1, roles = listOf(Roles.REPAIRER),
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

    @Test
    fun `主任或主管任一审批后不可重复且仅主管能开始采购`() {
        val pending = PurchaseOrderDetailDto(order = original.copy(status = "PENDING_APPROVAL"))
        val approved = pending.copy(order = original.copy(status = "APPROVED"))
        val director = UserVo(userId = 3, workshopId = 8, roles = listOf(Roles.WORKSHOP_DIRECTOR),
            permissionCodes = listOf(Perm.PURCHASE_APPROVE, Perm.PURCHASE_PROCURE))
        val supervisor = director.copy(roles = listOf(Roles.REPAIR_SUPERVISOR))
        for (user in listOf(director, supervisor)) {
            assertTrue(computeActions(pending, user).approve)
            assertFalse(computeActions(approved, user).approve)
            assertFalse(computeActions(pending, user.copy(workshopId = 9)).approve)
            assertFalse(computeActions(pending, user.copy(workshopId = null)).approve)
            assertFalse(computeActions(pending, user.copy(permissionCodes = emptyList())).approve)
        }
        assertFalse(computeActions(approved, director).procure)
        assertTrue(computeActions(approved, supervisor).procure)
        assertFalse(computeActions(approved, supervisor.copy(workshopId = 9)).procure)
    }

    @Test
    fun `明确批准才可不填说明且驳回必须给出非空原因`() {
        assertFalse(validPurchaseDecision("", null))
        assertTrue(validPurchaseDecision("APPROVED", null))
        assertFalse(validPurchaseDecision("REJECTED", null))
        assertFalse(validPurchaseDecision("REJECTED", ""))
        assertFalse(validPurchaseDecision("REJECTED", "\n\t"))
        assertTrue(validPurchaseDecision("REJECTED", "规格不符"))
        assertFalse(validPurchaseDecision("REJECTED", "  "))
        assertFalse(validPurchaseDecision("其他", "规格不符"))
    }

    @Test
    fun `仅同单最新驳回版本可回填明细且单位默认件`() {
        val rejected = original.copy(repairNo = "R1")
        val item = PurchaseItemDto(name = "轴承", specification = "6301", quantity = "2.500",
            unit = "套", purpose = "更换磨损件")
        val detail = PurchaseOrderDetailDto(order = rejected, items = listOf(item, item.copy(unit = null, quantity = "2.000")))
        val drafts = detail.rejectedItems("R1", "P1")
        assertEquals(PurchaseApplyViewModel.ItemDraft("轴承", "6301", "2.500", "套", "更换磨损件"), drafts.first())
        assertEquals("件", drafts[1].unit)
        assertEquals("2", drafts[1].quantity)
        assertEquals("件", PurchaseApplyViewModel.ItemDraft().unit)
        assertTrue(detail.rejectedItems("R2", "P1").isEmpty())
        assertTrue(detail.rejectedItems("R1", "P2").isEmpty())
        assertTrue(detail.copy(order = rejected.copy(status = "APPROVED")).rejectedItems("R1", "P1").isEmpty())
        assertTrue(detail.copy(versions = listOf(rejected.copy(version = 2))).rejectedItems("R1", "P1").isEmpty())
        val state = PurchaseApplyViewModel.UiState(items = drafts)
        assertFalse(state.canSubmit)
        assertTrue(state.copy(items = listOf(drafts.first().copy(quantity = "3"), drafts[1])).canSubmit)
        assertFalse(state.copy(items = emptyList()).canSubmit)
        assertFalse(state.copy(items = listOf(drafts[1]), createdPurchaseNo = "P2").canSubmit)
    }

    @Test
    fun `采购用途选填，名称规格及每一行的正整数数量必填`() {
        val draft = PurchaseApplyViewModel.ItemDraft("轴承", "6301", "1")
        assertTrue(draft.valid)
        assertTrue(draft.copy(quantity = "999999999").valid)
        assertFalse(draft.copy(name = " ").valid)
        assertFalse(draft.copy(specification = " ").valid)
        for (value in listOf("", "0", "000", "-2", "0.1", "2.5", "1e3", "+2", "1000000000")) {
            val state = PurchaseApplyViewModel.UiState(items = listOf(draft, draft.copy(quantity = value)))
            assertFalse(value, state.canSubmit)
        }
    }
}
