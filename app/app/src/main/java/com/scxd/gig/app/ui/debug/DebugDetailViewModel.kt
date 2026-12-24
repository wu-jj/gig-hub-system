package com.scxd.gig.app.ui.debug

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.network.ApiException
import com.scxd.gig.app.core.session.SessionStore
import com.scxd.gig.app.core.util.PendingRequestIds
import com.scxd.gig.app.data.local.PendingPhotoEntity
import com.scxd.gig.app.data.model.DebugAcceptRequest
import com.scxd.gig.app.data.model.DebugActionResult
import com.scxd.gig.app.data.model.DebugClaimRequest
import com.scxd.gig.app.data.model.DebugCorrectionRequest
import com.scxd.gig.app.data.model.DebugDefectRequest
import com.scxd.gig.app.data.model.DebugFeedbackRequest
import com.scxd.gig.app.data.model.DebugInspectRequest
import com.scxd.gig.app.data.model.DebugOrderDetailDto
import com.scxd.gig.app.data.model.DebugOrderDto
import com.scxd.gig.app.data.model.DebugSubmitRequest
import com.scxd.gig.app.data.model.DebugVoidRequest
import com.scxd.gig.app.data.model.UserAccountDto
import com.scxd.gig.app.data.model.UserVo
import com.scxd.gig.app.data.repository.AttachmentRepository
import com.scxd.gig.app.data.repository.DebugRepository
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
 * 调试单详情与全部现场动作。
 *
 * 将尚未填入请求标识的完整命令作为重试依据，改动检验结论、尺寸或派发人后须使用新标识。
 */
class DebugDetailViewModel(
    private val orderNo: String,
    private val repository: DebugRepository,
    private val attachmentRepository: AttachmentRepository,
    private val sessionStore: SessionStore
) : ViewModel() {

    data class UiState(
        override val loading: Boolean = true,
        val error: String? = null,
        val detail: DebugOrderDetailDto? = null,
        val inspectionDraft: InspectionDraft? = null,
        val feedbackDraft: FeedbackDraft? = null,
        override val pendingPhotos: List<PendingPhotoEntity> = emptyList(),
        val candidates: List<UserAccountDto> = emptyList(),
        override val submitting: Boolean = false,
        override val uploading: Boolean = false,
        override val message: String? = null,
        override val messageTone: Tone = Tone.INFO,
        /** 当前登录身份。放进状态而不是现取会话，保证界面判断与发起请求的是同一个账号。 */
        val user: UserVo? = null
    ) : DetailPhotoPage<UiState> {
        override fun updatePhotos(records: List<PendingPhotoEntity>, busy: Boolean, text: String?, tone: Tone) =
            copy(pendingPhotos = records, uploading = busy, message = text, messageTone = tone)

        val order: DebugOrderDto? get() = detail?.order

        /** 已拍的佐证须先得到确认，避免反馈提交后转入待处理状态，离线照片无法再补传。 */
        internal val feedbackPending: Boolean get() = pendingPhotos.any {
            it.bizType == "DEBUG" && it.bizNo == order?.orderNo && it.ownerUserId == user?.userId &&
                it.stage == STAGE_FEEDBACK && it.dispatchNo == order?.currentDispatchNo &&
                it.roundNo == order?.currentRoundNo
        }

        /** 同一人同一派次、轮次拍照回读时才续填。改派、换人、结单均丢弃旧草稿。 */
        internal fun refreshed(fresh: DebugOrderDetailDto, currentUser: UserVo?): UiState {
            val sameTask = user?.userId != null &&
                user.userId == currentUser?.userId && order?.orderNo == fresh.order?.orderNo &&
                order?.currentDispatchNo == fresh.order?.currentDispatchNo &&
                order?.currentRoundNo == fresh.order?.currentRoundNo
            val allowed = computeDebugActions(fresh, currentUser)
            return copy(loading = false, detail = fresh, error = null,
                inspectionDraft = inspectionDraft.takeIf { sameTask && allowed.inspect },
                feedbackDraft = feedbackDraft.takeIf { sameTask && allowed.feedback })
        }
    }

    private val _state = MutableStateFlow(UiState(user = sessionStore.user))
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val requestIds = PendingRequestIds<Any>()

    private var generation = 0
    private val photos = DetailPhotoSync(viewModelScope, _state, attachmentRepository, sessionStore,
        BIZ_TYPE, orderNo, ::load)

    init {
        load()
    }

    fun refresh() {
        if (!_state.value.submitting && !_state.value.uploading) load()
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    private fun load() {
        photos.loadingStarted()
        val token = ++generation
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            val response = repository.detail(orderNo)
            if (token != generation) return@launch
            response
                .onSuccess { detail ->
                    _state.update { it.refreshed(detail, sessionStore.user) }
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
        _state.update { it.copy(candidates = emptyList()) }
        viewModelScope.launch {
            repository.candidates()
                .onSuccess { list ->
                    val candidates = list.debugCandidates(user)
                    _state.update { it.copy(candidates = candidates) }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(message = error.message ?: "候选人员加载失败", messageTone = Tone.WARNING)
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

    fun accept() = withOrder(DebugActions::accept) { order ->
        val dispatchNo = order.currentDispatchNo
            ?: return@withOrder fail("当前没有待接的派发批次")
        val request = DebugAcceptRequest("", orderNo, dispatchNo, order.businessVersion!!)
        act(request) { id -> repository.accept(request.copy(requestId = id)) }
    }

    fun editFeedback(draft: FeedbackDraft?) {
        _state.update { it.copy(feedbackDraft = draft) }
    }

    fun feedback(items: List<String>, description: String) = withOrder(DebugActions::feedback) { order ->
        if (_state.value.feedbackPending) return@withOrder fail("请先处理本次待同步的准备反馈照")
        if (items.none { it.isNotBlank() } || description.isBlank()) return@withOrder fail("请勾选缺项并填写现场说明")
        val dispatchNo = order.currentDispatchNo
            ?: return@withOrder fail("当前没有派发批次")
        val roundNo = order.currentRoundNo
            ?: return@withOrder fail("当前没有进行中的轮次")
        val request = DebugFeedbackRequest(
            requestId = "", orderNo = orderNo, dispatchNo = dispatchNo, roundNo = roundNo,
            businessVersion = order.businessVersion!!, items = items.map { it.trim() }, description = description.trim()
        )
        act(request) { id -> repository.feedback(request.copy(requestId = id)) }
    }

    fun submitForInspection(description: String?) = withOrder(DebugActions::submit) { order ->
        val dispatchNo = order.currentDispatchNo
            ?: return@withOrder fail("当前没有派发批次")
        val roundNo = order.currentRoundNo
            ?: return@withOrder fail("当前没有进行中的轮次")
        val detail = _state.value.detail ?: return@withOrder
        val missing = missingDebugPhotos(detail)
        if (missing.isNotEmpty()) return@withOrder fail("本轮还缺：${missing.joinToString("、")}")
        val request = DebugSubmitRequest(
            requestId = "", orderNo = orderNo, dispatchNo = dispatchNo, roundNo = roundNo,
            businessVersion = order.businessVersion!!, description = description?.trim()?.ifEmpty { null }
        )
        act(request) { id -> repository.submit(request.copy(requestId = id)) }
    }

    fun claim() = withOrder(DebugActions::claim) { order ->
        val roundNo = order.currentRoundNo
            ?: return@withOrder fail("当前没有待检轮次")
        val dispatchNo = order.currentDispatchNo ?: return@withOrder fail("当前没有送检派次，请刷新")
        val userId = sessionStore.user?.userId ?: return@withOrder fail("当前账号已切换，请刷新")
        val request = DebugClaimRequest("", orderNo, roundNo, order.businessVersion!!)
        act(request) { id -> repository.claim(request.copy(requestId = id), dispatchNo, userId) }
    }

    /** 主动取消时清空表单，拍照跳转和普通刷新不视为取消。 */
    fun editInspection(draft: InspectionDraft?) {
        _state.update { it.copy(inspectionDraft = draft) }
    }

    fun inspect(
        result: String,
        defects: List<DebugDefectRequest>,
        remark: String?
    ) = withOrder(DebugActions::inspect) { order ->
        val rows = defects.map { DefectDraft(it.dimensionName, it.standard, it.measured) }
        if (!canSubmitInspection(result, rows)) return@withOrder fail("请先选择检验结论，不合格时须完整填写尺寸明细")
        val roundNo = order.currentRoundNo
            ?: return@withOrder fail("当前没有待检轮次")
        val request = DebugInspectRequest(
            requestId = "", orderNo = orderNo, roundNo = roundNo, businessVersion = order.businessVersion!!,
            result = result.trim(),
            defects = defects.map { DebugDefectRequest(it.dimensionName.trim(), it.standard.trim(), it.measured.trim()) },
            remark = remark?.trim()?.ifEmpty { null }
        )
        act(request) { id -> repository.inspect(request.copy(requestId = id)) }
    }

    fun voidOrder(reason: String) = withOrder(DebugActions::voidOrder) { order ->
        if (reason.isBlank()) return@withOrder fail("请填写作废原因")
        val request = DebugVoidRequest("", orderNo, order.businessVersion!!, reason.trim())
        act(request) { id -> repository.voidOrder(request.copy(requestId = id)) }
    }

    fun correction(
        relatedRoundNo: Int,
        correctionType: String,
        reason: String
    ) = withOrder(DebugActions::correction) { order ->
        if (reason.isBlank()) return@withOrder fail("请填写纠错原因")
        if (_state.value.detail?.correctableRounds(sessionStore.user)?.none { it.roundNo == relatedRoundNo } != false) {
            return@withOrder fail("请选择本人有权纠正的已判定轮次")
        }
        val request = DebugCorrectionRequest(
            requestId = "", orderNo = orderNo, businessVersion = order.businessVersion!!,
            relatedRoundNo = relatedRoundNo, correctionType = correctionType.trim(), reason = reason.trim()
        )
        act(request) { id -> repository.correction(request.copy(requestId = id)) }
    }

    /** 首次派发与原单重派都需重新核实四项必备条件。 */
    internal fun publish(form: DebugDispatchForm) = withOrder(DebugActions::publish) { order ->
        val request = form.publishRequest(orderNo, order.businessVersion!!)
            ?: return@withOrder fail("请确认前四项准备工作")
        act(request) { id -> repository.publish(request.copy(requestId = id)) }
    }

    internal fun reissue(feedbackNo: String, form: DebugDispatchForm) = withOrder(DebugActions::reissue) { order ->
        if (_state.value.detail?.feedbacks?.any { it.feedbackNo == feedbackNo && it.handled == false } != true) {
            return@withOrder fail("现场反馈已变更，请刷新后重新确认")
        }
        val request = form.reissueRequest(orderNo, order.businessVersion!!, feedbackNo)
            ?: return@withOrder fail("请确认前四项准备工作并填写反馈处理说明")
        act(request) { id -> repository.reissue(request.copy(requestId = id)) }
    }

    // ------------------------------------------------------------------
    // 内部
    // ------------------------------------------------------------------

    /** 弹窗打开后可能发生切换账号、改派或领取，点击时重新核对本单允许的动作。 */
    private fun withOrder(allowed: (DebugActions) -> Boolean, block: (DebugOrderDto) -> Unit) {
        val state = _state.value
        val detail = state.detail
        val order = detail?.order
        if (detail == null || order == null || order.orderNo != orderNo || order.businessVersion == null) {
            fail("单据信息不完整，请刷新后重试")
            return
        }
        val user = sessionStore.user
        if (user?.userId == null || state.user?.userId != user.userId ||
            !allowed(computeDebugActions(detail, user, state.pendingPhotos))) {
            return fail("当前账号或工单状态已变更，请刷新后查看")
        }
        block(order)
    }

    private fun fail(message: String) {
        _state.update { it.copy(message = message, messageTone = Tone.DANGER) }
    }

    private fun act(
        request: Any,
        block: suspend (String) -> Result<DebugActionResult>
    ) {
        val current = _state.value
        if (current.submitting || current.loading || current.uploading || current.error != null) return
        _state.update { it.copy(submitting = true, message = null) }
        viewModelScope.launch {
            val requestId = requestIds.forCommand(request)

            block(requestId).fold(
                onSuccess = {
                    requestIds.clear()
                    if (request is DebugClaimRequest && sessionStore.user?.userId != current.user?.userId) {
                        _state.update { it.copy(submitting = false, message = null) }
                        load()
                        return@launch
                    }
                    _state.update {
                        it.copy(submitting = false, inspectionDraft = null, feedbackDraft = null,
                            message = "操作成功", messageTone = Tone.SUCCESS)
                    }
                    load()
                },
                onFailure = { error ->
                    // 冲突或收权后重新读取原单，弱网失败则保留本次重试标识。
                    val refresh = error is ApiException && (error.needsRefresh || error.isForbidden)
                    if (refresh) requestIds.clear()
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
        const val BIZ_TYPE = "DEBUG"
    }
}

const val STAGE_STATION = "STATION"
const val STAGE_PRODUCT = "PRODUCT"
const val STAGE_EVIDENCE = "EVIDENCE"
const val STAGE_FEEDBACK = "FEEDBACK"
const val STAGE_SUPPLEMENT = "SUPPLEMENT"
