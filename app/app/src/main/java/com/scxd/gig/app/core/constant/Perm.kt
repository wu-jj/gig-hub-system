package com.scxd.gig.app.core.constant

/**
 * 权限 ID 常量。
 * 与后端 src/main/resources/db/seed-rbac.sql 的 permission.ID 一一对应，
 * 登录返回的 permissionCodes 据此控制入口可见性；真正的权限判定仍在服务端每次请求时重新校验。
 */
object Perm {
    // 基础资料查询
    const val FACTORY_QUERY = 100001L
    const val WORKSHOP_QUERY = 100002L
    const val LINE_QUERY = 100003L
    const val MACHINE_QUERY = 100004L
    const val FIXTURE_QUERY = 100005L
    const val PRODUCT_QUERY = 100006L
    const val PROCESS_QUERY = 100007L
    const val FAULT_TYPE_QUERY = 100008L
    const val USER_AUTHORITY = 100009L
    const val USER_CANDIDATES = 100010L

    // 调试线
    const val DEBUG_CREATE = 100101L
    const val DEBUG_PUBLISH = 100102L
    const val DEBUG_REISSUE = 100103L
    const val DEBUG_ACCEPT = 100104L
    const val DEBUG_FEEDBACK = 100105L
    const val DEBUG_SUBMIT = 100106L
    const val DEBUG_CLAIM = 100107L
    const val DEBUG_INSPECT = 100108L
    const val DEBUG_VOID = 100109L
    const val DEBUG_CORRECTION = 100110L
    const val DEBUG_QUERY = 100111L
    const val DEBUG_DETAIL = 100112L
    const val DEBUG_CANDIDATES = 100113L
    const val DEBUG_INSPECTION_POOL = 100114L

    // 维修线
    const val REPAIR_CREATE = 100201L
    const val REPAIR_ACCEPT = 100202L
    const val REPAIR_REQUEST_CONFIRM = 100203L
    const val REPAIR_CONFIRM = 100204L
    const val REPAIR_VOID = 100205L
    const val REPAIR_RESUME = 100206L
    const val REPAIR_QUERY = 100207L
    const val REPAIR_DETAIL = 100208L
    const val REPAIR_CANDIDATES = 100209L
    const val WORKFLOW_SCHEDULE_QUERY = 100216L
    const val WORKFLOW_MONITOR = 100219L

    // 采购支线
    const val PURCHASE_APPLY = 100301L
    const val PURCHASE_APPROVE = 100302L
    const val PURCHASE_PROCURE = 100303L
    const val PURCHASE_ARRIVE = 100304L
    const val PURCHASE_RECEIVE = 100305L
    const val PURCHASE_QUERY = 100306L
    const val PURCHASE_DETAIL = 100307L

    // 附件
    const val ATTACHMENT_UPLOAD = 100401L
    const val ATTACHMENT_READ = 100402L

    // 消息与待办
    const val MESSAGE_QUERY = 100501L
    const val MESSAGE_READ = 100502L
    const val TODO_QUERY = 100503L
    const val AUDIT_QUERY = 100504L
}

/** 角色中文名。后端 UserVo.roles 返回的是中文角色名，不是角色编码。 */
object Roles {
    const val ADMIN = "超级管理员"
    const val WORKSHOP_DIRECTOR = "车间主任"
    const val PRODUCTION_MANAGER = "生产经理"
    const val FACTORY_DIRECTOR = "厂长"
    const val REPAIR_SUPERVISOR = "维修主管"
    const val DEBUGGER = "调试员"
    const val INSPECTOR = "检验员"
    const val REPAIRER = "维修员"
}

/**
 * 权限中文名，仅用于身份页展示。
 *
 * 后端没有权限清单接口，名字取自 seed-rbac.sql 的 permission.NAME；
 * 与服务端不一致时只影响展示文字，不影响任何权限判定。
 */
object PermNames {

    private val NAMES: Map<Long, String> = mapOf(
        100001L to "工厂查询",
        100002L to "车间查询",
        100003L to "产线查询",
        100004L to "机台查询",
        100005L to "检具查询",
        100006L to "产品查询",
        100007L to "工序查询",
        100008L to "故障分类查询",
        100009L to "账号授权维护",
        100010L to "人员候选查询",
        100011L to "用户列表",
        100012L to "用户停用",
        100013L to "角色维护",
        100014L to "用户注册",
        100021L to "工厂维护",
        100022L to "车间维护",
        100023L to "产线维护",
        100024L to "机台维护",
        100025L to "检具维护",
        100026L to "产品维护",
        100027L to "工序维护",
        100028L to "故障分类维护",
        100101L to "调试单保存待准备",
        100102L to "调试单确认准备并派发",
        100103L to "调试单处理反馈并原单重派",
        100104L to "调试单接单",
        100105L to "调试单现场准备反馈",
        100106L to "调试单提交送检",
        100107L to "待检领取",
        100108L to "检验判定",
        100109L to "调试单作废",
        100110L to "调试追加纠错轮",
        100111L to "调试单列表",
        100112L to "调试单详情",
        100113L to "调试派单候选",
        100114L to "本车间待检池",
        100201L to "维修报修派工",
        100202L to "维修接单",
        100203L to "维修请求主任到场",
        100204L to "主任维修确认",
        100205L to "维修单作废",
        100206L to "待料恢复维修",
        100207L to "维修单列表",
        100208L to "维修单详情",
        100209L to "维修派工候选",
        100210L to "维修员现场办理",
        100211L to "工单协调及代办",
        100212L to "跨车间增援审批",
        100213L to "上级接管",
        100214L to "维修协作人员查询",
        100215L to "维修结论纠错",
        100216L to "排班与汇报关系查询",
        100217L to "维护排班",
        100218L to "维护汇报关系",
        100219L to "领导监控与流程规则查询",
        100220L to "维护车间流程规则",
        100301L to "采购申请与重提",
        100302L to "采购任一审批",
        100303L to "登记采购",
        100304L to "登记到货",
        100305L to "确认领用",
        100306L to "采购列表",
        100307L to "采购详情",
        100401L to "附件上传",
        100402L to "附件读取",
        100501L to "站内消息查询",
        100502L to "站内消息已读",
        100503L to "待办查询",
        100504L to "审计流水查询"
    )

    /** 未收录的权限按 ID 展示，不静默丢弃。 */
    fun name(code: Long): String = NAMES[code] ?: "权限 $code"

    fun names(codes: List<Long>): List<String> = codes.sorted().map { name(it) }
}
