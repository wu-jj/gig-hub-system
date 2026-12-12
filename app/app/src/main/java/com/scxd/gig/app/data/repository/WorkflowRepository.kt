package com.scxd.gig.app.data.repository

import com.scxd.gig.app.core.network.ApiClient
import com.scxd.gig.app.core.network.apiData
import com.scxd.gig.app.data.model.WorkflowMonitor
import com.scxd.gig.app.data.model.WorkflowRules
import com.scxd.gig.app.data.model.WorkflowWorkshop

/** 领导管理只读查询。每轮刷新重新获取授权范围，不在本地持久化人员或工单快照。 */
class WorkflowRepository(private val client: ApiClient) {
    suspend fun workshops(): Result<List<WorkflowWorkshop>> = apiData { client.service.workflowWorkshops() }

    suspend fun monitor(id: Long): Result<WorkflowMonitor> = apiData { client.service.monitor(id) }

    suspend fun rules(id: Long): Result<WorkflowRules> = apiData { client.service.workflowRules(id) }
}
