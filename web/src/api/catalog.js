import http from './http'

// 产品、工序与故障分类。查询权限 100006-100008，维护权限 100026-100028。

export function listProducts(status) {
  return http.get('/product', { params: { status } })
}

export function createProduct(data) {
  return http.post('/product', data)
}

export function updateProduct(data) {
  return http.put('/product', data)
}

export function listProcesses(status) {
  return http.get('/process', { params: { status } })
}

export function createProcess(data) {
  return http.post('/process', data)
}

export function updateProcess(data) {
  return http.put('/process', data)
}

export function listFaultTypes(status) {
  return http.get('/fault-type', { params: { status } })
}

export function createFaultType(data) {
  return http.post('/fault-type', data)
}

export function updateFaultType(data) {
  return http.put('/fault-type', data)
}
