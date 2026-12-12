package com.scxd.gig.app.ui.purchase

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scxd.gig.app.core.network.ApiException
import com.scxd.gig.app.core.util.PendingRequestIds
import com.scxd.gig.app.data.model.PurchaseApplyRequest
import com.scxd.gig.app.data.model.PurchaseItemRequest
import com.scxd.gig.app.data.repository.PurchaseRepository
import com.scxd.gig.app.ui.common.Tone
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal

/**
 * 采购申请与驳回后重提。
 *
 * previousPurchaseNo 非空即为重提：服务端沿用原采购组并递增版本，旧版本明细与驳回原因保持不变。
 * 物品行必须完整（名称、规格、数量、用途），数量为正数且最多 3 位小数——端侧先拦一层，
 * 避免现场写完一整屏才被服务端按行退回。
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
        val unit: String = "",
        val purpose: String = ""
    ) {
        val quantityError: String? get() = quantityProblem(quantity)

        val valid: Boolean
            get() = name.trim().isNotEmpty() &&
                specification.trim().isNotEmpty() &&
                quantityError == null &&
                purpose.trim().isNotEmpty()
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
            get() = !submitting && items.isNotEmpty() && items.all { it.valid }
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    /** 带上了被驳回版本号即为重提，界面据此切换标题与提示。 */
    val isResubmit: Boolean get() = !previousPurchaseNo.isNullOrBlank()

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
        _state.update { it.copy(items = it.items + ItemDraft()) }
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

        viewModelScope.launch {
            _state.update { it.copy(submitting = true, message = null) }

            val request = PurchaseApplyRequest(
                requestId = "",
                repairNo = repairNo,
                roundNo = roundNo,
                previousPurchaseNo = previousPurchaseNo,
                items = current.items.map { item ->
                    PurchaseItemRequest(
                        name = item.name.trim(),
                        specification = item.specification.trim(),
                        quantity = item.quantity.trim().toBigDecimalOrNull()?.toDouble() ?: 0.0,
                        unit = item.unit.trim().takeIf { it.isNotEmpty() },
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

/** 数量校验：正数、最多 3 位小数、整数部分不超过 9 位，与服务端约束一致。 */
private fun quantityProblem(text: String): String? {
    val value = text.trim()
    if (value.isEmpty()) return "数量必填"
    val number = value.toBigDecimalOrNull() ?: return "数量必须是数字"
    if (number <= BigDecimal.ZERO) return "数量必须为正数"
    if (number.scale() > 3) return "最多保留 3 位小数"
    if (number.precision() - number.scale() > 9) return "整数部分最多 9 位"
    return null
}
