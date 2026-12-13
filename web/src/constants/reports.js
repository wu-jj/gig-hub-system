import { PERM } from './permissions'

// 统计范围和计算均由后端决定。这里保留页面所需的列名、筛选提示和口径说明。
const domains = [
  {
    key: 'DEBUG', label: '调试', query: PERM.DEBUG_REPORT, detail: PERM.DEBUG_DETAIL,
    date: '首次派单日', person: '首派调试员', counts: ['有效派单', '合格完成'],
    fields: { line: '产线名称或编号', machine: '机台名称或编号', employee: '首派调试员姓名或工号',
      product: '产品', process: '工序', keyword: '单号或说明' },
    basis: '按首次派单日与首派调试员归属，同单重派、返工不增单。有效派单等于合格与未完成之和。派前待准备和派前作废按创建日单列。',
    sheets: '调试主表、派发、准备反馈与检验尺寸'
  },
  {
    key: 'REPAIR', label: '维修', query: PERM.REPAIR_REPORT, detail: PERM.REPAIR_DETAIL,
    date: '报修日', person: '当前主修', counts: ['有效报修', '维修成功'],
    fields: { machine: '机台、检具或工位', employee: '当前主修姓名或工号', faultType: '故障分类', keyword: '单号或故障描述' },
    basis: '有效报修等于成功与在办之和。响应从首轮接单算到到岗，工时累计已完轮次且包含待料。待料区间合并去重，停机仅取独立记录。缺失或异常时长不按零计入平均。',
    sheets: '维修主表与维修轮次'
  },
  {
    key: 'PURCHASE', label: '采购', query: PERM.REPAIR_REPORT, detail: PERM.PURCHASE_DETAIL,
    date: '采购提交日', person: '申请人', counts: ['提交版本', '已领用版本'],
    fields: { employee: '申请人或审批人姓名、工号', keyword: '采购号、组号、维修号、物品或规格' },
    basis: '按提交日期归属，有效申请按采购组去重，提交量与趋势按版本统计。物品按规格和单位分别汇总，不同单位不相加。',
    sheets: '采购版本与物品明细'
  }
]

/** 菜单、路由与页签共用报表和原单详情的双重授权，维修和采购分别核对各自的详情权限。 */
export function reportDomains(auth) {
  const general = auth.roles.some(role => ['超级管理员', '车间主任'].includes(role))
  return domains.filter(domain => auth.hasAll([domain.query, domain.detail]) &&
    (general || (domain.key !== 'DEBUG' && auth.roles.includes('维修主管'))))
}

export const PERIOD_LABEL = { DAY: '日', WEEK: '周', MONTH: '月' }
