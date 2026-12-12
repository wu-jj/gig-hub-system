package com.scxd.gig.app.ui.inspection

import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.constant.Roles
import com.scxd.gig.app.data.model.UserVo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import com.scxd.gig.app.data.model.DebugOrderDetailDto
import com.scxd.gig.app.data.model.DebugOrderDto
import com.scxd.gig.app.data.model.DebugRoundDto
import com.scxd.gig.app.data.model.InspectionPoolDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InspectionPoolClaimTest {

    @Test
    fun `领取要求检验员角色和原单详情领取两项权限`() {
        val inspector = UserVo(userId = 12, roles = listOf(Roles.INSPECTOR),
            permissionCodes = listOf(Perm.DEBUG_DETAIL, Perm.DEBUG_CLAIM))
        assertTrue(inspector.canClaimInspection())
        assertFalse(inspector.copy(roles = emptyList()).canClaimInspection())
        assertFalse(inspector.copy(permissionCodes = listOf(Perm.DEBUG_CLAIM)).canClaimInspection())
        assertFalse(inspector.copy(permissionCodes = listOf(Perm.DEBUG_DETAIL)).canClaimInspection())
        assertFalse(inspector.copy(userId = null).canClaimInspection())
    }

    private val card = InspectionPoolDto(orderNo = "DEBUG001", roundNo = 2, dispatchNo = 1)

    private val round = DebugRoundDto(roundNo = 2, dispatchNo = 1, submittedAt = "2026-12-11T10:00:00")

    private val order = DebugOrderDto(
        orderNo = "DEBUG001",
        status = "WAIT_INSPECT",
        currentRoundNo = 2,
        businessVersion = 17
    )

    @Test
    fun `详情同轮未领取时使用当前版本`() {
        assertEquals(17, card.claimVersion(DebugOrderDetailDto(order = order, rounds = listOf(round))))
    }

    @Test
    fun `旧轮次卡片不可领取当前新一轮`() {
        val detail = DebugOrderDetailDto(
            order = order.copy(currentRoundNo = 3),
            rounds = listOf(round, round.copy(roundNo = 3))
        )

        assertNull(card.claimVersion(detail))
    }

    @Test
    fun `同一轮变更派单批次或被另一个人领取后需要刷新`() {
        val reassigned = DebugOrderDetailDto(order = order, rounds = listOf(round.copy(dispatchNo = 2)))
        val claimed = DebugOrderDetailDto(order = order, rounds = listOf(round.copy(claimedBy = 120)))

        assertNull(card.claimVersion(reassigned))
        assertNull(card.claimVersion(claimed))
    }
}
