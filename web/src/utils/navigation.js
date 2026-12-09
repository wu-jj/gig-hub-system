// 业务对象 -> 详情路由。消息与待办跳转都用它，
// 打开时仍由服务端按当前授权校验，无权限时返回 403。
export function bizRoute(bizType, bizNo) {
  if (!bizNo) return null
  switch (bizType) {
    case 'DEBUG':
      return { name: 'DebugOrderDetail', params: { orderNo: bizNo } }
    case 'REPAIR':
      return { name: 'RepairOrderDetail', params: { repairNo: bizNo } }
    case 'PURCHASE':
      return { name: 'PurchaseOrderDetail', params: { purchaseNo: bizNo } }
    default:
      return null
  }
}

// 带轮次或版本的跳转，用于定位到具体记录。
export function bizRouteWithRound(bizType, bizNo, roundNo) {
  const route = bizRoute(bizType, bizNo)
  if (!route) return null
  return { ...route, query: roundNo != null ? { roundNo: String(roundNo) } : {} }
}
