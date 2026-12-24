package com.scxd.gig.app.data.repository

import com.scxd.gig.app.core.network.ApiClient
import com.scxd.gig.app.core.network.ApiException
import com.scxd.gig.app.core.network.apiData
import com.scxd.gig.app.data.model.DebugAcceptRequest
import com.scxd.gig.app.data.model.DebugActionResult
import com.scxd.gig.app.data.model.DebugClaimRequest
import com.scxd.gig.app.data.model.DebugCorrectionRequest
import com.scxd.gig.app.data.model.DebugCreateRequest
import com.scxd.gig.app.data.model.DebugDetailRequest
import com.scxd.gig.app.data.model.DebugDispatchRequest
import com.scxd.gig.app.data.model.DebugFeedbackRequest
import com.scxd.gig.app.data.model.DebugInspectRequest
import com.scxd.gig.app.data.model.DebugOrderDetailDto
import com.scxd.gig.app.data.model.DebugOrderDto
import com.scxd.gig.app.data.model.DebugPublishRequest
import com.scxd.gig.app.data.model.DebugQueryBody
import com.scxd.gig.app.data.model.DebugReissueRequest
import com.scxd.gig.app.data.model.DebugSubmitRequest
import com.scxd.gig.app.data.model.DebugVoidRequest
import com.scxd.gig.app.data.model.InspectionHistoryDto
import com.scxd.gig.app.data.model.InspectionPoolBody
import com.scxd.gig.app.data.model.InspectionPoolDto
import com.scxd.gig.app.data.model.PageQuery
import com.scxd.gig.app.data.model.PageResult
import com.scxd.gig.app.data.model.UserAccountDto

/**
 * 调试线。
 *
 * 写动作全部带 requestId 幂等与 businessVersion 乐观锁：
 * 同一意图重试要复用同一个 requestId，界面在弹窗打开时生成、提交时原样带上。
 */
class DebugRepository(private val apiClient: ApiClient) {

    private val service get() = apiClient.service

    suspend fun inspectionHistory(result: String?, page: Int, size: Int): Result<PageResult<InspectionHistoryDto>> =
        apiData { service.inspectionHistory(result, page, size) }

    suspend fun query(body: DebugQueryBody, page: Int, size: Int): Result<PageResult<DebugOrderDto>> =
        apiData { service.debugQuery(PageQuery(body, page, size)) }

    suspend fun detail(orderNo: String): Result<DebugOrderDetailDto> =
        apiData { service.debugDetail(DebugDetailRequest(orderNo)) }

    suspend fun candidates(): Result<List<UserAccountDto>> = apiData { service.debugCandidates() }

    suspend fun inspectionPool(
        body: InspectionPoolBody,
        page: Int,
        size: Int
    ): Result<PageResult<InspectionPoolDto>> =
        apiData { service.inspectionPool(PageQuery(body, page, size)) }

    suspend fun create(request: DebugCreateRequest): Result<DebugActionResult> =
        apiData { service.debugCreate(request) }

    suspend fun dispatch(request: DebugDispatchRequest): Result<DebugActionResult> =
        apiData { service.debugDispatch(request) }

    suspend fun publish(request: DebugPublishRequest): Result<DebugActionResult> =
        apiData { service.debugPublish(request) }

    suspend fun reissue(request: DebugReissueRequest): Result<DebugActionResult> =
        apiData { service.debugReissue(request) }

    suspend fun accept(request: DebugAcceptRequest): Result<DebugActionResult> =
        apiData { service.debugAccept(request) }

    suspend fun feedback(request: DebugFeedbackRequest): Result<DebugActionResult> =
        apiData { service.debugFeedback(request) }

    suspend fun submit(request: DebugSubmitRequest): Result<DebugActionResult> =
        apiData { service.debugSubmit(request) }

    /** 待检池和详情页共用同一领取校验。写回执不含领取人，必须按原轮次回读后才能报成功。 */
    suspend fun claim(request: DebugClaimRequest, dispatchNo: Int, userId: Long): Result<DebugActionResult> {
        val result = apiData { service.debugClaim(request) }
        val error = result.exceptionOrNull()
        if (error != null && (error as? ApiException)?.isConflict != true) return result

        return result.verifyClaim(request, dispatchNo, userId, detail(request.orderNo).getOrNull())
    }

    suspend fun inspect(request: DebugInspectRequest): Result<DebugActionResult> =
        apiData { service.debugInspect(request) }

    suspend fun voidOrder(request: DebugVoidRequest): Result<DebugActionResult> =
        apiData { service.debugVoid(request) }

    suspend fun correction(request: DebugCorrectionRequest): Result<DebugActionResult> =
        apiData { service.debugCorrection(request) }
}

internal const val CLAIMED_BY_OTHER = "该轮已被其他检验员领取"

/** 旧版有可能返回成功但实际归属他人。读取失败、轮次切换或仍未领取时均不提示成功。 */
internal fun Result<DebugActionResult>.verifyClaim(
    request: DebugClaimRequest,
    dispatchNo: Int,
    userId: Long,
    latest: DebugOrderDetailDto?
): Result<DebugActionResult> {
    val owner = latest?.pendingInspection(request.orderNo, request.roundNo, dispatchNo)?.claimedBy
    return when {
        owner != null && owner != userId -> Result.failure(ApiException(409, CLAIMED_BY_OTHER))
        isFailure || owner == userId -> this
        else -> Result.failure(ApiException(409, "未能确认本轮领取结果，请刷新待检池核对"))
    }
}

/** 同单同轮也要核对派次，避免改派、复检或已判定的旧轮次被误认为可领取。 */
internal fun DebugOrderDetailDto.pendingInspection(orderNo: String, roundNo: Int, dispatchNo: Int) =
    rounds.singleOrNull {
        order?.orderNo == orderNo && order.status == "WAIT_INSPECT" &&
            order.currentRoundNo == roundNo && order.currentDispatchNo == dispatchNo &&
            it.roundNo == roundNo && it.dispatchNo == dispatchNo &&
            !it.submittedAt.isNullOrBlank() && it.inspectionResult == null
    }
