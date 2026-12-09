import http, { pageBody } from './http'

// 调试线。写动作都需要 requestId（幂等）与 businessVersion（乐观锁）。

export function createDebugOrder(command) {
  return http.post('/debug/order/create', command)
}

export function publishDebugOrder(command) {
  return http.post('/debug/order/publish', command)
}

export function reissueDebugOrder(command) {
  return http.post('/debug/order/reissue', command)
}

export function acceptDebugOrder(command) {
  return http.post('/debug/order/accept', command)
}

export function feedbackDebugOrder(command) {
  return http.post('/debug/order/feedback', command)
}

export function submitDebugOrder(command) {
  return http.post('/debug/order/submit', command)
}

export function claimDebugOrder(command) {
  return http.post('/debug/order/claim', command)
}

export function inspectDebugOrder(command) {
  return http.post('/debug/order/inspect', command)
}

export function voidDebugOrder(command) {
  return http.post('/debug/order/void', command)
}

export function correctDebugOrder(command) {
  return http.post('/debug/order/correction', command)
}

export function queryDebugOrders(body, page, size) {
  return http.post('/debug/order/query', pageBody(body, page, size))
}

export function debugOrderDetail(orderNo) {
  return http.post('/debug/order/detail', { orderNo })
}

export function debugCandidates() {
  return http.get('/debug/order/candidates')
}

export function inspectionPool(body, page, size) {
  return http.post('/debug/inspection/pool', pageBody(body, page, size))
}
