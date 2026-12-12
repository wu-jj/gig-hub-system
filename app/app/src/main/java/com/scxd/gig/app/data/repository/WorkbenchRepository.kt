package com.scxd.gig.app.data.repository

import com.scxd.gig.app.core.network.ApiClient
import com.scxd.gig.app.core.network.apiData
import com.scxd.gig.app.data.model.WorkbenchFilters
import com.scxd.gig.app.data.model.WorkbenchGroupsDto
import com.scxd.gig.app.data.model.WorkbenchOrdersDto

/** 主任工作台只读数据。组织范围由服务端根据当前账号确定。 */
class WorkbenchRepository(private val apiClient: ApiClient) {

    suspend fun groups(type: String, status: String?, filters: WorkbenchFilters = WorkbenchFilters()): Result<WorkbenchGroupsDto> =
        apiData { apiClient.service.workbenchGroups(type, status, filters.query(includeDateRange = true)) }

    suspend fun orders(
        date: String,
        type: String,
        status: String?,
        cursor: String?,
        filters: WorkbenchFilters = WorkbenchFilters()
    ): Result<WorkbenchOrdersDto> =
        apiData { apiClient.service.workbenchOrders(date, type, status, cursor, size = 30, filters = filters.query(includeDateRange = false)) }
}
