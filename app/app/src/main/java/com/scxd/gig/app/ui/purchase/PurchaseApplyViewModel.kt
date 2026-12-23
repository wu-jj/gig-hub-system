package com.scxd.gig.app.ui.purchase

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scxd.gig.app.core.network.ApiException
import com.scxd.gig.app.core.util.PendingRequestIds
import com.scxd.gig.app.data.model.PurchaseApplyRequest
import com.scxd.gig.app.data.model.PurchaseItemRequest
import com.scxd.gig.app.data.model.PurchaseOrderDetailDto
import com.scxd.gig.app.data.repository.PurchaseRepository
import com.scxd.gig.app.ui.common.Tone
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 采购申请与驳回后重提。
 *
 * previousPurchaseNo 非空即为重提：服务端沿用原采购组并递增版本，旧版本明细与驳回原因保持不变。
 * 每行需填写名称、规格及正整数数量，用途选填。旧版本有小数时保留原文供维修员核对。
 */
class PurchaseApplyViewModel(
    private val repairNo: String,
    private val roundNo: Int,
    private val previousPurchaseNo: String?,
    private val repository: PurchaseRepository
) : ViewModel() {

    data class ItemDraft(
        val name: String = "",
        val specification: String = "",
        val quantity: String = "",
        val unit: String = "件",
        val purpose: String = ""
    ) {
        val quantityError: String? get() = quantityProblem(quantity)

        val valid: Boolean
            get() = name.trim().isNotEmpty() &&
                specification.trim().isNotEmpty() &&
                quantityError == null
    }

    data class UiState(
        val items: List<ItemDraft> = listOf(ItemDraft()),
        val remark: String = "",
        val submitting: Boolean = false,
        val message: String? = null,
        val messageTone: Tone = Tone.INFO,
        val createdPurchaseNo: String? = null
    ) {
        val canSubmit: Boolean
            get() = !submitting && createdPurchaseNo == null && items.isNotEmpty() && items.all { it.valid }
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    /** 带上了被驳回版本号即为重提，界面据此切换标题与提示。 */
    val isResubmit: Boolean get() = !previousPurchaseNo.isNullOrBlank()

    init {
        if (!previousPurchaseNo.isNullOrBlank()) {
            _state.value = UiState(items = emptyList(), message = "正在读取原采购明细…")
            viewModelScope.launch {
                val response = repository.detail(previousPurchaseNo)
                val drafts = response.getOrNull()?.rejectedItems(repairNo, previousPurchaseNo)
                // 不跨版本复制照片。读取失败时保留原单号，返回详情可重新读取。
                _state.update { current ->
                    if (drafts.isNullOrEmpty()) {
                        val reason = response.exceptionOrNull()?.message ?: "原申请已变更或缺少明细"
                        current.copy(message = "$reason，请返回采购详情刷新后重试", messageTone = Tone.DANGER)
                    } else {
                        current.copy(items = drafts, message = null)
                    }
                }
            }
        }
    }

    /** 同一意图重试复用同一个 requestId，成功后作废。 */
    private val pending = PendingRequestIds<PurchaseApplyRequest>()

    fun onItemChange(index: Int, transform: (ItemDraft) -> ItemDraft) {
        _state.update { current ->
            val items = current.items.toMutableList()
            val target = items.getOrNull(index) ?: return@update current
            items[index] = transform(target)
            current.copy(items = items)
        }
    }

    fun addItem() {
        _state.update { if (it.items.isEmpty()) it else it.copy(items = it.items + ItemDraft()) }
    }

    /** 至少保留一行：只剩一行时只清空内容，不让用户提交出空明细。 */
    fun removeItem(index: Int) {
        _state.update { current ->
            if (current.items.size <= 1) {
                current.copy(items = listOf(ItemDraft()))
            } else {
                current.copy(items = current.items.filterIndexed { position, _ -> position != index })
            }
        }
    }

    fun onRemarkChange(value: String) = _state.update { it.copy(remark = value) }

    fun submit() {
        val current = _state.value
        if (!current.canSubmit) return

        _state.update { it.copy(submitting = true, message = null) }
        viewModelScope.launch {
            val request = PurchaseApplyRequest(
                requestId = "",
                repairNo = repairNo,
                roundNo = roundNo,
                previousPurchaseNo = previousPurchaseNo,
                items = current.items.map { item ->
                    PurchaseItemRequest(
                        name = item.name.trim(),
                        specification = item.specification.trim(),
                        quantity = item.quantity.trim().toInt(),
                        unit = item.unit.trim().ifEmpty { "件" },
                        purpose = item.purpose.trim()
                    )
                },
                remark = current.remark.trim().takeIf { it.isNotEmpty() }
            )

            repository.apply(request.copy(requestId = pending.forCommand(request))).fold(
                onSuccess = { result ->
                    pending.clear()
                    _state.update {
                        it.copy(
                            submitting = false,
                            createdPurchaseNo = result.purchaseNo,
                            message = if (isResubmit) {
                                "新版本已提交，等待审批"
                            } else {
                                "采购申请已提交，维修单进入采购中并开始待料"
                            },
                            messageTone = Tone.SUCCESS
                        )
                    }
                },
                onFailure = { error ->
                    // 轮次或状态已变更时旧请求不再适用，换新的 requestId 再提交。
                    if ((error as? ApiException)?.needsRefresh == true) pending.clear()
                    _state.update {
                        it.copy(
                            submitting = false,
                            message = error.message ?: "提交失败",
                            messageTone = Tone.DANGER
                        )
                    }
                }
            )
        }
    }
}

/** 按原型只接受十进制正整数，保留原有九位上限。 */
private fun quantityProblem(text: String): String? {
    val value = text.trim()
    if (value.isEmpty()) return "数量必填"
    if (value.any { it !in '0'..'9' } || value.all { it == '0' }) return "请输入正整数数量"
    if (value.trimStart('0').length > 9) return "数量最多 9 位"
    return null
}

/** 只允许最新、同单的驳回版本作为新申请的物品草稿。 */
internal fun PurchaseOrderDetailDto.rejectedItems(
    repairNo: String,
    previousNo: String
): List<PurchaseApplyViewModel.ItemDraft> {
    val previous = order ?: return emptyList()
    if (previous.purchaseNo != previousNo || previous.repairNo != repairNo || previous.status != "REJECTED" ||
        versions.any { (it.version ?: 0) > (previous.version ?: 0) }) return emptyList()
    return items.map { item ->
        PurchaseApplyViewModel.ItemDraft(
            name = item.name.orEmpty(),
            specification = item.specification.orEmpty(),
            // 库中整件数可能带三位零。实际小数原样显示，要求经办人核实后再提交。
            quantity = item.quantity.orEmpty().replace(Regex("\\.0+$"), ""),
            unit = item.unit?.takeIf { it.isNotBlank() } ?: "件",
            purpose = item.purpose.orEmpty()
        )
    }
}
