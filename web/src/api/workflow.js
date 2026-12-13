import http from './http'

// 车间范围由服务端按实际岗位和当前有效的汇报关系确定。
export const workflowWorkshops = () => http.get('/workflow/workshops')
// 监控轮询及规则冲突在页面内提示，避免重复弹窗。
export const workflowMonitor = (workshopId) => http.get('/workflow/monitor', { params: { workshopId }, silent: true })
export const workflowRules = (workshopId) => http.get('/workflow/rules', { params: { workshopId }, silent: true })
export const saveWorkflowRules = (command) => http.post('/workflow/rules', command, { silent: true })
export const workflowPeople = (workshopId) => http.get('/workflow/people', { params: { workshopId } })
export const reportingLines = (workshopId) => http.get('/workflow/lines', { params: { workshopId } })
export const saveReportingLine = (command) => http.post('/workflow/lines', command)

export function shiftSchedules(workshopId, from, to) {
  return http.get('/workflow/shifts', { params: { workshopId, from, to } })
}

export const saveShifts = (items) => http.post('/workflow/shifts', { items })
export const copyWeek = (workshopId, weekStart) => http.post('/workflow/shifts/copy', { workshopId, weekStart })
