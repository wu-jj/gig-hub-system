package com.scxd.gig.app.ui.common

/** 岗位任务页的状态按钮和服务端分页条件共用此口径。 */
enum class WorkerOrderListMode(val initialStatus: String?, val excludeWaitAccept: Boolean = false) {
    GENERAL(null),
    INBOX("WAIT_ACCEPT"),
    ASSIGNED(null, excludeWaitAccept = true);

    fun allowsStatus(status: String?): Boolean = when (this) {
        GENERAL -> true
        INBOX -> status == initialStatus
        ASSIGNED -> status != "WAIT_ACCEPT"
    }
}
