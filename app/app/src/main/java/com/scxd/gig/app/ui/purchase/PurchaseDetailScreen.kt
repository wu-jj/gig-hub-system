package com.scxd.gig.app.ui.purchase

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import com.scxd.gig.app.core.constant.Labels
import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.constant.Roles
import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.core.util.snapshotDisplayName
import com.scxd.gig.app.data.model.AttachmentDto
import com.scxd.gig.app.data.model.AuditDto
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
import com.scxd.gig.app.ui.common.rememberPhotoCaptureLauncher
import com.scxd.gig.app.ui.common.retakeRequest
import com.scxd.gig.app.ui.common.ReasonDialog
import com.scxd.gig.app.ui.common.SectionCard
import com.scxd.gig.app.ui.common.SectionDivider
import com.scxd.gig.app.ui.common.StatusChip
import com.scxd.gig.app.ui.common.StatusTone
import com.scxd.gig.app.ui.common.Tone
import com.scxd.gig.app.ui.common.groupAttachments
import com.scxd.gig.app.ui.debug.rememberOrderLocation
import com.scxd.gig.app.ui.debug.OrderFacts

/** 采购版本在当前身份下允许展示的操作。 */
internal data class PurchaseActions(
    val approve: Boolean = false,
    val procure: Boolean = false,
    val arrive: Boolean = false,
    val receive: Boolean = false,
    val resubmit: Boolean = false,
    val evidencePhoto: Boolean = false,
    val arrivedPhoto: Boolean = false
)

/** 只认本版已同步的到货原照，申请佐证、旧版或本地待传照片均不能解锁到货。 */
private fun PurchaseOrderDetailDto.hasArrivalPhoto(): Boolean {
    val current = order ?: return false
    if (current.purchaseNo.isNullOrBlank() || current.version == null) return false
    return attachments.any { photo ->
        photo.stage == STAGE_ARRIVED && photo.syncStatus == "CONFIRMED" &&
            photo.bizNo == current.purchaseNo && photo.purchaseVersion == current.version
    }
}

/** 采购管理动作同时核对服务端授权和当前身份。领用、重提随当前主修人变更。 */
internal fun computeActions(detail: PurchaseOrderDetailDto, user: UserVo?): PurchaseActions {
    val order = detail.order ?: return PurchaseActions()
    // 管理员兼任业务角色时保留服务端的跨车间范围，业务角色和动作权限仍须分别校验。
    if (user?.userId == null || (!user.hasRole(Roles.ADMIN) &&
            (user.workshopId == null || user.workshopId != order.workshopId))) return PurchaseActions()
    // 历史版本允许查阅审批和凭证，不能用旧的驳回结果再次发起重提。
    if (detail.versions.any { (it.version ?: 0) > (order.version ?: 0) }) return PurchaseActions()
    val status = order.status
    val me = user.userId
    // 交接尚未指定下一人时，责任人为空，不能回退到原申请人。
    val isReceiver = order.currentReceiverId == me
    val repairer = user.hasRole(Roles.REPAIRER)
    val supervisor = user.workshopId != null && user.hasRole(Roles.REPAIR_SUPERVISOR)
    val approver = supervisor || (user.workshopId != null && user.hasRole(Roles.WORKSHOP_DIRECTOR))
    val hasPerm = { code: Long -> user.hasPermission(code) }
    val canUpload = hasPerm(Perm.ATTACHMENT_UPLOAD)
    fun allowed(action: String) = detail.managementActions?.contains(action) ?: true

    return PurchaseActions(
        approve = approver && hasPerm(Perm.PURCHASE_APPROVE) && status == "PENDING_APPROVAL" && allowed("APPROVE"),
        procure = supervisor && hasPerm(Perm.PURCHASE_PROCURE) && status == "APPROVED" && allowed("PROCURE"),
        arrive = supervisor && hasPerm(Perm.PURCHASE_ARRIVE) && status == "PROCURING" &&
            detail.hasArrivalPhoto() && allowed("ARRIVE"),
        receive = repairer && hasPerm(Perm.PURCHASE_RECEIVE) && status == "ARRIVED" && isReceiver,
        resubmit = repairer && hasPerm(Perm.PURCHASE_APPLY) && status == "REJECTED" && isReceiver,
        evidencePhoto = canUpload && status == "PENDING_APPROVAL" && isReceiver,
        arrivedPhoto = supervisor && canUpload && status == "PROCURING" && hasPerm(Perm.PURCHASE_ARRIVE) &&
            allowed("UPLOAD_ARRIVED")
    )
}

/** 采购申请按版本展示物品、审批与履约进度，操作仍以服务端校验为准。 */
@Composable
fun PurchaseDetailScreen(
    viewModel: PurchaseDetailViewModel,
    attachmentRepository: AttachmentRepository,
    navController: NavHostController,
    sourceEntry: NavBackStackEntry,
    onBack: () -> Unit,
    onOpenVersion: (String) -> Unit,
    onResubmit: (String, Int, String) -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val detail = state.detail
    val order = detail?.order
    val location = rememberOrderLocation()
    // 离开期间可能发生其他人审批、维修交接或重提，返回后须核对版本和当前领用人。
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (detail != null && !state.loading) viewModel.refresh()
    }

    var permissionDenied by remember { mutableStateOf(false) }

    var showReject by remember(order?.purchaseNo, order?.businessVersion, order?.currentReceiverId, detail?.versions) { mutableStateOf(false) }
    var showProcure by remember(order?.businessVersion, order?.currentReceiverId, detail?.versions) { mutableStateOf(false) }
    var showArrive by remember(order?.businessVersion, order?.currentReceiverId, detail?.versions) { mutableStateOf(false) }
    var showReceive by remember(order?.businessVersion, order?.currentReceiverId, detail?.versions) { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<AttachmentDto?>(null) }

    val capture = rememberPhotoCaptureLauncher(
        navController = navController,
        sourceEntry = sourceEntry,
        onCaptured = viewModel::uploadPhoto,
        onPermissionDenied = { permissionDenied = true }
    )

    fun startCapture(stage: String, caption: String) {
        // 采购照片绑定拍摄时的采购版本。
        val target = order ?: return
        capture(
            CaptureRequest(
                caption = caption,
                stage = stage,
                purchaseVersion = target.version,
                ownerUserId = state.user?.userId
            )
        )
    }

    Scaffold(
        topBar = {
            GigTopBar(title = "采购申请", onBack = onBack, onRefresh = viewModel::refresh,
                subtitle = order?.let { "${it.purchaseNo.orEmpty()} · ${Labels.purchaseStatus(it.status)}" })
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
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
                    val actions = computeActions(detail, state.user)
                    val purchaseNo = order.purchaseNo.orEmpty()
                    val hasArrivedPhoto = detail.hasArrivalPhoto()

                    SectionCard {
                        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("${purchaseNo.ifEmpty { "—" }} · 版本 V${order.version ?: "—"}",
                                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(detail.items.firstOrNull()?.name ?: order.itemSummary ?: "采购申请",
                                    fontWeight = FontWeight.Bold, fontSize = 19.sp)
                                Text("关联 ${order.repairNo ?: "—"}", style = MaterialTheme.typography.bodySmall)
                            }
                            StatusChip(Labels.purchaseStatus(order.status), StatusTone.of(order.status))
                        }
                        Spacer(Modifier.height(8.dp))
                        OrderFacts(
                            "车间" to location.workshopLabel(order.workshopId),
                            "申请人" to order.requesterSnapshot.snapshotDisplayName(),
                            "申请时间" to TimeUtil.display(order.submittedAt),
                            "版本" to order.version?.let { "V$it" }
                        )
                        LabeledValue("采购组", order.groupNo)
                        order.previousPurchaseNo?.let { LabeledValue("上一版本", it) }
                        order.groupDate?.let { LabeledValue("组日期", TimeUtil.displayDate(it)) }
                    }

                    SectionCard(title = "物品明细", trailing = { Text("${detail.items.size} 项", style = MaterialTheme.typography.bodySmall) }) {
                        if (detail.items.isEmpty()) {
                            Text(
                                text = "没有物品明细。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            ItemTableRow(listOf("物品名称", "规格型号", "数量", "用途"), header = true)
                            detail.items.forEach { item ->
                                SectionDivider()
                                ItemTableRow(listOf(item.name, item.specification, "${displayPurchaseQuantity(item.quantity)}${item.unit.orEmpty()}", item.purpose))
                            }
                        }
                    }

                    SectionCard(title = "审批与进度", trailing = { Text("只读留痕", style = MaterialTheme.typography.bodySmall) }) {
                        if (order.approvalResult == null && order.approvalAt == null) {
                            Text("尚无审批结论。", style = MaterialTheme.typography.bodySmall)
                        } else {
                            ProgressLine(Labels.purchaseApprovalResult(order.approvalResult), order.approvalSnapshot,
                                order.approvalAt, order.approvalReason)
                        }
                        order.procuringAt?.let { ProgressLine("采购中", order.procuringSnapshot, it, order.procuringDescription) }
                        order.arrivedAt?.let { ProgressLine("已到货", order.arrivedSnapshot, it) }
                        order.receivedAt?.let { ProgressLine("已领用", order.receivedSnapshot, it) }
                    }

                    if (actions.approve) {
                        NoticeBanner("主任与维修主管任一审批即生效。你提交后，其他人只能查看结果。", Tone.WARNING)
                    }
                    if (order.status == "REJECTED") {
                        NoticeBanner("本版本已被驳回。重提沿用原采购组，版本号递增，旧版本只读。", Tone.WARNING)
                    }
                    if (order.status == "PROCURING" && !hasArrivedPhoto) {
                        NoticeBanner("登记到货前必须至少上传一张到货凭证。", Tone.WARNING)
                    }

                    if (actions.arrivedPhoto || actions.evidencePhoto || state.uploading || detail.attachments.isNotEmpty()) {
                        SectionCard(title = if (actions.arrivedPhoto) "到货凭证" else "照片") {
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
                                ButtonGrid(buttons = photoButtons, enabled = state.canAct)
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
                                val allowed = record.bizType == "PURCHASE" && record.bizNo == order.purchaseNo &&
                                    record.purchaseVersion != null && record.purchaseVersion == order.version &&
                                    when (record.stage) {
                                        STAGE_PURCHASE_EVIDENCE -> actions.evidencePhoto
                                        STAGE_ARRIVED -> actions.arrivedPhoto
                                        else -> false
                                    }
                                val retake = if (allowed) record.retakeRequest(state.user?.userId) else null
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

                    if (detail.versions.size > 1) {
                        SectionCard(title = "版本历史", trailing = { Text("旧版本只读", style = MaterialTheme.typography.bodySmall) }) {
                            detail.versions.sortedByDescending { it.version }.forEachIndexed { index, version ->
                                if (index > 0) SectionDivider()
                                VersionBlock(
                                    version = version,
                                    current = version.purchaseNo == order.purchaseNo,
                                    onOpen = { version.purchaseNo?.let(onOpenVersion) }
                                )
                            }
                        }
                    }

                    SectionCard(title = "操作") {
                        val buttons = buildList {
                            if (actions.approve) {
                                add("驳回" to { showReject = true })
                                add("批准" to { viewModel.approve("APPROVED", null) })
                            }
                            if (actions.procure) add("登记采购" to { showProcure = true })
                            if (actions.arrive) add("登记到货" to { showArrive = true })
                            if (actions.receive) add("确认领用" to { showReceive = true })
                            if (actions.resubmit) {
                                add(
                                    "改单重提" to {
                                        viewModel.prepareResubmit { repairNo, roundNo, rejectedNo ->
                                            if (navController.currentBackStackEntry == sourceEntry) {
                                                onResubmit(repairNo, roundNo, rejectedNo)
                                            }
                                        }
                                    }
                                )
                            }
                        }
                        if (buttons.isEmpty()) {
                            Text(
                                text = "当前身份无可执行操作，记录只读。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            ButtonGrid(buttons = buttons, enabled = state.canAct)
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

    if (showReject && state.canAct && detail != null && computeActions(detail, state.user).approve) {
        ReasonDialog(
            title = "驳回采购申请",
            label = "驳回原因",
            hint = "驳回不会结束待料，当前领用责任人可修改后重提新版本。",
            required = true,
            confirmText = "确认驳回",
            onConfirm = { reason ->
                showReject = false
                viewModel.approve("REJECTED", reason)
            },
            onDismiss = { showReject = false }
        )
    }

    if (showProcure && state.canAct) {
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

    if (showArrive && state.canAct) {
        ReasonDialog(
            title = "登记到货",
            label = "到货备注",
            hint = "登记到货后会通知当前领用人并生成领用待办，领用才结束待料。",
            required = false,
            confirmText = "登记到货",
            onConfirm = { remark ->
                showArrive = false
                viewModel.arrive(remark.takeIf { it.isNotEmpty() })
            },
            onDismiss = { showArrive = false }
        )
    }

    if (showReceive && state.canAct) {
        ReasonDialog(
            title = "确认领用",
            label = "领用备注",
            hint = "请确认已领到物品。领用后本版本的待料区间结束。",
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

/** 列表与表头共用列宽，数量保留服务端的小数精度和原始单位。 */
@Composable
private fun ItemTableRow(values: List<String?>, header: Boolean = false) {
    Row(Modifier.fillMaxWidth().then(if (header) Modifier.background(MaterialTheme.colorScheme.surfaceVariant) else Modifier)) {
        values.forEachIndexed { index, value ->
            Text(value?.ifBlank { "—" } ?: "—",
                modifier = Modifier.weight(if (index == 2) 0.8f else 1f).padding(4.dp),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (header) FontWeight.Bold else FontWeight.Normal)
        }
    }
}

/** 按版本展示实际发生的审批、采购、到货和领用记录。 */
@Composable
private fun ProgressLine(label: String, snapshot: String?, at: String?, note: String? = null) {
    Column(Modifier.padding(vertical = 5.dp)) {
        Text("$label · ${snapshot.snapshotDisplayName() ?: "—"} · ${TimeUtil.display(at)}",
            style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
        if (!note.isNullOrBlank()) Text(note, style = MaterialTheme.typography.bodySmall)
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
                text = "V${version.version ?: "-"} · ${version.purchaseNo ?: "-"}",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )
            if (current) {
                StatusChip(text = "当前查看", tone = Tone.INFO)
                Spacer(Modifier.width(6.dp))
            }
            StatusChip(
                text = Labels.purchaseStatus(version.status),
                tone = StatusTone.of(version.status)
            )
        }
        Spacer(Modifier.height(4.dp))
        version.itemSummary?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        LabeledValue("申请人", version.requesterSnapshot.snapshotDisplayName())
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

/** 与列表摘要一致，仅去掉小数末尾的零，保留历史用量的精度。 */
internal fun displayPurchaseQuantity(quantity: String?): String =
    quantity?.toBigDecimalOrNull()?.stripTrailingZeros()?.toPlainString() ?: quantity?.takeIf { it.isNotBlank() } ?: "—"
