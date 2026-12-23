package com.scxd.gig.app.ui.repair

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.constant.Roles
import com.scxd.gig.app.core.session.SessionStore
import com.scxd.gig.app.core.util.PendingRequestIds
import com.scxd.gig.app.data.model.FaultTypeDto
import com.scxd.gig.app.data.model.FixtureAssetDto
import com.scxd.gig.app.data.model.MachineDto
import com.scxd.gig.app.data.model.RepairCreateRequest
import com.scxd.gig.app.data.model.RepairShiftDto
import com.scxd.gig.app.data.model.UserAccountDto
import com.scxd.gig.app.data.model.UserVo
import com.scxd.gig.app.data.repository.CatalogRepository
import com.scxd.gig.app.data.repository.RepairRepository
import com.scxd.gig.app.ui.common.Tone
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 报修时只展示当前工厂、本车间已启用的维修员。提交时由后端复核最新人员状态。 */
internal fun List<UserAccountDto>.repairCandidates(user: UserVo): List<UserAccountDto> = filter {
    it.id != null && it.enabled == true && Roles.REPAIRER in it.roles &&
        user.factoryId != null && it.factoryId == user.factoryId &&
        user.workshopId != null && it.workshopId == user.workshopId
}

/**
 * 报修派工。
 *
 * 设备报修选机台；检具报修选检具并确认工位——工位是检具到岗照的水印内容，
 * 台账没有工位时必须手填，否则服务端会拒绝。
 */
class RepairCreateViewModel(
    private val repairRepository: RepairRepository,
    private val catalogRepository: CatalogRepository,
    private val sessionStore: SessionStore
) : ViewModel() {

    data class UiState(
        val loading: Boolean = true,
        val error: String? = null,
        val machines: List<MachineDto> = emptyList(),
        val fixtures: List<FixtureAssetDto> = emptyList(),
        val faultTypes: List<FaultTypeDto> = emptyList(),
        val candidates: List<UserAccountDto> = emptyList(),
        val candidatesLoading: Boolean = false,
        val candidatesError: String? = null,
        val candidatesLoaded: Boolean = false,
        val objectType: String = OBJECT_EQUIPMENT,
        val machineId: Long? = null,
        val fixtureAssetId: Long? = null,
        val objectName: String = "",
        val objectCode: String = "",
        val station: String = "",
        val faultDescription: String = "",
        val faultType: String? = null,
        val urgency: String = "NORMAL",
        val expectedAt: String? = null,
        val remark: String = "",
        val assignType: String = "DESIGNATED",
        val assigneeId: Long? = null,
        val schedule: RepairShiftDto? = null,
        val relatedRepairNo: String = "",
        val submitting: Boolean = false,
        val message: String? = null,
        val messageTone: Tone = Tone.INFO,
        val createdRepairNo: String? = null
    ) {
        val isFixture: Boolean get() = objectType == OBJECT_FIXTURE

        val canSubmit: Boolean
            get() = !loading && error == null && !submitting && createdRepairNo == null && faultDescription.isNotBlank() &&
                (if (isFixture) {
                    fixtureAssetId != null && station.trim().isNotEmpty()
                } else {
                    machineId != null
                }) &&
                when (assignType) {
                    "DESIGNATED" -> assigneeId != null && candidates.any { it.id == assigneeId }
                    "RANDOM" -> schedule == null && (!candidatesLoaded || candidates.isNotEmpty())
                    else -> false
                }
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    /** 同一意图重试复用同一个 requestId，成功后作废。 */
    private val pending = PendingRequestIds<RepairCreateRequest>()

    init {
        loadCatalog()
    }

    private fun loadCatalog() {
        val workshopId = sessionStore.user?.workshopId
        if (workshopId == null) {
            _state.update {
                it.copy(loading = false, error = "当前账号未绑定车间，无法选择报修对象")
            }
            return
        }

        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }

            val machines = catalogRepository.machines(workshopId)
            val fixtures = catalogRepository.fixtures(workshopId)
            val faultTypes = catalogRepository.faultTypes()

            val failure = machines.exceptionOrNull()
                ?: fixtures.exceptionOrNull()
                ?: faultTypes.exceptionOrNull()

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
                    fixtures = fixtures.getOrDefault(emptyList()),
                    faultTypes = faultTypes.getOrDefault(emptyList())
                )
            }
        }
    }

    fun retryLoad() = loadCatalog()

    /** 指定派工需要候选人员；随机派工不取候选。 */
    fun loadCandidates() {
        val user = sessionStore.user
        if (user?.hasPermission(Perm.REPAIR_CANDIDATES) != true) {
            _state.update { it.copy(candidates = emptyList(), candidatesError = "当前账号无权查询维修员") }
            return
        }
        if (_state.value.candidatesLoading || _state.value.candidates.isNotEmpty()) return

        // 弹窗随点击立即打开。请求返回前不能把初始空列表解释为车间无人可派。
        _state.update { it.copy(candidatesLoading = true, candidatesError = null, candidatesLoaded = false) }
        viewModelScope.launch {
            val result = repairRepository.candidates()
            if (sessionStore.user?.userId != user.userId) return@launch
            _state.update {
                it.copy(
                    candidatesLoading = false,
                    candidatesLoaded = result.isSuccess,
                    candidates = result.getOrDefault(emptyList()).repairCandidates(user),
                    candidatesError = result.exceptionOrNull()?.let { error ->
                        error.message?.takeIf(String::isNotBlank) ?: "维修员加载失败"
                    }
                )
            }
        }
    }

    fun onObjectTypeChange(objectType: String) = _state.update {
        // 换对象类型后原选择不再适用，整体清空，避免提交一个类型与对象不匹配的组合。
        it.copy(
            objectType = objectType,
            machineId = null,
            fixtureAssetId = null,
            objectName = "",
            objectCode = "",
            station = ""
        )
    }

    fun onMachineChange(id: Long?) = _state.update { it.copy(machineId = id) }

    /** 选中检具后带出台账里的名称、编号与工位，用户可以改。 */
    fun onFixtureChange(id: Long?) = _state.update { current ->
        val fixture = current.fixtures.firstOrNull { it.id == id }
        current.copy(
            fixtureAssetId = id,
            objectName = fixture?.name.orEmpty(),
            objectCode = fixture?.code.orEmpty(),
            station = fixture?.station.orEmpty()
        )
    }

    fun onObjectNameChange(value: String) = _state.update { it.copy(objectName = value) }

    fun onObjectCodeChange(value: String) = _state.update { it.copy(objectCode = value) }

    fun onStationChange(value: String) = _state.update { it.copy(station = value) }

    fun onFaultDescriptionChange(value: String) =
        _state.update { it.copy(faultDescription = value) }

    fun onFaultTypeChange(code: String?) = _state.update { it.copy(faultType = code) }

    fun onUrgencyChange(urgency: String) = _state.update { it.copy(urgency = urgency) }

    fun onExpectedAtChange(value: String?) = _state.update { it.copy(expectedAt = value) }

    fun onRemarkChange(value: String) = _state.update { it.copy(remark = value) }

    fun onAssignTypeChange(assignType: String) = _state.update {
        it.copy(assignType = assignType, assigneeId = null, schedule = null)
    }

    fun onAssigneeChange(id: Long?) = _state.update { it.copy(assigneeId = id, schedule = null) }

    val scheduleWorkshopId = sessionStore.user?.takeIf { it.hasPermission(Perm.WORKFLOW_SCHEDULE_QUERY) }?.workshopId

    suspend fun shifts(workshopId: Long, employeeId: Long) =
        repairRepository.dispatchShifts(workshopId, employeeId)

    fun onScheduleChange(schedule: RepairShiftDto?) = _state.update { it.copy(schedule = schedule) }

    fun onRelatedRepairChange(value: String) = _state.update { it.copy(relatedRepairNo = value) }

    fun submit() {
        val current = _state.value
        if (!current.canSubmit) return

        _state.update { it.copy(submitting = true, message = null) }
        viewModelScope.launch {
            val request = RepairCreateRequest(
                requestId = "",
                objectType = current.objectType,
                machineId = if (current.isFixture) null else current.machineId,
                fixtureAssetId = if (current.isFixture) current.fixtureAssetId else null,
                objectName = current.objectName.trim().takeIf { it.isNotEmpty() },
                objectCode = current.objectCode.trim().takeIf { it.isNotEmpty() },
                station = current.station.trim().takeIf { it.isNotEmpty() },
                faultDescription = current.faultDescription.trim(),
                faultType = current.faultType,
                urgency = current.urgency,
                expectedAt = current.expectedAt,
                remark = current.remark.trim().takeIf { it.isNotEmpty() },
                assignType = current.assignType,
                assigneeId = if (current.assignType == "DESIGNATED") current.assigneeId else null,
                scheduleId = current.schedule?.id,
                relatedRepairNo = current.relatedRepairNo.trim().ifEmpty { null }
            )

            repairRepository.create(request.copy(requestId = pending.forCommand(request))).fold(
                onSuccess = { result ->
                    pending.clear()
                    _state.update {
                        it.copy(
                            submitting = false,
                            createdRepairNo = result.repairNo,
                            message = "报修已派工，等待维修员接单",
                            messageTone = Tone.SUCCESS
                        )
                    }
                },
                onFailure = { error ->
                    _state.update {
                        it.copy(
                            submitting = false,
                            message = error.message ?: "报修失败",
                            messageTone = Tone.DANGER
                        )
                    }
                }
            )
        }
    }

    /** 创建成功后清空表单，便于连续报修；requestId 一并作废。 */
    fun reset() {
        pending.clear()
        _state.update {
            it.copy(
                machineId = null,
                fixtureAssetId = null,
                objectName = "",
                objectCode = "",
                station = "",
                faultDescription = "",
                faultType = null,
                urgency = "NORMAL",
                expectedAt = null,
                remark = "",
                assignType = "DESIGNATED",
                assigneeId = null,
                schedule = null,
                relatedRepairNo = "",
                message = null,
                createdRepairNo = null
            )
        }
    }

    companion object {
        const val OBJECT_EQUIPMENT = "EQUIPMENT"
        const val OBJECT_FIXTURE = "FIXTURE"
    }
}
