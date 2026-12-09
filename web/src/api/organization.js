import http from './http'

// 组织与设备台账。查询按账号归属收窄；维护动作仅超级管理员可用（权限 100021-100025）。

export function listFactories(status) {
  return http.get('/factory', { params: { status } })
}

export function createFactory(data) {
  return http.post('/factory', data)
}

export function updateFactory(data) {
  return http.put('/factory', data)
}

export function listWorkshops(factoryId, status) {
  return http.get('/workshop', { params: { factoryId, status } })
}

export function createWorkshop(data) {
  return http.post('/workshop', data)
}

export function updateWorkshop(data) {
  return http.put('/workshop', data)
}

export function listLines(workshopId, status) {
  return http.get('/line', { params: { workshopId, status } })
}

export function createLine(data) {
  return http.post('/line', data)
}

export function updateLine(data) {
  return http.put('/line', data)
}

export function listMachines(workshopId, lineId, status) {
  return http.get('/machine', { params: { workshopId, lineId, status } })
}

export function createMachine(data) {
  return http.post('/machine', data)
}

export function updateMachine(data) {
  return http.put('/machine', data)
}

export function listFixtures(workshopId, status) {
  return http.get('/fixture', { params: { workshopId, status } })
}

export function createFixture(data) {
  return http.post('/fixture', data)
}

export function updateFixture(data) {
  return http.put('/fixture', data)
}
