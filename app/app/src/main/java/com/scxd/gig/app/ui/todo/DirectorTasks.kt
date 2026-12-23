package com.scxd.gig.app.ui.todo

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.scxd.gig.app.data.model.WorkbenchOrderDto
import com.scxd.gig.app.data.model.PurchaseOrderDto
import com.scxd.gig.app.ui.common.NoticeBanner
import com.scxd.gig.app.ui.common.ListDateGroup
import com.scxd.gig.app.ui.common.dateGroups
import com.scxd.gig.app.ui.home.WorkbenchOrderCard
import com.scxd.gig.app.ui.purchase.PurchaseOrderCard
import com.scxd.gig.app.ui.debug.rememberOrderLocation
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.compose.material3.Scaffold
import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.data.model.DebugQueryBody
import com.scxd.gig.app.data.model.PageResult
import com.scxd.gig.app.data.model.PurchaseQueryBody
import com.scxd.gig.app.data.model.TodoDto
import com.scxd.gig.app.data.model.TodoQueryBody
import com.scxd.gig.app.core.constant.Labels
import com.scxd.gig.app.data.model.UserVo
import com.scxd.gig.app.data.repository.DebugRepository
import com.scxd.gig.app.data.repository.PurchaseRepository
import com.scxd.gig.app.data.repository.NotificationRepository
import com.scxd.gig.app.ui.common.EmptyBlock
import com.scxd.gig.app.ui.common.ErrorBlock
import com.scxd.gig.app.ui.common.GigTopBar
import com.scxd.gig.app.ui.common.LoadMoreFooter
import com.scxd.gig.app.ui.common.LoadingBlock
import com.scxd.gig.app.ui.common.PagedState
import com.scxd.gig.app.ui.common.failed
import com.scxd.gig.app.ui.common.loadingMore
import com.scxd.gig.app.ui.common.refreshing
import com.scxd.gig.app.ui.common.requestPage
import com.scxd.gig.app.ui.common.withPage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 三类卡片的日期基准取自各自来源，维修验收使用获授权的报修时间，协调和升级保留待办生成时间。 */
enum class DirectorTaskGroup(
    val label: String, val bizType: String, val permission: Long, val basis: String, val emptyHint: String
) {
    PREPARATION("待准备 / 现场反馈", "DEBUG", Perm.DEBUG_QUERY, "创建日期",
        "暂无待准备\n保存待准备或调试员现场反馈后会出现在这里。"),
    PURCHASE_APPROVAL("待审批采购", "PURCHASE", Perm.PURCHASE_QUERY, "申请日期",
        "暂无待审批采购\n维修员提交采购申请后会出现在这里。"),
    REPAIR_WORKFLOW("待确认维修 / 协调", "REPAIR", Perm.TODO_QUERY, "报修日或待办生成日",
        "暂无维修待办\n到场验收、交接和协作等任务会出现在这里。")
}

/** 从原列表保留卡片所需字段，避免逐单请求详情。 */
data class DirectorTaskRow(
    val number: String, val description: String?, val date: String?, val todoNo: String? = null,
    val preparation: WorkbenchOrderDto? = null, val workshopId: Long? = null, val purchase: PurchaseOrderDto? = null,
    val repairDateBasis: String? = null
)

/** 旧服务和升级任务没有报修时间，明确标注实际分组依据。 */
internal fun TodoDto.directorRepairTask(): DirectorTaskRow {
    val reported = repairDispatchedAt?.takeIf {
        type == "REPAIR_CONFIRM" && bizType == "REPAIR" && status == "PENDING" &&
            closedAt.isNullOrBlank() && TimeUtil.parse(it) != null
    }
    return DirectorTaskRow(requireNotNull(bizNo), Labels.todoType(type), reported ?: createdAt, todoNo,
        repairDateBasis = if (reported != null) "报修日期" else "待办生成日期")
}

/** 各分类独立刷新和分页，一类读取失败不阻断其他已授权分类。 */
class DirectorTasksViewModel(
    user: UserVo,
    private val debugRepository: DebugRepository,
    private val purchaseRepository: PurchaseRepository,
    private val notificationRepository: NotificationRepository
) : ViewModel() {
    val groups = DirectorTaskGroup.entries.filter { user.hasPermission(it.permission) }
    private val _state = MutableStateFlow<Map<DirectorTaskGroup, PagedState<DirectorTaskRow>>>(emptyMap())
    val state = _state.asStateFlow()

    // 每类按业务状态独立分页，刷新时丢弃该类旧请求的结果。
    private val generation = mutableMapOf<DirectorTaskGroup, Int>()

    fun refresh() = groups.forEach { load(it, 1) }

    fun loadMore(group: DirectorTaskGroup) {
        val list = _state.value[group] ?: return
        if (list.hasMore && !list.loading && !list.loadingMore) load(group, list.page + 1)
    }

    private fun load(group: DirectorTaskGroup, page: Int) {
        val version = generation.getOrDefault(group, 0) + 1
        generation[group] = version
        val previous = _state.value[group] ?: PagedState()
        _state.update { it + (group to if (page == 1) previous.refreshing() else previous.loadingMore()) }
        viewModelScope.launch {
            val result = previous.requestPage(page, PAGE_SIZE, preservePages = true) { number, size ->
                query(group, number, size)
            }
            if (generation[group] != version) return@launch
            val next = result.fold(
                onSuccess = { previous.withPage(it, page) },
                onFailure = { previous.failed(it.message ?: "加载失败", page) }
            )
            _state.update { it + (group to next) }
        }
    }

    private suspend fun query(group: DirectorTaskGroup, page: Int, size: Int): Result<PageResult<DirectorTaskRow>> {
        return when (group) {
            DirectorTaskGroup.PREPARATION ->
                debugRepository.query(DebugQueryBody(status = "PENDING_PREP"), page, size).mapCatching { result ->
                    result.asTasks { row ->
                        val number = requireNotNull(row.orderNo)
                        DirectorTaskRow(number, null, row.createdTime, workshopId = row.workshopId,
                            preparation = WorkbenchOrderDto(
                                type = "DEBUG", orderNo = number, status = row.status ?: "PENDING_PREP",
                                groupedAt = row.createdTime, machineCode = row.machineCode, machineName = row.machineName,
                                productModel = row.productModel, processName = row.processName,
                                assigneeSnapshot = row.assigneeSnapshot
                            ))
                    }
                }
            DirectorTaskGroup.PURCHASE_APPROVAL ->
                purchaseRepository.query(PurchaseQueryBody(status = "PENDING_APPROVAL", latestOnly = true), page, size)
                    .mapCatching { result ->
                        result.asTasks { row -> DirectorTaskRow(requireNotNull(row.purchaseNo), row.itemSummary, row.submittedAt, purchase = row) }
                    }
            DirectorTaskGroup.REPAIR_WORKFLOW ->
                notificationRepository.todos(TodoQueryBody(status = "PENDING", bizType = "REPAIR"), page, size)
                    .mapCatching { result ->
                        result.asTasks { row -> row.directorRepairTask() }
                    }
        }
    }

    private companion object {
        const val PAGE_SIZE = 20
    }
}

private fun <T> PageResult<T>.asTasks(transform: (T) -> DirectorTaskRow): PageResult<DirectorTaskRow> =
    PageResult(content.map(transform), totalElements, totalPages, number, size, first, last, numberOfElements, empty)

/** 主任待办默认展开今天，点击日期可独立切换对应分类。 */
@Composable
fun DirectorTasksScreen(
    viewModel: DirectorTasksViewModel,
    onOpen: (String, String) -> Unit,
    bottomBar: @Composable () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val location = rememberOrderLocation()
    var toggled by rememberSaveable { mutableStateOf(emptyList<String>()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }

    Scaffold(
        topBar = { GigTopBar(title = "待办审批", onRefresh = viewModel::refresh) },
        bottomBar = bottomBar
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = padding.calculateTopPadding() + 12.dp,
                bottom = padding.calculateBottomPadding() + 12.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                NoticeBanner("主任待办：调试准备与现场反馈、采购审批、维修协调与到场确认。采购由任一有权人员审批后，其他人只能查看结果。")
            }
            if (viewModel.groups.isEmpty()) item { EmptyBlock("当前账号没有可查看的待办分类") }
            viewModel.groups.forEach { group ->
                val groupState = state[group]
                item(key = group.name) {
                    val count = groupState?.takeIf { it.loaded && it.error == null }?.totalElements
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(group.label, style = MaterialTheme.typography.titleSmall)
                        val unit = if (group == DirectorTaskGroup.REPAIR_WORKFLOW) "项" else "单"
                        val basis = groupState?.items?.mapNotNull { it.repairDateBasis }?.distinct()?.singleOrNull() ?: group.basis
                        Text("按$basis" + (count?.let { " · $it $unit" } ?: ""),
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                when {
                    groupState == null || groupState.initialLoading -> item { LoadingBlock() }
                    groupState.error != null -> item { ErrorBlock(groupState.error, onRetry = viewModel::refresh) }
                    groupState.isEmpty -> item { EmptyBlock(group.emptyHint) }
                    else -> {
                        dateGroups(
                            groupState, toggled, { toggled = it },
                            group = { ListDateGroup(it.repairDateBasis ?: group.basis, TimeUtil.parse(it.date)?.toLocalDate()?.toString()) },
                            unit = if (group == DirectorTaskGroup.REPAIR_WORKFLOW) "项" else "单",
                            key = { "${group.name}-${it.todoNo ?: it.number}" }
                        ) { row ->
                            val open = { onOpen(group.bizType, row.number) }
                            when {
                                row.preparation != null -> WorkbenchOrderCard(row.preparation, location.workshopLabel(row.workshopId), open)
                                row.purchase != null -> PurchaseOrderCard(row.purchase, open)
                                else -> TaskRow(row.description ?: "维修待办",
                                    "${row.number} · ${row.repairDateBasis} ${TimeUtil.display(row.date)}", open)
                            }
                        }
                        item {
                            LoadMoreFooter(
                                hasMore = groupState.hasMore,
                                loading = groupState.loadingMore,
                                error = groupState.loadMoreError,
                                onLoadMore = { viewModel.loadMore(group) },
                                onRetry = { viewModel.loadMore(group) }
                            )
                        }
                    }
                }
            }
        }
    }
}
