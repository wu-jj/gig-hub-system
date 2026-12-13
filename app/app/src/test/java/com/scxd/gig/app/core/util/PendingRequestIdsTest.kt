package com.scxd.gig.app.core.util

import com.scxd.gig.app.data.model.PurchaseApplyRequest
import com.scxd.gig.app.data.model.PurchaseApproveRequest
import com.scxd.gig.app.data.model.PurchaseItemRequest
import com.scxd.gig.app.data.model.RepairCreateRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** 弱网时只对相同的业务命令复用请求号，不能把前一条操作误认成当前结果。 */
class PendingRequestIdsTest {

    @Test
    fun 修改报修内容不串用第一次提交的结果() {
        val ids = PendingRequestIds<RepairCreateRequest>()
        val original = RepairCreateRequest("", "MACHINE", machineId = 1, faultDescription = "异响",
            assignType = "DESIGNATED", assigneeId = 5)
        val key = ids.forCommand(original)
        assertNotEquals(key, ids.forCommand(original.copy(assigneeId = 6)))
        assertNotEquals(key, ids.forCommand(original.copy(faultDescription = "停机")))
        assertEquals(key, ids.forCommand(original.copy()))
        ids.clear()
        assertNotEquals(key, ids.forCommand(original))
    }

    @Test
    fun 采购数量与审批结论变更均视为新请求() {
        val ids = PendingRequestIds<Any>()
        val item = PurchaseItemRequest("轴承", "6204", 1.0, "个", "更换")
        val order = PurchaseApplyRequest("", "WO-01", 1, items = listOf(item))
        val changed = order.copy(items = listOf(item.copy(quantity = 2.0)))
        assertNotEquals(ids.forCommand(order), ids.forCommand(changed))
        assertEquals(ids.forCommand(order), ids.forCommand(order.copy(items = listOf(item.copy()))))
        val approval = PurchaseApproveRequest("", "PR-01", 3, "APPROVED")
        assertNotEquals(ids.forCommand(approval), ids.forCommand(approval.copy(result = "REJECTED", reason = "数量有误")))
    }
}
