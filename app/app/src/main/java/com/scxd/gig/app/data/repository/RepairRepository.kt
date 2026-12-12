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
import com.scxd.gig.app.data.model.RepairShiftDto
import com.scxd.gig.app.data.model.RepairVoidRequest
import com.scxd.gig.app.data.model.RepairWorkflowRequest
import com.scxd.gig.app.data.model.UserAccountDto

/** 维修单查询、派单、现场回执及上级协调。 */
class RepairRepository(private val apiClient: ApiClient) {

    private val service get() = apiClient.service

    suspend fun query(body: RepairQueryBody, page: Int, size: Int): Result<PageResult<RepairOrderDto>> =
        apiData { service.repairQuery(PageQuery(body, page, size)) }

    suspend fun detail(repairNo: String): Result<RepairOrderDetailDto> =
        apiData { service.repairDetail(RepairDetailRequest(repairNo)) }

    suspend fun candidates(): Result<List<UserAccountDto>> = apiData { service.repairCandidates() }

    suspend fun workflowCandidates(repairNo: String, crossWorkshop: Boolean): Result<List<UserAccountDto>> =
        apiData { service.workflowCandidates(repairNo, crossWorkshop) }

    suspend fun shifts(workshopId: Long, from: String, to: String): Result<List<RepairShiftDto>> =
        apiData { service.repairShifts(workshopId, from, to) }

    suspend fun workflow(request: RepairWorkflowRequest): Result<RepairActionResult> =
        apiData { service.repairWorkflow(request) }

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
