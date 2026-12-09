import { defineStore } from 'pinia'
import { listFactories, listWorkshops } from '@/api/organization'
import { useAuthStore } from '@/stores/auth'
import { PERM } from '@/constants/permissions'

// 工厂与车间名称缓存。账号没有基础资料查询权限时不做请求，
// 此时只按 ID 展示，避免用越权请求换名称。
export const useAppStore = defineStore('app', {
  state: () => ({
    factories: [],
    workshops: [],
    loaded: false,
    loading: false
  }),
  getters: {
    factoryOptions: (state) => state.factories.map((item) => ({ value: item.id, label: item.name })),
    workshopOptions: (state) => state.workshops.map((item) => ({ value: item.id, label: item.name }))
  },
  actions: {
    async loadOrganization(force = false) {
      if (this.loaded && !force) return
      const auth = useAuthStore()
      if (!auth.has(PERM.FACTORY_QUERY)) {
        this.loaded = true
        return
      }
      this.loading = true
      try {
        this.factories = (await listFactories()) ?? []
        const all = []
        for (const factory of this.factories) {
          const list = (await listWorkshops(factory.id)) ?? []
          all.push(...list)
        }
        this.workshops = all
        this.loaded = true
      } catch {
        // 名称缓存失败不阻塞业务页面，页面按 ID 展示即可。
      } finally {
        this.loading = false
      }
    },
    factoryName(id) {
      if (id === null || id === undefined) return '-'
      return this.factories.find((item) => item.id === id)?.name ?? `工厂 #${id}`
    },
    workshopName(id) {
      if (id === null || id === undefined) return '-'
      return this.workshops.find((item) => item.id === id)?.name ?? `车间 #${id}`
    },
    workshopsOfFactory(factoryId) {
      if (!factoryId) return []
      return this.workshops.filter((item) => item.factoryId === factoryId)
    }
  }
})
