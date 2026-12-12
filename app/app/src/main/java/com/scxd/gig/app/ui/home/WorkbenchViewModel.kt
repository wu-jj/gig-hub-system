package com.scxd.gig.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scxd.gig.app.core.constant.Labels
import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.data.model.UserAccountDto
import com.scxd.gig.app.data.model.UserVo
import com.scxd.gig.app.data.model.WorkbenchFilters
import com.scxd.gig.app.data.model.WorkbenchGroupsDto
import com.scxd.gig.app.data.model.WorkbenchOrderDto
import com.scxd.gig.app.data.repository.CatalogRepository
import com.scxd.gig.app.data.repository.WorkbenchRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/** 主任工作台的工单类型筛选，全部合并本车间调试单与维修单。 */
enum class WorkbenchOrderType(val label: String) {
    ALL("全部"), DEBUG("调试单"), REPAIR("维修单");

    fun supports(status: WorkbenchStatus): Boolean =
        this == ALL || status.types.contains(this)
}

/** 状态名与服务端一致，并注明每个状态适用的工单类型。 */
enum class WorkbenchStatus(vararg val types: WorkbenchOrderType) {
    PENDING_PREP(WorkbenchOrderType.DEBUG),
    WAIT_ACCEPT(WorkbenchOrderType.DEBUG, WorkbenchOrderType.REPAIR),
    DEBUGGING(WorkbenchOrderType.DEBUG),
    WAIT_INSPECT(WorkbenchOrderType.DEBUG),
    ACCEPTED(WorkbenchOrderType.REPAIR),
    WAIT_COORDINATION(WorkbenchOrderType.REPAIR),
    WAIT_HANDOVER(WorkbenchOrderType.REPAIR),
    REPAIRING(WorkbenchOrderType.REPAIR),
    PURCHASING(WorkbenchOrderType.REPAIR),
    WAIT_CONFIRM(WorkbenchOrderType.REPAIR),
    REWORKING(WorkbenchOrderType.DEBUG, WorkbenchOrderType.REPAIR),
    QUALIFIED(WorkbenchOrderType.DEBUG),
    SUCCESS(WorkbenchOrderType.REPAIR),
    VOIDED(WorkbenchOrderType.DEBUG, WorkbenchOrderType.REPAIR);

    val label: String get() = Labels.stateLabel(name)
}

/** 保留主任筛选和日期组展开选择，返回工单页后重新读取当前筛选的数据。 */
class WorkbenchViewModel(
    private val user: UserVo,
    private val repository: WorkbenchRepository,
    private val catalog: CatalogRepository,
    private val candidateLoaders: List<suspend () -> Result<List<UserAccountDto>>> = emptyList()
) : ViewModel() {

    /** 日期组已读取的工单、续查游标与独立加载状态。 */
    data class DatePage(
        val items: List<WorkbenchOrderDto> = emptyList(),
        val cursor: String? = null,
        val loading: Boolean = false,
        val error: String? = null,
        val loaded: Boolean = false,
        val retryReload: Boolean = false
    )

    /** 工作台筛选、车间指标、日期展开选择和每组的分页内容。 */
    data class UiState(
        val type: WorkbenchOrderType = WorkbenchOrderType.ALL,
        val status: WorkbenchStatus? = null,
        val summary: WorkbenchGroupsDto? = null,
        val filters: WorkbenchFilters = WorkbenchFilters(),
        val activeCount: Long = 0,
        val people: List<UserAccountDto> = emptyList(),
        val peopleError: String? = null,
        val prepCount: Long = 0,
        val waitAcceptCount: Long? = null,
        val waitInspectCount: Long? = null,
        val groupsLoading: Boolean = true,
        val groupsError: String? = null,
        val today: String = workshopDate(),
        val expansion: Map<String, Boolean> = emptyMap(),
        val datePages: Map<String, DatePage> = emptyMap(),
        val factoryName: String? = null,
        val workshopName: String? = null
    ) {
        fun isExpanded(date: String): Boolean = expansion[date] ?: (date == today)
    }

    private val _state = MutableStateFlow(UiState())
    val state = _state.asStateFlow()

    /** 每次换筛选或刷新后，旧请求不得覆盖处于新筛选中的日期和翻页结果。 */
    private var queryGeneration = 0

    init {
        loadOrganization()
    }

    /** 刷新当前筛选条件及已展开的日期组，保留用户的展开选择。 */
    fun refresh() {
        loadGroups()
    }

    /** 在其他底栏页只同步角标，避免后台重读工作台每个已展开日期的工单。 */
    fun refreshCounts() {
        loadGroups(countsOnly = true)
    }

    fun loadPeople() {
        viewModelScope.launch {
            val results = candidateLoaders.map { it() }
            val candidates = results.flatMap { it.getOrDefault(emptyList()) }
                .filter { it.id != null }.distinctBy { it.id }.sortedBy { it.displayLabel }
            _state.update {
                it.copy(people = candidates, peopleError = results.firstNotNullOfOrNull { result ->
                    result.exceptionOrNull()?.message
                })
            }
        }
    }

    fun setFilters(filters: WorkbenchFilters) {
        if (_state.value.filters == filters) return
        _state.update {
            val type = when {
                filters.debugOnly() -> WorkbenchOrderType.DEBUG
                filters.repairOnly() -> WorkbenchOrderType.REPAIR
                else -> it.type
            }
            it.copy(type = type, status = it.status?.takeIf(type::supports), filters = filters, summary = null)
        }
        loadGroups()
    }

    fun selectType(type: WorkbenchOrderType) {
        val state = _state.value
        if (state.type == type) return
        _state.update {
            it.copy(
                type = type,
                status = it.status?.takeIf(type::supports),
                filters = when (type) {
                    WorkbenchOrderType.REPAIR -> it.filters.withoutDebugFilters()
                    WorkbenchOrderType.DEBUG -> it.filters.copy(faultType = null)
                    WorkbenchOrderType.ALL -> it.filters.withoutDebugFilters().copy(faultType = null)
                },
                summary = null
            )
        }
        loadGroups()
    }

    fun selectStatus(status: WorkbenchStatus?) {
        val state = _state.value
        if (state.status == status || (status != null && !state.type.supports(status))) return
        _state.update { it.copy(status = status, summary = null) }
        loadGroups()
    }

    fun filterAllByStatus(status: WorkbenchStatus) {
        val state = _state.value
        if (state.type == WorkbenchOrderType.ALL && state.status == status && state.filters == WorkbenchFilters()) return
        _state.update {
            it.copy(type = WorkbenchOrderType.ALL, status = status, filters = WorkbenchFilters(), summary = null)
        }
        loadGroups()
    }

    fun toggleDate(date: String) {
        val expanding = !_state.value.isExpanded(date)
        _state.update { it.copy(expansion = it.expansion + (date to expanding)) }
        if (expanding && _state.value.datePages[date]?.loaded != true) {
            loadDate(date)
        }
    }

    /** 读取指定日期的下一页。以业务类型和单号为键，合并时去除跨页重复工单。 */
    fun loadDate(date: String, reload: Boolean = false) {
        val state = _state.value
        if (state.groupsLoading || state.summary?.groups?.none { it.date == date } != false) return
        val existing = state.datePages[date] ?: DatePage()
        val replace = reload || existing.retryReload
        if (existing.loading || (!replace && existing.loaded && existing.cursor == null)) return
        val generation = queryGeneration
        _state.update {
            it.copy(datePages = it.datePages + (date to existing.copy(loading = true, error = null)))
        }
        viewModelScope.launch {
            // 同一筛选下刷新时保留原列表，按新游标重读至原有条数后一次替换。
            val rows = if (replace) mutableListOf() else existing.items.toMutableList()
            var cursor = if (replace) null else existing.cursor
            do {
                val result = repository.orders(date, state.type.name, state.status?.name, cursor, state.filters)
                if (generation != queryGeneration) return@launch
                val page = result.getOrElse { error ->
                    val failed = existing.copy(loading = false, error = error.message ?: "读取工单失败", retryReload = replace)
                    _state.update { it.copy(datePages = it.datePages + (date to failed)) }
                    return@launch
                }
                rows.addAll(page.items)
                cursor = page.nextCursor
            } while (cursor != null && rows.size < existing.items.size && page.items.isNotEmpty())
            val next = DatePage(
                items = rows.distinctBy { it.type to it.orderNo },
                cursor = cursor,
                loaded = true
            )
            _state.update { it.copy(datePages = it.datePages + (date to next)) }
        }
    }

    /** 更新日期总数并重置该筛选下的分页游标，按当前展开状态重新加载工单。 */
    private fun loadGroups(countsOnly: Boolean = false) {
        val generation = ++queryGeneration
        _state.update {
            val pages = if (it.summary == null) emptyMap() else it.datePages.mapValues { (_, page) ->
                page.copy(loading = false)
            }
            it.copy(groupsLoading = true, groupsError = null, today = workshopDate(), datePages = pages)
        }
        val state = _state.value
        viewModelScope.launch {
            val result = repository.groups(state.type.name, state.status?.name, state.filters)
            if (generation != queryGeneration) return@launch
            if (countsOnly) {
                val summary = result.getOrNull()
                _state.update {
                    it.copy(
                        groupsLoading = false,
                        activeCount = summary?.activeCount ?: it.activeCount,
                        prepCount = summary?.prepCount ?: it.prepCount
                    )
                }
                return@launch
            }
            result.fold(
                onSuccess = { summary ->
                    val dates = summary.groups.mapTo(mutableSetOf()) { it.date }
                    _state.update { current ->
                        current.copy(
                            datePages = current.datePages.filterKeys { it in dates && current.isExpanded(it) },
                            summary = summary.copy(groups = summary.groups.sortedByDescending { group -> group.date }),
                            activeCount = summary.activeCount,
                            prepCount = summary.prepCount,
                            waitAcceptCount = summary.waitAcceptCount,
                            waitInspectCount = summary.waitInspectCount,
                            groupsLoading = false
                        )
                    }
                    val updated = _state.value
                    summary.groups.forEach { group ->
                        if (updated.isExpanded(group.date)) loadDate(group.date, reload = true)
                    }
                },
                onFailure = { error ->
                    _state.update { it.copy(groupsLoading = false, groupsError = error.message ?: "读取日期分组失败") }
                }
            )
        }
    }

    private fun loadOrganization() {
        val factoryId = user.factoryId ?: return
        if (user.hasPermission(Perm.FACTORY_QUERY)) {
            viewModelScope.launch {
                catalog.factories().onSuccess { factories ->
                    _state.update { it.copy(factoryName = factories.firstOrNull { factory -> factory.id == factoryId }?.name) }
                }
            }
        }
        if (user.workshopId != null && user.hasPermission(Perm.WORKSHOP_QUERY)) {
            viewModelScope.launch {
                catalog.workshops(factoryId).onSuccess { workshops ->
                    _state.update {
                        it.copy(workshopName = workshops.firstOrNull { workshop -> workshop.id == user.workshopId }?.name)
                    }
                }
            }
        }
    }
}

private fun workshopDate(): String = LocalDate.now(ZoneId.of("Asia/Shanghai")).toString()
