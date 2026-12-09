import { defineStore } from 'pinia'
import { loginApi, logoutApi } from '@/api/auth'
import { clearSessionId, getSessionId } from '@/api/http'

const USER_KEY = 'gig-hub-user'

function loadUser() {
  try {
    const raw = localStorage.getItem(USER_KEY)
    return raw ? JSON.parse(raw) : null
  } catch {
    return null
  }
}

export const useAuthStore = defineStore('auth', {
  state: () => ({
    // 登录返回的 UserVo 缓存在本地：/user/me 只返回基本信息，不含权限，
    // 因此刷新页面后靠这份缓存恢复菜单与按钮可见性；真正判定仍在服务端每次请求时重做。
    user: loadUser(),
    unreadCount: 0
  }),
  getters: {
    isLogged: (state) => !!getSessionId() && !!state.user,
    permissionCodes: (state) => state.user?.permissionCodes ?? [],
    roles: (state) => state.user?.roles ?? [],
    userId: (state) => state.user?.userId ?? null,
    username: (state) => state.user?.username ?? '',
    employeeNo: (state) => state.user?.employeeNo ?? '',
    displayName: (state) => state.user?.displayName || state.user?.username || '',
    factoryId: (state) => state.user?.factoryId ?? null,
    workshopId: (state) => state.user?.workshopId ?? null,
    clientScope: (state) => state.user?.clientScope ?? '',
    roleLabel: (state) => (state.user?.roles ?? []).join('、') || '-'
  },
  actions: {
    has(code) {
      return this.permissionCodes.includes(code)
    },
    hasAny(codes = []) {
      return codes.some((code) => this.permissionCodes.includes(code))
    },
    hasAll(codes = []) {
      return codes.every((code) => this.permissionCodes.includes(code))
    },
    async login(username, password) {
      const user = await loginApi(username, password)
      this.user = user
      localStorage.setItem(USER_KEY, JSON.stringify(user))
      return user
    },
    async logout() {
      try {
        await logoutApi()
      } catch {
        // 登出端点失败也要清掉本地会话，避免残留无效会话 ID 反复触发 401。
      }
      this.reset()
    },
    reset() {
      this.user = null
      this.unreadCount = 0
      localStorage.removeItem(USER_KEY)
      clearSessionId()
    },
    setUnreadCount(count) {
      this.unreadCount = Number(count) || 0
    }
  }
})
