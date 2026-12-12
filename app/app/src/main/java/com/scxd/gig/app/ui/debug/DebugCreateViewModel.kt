package com.scxd.gig.app.ui.debug

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.constant.Roles
import com.scxd.gig.app.core.session.SessionStore
import com.scxd.gig.app.core.util.Ids
import com.scxd.gig.app.data.model.DebugCreateRequest
import com.scxd.gig.app.data.model.DebugDispatchRequest
import com.scxd.gig.app.data.model.MachineDto
import com.scxd.gig.app.data.model.ProcessDto
import com.scxd.gig.app.data.model.ProductDto
import com.scxd.gig.app.data.model.UserAccountDto
import com.scxd.gig.app.data.repository.CatalogRepository
import com.scxd.gig.app.data.repository.DebugRepository
import com.scxd.gig.app.ui.common.Tone
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 页面用简短名称，保存缺项时沿用已有调试接口的准备项名称。 */
enum class DebugPreparationItem(val label: String, val missingItem: String = label) {
    MACHINE_CLEANED("机台清扫"),
    MACHINE_READY("机台可作业", "机台可作业条件"),
    TOOLS("刀具"),
    FIXTURES("夹具"),
    OTHER("其他物品", "其他调试物品")
}

enum class DebugDispatchMode(val label: String) {
    DESIGNATED("指定调试员"), RANDOM("随机派单")
}

/** 根据五项准备结果，保存待准备或一次性创建并派发。 */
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
        val readyItems: Set<DebugPreparationItem> = emptySet(),
        val preparationDescription: String = "",
        val canDispatch: Boolean = false,
        val canQueryCandidates: Boolean = false,
        val dispatchMode: DebugDispatchMode = DebugDispatchMode.DESIGNATED,
        val assigneeId: Long? = null,
        val candidates: List<UserAccountDto> = emptyList(),
        val loadingCandidates: Boolean = false,
        val candidatesLoaded: Boolean = false,
        val candidatesError: String? = null,
        val expectedAt: String? = null,
        val remark: String = "",
        val submitting: Boolean = false,
        val message: String? = null,
        val messageTone: Tone = Tone.INFO,
        val createdOrderNo: String? = null
    ) {
        /** 直接派发要求产品与工序已关联，待准备表单沿用原有候选规则。 */
        val availableProcesses: List<ProcessDto>
            get() {
                val linkedIds = products.firstOrNull { it.id == productId }?.processIds.orEmpty()
                if (!allReady && linkedIds.isEmpty()) return processes
                return processes.filter { it.id in linkedIds }
            }

        val missingItems: List<String>
            get() = DebugPreparationItem.entries.filterNot { it in readyItems }.map { it.missingItem }

        val allReady: Boolean
            get() = readyItems.size == DebugPreparationItem.entries.size

        val canSubmit: Boolean
            get() {
                if (loading || submitting || createdOrderNo != null || machineId == null ||
                    productId == null || processId == null
                ) return false

                if (!allReady) return preparationDescription.isNotBlank()
                if (!canDispatch || availableProcesses.none { it.id == processId }) {
                    return false
                }
                return when (dispatchMode) {
                    DebugDispatchMode.DESIGNATED -> candidates.any { it.id == assigneeId && assigneeId != null }
                    DebugDispatchMode.RANDOM -> !candidatesLoaded || candidates.isNotEmpty()
                }
            }
    }

    private fun initialState() = UiState(
        canDispatch = sessionStore.user?.hasPermission(Perm.DEBUG_PUBLISH) == true,
        canQueryCandidates = sessionStore.user?.hasPermission(Perm.DEBUG_CANDIDATES) == true
    )

    private val _state = MutableStateFlow(initialState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    /** 同样的提交内容重试时沿用原 requestId。字段修改后视为一次新的业务请求。 */
    private var pendingRequest: Pair<Any, String>? = null

    init {
        loadCatalog()
    }

    private fun loadCatalog() {
        val workshopId = sessionStore.user?.workshopId
        if (workshopId == null) {
            _state.update { it.copy(loading = false, error = "当前账号未绑定车间，无法选择机台") }
            return
        }

        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            val machines = catalogRepository.machines(workshopId)
            val products = catalogRepository.products()
            val processes = catalogRepository.processes()
            val failure = machines.exceptionOrNull() ?: products.exceptionOrNull() ?: processes.exceptionOrNull()

            if (failure != null) {
                _state.update { it.copy(loading = false, error = failure.message ?: "基础资料加载失败") }
                return@launch
            }

            _state.update {
                it.copy(
                    loading = false,
                    machines = machines.getOrThrow(),
                    products = products.getOrThrow(),
                    processes = processes.getOrThrow()
                )
            }
        }
    }

    fun retryLoad() = loadCatalog()

    fun loadCandidates() {
        val user = sessionStore.user ?: return
        val current = _state.value
        if (!current.canQueryCandidates || current.loadingCandidates) return
        _state.update { it.copy(loadingCandidates = true, candidatesError = null) }
        viewModelScope.launch {
            debugRepository.candidates().fold(
                onSuccess = { accounts ->
                    val candidates = accounts.filter {
                        it.id != null && it.enabled == true && it.factoryId == user.factoryId &&
                            it.workshopId == user.workshopId && Roles.DEBUGGER in it.roles
                    }
                    _state.update { it.copy(loadingCandidates = false, candidatesLoaded = true, candidates = candidates) }
                },
                onFailure = { error ->
                    _state.update {
                        it.copy(loadingCandidates = false, candidatesError = error.message ?: "读取候选调试员失败")
                    }
                }
            )
        }
    }

    fun onMachineChange(id: Long?) = _state.update { it.copy(machineId = id) }

    fun onProductChange(id: Long?) = _state.update {
        // 产品变化后重新选工序，避免带上与新产品无关的旧工序。
        it.copy(productId = id, processId = null)
    }

    fun onProcessChange(id: Long?) = _state.update { it.copy(processId = id) }

    fun onProgramDescriptionChange(value: String) =
        _state.update { it.copy(programDescription = value) }

    fun onPreparationChange(item: DebugPreparationItem, ready: Boolean) {
        _state.update {
            val next = it.copy(readyItems = if (ready) it.readyItems + item else it.readyItems - item)
            if (next.allReady && next.availableProcesses.none { process -> process.id == next.processId }) {
                next.copy(processId = null)
            } else {
                next
            }
        }
        val current = _state.value
        if (current.allReady && current.canDispatch && !current.candidatesLoaded && current.candidatesError == null) {
            loadCandidates()
        }
    }

    fun onPreparationDescriptionChange(value: String) =
        _state.update { it.copy(preparationDescription = value) }

    fun onDispatchModeChange(mode: DebugDispatchMode) = _state.update { it.copy(dispatchMode = mode) }

    fun onAssigneeChange(id: Long?) = _state.update { it.copy(assigneeId = id) }

    fun onExpectedAtChange(value: String?) = _state.update { it.copy(expectedAt = value) }

    fun onRemarkChange(value: String) = _state.update { it.copy(remark = value) }

    fun submit() {
        val current = _state.value
        if (!current.canSubmit) return
        val machineId = current.machineId ?: return
        val productId = current.productId ?: return
        val processId = current.processId ?: return
        val preparationDescription = current.preparationDescription.trim()
        val programDescription = current.programDescription.trim().ifBlank { null }
        val remark = current.remark.trim().ifBlank { null }
        _state.update { it.copy(submitting = true, message = null) }

        viewModelScope.launch {
            val response = if (current.allReady) {
                val mode = current.dispatchMode
                val request = DebugDispatchRequest(
                    requestId = "",
                    machineId = machineId,
                    productId = productId,
                    processId = processId,
                    programDescription = programDescription,
                    expectedAt = current.expectedAt,
                    remark = remark,
                    machineCleaned = DebugPreparationItem.MACHINE_CLEANED in current.readyItems,
                    machineReady = DebugPreparationItem.MACHINE_READY in current.readyItems,
                    toolsReady = DebugPreparationItem.TOOLS in current.readyItems,
                    fixturesReady = DebugPreparationItem.FIXTURES in current.readyItems,
                    otherItemsReady = DebugPreparationItem.OTHER in current.readyItems,
                    assignType = mode.name,
                    assigneeId = current.assigneeId.takeIf { mode == DebugDispatchMode.DESIGNATED }
                )
                debugRepository.dispatch(request.copy(requestId = requestIdFor(request)))
            } else {
                val request = DebugCreateRequest(
                    requestId = "",
                    machineId = machineId,
                    productId = productId,
                    processId = processId,
                    programDescription = programDescription,
                    preparationItems = current.missingItems,
                    preparationDescription = preparationDescription,
                    expectedAt = current.expectedAt,
                    remark = remark
                )
                debugRepository.create(request.copy(requestId = requestIdFor(request)))
            }

            response.fold(
                onSuccess = { result ->
                    val orderNo = result.orderNo
                    if (orderNo.isNullOrBlank()) {
                        submissionFailed("服务端未返回单号，请重试查看提交结果")
                    } else {
                        pendingRequest = null
                        _state.update {
                            it.copy(
                                submitting = false,
                                createdOrderNo = orderNo,
                                message = if (current.allReady) "已派发调试单，等待调试员接单" else "已保存调试单，等待准备",
                                messageTone = Tone.SUCCESS
                            )
                        }
                    }
                },
                onFailure = { error -> submissionFailed(error.message ?: "提交失败") }
            )
        }
    }

    private fun requestIdFor(request: Any): String {
        val previous = pendingRequest
        if (previous?.first == request) return previous.second
        return Ids.requestId().also { pendingRequest = request to it }
    }

    private fun submissionFailed(message: String) {
        _state.update { it.copy(submitting = false, message = message, messageTone = Tone.DANGER) }
    }

    /** 新表单沿用已加载的基础资料，重新确认本次工单的准备和派单选择。 */
    fun reset() {
        pendingRequest = null
        _state.update {
            initialState().copy(
                loading = false,
                machines = it.machines,
                products = it.products,
                processes = it.processes
            )
        }
    }
}
