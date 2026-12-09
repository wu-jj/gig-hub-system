package com.scxd.gig.app.data.repository

import com.scxd.gig.app.core.network.ApiClient
import com.scxd.gig.app.core.network.apiData
import com.scxd.gig.app.data.model.PageQuery
import com.scxd.gig.app.data.model.PageResult
import com.scxd.gig.app.data.model.RepairAcceptRequest
import com.scxd.gig.app.data.model.RepairActionResult
import com.scxd.gig.app.data.model.RepairConfirmRequest
import com.scxd.gig.app.data.model.RepairCreateRequest
import com.scxd.gig.app.data.model.RepairDetailRequest
import com.scxd.gig.app.data.model.RepairOrderDetailDto
import com.scxd.gig.app.data.model.RepairOrderDto
import com.scxd.gig.app.data.model.RepairQueryBody
import com.scxd.gig.app.data.model.RepairRequestConfirmRequest
import com.scxd.gig.app.data.model.RepairResumeRequest
import com.scxd.gig.app.data.model.RepairVoidRequest
import com.scxd.gig.app.data.model.UserAccountDto

/**
 * 维修线。
 *
 * 到岗与完工时间由附件上传触发，不单独占用业务动作入口：
 * 首张到岗照记本轮开始，首张完工照记本轮完工，请求确认前两者必须齐全。
 */
class RepairRepository(private val apiClient: ApiClient) {

    private val service get() = apiClient.service

    suspend fun query(body: RepairQueryBody, page: Int, size: Int): Result<PageResult<RepairOrderDto>> =
        apiData { service.repairQuery(PageQuery(body, page, size)) }

    suspend fun detail(repairNo: String): Result<RepairOrderDetailDto> =
        apiData { service.repairDetail(RepairDetailRequest(repairNo)) }

    suspend fun candidates(): Result<List<UserAccountDto>> = apiData { service.repairCandidates() }

    suspend fun create(request: RepairCreateRequest): Result<RepairActionResult> =
        apiData { service.repairCreate(request) }

    suspend fun accept(request: RepairAcceptRequest): Result<RepairActionResult> =
        apiData { service.repairAccept(request) }

    suspend fun requestConfirm(request: RepairRequestConfirmRequest): Result<RepairActionResult> =
        apiData { service.repairRequestConfirm(request) }

    suspend fun confirm(request: RepairConfirmRequest): Result<RepairActionResult> =
        apiData { service.repairConfirm(request) }

    suspend fun voidOrder(request: RepairVoidRequest): Result<RepairActionResult> =
        apiData { service.repairVoid(request) }

    suspend fun resume(request: RepairResumeRequest): Result<RepairActionResult> =
        apiData { service.repairResume(request) }
}
