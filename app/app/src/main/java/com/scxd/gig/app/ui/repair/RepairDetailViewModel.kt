package com.scxd.gig.app.ui.repair

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scxd.gig.app.core.network.ApiException
import com.scxd.gig.app.core.session.SessionStore
import com.scxd.gig.app.core.util.Ids
import com.scxd.gig.app.core.util.TimeUtil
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
import com.scxd.gig.app.ui.common.Tone
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

/**
 * 维修单详情与全部现场动作。
 *
 * 确认接单与开工各自留痕。提交验收前要求本轮照片齐全且没有未结束的待料。
 *
 * 幂等：同一意图重试复用同一个 requestId，key 由动作 + 单号 + 版本组成；
 * 版本变了说明单据已被改动，旧 requestId 不再适用，直接换新。
 */
class RepairDetailViewModel(
    private val repairNo: String,
    private val repository: RepairRepository,
    private val attachmentRepository: AttachmentRepository,
    private val sessionStore: SessionStore
) : ViewModel() {

    data class UiState(
        val loading: Boolean = true,
        val error: String? = null,
        val detail: RepairOrderDetailDto? = null,
        val pendingPhotos: List<PendingPhotoEntity> = emptyList(),
        val submitting: Boolean = false,
        val uploading: Boolean = false,
        val message: String? = null,
        val messageTone: Tone = Tone.INFO,
        /** 当前登录身份。放进状态而不是现取会话，保证界面判断与发起请求的是同一个账号。 */
        val user: UserVo? = null
    ) {
        val order: RepairOrderDto? get() = detail?.order
    }

    private val orderBaseUrl = sessionStore.baseUrl
    private val _state = MutableStateFlow(UiState(user = sessionStore.user))
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val requestIds = mutableMapOf<String, String>()

    init {
        viewModelScope.launch {
            attachmentRepository.observePending(BIZ_TYPE, repairNo).collect { records ->
                _state.update { it.copy(pendingPhotos = records) }
            }
        }
        load()
    }

    private var generation = 0

    fun refresh() {
        if (!_state.value.submitting && !_state.value.uploading) load()
    }

    suspend fun candidates(crossWorkshop: Boolean) = repository.workflowCandidates(repairNo, crossWorkshop)

    suspend fun shifts(workshopId: Long, employeeId: Long) = repository.dispatchShifts(workshopId, employeeId)

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    private fun load() {
        val request = ++generation
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            val response = repository.detail(repairNo)
            if (generation != request) return@launch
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

    // ------------------------------------------------------------------
    // 照片
    // ------------------------------------------------------------------

    /**
     * 上传一张照片。
     * 到岗照和完工照使用发起拍照时的轮次，服务端核对该轮次是否仍为当前轮。
     */
    fun uploadPhoto(path: String, capture: CaptureRequest) {
        if (_state.value.uploading) return

        viewModelScope.launch {
            _state.update { it.copy(uploading = true, message = null) }
            val draft = AttachmentRepository.PhotoDraft(
                bizType = BIZ_TYPE,
                bizNo = repairNo,
                stage = capture.stage,
                roundNo = capture.roundNo,
                machineCode = capture.uploadMachineCode,
                relatedOriginalNo = capture.relatedOriginalNo,
                supplementReason = capture.supplementReason,
                shotAt = TimeUtil.nowIso(),
                file = File(path),
                ownerUserId = capture.ownerUserId,
                baseUrl = orderBaseUrl
            )
            val outcome = attachmentRepository.submit(draft)
            val confirmed = outcome is AttachmentRepository.SubmitOutcome.Confirmed
            val (text, tone) = when (outcome) {
                is AttachmentRepository.SubmitOutcome.Confirmed ->
                    "照片已上传并经服务端确认" to Tone.SUCCESS

                is AttachmentRepository.SubmitOutcome.Queued ->
                    "网络不可用，照片已暂存本机待同步" to Tone.WARNING

                is AttachmentRepository.SubmitOutcome.Rejected ->
                    "照片被服务端拒绝：${outcome.message}" to Tone.DANGER
            }
            _state.update { it.copy(uploading = false, message = text, messageTone = tone) }
            // 只有服务端确认的本轮照片才算有效凭证，回读后再开放报完工。
            if (confirmed) load()
        }
    }

    fun retryPending(record: PendingPhotoEntity) {
        viewModelScope.launch {
            attachmentRepository.retry(record)
            load()
        }
    }

    fun discardPending(record: PendingPhotoEntity) {
        viewModelScope.launch { attachmentRepository.discard(record) }
    }

    // ------------------------------------------------------------------
    // 业务动作
    // ------------------------------------------------------------------

    fun accept() = withOrder { order ->
        act("accept", order) { id ->
            repository.accept(
                RepairAcceptRequest(id, repairNo, order.businessVersion!!)
            )
        }
    }

    /** 员工回执和领导处置共用同一版本。更换人员、班次、原因或审批申请意味着新意图。 */
    internal fun workflow(
        action: RepairAction,
        reason: String? = null,
        targetUserId: Long? = null,
        scheduleId: Long? = null,
        exceptionNo: String? = null
    ) = withOrder { order ->
        if (action.name !in _state.value.detail?.availableActions.orEmpty()) {
            return@withOrder fail("该工单已变更，请刷新后查看")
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
        act(request.toString(), order) { id -> repository.workflow(request.copy(requestId = id)) }
    }

    fun requestConfirm(remark: String?) = withOrder { order ->
        val roundNo = order.currentRoundNo
            ?: return@withOrder fail("当前没有进行中的轮次")
        act("requestConfirm", order) { id ->
            repository.requestConfirm(
                RepairRequestConfirmRequest(
                    requestId = id,
                    repairNo = repairNo,
                    roundNo = roundNo,
                    businessVersion = order.businessVersion!!,
                    remark = remark?.takeIf { it.isNotBlank() }
                )
            )
        }
    }

    fun confirm(result: String, reason: String?) = withOrder { order ->
        val roundNo = order.currentRoundNo
            ?: return@withOrder fail("当前没有待确认的轮次")
        act("confirm-$result-$reason", order) { id ->
            repository.confirm(
                RepairConfirmRequest(
                    requestId = id,
                    repairNo = repairNo,
                    roundNo = roundNo,
                    businessVersion = order.businessVersion!!,
                    result = result,
                    reason = reason?.takeIf { it.isNotBlank() }
                )
            )
        }
    }

    fun voidOrder(reason: String, relatedRepairNo: String?) = withOrder { order ->
        act("void-$relatedRepairNo-$reason", order) { id ->
            repository.voidOrder(
                RepairVoidRequest(id, repairNo, order.businessVersion!!, reason, relatedRepairNo)
            )
        }
    }

    fun resume(reason: String) = withOrder { order ->
        val roundNo = order.currentRoundNo
            ?: return@withOrder fail("当前没有进行中的轮次")
        act("resume-$reason", order) { id ->
            repository.resume(
                RepairResumeRequest(
                    requestId = id,
                    repairNo = repairNo,
                    roundNo = roundNo,
                    businessVersion = order.businessVersion!!,
                    reason = reason
                )
            )
        }
    }

    // ------------------------------------------------------------------
    // 内部
    // ------------------------------------------------------------------

    private fun withOrder(block: (RepairOrderDto) -> Unit) {
        val order = _state.value.order
        if (order == null || order.businessVersion == null) {
            fail("单据信息不完整，请刷新后重试")
            return
        }
        block(order)
    }

    private fun fail(message: String) {
        _state.update { it.copy(message = message, messageTone = Tone.DANGER) }
    }

    private fun act(
        key: String,
        order: RepairOrderDto,
        block: suspend (String) -> Result<RepairActionResult>
    ) {
        val current = _state.value
        if (current.submitting || current.uploading || current.loading || current.error != null) return
        val idKey = "$key-$repairNo-${order.businessVersion}"

        // 先锁定按钮，再启动协程，避免同一帧连点发送两次。
        _state.update { it.copy(submitting = true, message = null) }
        viewModelScope.launch {
            val requestId = requestIds.getOrPut(idKey) { Ids.requestId() }

            block(requestId).fold(
                onSuccess = {
                    requestIds.clear()
                    _state.update {
                        it.copy(submitting = false, message = "操作成功", messageTone = Tone.SUCCESS)
                    }
                    load()
                },
                onFailure = { error ->
                    // 被改派或已由他人处理时，撤销旧入口。断网则保留本次请求标识供重试。
                    val refresh = error is ApiException && (error.needsRefresh || error.isForbidden)
                    if (refresh) requestIds.clear()
                    _state.update {
                        it.copy(
                            submitting = false,
                            message = if (error is ApiException && error.isNetwork) {
                                "操作结果尚未确认，请联网刷新后核实，勿重复派工"
                            } else error.message ?: "操作失败",
                            messageTone = Tone.DANGER
                        )
                    }
                    if (refresh) load()
                }
            )
        }
    }

    private companion object {
        const val BIZ_TYPE = "REPAIR"
    }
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
