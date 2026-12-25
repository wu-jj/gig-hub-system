import { onBeforeUnmount, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

// 筛选条件只跟随本次列表的浏览历史。返回时按当前权限重查，不缓存工单数据。
export function useOrderList(queryOrders, defaults) {
  const router = useRouter()
  const listName = useRoute().name
  const auth = useAuthStore()
  // 同一账号换厂、换车间或调整岗位后，不沿用原范围内的人员及筛选条件。
  const scope = JSON.stringify([
    auth.userId, auth.factoryId, auth.workshopId, auth.clientScope, [...auth.roles].sort()
  ])
  const position = window.history.state?.position
  const saved = window.history.state?.orderList
  const previous = saved?.listName === listName && saved.scope === scope ? saved : null
  const filters = reactive({ ...defaults, ...previous?.filters })
  const dispatchedRange = ref(previous?.dispatchedRange ?? [])
  const createdRange = ref(previous?.createdRange ?? [])
  const submittedRange = ref(previous?.submittedRange ?? [])
  const page = ref(previous?.page ?? 1)
  const size = ref(previous?.size ?? 10)
  const loading = ref(false)
  const queryFailed = ref(false)
  const rows = ref([])
  const total = ref(0)
  let requestId = 0
  onBeforeUnmount(() => { requestId++ })

  async function reload() {
    const id = ++requestId
    // 浏览器后退时历史项会先于路由切换，旧响应不能写入其他页面的返回条件。
    const isCurrent = () => id === requestId && router.currentRoute.value.name === listName &&
      window.history.state?.position === position
    const current = {
      listName, scope, page: page.value, size: size.value,
      filters: { ...filters },
      dispatchedRange: [...(dispatchedRange.value ?? [])],
      createdRange: [...(createdRange.value ?? [])],
      submittedRange: [...(submittedRange.value ?? [])]
    }
    const body = {
      dispatchedFrom: current.dispatchedRange[0],
      dispatchedTo: current.dispatchedRange[1],
      createdFrom: current.createdRange[0],
      createdTo: current.createdRange[1],
      submittedFrom: current.submittedRange[0],
      submittedTo: current.submittedRange[1]
    }
    for (const field of Object.keys(defaults)) {
      // 「未读」和取消「只看各组最新版本」的值都是 false，不能按空字符串处理。
      const value = current.filters[field]
      body[field] = typeof value === 'string' ? value.trim() || undefined : value ?? undefined
    }
    let result
    loading.value = true
    try {
      result = await queryOrders(body, current.page, current.size)
      if (!isCurrent()) return
      // 详情办理后原末页可能已无数据，沿用同一组已提交条件补查当前最后一页。
      const lastPage = Math.max(1, Math.ceil((result?.totalElements ?? 0) / current.size))
      if (current.page > lastPage) {
        current.page = lastPage
        if (result?.totalElements) result = await queryOrders(body, current.page, current.size)
        if (!isCurrent()) return
        page.value = current.page
      }
    } catch {
      if (!isCurrent()) return
      // 请求层统一提示，失败时清空旧数据，保留上一次查询成功的返回条件。
      queryFailed.value = true
      rows.value = []
      total.value = 0
      return
    } finally {
      if (id === requestId) loading.value = false
    }
    queryFailed.value = false
    rows.value = result?.content ?? []
    total.value = result?.totalElements ?? 0
    // 只记录成功的查询，保留路由原有状态，未提交的输入不改变返回结果。
    window.history.replaceState({ ...window.history.state, orderList: current }, '')
  }

  function search() {
    page.value = 1
    return reload()
  }

  function resetFilters() {
    Object.assign(filters, defaults)
    dispatchedRange.value = []
    createdRange.value = []
    submittedRange.value = []
    return search()
  }

  function openOrder(target) {
    router.push({ ...target, state: { fromOrderList: listName } })
  }

  return {
    filters, dispatchedRange, createdRange, submittedRange, page, size, loading, queryFailed, rows, total,
    reload, search, resetFilters, openOrder
  }
}
