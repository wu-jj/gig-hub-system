package com.scxd.gig.app.ui.purchase

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scxd.gig.app.core.network.ApiException
import com.scxd.gig.app.core.session.SessionStore
import com.scxd.gig.app.core.util.PendingRequestIds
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
import com.scxd.gig.app.ui.common.DetailPhotoPage
import com.scxd.gig.app.ui.common.DetailPhotoSync
import com.scxd.gig.app.ui.common.Tone
import com.scxd.gig.app.ui.repair.repairActions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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
        override val loading: Boolean = true,
        val error: String? = null,
        val detail: PurchaseOrderDetailDto? = null,
        override val pendingPhotos: List<PendingPhotoEntity> = emptyList(),
        override val submitting: Boolean = false,
        override val uploading: Boolean = false,
        override val message: String? = null,
        override val messageTone: Tone = Tone.INFO,
        /** 当前登录身份。放进状态而不是现取会话，保证界面判断与发起请求的是同一个账号。 */
        val user: UserVo? = null
    ) : DetailPhotoPage<UiState> {
        override fun updatePhotos(records: List<PendingPhotoEntity>, busy: Boolean, text: String?, tone: Tone) =
            copy(pendingPhotos = records, uploading = busy, message = text, messageTone = tone)

        val order: PurchaseOrderDto? get() = detail?.order
        val canAct: Boolean get() = order != null && !loading && !uploading && !submitting && error == null
    }

    private val _state = MutableStateFlow(UiState(user = sessionStore.user))
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val pending = PendingRequestIds<Any>()

    private var generation = 0
    private val photos = DetailPhotoSync(viewModelScope, _state, attachmentRepository, sessionStore,
        BIZ_TYPE, purchaseNo, ::load)

    init {
        load()
    }

    fun refresh() {
        if (!_state.value.submitting && !_state.value.uploading) load()
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    /** 只接收最后一次请求。刷新失败后清除旧版本，防止继续展示已失权的操作和数据。 */
    private fun load() {
        photos.loadingStarted()
        val token = ++generation
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            val response = repository.detail(purchaseNo)
            if (token != generation) return@launch
            response
                .onSuccess { detail ->
                    _state.update { it.copy(loading = false, detail = detail, error = null) }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(loading = false, detail = null, error = error.message ?: "详情加载失败")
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

    fun approve(result: String, reason: String?) = withOrder(PurchaseActions::approve) { order ->
        if (!validPurchaseDecision(result, reason)) {
            fail("请选择审批结果，驳回时须填写原因")
            return@withOrder
        }
        val request = PurchaseApproveRequest(
            requestId = "",
            purchaseNo = purchaseNo,
            businessVersion = order.businessVersion!!,
            result = result,
            reason = reason?.trim()?.takeIf { it.isNotBlank() }
        )
        act(request) { id -> repository.approve(request.copy(requestId = id)) }
    }

    fun procure(description: String?) = withOrder(PurchaseActions::procure) { order ->
        val request = PurchaseProcureRequest(
            requestId = "",
            purchaseNo = purchaseNo,
            businessVersion = order.businessVersion!!,
            description = description?.takeIf { it.isNotBlank() }
        )
        act(request) { id -> repository.procure(request.copy(requestId = id)) }
    }

    fun arrive(remark: String?) = withOrder(PurchaseActions::arrive) { order ->
        val request = PurchaseArriveRequest(
            requestId = "",
            purchaseNo = purchaseNo,
            businessVersion = order.businessVersion!!,
            remark = remark?.takeIf { it.isNotBlank() }
        )
        act(request) { id -> repository.arrive(request.copy(requestId = id)) }
    }

    fun receive(remark: String?) = withOrder(PurchaseActions::receive) { order ->
        val request = PurchaseReceiveRequest(
            requestId = "",
            purchaseNo = purchaseNo,
            businessVersion = order.businessVersion!!,
            remark = remark?.takeIf { it.isNotBlank() }
        )
        act(request) { id -> repository.receive(request.copy(requestId = id)) }
    }

    /**
     * 准备重提：采购单本身不带维修轮次，重提必须带当前轮次，
     * 所以先读一次维修单拿到当前轮次再跳转，避免提交一个服务端必然拒绝的轮次。
     */
    fun prepareResubmit(onReady: (String, Int, String) -> Unit) {
        val order = actionableOrder(PurchaseActions::resubmit) ?: return
        val repairNo = order.repairNo
        val rejectedNo = order.purchaseNo
        if (repairNo.isNullOrBlank() || rejectedNo.isNullOrBlank()) {
            fail("单据信息不完整，请刷新后重试")
            return
        }
        _state.update { it.copy(submitting = true, message = null) }
        viewModelScope.launch {
            repairRepository.detail(repairNo).fold(
                onSuccess = { detail ->
                    _state.update { it.copy(submitting = false) }
                    val roundNo = detail.order?.currentRoundNo
                    if (roundNo == null) {
                        fail("维修单缺少当前轮次，无法重提")
                    } else if (!repairActions(detail, _state.value.user).applyPurchase) {
                        fail("当前维修单已不允许重提采购，请刷新维修单")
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

    /** 弹窗期间可能发生刷新，提交时按最新详情重新判定。 */
    private fun actionableOrder(allowed: (PurchaseActions) -> Boolean): PurchaseOrderDto? {
        val current = _state.value
        val detail = current.detail ?: return null
        if (!current.canAct || !allowed(computeActions(detail, current.user))) return null
        return detail.order
    }

    private fun withOrder(allowed: (PurchaseActions) -> Boolean, block: (PurchaseOrderDto) -> Unit) {
        val order = actionableOrder(allowed) ?: return
        if (order.businessVersion == null) {
            fail("单据信息不完整，请刷新后重试")
            return
        }
        block(order)
    }

    private fun fail(message: String) {
        _state.update { it.copy(message = message, messageTone = Tone.DANGER) }
    }

    private fun act(
        command: Any,
        block: suspend (String) -> Result<PurchaseActionResult>
    ) {
        if (!_state.value.canAct) return
        _state.update { it.copy(submitting = true, message = null) }
        viewModelScope.launch {
            val requestId = pending.forCommand(command)

            block(requestId).fold(
                onSuccess = {
                    pending.clear()
                    _state.update {
                        it.copy(submitting = false, message = "操作成功", messageTone = Tone.SUCCESS)
                    }
                    load()
                },
                onFailure = { error ->
                    // 首位审批人已处理、版本过期或权限变更后，回读原单再开放操作。
                    val refresh = error is ApiException && (error.needsRefresh || error.isForbidden)
                    if (refresh) pending.clear()
                    _state.update {
                        it.copy(
                            submitting = false,
                            message = error.message ?: "操作失败",
                            messageTone = Tone.DANGER
                        )
                    }
                    if (refresh) load()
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

internal fun validPurchaseDecision(result: String, reason: String?): Boolean =
    result == "APPROVED" || (result == "REJECTED" && !reason.isNullOrBlank())
