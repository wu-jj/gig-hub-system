package com.scxd.gig.app.ui.inspection

import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.constant.Roles
import com.scxd.gig.app.core.network.ApiException
import com.scxd.gig.app.data.model.DebugActionResult
import com.scxd.gig.app.data.model.DebugClaimRequest
import com.scxd.gig.app.data.model.DebugOrderDetailDto
import com.scxd.gig.app.data.model.DebugOrderDto
import com.scxd.gig.app.data.model.DebugRoundDto
import com.scxd.gig.app.data.model.InspectionPoolDto
import com.scxd.gig.app.data.model.UserVo
import com.scxd.gig.app.data.repository.verifyClaim
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
        currentDispatchNo = 1,
        businessVersion = 17
    )

    @Test
    fun `详情同轮未领取时使用当前版本`() {
        assertEquals(17, card.claimVersion(DebugOrderDetailDto(order = order, rounds = listOf(round))))
    }

    @Test
    fun `并发写回执均为成功时只有本轮实际领取人收到成功提示`() {
        val request = DebugClaimRequest("claim", "DEBUG001", 2, 17)
        val result = Result.success(DebugActionResult(orderNo = "DEBUG001"))
        val latest = DebugOrderDetailDto(order = order, rounds = listOf(round.copy(claimedBy = 12)))
        assertTrue(result.verifyClaim(request, 1, 12, latest).isSuccess)
        val conflict = Result.failure<DebugActionResult>(ApiException(409, "版本已变更"))
        for (response in listOf(result, conflict)) {
            val error = response.verifyClaim(request, 1, 13, latest).exceptionOrNull() as ApiException
            assertEquals("该轮已被其他检验员领取", error.message)
            assertTrue(error.needsRefresh)
        }
        for (stale in listOf(null, latest.copy(order = order.copy(currentDispatchNo = 2)),
            latest.copy(order = order.copy(currentRoundNo = 3)), latest.copy(rounds = listOf(round)),
            latest.copy(rounds = listOf(round.copy(claimedBy = 12, inspectionResult = "QUALIFIED"))))) {
            assertTrue(result.verifyClaim(request, 1, 12, stale).isFailure)
        }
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
