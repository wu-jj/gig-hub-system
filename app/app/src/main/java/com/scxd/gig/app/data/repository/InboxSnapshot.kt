package com.scxd.gig.app.data.repository

import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.data.model.MessageDto
import com.scxd.gig.app.data.model.MessageQueryBody
import com.scxd.gig.app.data.model.PageResult
import com.scxd.gig.app.data.model.TodoDto
import com.scxd.gig.app.data.model.TodoQueryBody
import com.scxd.gig.app.data.model.UserVo
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal val TodoDto.awaitingReceipt: Boolean
    get() = status == "PENDING" && closedAt.isNullOrBlank() && type in receiptTypes

private val receiptTypes = listOf("DEBUG_ACCEPT", "REPAIR_ACCEPT")

internal val MessageDto.receiptType: String?
    get() = when (type) {
        "DEBUG_DISPATCH" -> "DEBUG_ACCEPT"
        "REPAIR_DISPATCH", "REPAIR_RECEIPT_REMINDER" -> "REPAIR_ACCEPT"
        else -> null
    }

/** 同人、同类型、同单只会有一条待办，改派回来时服务端会重开原记录。 */
internal data class PendingKey(val type: String, val bizNo: String) {
    fun query() = TodoQueryBody(status = "PENDING", type = type, bizNo = bizNo)
    fun matches(todo: TodoDto) = todo.type == type && todo.bizNo == bizNo &&
        todo.status == "PENDING" && todo.closedAt.isNullOrBlank()
}

internal fun pendingKey(type: String?, no: String?): PendingKey? =
    if (type.isNullOrBlank() || no.isNullOrBlank()) null else PendingKey(type, no)

/** 空页表示已核实没有待办，查询失败则保留上次进度。 */
internal data class InboxSnapshot(
    val todos: PageResult<TodoDto>? = null,
    val messages: PageResult<MessageDto>? = null,
    val receiptCount: Long? = null,
    val receipts: List<TodoDto> = emptyList(),
    val receiptsVerified: Boolean = receiptCount != null,
    val activeClosed: Boolean = false
)

/** 跨页只核实新派单、催办和当前横幅涉及的单号。相同业务单的多条消息共用一次查询。 */
internal fun InboxSnapshot.missingChecks(
    active: PendingKey?,
    isNewReceipt: (MessageDto) -> Boolean
): Set<PendingKey> {
    if (todos == null || todos.last) return emptySet()
    return buildSet {
        messages?.content.orEmpty().forEach { message ->
            val key = pendingKey(message.receiptType, message.bizNo) ?: return@forEach
            if (message.unread && isNewReceipt(message) && receipts.none(key::matches)) add(key)
        }
        if (active != null && todos.content.none(active::matches) && receipts.none(active::matches)) add(active)
    }
}

/**
 * 服务端按时间和主键倒序分页。整页恰好都在同一秒时，要读全这一秒的编号，
 * 否则首页第一条办结后，原来第二页的旧事项会被误报为新到。普通轮询只取首页。
 */
internal suspend fun <T> latestInboxBatch(
    time: (T) -> String?,
    id: (T) -> String?,
    load: suspend (Int) -> PageResult<T>?
): PageResult<T>? {
    val first = load(1) ?: return null
    val newest = first.content.firstOrNull()?.let(time) ?: return first
    if (first.last || time(first.content.last()) != newest) return first
    val rows = first.content.toMutableList()
    var page = first
    for (number in 2..first.totalPages) {
        currentCoroutineContext().ensureActive()
        page = load(number) ?: return null
        rows.addAll(page.content)
        if (page.last || page.content.lastOrNull()?.let(time) != newest) break
    }
    val merged = rows.distinctBy(id)
    return first.copy(content = merged, last = page.last, numberOfElements = merged.size)
}

/** 先读消息再核实当前待办，避免并发查询遇上派单事务提交时误把新派单当成已办结。 */
internal suspend fun NotificationRepository.checkInbox(
    user: UserVo,
    activeTask: TodoDto?,
    isNewReceipt: (MessageDto) -> Boolean
): InboxSnapshot {
    val unread = if (user.hasPermission(Perm.MESSAGE_QUERY)) {
        latestInboxBatch(MessageDto::createdAt, MessageDto::messageNo) {
            messages(MessageQueryBody(read = false), it, 20).getOrNull()
        }
    } else null
    currentCoroutineContext().ensureActive()
    if (!user.hasPermission(Perm.TODO_QUERY)) return InboxSnapshot(messages = unread)
    val pending = latestInboxBatch(TodoDto::createdAt, TodoDto::todoNo) {
        todos(TodoQueryBody(status = "PENDING"), it, 20).getOrNull()
    } ?: return InboxSnapshot(messages = unread)
    val receipts = pending.content.filter { it.awaitingReceipt }.toMutableList()
    val count = if (pending.last) receipts.size.toLong() else {
        val pages = receiptTypes.map { type ->
            currentCoroutineContext().ensureActive()
            todos(TodoQueryBody(status = "PENDING", type = type), 1, 1).getOrNull()
        }
        receipts.addAll(pages.filterNotNull().flatMap { it.content }.filter { it.awaitingReceipt })
        if (pages.all { it != null }) pages.filterNotNull().sumOf { it.totalElements } else null
    }
    val active = pendingKey(activeTask?.type, activeTask?.bizNo)
    val snapshot = InboxSnapshot(pending, unread, count, receipts)
    val checks = snapshot.missingChecks(active, isNewReceipt).associateWith { key ->
        currentCoroutineContext().ensureActive()
        todos(key.query(), 1, 1).getOrNull()
    }
    return snapshot.withChecks(active, checks)
}

/** 查询不到该单才能撤回旧横幅。断网或跨页未查到结果不能推断为已办结。 */
internal fun InboxSnapshot.withChecks(
    active: PendingKey?,
    checks: Map<PendingKey, PageResult<TodoDto>?>
): InboxSnapshot {
    val matched = checks.mapNotNull { (key, page) -> page?.content?.firstOrNull(key::matches) }
    val closed = active != null && todos != null && (todos.last || checks[active] != null) &&
        todos.content.none(active::matches) && receipts.none(active::matches) && matched.none(active::matches)
    return copy(
        receipts = (receipts + matched.filter { it.awaitingReceipt }).distinctBy { it.todoNo },
        receiptsVerified = todos != null && checks.none { (key, page) -> key.type in receiptTypes && page == null },
        activeClosed = closed
    )
}
