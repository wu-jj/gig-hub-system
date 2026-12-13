package com.scxd.gig.app.core.network

import com.scxd.gig.app.data.model.ApiEnvelope
import com.scxd.gig.app.data.model.StatisticsSummary
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

/** 统计摘要与单据下钻共用同一组筛选，未选指标时只返回摘要。 */
interface StatisticsApi {
    @GET("app/statistics/{type}")
    suspend fun statistics(
        @Path("type") type: String,
        @Query("date") date: String,
        @Query("period") period: String,
        @Query("metric") metric: String?,
        @Query("page") page: Int,
        @Query("machine") machine: String?,
        @Query("assigneeId") assigneeId: Long?,
        @Query("product") product: String?,
        @Query("process") process: String?,
        @Query("faultType") faultType: String?,
        @Query("lineId") lineId: Long? = null,
        @Query("status") status: String? = null
    ): Response<ApiEnvelope<StatisticsSummary>>
}
