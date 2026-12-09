package com.scxd.gig.app.ui.debug

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.scxd.gig.app.core.constant.Labels
import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.data.model.AttachmentDto
import com.scxd.gig.app.data.model.AuditDto
import com.scxd.gig.app.data.model.DebugDispatchDto
import com.scxd.gig.app.data.model.DebugFeedbackDto
import com.scxd.gig.app.data.model.DebugOrderDetailDto
import com.scxd.gig.app.data.model.DebugPrepRecordDto
import com.scxd.gig.app.data.model.DebugRoundDto
import com.scxd.gig.app.data.model.UserVo
import com.scxd.gig.app.data.repository.AttachmentRepository
import com.scxd.gig.app.ui.common.AttachmentGroupSection
import com.scxd.gig.app.ui.common.AttachmentViewerDialog
import com.scxd.gig.app.ui.common.ButtonGrid
import com.scxd.gig.app.ui.common.CaptureRequest
import com.scxd.gig.app.ui.common.DispatchDialog
import com.scxd.gig.app.ui.common.ErrorBlock
import com.scxd.gig.app.ui.common.GigTopBar
import com.scxd.gig.app.ui.common.LabeledValue
import com.scxd.gig.app.ui.common.LoadingBlock
import com.scxd.gig.app.ui.common.NoticeBanner
import com.scxd.gig.app.ui.common.PendingPhotoCard
import com.scxd.gig.app.ui.common.PhotoCaptureHost
import com.scxd.gig.app.ui.common.ReasonDialog
import com.scxd.gig.app.ui.common.SectionCard
import com.scxd.gig.app.ui.common.SectionDivider
import com.scxd.gig.app.ui.common.StatusChip
import com.scxd.gig.app.ui.common.StatusTone
import com.scxd.gig.app.ui.common.SupplementDialog
import com.scxd.gig.app.ui.common.Tone
import com.scxd.gig.app.ui.common.groupAttachments

private data class DebugActions(
    val accept: Boolean = false,
    val feedback: Boolean = false,
    val submit: Boolean = false,
    val claim: Boolean = false,
    val inspect: Boolean = false,
    val publish: Boolean = false,
    val reissue: Boolean = false,
    val voidOrder: Boolean = false,
    val correction: Boolean = false,
    val stationPhoto: Boolean = false,
    val productPhoto: Boolean = false,
    val feedbackPhoto: Boolean = false,
    val evidencePhoto: Boolean = false,
    val supplement: Boolean = false
)

/**
 * 可执行动作。
 *
 * 这里只做"按钮该不该出现"的判断，状态与版本是否真的允许仍然由服务端判定；
 * 端侧判断错了最多是多一个点了会报错的按钮，不会越权。
 */
private fun computeActions(detail: DebugOrderDetailDto, user: UserVo?): DebugActions {
    val order = detail.order ?: return DebugActions()
    val status = order.status
    val me = user?.userId
    val roundNo = order.currentRoundNo
    val currentRound = detail.rounds.firstOrNull { it.roundNo == roundNo }
    val isAssignee = me != null && order.currentAssigneeId == me
    val unhandledFeedback = detail.feedbacks.firstOrNull { it.handled == false }
    val hasPerm = { code: Long -> user?.hasPermission(code) == true }
    val canUpload = hasPerm(Perm.ATTACHMENT_UPLOAD)

    return DebugActions(
        accept = hasPerm(Perm.DEBUG_ACCEPT) && status == "WAIT_ACCEPT" &&
            isAssignee && order.currentDispatchNo != null,
        feedback = hasPerm(Perm.DEBUG_FEEDBACK) && status == "DEBUGGING" &&
            isAssignee && roundNo != null && order.currentDispatchNo != null,
        submit = hasPerm(Perm.DEBUG_SUBMIT) && status == "DEBUGGING" &&
            isAssignee && roundNo != null && order.currentDispatchNo != null,
        claim = hasPerm(Perm.DEBUG_CLAIM) && status == "WAIT_INSPECT" &&
            roundNo != null && currentRound?.claimedBy == null,
        inspect = hasPerm(Perm.DEBUG_INSPECT) && status == "WAIT_INSPECT" &&
            roundNo != null && currentRound?.claimedBy != null && currentRound.claimedBy == me,
        publish = hasPerm(Perm.DEBUG_PUBLISH) && status == "PENDING_PREP" &&
            order.firstDispatchedAt == null,
        reissue = hasPerm(Perm.DEBUG_REISSUE) && unhandledFeedback != null,
        voidOrder = hasPerm(Perm.DEBUG_VOID) && status != "QUALIFIED" && status != "VOIDED",
        correction = hasPerm(Perm.DEBUG_CORRECTION) && status == "QUALIFIED" &&
            detail.rounds.any { !it.inspectionResult.isNullOrBlank() },
        stationPhoto = canUpload && status == "DEBUGGING" && isAssignee,
        productPhoto = canUpload && status == "DEBUGGING" && isAssignee,
        feedbackPhoto = canUpload && status == "DEBUGGING" && isAssignee,
        evidencePhoto = canUpload && status == "WAIT_INSPECT" && currentRound?.claimedBy == me,
        supplement = canUpload && detail.attachments.isNotEmpty() && status != "VOIDED"
    )
}

@Composable
fun DebugDetailScreen(
    viewModel: DebugDetailViewModel,
    attachmentRepository: AttachmentRepository,
    navController: NavHostController,
    onBack: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val detail = state.detail
    val order = detail?.order

    var captureRequest by remember { mutableStateOf<CaptureRequest?>(null) }
    var pendingStage by remember { mutableStateOf<String?>(null) }
    var pendingOriginalNo by remember { mutableStateOf<String?>(null) }
    var pendingReason by remember { mutableStateOf<String?>(null) }
    var permissionDenied by remember { mutableStateOf(false) }

    var showFeedback by remember { mutableStateOf(false) }
    var showSubmit by remember { mutableStateOf(false) }
    var showInspect by remember { mutableStateOf(false) }
    var showVoid by remember { mutableStateOf(false) }
    var showCorrection by remember { mutableStateOf(false) }
    var showPublish by remember { mutableStateOf(false) }
    var showReissue by remember { mutableStateOf(false) }
    var showSupplement by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<AttachmentDto?>(null) }

    val machineCode = order?.machineCode

    fun startCapture(stage: String, caption: String, needMachineWatermark: Boolean) {
        pendingStage = stage
        pendingOriginalNo = null
        pendingReason = null
        captureRequest = CaptureRequest(
            caption = caption,
            machineCode = if (needMachineWatermark) machineCode else null
        )
    }

    PhotoCaptureHost(
        navController = navController,
        request = captureRequest,
        onRequestConsumed = { captureRequest = null },
        onCaptured = { path ->
            val stage = pendingStage
            pendingStage = null
            if (stage != null) {
                viewModel.uploadPhoto(
                    path = path,
                    stage = stage,
                    machineCode = if (stage == STAGE_STATION) machineCode else null,
                    relatedOriginalNo = pendingOriginalNo,
                    supplementReason = pendingReason
                )
            }
            pendingOriginalNo = null
            pendingReason = null
        },
        onPermissionDenied = { permissionDenied = true }
    )

    Scaffold(
        topBar = {
            GigTopBar(title = "调试单详情", onBack = onBack, onRefresh = viewModel::refresh)
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (state.message != null) {
                NoticeBanner(text = state.message!!, tone = state.messageTone)
            }
            if (permissionDenied) {
                NoticeBanner(
                    text = "没有相机权限，无法拍照。请在系统设置里允许相机权限后重试。",
                    tone = Tone.DANGER
                )
            }

            when {
                state.loading && detail == null -> LoadingBlock()
                state.error != null && detail == null ->
                    ErrorBlock(message = state.error!!, onRetry = viewModel::refresh)

                detail == null || order == null -> ErrorBlock("单据不存在或已被删除")
                else -> {
                    val actions = computeActions(detail, state.user)

                    SectionCard(title = "单据") {
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Text(
                                text = order.orderNo ?: "-",
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f)
                            )
                            StatusChip(
                                text = Labels.debugStatus(order.status),
                                tone = StatusTone.of(order.status)
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        LabeledValue("准备状态", Labels.preparationStatus(order.preparationStatus))
                        LabeledValue("机台", "${order.machineCode ?: "-"} ${order.machineName.orEmpty()}".trim())
                        LabeledValue("产品", order.productModel)
                        LabeledValue("工序", order.processName)
                        LabeledValue("程序说明", order.programDescription)
                        LabeledValue("当前处理人", order.assigneeSnapshot)
                        LabeledValue("派发批次", order.currentDispatchNo?.toString())
                        LabeledValue("当前轮次", order.currentRoundNo?.toString())
                        LabeledValue("返工次数", order.reworkCount?.toString())
                        LabeledValue("纠错次数", order.correctionCount?.toString())
                        LabeledValue("首次派发", TimeUtil.display(order.firstDispatchedAt))
                        LabeledValue("最近派发", TimeUtil.display(order.latestDispatchedAt))
                        LabeledValue("要求完成", TimeUtil.display(order.expectedAt))
                        LabeledValue("完成时间", TimeUtil.display(order.completedAt))
                        LabeledValue("备注", order.remark)
                        if (!order.voidReason.isNullOrBlank()) {
                            LabeledValue("作废原因", order.voidReason)
                            LabeledValue("作废时间", TimeUtil.display(order.voidAt))
                        }
                    }

                    val missing = missingDebugPhotos(detail.attachments, order.currentRoundNo)
                    if (actions.submit && missing.isNotEmpty()) {
                        NoticeBanner(
                            text = "本轮还缺：${missing.joinToString("、")}。只有服务端确认后的照片才计入。",
                            tone = Tone.WARNING
                        )
                    }

                    SectionCard(title = "可执行操作") {
                        val buttons = buildList {
                            if (actions.accept) add("接单" to { viewModel.accept() })
                            if (actions.feedback) add("现场反馈" to { showFeedback = true })
                            if (actions.submit) add("提交送检" to { showSubmit = true })
                            if (actions.claim) add("领取待检" to { viewModel.claim() })
                            if (actions.inspect) add("检验判定" to { showInspect = true })
                            if (actions.publish) {
                                add("确认准备并派发" to {
                                    viewModel.loadCandidates()
                                    showPublish = true
                                })
                            }
                            if (actions.reissue) {
                                add("处理反馈并重派" to {
                                    viewModel.loadCandidates()
                                    showReissue = true
                                })
                            }
                            if (actions.correction) add("追加纠错轮" to { showCorrection = true })
                            if (actions.voidOrder) add("作废" to { showVoid = true })
                        }
                        if (buttons.isEmpty()) {
                            Text(
                                text = "当前状态下没有可执行的操作。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            ButtonGrid(buttons = buttons, enabled = !state.submitting)
                        }
                    }

                    SectionCard(title = "照片") {
                        val photoButtons = buildList {
                            if (actions.stationPhoto) {
                                add("拍工位照" to { startCapture(STAGE_STATION, "工位照", true) })
                            }
                            if (actions.productPhoto) {
                                add("拍产品完工照" to { startCapture(STAGE_PRODUCT, "产品完工照", false) })
                            }
                            if (actions.feedbackPhoto) {
                                add("拍准备反馈照" to { startCapture(STAGE_FEEDBACK, "准备反馈照", false) })
                            }
                            if (actions.evidencePhoto) {
                                add("拍检验佐证" to { startCapture(STAGE_EVIDENCE, "检验佐证", false) })
                            }
                            if (actions.supplement) {
                                add("补拍" to { showSupplement = true })
                            }
                        }
                        if (photoButtons.isEmpty()) {
                            Text(
                                text = "当前阶段不需要拍照。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            ButtonGrid(buttons = photoButtons, enabled = !state.uploading)
                        }

                        if (state.uploading) {
                            Spacer(Modifier.height(8.dp))
                            NoticeBanner(text = "正在上传照片…", tone = Tone.INFO)
                        }

                        val groups = groupAttachments(detail.attachments)
                        if (groups.isEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "还没有服务端确认的照片。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            groups.forEach { group ->
                                Spacer(Modifier.height(12.dp))
                                AttachmentGroupSection(
                                    group = group,
                                    repository = attachmentRepository,
                                    onOpen = { viewing = it }
                                )
                            }
                        }
                    }

                    if (state.pendingPhotos.isNotEmpty()) {
                        SectionCard(title = "待同步（${state.pendingPhotos.size}）") {
                            Text(
                                text = "以下照片尚未被服务端确认，不计入有效凭证。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(8.dp))
                            state.pendingPhotos.forEach { record ->
                                PendingPhotoCard(
                                    record = record,
                                    repository = attachmentRepository,
                                    onRetry = { viewModel.retryPending(record) },
                                    onDiscard = { viewModel.discardPending(record) }
                                )
                                Spacer(Modifier.height(8.dp))
                            }
                        }
                    }

                    if (detail.rounds.isNotEmpty()) {
                        SectionCard(title = "轮次与检验结论") {
                            detail.rounds.forEachIndexed { index, round ->
                                if (index > 0) SectionDivider()
                                RoundBlock(round)
                            }
                        }
                    }

                    if (detail.dispatches.isNotEmpty()) {
                        SectionCard(title = "派发批次") {
                            detail.dispatches.forEachIndexed { index, dispatch ->
                                if (index > 0) SectionDivider()
                                DispatchBlock(dispatch)
                            }
                        }
                    }

                    if (detail.feedbacks.isNotEmpty()) {
                        SectionCard(title = "现场准备反馈") {
                            detail.feedbacks.forEachIndexed { index, feedback ->
                                if (index > 0) SectionDivider()
                                FeedbackBlock(feedback)
                            }
                        }
                    }

                    if (detail.prepRecords.isNotEmpty()) {
                        SectionCard(title = "准备确认记录") {
                            detail.prepRecords.forEachIndexed { index, record ->
                                if (index > 0) SectionDivider()
                                PrepRecordBlock(record)
                            }
                        }
                    }

                    if (detail.events.isNotEmpty()) {
                        SectionCard(title = "事件流水") {
                            detail.events.forEachIndexed { index, event ->
                                if (index > 0) SectionDivider()
                                EventBlock(event)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFeedback) {
        DebugFeedbackDialog(
            onConfirm = { items, description ->
                showFeedback = false
                viewModel.feedback(items, description)
            },
            onDismiss = { showFeedback = false }
        )
    }

    if (showSubmit) {
        ReasonDialog(
            title = "提交送检",
            label = "送检说明",
            required = false,
            onConfirm = { description ->
                showSubmit = false
                viewModel.submitForInspection(description.takeIf { it.isNotEmpty() })
            },
            onDismiss = { showSubmit = false }
        )
    }

    if (showInspect) {
        DebugInspectDialog(
            onConfirm = { result, defects, remark ->
                showInspect = false
                viewModel.inspect(result, defects, remark)
            },
            onDismiss = { showInspect = false }
        )
    }

    if (showVoid) {
        ReasonDialog(
            title = "作废调试单",
            label = "作废原因",
            confirmText = "确认作废",
            onConfirm = { reason ->
                showVoid = false
                viewModel.voidOrder(reason)
            },
            onDismiss = { showVoid = false }
        )
    }

    if (showCorrection && detail != null) {
        DebugCorrectionDialog(
            rounds = detail.rounds,
            onConfirm = { relatedRoundNo, type, reason ->
                showCorrection = false
                viewModel.correction(relatedRoundNo, type, reason)
            },
            onDismiss = { showCorrection = false }
        )
    }

    if (showPublish) {
        DispatchDialog(
            title = "确认准备并派发",
            descriptionLabel = "准备说明",
            descriptionRequired = false,
            candidates = state.candidates,
            confirmText = "派发",
            onConfirm = { assignType, assigneeId, description, remark ->
                showPublish = false
                viewModel.publish(assignType, assigneeId, description, remark)
            },
            onDismiss = { showPublish = false }
        )
    }

    if (showReissue && detail != null) {
        val feedbackNo = detail.feedbacks.firstOrNull { it.handled == false }?.feedbackNo
        if (feedbackNo == null) {
            showReissue = false
        } else {
            DispatchDialog(
                title = "处理反馈并原单重派",
                descriptionLabel = "处理说明",
                descriptionRequired = true,
                candidates = state.candidates,
                confirmText = "重派",
                onConfirm = { assignType, assigneeId, description, remark ->
                    showReissue = false
                    viewModel.reissue(feedbackNo, assignType, assigneeId, description, remark)
                },
                onDismiss = { showReissue = false }
            )
        }
    }

    if (showSupplement && detail != null) {
        SupplementDialog(
            originals = detail.attachments.filter { it.stage != STAGE_SUPPLEMENT },
            onConfirm = { originalNo, reason ->
                showSupplement = false
                pendingOriginalNo = originalNo
                pendingReason = reason
                pendingStage = STAGE_SUPPLEMENT
                captureRequest = CaptureRequest(caption = "补拍", machineCode = machineCode)
            },
            onDismiss = { showSupplement = false }
        )
    }

    viewing?.let { attachment ->
        AttachmentViewerDialog(
            attachment = attachment,
            repository = attachmentRepository,
            onDismiss = { viewing = null }
        )
    }
}

@Composable
private fun RoundBlock(round: DebugRoundDto) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            Text(
                text = "第 ${round.roundNo ?: "-"} 轮 · ${Labels.roundReason(round.reasonType)}",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )
            if (!round.inspectionResult.isNullOrBlank()) {
                StatusChip(
                    text = Labels.inspectionResult(round.inspectionResult),
                    tone = if (round.inspectionResult == "QUALIFIED") Tone.SUCCESS else Tone.DANGER
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        LabeledValue("送检", TimeUtil.display(round.submittedAt))
        LabeledValue("送检人", round.submittedSnapshot)
        LabeledValue("领取", TimeUtil.display(round.claimedAt))
        LabeledValue("领取人", round.claimedSnapshot)
        LabeledValue("判定", TimeUtil.display(round.inspectedAt))
        LabeledValue("判定人", round.inspectedSnapshot)
        LabeledValue("判定说明", round.inspectionRemark)
        if (!round.correctionReason.isNullOrBlank()) {
            LabeledValue("纠错原因", round.correctionReason)
            LabeledValue("关联轮次", round.relatedRoundNo?.toString())
        }
        if (round.defects.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "不合格尺寸",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            round.defects.forEach { defect ->
                Text(
                    text = "${defect.dimensionName ?: "-"}：标准 ${defect.standard ?: "-"}，实测 ${defect.measured ?: "-"}",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

@Composable
private fun DispatchBlock(dispatch: DebugDispatchDto) {
    Column {
        Text(
            text = "第 ${dispatch.dispatchNo ?: "-"} 批次 · ${Labels.assignType(dispatch.assignType)}",
            style = MaterialTheme.typography.titleSmall
        )
        Spacer(Modifier.height(4.dp))
        LabeledValue("处理人", dispatch.assigneeSnapshot)
        LabeledValue("派发人", dispatch.dispatchedSnapshot)
        LabeledValue("派发时间", TimeUtil.display(dispatch.dispatchedAt))
        LabeledValue("接单时间", TimeUtil.display(dispatch.acceptedAt))
    }
}

@Composable
private fun FeedbackBlock(feedback: DebugFeedbackDto) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            Text(
                text = feedback.feedbackNo ?: "-",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )
            StatusChip(
                text = if (feedback.handled == true) "已处理" else "待处理",
                tone = if (feedback.handled == true) Tone.SUCCESS else Tone.WARNING
            )
        }
        Spacer(Modifier.height(4.dp))
        LabeledValue("缺项", feedback.items)
        LabeledValue("说明", feedback.description)
        LabeledValue("反馈人", feedback.feedbackSnapshot)
        LabeledValue("反馈时间", TimeUtil.display(feedback.feedbackAt))
        if (feedback.handled == true) {
            LabeledValue("处理说明", feedback.resolutionDescription)
            LabeledValue("处理时间", TimeUtil.display(feedback.handledAt))
            LabeledValue("重派批次", feedback.reissuedDispatchNo?.toString())
        }
    }
}

@Composable
private fun PrepRecordBlock(record: DebugPrepRecordDto) {
    Column {
        Text(
            text = Labels.preparationStatus(record.result),
            style = MaterialTheme.typography.titleSmall
        )
        Spacer(Modifier.height(4.dp))
        LabeledValue("准备项", record.items)
        LabeledValue("说明", record.description)
        LabeledValue("确认人", record.confirmedSnapshot)
        LabeledValue("确认时间", TimeUtil.display(record.confirmedAt))
        LabeledValue("关联反馈", record.relatedFeedbackNo)
    }
}

@Composable
private fun EventBlock(event: AuditDto) {
    Column {
        Text(
            text = "${Labels.auditAction(event.action)} · ${Labels.auditBusinessType(event.businessType)}",
            style = MaterialTheme.typography.titleSmall
        )
        Spacer(Modifier.height(4.dp))
        LabeledValue("操作人", event.operatorSnapshot)
        LabeledValue("发生时间", TimeUtil.display(event.occurredAt))
        if (!event.previousState.isNullOrBlank() || !event.nextState.isNullOrBlank()) {
            LabeledValue(
                "状态变化",
                "${Labels.stateLabel(event.previousState)} → ${Labels.stateLabel(event.nextState)}"
            )
        }
        LabeledValue("原因", event.reason)
        LabeledValue("明细", event.detail)
    }
}
