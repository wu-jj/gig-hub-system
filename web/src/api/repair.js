import http, { pageBody } from './http'

// 维修线。写动作都需要 requestId（幂等）与 businessVersion（乐观锁）。

export function createRepairOrder(command) {
  return http.post('/repair/order/create', command)
}

export function acceptRepairOrder(command) {
  return http.post('/repair/order/accept', command)
}

export function requestRepairConfirm(command) {
  return http.post('/repair/order/request-confirm', command)
}

export function confirmRepairOrder(command) {
  return http.post('/repair/order/confirm', command)
}

export function voidRepairOrder(command) {
  return http.post('/repair/order/void', command)
}

export function resumeRepairOrder(command) {
  return http.post('/repair/order/resume', command)
}

export function queryRepairOrders(body, page, size) {
  return http.post('/repair/order/query', pageBody(body, page, size))
}

export function repairOrderDetail(repairNo) {
  return http.post('/repair/order/detail', { repairNo })
}

export function repairCandidates() {
  return http.get('/repair/order/candidates')
}

// 工单协调只选择当前工单允许的维修员。跨车间增援须经审批后才能接单。
export function repairCollaborators(repairNo, crossWorkshop) {
  return http.get('/repair/workflow/candidates', { params: { repairNo, crossWorkshop } })
}

export function repairAction(command) {
  return http.post('/repair/workflow/action', command)
}
