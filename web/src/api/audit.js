import http, { pageBody } from './http'

// 业务事件流水查询，权限 100504（仅超级管理员）。

export function queryAudit(body, page, size) {
  return http.post('/audit/query', pageBody(body, page, size))
}
