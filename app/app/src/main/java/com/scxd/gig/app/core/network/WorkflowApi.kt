package com.scxd.gig.app.core.network

import com.scxd.gig.app.data.model.ApiEnvelope
import com.scxd.gig.app.data.model.WorkflowMonitor
import com.scxd.gig.app.data.model.WorkflowRules
import com.scxd.gig.app.data.model.WorkflowWorkshop
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Query

/** 手机端只读，规则维护统一在 Web 端办理。 */
interface WorkflowApi {
    @GET("workflow/workshops")
    suspend fun workflowWorkshops(): Response<ApiEnvelope<List<WorkflowWorkshop>>>

    @GET("workflow/monitor")
    suspend fun monitor(@Query("workshopId") id: Long): Response<ApiEnvelope<WorkflowMonitor>>

    @GET("workflow/rules")
    suspend fun workflowRules(@Query("workshopId") id: Long): Response<ApiEnvelope<WorkflowRules>>
}
