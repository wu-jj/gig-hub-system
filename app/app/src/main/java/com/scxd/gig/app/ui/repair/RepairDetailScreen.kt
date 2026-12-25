package com.scxd.gig.app.ui.repair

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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.withResumed
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import com.scxd.gig.app.core.constant.Labels
import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.core.util.snapshotDisplayName
import com.scxd.gig.app.data.model.AttachmentDto
import com.scxd.gig.app.data.model.AuditDto
import com.scxd.gig.app.data.model.RepairRoundDto
import com.scxd.gig.app.data.model.RepairWaitRecordDto
import com.scxd.gig.app.data.repository.AttachmentRepository
import com.scxd.gig.app.ui.common.AttachmentGroupSection
import com.scxd.gig.app.ui.common.AttachmentViewerDialog
import com.scxd.gig.app.ui.common.ButtonGrid
import com.scxd.gig.app.ui.common.CaptureRequest
import com.scxd.gig.app.ui.common.ConfirmDialog
import com.scxd.gig.app.ui.common.ErrorBlock
import com.scxd.gig.app.ui.common.GigTopBar
import com.scxd.gig.app.ui.common.LabeledValue
import com.scxd.gig.app.ui.common.LoadingBlock
import com.scxd.gig.app.ui.common.NoticeBanner
import com.scxd.gig.app.ui.common.PendingPhotoCard
import com.scxd.gig.app.ui.common.FormTextField
import com.scxd.gig.app.ui.common.ReasonDialog
import com.scxd.gig.app.ui.common.SectionCard
import com.scxd.gig.app.ui.common.SectionDivider
import com.scxd.gig.app.ui.common.StatusChip
import com.scxd.gig.app.ui.common.SupplementDialog
import com.scxd.gig.app.ui.common.Tone
import com.scxd.gig.app.ui.common.groupAttachments
import com.scxd.gig.app.ui.common.rememberPhotoCaptureLauncher
import com.scxd.gig.app.ui.common.retakeRequest
import com.scxd.gig.app.ui.debug.OrderFacts
import com.scxd.gig.app.ui.navigation.Routes

/** 现场办理与拍照放在详情前部，后续展示计时、采购、历轮验收及异常记录。 */
@Composable
fun RepairDetailScreen(
    viewModel: RepairDetailViewModel,
    attachmentRepository: AttachmentRepository,
    navController: NavHostController,
    sourceEntry: NavBackStackEntry,
    onBack: () -> Unit,
    onHandedOver: () -> Unit,
    onApplyPurchase: (String, Int) -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    if (state.handedOver) {
        // 两处交接按钮共用同一回执。切到后台或打开消息时，不能误退其他页面。
        LaunchedEffect(sourceEntry) {
            sourceEntry.lifecycle.withResumed {
                if (navController.currentBackStackEntry === sourceEntry) onHandedOver()
            }
        }
        return
    }
    val detail = state.detail
    val order = detail?.order

    // 申请采购、领用或处理待料都会改变原单状态。返回时重新读取，首屏沿用初始化请求。
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (detail != null && !state.loading) viewModel.refresh()
    }

    var permissionDenied by remember { mutableStateOf(false) }

    var showResume by remember { mutableStateOf(false) }
    var showSupplement by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<AttachmentDto?>(null) }

    // 到岗照必须带编号水印：设备报修写机台号，检具报修写工位——服务端把工位存进了 machineCode。
    val machineCode = order?.machineCode
    val machineLabel = if (order?.objectType == "FIXTURE") "工位" else "机台"

    val capture = rememberPhotoCaptureLauncher(
        navController = navController,
        sourceEntry = sourceEntry,
        onCaptured = viewModel::uploadPhoto,
        onPermissionDenied = { permissionDenied = true }
    )

    fun startCapture(stage: String, caption: String, needMachineWatermark: Boolean) {
        val target = order ?: return
        // 拍摄时固定主修批次，离线期间发生同轮改派也不补填新批次。
        val batch = when (stage) {
            STAGE_ARRIVAL, STAGE_COMPLETION -> detail?.workerPhotoBatch ?: return
            else -> null
        }
        capture(
            CaptureRequest(
                caption = caption,
                stage = stage,
                machineCode = machineCode.takeIf { needMachineWatermark },
                machineLabel = machineLabel,
                roundNo = target.currentRoundNo,
                dispatchNo = batch,
                ownerUserId = state.user?.userId
            )
        )
    }

    var successNote by remember(order?.repairNo, order?.currentRoundNo) { mutableStateOf("") }
    val actions = detail?.let { repairActions(it, state.user) } ?: RepairActions()
    // 主动交接与底部申请共用确认步骤。弹窗期间改派、返工或版本变化，必须重新发起。
    var showHandover by remember(order?.repairNo, order?.currentRoundNo, order?.currentAssignmentId,
        order?.businessVersion, state.user?.userId) { mutableStateOf(false) }
    val enabled = !state.submitting && !state.uploading && !state.loading && state.error == null
    Scaffold(
        topBar = {
            GigTopBar(title = "维修单详情", onBack = onBack, onRefresh = viewModel::refresh,
                subtitle = order?.let { "${it.repairNo.orEmpty()} · ${Labels.repairStatus(it.status)}" })
        },
        bottomBar = {
            if (detail != null && state.error == null) {
                RepairActionDock(detail, actions, enabled, viewModel,
                    successNote = successNote,
                    onHandover = { showHandover = true },
                    onArrival = { startCapture(STAGE_ARRIVAL, "维修到岗照", true) },
                    onCompletion = { startCapture(STAGE_COMPLETION, "维修完工照", false) },
                    onResume = { showResume = true },
                    onApplyPurchase = onApplyPurchase,
                    onBack = onBack
                )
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
                    val roundNo = order.currentRoundNo
                    val repairNo = order.repairNo.orEmpty()
                    val openWait = detail.waitRecords.any { it.open }

                    RepairActionPanel(
                        detail = detail,
                        actions = actions,
                        user = state.user,
                        enabled = enabled,
                        viewModel = viewModel,
                        onHandover = { showHandover = true }
                    )

                    if (detail.voidBlockedByPurchase) {
                        NoticeBanner("存在未处置的采购单，请先完成采购处置再作废维修单。", Tone.WARNING)
                    }

                    if (actions.primary == RepairAction.CONFIRM) {
                        SectionCard(title = "主任到场确认") {
                            Text("核实设备正常运行后，点“确认维修成功”直接结单。无法正常运行时请退回返工，现场确认照选填。")
                            FormTextField(
                                value = successNote,
                                onValueChange = { successNote = it },
                                label = "验收成功说明（选填）",
                                enabled = enabled,
                                singleLine = false,
                                maxLength = 1000
                            )
                        }
                    }

                    if (openWait && order.status == "PURCHASING") {
                        NoticeBanner(
                            text = "待料尚未结束，如需人员或物料支持可申请协助。",
                            tone = Tone.WARNING
                        )
                    }
                    if ((actions.applyPurchase || actions.resumePurchase) && actions.primary != null) {
                        SectionCard(title = "物料处理") {
                            val buttons = buildList {
                                if (actions.applyPurchase && roundNo != null) {
                                    add("申请采购" to { onApplyPurchase(repairNo, roundNo) })
                                }
                                if (actions.resumePurchase) add("待料恢复维修" to { showResume = true })
                            }
                            ButtonGrid(buttons = buttons, enabled = enabled)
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
                            if (actions.originals.isNotEmpty()) {
                                add("补拍" to { showSupplement = true })
                            }
                        }
                        if (actions.missingPhotoAssignment) {
                            NoticeBanner("未取得当前主修批次，请刷新派工。若仍缺少批次，请联系管理员核对服务版本。", Tone.WARNING)
                        }
                        if (photoButtons.isEmpty() && !actions.missingPhotoAssignment) {
                            Text(
                                text = "当前阶段不需要拍照。",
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
                                val retake = if (actions.canRetake(record, detail)) {
                                    record.retakeRequest(state.user?.userId, machineLabel)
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

                    SectionCard(title = "报修资料") {
                        OrderFacts(
                            "水印编号" to order.machineCode, "机台名称" to order.machineName,
                            "对象编号" to order.objectCode, "所在工位" to order.station,
                            "紧急程度" to Labels.repairUrgency(order.urgency), "派工方式" to Labels.assignType(order.assignType),
                            "首次接单" to TimeUtil.display(order.acceptedAt), "验收通过" to TimeUtil.display(order.doneAt),
                            "停机开始" to TimeUtil.display(order.downtimeStart, "未采集"),
                            "停机结束" to TimeUtil.display(order.downtimeEnd, "未采集"),
                            "返工次数" to order.reworkCount?.toString(), "纠错次数" to order.correctionCount?.toString(),
                            "当前轮次" to order.currentRoundNo?.toString()
                        )
                        if (!order.relatedRepairNo.isNullOrBlank()) {
                            TextButton(onClick = { navController.navigate(Routes.repairDetail(order.relatedRepairNo)) }) {
                                Text("关联维修单 · ${order.relatedRepairNo}")
                            }
                        }
                        if (!order.remark.isNullOrBlank()) LabeledValue("备注", order.remark)
                        if (!order.voidReason.isNullOrBlank()) {
                            LabeledValue("作废原因", order.voidReason)
                            LabeledValue("作废时间", TimeUtil.display(order.voidAt))
                        }
                    }

                    SectionCard(title = "计时") {
                        val timing = detail.timing
                        if (timing != null && (timing.abnormal || timing.anomalies.isNotEmpty())) {
                            NoticeBanner("数据异常 · " + timing.anomalies.joinToString("、").ifBlank { "请核对起止时间" }, Tone.DANGER)
                        }
                        OrderFacts(*detail.timingRows().toTypedArray())
                        Text("已完轮工时包含待料。已结待料按区间合并，未结束段单独暂估。",
                            style = MaterialTheme.typography.bodySmall)
                    }

                    if (detail.purchaseGroups.isNotEmpty()) {
                        SectionCard(title = "采购状态") {
                            detail.purchaseGroups.groupingBy { it.status }.eachCount().forEach { (status, count) ->
                                LabeledValue(Labels.purchaseStatus(status), "$count 组")
                            }
                            detail.purchaseGroups.forEach { group ->
                                val label = "${group.groupNo} · 第 ${group.version} 版 · ${Labels.purchaseStatus(group.status)}"
                                if (state.user?.hasPermission(Perm.PURCHASE_DETAIL) == true) {
                                    TextButton(onClick = { navController.navigate(Routes.purchaseDetail(group.purchaseNo)) }) {
                                        Text(label)
                                    }
                                } else {
                                    Text(label)
                                }
                            }
                        }
                    }

                    RepairHistory(detail)
                    if (detail.rounds.isNotEmpty()) {
                        SectionCard(title = "轮次与验收结论") {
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
                        SectionCard(title = "工单时间线") {
                            detail.events.asReversed().forEachIndexed { index, event ->
                                if (index > 0) SectionDivider()
                                EventBlock(event)
                            }
                        }
                    }
                }
            }
        }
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

    if (showHandover && enabled && order != null && RepairAction.HANDOVER in actions.actions) {
        val assignment = detail.currentMain?.assignmentNo?.let { "第 ${it} 派" } ?: "当前派次"
        ConfirmDialog(
            title = "申请交接",
            message = "${order.repairNo} · 第 ${order.currentRoundNo} 轮 · $assignment，确认交由主任安排交接？",
            confirmText = "确认交接",
            onConfirm = {
                showHandover = false
                viewModel.workflow(RepairAction.HANDOVER, expectedVersion = order.businessVersion)
            },
            onDismiss = { showHandover = false }
        )
    }

    if (showSupplement && detail != null) {
        SupplementDialog(
            originals = repairActions(detail, state.user).originals,
            onConfirm = { originalNo, reason ->
                showSupplement = false
                val target = order ?: return@SupplementDialog
                val original = actions.originals.firstOrNull { it.attachmentNo == originalNo }
                    ?: return@SupplementDialog
                capture(
                    CaptureRequest(
                        caption = "补拍",
                        stage = STAGE_SUPPLEMENT,
                        roundNo = target.currentRoundNo,
                        dispatchNo = original.dispatchNo,
                        machineCode = machineCode.takeIf { original.stage == STAGE_ARRIVAL },
                        machineLabel = machineLabel,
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
        LabeledValue("到岗", TimeUtil.display(round.startedAt, "未采集"))
        LabeledValue("完工", TimeUtil.display(round.finishedAt, "未采集"))
        LabeledValue("提交验收", TimeUtil.display(round.confirmRequestedAt))
        LabeledValue("验收时间", TimeUtil.display(round.confirmAt))
        LabeledValue("返工说明", round.confirmReason)
        LabeledValue("维修工时", timingText(round.repairMinutes, reversed(round.startedAt, round.finishedAt)))
        if (round.inProgress && round.startedAt != null) LabeledValue("已历时", timingText(round.elapsedMinutes))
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
            timingText(record.minutes, reversed(record.startedAt, record.endedAt))
        )
        LabeledValue("恢复原因", record.resumeReason)
    }
}

@Composable
private fun EventBlock(event: AuditDto) {
    Column {
        Text(
            text = "${Labels.auditAction(event.action, event.businessType)} · ${Labels.auditBusinessType(event.businessType)}",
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
        if (!event.reason.isNullOrBlank()) LabeledValue("原因", event.reason)
        // 派工快照中含完整候选人信息；时间线只显示事件本身，不直接展示内部数据。
        if (!event.detail.isNullOrBlank() && !event.detail.trimStart().startsWith("{")) {
            LabeledValue("明细", event.detail)
        }
    }
}
