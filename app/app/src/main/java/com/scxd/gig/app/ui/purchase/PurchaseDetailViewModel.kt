package com.scxd.gig.app.ui.purchase

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scxd.gig.app.core.network.ApiException
import com.scxd.gig.app.core.session.SessionStore
import com.scxd.gig.app.core.util.Ids
import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.data.local.PendingPhotoEntity
import com.scxd.gig.app.data.model.PurchaseActionResult
import com.scxd.gig.app.data.model.PurchaseApproveRequest
import com.scxd.gig.app.data.model.PurchaseArriveRequest
import com.scxd.gig.app.data.model.PurchaseOrderDetailDto
import com.scxd.gig.app.data.model.PurchaseOrderDto
import com.scxd.gig.app.data.model.PurchaseProcureRequest
import com.scxd.gig.app.data.model.PurchaseReceiveRequest
import com.scxd.gig.app.data.model.UserVo
import com.scxd.gig.app.data.repository.AttachmentRepository
import com.scxd.gig.app.data.repository.PurchaseRepository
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
 * 采购版本单详情与履约动作。
 *
 * 采购子状态独立演进：驳回不等于维修已恢复，只有领用或说明原因恢复才结束待料。
 * 采购照片必须绑定当前版本：旧版本补传会被服务端拒绝，所以上传时固定带本单 version。
 */
class PurchaseDetailViewModel(
    private val purchaseNo: String,
    private val repository: PurchaseRepository,
    private val repairRepository: RepairRepository,
    private val attachmentRepository: AttachmentRepository,
    private val sessionStore: SessionStore
) : ViewModel() {

    data class UiState(
        val loading: Boolean = true,
        val error: String? = null,
        val detail: PurchaseOrderDetailDto? = null,
        val pendingPhotos: List<PendingPhotoEntity> = emptyList(),
        val submitting: Boolean = false,
        val uploading: Boolean = false,
        val message: String? = null,
        val messageTone: Tone = Tone.INFO,
        /** 当前登录身份。放进状态而不是现取会话，保证界面判断与发起请求的是同一个账号。 */
        val user: UserVo? = null
    ) {
        val order: PurchaseOrderDto? get() = detail?.order
    }

    private val orderBaseUrl = sessionStore.baseUrl
    private val _state = MutableStateFlow(UiState(user = sessionStore.user))
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val requestIds = mutableMapOf<String, String>()

    init {
        viewModelScope.launch {
            attachmentRepository.observePending(BIZ_TYPE, purchaseNo).collect { records ->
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
            repository.detail(purchaseNo)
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

    /** 申请佐证与到货凭证都绑定当前采购版本，版本变了必须刷新后重拍。 */
    fun uploadPhoto(path: String, capture: CaptureRequest) {
        if (_state.value.uploading) return

        viewModelScope.launch {
            _state.update { it.copy(uploading = true, message = null) }
            val draft = AttachmentRepository.PhotoDraft(
                bizType = BIZ_TYPE,
                bizNo = purchaseNo,
                stage = capture.stage,
                purchaseVersion = capture.purchaseVersion,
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

    fun approve(result: String, reason: String?) = withOrder { order ->
        act("approve", order) { id ->
            repository.approve(
                PurchaseApproveRequest(
                    requestId = id,
                    purchaseNo = purchaseNo,
                    businessVersion = order.businessVersion!!,
                    result = result,
                    reason = reason?.takeIf { it.isNotBlank() }
                )
            )
        }
    }

    fun procure(description: String?) = withOrder { order ->
        act("procure", order) { id ->
            repository.procure(
                PurchaseProcureRequest(
                    requestId = id,
                    purchaseNo = purchaseNo,
                    businessVersion = order.businessVersion!!,
                    description = description?.takeIf { it.isNotBlank() }
                )
            )
        }
    }

    fun arrive(remark: String?) = withOrder { order ->
        act("arrive", order) { id ->
            repository.arrive(
                PurchaseArriveRequest(
                    requestId = id,
                    purchaseNo = purchaseNo,
                    businessVersion = order.businessVersion!!,
                    remark = remark?.takeIf { it.isNotBlank() }
                )
            )
        }
    }

    fun receive(remark: String?) = withOrder { order ->
        act("receive", order) { id ->
            repository.receive(
                PurchaseReceiveRequest(
                    requestId = id,
                    purchaseNo = purchaseNo,
                    businessVersion = order.businessVersion!!,
                    remark = remark?.takeIf { it.isNotBlank() }
                )
            )
        }
    }

    /**
     * 准备重提：采购单本身不带维修轮次，重提必须带当前轮次，
     * 所以先读一次维修单拿到当前轮次再跳转，避免提交一个服务端必然拒绝的轮次。
     */
    fun prepareResubmit(onReady: (String, Int, String) -> Unit) {
        val order = _state.value.order ?: return
        val repairNo = order.repairNo
        val rejectedNo = order.purchaseNo
        if (repairNo.isNullOrBlank() || rejectedNo.isNullOrBlank()) {
            fail("单据信息不完整，请刷新后重试")
            return
        }
        if (_state.value.submitting) return

        viewModelScope.launch {
            _state.update { it.copy(submitting = true, message = null) }
            repairRepository.detail(repairNo).fold(
                onSuccess = { detail ->
                    _state.update { it.copy(submitting = false) }
                    val roundNo = detail.order?.currentRoundNo
                    if (roundNo == null) {
                        fail("维修单缺少当前轮次，无法重提")
                    } else {
                        onReady(repairNo, roundNo, rejectedNo)
                    }
                },
                onFailure = { error ->
                    _state.update {
                        it.copy(
                            submitting = false,
                            message = error.message ?: "读取维修单失败",
                            messageTone = Tone.DANGER
                        )
                    }
                }
            )
        }
    }

    // ------------------------------------------------------------------
    // 内部
    // ------------------------------------------------------------------

    private fun withOrder(block: (PurchaseOrderDto) -> Unit) {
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
        order: PurchaseOrderDto,
        block: suspend (String) -> Result<PurchaseActionResult>
    ) {
        if (_state.value.submitting) return
        val idKey = "$key-$purchaseNo-${order.businessVersion}"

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
        const val BIZ_TYPE = "PURCHASE"
    }
}

const val STAGE_PURCHASE_EVIDENCE = "PURCHASE_EVIDENCE"
const val STAGE_ARRIVED = "ARRIVED"
