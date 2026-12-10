import { createRouter, createWebHistory } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { PERM } from '@/constants/permissions'

const routes = [
  {
    path: '/login',
    name: 'Login',
    component: () => import('@/views/login/LoginView.vue'),
    meta: { public: true, title: '登录' }
  },
  {
    path: '/',
    component: () => import('@/layouts/AppLayout.vue'),
    redirect: '/workbench',
    children: [
      {
        path: 'workbench',
        name: 'Workbench',
        component: () => import('@/views/workbench/WorkbenchView.vue'),
        meta: { title: '工作台', group: 'work' }
      },
      {
        path: 'todos',
        name: 'TodoList',
        component: () => import('@/views/notification/TodoList.vue'),
        meta: { title: '我的待办', perm: PERM.TODO_QUERY, group: 'work', badge: 'todo' }
      },
      {
        path: 'messages',
        name: 'MessageList',
        component: () => import('@/views/notification/MessageList.vue'),
        meta: { title: '站内消息', perm: PERM.MESSAGE_QUERY, group: 'work', badge: 'message' }
      },
      {
        path: 'debug/orders',
        name: 'DebugOrderList',
        component: () => import('@/views/debug/DebugOrderList.vue'),
        meta: { title: '调试工单', perm: PERM.DEBUG_QUERY, group: 'debug' }
      },
      {
        path: 'debug/orders/:orderNo',
        name: 'DebugOrderDetail',
        component: () => import('@/views/debug/DebugOrderDetail.vue'),
        meta: { title: '调试单详情', perm: PERM.DEBUG_DETAIL, hidden: true }
      },
      {
        path: 'debug/inspection-pool',
        name: 'InspectionPool',
        component: () => import('@/views/debug/InspectionPool.vue'),
        meta: { title: '检验进度与记录', perm: PERM.DEBUG_INSPECTION_POOL, group: 'debug' }
      },
      {
        path: 'repair/orders',
        name: 'RepairOrderList',
        component: () => import('@/views/repair/RepairOrderList.vue'),
        meta: { title: '维修工单', perm: PERM.REPAIR_QUERY, group: 'repair' }
      },
      {
        path: 'repair/orders/:repairNo',
        name: 'RepairOrderDetail',
        component: () => import('@/views/repair/RepairOrderDetail.vue'),
        meta: { title: '维修单详情', perm: PERM.REPAIR_DETAIL, hidden: true }
      },
      {
        path: 'purchase/orders',
        name: 'PurchaseOrderList',
        component: () => import('@/views/purchase/PurchaseOrderList.vue'),
        meta: {
          title: '采购审批与跟进',
          perm: PERM.PURCHASE_QUERY,
          group: 'repair',
          badge: 'purchaseApproval'
        }
      },
      {
        path: 'purchase/orders/:purchaseNo',
        name: 'PurchaseOrderDetail',
        component: () => import('@/views/purchase/PurchaseOrderDetail.vue'),
        meta: { title: '采购单详情', perm: PERM.PURCHASE_DETAIL, hidden: true }
      },
      {
        path: 'organization',
        name: 'Organization',
        component: () => import('@/views/organization/OrganizationView.vue'),
        meta: { title: '组织与设备台账', perm: PERM.FACTORY_QUERY, group: 'basic' }
      },
      {
        path: 'catalog',
        name: 'Catalog',
        component: () => import('@/views/catalog/CatalogView.vue'),
        meta: { title: '产品工序与故障分类', perm: PERM.PRODUCT_QUERY, group: 'basic' }
      },
      {
        path: 'accounts',
        name: 'AccountList',
        component: () => import('@/views/account/AccountList.vue'),
        meta: { title: '账号与授权', perm: PERM.USER_LIST, group: 'system' }
      },
      {
        path: 'roles',
        name: 'RoleList',
        component: () => import('@/views/account/RoleList.vue'),
        meta: { title: '角色与权限', perm: PERM.ROLE_MANAGE, group: 'system' }
      },
      {
        path: 'audit',
        name: 'AuditQuery',
        component: () => import('@/views/audit/AuditQuery.vue'),
        meta: { title: '审计流水', perm: PERM.AUDIT_QUERY, group: 'system' }
      }
    ]
  },
  { path: '/:pathMatch(.*)*', redirect: '/workbench' }
]

const router = createRouter({
  history: createWebHistory(),
  routes,
  scrollBehavior: () => ({ top: 0 })
})

router.beforeEach((to) => {
  const auth = useAuthStore()

  if (to.meta.public) {
    return auth.isLogged ? { name: 'Workbench' } : true
  }

  if (!auth.isLogged) {
    return { name: 'Login', query: { redirect: to.fullPath } }
  }

  // 入口权限只做可见性拦截；越权访问仍由服务端返回 403。
  if (to.meta.perm && !auth.has(to.meta.perm)) {
    return { name: 'Workbench' }
  }
  return true
})

// 侧边栏分组顺序与名称。路由 meta.group 指向这里的 key，meta.badge 指向角标数据源。
export const MENU_GROUPS = [
  { key: 'work', title: '工作中心' },
  { key: 'debug', title: '调试管理' },
  { key: 'repair', title: '维修管理' },
  { key: 'basic', title: '基础资料' },
  { key: 'system', title: '系统管理' }
]

// 侧边栏菜单：按分组聚合，按当前账号权限过滤，隐藏详情类路由与没有可见项的分组。
export function menuGroups() {
  const auth = useAuthStore()
  const root = routes.find((route) => route.path === '/')
  const visible = (root?.children ?? []).filter((child) => {
    if (child.meta?.hidden) return false
    if (!child.meta?.perm) return true
    return auth.has(child.meta.perm)
  })
  return MENU_GROUPS.map((group) => ({
    key: group.key,
    title: group.title,
    items: visible
      .filter((child) => child.meta?.group === group.key)
      .map((child) => ({
        path: '/' + child.path,
        title: child.meta.title,
        badge: child.meta.badge ?? null
      }))
  })).filter((group) => group.items.length > 0)
}

export default router
