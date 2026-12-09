package com.scxd.gig.app.ui.debug

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.network.ApiException
import com.scxd.gig.app.core.session.SessionStore
import com.scxd.gig.app.core.util.Ids
import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.data.local.PendingPhotoEntity
import com.scxd.gig.app.data.model.AttachmentDto
import com.scxd.gig.app.data.model.DebugAcceptRequest
import com.scxd.gig.app.data.model.DebugActionResult
import com.scxd.gig.app.data.model.DebugClaimRequest
import com.scxd.gig.app.data.model.DebugCorrectionRequest
import com.scxd.gig.app.data.model.DebugDefectRequest
import com.scxd.gig.app.data.model.DebugFeedbackRequest
import com.scxd.gig.app.data.model.DebugInspectRequest
import com.scxd.gig.app.data.model.DebugOrderDetailDto
import com.scxd.gig.app.data.model.DebugOrderDto
import com.scxd.gig.app.data.model.DebugPublishRequest
import com.scxd.gig.app.data.model.DebugReissueRequest
import com.scxd.gig.app.data.model.DebugSubmitRequest
import com.scxd.gig.app.data.model.DebugVoidRequest
import com.scxd.gig.app.data.model.UserAccountDto
import com.scxd.gig.app.data.model.UserVo
import com.scxd.gig.app.data.repository.AttachmentRepository
import com.scxd.gig.app.data.repository.DebugRepository
import com.scxd.gig.app.ui.common.Tone
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

/**
 * 调试单详情与全部现场动作。
 *
 * 幂等：同一意图重试复用同一个 requestId，key 由动作 + 单号 + 版本组成；
 * 版本变了说明单据已被改动，旧 requestId 不再适用，直接换新。
 */
class DebugDetailViewModel(
    private val orderNo: String,
    private val repository: DebugRepository,
    private val attachmentRepository: AttachmentRepository,
    private val sessionStore: SessionStore
) : ViewModel() {

    data class UiState(
        val loading: Boolean = true,
        val error: String? = null,
        val detail: DebugOrderDetailDto? = null,
        val pendingPhotos: List<PendingPhotoEntity> = emptyList(),
        val candidates: List<UserAccountDto> = emptyList(),
        val submitting: Boolean = false,
        val uploading: Boolean = false,
        val message: String? = null,
        val messageTone: Tone = Tone.INFO,
        /** 当前登录身份。放进状态而不是现取会话，保证界面判断与发起请求的是同一个账号。 */
        val user: UserVo? = null
    ) {
        val order: DebugOrderDto? get() = detail?.order
    }

    private val _state = MutableStateFlow(UiState(user = sessionStore.user))
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val requestIds = mutableMapOf<String, String>()

    init {
        viewModelScope.launch {
            attachmentRepository.observePending(BIZ_TYPE, orderNo).collect { records ->
                _state.update { it.copy(pendingPhotos = records) }
            }
        }
        load()
    }

    fun refresh() = load()

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    private fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = it.detail == null, error = null) }
            repository.detail(orderNo)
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

    fun loadCandidates() {
        val user = sessionStore.user ?: return
        if (!user.hasPermission(Perm.DEBUG_CANDIDATES)) return
        viewModelScope.launch {
            repository.candidates()
                .onSuccess { list -> _state.update { it.copy(candidates = list) } }
                .onFailure { error ->
                    _state.update {
                        it.copy(message = error.message ?: "候选人员加载失败", messageTone = Tone.WARNING)
                    }
                }
        }
    }

    // ------------------------------------------------------------------
    // 照片
    // ------------------------------------------------------------------

    fun uploadPhoto(
        path: String,
        stage: String,
        machineCode: String? = null,
        relatedOriginalNo: String? = null,
        supplementReason: String? = null
    ) {
        val order = _state.value.order ?: return
        if (_state.value.uploading) return

        viewModelScope.launch {
            _state.update { it.copy(uploading = true, message = null) }
            val draft = AttachmentRepository.PhotoDraft(
                bizType = BIZ_TYPE,
                bizNo = orderNo,
                stage = stage,
                roundNo = order.currentRoundNo,
                dispatchNo = order.currentDispatchNo,
                machineCode = machineCode,
                shotAt = TimeUtil.nowIso(),
                relatedOriginalNo = relatedOriginalNo,
                supplementReason = supplementReason,
                file = File(path)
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
        val dispatchNo = order.currentDispatchNo
            ?: return@withOrder fail("当前没有待接的派发批次")
        act("accept", order) { id ->
            repository.accept(
                DebugAcceptRequest(id, orderNo, dispatchNo, order.businessVersion!!)
            )
        }
    }

    fun feedback(items: List<String>, description: String) = withOrder { order ->
        val dispatchNo = order.currentDispatchNo
            ?: return@withOrder fail("当前没有派发批次")
        val roundNo = order.currentRoundNo
            ?: return@withOrder fail("当前没有进行中的轮次")
        act("feedback", order) { id ->
            repository.feedback(
                DebugFeedbackRequest(
                    requestId = id,
                    orderNo = orderNo,
                    dispatchNo = dispatchNo,
                    roundNo = roundNo,
                    businessVersion = order.businessVersion!!,
                    items = items,
                    description = description
                )
            )
        }
    }

    fun submitForInspection(description: String?) = withOrder { order ->
        val dispatchNo = order.currentDispatchNo
            ?: return@withOrder fail("当前没有派发批次")
        val roundNo = order.currentRoundNo
            ?: return@withOrder fail("当前没有进行中的轮次")
        act("submit", order) { id ->
            repository.submit(
                DebugSubmitRequest(
                    requestId = id,
                    orderNo = orderNo,
                    dispatchNo = dispatchNo,
                    roundNo = roundNo,
                    businessVersion = order.businessVersion!!,
                    description = description?.takeIf { it.isNotBlank() }
                )
            )
        }
    }

    fun claim() = withOrder { order ->
        val roundNo = order.currentRoundNo
            ?: return@withOrder fail("当前没有待检轮次")
        act("claim", order) { id ->
            repository.claim(
                DebugClaimRequest(
                    requestId = id,
                    orderNo = orderNo,
                    roundNo = roundNo,
                    businessVersion = order.businessVersion!!
                )
            )
        }
    }

    fun inspect(
        result: String,
        defects: List<DebugDefectRequest>,
        remark: String?
    ) = withOrder { order ->
        val roundNo = order.currentRoundNo
            ?: return@withOrder fail("当前没有待检轮次")
        act("inspect", order) { id ->
            repository.inspect(
                DebugInspectRequest(
                    requestId = id,
                    orderNo = orderNo,
                    roundNo = roundNo,
                    businessVersion = order.businessVersion!!,
                    result = result,
                    defects = defects,
                    remark = remark?.takeIf { it.isNotBlank() }
                )
            )
        }
    }

    fun voidOrder(reason: String) = withOrder { order ->
        act("void", order) { id ->
            repository.voidOrder(
                DebugVoidRequest(id, orderNo, order.businessVersion!!, reason)
            )
        }
    }

    fun correction(
        relatedRoundNo: Int,
        correctionType: String,
        reason: String
    ) = withOrder { order ->
        act("correction", order) { id ->
            repository.correction(
                DebugCorrectionRequest(
                    requestId = id,
                    orderNo = orderNo,
                    businessVersion = order.businessVersion!!,
                    relatedRoundNo = relatedRoundNo,
                    correctionType = correctionType,
                    reason = reason
                )
            )
        }
    }

    fun publish(
        assignType: String,
        assigneeId: Long?,
        preparationDescription: String?,
        remark: String?
    ) = withOrder { order ->
        act("publish", order) { id ->
            repository.publish(
                DebugPublishRequest(
                    requestId = id,
                    orderNo = orderNo,
                    businessVersion = order.businessVersion!!,
                    preparationDescription = preparationDescription?.takeIf { it.isNotBlank() },
                    assignType = assignType,
                    assigneeId = assigneeId,
                    remark = remark?.takeIf { it.isNotBlank() }
                )
            )
        }
    }

    fun reissue(
        feedbackNo: String,
        assignType: String,
        assigneeId: Long?,
        resolutionDescription: String,
        remark: String?
    ) = withOrder { order ->
        act("reissue", order) { id ->
            repository.reissue(
                DebugReissueRequest(
                    requestId = id,
                    orderNo = orderNo,
                    businessVersion = order.businessVersion!!,
                    feedbackNo = feedbackNo,
                    resolutionDescription = resolutionDescription,
                    assignType = assignType,
                    assigneeId = assigneeId,
                    remark = remark?.takeIf { it.isNotBlank() }
                )
            )
        }
    }

    // ------------------------------------------------------------------
    // 内部
    // ------------------------------------------------------------------

    private fun withOrder(block: (DebugOrderDto) -> Unit) {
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
        order: DebugOrderDto,
        block: suspend (String) -> Result<DebugActionResult>
    ) {
        if (_state.value.submitting) return
        val idKey = "$key-$orderNo-${order.businessVersion}"

        viewModelScope.launch {
            _state.update { it.copy(submitting = true, message = null) }
            val requestId = requestIds.getOrPut(idKey) { Ids.requestId() }

            block(requestId).fold(
                onSuccess = {
                    requestIds.remove(idKey)
                    _state.update {
                        it.copy(submitting = false, message = "操作成功", messageTone = Tone.SUCCESS)
                    }
                    load()
                },
                onFailure = { error ->
                    // 版本冲突说明单据已被他人改动，重试同一 requestId 没有意义。
                    if ((error as? ApiException)?.needsRefresh == true) requestIds.remove(idKey)
                    _state.update {
                        it.copy(
                            submitting = false,
                            message = error.message ?: "操作失败",
                            messageTone = Tone.DANGER
                        )
                    }
                }
            )
        }
    }

    private companion object {
        const val BIZ_TYPE = "DEBUG"
    }
}

/** 本轮还缺哪些必拍照片（只统计服务端已确认的）。 */
fun missingDebugPhotos(attachments: List<AttachmentDto>, roundNo: Int?): List<String> {
    val confirmed = attachments.filter { it.roundNo == roundNo }
    val missing = mutableListOf<String>()
    // 首轮要求工位照与产品照齐全；返工与纠错轮只要求本轮新增产品照。
    if (roundNo == null || roundNo <= 1) {
        if (confirmed.none { it.stage == STAGE_STATION }) missing += "工位照"
    }
    if (confirmed.none { it.stage == STAGE_PRODUCT }) missing += "产品完工照"
    return missing
}

const val STAGE_STATION = "STATION"
const val STAGE_PRODUCT = "PRODUCT"
const val STAGE_EVIDENCE = "EVIDENCE"
const val STAGE_FEEDBACK = "FEEDBACK"
const val STAGE_SUPPLEMENT = "SUPPLEMENT"
