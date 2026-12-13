import http from './http'

// 报表错误由页面显示，统一拦截器负责携带 Authorization 并处理会话失效。
export const reportWorkshops = () => http.get('/reports/workshops', { silent: true })
export const queryReport = query => http.post('/reports/query', query, { silent: true })
export const createReportExport = query => http.post('/reports/exports', query, { silent: true })
export const reportExportStatus = id => http.get(`/reports/exports/${encodeURIComponent(id)}`, { silent: true })

/** Blob 请求不会自动解包业务响应，拒绝将失败的 JSON 或登录页当作工作簿下载。 */
export async function reportWorkbook(id) {
  const { data, status } = await http.get(`/reports/exports/${encodeURIComponent(id)}/file`, {
    responseType: 'blob', timeout: 120000, silent: true,
    // 401/403 仍交给统一拦截器；其余 HTTP 错误保留原始 Blob，才能读取服务端的中文失败原因。
    validateStatus: code => code !== 401 && code !== 403
  })
  if (data.type.includes('json')) {
    const body = JSON.parse(await data.text())
    throw Object.assign(new Error(body.message || '报表下载失败'), { code: status === 200 ? body.code : status })
  }
  const workbook = 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'
  // XLSX 是 ZIP 容器。只读文件头，避免网关兜底页面被误存为 Excel，也不额外复制整个文件。
  if (status !== 200 || data.type.split(';')[0] !== workbook || (await data.slice(0, 4).text()) !== 'PK\x03\x04') {
    throw Object.assign(new Error('未收到有效的 XLSX 文件，请重新下载'), { code: status })
  }
  return data
}
