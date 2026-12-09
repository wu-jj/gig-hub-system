package com.scxd.gig.app.ui.repair

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.scxd.gig.app.core.constant.Labels
import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.data.model.AttachmentDto
import com.scxd.gig.app.data.model.AuditDto
import com.scxd.gig.app.data.model.RepairOrderDetailDto
import com.scxd.gig.app.data.model.RepairRoundDto
import com.scxd.gig.app.data.model.RepairWaitRecordDto
import com.scxd.gig.app.data.model.UserVo
import com.scxd.gig.app.data.repository.AttachmentRepository
import com.scxd.gig.app.ui.common.AttachmentGroupSection
import com.scxd.gig.app.ui.common.AttachmentViewerDialog
import com.scxd.gig.app.ui.common.ButtonGrid
import com.scxd.gig.app.ui.common.CaptureRequest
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

private data class RepairActions(
    val accept: Boolean = false,
    val requestConfirm: Boolean = false,
    val confirm: Boolean = false,
    val voidOrder: Boolean = false,
    val resume: Boolean = false,
    val applyPurchase: Boolean = false,
    val faultPhoto: Boolean = false,
    val arrivalPhoto: Boolean = false,
    val completionPhoto: Boolean = false,
    val confirmPhoto: Boolean = false,
    val supplement: Boolean = false
)

/**
 * 可执行动作。
 *
 * 这里只做"按钮该不该出现"的判断，状态与版本是否真的允许仍然由服务端判定；
 * 端侧判断错了最多是多一个点了会报错的按钮，不会越权。
 */
private fun computeActions(detail: RepairOrderDetailDto, user: UserVo?): RepairActions {
    val order = detail.order ?: return RepairActions()
    val status = order.status
    val me = user?.userId
    val roundNo = order.currentRoundNo
    val round = detail.rounds.firstOrNull { it.roundNo == roundNo }
    val isAssignee = me != null && order.assigneeId == me
    val arrived = round?.startedAt != null
    val finished = round?.finishedAt != null
    val confirmRequested = round?.confirmRequestedAt != null
    val hasOpenWait = detail.waitRecords.any { it.open }
    val terminal = status == "SUCCESS" || status == "VOIDED"
    val hasPerm = { code: Long -> user?.hasPermission(code) == true }
    val canUpload = hasPerm(Perm.ATTACHMENT_UPLOAD)
    val isDirector = hasPerm(Perm.REPAIR_CONFIRM)

    return RepairActions(
        accept = hasPerm(Perm.REPAIR_ACCEPT) && status == "WAIT_ACCEPT" && isAssignee,
        requestConfirm = hasPerm(Perm.REPAIR_REQUEST_CONFIRM) && status == "REPAIRING" &&
            isAssignee && roundNo != null && arrived && finished && !confirmRequested && !hasOpenWait,
        confirm = hasPerm(Perm.REPAIR_CONFIRM) && status == "WAIT_CONFIRM" &&
            roundNo != null && round?.confirmResult == null,
        voidOrder = hasPerm(Perm.REPAIR_VOID) && !terminal,
        resume = hasPerm(Perm.REPAIR_RESUME) && status == "PURCHASING" &&
            isAssignee && roundNo != null && hasOpenWait,
        applyPurchase = hasPerm(Perm.PURCHASE_APPLY) && isAssignee && roundNo != null &&
            (status == "REPAIRING" || status == "PURCHASING") &&
            arrived && !finished && !confirmRequested,
        faultPhoto = canUpload && !terminal && (isAssignee || isDirector),
        arrivalPhoto = canUpload && isAssignee && roundNo != null &&
            (status == "REPAIRING" || status == "REWORKING"),
        completionPhoto = canUpload && isAssignee && roundNo != null &&
            status == "REPAIRING" && arrived && !hasOpenWait,
        confirmPhoto = canUpload && isDirector && status == "WAIT_CONFIRM",
        supplement = canUpload && detail.attachments.isNotEmpty() && !terminal
    )
}

@Composable
fun RepairDetailScreen(
    viewModel: RepairDetailViewModel,
    attachmentRepository: AttachmentRepository,
    navController: NavHostController,
    onBack: () -> Unit,
    onApplyPurchase: (String, Int) -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val detail = state.detail
    val order = detail?.order

    var captureRequest by remember { mutableStateOf<CaptureRequest?>(null) }
    var pendingStage by remember { mutableStateOf<String?>(null) }
    var pendingOriginalNo by remember { mutableStateOf<String?>(null) }
    var pendingReason by remember { mutableStateOf<String?>(null) }
    var permissionDenied by remember { mutableStateOf(false) }

    var showRequestConfirm by remember { mutableStateOf(false) }
    var showConfirm by remember { mutableStateOf(false) }
    var showVoid by remember { mutableStateOf(false) }
    var showResume by remember { mutableStateOf(false) }
    var showSupplement by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<AttachmentDto?>(null) }

    // 到岗照必须带编号水印：设备报修写机台号，检具报修写工位——服务端把工位存进了 machineCode。
    val machineCode = order?.machineCode
    val machineLabel = if (order?.objectType == "FIXTURE") "工位" else "机台"

    fun startCapture(stage: String, caption: String, needMachineWatermark: Boolean) {
        pendingStage = stage
        pendingOriginalNo = null
        pendingReason = null
        captureRequest = CaptureRequest(
            caption = caption,
            machineCode = if (needMachineWatermark) machineCode else null,
            machineLabel = machineLabel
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
                    machineCode = if (stage == STAGE_ARRIVAL) machineCode else null,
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
            GigTopBar(title = "维修单详情", onBack = onBack, onRefresh = viewModel::refresh)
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
                    val roundNo = order.currentRoundNo
                    val repairNo = order.repairNo.orEmpty()
                    val openWait = detail.waitRecords.any { it.open }

                    SectionCard(title = "单据") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = order.repairNo ?: "-",
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f)
                            )
                            if (order.urgency == "URGENT") {
                                StatusChip(text = "紧急", tone = Tone.DANGER)
                                Spacer(Modifier.width(6.dp))
                            }
                            StatusChip(
                                text = Labels.repairStatus(order.status),
                                tone = StatusTone.of(order.status)
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        LabeledValue(
                            "报修对象",
                            "${Labels.repairObjectType(order.objectType)} ${order.objectName ?: "-"}".trim()
                        )
                        LabeledValue("水印编号", order.machineCode)
                        LabeledValue("机台名称", order.machineName)
                        LabeledValue("对象编号", order.objectCode)
                        LabeledValue("所在工位", order.station)
                        LabeledValue("故障说明", order.faultDescription)
                        LabeledValue("故障分类", order.faultType)
                        LabeledValue("紧急程度", Labels.repairUrgency(order.urgency))
                        LabeledValue("维修员", order.assigneeSnapshot)
                        LabeledValue("派工方式", Labels.assignType(order.assignType))
                        LabeledValue("报修派工", TimeUtil.display(order.dispatchedAt))
                        LabeledValue("报修人", order.dispatchedSnapshot)
                        LabeledValue("当前轮次", order.currentRoundNo?.toString())
                        LabeledValue("返工次数", order.reworkCount?.toString())
                        LabeledValue("纠错次数", order.correctionCount?.toString())
                        LabeledValue("期望修复", TimeUtil.display(order.expectedAt))
                        LabeledValue("接单时间", TimeUtil.display(order.acceptedAt))
                        LabeledValue("确认成功", TimeUtil.display(order.doneAt))
                        LabeledValue("停机开始", TimeUtil.display(order.downtimeStart))
                        LabeledValue("停机结束", TimeUtil.display(order.downtimeEnd))
                        LabeledValue("备注", order.remark)
                        if (!order.voidReason.isNullOrBlank()) {
                            LabeledValue("作废原因", order.voidReason)
                            LabeledValue("作废时间", TimeUtil.display(order.voidAt))
                        }
                    }

                    detail.timing?.let { timing ->
                        SectionCard(title = "计时") {
                            LabeledValue("响应时长", TimeUtil.minutesText(timing.responseMinutes))
                            LabeledValue("维修工时", TimeUtil.minutesText(timing.repairMinutes))
                            LabeledValue("本轮已历时", TimeUtil.minutesText(timing.currentRoundElapsedMinutes))
                            LabeledValue("待料时长", TimeUtil.minutesText(timing.waitMinutes))
                            LabeledValue("未结束待料", TimeUtil.minutesText(timing.openWaitMinutes))
                            LabeledValue("修复周期", TimeUtil.minutesText(timing.cycleMinutes))
                            LabeledValue("停机时长", TimeUtil.minutesText(timing.downtimeMinutes))
                        }
                    }

                    val missing = missingRepairPhotos(detail.attachments, roundNo)
                    if (actions.requestConfirm && missing.isNotEmpty()) {
                        NoticeBanner(
                            text = "本轮还缺：${missing.joinToString("、")}。只有服务端确认后的照片才计入。",
                            tone = Tone.WARNING
                        )
                    }
                    if (openWait && order.status == "PURCHASING") {
                        NoticeBanner(
                            text = "还有未结束的待料区间。物料未领齐也要继续维修时，走\"待料恢复维修\"并说明原因。",
                            tone = Tone.WARNING
                        )
                    }

                    SectionCard(title = "可执行操作") {
                        val buttons = buildList {
                            if (actions.accept) add("接单" to { viewModel.accept() })
                            if (actions.requestConfirm) {
                                add("请求主任到场" to { showRequestConfirm = true })
                            }
                            if (actions.confirm) add("维修确认" to { showConfirm = true })
                            if (actions.applyPurchase && roundNo != null) {
                                add("申请采购" to { onApplyPurchase(repairNo, roundNo) })
                            }
                            if (actions.resume) add("待料恢复维修" to { showResume = true })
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
                            if (actions.faultPhoto) {
                                add("拍故障照" to { startCapture(STAGE_FAULT, "故障照", false) })
                            }
                            if (actions.arrivalPhoto) {
                                add("拍到岗照" to { startCapture(STAGE_ARRIVAL, "维修到岗照", true) })
                            }
                            if (actions.completionPhoto) {
                                add("拍完工照" to { startCapture(STAGE_COMPLETION, "维修完工照", false) })
                            }
                            if (actions.confirmPhoto) {
                                add("拍确认照" to { startCapture(STAGE_CONFIRM, "主任确认照", false) })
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
                        SectionCard(title = "轮次与主任结论") {
                            detail.rounds.forEachIndexed { index, round ->
                                if (index > 0) SectionDivider()
                                RoundBlock(round)
                            }
                        }
                    }

                    if (detail.waitRecords.isNotEmpty()) {
                        SectionCard(title = "待料区间") {
                            detail.waitRecords.forEachIndexed { index, record ->
                                if (index > 0) SectionDivider()
                                WaitBlock(record)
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

    if (showRequestConfirm) {
        ReasonDialog(
            title = "请求主任到场",
            label = "请求说明",
            hint = "本轮到岗照与完工照必须齐全，发出请求不等于确认成功。",
            required = false,
            confirmText = "发出请求",
            onConfirm = { remark ->
                showRequestConfirm = false
                viewModel.requestConfirm(remark.takeIf { it.isNotEmpty() })
            },
            onDismiss = { showRequestConfirm = false }
        )
    }

    if (showConfirm) {
        RepairConfirmDialog(
            onConfirm = { result, reason ->
                showConfirm = false
                viewModel.confirm(result, reason)
            },
            onDismiss = { showConfirm = false }
        )
    }

    if (showVoid) {
        ReasonDialog(
            title = "作废维修单",
            label = "作废原因",
            hint = "存在尚未处置的采购申请时服务端会拒绝作废。",
            confirmText = "确认作废",
            onConfirm = { reason ->
                showVoid = false
                viewModel.voidOrder(reason)
            },
            onDismiss = { showVoid = false }
        )
    }

    if (showResume) {
        ReasonDialog(
            title = "待料恢复维修",
            label = "恢复原因",
            hint = "仍有未领物料时必须说明为何可以继续维修；待料时长单独计，不从维修工时里扣。",
            confirmText = "恢复维修",
            onConfirm = { reason ->
                showResume = false
                viewModel.resume(reason)
            },
            onDismiss = { showResume = false }
        )
    }

    if (showSupplement && detail != null) {
        SupplementDialog(
            originals = detail.attachments.filter { it.stage != STAGE_SUPPLEMENT },
            onConfirm = { originalNo, reason ->
                showSupplement = false
                pendingOriginalNo = originalNo
                pendingReason = reason
                pendingStage = STAGE_SUPPLEMENT
                captureRequest = CaptureRequest(caption = "补拍", machineCode = null)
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
private fun RoundBlock(round: RepairRoundDto) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "第 ${round.roundNo ?: "-"} 轮 · ${Labels.roundReason(round.reasonType)}",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )
            if (!round.confirmResult.isNullOrBlank()) {
                StatusChip(
                    text = Labels.repairConfirmResult(round.confirmResult),
                    tone = if (round.confirmResult == "SUCCESS") Tone.SUCCESS else Tone.DANGER
                )
            } else if (round.inProgress) {
                StatusChip(text = "进行中", tone = Tone.INFO)
            }
        }
        Spacer(Modifier.height(4.dp))
        LabeledValue("到岗", TimeUtil.display(round.startedAt))
        LabeledValue("完工", TimeUtil.display(round.finishedAt))
        LabeledValue("请求确认", TimeUtil.display(round.confirmRequestedAt))
        LabeledValue("确认时间", TimeUtil.display(round.confirmAt))
        LabeledValue("返工说明", round.confirmReason)
        LabeledValue("维修工时", TimeUtil.minutesText(round.repairMinutes))
        LabeledValue("已历时", TimeUtil.minutesText(round.elapsedMinutes))
        if (!round.correctionReason.isNullOrBlank()) {
            LabeledValue("纠错原因", round.correctionReason)
            LabeledValue("关联轮次", round.relatedRoundNo?.toString())
        }
    }
}

@Composable
private fun WaitBlock(record: RepairWaitRecordDto) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "第 ${record.roundNo ?: "-"} 轮 · ${record.purchaseNo ?: "-"}",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )
            StatusChip(
                text = if (record.open) "未结束" else "已结束",
                tone = if (record.open) Tone.WARNING else Tone.NEUTRAL
            )
        }
        Spacer(Modifier.height(4.dp))
        LabeledValue("待料开始", TimeUtil.display(record.startedAt))
        LabeledValue("待料结束", TimeUtil.display(record.endedAt))
        LabeledValue(
            if (record.open) "暂估时长" else "待料时长",
            TimeUtil.minutesText(record.minutes)
        )
        LabeledValue("恢复原因", record.resumeReason)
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
