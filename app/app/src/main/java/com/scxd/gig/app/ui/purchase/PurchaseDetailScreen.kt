package com.scxd.gig.app.ui.purchase

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import com.scxd.gig.app.data.model.PurchaseItemDto
import com.scxd.gig.app.data.model.PurchaseOrderDetailDto
import com.scxd.gig.app.data.model.PurchaseOrderDto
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
import com.scxd.gig.app.ui.common.Tone
import com.scxd.gig.app.ui.common.groupAttachments

private data class PurchaseActions(
    val approve: Boolean = false,
    val procure: Boolean = false,
    val arrive: Boolean = false,
    val receive: Boolean = false,
    val resubmit: Boolean = false,
    val evidencePhoto: Boolean = false,
    val arrivedPhoto: Boolean = false
)

/**
 * 可执行动作。
 *
 * 采购单没有"当前轮次"这一层，轮次只挂在维修单上；因此这里不判断轮次，
 * 只按采购子状态与身份给入口，轮次是否匹配由服务端在申请与重提时判定。
 */
private fun computeActions(detail: PurchaseOrderDetailDto, user: UserVo?): PurchaseActions {
    val order = detail.order ?: return PurchaseActions()
    val status = order.status
    val me = user?.userId
    val isRequester = me != null && order.requesterId == me
    val hasPerm = { code: Long -> user?.hasPermission(code) == true }
    val canUpload = hasPerm(Perm.ATTACHMENT_UPLOAD)
    val hasArrivedPhoto = detail.attachments.any { it.stage == STAGE_ARRIVED }

    return PurchaseActions(
        approve = hasPerm(Perm.PURCHASE_APPROVE) && status == "PENDING_APPROVAL",
        procure = hasPerm(Perm.PURCHASE_PROCURE) && status == "APPROVED",
        // 到货动作要求先有到货凭证，这里没有凭证就不给按钮，避免用户白跑一次。
        arrive = hasPerm(Perm.PURCHASE_ARRIVE) && status == "PROCURING" && hasArrivedPhoto,
        receive = hasPerm(Perm.PURCHASE_RECEIVE) && status == "ARRIVED" && isRequester,
        resubmit = hasPerm(Perm.PURCHASE_APPLY) && status == "REJECTED" && isRequester,
        evidencePhoto = canUpload && status == "PENDING_APPROVAL" && isRequester,
        arrivedPhoto = canUpload && status == "PROCURING" && hasPerm(Perm.PURCHASE_ARRIVE)
    )
}

@Composable
fun PurchaseDetailScreen(
    viewModel: PurchaseDetailViewModel,
    attachmentRepository: AttachmentRepository,
    navController: NavHostController,
    onBack: () -> Unit,
    onOpenVersion: (String) -> Unit,
    onResubmit: (String, Int, String) -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val detail = state.detail
    val order = detail?.order

    var captureRequest by remember { mutableStateOf<CaptureRequest?>(null) }
    var pendingStage by remember { mutableStateOf<String?>(null) }
    var permissionDenied by remember { mutableStateOf(false) }

    var showApprove by remember { mutableStateOf(false) }
    var showProcure by remember { mutableStateOf(false) }
    var showArrive by remember { mutableStateOf(false) }
    var showReceive by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<AttachmentDto?>(null) }

    fun startCapture(stage: String, caption: String) {
        pendingStage = stage
        // 采购照片不带编号水印：服务端对 PURCHASE_EVIDENCE 与 ARRIVED 都不要求 machineCode。
        captureRequest = CaptureRequest(caption = caption, machineCode = null)
    }

    PhotoCaptureHost(
        navController = navController,
        request = captureRequest,
        onRequestConsumed = { captureRequest = null },
        onCaptured = { path ->
            val stage = pendingStage
            pendingStage = null
            if (stage != null) viewModel.uploadPhoto(path, stage)
        },
        onPermissionDenied = { permissionDenied = true }
    )

    Scaffold(
        topBar = {
            GigTopBar(title = "采购单详情", onBack = onBack, onRefresh = viewModel::refresh)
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
                    val purchaseNo = order.purchaseNo.orEmpty()
                    val hasArrivedPhoto = detail.attachments.any { it.stage == STAGE_ARRIVED }

                    SectionCard(title = "单据") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = purchaseNo.ifEmpty { "-" },
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f)
                            )
                            StatusChip(
                                text = Labels.purchaseStatus(order.status),
                                tone = StatusTone.of(order.status)
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        LabeledValue("采购组", order.groupNo)
                        LabeledValue("版本", order.version?.let { "第 $it 版" })
                        LabeledValue("上一版本", order.previousPurchaseNo)
                        LabeledValue("维修单", order.repairNo)
                        LabeledValue("申请人", order.requesterSnapshot)
                        LabeledValue("申请时间", TimeUtil.display(order.submittedAt))
                        LabeledValue("审批结果", Labels.purchaseApprovalResult(order.approvalResult))
                        LabeledValue("审批人", order.approvalSnapshot)
                        LabeledValue("审批时间", TimeUtil.display(order.approvalAt))
                        if (order.status == "REJECTED") {
                            LabeledValue("驳回原因", order.approvalReason)
                        }
                        LabeledValue("采购登记", order.procuringSnapshot)
                        LabeledValue("登记时间", TimeUtil.display(order.procuringAt))
                        LabeledValue("采购说明", order.procuringDescription)
                        LabeledValue("到货登记", order.arrivedSnapshot)
                        LabeledValue("到货时间", TimeUtil.display(order.arrivedAt))
                        LabeledValue("领用人", order.receivedSnapshot)
                        LabeledValue("领用时间", TimeUtil.display(order.receivedAt))
                        LabeledValue("组日期", TimeUtil.displayDate(order.groupDate))
                    }

                    if (order.status == "REJECTED") {
                        NoticeBanner(
                            text = "本版本已被驳回。采购组与版本号在重提时沿用，旧版本会保留在同组里可查。",
                            tone = Tone.WARNING
                        )
                    }
                    if (order.status == "PROCURING" && !hasArrivedPhoto) {
                        NoticeBanner(
                            text = "登记到货前必须至少上传一张到货凭证。",
                            tone = Tone.WARNING
                        )
                    }

                    SectionCard(title = "可执行操作") {
                        val buttons = buildList {
                            if (actions.approve) add("审批" to { showApprove = true })
                            if (actions.procure) add("登记采购" to { showProcure = true })
                            if (actions.arrive) add("登记到货" to { showArrive = true })
                            if (actions.receive) add("确认领用" to { showReceive = true })
                            if (actions.resubmit) {
                                add(
                                    "改单重提" to {
                                        viewModel.prepareResubmit { repairNo, roundNo, rejectedNo ->
                                            onResubmit(repairNo, roundNo, rejectedNo)
                                        }
                                    }
                                )
                            }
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

                    SectionCard(title = "物品明细（${detail.items.size}）") {
                        if (detail.items.isEmpty()) {
                            Text(
                                text = "没有物品明细。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            detail.items.forEachIndexed { index, item ->
                                if (index > 0) SectionDivider()
                                ItemBlock(item)
                            }
                        }
                    }

                    SectionCard(title = "照片") {
                        val photoButtons = buildList {
                            if (actions.evidencePhoto) {
                                add("拍申请佐证" to { startCapture(STAGE_PURCHASE_EVIDENCE, "采购申请佐证") })
                            }
                            if (actions.arrivedPhoto) {
                                add("拍到货凭证" to { startCapture(STAGE_ARRIVED, "采购到货凭证") })
                            }
                        }
                        if (photoButtons.isEmpty()) {
                            Text(
                                text = "当前阶段不需要拍照。采购照片只能在申请待审批与采购中两个阶段上传。",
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
                                text = "以下照片尚未被服务端确认，不计入有效凭证；到货凭证未确认时不能登记到货。",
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

                    if (detail.versions.isNotEmpty()) {
                        SectionCard(title = "同组版本（${detail.versions.size}）") {
                            detail.versions.forEachIndexed { index, version ->
                                if (index > 0) SectionDivider()
                                VersionBlock(
                                    version = version,
                                    current = version.purchaseNo == order.purchaseNo,
                                    onOpen = { version.purchaseNo?.let(onOpenVersion) }
                                )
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

    if (showApprove) {
        PurchaseApproveDialog(
            onConfirm = { result, reason ->
                showApprove = false
                viewModel.approve(result, reason)
            },
            onDismiss = { showApprove = false }
        )
    }

    if (showProcure) {
        ReasonDialog(
            title = "登记采购",
            label = "采购说明",
            hint = "登记后采购单进入采购中，到货前需要先上传到货凭证。",
            required = false,
            confirmText = "登记采购",
            onConfirm = { description ->
                showProcure = false
                viewModel.procure(description.takeIf { it.isNotEmpty() })
            },
            onDismiss = { showProcure = false }
        )
    }

    if (showArrive) {
        ReasonDialog(
            title = "登记到货",
            label = "到货备注",
            hint = "登记到货后会通知原申请人并生成领用待办；领用才结束待料。",
            required = false,
            confirmText = "登记到货",
            onConfirm = { remark ->
                showArrive = false
                viewModel.arrive(remark.takeIf { it.isNotEmpty() })
            },
            onDismiss = { showArrive = false }
        )
    }

    if (showReceive) {
        ReasonDialog(
            title = "确认领用",
            label = "领用备注",
            hint = "只有原申请人本人可以确认领用；领用后本版本的待料区间结束。",
            required = false,
            confirmText = "确认领用",
            onConfirm = { remark ->
                showReceive = false
                viewModel.receive(remark.takeIf { it.isNotEmpty() })
            },
            onDismiss = { showReceive = false }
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
private fun ItemBlock(item: PurchaseItemDto) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${item.seq ?: "-"} · ${item.name ?: "-"}",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "${item.quantity ?: "-"}${item.unit?.takeIf { it.isNotBlank() }?.let { " $it" } ?: ""}",
                style = MaterialTheme.typography.bodyMedium
            )
        }
        Spacer(Modifier.height(4.dp))
        LabeledValue("规格", item.specification)
        LabeledValue("用途", item.purpose)
    }
}

@Composable
private fun VersionBlock(
    version: PurchaseOrderDto,
    current: Boolean,
    onOpen: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (current) Modifier else Modifier.clickable(onClick = onOpen))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "第 ${version.version ?: "-"} 版 · ${version.purchaseNo ?: "-"}",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )
            if (current) {
                StatusChip(text = "当前", tone = Tone.INFO)
                Spacer(Modifier.width(6.dp))
            }
            StatusChip(
                text = Labels.purchaseStatus(version.status),
                tone = StatusTone.of(version.status)
            )
        }
        Spacer(Modifier.height(4.dp))
        LabeledValue("申请人", version.requesterSnapshot)
        LabeledValue("申请时间", TimeUtil.display(version.submittedAt))
        if (!version.approvalReason.isNullOrBlank()) {
            LabeledValue(
                if (version.status == "REJECTED") "驳回原因" else "审批说明",
                version.approvalReason
            )
        }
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
