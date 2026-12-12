package com.scxd.gig.app.core.network

import com.scxd.gig.app.data.model.ApiEnvelope
import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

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
        @Query("faultType") faultType: String?
    ): Response<ApiEnvelope<StatisticsSummary>>
}

@Serializable
data class StatisticsSummary(
    val scope: String,
    val from: String,
    val before: String,
    val totals: Map<String, Double?>,
    val orders: List<StatisticsOrder>,
    val hasMore: Boolean,
    val personnel: List<StatisticsPersonnel> = emptyList()
)

@Serializable
data class StatisticsOrder(
    val orderNo: String,
    val status: String,
    val machineName: String? = null,
    val attribution: String
)


@Serializable
data class StatisticsPersonnel(
    val assigneeId: Long,
    val assigneeSnapshot: String? = null,
    val total: Long,
    val completed: Long,
    val active: Long
)
