import http, { pageBody } from './http'

// 采购支线。同一版本只产生一次有效审批决定，写动作都带 requestId 与 businessVersion。

export function applyPurchase(command) {
  return http.post('/purchase/apply', command)
}

export function approvePurchase(command) {
  return http.post('/purchase/approve', command)
}

export function procurePurchase(command) {
  return http.post('/purchase/procure', command)
}

export function arrivePurchase(command) {
  return http.post('/purchase/arrive', command)
}

export function receivePurchase(command) {
  return http.post('/purchase/receive', command)
}

// config 可选，用于侧边栏角标这类静默查询（失败不弹全局提示）。
export function queryPurchases(body, page, size, config) {
  return http.post('/purchase/query', pageBody(body, page, size), config)
}

// 复用列表的查询权限，从有权查看的历史记录获取候选，不按当前页裁剪。
export function queryPurchasePeople() {
  return http.post('/purchase/query', null, { params: { options: 'people' } })
}

export function purchaseDetail(purchaseNo) {
  return http.post('/purchase/detail', { purchaseNo })
}
