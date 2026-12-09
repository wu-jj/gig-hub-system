import http from './http'

// 登录：JSON 请求体 { username, password }；端类型走请求头 X-Client-Type。
// 成功后后端在响应头 Authorization 返回会话 ID，响应体为 Response<UserVo>。
export function loginApi(username, password) {
  return http.post('/login', { username, password }, { silent: true })
}

export function logoutApi() {
  return http.post('/logout', {}, { silent: true })
}

export function currentUserApi() {
  return http.get('/user/me', { silent: true })
}
