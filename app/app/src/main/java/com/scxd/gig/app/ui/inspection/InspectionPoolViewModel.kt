package com.scxd.gig.app.ui.inspection

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.constant.Roles
import com.scxd.gig.app.core.network.ApiException
import com.scxd.gig.app.core.session.SessionStore
import com.scxd.gig.app.core.util.Ids
import com.scxd.gig.app.data.model.DebugClaimRequest
import com.scxd.gig.app.data.model.DebugOrderDetailDto
import com.scxd.gig.app.data.model.InspectionPoolBody
import com.scxd.gig.app.data.model.InspectionPoolDto
import com.scxd.gig.app.data.model.UserVo
import com.scxd.gig.app.data.repository.CLAIMED_BY_OTHER
import com.scxd.gig.app.data.repository.DebugRepository
import com.scxd.gig.app.data.repository.pendingInspection
import com.scxd.gig.app.ui.common.PagedState
import com.scxd.gig.app.ui.common.Tone
import com.scxd.gig.app.ui.common.failed
import com.scxd.gig.app.ui.common.loadingMore
import com.scxd.gig.app.ui.common.refreshing
import com.scxd.gig.app.ui.common.withPage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 本车间待检池。
 *
 * 池内条目不带 businessVersion，领取前先取详情校验所选轮次，再使用该轮次和版本提交领取。
 */
class InspectionPoolViewModel(
    private val repository: DebugRepository,
    private val sessionStore: SessionStore
) : ViewModel() {

    data class UiState(
        val list: PagedState<InspectionPoolDto> = PagedState(),
        val filters: InspectionPoolBody = InspectionPoolBody(),
        val claimState: String = CLAIM_ALL,
        val claimingOrderNo: String? = null,
        val message: String? = null,
        val messageTone: Tone = Tone.INFO
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val requestIds = mutableMapOf<String, String>()
    private var queryGeneration = 0

    val currentUserId: Long? get() = sessionStore.user?.userId

    val canOpen: Boolean get() = sessionStore.user?.hasPermission(Perm.DEBUG_DETAIL) == true
    val canClaim: Boolean get() = sessionStore.user.canClaimInspection()
    val canInspect: Boolean get() = canOpen && sessionStore.user?.let {
        it.hasRole(Roles.INSPECTOR) && it.hasPermission(Perm.DEBUG_INSPECT)
    } == true

    fun onClaimStateChange(claimState: String) {
        if (_state.value.claimState == claimState) return
        _state.update { it.copy(claimState = claimState, list = PagedState(), message = null) }
        load(1)
    }

    fun applyFilters(filters: InspectionPoolBody) {
        _state.update { it.copy(filters = filters, list = PagedState(), message = null) }
        load(1)
    }

    fun refresh() {
        _state.update { it.copy(message = null) }
        load(1)
    }

    fun loadMore() {
        val list = _state.value.list
        if (!list.hasMore || list.loadingMore || list.loading) return
        load(list.page + 1)
    }

    /** 保留用户点中的轮次。详情若已进入新轮次，刷新池并由用户重新选择。 */
    fun claim(item: InspectionPoolDto) {
        if (!canClaim || item.claimedBy != null) return
        val orderNo = item.orderNo ?: return
        val roundNo = item.roundNo ?: return
        val dispatchNo = item.dispatchNo ?: return fail("送检派次缺失，请刷新待检池")
        val userId = currentUserId ?: return
        if (_state.value.claimingOrderNo != null) return

        _state.update { it.copy(claimingOrderNo = orderNo, message = null) }
        viewModelScope.launch {
            val detailResult = repository.detail(orderNo)
            val detail = detailResult.getOrNull()
            if (detail == null) {
                fail(detailResult.exceptionOrNull()?.message ?: "读取单据失败")
                return@launch
            }

            if (currentUserId != userId || !canClaim) return@launch fail("账号或领取权限已变更，请刷新")
            val version = item.claimVersion(detail)
            if (version == null) {
                val owner = detail.pendingInspection(orderNo, roundNo, dispatchNo)?.claimedBy
                val message = if (owner != null && owner != userId) CLAIMED_BY_OTHER
                    else "该送检轮次已更新，请在刷新后的待检池重新选择"
                fail(message, clearList = true)
                load(1)
                return@launch
            }

            val idKey = "claim-$userId-$orderNo-$roundNo-$dispatchNo-$version"
            val requestId = requestIds.getOrPut(idKey) { Ids.requestId() }

            repository.claim(DebugClaimRequest(requestId, orderNo, roundNo, version), dispatchNo, userId).fold(
                onSuccess = {
                    requestIds.remove(idKey)
                    if (currentUserId != userId) return@launch fail("账号已变更，请刷新待检池")
                    _state.update {
                        it.copy(
                            claimingOrderNo = null,
                            claimState = CLAIM_MINE,
                            list = PagedState(),
                            message = "已领取，请进入单据完成判定",
                            messageTone = Tone.SUCCESS
                        )
                    }
                    load(1)
                },
                onFailure = { error ->
                    // 版本冲突说明单据已被他人改动，重试同一 requestId 没有意义。
                    val needsRefresh = (error as? ApiException)?.needsRefresh == true
                    if (needsRefresh) requestIds.remove(idKey)
                    fail(error.message ?: "领取失败", clearList = needsRefresh)
                    if (needsRefresh) load(1)
                }
            )
        }
    }

    /** 轮次已变更时先撤下过期列表，避免刷新失败后仍可点击旧卡片。 */
    private fun fail(message: String, clearList: Boolean = false) {
        _state.update {
            it.copy(claimingOrderNo = null, message = message, messageTone = Tone.DANGER,
                list = if (clearList) PagedState() else it.list)
        }
    }

    private fun load(page: Int) {
        val current = _state.value
        if (page > 1 && (current.list.loadingMore || current.list.loading)) return
        val generation = if (page <= 1) ++queryGeneration else queryGeneration

        _state.update {
            it.copy(list = if (page <= 1) it.list.refreshing() else it.list.loadingMore())
        }
        viewModelScope.launch {
            val body = current.query()
            val result = repository.inspectionPool(body, page, PAGE_SIZE)
            if (generation != queryGeneration) return@launch
            result
                .onSuccess { result ->
                    _state.update {
                        val list = it.list.withPage(result, page)
                        val staleSuccess = it.messageTone == Tone.SUCCESS && list.isEmpty
                        it.copy(list = list, message = it.message.takeUnless { staleSuccess })
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(list = it.list.failed(error.message ?: "加载失败", page))
                    }
                }
        }
    }

    companion object {
        const val CLAIM_UNCLAIMED = "UNCLAIMED"
        const val CLAIM_MINE = "MINE"
        const val CLAIM_ALL = "ALL"
        private const val PAGE_SIZE = 20
    }
}

/** 详情必须仍与待检池的同一轮次、批次和未领取状态对应。 */
internal fun InspectionPoolDto.claimVersion(detail: DebugOrderDetailDto): Int? {
    if (orderNo == null || roundNo == null || dispatchNo == null) return null
    val round = detail.pendingInspection(orderNo, roundNo, dispatchNo) ?: return null
    return detail.order?.businessVersion.takeIf { round.claimedBy == null }
}

internal fun InspectionPoolViewModel.UiState.query() = filters.copy(claimState = claimState)

/** 待检池读取与领取分开授权；领取要先读原单版本，权限不全时不发起写请求。 */
internal fun UserVo?.canClaimInspection(): Boolean = this != null && userId != null &&
    hasRole(Roles.INSPECTOR) && hasPermission(Perm.DEBUG_DETAIL) && hasPermission(Perm.DEBUG_CLAIM)
