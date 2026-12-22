import { createRouter, createWebHistory } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { PERM } from '@/constants/permissions'
import { reportDomains } from '@/constants/reports'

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
        meta: { title: '工作台', icon: 'HomeFilled' }
      },
      {
        path: 'debug/orders',
        name: 'DebugOrderList',
        component: () => import('@/views/debug/DebugOrderList.vue'),
        meta: { title: '调试单', perm: PERM.DEBUG_QUERY, icon: 'SetUp' }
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
        meta: { title: '本车间待检池', perm: PERM.DEBUG_INSPECTION_POOL, icon: 'Checked' }
      },
      {
        path: 'repair/orders',
        name: 'RepairOrderList',
        component: () => import('@/views/repair/RepairOrderList.vue'),
        meta: { title: '维修单', perm: PERM.REPAIR_QUERY, icon: 'Tools' }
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
        meta: { title: '采购审批与跟进', perm: PERM.PURCHASE_QUERY, icon: 'ShoppingCart' }
      },
      {
        path: 'purchase/orders/:purchaseNo',
        name: 'PurchaseOrderDetail',
        component: () => import('@/views/purchase/PurchaseOrderDetail.vue'),
        meta: { title: '采购单详情', perm: PERM.PURCHASE_DETAIL, hidden: true }
      },
      {
        path: 'messages',
        name: 'MessageList',
        component: () => import('@/views/notification/MessageList.vue'),
        meta: { title: '站内消息', perm: PERM.MESSAGE_QUERY, icon: 'Bell' }
      },
      {
        path: 'todos',
        name: 'TodoList',
        component: () => import('@/views/notification/TodoList.vue'),
        meta: { title: '我的待办', perm: PERM.TODO_QUERY, icon: 'List' }
      },
      {
        path: 'reports',
        name: 'Reports',
        component: () => import('@/views/reports/ReportView.vue'),
        meta: { title: '统计报表', icon: 'TrendCharts', accessible: auth => reportDomains(auth).length > 0 }
      },
      {
        path: 'workflow/monitor',
        name: 'WorkflowMonitor',
        component: () => import('@/views/workflow/WorkflowMonitor.vue'),
        meta: {
          title: '领导管理',
          allPerms: [PERM.SHIFT_QUERY, PERM.MONITOR_QUERY],
          anyRole: ['超级管理员', '厂长', '生产经理', '车间主任'],
          icon: 'DataBoard'
        }
      },
      {
        path: 'workflow',
        name: 'WorkflowSchedule',
        component: () => import('@/views/workflow/WorkflowSchedule.vue'),
        meta: { title: '排班与汇报关系', perm: PERM.SHIFT_QUERY, icon: 'Calendar' }
      },
      {
        path: 'organization',
        name: 'Organization',
        component: () => import('@/views/organization/OrganizationView.vue'),
        meta: { title: '组织与设备台账', perm: PERM.FACTORY_QUERY, icon: 'OfficeBuilding' }
      },
      {
        path: 'catalog',
        name: 'Catalog',
        component: () => import('@/views/catalog/CatalogView.vue'),
        meta: { title: '产品工序与故障分类', perm: PERM.PRODUCT_QUERY, icon: 'Collection' }
      },
      {
        path: 'accounts',
        name: 'AccountList',
        component: () => import('@/views/account/AccountList.vue'),
        meta: { title: '账号与授权', perm: PERM.USER_LIST, icon: 'User' }
      },
      {
        path: 'roles',
        name: 'RoleList',
        component: () => import('@/views/account/RoleList.vue'),
        meta: { title: '角色与权限', perm: PERM.ROLE_MANAGE, icon: 'Lock' }
      },
      {
        path: 'audit',
        name: 'AuditQuery',
        component: () => import('@/views/audit/AuditQuery.vue'),
        meta: { title: '审计流水', perm: PERM.AUDIT_QUERY, icon: 'DocumentChecked' }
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
  if (!canEnter(auth, to.meta)) {
    return { name: 'Workbench' }
  }
  return true
})

/** 侧栏、工作台和直接访问共用同一入口条件，单独的维修主管岗位不授予领导管理入口。 */
function canEnter(auth, meta = {}) {
  return (!meta.perm || auth.has(meta.perm)) &&
    (!meta.allPerms || auth.hasAll(meta.allPerms)) &&
    (!meta.anyRole || meta.anyRole.some(role => auth.roles.includes(role))) &&
    (!meta.accessible || meta.accessible(auth))
}

// 侧边栏分组：按原型组织导航层级，只影响展示，不改变 canEnter 的入口权限判断。
const MENU_GROUPS = [
  { key: 'workbench', title: '工作中心', names: ['Workbench', 'MessageList', 'TodoList'] },
  { key: 'debug', title: '调试管理', names: ['DebugOrderList', 'InspectionPool'] },
  { key: 'repair', title: '维修管理', names: ['RepairOrderList'] },
  { key: 'purchase', title: '采购管理', names: ['PurchaseOrderList'] },
  { key: 'monitor', title: '统计与领导', names: ['Reports', 'WorkflowMonitor', 'WorkflowSchedule'] },
  { key: 'basic', title: '基础资料', names: ['Organization', 'Catalog'] },
  { key: 'system', title: '系统管理', names: ['AccountList', 'RoleList', 'AuditQuery'] }
]

// 角标数据源 key，与 AppLayout 的 badgeValues 对应；无角标的菜单不返回该字段。
const MENU_BADGES = {
  MessageList: 'message',
  TodoList: 'todo',
  PurchaseOrderList: 'purchaseApproval'
}

// 侧边栏菜单：按当前账号权限过滤，隐藏详情类路由。
export function menuItems() {
  const auth = useAuthStore()
  const root = routes.find((route) => route.path === '/')
  return (root?.children ?? []).filter((child) => {
    if (child.meta?.hidden) return false
    return canEnter(auth, child.meta)
  })
}

// 侧边栏分组菜单：在 menuItems 的权限过滤结果上按分组归类，空分组不展示。
export function menuGroups() {
  const visible = menuItems()
  return MENU_GROUPS
    .map((group) => ({
      key: group.key,
      title: group.title,
      items: group.names
        .map((name) => visible.find((child) => child.name === name))
        .filter(Boolean)
        .map((child) => ({
          path: `/${child.path}`,
          title: child.meta?.title ?? '',
          badge: MENU_BADGES[child.name]
        }))
    }))
    .filter((group) => group.items.length > 0)
}

export default router
