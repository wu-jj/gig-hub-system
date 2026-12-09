package com.scxd.gig.app.ui.inspection

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scxd.gig.app.core.network.ApiException
import com.scxd.gig.app.core.session.SessionStore
import com.scxd.gig.app.core.util.Ids
import com.scxd.gig.app.data.model.DebugClaimRequest
import com.scxd.gig.app.data.model.InspectionPoolBody
import com.scxd.gig.app.data.model.InspectionPoolDto
import com.scxd.gig.app.data.repository.DebugRepository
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
 * 池内条目不带 businessVersion，领取前必须先查详情取当前版本，
 * 否则乐观锁无从校验；领取成功后切到"我已领取"，便于立刻进入判定。
 */
class InspectionPoolViewModel(
    private val repository: DebugRepository,
    private val sessionStore: SessionStore
) : ViewModel() {

    data class UiState(
        val list: PagedState<InspectionPoolDto> = PagedState(),
        val claimState: String = CLAIM_UNCLAIMED,
        val claimingOrderNo: String? = null,
        val message: String? = null,
        val messageTone: Tone = Tone.INFO
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val requestIds = mutableMapOf<String, String>()

    val currentUserId: Long? get() = sessionStore.user?.userId

    init {
        load(1)
    }

    fun onClaimStateChange(claimState: String) {
        _state.update { it.copy(claimState = claimState) }
        load(1)
    }

    fun refresh() = load(1)

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    fun loadMore() {
        val list = _state.value.list
        if (!list.hasMore || list.loadingMore) return
        load(list.page + 1)
    }

    /** 领取待检：先取详情里的版本与轮次，再提交领取。 */
    fun claim(item: InspectionPoolDto) {
        val orderNo = item.orderNo ?: return
        if (_state.value.claimingOrderNo != null) return

        viewModelScope.launch {
            _state.update { it.copy(claimingOrderNo = orderNo, message = null) }

            val detailResult = repository.detail(orderNo)
            val detail = detailResult.getOrNull()
            if (detail == null) {
                fail(detailResult.exceptionOrNull()?.message ?: "读取单据失败")
                return@launch
            }

            val order = detail.order
            val version = order?.businessVersion
            val roundNo = order?.currentRoundNo ?: item.roundNo
            if (version == null || roundNo == null) {
                fail("单据信息不完整，请刷新后重试")
                return@launch
            }

            val idKey = "claim-$orderNo-$version"
            val requestId = requestIds.getOrPut(idKey) { Ids.requestId() }

            repository.claim(DebugClaimRequest(requestId, orderNo, roundNo, version)).fold(
                onSuccess = {
                    requestIds.remove(idKey)
                    _state.update {
                        it.copy(
                            claimingOrderNo = null,
                            claimState = CLAIM_MINE,
                            message = "已领取，请进入单据完成判定",
                            messageTone = Tone.SUCCESS
                        )
                    }
                    load(1)
                },
                onFailure = { error ->
                    // 版本冲突说明单据已被他人改动，重试同一 requestId 没有意义。
                    if ((error as? ApiException)?.needsRefresh == true) requestIds.remove(idKey)
                    fail(error.message ?: "领取失败")
                }
            )
        }
    }

    private fun fail(message: String) {
        _state.update { it.copy(claimingOrderNo = null, message = message, messageTone = Tone.DANGER) }
    }

    private fun load(page: Int) {
        val current = _state.value
        if (page > 1 && current.list.loadingMore) return

        viewModelScope.launch {
            _state.update {
                it.copy(list = if (page <= 1) it.list.refreshing() else it.list.loadingMore())
            }

            val body = InspectionPoolBody(claimState = current.claimState)

            repository.inspectionPool(body, page, PAGE_SIZE)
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

    companion object {
        const val CLAIM_UNCLAIMED = "UNCLAIMED"
        const val CLAIM_MINE = "MINE"
        const val CLAIM_ALL = "ALL"
        private const val PAGE_SIZE = 20
    }
}
