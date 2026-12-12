package com.scxd.gig.app.data.repository

import com.scxd.gig.app.core.network.ApiClient
import com.scxd.gig.app.core.network.apiData
import com.scxd.gig.app.data.model.StatisticsFilters
import com.scxd.gig.app.data.model.StatisticsSummary
import java.util.Locale

/** 只发送当前业务线适用的条件；查询端点仍按实时岗位和权限检查数据范围。 */
class StatisticsRepository(private val client: ApiClient) {
    suspend fun query(type: String, filters: StatisticsFilters, metric: String?, page: Int): Result<StatisticsSummary> =
        apiData {
            val debug = type == "DEBUG"
            client.service.statistics(
                type.lowercase(Locale.ROOT), filters.date, filters.period, metric, page,
                machine = filters.machine.trim().ifEmpty { null },
                assigneeId = filters.assignee.trim().toLongOrNull(),
                product = filters.product.trim().takeIf { debug && it.isNotEmpty() },
                process = filters.process.trim().takeIf { debug && it.isNotEmpty() },
                faultType = filters.faultType.trim().takeIf { !debug && it.isNotEmpty() },
                lineId = filters.lineId.trim().toLongOrNull()?.takeIf { debug },
                status = filters.status.ifEmpty { null }
            )
        }
}
