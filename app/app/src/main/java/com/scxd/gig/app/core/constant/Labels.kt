package com.scxd.gig.app.core.constant

/**
 * 后端枚举的中文展示。
 * 取值与后端 enums 包保持一致；未收录的按原值展示，不静默丢弃。
 */
object Labels {

    private val DEBUG_STATUS = mapOf(
        "PENDING_PREP" to "待准备",
        "WAIT_ACCEPT" to "待接单",
        "DEBUGGING" to "调试中",
        "WAIT_INSPECT" to "待检验",
        "REWORKING" to "返工中",
        "QUALIFIED" to "合格完成",
        "VOIDED" to "已作废"
    )

    private val PREPARATION_STATUS = mapOf(
        "UNFINISHED" to "未完成",
        "COMPLETED" to "已完成"
    )

    private val INSPECTION_RESULT = mapOf(
        "QUALIFIED" to "合格",
        "UNQUALIFIED" to "不合格"
    )

    private val ROUND_REASON = mapOf(
        "FIRST" to "首次",
        "REWORK" to "不合格返工",
        "CORRECTION" to "误判纠错"
    )

    private val ASSIGN_TYPE = mapOf(
        "DESIGNATED" to "指定",
        "RANDOM" to "随机"
    )

    private val REPAIR_STATUS = mapOf(
        "WAIT_ACCEPT" to "待接单",
        "REPAIRING" to "维修中",
        "PURCHASING" to "采购中",
        "WAIT_CONFIRM" to "待确认",
        "REWORKING" to "返工中",
        "SUCCESS" to "维修成功",
        "VOIDED" to "已作废"
    )

    private val REPAIR_CONFIRM_RESULT = mapOf(
        "SUCCESS" to "维修成功",
        "REWORK" to "返工"
    )

    private val REPAIR_OBJECT_TYPE = mapOf(
        "EQUIPMENT" to "设备",
        "FIXTURE" to "检具"
    )

    private val REPAIR_URGENCY = mapOf(
        "NORMAL" to "一般",
        "URGENT" to "紧急"
    )

    private val PURCHASE_STATUS = mapOf(
        "PENDING_APPROVAL" to "待审批",
        "APPROVED" to "已批准",
        "REJECTED" to "已驳回",
        "PROCURING" to "采购中",
        "ARRIVED" to "已到货",
        "RECEIVED" to "已领用"
    )

    private val PURCHASE_APPROVAL_RESULT = mapOf(
        "APPROVED" to "批准",
        "REJECTED" to "驳回"
    )

    private val ASSET_STATUS = mapOf(
        "ENABLED" to "启用",
        "DISABLED" to "停用"
    )

    val ATTACHMENT_STAGE = mapOf(
        "STATION" to "工位照",
        "PRODUCT" to "产品完工照",
        "EVIDENCE" to "检验佐证",
        "FEEDBACK" to "准备反馈",
        "FAULT" to "故障照",
        "ARRIVAL" to "维修到岗",
        "COMPLETION" to "维修完工",
        "CONFIRM" to "主任确认",
        "PURCHASE_EVIDENCE" to "采购申请佐证",
        "ARRIVED" to "采购到货",
        "SUPPLEMENT" to "补拍"
    )

    val ATTACHMENT_BIZ_TYPE = mapOf(
        "DEBUG" to "调试",
        "REPAIR" to "维修",
        "PURCHASE" to "采购",
        "FEEDBACK" to "准备反馈"
    )

    val TODO_TYPE = mapOf(
        "DEBUG_PREP" to "调试准备待办",
        "DEBUG_ACCEPT" to "调试待接单",
        "DEBUG_FEEDBACK_HANDLE" to "现场反馈待处理",
        "DEBUG_INSPECT_CLAIM" to "待检可领取",
        "DEBUG_INSPECT_JUDGE" to "待检待判定",
        "REPAIR_ACCEPT" to "维修待接单",
        "REPAIR_CONFIRM" to "维修待确认",
        "PURCHASE_APPROVAL" to "采购待审批",
        "PURCHASE_RECEIVE" to "采购待领用"
    )

    val TODO_STATUS = mapOf(
        "PENDING" to "待处理",
        "DONE" to "已处理",
        "INVALID" to "已失效"
    )

    val MESSAGE_TYPE = mapOf(
        "DEBUG_DISPATCH" to "调试派单",
        "DEBUG_UNQUALIFIED" to "调试不合格",
        "DEBUG_WAIT_INSPECT" to "调试待检",
        "DEBUG_PREP_SHORTAGE" to "现场准备不足",
        "DEBUG_RESULT_COPY" to "调试结果抄送",
        "REPAIR_DISPATCH" to "维修派工",
        "REPAIR_CONFIRM_REQUEST" to "维修请求到场",
        "REPAIR_CONFIRM_RESULT" to "维修确认结果",
        "PURCHASE_APPLY" to "采购申请",
        "PURCHASE_APPROVAL_RESULT" to "采购审批结果",
        "PURCHASE_ARRIVED" to "采购到货",
        "VOID_OR_CORRECTION" to "作废或纠错"
    )

    val AUDIT_BUSINESS_TYPE = mapOf(
        "DEBUG" to "调试",
        "REPAIR" to "维修",
        "INSPECTION" to "检验",
        "PREP" to "准备",
        "PURCHASE" to "采购",
        "ATTACHMENT" to "附件",
        "ACCOUNT" to "账号"
    )

    val PUSH_STATUS = mapOf(
        "PENDING" to "待发送",
        "ACCEPTED" to "已受理",
        "FAILED" to "失败"
    )

    private val AUDIT_ACTION = mapOf(
        "CREATE" to "保存待准备",
        "PUBLISH" to "确认准备并派发",
        "REISSUE" to "处理反馈并原单重派",
        "ACCEPT" to "接单",
        "FEEDBACK" to "现场准备反馈",
        "SUBMIT" to "提交送检",
        "CLAIM" to "领取待检",
        "INSPECT" to "检验判定",
        "VOID" to "作废",
        "CORRECTION" to "追加纠错",
        "APPLY" to "采购申请",
        "RESUBMIT" to "采购重提",
        "APPROVE" to "采购批准",
        "REJECT" to "采购驳回",
        "PROCURE" to "登记采购",
        "ARRIVE" to "登记到货",
        "RECEIVE" to "确认领用",
        "WAIT_START" to "待料开始",
        "WAIT_END" to "待料结束",
        "REQUEST_CONFIRM" to "请求主任到场",
        "CONFIRM" to "主任确认",
        "RESUME" to "待料恢复维修",
        "UPLOAD" to "附件上传"
    )

    /** 调试现场反馈与准备确认的候选缺项，对应需求 FE-04 / FE-07。 */
    val PREPARATION_ITEMS = listOf("机台清扫", "机台可作业条件", "刀具", "夹具", "其他调试物品")

    fun debugStatus(value: String?): String = label(DEBUG_STATUS, value)
    fun preparationStatus(value: String?): String = label(PREPARATION_STATUS, value)
    fun inspectionResult(value: String?): String = label(INSPECTION_RESULT, value)
    fun roundReason(value: String?): String = label(ROUND_REASON, value)
    fun assignType(value: String?): String = label(ASSIGN_TYPE, value)
    fun repairStatus(value: String?): String = label(REPAIR_STATUS, value)
    fun repairConfirmResult(value: String?): String = label(REPAIR_CONFIRM_RESULT, value)
    fun repairObjectType(value: String?): String = label(REPAIR_OBJECT_TYPE, value)
    fun repairUrgency(value: String?): String = label(REPAIR_URGENCY, value)
    fun purchaseStatus(value: String?): String = label(PURCHASE_STATUS, value)
    fun purchaseApprovalResult(value: String?): String = label(PURCHASE_APPROVAL_RESULT, value)
    fun assetStatus(value: String?): String = label(ASSET_STATUS, value)
    fun attachmentStage(value: String?): String = label(ATTACHMENT_STAGE, value)
    fun attachmentBizType(value: String?): String = label(ATTACHMENT_BIZ_TYPE, value)
    fun todoType(value: String?): String = label(TODO_TYPE, value)
    fun todoStatus(value: String?): String = label(TODO_STATUS, value)
    fun messageType(value: String?): String = label(MESSAGE_TYPE, value)
    fun auditBusinessType(value: String?): String = label(AUDIT_BUSINESS_TYPE, value)
    fun pushStatus(value: String?): String = label(PUSH_STATUS, value)
    fun auditAction(value: String?): String = label(AUDIT_ACTION, value)

    /** 事件时间线上的状态变化：依次按调试、维修、采购三套状态翻译。 */
    fun stateLabel(value: String?): String {
        if (value.isNullOrBlank()) return "-"
        return DEBUG_STATUS[value]
            ?: REPAIR_STATUS[value]
            ?: PURCHASE_STATUS[value]
            ?: value
    }

    private fun label(map: Map<String, String>, value: String?): String {
        if (value.isNullOrBlank()) return "-"
        return map[value] ?: value
    }
}
