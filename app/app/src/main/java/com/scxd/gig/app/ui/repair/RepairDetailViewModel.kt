package com.scxd.gig.app.ui.repair

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scxd.gig.app.core.network.ApiException
import com.scxd.gig.app.core.session.SessionStore
import com.scxd.gig.app.core.util.PendingRequestIds
import com.scxd.gig.app.data.local.PendingPhotoEntity
import com.scxd.gig.app.data.model.AttachmentDto
import com.scxd.gig.app.data.model.RepairAcceptRequest
import com.scxd.gig.app.data.model.RepairActionResult
import com.scxd.gig.app.data.model.RepairConfirmRequest
import com.scxd.gig.app.data.model.RepairOrderDetailDto
import com.scxd.gig.app.data.model.RepairOrderDto
import com.scxd.gig.app.data.model.RepairRequestConfirmRequest
import com.scxd.gig.app.data.model.RepairResumeRequest
import com.scxd.gig.app.data.model.RepairVoidRequest
import com.scxd.gig.app.data.model.RepairWorkflowRequest
import com.scxd.gig.app.data.model.UserVo
import com.scxd.gig.app.data.repository.AttachmentRepository
import com.scxd.gig.app.data.repository.RepairRepository
import com.scxd.gig.app.ui.common.CaptureRequest
import com.scxd.gig.app.ui.common.DetailPhotoPage
import com.scxd.gig.app.ui.common.DetailPhotoSync
import com.scxd.gig.app.ui.common.Tone
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 维修单详情与全部现场动作。
 *
 * 确认接单与开工各自留痕。提交验收前要求本轮照片齐全且没有未结束的待料。
 *
 * 幂等：同一意图重试复用同一个 requestId，按动作、单号、版本和实际业务参数区分；
 * 版本变了说明单据已被改动，旧 requestId 不再适用，直接换新。
 */
class RepairDetailViewModel(
    private val repairNo: String,
    private val repository: RepairRepository,
    private val attachmentRepository: AttachmentRepository,
    private val sessionStore: SessionStore
) : ViewModel() {

    data class UiState(
        override val loading: Boolean = true,
        val error: String? = null,
        val detail: RepairOrderDetailDto? = null,
        override val pendingPhotos: List<PendingPhotoEntity> = emptyList(),
        override val submitting: Boolean = false,
        override val uploading: Boolean = false,
        override val message: String? = null,
        override val messageTone: Tone = Tone.INFO,
        /** 当前登录身份。放进状态而不是现取会话，保证界面判断与发起请求的是同一个账号。 */
        val user: UserVo? = null,
        /** 主修已交接，保留回执直到当前详情退出，禁止再按原派次回读。 */
        val handedOver: Boolean = false
    ) : DetailPhotoPage<UiState> {
        override fun updatePhotos(records: List<PendingPhotoEntity>, busy: Boolean, text: String?, tone: Tone) =
            if (handedOver) this else copy(pendingPhotos = records, uploading = busy, message = text, messageTone = tone)

        val order: RepairOrderDto? get() = detail?.order
    }

    private val _state = MutableStateFlow(UiState(user = sessionStore.user))
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val requestIds = PendingRequestIds<Any>()

    private var generation = 0
    private val photos = DetailPhotoSync(viewModelScope, _state, attachmentRepository, sessionStore,
        BIZ_TYPE, repairNo, ::load)

    init {
        load()
    }

    fun refresh() {
        if (!_state.value.submitting && !_state.value.uploading) load()
    }

    suspend fun candidates(crossWorkshop: Boolean) = repository.workflowCandidates(repairNo, crossWorkshop)

    suspend fun shifts(workshopId: Long, employeeId: Long) = repository.dispatchShifts(workshopId, employeeId)

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    private fun load() {
        // 交接期间可能收到后台补传成功事件，退出动画或恢复前台也不再查询已失权的原单。
        if (_state.value.handedOver) return
        photos.loadingStarted()
        val request = ++generation
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            val response = repository.detail(repairNo)
            if (generation != request || _state.value.handedOver) return@launch
            response
                .onSuccess { detail ->
                    _state.update { it.copy(loading = false, detail = detail, error = null) }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(loading = false, error = error.message ?: "详情加载失败")
                    }
                }
        }
    }

    /** 上传与重试沿用拍摄时的业务标识，只有服务器确认后才回读原单。 */
    fun uploadPhoto(path: String, capture: CaptureRequest) = photos.upload(path, capture)

    fun retryPending(record: PendingPhotoEntity) = photos.retry(record)

    fun discardPending(record: PendingPhotoEntity) = photos.discard(record)

    // ------------------------------------------------------------------
    // 业务动作
    // ------------------------------------------------------------------

    fun accept() = withOrder({ RepairAction.ACCEPT in it.actions }) { order ->
        val request = RepairAcceptRequest("", repairNo, order.businessVersion!!)
        act(request) { id -> repository.accept(request.copy(requestId = id)) }
    }

    /** 员工回执和领导处置共用同一版本。更换人员、班次、原因或审批申请意味着新意图。 */
    internal fun workflow(
        action: RepairAction,
        reason: String? = null,
        targetUserId: Long? = null,
        scheduleId: Long? = null,
        exceptionNo: String? = null,
        expectedVersion: Int? = null
    ) = withOrder({ action in it.actions }) { order ->
        if (action == RepairAction.HANDOVER && expectedVersion != order.businessVersion) {
            return@withOrder fail("派工信息已变更，请刷新后重新申请交接")
        }
        val request = RepairWorkflowRequest(
            requestId = "",
            repairNo = repairNo,
            businessVersion = order.businessVersion!!,
            action = action.name,
            reason = reason,
            targetUserId = targetUserId,
            scheduleId = scheduleId,
            exceptionNo = exceptionNo
        )
        act(request, action) { id -> repository.workflow(request.copy(requestId = id)) }
    }

    fun requestConfirm(remark: String?) = withOrder({ RepairAction.REQUEST_CONFIRM in it.actions }) { order ->
        val roundNo = order.currentRoundNo
            ?: return@withOrder fail("当前没有进行中的轮次")
        val request = RepairRequestConfirmRequest(
            requestId = "",
            repairNo = repairNo,
            roundNo = roundNo,
            businessVersion = order.businessVersion!!,
            remark = remark?.takeIf { it.isNotBlank() }
        )
        act(request) { id -> repository.requestConfirm(request.copy(requestId = id)) }
    }

    fun confirm(result: String, reason: String?) = withOrder({ RepairAction.CONFIRM in it.actions }) { order ->
        if (result !in setOf("SUCCESS", "REWORK")) return@withOrder fail("请选择验收结论")
        if (result == "REWORK" && reason.isNullOrBlank()) return@withOrder fail("请填写返工原因")
        val roundNo = order.currentRoundNo
            ?: return@withOrder fail("当前没有待确认的轮次")
        val request = RepairConfirmRequest(
            requestId = "",
            repairNo = repairNo,
            roundNo = roundNo,
            businessVersion = order.businessVersion!!,
            result = result,
            reason = reason?.takeIf { it.isNotBlank() }
        )
        act(request) { id -> repository.confirm(request.copy(requestId = id)) }
    }

    fun voidOrder(reason: String, relatedRepairNo: String?) = withOrder({ RepairAction.VOID in it.actions }) { order ->
        if (reason.isBlank()) return@withOrder fail("请填写作废原因")
        val request = RepairVoidRequest("", repairNo, order.businessVersion!!, reason, relatedRepairNo)
        act(request) { id -> repository.voidOrder(request.copy(requestId = id)) }
    }

    fun resume(reason: String) = withOrder(RepairActions::resumePurchase) { order ->
        if (reason.isBlank()) return@withOrder fail("请填写恢复维修原因")
        val roundNo = order.currentRoundNo
            ?: return@withOrder fail("当前没有进行中的轮次")
        val request = RepairResumeRequest(
            requestId = "",
            repairNo = repairNo,
            roundNo = roundNo,
            businessVersion = order.businessVersion!!,
            reason = reason
        )
        act(request) { id -> repository.resume(request.copy(requestId = id)) }
    }

    // ------------------------------------------------------------------
    // 内部
    // ------------------------------------------------------------------

    /** 接单、通知、验收、交接及领导代办都以当前身份和详情可办动作为准。 */
    private fun withOrder(allowed: (RepairActions) -> Boolean, block: (RepairOrderDto) -> Unit) {
        val state = _state.value
        if (state.handedOver) return
        val detail = state.detail
        val order = detail?.order
        if (detail == null || order == null || order.repairNo != repairNo || order.businessVersion == null) {
            fail("单据信息不完整，请刷新后重试")
            return
        }
        val user = sessionStore.user
        if (user?.userId == null || state.user?.userId != user.userId || !allowed(repairActions(detail, user))) {
            return fail("当前账号或工单状态已变更，请刷新后查看")
        }
        block(order)
    }

    private fun fail(message: String) {
        _state.update { it.copy(message = message, messageTone = Tone.DANGER) }
    }

    private fun act(
        command: Any,
        action: RepairAction? = null,
        block: suspend (String) -> Result<RepairActionResult>
    ) {
        val current = _state.value
        if (current.submitting || current.uploading || current.loading || current.error != null) return

        // 先锁定按钮，再启动协程，避免同一帧连点发送两次。
        _state.update { it.copy(submitting = true, message = null) }
        viewModelScope.launch {
            val requestId = requestIds.forCommand(command)

            val result = block(requestId)
            val error = result.exceptionOrNull()
            // 被改派或已由他人处理时，撤销旧入口。断网则保留本次请求标识供重试。
            val refresh = error is ApiException && (error.needsRefresh || error.isForbidden)
            _state.update { it.afterAction(action, result) }
            if (_state.value.handedOver) {
                requestIds.clear()
            } else if (refresh || (result.isSuccess && action != RepairAction.HANDOVER)) {
                requestIds.clear()
                load()
            }
        }
    }

    private companion object {
        const val BIZ_TYPE = "REPAIR"
    }
}

/** 只有本人提交的交接收到本单待交接回执，才收起详情。取消、断网及其他动作均不能代替交接成功。 */
internal fun RepairDetailViewModel.UiState.afterAction(
    action: RepairAction?,
    result: Result<RepairActionResult>
): RepairDetailViewModel.UiState {
    val receipt = result.getOrElse { error ->
        val text = if (error is ApiException && error.isNetwork) {
            "操作结果尚未确认，请联网刷新后核实，勿重复派工"
        } else error.message ?: "操作失败"
        return copy(submitting = false, message = text, messageTone = Tone.DANGER)
    }
    if (action != RepairAction.HANDOVER) {
        return copy(submitting = false, message = "操作成功", messageTone = Tone.SUCCESS)
    }
    if (receipt.repairNo == null || receipt.repairNo != order?.repairNo || receipt.status != "WAIT_HANDOVER") {
        return copy(submitting = false, message = "交接结果尚未确认，请联系主任核实", messageTone = Tone.WARNING)
    }
    // 只撤下页面快照，保留本机照片队列和服务器原始凭证。
    return RepairDetailViewModel.UiState(loading = false, user = user, handedOver = true)
}

/**
 * 本轮还缺哪些必拍照片（只统计服务端已确认的）。
 * 提交验收要求本轮到岗照与完工照都齐全。
 */
fun missingRepairPhotos(attachments: List<AttachmentDto>, roundNo: Int?): List<String> {
    val confirmed = attachments.filter { it.roundNo == roundNo }
    val missing = mutableListOf<String>()
    if (confirmed.none { it.stage == STAGE_ARRIVAL }) missing += "到岗照"
    if (confirmed.none { it.stage == STAGE_COMPLETION }) missing += "完工照"
    return missing
}

const val STAGE_FAULT = "FAULT"
const val STAGE_ARRIVAL = "ARRIVAL"
const val STAGE_COMPLETION = "COMPLETION"
const val STAGE_CONFIRM = "CONFIRM"
const val STAGE_SUPPLEMENT = "SUPPLEMENT"
