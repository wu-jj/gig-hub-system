package com.scxd.gig.app.core.network

import com.scxd.gig.app.core.session.AttachmentUploadOwner

import com.scxd.gig.app.data.model.ApiEnvelope
import com.scxd.gig.app.data.model.AttachmentDto
import com.scxd.gig.app.data.model.DebugAcceptRequest
import com.scxd.gig.app.data.model.DebugActionResult
import com.scxd.gig.app.data.model.DebugClaimRequest
import com.scxd.gig.app.data.model.DebugCorrectionRequest
import com.scxd.gig.app.data.model.DebugCreateRequest
import com.scxd.gig.app.data.model.DebugDetailRequest
import com.scxd.gig.app.data.model.DebugDispatchRequest
import com.scxd.gig.app.data.model.DebugFeedbackRequest
import com.scxd.gig.app.data.model.DebugInspectRequest
import com.scxd.gig.app.data.model.DebugOrderDetailDto
import com.scxd.gig.app.data.model.DebugOrderDto
import com.scxd.gig.app.data.model.DebugPublishRequest
import com.scxd.gig.app.data.model.DebugQueryBody
import com.scxd.gig.app.data.model.DebugReissueRequest
import com.scxd.gig.app.data.model.DebugSubmitRequest
import com.scxd.gig.app.data.model.DebugVoidRequest
import com.scxd.gig.app.data.model.EmptyBody
import com.scxd.gig.app.data.model.FaultTypeDto
import com.scxd.gig.app.data.model.FixtureAssetDto
import com.scxd.gig.app.data.model.InspectionHistoryDto
import com.scxd.gig.app.data.model.InspectionPoolBody
import com.scxd.gig.app.data.model.InspectionPoolDto
import com.scxd.gig.app.data.model.LoginRequest
import com.scxd.gig.app.data.model.MachineDto
import com.scxd.gig.app.data.model.MessageDto
import com.scxd.gig.app.data.model.MessageQueryBody
import com.scxd.gig.app.data.model.MessageReadRequest
import com.scxd.gig.app.data.model.OrganizationNameDto
import com.scxd.gig.app.data.model.PageQuery
import com.scxd.gig.app.data.model.PageResult
import com.scxd.gig.app.data.model.ProcessDto
import com.scxd.gig.app.data.model.ProductDto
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
import com.scxd.gig.app.data.model.TodoDto
import com.scxd.gig.app.data.model.TodoQueryBody
import com.scxd.gig.app.data.model.UserAccountDto
import com.scxd.gig.app.data.model.UserResponseDto
import com.scxd.gig.app.data.model.UserVo
import com.scxd.gig.app.data.model.WorkbenchGroupsDto
import com.scxd.gig.app.data.model.WorkbenchOrdersDto
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming
import retrofit2.http.Tag

/**
 * 后端接口声明。
 * 路径与后端控制器一一对应；写动作统一要求 requestId 幂等与 businessVersion 乐观锁。
 * 返回类型统一用 retrofit2.Response，便于按 HTTP 状态码区分 401/403/409。
 */
interface ApiService : StatisticsApi, WorkflowApi {

    // ------------------------------------------------------------------
    // 认证
    // ------------------------------------------------------------------

    @POST("login")
    suspend fun login(@Body body: LoginRequest): Response<ApiEnvelope<UserVo>>

    @POST("logout")
    suspend fun logout(@Body body: EmptyBody = EmptyBody()): Response<ApiEnvelope<EmptyBody>>

    @GET("user/me")
    suspend fun me(): Response<ApiEnvelope<UserResponseDto>>

    @GET("app/inspection/history")
    suspend fun inspectionHistory(
        @Query("result") result: String?,
        @Query("page") page: Int,
        @Query("size") size: Int
    ): Response<ApiEnvelope<PageResult<InspectionHistoryDto>>>

    // 主任工作台
    @GET("app/workbench/orders/groups")
    suspend fun workbenchGroups(
        @Query("type") type: String,
        @Query("status") status: String?,
        @retrofit2.http.QueryMap filters: Map<String, String>
    ): Response<ApiEnvelope<WorkbenchGroupsDto>>

    @GET("app/workbench/orders")
    suspend fun workbenchOrders(
        @Query("date") date: String,
        @Query("type") type: String,
        @Query("status") status: String?,
        @Query("cursor") cursor: String?,
        @Query("size") size: Int,
        @retrofit2.http.QueryMap filters: Map<String, String>
    ): Response<ApiEnvelope<WorkbenchOrdersDto>>

    // ------------------------------------------------------------------
    // 调试线
    // ------------------------------------------------------------------

    @POST("debug/order/create")
    suspend fun debugCreate(@Body body: DebugCreateRequest): Response<ApiEnvelope<DebugActionResult>>

    @POST("app/debug-orders/dispatch")
    suspend fun debugDispatch(@Body body: DebugDispatchRequest): Response<ApiEnvelope<DebugActionResult>>

    @POST("debug/order/publish")
    suspend fun debugPublish(@Body body: DebugPublishRequest): Response<ApiEnvelope<DebugActionResult>>

    @POST("debug/order/reissue")
    suspend fun debugReissue(@Body body: DebugReissueRequest): Response<ApiEnvelope<DebugActionResult>>

    @POST("debug/order/accept")
    suspend fun debugAccept(@Body body: DebugAcceptRequest): Response<ApiEnvelope<DebugActionResult>>

    @POST("debug/order/feedback")
    suspend fun debugFeedback(@Body body: DebugFeedbackRequest): Response<ApiEnvelope<DebugActionResult>>

    @POST("debug/order/submit")
    suspend fun debugSubmit(@Body body: DebugSubmitRequest): Response<ApiEnvelope<DebugActionResult>>

    @POST("debug/order/claim")
    suspend fun debugClaim(@Body body: DebugClaimRequest): Response<ApiEnvelope<DebugActionResult>>

    @POST("debug/order/inspect")
    suspend fun debugInspect(@Body body: DebugInspectRequest): Response<ApiEnvelope<DebugActionResult>>

    @POST("debug/order/void")
    suspend fun debugVoid(@Body body: DebugVoidRequest): Response<ApiEnvelope<DebugActionResult>>

    @POST("debug/order/correction")
    suspend fun debugCorrection(@Body body: DebugCorrectionRequest): Response<ApiEnvelope<DebugActionResult>>

    @POST("debug/order/query")
    suspend fun debugQuery(@Body body: PageQuery<DebugQueryBody>): Response<ApiEnvelope<PageResult<DebugOrderDto>>>

    @POST("debug/order/detail")
    suspend fun debugDetail(@Body body: DebugDetailRequest): Response<ApiEnvelope<DebugOrderDetailDto>>

    @GET("debug/order/candidates")
    suspend fun debugCandidates(): Response<ApiEnvelope<List<UserAccountDto>>>

    @POST("debug/inspection/pool")
    suspend fun inspectionPool(
        @Body body: PageQuery<InspectionPoolBody>
    ): Response<ApiEnvelope<PageResult<InspectionPoolDto>>>

    // ------------------------------------------------------------------
    // 维修线
    // ------------------------------------------------------------------

    /** 按当前主单权限加载改派或协作候选人。 */
    @GET("repair/workflow/candidates")
    suspend fun workflowCandidates(
        @Query("repairNo") repairNo: String,
        @Query("crossWorkshop") crossWorkshop: Boolean
    ): Response<ApiEnvelope<List<UserAccountDto>>>

    @GET("workflow/shifts")
    suspend fun repairShifts(
        @Query("workshopId") workshopId: Long,
        @Query("from") from: String,
        @Query("to") to: String
    ): Response<ApiEnvelope<List<RepairShiftDto>>>

    @POST("repair/workflow/action")
    suspend fun repairWorkflow(@Body body: RepairWorkflowRequest): Response<ApiEnvelope<RepairActionResult>>

    @POST("repair/order/create")
    suspend fun repairCreate(@Body body: RepairCreateRequest): Response<ApiEnvelope<RepairActionResult>>

    @POST("repair/order/accept")
    suspend fun repairAccept(@Body body: RepairAcceptRequest): Response<ApiEnvelope<RepairActionResult>>

    @POST("repair/order/request-confirm")
    suspend fun repairRequestConfirm(
        @Body body: RepairRequestConfirmRequest
    ): Response<ApiEnvelope<RepairActionResult>>

    @POST("repair/order/confirm")
    suspend fun repairConfirm(@Body body: RepairConfirmRequest): Response<ApiEnvelope<RepairActionResult>>

    @POST("repair/order/void")
    suspend fun repairVoid(@Body body: RepairVoidRequest): Response<ApiEnvelope<RepairActionResult>>

    @POST("repair/order/resume")
    suspend fun repairResume(@Body body: RepairResumeRequest): Response<ApiEnvelope<RepairActionResult>>

    @POST("repair/order/query")
    suspend fun repairQuery(
        @Body body: PageQuery<RepairQueryBody>
    ): Response<ApiEnvelope<PageResult<RepairOrderDto>>>

    @POST("repair/order/detail")
    suspend fun repairDetail(@Body body: RepairDetailRequest): Response<ApiEnvelope<RepairOrderDetailDto>>

    @GET("repair/order/candidates")
    suspend fun repairCandidates(): Response<ApiEnvelope<List<UserAccountDto>>>

    // ------------------------------------------------------------------
    // 采购支线
    // ------------------------------------------------------------------

    @POST("purchase/apply")
    suspend fun purchaseApply(@Body body: PurchaseApplyRequest): Response<ApiEnvelope<PurchaseActionResult>>

    @POST("purchase/approve")
    suspend fun purchaseApprove(@Body body: PurchaseApproveRequest): Response<ApiEnvelope<PurchaseActionResult>>

    @POST("purchase/procure")
    suspend fun purchaseProcure(@Body body: PurchaseProcureRequest): Response<ApiEnvelope<PurchaseActionResult>>

    @POST("purchase/arrive")
    suspend fun purchaseArrive(@Body body: PurchaseArriveRequest): Response<ApiEnvelope<PurchaseActionResult>>

    @POST("purchase/receive")
    suspend fun purchaseReceive(@Body body: PurchaseReceiveRequest): Response<ApiEnvelope<PurchaseActionResult>>

    @POST("purchase/query")
    suspend fun purchaseQuery(
        @Body body: PageQuery<PurchaseQueryBody>
    ): Response<ApiEnvelope<PageResult<PurchaseOrderDto>>>

    @POST("purchase/detail")
    suspend fun purchaseDetail(
        @Body body: PurchaseDetailRequest
    ): Response<ApiEnvelope<PurchaseOrderDetailDto>>

    // ------------------------------------------------------------------
    // 附件与照片
    // ------------------------------------------------------------------

    /**
     * 上传附件。只有服务器确认后才算有效凭证。
     * 可选字段传 null 时 Retrofit 会直接省略该 part，不会发空串。
     */
    @Multipart
    @POST("attachment/upload")
    suspend fun uploadAttachment(
        @Tag owner: AttachmentUploadOwner,
        @Part("bizType") bizType: RequestBody,
        @Part("bizNo") bizNo: RequestBody,
        @Part("stage") stage: RequestBody,
        @Part("roundNo") roundNo: RequestBody?,
        @Part("dispatchNo") dispatchNo: RequestBody?,
        @Part("purchaseVersion") purchaseVersion: RequestBody?,
        @Part("machineCode") machineCode: RequestBody?,
        @Part("shotAt") shotAt: RequestBody,
        @Part("relatedOriginalNo") relatedOriginalNo: RequestBody?,
        @Part("supplementReason") supplementReason: RequestBody?,
        @Part("clientRecordId") clientRecordId: RequestBody?,
        @Part file: MultipartBody.Part
    ): Response<ApiEnvelope<AttachmentDto>>

    @GET("attachment/list")
    suspend fun attachmentList(
        @Query("bizType") bizType: String,
        @Query("bizNo") bizNo: String,
        @Query("stage") stage: String? = null,
        @Query("roundNo") roundNo: Int? = null
    ): Response<ApiEnvelope<List<AttachmentDto>>>

    /** 限时下载链接；水印图未生成时返回原图链接。 */
    @GET("attachment/{attachmentNo}/url")
    suspend fun attachmentUrl(@Path("attachmentNo") attachmentNo: String): Response<ApiEnvelope<String>>

    /** 鉴权后直连读取原图或水印图，需带 Authorization 头，所以不能直接用链接加载。 */
    @Streaming
    @GET("attachment/{attachmentNo}/content")
    suspend fun attachmentContent(@Path("attachmentNo") attachmentNo: String): Response<ResponseBody>

    // ------------------------------------------------------------------
    // 消息与待办
    // ------------------------------------------------------------------

    @POST("message/query")
    suspend fun messageQuery(
        @Body body: PageQuery<MessageQueryBody>
    ): Response<ApiEnvelope<PageResult<MessageDto>>>

    @GET("message/unread-count")
    suspend fun unreadCount(): Response<ApiEnvelope<Long>>

    @POST("message/read")
    suspend fun messageRead(@Body body: MessageReadRequest): Response<ApiEnvelope<EmptyBody>>

    @POST("todo/query")
    suspend fun todoQuery(@Body body: PageQuery<TodoQueryBody>): Response<ApiEnvelope<PageResult<TodoDto>>>

    // ------------------------------------------------------------------
    // 基础资料（App 只读，供派单与报修选择）
    // ------------------------------------------------------------------

    @GET("factory")
    suspend fun factories(): Response<ApiEnvelope<List<OrganizationNameDto>>>

    @GET("workshop")
    suspend fun workshops(
        @Query("factoryId") factoryId: Long
    ): Response<ApiEnvelope<List<OrganizationNameDto>>>

    @GET("line")
    suspend fun lines(@Query("workshopId") workshopId: Long): Response<ApiEnvelope<List<OrganizationNameDto>>>

    @GET("machine")
    suspend fun machines(
        @Query("workshopId") workshopId: Long,
        @Query("lineId") lineId: Long? = null,
        @Query("status") status: String? = null
    ): Response<ApiEnvelope<List<MachineDto>>>

    @GET("fixture")
    suspend fun fixtures(
        @Query("workshopId") workshopId: Long,
        @Query("status") status: String? = null
    ): Response<ApiEnvelope<List<FixtureAssetDto>>>

    @GET("product")
    suspend fun products(@Query("status") status: String? = null): Response<ApiEnvelope<List<ProductDto>>>

    @GET("process")
    suspend fun processes(@Query("status") status: String? = null): Response<ApiEnvelope<List<ProcessDto>>>

    @GET("fault-type")
    suspend fun faultTypes(@Query("status") status: String? = null): Response<ApiEnvelope<List<FaultTypeDto>>>
}
