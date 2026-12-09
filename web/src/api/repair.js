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
