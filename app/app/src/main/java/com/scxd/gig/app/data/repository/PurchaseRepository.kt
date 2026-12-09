package com.scxd.gig.app.data.repository

import com.scxd.gig.app.core.network.ApiClient
import com.scxd.gig.app.core.network.apiData
import com.scxd.gig.app.data.model.PageQuery
import com.scxd.gig.app.data.model.PageResult
import com.scxd.gig.app.data.model.PurchaseActionResult
import com.scxd.gig.app.data.model.PurchaseApplyRequest
import com.scxd.gig.app.data.model.PurchaseApproveRequest
import com.scxd.gig.app.data.model.PurchaseArriveRequest
import com.scxd.gig.app.data.model.PurchaseDetailRequest
import com.scxd.gig.app.data.model.PurchaseOrderDetailDto
import com.scxd.gig.app.data.model.PurchaseOrderDto
import com.scxd.gig.app.data.model.PurchaseProcureRequest
import com.scxd.gig.app.data.model.PurchaseQueryBody
import com.scxd.gig.app.data.model.PurchaseReceiveRequest

/**
 * 采购支线。
 *
 * 首次申请不传 previousPurchaseNo；驳回后重提必须带上被驳回版本单号，
 * 后端据此沿用原采购组并递增版本，旧版本明细与驳回原因保持不变。
 */
class PurchaseRepository(private val apiClient: ApiClient) {

    private val service get() = apiClient.service

    suspend fun query(body: PurchaseQueryBody, page: Int, size: Int): Result<PageResult<PurchaseOrderDto>> =
        apiData { service.purchaseQuery(PageQuery(body, page, size)) }

    suspend fun detail(purchaseNo: String): Result<PurchaseOrderDetailDto> =
        apiData { service.purchaseDetail(PurchaseDetailRequest(purchaseNo)) }

    suspend fun apply(request: PurchaseApplyRequest): Result<PurchaseActionResult> =
        apiData { service.purchaseApply(request) }

    suspend fun approve(request: PurchaseApproveRequest): Result<PurchaseActionResult> =
        apiData { service.purchaseApprove(request) }

    suspend fun procure(request: PurchaseProcureRequest): Result<PurchaseActionResult> =
        apiData { service.purchaseProcure(request) }

    suspend fun arrive(request: PurchaseArriveRequest): Result<PurchaseActionResult> =
        apiData { service.purchaseArrive(request) }

    suspend fun receive(request: PurchaseReceiveRequest): Result<PurchaseActionResult> =
        apiData { service.purchaseReceive(request) }
}
