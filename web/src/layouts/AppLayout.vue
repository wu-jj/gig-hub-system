<template>
  <el-container class="app-layout">
    <el-aside width="220px" class="app-aside">
      <div class="app-brand">
        <div class="app-brand-title">车间调试与维修报工</div>
        <div class="app-brand-sub">Web 管理端</div>
      </div>
      <el-menu
        :default-active="activePath"
        router
        background-color="#1f2d3d"
        text-color="#c9d1d9"
        active-text-color="#409eff"
      >
        <el-menu-item v-for="item in menus" :key="item.path" :index="'/' + item.path">
          <el-icon><component :is="item.meta.icon" /></el-icon>
          <span>{{ item.meta.title }}</span>
        </el-menu-item>
      </el-menu>
    </el-aside>

    <el-container>
      <el-header class="app-header">
        <div class="app-title">{{ currentTitle }}</div>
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
          <span class="app-identity">
            <span>{{ auth.displayName }}</span>
            <el-tag size="small" type="info">{{ auth.roleLabel }}</el-tag>
            <span v-if="auth.workshopId" class="gig-muted">
              {{ appStore.workshopName(auth.workshopId) }}
            </span>
          </span>
          <el-button link type="danger" @click="handleLogout">退出</el-button>
        </div>
      </el-header>

      <el-main class="app-main">
        <router-view />
      </el-main>
    </el-container>
  </el-container>
</template>

<script setup>
import { computed, onMounted, onUnmounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessageBox } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { useAppStore } from '@/stores/app'
import { menuItems } from '@/router'
import { unreadCount } from '@/api/notification'
import { PERM } from '@/constants/permissions'

const auth = useAuthStore()
const appStore = useAppStore()
const route = useRoute()
const router = useRouter()

const menus = computed(() => menuItems())
const activePath = computed(() => route.path)
const currentTitle = computed(() => route.meta?.title ?? '')

async function refreshUnread() {
  if (!auth.has(PERM.MESSAGE_QUERY)) return
  try {
    auth.setUnreadCount(await unreadCount())
  } catch {
    // 角标刷新失败不影响业务页面。
  }
}

let timer = null

onMounted(() => {
  appStore.loadOrganization()
  refreshUnread()
  timer = setInterval(refreshUnread, 60000)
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
  height: 100vh;
}

.app-aside {
  background-color: #1f2d3d;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.app-brand {
  padding: 16px;
  color: #fff;
  border-bottom: 1px solid rgba(255, 255, 255, 0.08);
}

.app-brand-title {
  font-size: 15px;
  font-weight: 600;
}

.app-brand-sub {
  font-size: 12px;
  color: #8fa3b8;
  margin-top: 4px;
}

.app-aside :deep(.el-menu) {
  border-right: none;
  flex: 1;
  overflow-y: auto;
}

.app-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  background: #fff;
  border-bottom: 1px solid var(--gig-border);
  height: 52px;
}

.app-title {
  font-size: 16px;
  font-weight: 600;
}

.app-header-right {
  display: flex;
  align-items: center;
  gap: 16px;
}

.app-identity {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
}

.app-main {
  padding: 0;
  overflow-y: auto;
  background: var(--gig-page-bg);
}
</style>
