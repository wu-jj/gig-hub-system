<template>
  <div class="gig-page">
    <el-row :gutter="12">
      <el-col :xs="24" :md="8">
        <el-card shadow="never" class="workbench-card">
          <template #header><span class="card-title">当前身份</span></template>
          <el-descriptions :column="1" size="small" border>
            <el-descriptions-item label="展示称呼">{{ auth.displayName }}</el-descriptions-item>
            <el-descriptions-item label="登录账号">{{ auth.username }}</el-descriptions-item>
            <el-descriptions-item label="工号">{{ auth.employeeNo || '-' }}</el-descriptions-item>
            <el-descriptions-item label="授权角色">{{ auth.roleLabel }}</el-descriptions-item>
            <el-descriptions-item label="所属工厂">{{ appStore.factoryName(auth.factoryId) }}</el-descriptions-item>
            <el-descriptions-item label="所属车间">{{ appStore.workshopName(auth.workshopId) }}</el-descriptions-item>
            <el-descriptions-item label="可用端">{{ labelOf(CLIENT_SCOPE, auth.clientScope) }}</el-descriptions-item>
          </el-descriptions>
          <div class="gig-readonly-tip" style="margin-top: 8px">
            操作权限以服务端每次请求的校验结果为准，页面入口只做可见性提示。
          </div>
        </el-card>
      </el-col>

      <el-col :xs="24" :md="16">
        <el-card shadow="never" class="workbench-card">
          <template #header>
            <div class="card-header">
              <span class="card-title">我的待办</span>
              <el-button
                v-if="auth.has(PERM.TODO_QUERY)"
                link
                type="primary"
                @click="router.push({ name: 'TodoList' })"
              >
                查看全部
              </el-button>
            </div>
          </template>

          <div v-if="!auth.has(PERM.TODO_QUERY)" class="gig-muted">当前账号无待办查询权限</div>

          <template v-else>
            <div v-if="todoStats.length" class="todo-stat">
              <div v-for="stat in todoStats" :key="stat.type" class="todo-stat-item">
                <div class="todo-stat-value">{{ stat.count }}</div>
                <div class="todo-stat-label">{{ stat.label }}</div>
              </div>
            </div>

            <el-table
              v-loading="loading"
              :data="todos"
              size="small"
              empty-text="暂无待处理任务"
              @row-click="openTodo"
            >
              <el-table-column prop="type" label="类型" width="140">
                <template #default="{ row }">{{ labelOf(TODO_TYPE, row.type) }}</template>
              </el-table-column>
              <el-table-column prop="bizNo" label="关联单号" min-width="160" />
              <el-table-column prop="status" label="状态" width="90">
                <template #default="{ row }">
                  <StatusTag :map="TODO_STATUS" :value="row.status" />
                </template>
              </el-table-column>
              <el-table-column prop="createdAt" label="生成时间" width="170">
                <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
              </el-table-column>
            </el-table>
          </template>
        </el-card>
      </el-col>
    </el-row>

    <el-card shadow="never" class="workbench-card">
      <template #header><span class="card-title">业务入口</span></template>
      <div class="quick-links">
        <el-button
          v-for="link in quickLinks"
          :key="link.name"
          plain
          @click="router.push({ name: link.name })"
        >
          {{ link.label }}
        </el-button>
        <span v-if="!quickLinks.length" class="gig-muted">当前账号暂无业务入口</span>
      </div>
    </el-card>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { useAppStore } from '@/stores/app'
import { queryTodos, unreadCount } from '@/api/notification'
import { PERM } from '@/constants/permissions'
import { CLIENT_SCOPE, TODO_STATUS, TODO_TYPE, labelOf } from '@/constants/enums'
import { formatDateTime } from '@/utils/format'
import { bizRoute } from '@/utils/navigation'
import StatusTag from '@/components/StatusTag.vue'

const auth = useAuthStore()
const appStore = useAppStore()
const router = useRouter()

const loading = ref(false)
const todos = ref([])

const todoStats = computed(() => {
  const counts = new Map()
  for (const todo of todos.value) {
    counts.set(todo.type, (counts.get(todo.type) ?? 0) + 1)
  }
  return Object.entries(TODO_TYPE)
    .map(([type, item]) => ({ type, label: item.label, count: counts.get(type) ?? 0 }))
    .filter((stat) => stat.count > 0)
})

const quickLinks = computed(() => {
  const links = [
    { name: 'DebugOrderList', label: '调试单', perm: PERM.DEBUG_QUERY },
    { name: 'InspectionPool', label: '本车间待检池', perm: PERM.DEBUG_INSPECTION_POOL },
    { name: 'RepairOrderList', label: '维修单', perm: PERM.REPAIR_QUERY },
    { name: 'PurchaseOrderList', label: '采购审批与跟进', perm: PERM.PURCHASE_QUERY },
    { name: 'MessageList', label: '站内消息', perm: PERM.MESSAGE_QUERY },
    { name: 'TodoList', label: '我的待办', perm: PERM.TODO_QUERY },
    { name: 'Organization', label: '组织与设备台账', perm: PERM.FACTORY_QUERY },
    { name: 'Catalog', label: '产品工序与故障分类', perm: PERM.PRODUCT_QUERY },
    { name: 'AccountList', label: '账号与授权', perm: PERM.USER_LIST },
    { name: 'RoleList', label: '角色与权限', perm: PERM.ROLE_MANAGE },
    { name: 'AuditQuery', label: '审计流水', perm: PERM.AUDIT_QUERY }
  ]
  return links.filter((link) => auth.has(link.perm))
})

async function loadTodos() {
  if (!auth.has(PERM.TODO_QUERY)) return
  loading.value = true
  try {
    const page = await queryTodos({ status: 'PENDING' }, 1, 100)
    todos.value = page?.content ?? []
  } catch {
    todos.value = []
  } finally {
    loading.value = false
  }
}

function openTodo(row) {
  const route = bizRoute(row.bizType, row.bizNo)
  if (route) router.push(route)
}

onMounted(() => {
  appStore.loadOrganization()
  loadTodos()
  if (auth.has(PERM.MESSAGE_QUERY)) {
    unreadCount()
      .then((count) => auth.setUnreadCount(count))
      .catch(() => {})
  }
})
</script>

<style scoped>
.workbench-card {
  margin-bottom: 12px;
}

.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.card-title {
  font-weight: 600;
}

.todo-stat {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 12px;
}

.todo-stat-item {
  min-width: 110px;
  padding: 10px 14px;
  border: 1px solid var(--gig-border);
  border-radius: 6px;
  background: #f7f9fc;
}

.todo-stat-value {
  font-size: 22px;
  font-weight: 600;
  color: var(--el-color-primary);
}

.todo-stat-label {
  font-size: 12px;
  color: var(--gig-text-secondary);
  margin-top: 2px;
}

.quick-links {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

:deep(.el-table__row) {
  cursor: pointer;
}
</style>
