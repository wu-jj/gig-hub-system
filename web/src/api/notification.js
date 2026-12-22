import http, { pageBody } from './http'

// 消息与待办。消息查询 100501，已读 100502，待办查询 100503。

export function queryMessages(body, page, size) {
  return http.post('/message/query', pageBody(body, page, size))
}

export function unreadCount() {
  return http.get('/message/unread-count', { silent: true })
}

export function readMessages(messageNos) {
  return http.post('/message/read', { messageNos })
}

// config 可选，用于侧边栏角标这类静默查询（失败不弹全局提示）。
export function queryTodos(body, page, size, config) {
  return http.post('/todo/query', pageBody(body, page, size), config)
}
