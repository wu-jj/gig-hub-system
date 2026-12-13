package com.scxd.gig.app.ui.navigation

import android.net.Uri

/**
 * 路由表。
 *
 * 单号只做 Uri 编码不做校验：格式由后端定义，客户端不重复实现一套正则，
 * 传错单号由详情接口返回业务错误，界面按错误提示处理。
 */
object Routes {

    const val LOGIN = "login"
    const val HOME = "home"
    const val MONITOR = "workflow/monitor"
    const val PROFILE = "profile"
    const val MESSAGES = "messages"
    const val TODOS = "todos"
    const val PENDING_PHOTOS = "pending/photos"

    // 调试线
    const val DEBUG_LIST = "debug/list"
    const val DEBUG_CREATE = "debug/create"
    const val DEBUG_DETAIL = "debug/detail/{orderNo}"
    fun debugDetail(orderNo: String): String = "debug/detail/${Uri.encode(orderNo)}"

    const val INSPECTION_POOL = "inspection/pool"
    const val INSPECTION_HISTORY = "inspection/history"
    const val DEBUG_INBOX = "debug/inbox"
    const val DEBUG_ASSIGNED = "debug/assigned"
    const val REPAIR_INBOX = "repair/inbox"
    const val REPAIR_ASSIGNED = "repair/assigned"
    const val PURCHASE_APPROVALS = "purchase/approvals"
    const val PURCHASE_FOLLOW = "purchase/follow"
    const val DIRECTOR_TODOS = "todos/director"
    // 主任与调试员共用统计页，主任可在页面内切换维修。
    const val DIRECTOR_STATISTICS = "statistics/DEBUG"
    const val STATISTICS_PATTERN = "statistics/{type}"
    fun statistics(type: String): String = "statistics/$type"

    // 维修线
    const val REPAIR_LIST = "repair/list"
    const val REPAIR_CREATE = "repair/create"
    const val REPAIR_DETAIL = "repair/detail/{repairNo}"
    fun repairDetail(repairNo: String): String = "repair/detail/${Uri.encode(repairNo)}"

    // 采购支线
    const val PURCHASE_LIST = "purchase/list"
    const val PURCHASE_DETAIL = "purchase/detail/{purchaseNo}"
    fun purchaseDetail(purchaseNo: String): String = "purchase/detail/${Uri.encode(purchaseNo)}"

    /**
     * 采购申请与驳回后重提。
     * previousPurchaseNo 只在重提时带上：首次申请必须留空，由服务端生成新采购组与版本 1。
     */
    const val PURCHASE_APPLY = "purchase/apply/{repairNo}/{roundNo}?previousPurchaseNo={previousPurchaseNo}"

    fun purchaseApply(repairNo: String, roundNo: Int, previousPurchaseNo: String? = null): String =
        buildString {
            append("purchase/apply/")
            append(Uri.encode(repairNo))
            append("/")
            append(roundNo)
            if (!previousPurchaseNo.isNullOrBlank()) {
                append("?previousPurchaseNo=")
                append(Uri.encode(previousPurchaseNo))
            }
        }

    /**
     * 拍照页。
     * 只负责出图与水印，上传由发起页完成，这样发起页能立刻刷新附件列表并展示"待同步"状态。
     * machineCode 为空表示该阶段不需要编号水印；machineLabel 是水印里对编号的称呼。
     */
    const val CAPTURE = "capture?caption={caption}&machineCode={machineCode}&machineLabel={machineLabel}"

    fun capture(caption: String, machineCode: String?, machineLabel: String = "机台"): String = buildString {
        append("capture?caption=")
        append(Uri.encode(caption))
        if (!machineCode.isNullOrBlank()) {
            append("&machineCode=")
            append(Uri.encode(machineCode))
            append("&machineLabel=")
            append(Uri.encode(machineLabel))
        }
    }

    const val ARG_ORDER_NO = "orderNo"
    const val ARG_REPAIR_NO = "repairNo"
    const val ARG_PURCHASE_NO = "purchaseNo"
    const val ARG_PREVIOUS_PURCHASE_NO = "previousPurchaseNo"
    const val ARG_ROUND_NO = "roundNo"
    const val ARG_CAPTION = "caption"
    const val ARG_MACHINE_CODE = "machineCode"
    const val ARG_MACHINE_LABEL = "machineLabel"

    /** 拍照页把成品文件路径写回发起页的 savedStateHandle 的键。 */
    const val RESULT_CAPTURED_PATH = "captured_photo_path"
}
