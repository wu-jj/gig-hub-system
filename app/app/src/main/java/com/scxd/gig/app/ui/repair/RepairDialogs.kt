package com.scxd.gig.app.ui.repair

import androidx.compose.runtime.Composable
import com.scxd.gig.app.ui.common.ReasonDialog

/** 返工原因独立填写，避免把验收成功的选填说明带入新一轮。 */
@Composable
internal fun RepairReworkDialog(onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    ReasonDialog(
        title = "退回返工",
        label = "返工原因",
        hint = "设备无法正常运行时退回。保留本轮记录，在原单上追加一轮维修。",
        required = true,
        confirmText = "确认退回",
        onConfirm = onConfirm,
        onDismiss = onDismiss
    )
}
