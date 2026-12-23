package com.scxd.gig.app.ui.message

import android.app.NotificationManager
import android.media.AudioManager
import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.data.model.UserVo
import com.scxd.gig.app.data.model.MessageDto
import com.scxd.gig.app.data.model.TodoDto
import com.scxd.gig.app.data.repository.InboxSnapshot
import com.scxd.gig.app.data.repository.awaitingReceipt
import com.scxd.gig.app.data.repository.pendingKey
import com.scxd.gig.app.data.repository.receiptType
import java.util.UUID

/**
 * 服务端按创建时间、主键倒排。记住最近时刻和该时刻的编号，既能区分同秒派单，
 * 又不会在已读、办结后把重新露出的历史行算作新消息。
 */
internal data class InboxCursor(val time: String = "", val ids: Set<String> = emptySet()) {
    fun includes(at: String?, id: String?): Boolean =
        id.isNullOrBlank() || at.orEmpty() < time || (at.orEmpty() == time && id in ids)

    fun advance(rows: List<Pair<String?, String?>>): InboxCursor {
        val newest = maxOf(time, rows.maxOfOrNull { it.first.orEmpty() }.orEmpty())
        val idsAtTime = rows.filter { it.first.orEmpty() == newest }.mapNotNull { it.second }
        return InboxCursor(newest, (if (time == newest) ids else emptySet()) + idsAtTime)
    }
}

internal data class InboxHistory(
    val todos: InboxCursor? = null,
    val messages: InboxCursor? = null,
    val receiptMessages: InboxCursor? = null
) {
    fun isNewReceipt(message: MessageDto): Boolean = message.receiptType != null && message.unread &&
        receiptMessages?.includes(message.createdAt, message.messageNo) == false

    /** 只有派工、催办消息依赖待办核实。弱网时普通消息仍能独立提示并记录进度。 */
    fun advance(snapshot: InboxSnapshot, checkTodos: Boolean = true): InboxHistory {
        val rows = snapshot.messages?.content
        val verified = snapshot.receiptsVerified || !checkTodos
        return InboxHistory(
            snapshot.todos?.takeIf { verified }?.let { page ->
                (todos ?: InboxCursor()).advance(page.content.map { it.createdAt to it.todoNo })
            } ?: todos,
            rows?.let {
                (messages ?: InboxCursor()).advance(it.filter { row -> row.receiptType == null }
                    .map { row -> row.createdAt to row.messageNo })
            } ?: messages,
            rows?.takeIf { verified }?.let {
                (receiptMessages ?: InboxCursor()).advance(it.filter { row -> row.receiptType != null }
                    .map { row -> row.createdAt to row.messageNo })
            } ?: receiptMessages
        )
    }

    /** 首次只提示未接工单。重开待办沿用旧编号和时间，以新的派单消息识别新一轮邀请。 */
    fun alert(snapshot: InboxSnapshot, checkTodos: Boolean = true): InboxAlert? {
        val unread = snapshot.messages?.content.orEmpty().filter { it.unread }
        if (checkTodos && snapshot.receiptsVerified) {
            val fresh = snapshot.todos?.content.orEmpty().filter {
                it.status == "PENDING" && it.closedAt.isNullOrBlank() && !it.todoNo.isNullOrBlank() &&
                    todos?.includes(it.createdAt, it.todoNo) != true
            }
            val receipt = fresh.firstOrNull { it.awaitingReceipt }
                ?: if (todos == null) snapshot.receipts.firstOrNull() else null
            if (receipt != null) return InboxAlert("有新工单待接单", receipt)
            // 同批优先新派工，避免改派回本人时用上一批的催办文案。
            val incoming = unread.filter(::isNewReceipt).sortedBy { it.type == "REPAIR_RECEIPT_REMINDER" }
            for (message in incoming) {
                val key = pendingKey(message.receiptType, message.bizNo) ?: continue
                val reminder = message.type == "REPAIR_RECEIPT_REMINDER"
                val task = snapshot.receipts.firstOrNull {
                    key.matches(it) && (!reminder || it.createdAt.orEmpty() <= message.createdAt.orEmpty())
                } ?: continue
                return InboxAlert(if (reminder) "维修工单仍待接单" else "有新工单待接单", task)
            }
            if (todos != null && fresh.isNotEmpty()) return InboxAlert("有新的待办", fresh.first())
        }
        // 仅单条新消息可直达，多条汇总时不替用户挑选或标读其中一条。
        val freshMessages = unread.filter {
            it.receiptType == null && messages?.includes(it.createdAt, it.messageNo) == false
        }
        if (freshMessages.isEmpty()) return null
        return InboxAlert("有新的站内消息", message = freshMessages.singleOrNull())
    }
}

internal data class InboxAlert(val title: String, val task: TodoDto? = null, val message: MessageDto? = null)

/** 仅检查入口权限，单据范围和当前状态仍由详情接口核实。 */
internal fun messageOpenHint(user: UserVo?, bizType: String?, bizNo: String?): String? {
    if (bizNo.isNullOrBlank()) return "该消息未关联单据"
    val permission = when (bizType) {
        "DEBUG" -> Perm.DEBUG_DETAIL
        "REPAIR" -> Perm.REPAIR_DETAIL
        "PURCHASE" -> Perm.PURCHASE_DETAIL
        else -> return "暂不支持打开该类单据"
    }
    return if (user?.hasPermission(permission) == true) null else "没有权限查看该消息关联的单据"
}

internal fun MessageDto.readTarget(user: UserVo?): String? =
    messageNo?.takeIf { it.isNotBlank() && unread && user?.hasPermission(Perm.MESSAGE_READ) == true }

/** 只存服务和账号对应的去重进度，不落盘会话、标题或业务内容。 */
internal fun inboxKey(base: String, userId: Long): UUID =
    UUID.nameUUIDFromBytes("$base#$userId".toByteArray())

internal data class InboxSignals(val sound: Boolean, val vibrate: Boolean)

internal fun inboxSignals(mode: Int, interruptionFilter: Int?): InboxSignals {
    val allowed = interruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL
    val sound = allowed && mode == AudioManager.RINGER_MODE_NORMAL
    return InboxSignals(sound, sound || (allowed && mode == AudioManager.RINGER_MODE_VIBRATE))
}
