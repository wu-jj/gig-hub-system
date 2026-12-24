package com.scxd.gig.app.ui.inspection

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.data.model.InspectionPoolBody
import com.scxd.gig.app.data.model.InspectionPoolDto
import com.scxd.gig.app.ui.common.DateFilterFields
import com.scxd.gig.app.ui.common.FormTextField
import com.scxd.gig.app.ui.common.ListFilterDialog
import com.scxd.gig.app.ui.common.ListDateGroup
import com.scxd.gig.app.ui.common.dateRangeError
import com.scxd.gig.app.ui.common.filterText

/** 返工复检可能跨日，待检池与送检筛选、卡片统一按本轮送检时间展示。 */
internal fun InspectionPoolDto.dateGroup() =
    ListDateGroup("送检", TimeUtil.parse(submittedAt)?.toLocalDate()?.toString())

@Composable
internal fun InspectionPoolFilters(filters: InspectionPoolBody, onClose: () -> Unit, apply: (InspectionPoolBody) -> Unit) {
    var order by rememberSaveable { mutableStateOf(filters.orderNo.orEmpty()) }
    var product by rememberSaveable { mutableStateOf(filters.product.orEmpty()) }
    var process by rememberSaveable { mutableStateOf(filters.process.orEmpty()) }
    var machine by rememberSaveable { mutableStateOf(filters.machine.orEmpty()) }
    var from by rememberSaveable { mutableStateOf(filters.submittedFrom) }
    var to by rememberSaveable { mutableStateOf(filters.submittedTo) }
    ListFilterDialog(onClose, { apply(InspectionPoolBody()) }, onApply = {
        val error = dateRangeError("送检日期", from, to)
        if (error == null) apply(InspectionPoolBody(
            orderNo = order.filterText(), product = product.filterText(), process = process.filterText(),
            machine = machine.filterText(), submittedFrom = from.filterText(), submittedTo = to.filterText()
        ))
        error
    }) {
        FormTextField(order, { order = it }, "调试单号")
        FormTextField(product, { product = it }, "产品型号")
        FormTextField(process, { process = it }, "工序名称")
        FormTextField(machine, { machine = it }, "机台编号或名称")
        DateFilterFields("送检日期", from, to, { from = it }, { to = it })
    }
}
