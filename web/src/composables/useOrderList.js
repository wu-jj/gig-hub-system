import { onBeforeUnmount, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

// 筛选条件只跟随本次列表的浏览历史。返回时按当前权限重查，不缓存工单数据。
export function useOrderList(queryOrders, defaults) {
  const router = useRouter()
  const listName = useRoute().name
  const { userId, workshopId } = useAuthStore()
  const saved = window.history.state?.orderList
  const previous = saved?.listName === listName && saved.userId === userId && saved.workshopId === workshopId
    ? saved : null
  const filters = reactive({ ...defaults, ...previous?.filters })
  const dispatchedRange = ref(previous?.dispatchedRange ?? [])
  const createdRange = ref(previous?.createdRange ?? [])
  const page = ref(previous?.page ?? 1)
  const size = ref(previous?.size ?? 10)
  const loading = ref(false)
  const rows = ref([])
  const total = ref(0)
  let requestId = 0
  onBeforeUnmount(() => { requestId++ })

  async function reload() {
    const id = ++requestId
    const current = {
      listName, userId, workshopId, page: page.value, size: size.value,
      filters: { ...filters },
      dispatchedRange: [...(dispatchedRange.value ?? [])],
      createdRange: [...(createdRange.value ?? [])]
    }
    const body = {
      dispatchedFrom: current.dispatchedRange[0],
      dispatchedTo: current.dispatchedRange[1],
      createdFrom: current.createdRange[0],
      createdTo: current.createdRange[1]
    }
    for (const field of Object.keys(defaults)) {
      // 消息的「未读」值是 false，不能按空字符串处理。
      const value = current.filters[field]
      body[field] = typeof value === 'string' ? value.trim() || undefined : value ?? undefined
    }
    loading.value = true
    try {
      const result = await queryOrders(body, current.page, current.size)
      // 快速切换筛选时，旧响应不能覆盖最新结果或返回条件。
      if (id !== requestId || router.currentRoute.value.name !== listName) return
      rows.value = result?.content ?? []
      total.value = result?.totalElements ?? 0
      // 只记录成功的查询，保留路由原有状态，未提交的输入不改变返回结果。
      window.history.replaceState({ ...window.history.state, orderList: current }, '')
    } finally {
      if (id === requestId) loading.value = false
    }
  }

  function search() {
    page.value = 1
    return reload()
  }

  function resetFilters() {
    Object.assign(filters, defaults)
    dispatchedRange.value = []
    createdRange.value = []
    return search()
  }

  function openOrder(target) {
    router.push({ ...target, state: { fromOrderList: listName } })
  }

  return {
    filters, dispatchedRange, createdRange, page, size, loading, rows, total,
    reload, search, resetFilters, openOrder
  }
}
