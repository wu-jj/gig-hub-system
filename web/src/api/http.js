import axios from 'axios'
import { ElMessage } from 'element-plus'

// 会话由后端 Spring Session Redis 维护，前端只持有会话 ID。
// 登录成功后后端通过响应头 Authorization 返回会话 ID，之后每个请求都带上。
const SESSION_KEY = 'gig-hub-session'

export function getSessionId() {
  return localStorage.getItem(SESSION_KEY) || ''
}

export function setSessionId(id) {
  if (id) {
    localStorage.setItem(SESSION_KEY, id)
  }
}

export function clearSessionId() {
  localStorage.removeItem(SESSION_KEY)
}

let unauthorizedHandler = null

// 由 main.js 注册：收到 401 时清理登录态并跳登录页。
export function onUnauthorized(handler) {
  unauthorizedHandler = handler
}

const http = axios.create({
  baseURL: import.meta.env.VITE_API_BASE || '/api',
  timeout: 30000
})

http.interceptors.request.use((config) => {
  const sessionId = getSessionId()
  if (sessionId) {
    config.headers.Authorization = sessionId
  }
  // 后端按端校验账号可用范围（client_scope），缺省按 Web 处理，这里显式声明。
  config.headers['X-Client-Type'] = import.meta.env.VITE_CLIENT_TYPE || 'WEB'
  return config
})

function notify(message, config) {
  if (config?.silent) return
  ElMessage.closeAll()
  ElMessage.error(message || '请求失败')
}

http.interceptors.response.use(
  (response) => {
    // 登录成功时后端把会话 ID 放在响应头 Authorization 里（可能带 Bearer 前缀）。
    const authHeader = response.headers['authorization']
    if (authHeader) {
      setSessionId(authHeader.replace(/^Bearer\s+/i, '').trim())
    }
    if (response.config.responseType === 'blob' || response.config.responseType === 'arraybuffer') {
      return response
    }
    const body = response.data
    if (body && typeof body === 'object' && 'code' in body) {
      if (body.code === 200) {
        return body.data
      }
      // HTTP 200 但业务码非 200 仍按失败处理，不能当成功。
      notify(body.message, response.config)
      return Promise.reject(Object.assign(new Error(body.message || '请求失败'), { code: body.code }))
    }
    return body
  },
  (error) => {
    const status = error.response?.status
    const body = error.response?.data
    const message = (body && typeof body === 'object' && body.message) || error.message

    if (status === 401) {
      // 未认证不能被业务成功码掩盖，直接回登录页，不再叠加错误提示。
      clearSessionId()
      unauthorizedHandler?.()
      return Promise.reject(Object.assign(new Error(message || '登录已失效，请重新登录'), { code: 401 }))
    }
    if (status === 403) {
      notify(message || '无权限执行该操作', error.config)
      return Promise.reject(Object.assign(new Error(message || '无权限执行该操作'), { code: 403 }))
    }
    if (status === 409) {
      notify(message || '业务状态或版本已变更，请刷新后重试', error.config)
      return Promise.reject(Object.assign(new Error(message || '状态冲突'), { code: 409 }))
    }
    if (error.code === 'ECONNABORTED') {
      notify('请求超时，请检查网络后重试', error.config)
      return Promise.reject(Object.assign(new Error('请求超时'), { code: 0 }))
    }
    notify(message, error.config)
    return Promise.reject(Object.assign(new Error(message || '请求失败'), { code: status || 0 }))
  }
)

export default http

// 后端分页请求体 Request<T> = { body, page, size }，page 从 1 开始。
export function pageBody(body, page, size) {
  return { body: body ?? {}, page, size }
}

// 后端返回 Spring Data Page：{ content, totalElements, totalPages, number, size }。
export function emptyPage() {
  return { content: [], totalElements: 0, totalPages: 0, number: 0, size: 0 }
}
