package com.scxd.gig.app.data.model

import kotlinx.serialization.Serializable

/** 统计周期为香港业务日历的左闭右开区间。汇总、人员和下钻列表取自同一查询。 */
@Serializable
data class StatisticsSummary(
    val scope: String,
    val from: String,
    val before: String,
    val totals: Map<String, Double?>,
    val orders: List<StatisticsOrder>,
    val hasMore: Boolean,
    val personnel: List<StatisticsPersonnel> = emptyList(),
    val queriedAt: String? = null,
    val workshopName: String? = null
)

/** 归属日期和人员保持与摘要一致，旧服务端未返回的样本字段留空。 */
@Serializable
data class StatisticsOrder(
    val orderNo: String,
    val status: String,
    val machineName: String? = null,
    val attribution: String,
    val assigneeSnapshot: String? = null,
    val reworkCount: Long? = null,
    val feedbackCount: Long? = null,
    val timing: StatisticsTiming? = null,
    val machineCode: String? = null,
    val title: String? = null,
    val subtitle: String? = null,
    val dispatched: Boolean? = null,
    val urgent: Boolean = false,
    val preparationIncomplete: Boolean = false
)

/** 单项计时可为空。倒置与缺失独立标注，同一单可同时存在两类问题。 */
@Serializable
data class StatisticsTiming(
    val responseMinutes: Long? = null,
    val repairMinutes: Long? = null,
    val cycleMinutes: Long? = null,
    val downtimeMinutes: Long? = null,
    val anomaly: String? = null,
    val missing: String? = null,
    val observations: String? = null,
    val waitMinutes: Long? = null
)

/** 仅车间摘要提供人员分组。 */
@Serializable
data class StatisticsPersonnel(
    val assigneeId: Long,
    val assigneeSnapshot: String? = null,
    val total: Long,
    val completed: Long,
    val active: Long,
    val reworkOrders: Long? = null,
    val preparing: Long? = null
)

/** 已应用的组合筛选。调试按首派人，维修按主修，车间始终从服务端授权中取得。 */
data class StatisticsFilters(
    val date: String,
    val period: String = "DAY",
    val machine: String = "",
    val assignee: String = "",
    val product: String = "",
    val process: String = "",
    val faultType: String = "",
    val lineId: String = "",
    val status: String = ""
) : java.io.Serializable
