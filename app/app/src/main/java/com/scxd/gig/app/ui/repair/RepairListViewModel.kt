package com.scxd.gig.app.ui.repair

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scxd.gig.app.core.constant.Roles
import com.scxd.gig.app.core.session.SessionStore
import com.scxd.gig.app.data.model.RepairOrderDto
import com.scxd.gig.app.data.model.RepairQueryBody
import com.scxd.gig.app.data.repository.RepairRepository
import com.scxd.gig.app.ui.common.PagedState
import com.scxd.gig.app.ui.common.WorkerOrderListMode
import com.scxd.gig.app.ui.common.failed
import com.scxd.gig.app.ui.common.loadingMore
import com.scxd.gig.app.ui.common.refreshing
import com.scxd.gig.app.ui.common.requestPage
import com.scxd.gig.app.ui.common.withPage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 维修单列表。
 *
 * 默认只看自己名下的单；主任与主管要看全车间时把"只看我的"关掉。
 * 维修员即使关掉也只会看到自己的单——服务端会按角色强制收敛范围。
 */
class RepairListViewModel(
    private val repository: RepairRepository,
    sessionStore: SessionStore,
    private val mode: WorkerOrderListMode = WorkerOrderListMode.GENERAL
) : ViewModel() {

    data class UiState(
        val list: PagedState<RepairOrderDto> = PagedState(),
        val status: String? = null,
        val keyword: String = "",
        val mineOnly: Boolean = true
    )

    // 管理人员默认查看服务端授权内的工单，现场人员默认关注自己的任务。
    private val _state = MutableStateFlow(
        UiState(
            status = mode.initialStatus,
            mineOnly = mode != WorkerOrderListMode.GENERAL || sessionStore.user?.hasRole(Roles.REPAIRER) == true
        )
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    val currentUserId = sessionStore.user?.userId

    private var generation = 0
    private var appliedKeyword: String? = null

    fun onStatusChange(status: String?) {
        if (!mode.allowsStatus(status)) return
        _state.update { it.copy(status = status) }
        load(1)
    }

    fun onKeywordChange(keyword: String) {
        _state.update { it.copy(keyword = keyword) }
    }

    fun onMineOnlyChange(mineOnly: Boolean) {
        if (mode != WorkerOrderListMode.GENERAL) return
        _state.update { it.copy(mineOnly = mineOnly) }
        load(1)
    }

    fun refresh() {
        load(1)
    }

    /** 出栈前让在途查询失效，避免慢响应在转场中把旧派次放回列表。 */
    internal fun removeHandedOver(repairNo: String) {
        generation++
        _state.update { it.withoutHandedOver(repairNo) }
    }

    /** 恢复时按保存的单号再核对一次，再按已提交的筛选重查。 */
    internal fun onResume(handedOver: String?) {
        if (handedOver != null) _state.update { it.withoutHandedOver(handedOver) }
        val preserve = handedOver != null || mode == WorkerOrderListMode.INBOX
        load(1, preservePages = preserve && _state.value.list.loaded)
    }

    /** 前台接单提醒沿用上次已提交的条件，不能把正在输入的关键词提前提交。 */
    fun refreshInbox() {
        if (mode == WorkerOrderListMode.INBOX) load(1, preservePages = true)
    }

    fun loadMore() {
        val list = _state.value.list
        if (!list.hasMore || list.loading || list.loadingMore) return
        load(list.page + 1)
    }

    private fun load(page: Int, preservePages: Boolean = false) {
        val current = _state.value
        if (page > 1 && (current.list.loading || current.list.loadingMore)) return
        val request = ++generation
        if (page == 1 && !preservePages) appliedKeyword = current.keyword.trim().takeIf(String::isNotEmpty)
        val keyword = appliedKeyword
        _state.update {
            it.copy(list = if (page <= 1) it.list.refreshing() else it.list.loadingMore())
        }

        viewModelScope.launch {
            val body = repairQuery(mode, current.mineOnly, current.status, keyword)
            val response = current.list.requestPage(page, PAGE_SIZE, preservePages) { number, size ->
                repository.query(body, number, size)
            }
            if (request != generation) return@launch
            response
                .onSuccess { result ->
                    _state.update { it.copy(list = it.list.withPage(result, page)) }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(list = it.list.failed(error.message ?: "加载失败", page))
                    }
                }
        }
    }

    private companion object {
        const val PAGE_SIZE = 20
    }
}

/** 转场时旧卡片的点击回调可能尚未销毁，以当前列表为准。 */
internal fun RepairListViewModel.UiState.canOpenRepair(repairNo: String) =
    list.items.any { it.repairNo == repairNo }

/** 仅移除本次交接前的缓存，重新派回本人或兼岗可查的单据由服务端列表重新给出。 */
internal fun RepairListViewModel.UiState.withoutHandedOver(repairNo: String): RepairListViewModel.UiState {
    val retained = list.items.filterNot { it.repairNo == repairNo }
    if (retained.size == list.items.size) return this
    return copy(list = list.copy(items = retained, totalElements = (list.totalElements - 1).coerceAtLeast(0)))
}

/** 待接协作可发生在维修中等任意阶段，不能再用主单状态或主修编号限制协作人。 */
internal fun repairQuery(mode: WorkerOrderListMode, mineOnly: Boolean, status: String?, keyword: String?) =
    RepairQueryBody(
        status = status.takeUnless { mode == WorkerOrderListMode.INBOX },
        keyword = keyword,
        personalScope = mode.name.takeIf { mineOnly || mode != WorkerOrderListMode.GENERAL }
    )
