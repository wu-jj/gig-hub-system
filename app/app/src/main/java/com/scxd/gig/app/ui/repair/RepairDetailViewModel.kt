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
import com.scxd.gig.app.data.model.UserVo
import com.scxd.gig.app.data.repository.AttachmentRepository
import com.scxd.gig.app.data.repository.RepairRepository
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
 * 到岗与完工时间由照片触发，不单独占业务动作：首张到岗照记本轮开始，
 * 首张完工照记本轮完工，请求主任到场前两者必须齐全，且不能有未结束的待料。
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

    fun refresh() = load()

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    private fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = it.detail == null, error = null) }
            repository.detail(repairNo)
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
     * roundNo 固定取当前轮：到岗照与完工照服务端要求必须等于当前轮次，
     * 其余阶段带当前轮也便于按轮次归档。
     */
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
                bizNo = repairNo,
                stage = stage,
                roundNo = order.currentRoundNo,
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
            // 到岗照可能触发状态从返工回到维修中，确认后必须重新拉详情。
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
        act("confirm", order) { id ->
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

    fun voidOrder(reason: String) = withOrder { order ->
        act("void", order) { id ->
            repository.voidOrder(
                RepairVoidRequest(id, repairNo, order.businessVersion!!, reason)
            )
        }
    }

    fun resume(reason: String) = withOrder { order ->
        val roundNo = order.currentRoundNo
            ?: return@withOrder fail("当前没有进行中的轮次")
        act("resume", order) { id ->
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
        if (_state.value.submitting) return
        val idKey = "$key-$repairNo-${order.businessVersion}"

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
        const val BIZ_TYPE = "REPAIR"
    }
}

/**
 * 本轮还缺哪些必拍照片（只统计服务端已确认的）。
 * 请求主任到场要求本轮到岗照与完工照都齐全。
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
