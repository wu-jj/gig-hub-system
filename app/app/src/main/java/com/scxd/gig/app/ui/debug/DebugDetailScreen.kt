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
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import com.scxd.gig.app.core.constant.Labels
import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.core.util.snapshotDisplayName
import com.scxd.gig.app.data.model.AttachmentDto
import com.scxd.gig.app.data.model.AuditDto
import com.scxd.gig.app.data.model.DebugDispatchDto
import com.scxd.gig.app.data.model.DebugFeedbackDto
import com.scxd.gig.app.data.model.DebugPrepRecordDto
import com.scxd.gig.app.data.model.DebugRoundDto
import com.scxd.gig.app.data.repository.AttachmentRepository
import com.scxd.gig.app.ui.common.ActionBar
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
import com.scxd.gig.app.ui.common.ReasonDialog
import com.scxd.gig.app.ui.common.SectionCard
import com.scxd.gig.app.ui.common.SectionDivider
import com.scxd.gig.app.ui.common.StatusChip
import com.scxd.gig.app.ui.common.StatusTone
import com.scxd.gig.app.ui.common.SupplementDialog
import com.scxd.gig.app.ui.common.Tone
import com.scxd.gig.app.ui.common.groupAttachments
import com.scxd.gig.app.ui.common.rememberPhotoCaptureLauncher
import com.scxd.gig.app.ui.common.retakeRequest

/** 原单与本轮凭证优先，底部入口沿用当前批次和轮次的权限判断。 */
@Composable
fun DebugDetailScreen(
    viewModel: DebugDetailViewModel,
    attachmentRepository: AttachmentRepository,
    navController: NavHostController,
    sourceEntry: NavBackStackEntry,
    onBack: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val detail = state.detail
    val order = detail?.order

    var permissionDenied by remember { mutableStateOf(false) }

    val feedbackDraft = state.feedbackDraft
    var showSubmit by remember(order?.orderNo, order?.currentDispatchNo, order?.currentRoundNo) { mutableStateOf(false) }
    var showVoid by remember(order?.orderNo, order?.businessVersion) { mutableStateOf(false) }
    var showCorrection by remember(order?.orderNo, order?.businessVersion) { mutableStateOf(false) }
    val feedback = detail?.feedbacks?.firstOrNull { it.handled == false }
    // 变更单据版本或待处理反馈后必须重新核实，不沿用上一次勾选或弹窗。
    var readyItems by remember(order?.orderNo, order?.businessVersion, feedback?.feedbackNo) {
        mutableStateOf(emptySet<DebugPreparationItem>())
    }
    var showDispatch by remember(order?.orderNo, order?.businessVersion, feedback?.feedbackNo) {
        mutableStateOf(false)
    }
    var showSupplement by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<AttachmentDto?>(null) }

    val machineCode = order?.machineCode

    val capture = rememberPhotoCaptureLauncher(
        navController = navController,
        sourceEntry = sourceEntry,
        onCaptured = viewModel::uploadPhoto,
        onPermissionDenied = { permissionDenied = true }
    )

    fun startCapture(stage: String, caption: String, needMachineWatermark: Boolean) {
        val target = order ?: return
        capture(
            CaptureRequest(
                caption = caption,
                stage = stage,
                machineCode = machineCode.takeIf { needMachineWatermark },
                roundNo = target.currentRoundNo,
                dispatchNo = target.currentDispatchNo,
                ownerUserId = state.user?.userId
            )
        )
    }

    val actions = detail?.let { computeDebugActions(it, state.user, state.pendingPhotos) } ?: DebugActions()
    // 每轮最多一张检验佐证。离线暂存后应先同步或处理原记录，避免重复上传导致无法判定。
    val evidencePending = actions.evidencePhoto && state.pendingPhotos.any {
        it.stage == STAGE_EVIDENCE && it.roundNo == order?.currentRoundNo
    }
    val dispatching = actions.reissue || actions.publish
    val dispatchReady = readyItems.confirmedItems() != null && (!actions.reissue || !feedback?.feedbackNo.isNullOrBlank())
    val missing = detail?.let(::missingDebugPhotos).orEmpty()
    val enabled = !state.loading && !state.uploading && !state.submitting && state.error == null
    val location = rememberOrderLocation()

    Scaffold(
        topBar = {
            GigTopBar(title = "调试单详情", onBack = onBack, onRefresh = viewModel::refresh,
                subtitle = order?.let { "${it.orderNo.orEmpty()} · ${Labels.debugStatus(it.status)}" })
        },
        bottomBar = {
            if (order != null && state.error == null) ActionBar {
                if (actions.feedback) {
                    OutlinedButton(onClick = {
                        viewModel.consumeMessage()
                        viewModel.editFeedback(feedbackDraft?.copy(editing = true) ?: FeedbackDraft())
                    }, enabled = enabled, modifier = Modifier.weight(1f)) { Text("现场反馈") }
                }
                // 待同步照片不视为已提交，主按钮先引导补齐本轮凭证。
                val primary: Pair<String, () -> Unit>? = when {
                    actions.accept -> "确认接单" to { viewModel.accept() }
                    actions.claim -> "领取检验" to { viewModel.claim() }
                    actions.inspect -> "提交检验结果" to { viewModel.editInspection(InspectionDraft()) }
                    actions.submit && actions.stationPhoto && !actions.productPhoto && "工位照" in missing ->
                        "拍工位照" to { startCapture(STAGE_STATION, "工位照", true) }
                    actions.submit && actions.productPhoto && "产品完工照" in missing ->
                        "拍产品完工照" to { startCapture(STAGE_PRODUCT, "产品完工照", false) }
                    actions.submit && missing.isEmpty() ->
                        (if (order.status == "REWORKING") "提交返工结果" else "提交调试结果") to { showSubmit = true }
                    dispatching -> (if (actions.reissue) "处理反馈并重派" else "确认准备并派发") to {
                        viewModel.loadCandidates()
                        showDispatch = true
                    }
                    else -> null
                }
                Button(onClick = primary?.second ?: onBack,
                    enabled = enabled && (!dispatching || dispatchReady) && !(actions.inspect && evidencePending),
                    modifier = Modifier.weight(1.3f)) {
                    Text(primary?.first ?: "返回列表")
                }
            }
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
                state.error != null ->
                    ErrorBlock(message = state.error!!, onRetry = viewModel::refresh)

                detail == null || order == null -> ErrorBlock("单据不存在或已被删除")
                else -> {
                    SectionCard {
                        OrderTitle(order.orderNo, order.productModel ?: "调试单",
                            listOfNotNull(order.processName, order.machineCode, order.machineName).joinToString(" · "),
                            Labels.debugStatus(order.status), StatusTone.of(order.status))
                        OrderProgress(listOf("准备", "派单", "接单", "作业", "送检", "完成"), debugStep(order.status))
                        val dispatch = detail.dispatches.firstOrNull { it.dispatchNo == order.currentDispatchNo }
                        OrderFacts(
                            "工厂" to location.factoryLabel(order.factoryId), "车间" to location.workshopLabel(order.workshopId),
                            "机台" to order.machineCode, "派单方式" to Labels.assignType(dispatch?.assignType),
                            "准备状态" to Labels.preparationStatus(order.preparationStatus),
                            "当前处理人" to order.assigneeSnapshot.snapshotDisplayName(),
                            "派发批次" to order.currentDispatchNo?.toString(), "当前轮次" to order.currentRoundNo?.toString(),
                            (if (order.firstDispatchedAt == null) "创建时间" else "最近派发") to
                                TimeUtil.display(order.latestDispatchedAt ?: order.firstDispatchedAt ?: order.createdTime),
                            "要求完成" to TimeUtil.display(order.expectedAt)
                        )
                        if (order.status == "PENDING_PREP" && order.firstDispatchedAt == null) {
                            detail.prepRecords.maxByOrNull { it.confirmedAt.orEmpty() }?.let {
                                it.preparedSummary?.let { items -> LabeledValue("已准备项目", items) }
                                LabeledValue("准备缺项", it.items?.ifBlank { "无" })
                                if (!it.description.isNullOrBlank()) LabeledValue("准备说明", it.description)
                            }
                        }
                        if (!order.programDescription.isNullOrBlank()) LabeledValue("程序说明", order.programDescription)
                        if (!order.remark.isNullOrBlank()) LabeledValue("备注", order.remark)
                        if (!order.voidReason.isNullOrBlank()) {
                            LabeledValue("作废原因", order.voidReason)
                            LabeledValue("作废时间", TimeUtil.display(order.voidAt))
                        }
                    }
                    feedback?.let {
                        val summary = listOfNotNull(it.items, it.description).joinToString(" · ")
                        NoticeBanner("待处理反馈 · " + summary.ifBlank { "请核对现场准备情况" }, Tone.WARNING)
                    }
                    if (dispatching) {
                        SectionCard(title = "准备完成确认", trailing = {
                            StatusChip(readyItems.confirmationProgress(),
                                if (dispatchReady) Tone.SUCCESS else Tone.WARNING)
                        }) {
                            Text(if (actions.reissue) "前四项必选，其他物品选填。原单重派后需重新接单、拍照。"
                                else "前四项必选，其他物品选填。",
                                style = MaterialTheme.typography.bodySmall)
                            PreparationChecks(readyItems, enabled) { item, checked ->
                                readyItems = if (checked) readyItems + item else readyItems - item
                            }
                        }
                    }
                    if (order.status == "REWORKING") {
                        detail.rounds.filter { it.inspectionResult != null }.maxByOrNull { it.roundNo ?: 0 }
                            ?.inspectionRemark?.let { NoticeBanner("上轮检验 · $it", Tone.WARNING) }
                    }
                    when {
                        actions.submit && missing.isNotEmpty() ->
                            NoticeBanner("本轮还缺${missing.joinToString("、")}。照片同步成功后才能送检。", Tone.WARNING)
                        actions.submit -> NoticeBanner("本轮照片已齐，可以提交送检。", Tone.SUCCESS)
                        actions.inspect -> NoticeBanner("请核对本轮照片和送检说明，再提交检验结果。", Tone.INFO)
                        actions.accept -> NoticeBanner(if (actions.feedback) "请核对机台与准备情况，发现缺项可直接反馈。" else "请核对机台与准备情况。", Tone.INFO)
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
                            if (actions.supplement) {
                                add("补拍" to { showSupplement = true })
                            }
                        }
                        if (evidencePending) {
                            NoticeBanner("本轮检验佐证尚未同步，请先处理下方待同步记录。", Tone.WARNING)
                        }
                        if (photoButtons.isEmpty() && !evidencePending) {
                            Text(
                                text = if (actions.inspect) "判定不合格时可在表单中添加佐证。" else "当前阶段不需要拍照。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else if (photoButtons.isNotEmpty()) {
                            ButtonGrid(buttons = photoButtons, enabled = enabled)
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
                                val retake = if (actions.canRetake(record, order)) {
                                    val watermark = if (record.stage == STAGE_SUPPLEMENT) machineCode else record.machineCode
                                    record.retakeRequest(state.user?.userId, watermark = watermark)
                                } else null
                                PendingPhotoCard(
                                    onRetake = retake?.let { { capture(it) } },
                                    record = record,
                                    enabled = !state.submitting && !state.loading && !state.uploading,
                                    repository = attachmentRepository,
                                    onRetry = { viewModel.retryPending(record) },
                                    onDiscard = { viewModel.discardPending(record) }
                                )
                                Spacer(Modifier.height(8.dp))
                            }
                        }
                    }

                    SectionCard(title = "办理记录") {
                        OrderFacts(
                            "首次派发" to TimeUtil.display(order.firstDispatchedAt), "完成时间" to TimeUtil.display(order.completedAt),
                            "返工次数" to order.reworkCount?.toString(), "纠错次数" to order.correctionCount?.toString()
                        )
                        if (actions.correction || actions.voidOrder) {
                            ButtonGrid(buttons = buildList {
                                if (actions.correction) add("追加纠错轮" to { showCorrection = true })
                                if (actions.voidOrder) add("作废调试单" to { showVoid = true })
                            }, enabled = enabled)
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
                                FeedbackBlock(feedback, detail.attachments) { viewing = it }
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

    if (feedbackDraft?.editing == true && actions.feedback && enabled) {
        DebugFeedbackDialog(
            form = feedbackDraft,
            photoCount = actions.supplementOriginals.count { it.stage == STAGE_FEEDBACK },
            photoPending = state.feedbackPending,
            notice = if (permissionDenied) "请在系统设置中允许相机权限" else
                state.message.takeIf { state.messageTone == Tone.DANGER },
            onChange = viewModel::editFeedback,
            onCapture = if (actions.feedbackPhoto) ({
                permissionDenied = false
                startCapture(STAGE_FEEDBACK, "准备反馈照", false)
            }) else null,
            onConfirm = viewModel::feedback,
            onDismiss = { viewModel.editFeedback(null) }
        )
    }

    if (showSubmit && actions.submit && missing.isEmpty() && enabled) {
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

    val inspectionDraft = state.inspectionDraft
    if (inspectionDraft != null && actions.inspect && enabled && !evidencePending) {
        DebugInspectDialog(
            form = inspectionDraft,
            actions = actions,
            onChange = viewModel::editInspection,
            onCapture = { startCapture(STAGE_EVIDENCE, "检验佐证", false) },
            onConfirm = viewModel::inspect,
            onDismiss = { viewModel.editInspection(null) }
        )
    }

    if (showVoid && actions.voidOrder && enabled) {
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

    if (showCorrection && detail != null && actions.correction && enabled) {
        DebugCorrectionDialog(
            rounds = detail.correctableRounds(state.user),
            onConfirm = { relatedRoundNo, type, reason ->
                showCorrection = false
                viewModel.correction(relatedRoundNo, type, reason)
            },
            onDismiss = { showCorrection = false }
        )
    }

    if (showDispatch && dispatching && dispatchReady && enabled) {
        val reissue = actions.reissue
        DispatchDialog(
            title = if (reissue) "处理反馈并原单重派" else "确认准备并派发",
            descriptionLabel = if (reissue) "准备处理说明" else "准备说明",
            descriptionRequired = reissue,
            candidates = state.candidates,
            initialAssigneeId = if (reissue) order?.currentAssigneeId ?: feedback?.feedbackBy else null,
            confirmText = if (reissue) "重派" else "派发",
            onConfirm = { assignType, assigneeId, description, remark ->
                showDispatch = false
                val form = DebugDispatchForm(readyItems, assignType, assigneeId, description, remark)
                if (reissue) viewModel.reissue(feedback?.feedbackNo.orEmpty(), form) else viewModel.publish(form)
            },
            onDismiss = { showDispatch = false }
        )
    }

    if (showSupplement && detail != null && actions.supplement && enabled) {
        SupplementDialog(
            originals = actions.supplementOriginals,
            onConfirm = { originalNo, reason ->
                showSupplement = false
                val original = actions.supplementOriginals.firstOrNull { it.attachmentNo == originalNo }
                    ?: return@SupplementDialog
                val target = order ?: return@SupplementDialog
                capture(
                    CaptureRequest(
                        caption = "补拍",
                        stage = STAGE_SUPPLEMENT,
                        machineCode = machineCode,
                        uploadMachineCode = machineCode.takeIf { original.stage == STAGE_STATION },
                        roundNo = target.currentRoundNo,
                        dispatchNo = target.currentDispatchNo,
                        relatedOriginalNo = originalNo,
                        supplementReason = reason,
                        ownerUserId = state.user?.userId
                    )
                )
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
        LabeledValue("送检人", round.submittedSnapshot.snapshotDisplayName())
        LabeledValue("领取", TimeUtil.display(round.claimedAt))
        LabeledValue("领取人", round.claimedSnapshot.snapshotDisplayName())
        LabeledValue("判定", TimeUtil.display(round.inspectedAt))
        LabeledValue("判定人", round.inspectedSnapshot.snapshotDisplayName())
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
        LabeledValue("处理人", dispatch.assigneeSnapshot.snapshotDisplayName())
        LabeledValue("派发人", dispatch.dispatchedSnapshot.snapshotDisplayName())
        LabeledValue("派发时间", TimeUtil.display(dispatch.dispatchedAt))
        LabeledValue("接单时间", TimeUtil.display(dispatch.acceptedAt))
    }
}

/** 反馈可能在同一轮重派多次，只展示详情接口明确关联的附件。 */
internal fun DebugFeedbackDto.photos(attachments: List<AttachmentDto>): List<AttachmentDto> {
    if (attachmentNos.isEmpty()) return emptyList()
    val confirmed = attachments.filter {
        it.syncStatus == "CONFIRMED" && it.stage in setOf(STAGE_FEEDBACK, STAGE_SUPPLEMENT)
    }.associateBy { it.attachmentNo }
    return attachmentNos.distinct().mapNotNull(confirmed::get)
}

@Composable
private fun FeedbackBlock(
    feedback: DebugFeedbackDto,
    attachments: List<AttachmentDto>,
    onOpen: (AttachmentDto) -> Unit
) {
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
        LabeledValue("反馈人", feedback.feedbackSnapshot.snapshotDisplayName())
        LabeledValue("反馈时间", TimeUtil.display(feedback.feedbackAt))
        feedback.photos(attachments).forEach { photo ->
            TextButton(onClick = { onOpen(photo) }) {
                val title = if (photo.stage == STAGE_SUPPLEMENT) "补拍照" else "准备反馈照"
                Text("查看$title · ${photo.attachmentNo}")
            }
        }
        if (feedback.handled == true) {
            LabeledValue("处理说明", feedback.resolutionDescription)
            LabeledValue("处理时间", TimeUtil.display(feedback.handledAt))
            LabeledValue("重派批次", feedback.reissuedDispatchNo?.toString())
        }
    }
}

/** 保留自定义项及勾选顺序，区分未勾选和旧记录没有此字段。 */
internal val DebugPrepRecordDto.preparedSummary: String?
    get() = preparedItems?.joinToString("、")?.ifBlank { "未勾选" }

@Composable
private fun PrepRecordBlock(record: DebugPrepRecordDto) {
    Column {
        Text(
            text = Labels.preparationStatus(record.result),
            style = MaterialTheme.typography.titleSmall
        )
        Spacer(Modifier.height(4.dp))
        record.preparedSummary?.let { LabeledValue("已准备项目", it) }
        LabeledValue(if (record.preparedItems == null) "准备项" else "准备缺项", record.items)
        LabeledValue("说明", record.description)
        LabeledValue("确认人", record.confirmedSnapshot.snapshotDisplayName())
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
        LabeledValue("操作人", event.operatorSnapshot.snapshotDisplayName())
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
