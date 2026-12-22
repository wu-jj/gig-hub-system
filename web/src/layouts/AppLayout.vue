<template>
  <div class="app-layout">
    <aside class="app-aside">
      <div class="app-brand">
        <div class="app-brand-logo">车</div>
        <div class="app-brand-text">
          <div class="app-brand-title">车间调试与维修报工</div>
          <div class="app-brand-sub">WEB 管理后台</div>
        </div>
      </div>

      <div class="app-org">
        <div class="app-org-label">当前组织</div>
        <div class="app-org-value">{{ factoryName }}</div>
        <div class="app-org-value">{{ workshopName }}</div>
      </div>

      <nav class="app-nav">
        <div v-for="group in groups" :key="group.key" class="app-nav-group">
          <button
            type="button"
            class="app-nav-group-title"
            :class="{ open: isOpen(group.key) }"
            :aria-expanded="isOpen(group.key)"
            @click="toggle(group.key)"
          >
            <span>{{ group.title }}</span>
            <span class="app-nav-arrow">▸</span>
          </button>
          <div v-show="isOpen(group.key)" class="app-nav-items">
            <router-link
              v-for="item in group.items"
              :key="item.path"
              class="app-nav-item"
              :class="{ active: isActive(item.path) }"
              :to="item.path"
            >
              <span class="app-nav-text">{{ item.title }}</span>
              <span v-if="badgeText(item.badge)" class="app-nav-badge">{{ badgeText(item.badge) }}</span>
            </router-link>
          </div>
        </div>
      </nav>

      <div class="app-user">
        <div class="app-user-avatar">{{ avatarText }}</div>
        <div class="app-user-info">
          <div class="app-user-name">{{ auth.displayName }}</div>
          <div class="app-user-sub">{{ auth.roleLabel }}</div>
        </div>
        <button type="button" class="app-user-action" @click="handleLogout">退出</button>
      </div>
    </aside>

    <div class="app-body">
      <header class="app-header">
        <div class="app-crumb">
          <span>{{ factoryName }}</span>
          <span class="app-crumb-sep">/</span>
          <span>{{ workshopName }}</span>
          <span class="app-title">{{ currentTitle }}</span>
        </div>
        <div class="app-header-right">
          <el-badge
            v-if="auth.has(PERM.MESSAGE_QUERY)"
            :value="auth.unreadCount"
            :hidden="!auth.unreadCount"
            :max="99"
          >
            <el-button link title="站内消息" @click="router.push({ name: 'MessageList' })">
              <el-icon :size="18"><Bell /></el-icon>
            </el-button>
          </el-badge>
        </div>
      </header>

      <main class="app-main">
        <router-view />
      </main>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessageBox } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { useAppStore } from '@/stores/app'
import { menuGroups } from '@/router'
import { queryTodos, unreadCount } from '@/api/notification'
import { queryPurchases } from '@/api/purchase'
import { PERM } from '@/constants/permissions'

const auth = useAuthStore()
const appStore = useAppStore()
const route = useRoute()
const router = useRouter()

const OPEN_KEY = 'gig-hub-sidebar-open'

const groups = computed(() => menuGroups())
const currentTitle = computed(() => route.meta?.title ?? '')
const factoryName = computed(() => appStore.factoryName(auth.factoryId))
const workshopName = computed(() => appStore.workshopName(auth.workshopId))
const avatarText = computed(() => (auth.displayName || auth.username || '?').trim().charAt(0).toUpperCase())

// 角标数据源：站内消息用未读数接口，待办与采购审批用现有分页查询的总数，
// 都只在对应菜单可见（有权限）时才请求。
const todoCount = ref(0)
const purchaseApprovalCount = ref(0)

const badgeValues = computed(() => ({
  message: auth.unreadCount,
  todo: todoCount.value,
  purchaseApproval: purchaseApprovalCount.value
}))

function badgeText(key) {
  const value = Number(badgeValues.value[key]) || 0
  if (value <= 0) return ''
  return value > 99 ? '99+' : String(value)
}

// 详情页归属到对应列表菜单，例如 /debug/orders/xxx 仍高亮「调试单」；
// 菜单路径存在父子前缀重叠（/workflow 与 /workflow/monitor）时，只高亮最长匹配项。
const activePath = computed(() => {
  const matched = groups.value
    .flatMap((group) => group.items.map((item) => item.path))
    .filter((path) => route.path === path || route.path.startsWith(path + '/'))
    .sort((a, b) => b.length - a.length)
  return matched[0] ?? null
})

function isActive(path) {
  return activePath.value === path
}

function activeGroupKey() {
  return groups.value.find((group) => group.items.some((item) => item.path === activePath.value))?.key ?? null
}

function readOpenGroups() {
  try {
    const raw = localStorage.getItem(OPEN_KEY)
    const parsed = raw ? JSON.parse(raw) : null
    return Array.isArray(parsed) ? parsed : null
  } catch {
    return null
  }
}

const openGroups = ref(new Set())

function isOpen(key) {
  return openGroups.value.has(key)
}

function toggle(key) {
  const next = new Set(openGroups.value)
  if (next.has(key)) {
    next.delete(key)
  } else {
    next.add(key)
  }
  openGroups.value = next
  localStorage.setItem(OPEN_KEY, JSON.stringify([...next]))
}

// 首次进入只展开当前页所在分组，其余保持折叠；已展开状态按用户上次操作恢复。
function initOpenGroups() {
  const stored = readOpenGroups()
  const next = new Set(stored ?? [])
  const active = activeGroupKey()
  if (active) {
    next.add(active)
  } else if (!stored && groups.value.length) {
    next.add(groups.value[0].key)
  }
  openGroups.value = next
}

initOpenGroups()

watch(
  () => route.path,
  () => {
    const active = activeGroupKey()
    if (active && !openGroups.value.has(active)) {
      openGroups.value = new Set([...openGroups.value, active])
    }
  }
)

async function refreshBadges() {
  if (auth.has(PERM.MESSAGE_QUERY)) {
    try {
      auth.setUnreadCount(await unreadCount())
    } catch {
      // 角标刷新失败不影响业务页面。
    }
  }
  if (auth.has(PERM.TODO_QUERY)) {
    try {
      const page = await queryTodos({ status: 'PENDING' }, 1, 1, { silent: true })
      todoCount.value = page?.totalElements ?? 0
    } catch {
      // 同上。
    }
  }
  if (auth.has(PERM.PURCHASE_QUERY)) {
    try {
      const page = await queryPurchases({ status: 'PENDING_APPROVAL' }, 1, 1, { silent: true })
      purchaseApprovalCount.value = page?.totalElements ?? 0
    } catch {
      // 同上。
    }
  }
}

let timer = null

onMounted(() => {
  appStore.loadOrganization()
  refreshBadges()
  timer = setInterval(refreshBadges, 60000)
})

onUnmounted(() => {
  if (timer) clearInterval(timer)
})

async function handleLogout() {
  try {
    await ElMessageBox.confirm('确认退出登录？', '提示', { type: 'warning' })
  } catch {
    return
  }
  await auth.logout()
  router.replace({ name: 'Login' })
}
</script>

<style scoped>
.app-layout {
  display: flex;
  height: 100vh;
  overflow: hidden;
}

.app-aside {
  width: 248px;
  flex: 0 0 248px;
  display: flex;
  flex-direction: column;
  background-color: #0f2438;
  color: #c7d3e0;
  overflow: hidden;
}

.app-brand {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 14px 16px;
}

.app-brand-logo {
  width: 32px;
  height: 32px;
  flex: 0 0 32px;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 8px;
  background: #fff;
  color: #0f2438;
  font-size: 15px;
  font-weight: 700;
}

.app-brand-title {
  color: #fff;
  font-size: 15px;
  font-weight: 600;
  line-height: 1.3;
}

.app-brand-sub {
  margin-top: 2px;
  color: #8fa3b8;
  font-size: 12px;
  letter-spacing: 0.04em;
}

.app-org {
  margin: 0 12px 8px;
  padding: 10px 12px;
  border: 1px solid rgba(255, 255, 255, 0.12);
  border-radius: 8px;
  background: rgba(255, 255, 255, 0.04);
}

.app-org-label {
  margin-bottom: 4px;
  color: #8fa3b8;
  font-size: 12px;
}

.app-org-value {
  color: #fff;
  font-size: 13px;
  font-weight: 600;
  line-height: 1.5;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.app-nav {
  flex: 1;
  overflow-y: auto;
  padding: 4px 12px 12px;
}

.app-nav-group + .app-nav-group {
  margin-top: 4px;
}

.app-nav-group-title {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 8px 12px;
  border: none;
  border-radius: 8px;
  background: transparent;
  color: #fff;
  font-size: 14px;
  font-weight: 600;
  text-align: left;
  cursor: pointer;
}

.app-nav-group-title:hover {
  background: #1b3349;
}

.app-nav-group-title.open {
  background: #17304a;
}

.app-nav-group-title:focus-visible {
  outline: 2px solid #3b82f6;
  outline-offset: 1px;
}

.app-nav-arrow {
  color: #8fa3b8;
  font-size: 11px;
  transition: transform 0.15s;
}

.app-nav-group-title.open .app-nav-arrow {
  transform: rotate(90deg);
}

.app-nav-items {
  display: flex;
  flex-direction: column;
  gap: 2px;
  margin-top: 2px;
}

.app-nav-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 8px 12px 8px 25px;
  border-radius: 8px;
  color: #c7d3e0;
  font-size: 14px;
  text-decoration: none;
}

.app-nav-item:hover {
  background: #1b3349;
  color: #fff;
}

.app-nav-item.active {
  background: #fff;
  color: #0f2438;
  font-weight: 600;
}

.app-nav-text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.app-nav-badge {
  min-width: 20px;
  height: 20px;
  padding: 0 6px;
  border-radius: 10px;
  background: #2e4257;
  color: #fff;
  font-size: 12px;
  line-height: 20px;
  text-align: center;
}

.app-nav-item.active .app-nav-badge {
  background: rgba(15, 36, 56, 0.12);
  color: #0f2438;
}

.app-user {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px 16px;
  border-top: 1px solid rgba(255, 255, 255, 0.08);
}

.app-user-avatar {
  width: 32px;
  height: 32px;
  flex: 0 0 32px;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.12);
  color: #fff;
  font-size: 13px;
  font-weight: 600;
}

.app-user-info {
  flex: 1;
  min-width: 0;
}

.app-user-name,
.app-user-sub {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.app-user-name {
  color: #fff;
  font-size: 13px;
  font-weight: 600;
}

.app-user-sub {
  color: #8fa3b8;
  font-size: 12px;
}

.app-user-action {
  padding: 4px 10px;
  border: 1px solid rgba(255, 255, 255, 0.25);
  border-radius: 6px;
  background: transparent;
  color: #c7d3e0;
  font-size: 12px;
  cursor: pointer;
}

.app-user-action:hover {
  border-color: rgba(255, 255, 255, 0.45);
  color: #fff;
}

.app-body {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.app-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: 52px;
  padding: 0 16px;
  background: #fff;
  border-bottom: 1px solid var(--gig-border);
}

.app-crumb {
  display: flex;
  align-items: baseline;
  gap: 8px;
  color: var(--gig-text-secondary);
  font-size: 13px;
}

.app-crumb-sep {
  color: #c0c4cc;
}

.app-title {
  margin-left: 4px;
  color: #303133;
  font-size: 16px;
  font-weight: 600;
}

.app-header-right {
  display: flex;
  align-items: center;
  gap: 16px;
}

.app-main {
  flex: 1;
  overflow-y: auto;
  background: var(--gig-page-bg);
}
</style>
