import http, { pageBody } from './http'

// 账号与角色。授权维护权限 100009，用户列表 100011，停用 100012，角色维护 100013，注册 100014。

// 账号列表：返回账号状态（enabled/deleted）与当前授权资料，供状态展示与授权维护回填。
export function queryUsers(body, page, size) {
  return http.post('/user/all', pageBody(body, page, size))
}

export function disableUser(userId) {
  return http.post('/user/delete', { userId })
}

// 账号授权：工号、展示称呼、工厂、车间、可用端、角色集合与启用状态。
export function updateUserAuthority(command) {
  return http.put('/user/authority', command)
}

// 后端按 @RequestParam List<Integer> roleIds 绑定，逗号分隔字符串可被 Spring 转换。
export function userCandidates(roleIds) {
  return http.get('/user/candidates', {
    params: { roleIds: Array.isArray(roleIds) ? roleIds.join(',') : roleIds }
  })
}

export function registerUser(command) {
  return http.post('/user/register', command)
}

export function listRoles() {
  return http.get('/role')
}

export function createRole(data) {
  return http.post('/role', data)
}

export function updateRole(data) {
  return http.put('/role', data)
}

export function deleteRole(roleId) {
  return http.delete(`/role/${roleId}`)
}
