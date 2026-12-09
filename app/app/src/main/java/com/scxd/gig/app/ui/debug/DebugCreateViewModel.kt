package com.scxd.gig.app.ui.debug

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scxd.gig.app.core.constant.Labels
import com.scxd.gig.app.core.session.SessionStore
import com.scxd.gig.app.core.util.Ids
import com.scxd.gig.app.data.model.DebugCreateRequest
import com.scxd.gig.app.data.model.MachineDto
import com.scxd.gig.app.data.model.ProcessDto
import com.scxd.gig.app.data.model.ProductDto
import com.scxd.gig.app.data.repository.CatalogRepository
import com.scxd.gig.app.data.repository.DebugRepository
import com.scxd.gig.app.ui.common.Tone
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 保存待准备。
 *
 * 需求 FE-04：准备未完成时至少记录一项缺项，所以准备项必选、准备说明必填。
 * 基础资料只读本车间启用项，停用资料不进候选。
 */
class DebugCreateViewModel(
    private val debugRepository: DebugRepository,
    private val catalogRepository: CatalogRepository,
    private val sessionStore: SessionStore
) : ViewModel() {

    data class UiState(
        val loading: Boolean = true,
        val error: String? = null,
        val machines: List<MachineDto> = emptyList(),
        val products: List<ProductDto> = emptyList(),
        val processes: List<ProcessDto> = emptyList(),
        val machineId: Long? = null,
        val productId: Long? = null,
        val processId: Long? = null,
        val programDescription: String = "",
        val preparationItems: Set<String> = emptySet(),
        val preparationDescription: String = "",
        val expectedAt: String? = null,
        val remark: String = "",
        val submitting: Boolean = false,
        val message: String? = null,
        val messageTone: Tone = Tone.INFO,
        val createdOrderNo: String? = null
    ) {
        /** 选中产品后只保留该产品可用的工序；产品没配工序时按全部工序展示，由服务端再校验。 */
        val availableProcesses: List<ProcessDto>
            get() {
                val product = products.firstOrNull { it.id == productId } ?: return processes
                if (product.processIds.isEmpty()) return processes
                return processes.filter { it.id in product.processIds }
            }

        val canSubmit: Boolean
            get() = !submitting && machineId != null && productId != null && processId != null &&
                preparationItems.isNotEmpty() && preparationDescription.trim().isNotEmpty()
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    /** 同一意图重试复用同一个 requestId，成功后作废。 */
    private var requestId: String? = null

    init {
        loadCatalog()
    }

    private fun loadCatalog() {
        val workshopId = sessionStore.user?.workshopId
        if (workshopId == null) {
            _state.update {
                it.copy(loading = false, error = "当前账号未绑定车间，无法选择机台")
            }
            return
        }

        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }

            val machines = catalogRepository.machines(workshopId)
            val products = catalogRepository.products()
            val processes = catalogRepository.processes()

            val failure = machines.exceptionOrNull()
                ?: products.exceptionOrNull()
                ?: processes.exceptionOrNull()

            if (failure != null) {
                _state.update {
                    it.copy(loading = false, error = failure.message ?: "基础资料加载失败")
                }
                return@launch
            }

            _state.update {
                it.copy(
                    loading = false,
                    machines = machines.getOrDefault(emptyList()),
                    products = products.getOrDefault(emptyList()),
                    processes = processes.getOrDefault(emptyList())
                )
            }
        }
    }

    fun retryLoad() = loadCatalog()

    fun onMachineChange(id: Long?) = _state.update { it.copy(machineId = id) }

    fun onProductChange(id: Long?) = _state.update {
        // 换产品后原工序可能不再适用，直接清空，避免提交一个不匹配的组合。
        it.copy(productId = id, processId = null)
    }

    fun onProcessChange(id: Long?) = _state.update { it.copy(processId = id) }

    fun onProgramDescriptionChange(value: String) =
        _state.update { it.copy(programDescription = value) }

    fun onPreparationItemsChange(items: Set<String>) =
        _state.update { it.copy(preparationItems = items) }

    fun onPreparationDescriptionChange(value: String) =
        _state.update { it.copy(preparationDescription = value) }

    fun onExpectedAtChange(value: String?) = _state.update { it.copy(expectedAt = value) }

    fun onRemarkChange(value: String) = _state.update { it.copy(remark = value) }

    fun submit() {
        val current = _state.value
        if (!current.canSubmit) return

        viewModelScope.launch {
            _state.update { it.copy(submitting = true, message = null) }

            val id = requestId ?: Ids.requestId().also { requestId = it }
            val request = DebugCreateRequest(
                requestId = id,
                machineId = current.machineId!!,
                productId = current.productId!!,
                processId = current.processId!!,
                programDescription = current.programDescription.trim().takeIf { it.isNotEmpty() },
                preparationItems = Labels.PREPARATION_ITEMS.filter { it in current.preparationItems },
                preparationDescription = current.preparationDescription.trim(),
                expectedAt = current.expectedAt,
                remark = current.remark.trim().takeIf { it.isNotEmpty() }
            )

            debugRepository.create(request).fold(
                onSuccess = { result ->
                    requestId = null
                    _state.update {
                        it.copy(
                            submitting = false,
                            createdOrderNo = result.orderNo,
                            message = "已保存为待准备，可继续确认准备并派发",
                            messageTone = Tone.SUCCESS
                        )
                    }
                },
                onFailure = { error ->
                    _state.update {
                        it.copy(
                            submitting = false,
                            message = error.message ?: "保存失败",
                            messageTone = Tone.DANGER
                        )
                    }
                }
            )
        }
    }

    /** 创建成功后清空表单，便于连续建单；requestId 一并作废。 */
    fun reset() {
        requestId = null
        _state.update {
            it.copy(
                machineId = null,
                productId = null,
                processId = null,
                programDescription = "",
                preparationItems = emptySet(),
                preparationDescription = "",
                expectedAt = null,
                remark = "",
                message = null,
                createdOrderNo = null
            )
        }
    }
}
