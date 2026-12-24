// 后端枚举常量的中文展示与标签配色。取值与后端 enums 包保持一致。

export const DEBUG_STATUS = {
  PENDING_PREP: { label: '待准备', type: 'warning' },
  WAIT_ACCEPT: { label: '待接单', type: 'primary' },
  DEBUGGING: { label: '调试中', type: 'primary' },
  WAIT_INSPECT: { label: '待检验', type: 'info' },
  REWORKING: { label: '返工中', type: 'danger' },
  QUALIFIED: { label: '合格完成', type: 'success' },
  VOIDED: { label: '已作废', type: 'info' }
}

export const PREPARATION_STATUS = {
  UNFINISHED: { label: '未完成', type: 'warning' },
  COMPLETED: { label: '已完成', type: 'success' }
}

export const INSPECTION_RESULT = {
  QUALIFIED: { label: '合格', type: 'success' },
  UNQUALIFIED: { label: '不合格', type: 'danger' }
}

export const ROUND_REASON = {
  FIRST: { label: '首次', type: 'info' },
  REWORK: { label: '不合格返工', type: 'danger' },
  CORRECTION: { label: '误判纠错', type: 'warning' }
}

export const ASSIGN_TYPE = {
  DESIGNATED: { label: '指定', type: 'primary' },
  RANDOM: { label: '随机', type: 'info' }
}

export const REPAIR_STATUS = {
  WAIT_ACCEPT: { label: '待接单', type: 'primary' },
  ACCEPTED: { label: '已接单待开工', type: 'primary' },
  WAIT_COORDINATION: { label: '待主任协调', type: 'warning' },
  WAIT_HANDOVER: { label: '待交接', type: 'warning' },
  REPAIRING: { label: '维修中', type: 'primary' },
  PURCHASING: { label: '采购中', type: 'warning' },
  WAIT_CONFIRM: { label: '待验收', type: 'warning' },
  REWORKING: { label: '返工中', type: 'danger' },
  SUCCESS: { label: '维修成功', type: 'success' },
  VOIDED: { label: '已作废', type: 'info' }
}

export const REPAIR_CONFIRM_RESULT = {
  SUCCESS: { label: '维修成功', type: 'success' },
  REWORK: { label: '返工', type: 'danger' }
}

export const REPAIR_OBJECT_TYPE = {
  EQUIPMENT: { label: '设备', type: 'primary' },
  FIXTURE: { label: '检具', type: 'info' }
}

export const REPAIR_URGENCY = {
  NORMAL: { label: '一般', type: 'info' },
  URGENT: { label: '紧急', type: 'danger' }
}

export const PURCHASE_STATUS = {
  PENDING_APPROVAL: { label: '待审批', type: 'warning' },
  APPROVED: { label: '已批准', type: 'primary' },
  REJECTED: { label: '已驳回', type: 'danger' },
  PROCURING: { label: '采购中', type: 'primary' },
  ARRIVED: { label: '已到货', type: 'success' },
  RECEIVED: { label: '已领用', type: 'success' }
}

export const PURCHASE_APPROVAL_RESULT = {
  APPROVED: { label: '批准', type: 'success' },
  REJECTED: { label: '驳回', type: 'danger' }
}

export const ASSET_STATUS = {
  ENABLED: { label: '启用', type: 'success' },
  DISABLED: { label: '停用', type: 'info' }
}

// 照片阶段：Web 只上传故障照、主任确认照与采购到货照；其余阶段来自 App，Web 只读。
export const ATTACHMENT_STAGE = {
  STATION: { label: '工位照', appOnly: true },
  PRODUCT: { label: '产品完工照', appOnly: true },
  EVIDENCE: { label: '检验佐证', appOnly: true },
  FEEDBACK: { label: '准备反馈', appOnly: true },
  FAULT: { label: '故障照', appOnly: false },
  ARRIVAL: { label: '维修到岗', appOnly: true },
  COMPLETION: { label: '维修完工', appOnly: true },
  CONFIRM: { label: '主任确认', appOnly: false },
  PURCHASE_EVIDENCE: { label: '采购申请佐证', appOnly: false },
  ARRIVED: { label: '采购到货', appOnly: false },
  SUPPLEMENT: { label: '补拍', appOnly: false }
}

export const ATTACHMENT_BIZ_TYPE = {
  DEBUG: { label: '调试' },
  REPAIR: { label: '维修' },
  PURCHASE: { label: '采购' },
  FEEDBACK: { label: '准备反馈' }
}

export const TODO_TYPE = {
  DEBUG_PREP: { label: '调试准备待办' },
  DEBUG_ACCEPT: { label: '调试待接单' },
  DEBUG_FEEDBACK_HANDLE: { label: '现场反馈待处理' },
  DEBUG_INSPECT_CLAIM: { label: '待检可领取' },
  DEBUG_INSPECT_JUDGE: { label: '待检待判定' },
  REPAIR_ACCEPT: { label: '维修待接单' },
  REPAIR_CONFIRM: { label: '维修待验收' },
  REPAIR_COORDINATE: { label: '异常核实' },
  REPAIR_HANDOVER: { label: '下班交接' },
  REPAIR_ASSIST: { label: '现场协助' },
  REPAIR_ESCALATE: { label: '超时督办' },
  REPAIR_HELPER_APPROVAL: { label: '跨车间增援审批' },
  PURCHASE_APPROVAL: { label: '采购待审批' },
  PURCHASE_RECEIVE: { label: '采购待领用' }
}

export const TODO_STATUS = {
  PENDING: { label: '待处理', type: 'warning' },
  DONE: { label: '已处理', type: 'success' },
  INVALID: { label: '已失效', type: 'info' }
}

export const MESSAGE_TYPE = {
  DEBUG_DISPATCH: { label: '调试派单' },
  DEBUG_UNQUALIFIED: { label: '调试不合格' },
  DEBUG_WAIT_INSPECT: { label: '调试待检' },
  DEBUG_PREP_SHORTAGE: { label: '现场准备不足' },
  DEBUG_RESULT_COPY: { label: '调试结果抄送' },
  REPAIR_COORDINATE: { label: '异常核实' },
  REPAIR_HANDOVER: { label: '下班交接' },
  REPAIR_ASSIST: { label: '现场协助' },
  REPAIR_ESCALATE: { label: '超时督办' },
  REPAIR_HELPER_APPROVAL: { label: '跨车间增援审批' },
  REPAIR_RECEIPT_REMINDER: { label: '派单回执提醒' },
  REPAIR_DISPATCH: { label: '维修派工' },
  REPAIR_CONFIRM_REQUEST: { label: '维修请求到场' },
  REPAIR_CONFIRM_RESULT: { label: '维修确认结果' },
  PURCHASE_APPLY: { label: '采购申请' },
  PURCHASE_APPROVAL_RESULT: { label: '采购审批结果' },
  PURCHASE_ARRIVED: { label: '采购到货' },
  VOID_OR_CORRECTION: { label: '作废或纠错' }
}

export const AUDIT_BUSINESS_TYPE = {
  DEBUG: { label: '调试' },
  REPAIR: { label: '维修' },
  INSPECTION: { label: '检验' },
  PREP: { label: '准备' },
  PURCHASE: { label: '采购' },
  ATTACHMENT: { label: '附件' },
  ACCOUNT: { label: '账号' }
}

export const PUSH_STATUS = {
  PENDING: { label: '待发送', type: 'info' },
  ACCEPTED: { label: '已受理', type: 'success' },
  FAILED: { label: '失败', type: 'danger' }
}

export const CLIENT_SCOPE = {
  APP: { label: '仅 App' },
  WEB: { label: '仅 Web' },
  BOTH: { label: '双端' }
}

// 账号状态：与 UserInfo 的 enabled / deleted 语义一致，软删除优先于启用标记。
export const ACCOUNT_STATUS = {
  ENABLED: { label: '启用', type: 'success' },
  DISABLED: { label: '已停用', type: 'danger' },
  DELETED: { label: '已停用（已删除）', type: 'info' }
}

export function accountStatusOf(row) {
  if (row?.deleted) return 'DELETED'
  return row?.enabled === false ? 'DISABLED' : 'ENABLED'
}

// 调试现场反馈的缺项候选，对应需求 FE-07 的建议缺项。
export const FEEDBACK_ITEMS = ['机台清扫', '机台可作业条件', '刀具', '夹具', '其他调试物品']

// 派发时逐项确认前四项，其他物品按实际情况勾选。缺项反馈仍沿用原来的名称。
export const REQUIRED_PREPARATION_ITEMS = ['机台清扫', '机台可作业', '刀具', '夹具']
export const PREPARATION_ITEMS = [...REQUIRED_PREPARATION_ITEMS, '其他物品']

// 审计动作中文；后端 action 为英文常量，未收录的按原值展示。
export const AUDIT_ACTION = {
  CREATE: '保存待准备',
  REBUILD: '作废单关联重建',
  CREATE_FROM_VOID: '从作废单新建待准备单',
  PUBLISH: '确认准备并派发',
  REISSUE: '处理反馈并原单重派',
  ACCEPT: '接单',
  FEEDBACK: '现场准备反馈',
  SUBMIT: '提交送检',
  CLAIM: '领取待检',
  INSPECT: '检验判定',
  VOID: '作废',
  CORRECTION: '追加纠错',
  APPLY: '采购申请',
  RESUBMIT: '采购重提',
  APPROVE: '采购批准',
  REJECT: '采购驳回',
  PROCURE: '登记采购',
  ARRIVE: '登记到货',
  RECEIVE: '确认领用',
  WAIT_START: '待料开始',
  WAIT_END: '待料结束',
  DECLINE: '已收到，无法承接',
  START: '开工',
  ASSIST: '申请协助',
  HANDOVER: '发起交接',
  REASSIGN: '改派',
  ADD_HELPER: '安排协作',
  END_HELPER: '结束协作',
  RESOLVE_HELPER: '协作异常已处理',
  ACCEPT_HELPER: '确认协作',
  APPROVE_HELPER: '批准增援',
  REJECT_HELPER: '驳回增援',
  PROXY_START: '代记开工',
  TAKE_OVER: '上级接管',
  CORRECT: '验收纠错',
  REQUEST_CONFIRM: '完工报验',
  CONFIRM: '主任确认',
  RESUME: '恢复处理',
  SHIFT_SAVE: '维护排班',
  REPORTING_LINE_SAVE: '维护汇报关系',
  WORKFLOW_RULE_SAVE: '维护车间流程规则',
  REPORT_EXPORT: '申请统计报表导出',
  REPORT_EXPORT_READY: '报表生成成功',
  REPORT_EXPORT_FAILED: '报表生成失败',
  REPORT_DOWNLOAD: '下载统计报表',
  BEFORE_SHIFT: '班前提醒',
  RECEIPT_REMINDER: '接单提醒',
  RECEIPT_TIMEOUT: '接单超时',
  TIMEOUT: '接单超时，转主任核实',
  HANDOVER_REMINDER: '下班前提醒',
  SHIFT_END: '下班自动交接',
  MISSING_SHIFT: '提醒补录排班',
  CONFIRM_TIMEOUT: '验收超时督办',
  EXCEPTION_TIMEOUT: '异常超时督办',
  ARRIVAL: '到岗拍照',
  COMPLETION: '完工拍照',
  UPLOAD: '附件上传'
}

export function labelOf(map, value, fallback = '-') {
  if (value === null || value === undefined || value === '') return fallback
  return map[value]?.label ?? value
}

export function tagTypeOf(map, value, fallback = 'info') {
  if (!value) return fallback
  return map[value]?.type ?? fallback
}

export function optionsOf(map) {
  return Object.entries(map).map(([value, item]) => ({ value, label: item.label }))
}
