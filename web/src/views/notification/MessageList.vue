<template>
  <div class="gig-page">
    <el-card shadow="never">
      <template #header>
        <div class="list-header">
          <div class="header-left">
            <span class="gig-section-title">站内消息</span>
            <el-tag v-if="auth.unreadCount" type="danger" size="small">未读 {{ auth.unreadCount }}</el-tag>
          </div>
          <div class="header-actions">
            <el-button
              v-if="auth.has(PERM.MESSAGE_READ)"
              :disabled="!selected.length"
              @click="markSelected"
            >
              标记选中已读
            </el-button>
            <el-button v-if="auth.has(PERM.MESSAGE_READ)" :disabled="!unreadRows.length" @click="markPage">
              本页未读全部已读
            </el-button>
            <el-button @click="reload">刷新</el-button>
          </div>
        </div>
      </template>

      <el-alert type="info" :closable="false" style="margin-bottom: 12px">
        消息只按本人接收范围返回；已读不等于业务办结，打开业务详情时服务端会按当前权限重新校验。
      </el-alert>

      <div class="gig-toolbar">
        <el-select v-model="filters.type" clearable placeholder="消息类型" style="width: 170px" @change="reload">
          <el-option v-for="item in typeOptions" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
        <el-select v-model="filters.read" clearable placeholder="已读状态" style="width: 130px" @change="reload">
          <el-option label="未读" :value="false" />
          <el-option label="已读" :value="true" />
        </el-select>
        <el-input
          v-model="filters.bizNo"
          clearable
          placeholder="业务单号（精确）"
          style="width: 200px"
          @keyup.enter="reload"
        />
        <el-date-picker
          v-model="createdRange"
          type="datetimerange"
          value-format="YYYY-MM-DDTHH:mm:ss"
          start-placeholder="生成起"
          end-placeholder="生成止"
          style="width: 340px"
          @change="reload"
        />
        <el-button type="primary" @click="reload">查询</el-button>
        <el-button @click="resetFilters">重置</el-button>
      </div>

      <el-table
        v-loading="loading"
        :data="rows"
        border
        size="small"
        empty-text="暂无消息"
        @selection-change="onSelectionChange"
      >
        <el-table-column type="selection" width="46" />
        <el-table-column prop="messageNo" label="消息编号" width="160" />
        <el-table-column label="类型" width="150">
          <template #default="{ row }">{{ labelOf(MESSAGE_TYPE, row.type) }}</template>
        </el-table-column>
        <el-table-column prop="title" label="标题" min-width="220" />
        <el-table-column prop="summary" label="摘要" min-width="240">
          <template #default="{ row }">{{ row.summary || '-' }}</template>
        </el-table-column>
        <el-table-column label="业务单" width="190">
          <template #default="{ row }">
            <el-button
              v-if="canOpen(row)"
              link
              type="primary"
              size="small"
              @click="openBiz(row)"
            >
              {{ row.bizNo }}
            </el-button>
            <span v-else class="gig-mono">{{ row.bizNo || '-' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="生成时间" width="170">
          <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="row.readAt ? 'info' : 'danger'" size="small">
              {{ row.readAt ? '已读' : '未读' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="已读时间" width="170">
          <template #default="{ row }">{{ formatDateTime(row.readAt) }}</template>
        </el-table-column>
        <el-table-column label="推送" width="110">
          <template #default="{ row }">
            <StatusTag :map="PUSH_STATUS" :value="row.pushStatus" />
          </template>
        </el-table-column>
        <el-table-column label="操作" width="110" fixed="right">
          <template #default="{ row }">
            <el-button
              v-if="auth.has(PERM.MESSAGE_READ) && !row.readAt"
              link
              type="primary"
              size="small"
              @click="markRead([row.messageNo])"
            >
              标记已读
            </el-button>
            <span v-else class="gig-muted">-</span>
          </template>
        </el-table-column>
      </el-table>

      <div class="gig-pager">
        <el-pagination
          v-model:current-page="page"
          v-model:page-size="size"
          :page-sizes="[10, 20, 50]"
          :total="total"
          layout="total, sizes, prev, pager, next"
          @current-change="reload"
          @size-change="reload"
        />
      </div>
    </el-card>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { PERM } from '@/constants/permissions'
import { MESSAGE_TYPE, PUSH_STATUS, labelOf, optionsOf } from '@/constants/enums'
import { queryMessages, readMessages, unreadCount } from '@/api/notification'
import { emptyPage } from '@/api/http'
import { formatDateTime } from '@/utils/format'
import StatusTag from '@/components/StatusTag.vue'

const auth = useAuthStore()
const router = useRouter()

const loading = ref(false)
const rows = ref([])
const total = ref(0)
const page = ref(1)
const size = ref(10)
const selected = ref([])

const filters = reactive({ type: '', read: undefined, bizNo: '' })
const createdRange = ref([])

const typeOptions = optionsOf(MESSAGE_TYPE)

const unreadRows = computed(() => rows.value.filter((row) => !row.readAt))

// 业务域到详情路由与所需权限的映射；无详情页的域只展示单号。
const BIZ_TARGETS = {
  DEBUG: { name: 'DebugOrderDetail', param: 'orderNo', perm: PERM.DEBUG_DETAIL },
  REPAIR: { name: 'RepairOrderDetail', param: 'repairNo', perm: PERM.REPAIR_DETAIL },
  PURCHASE: { name: 'PurchaseOrderDetail', param: 'purchaseNo', perm: PERM.PURCHASE_DETAIL }
}

function canOpen(row) {
  const target = BIZ_TARGETS[row.bizType]
  return !!target && !!row.bizNo && auth.has(target.perm)
}

function openBiz(row) {
  const target = BIZ_TARGETS[row.bizType]
  if (!target || !row.bizNo) return
  router.push({ name: target.name, params: { [target.param]: row.bizNo } })
}

async function reload() {
  loading.value = true
  try {
    const body = {
      type: filters.type || undefined,
      read: filters.read === undefined ? undefined : filters.read,
      bizNo: filters.bizNo.trim() || undefined,
      createdFrom: createdRange.value?.[0] || undefined,
      createdTo: createdRange.value?.[1] || undefined
    }
    const result = await queryMessages(body, page.value, size.value)
    const pageData = result ?? emptyPage()
    rows.value = pageData.content ?? []
    total.value = pageData.totalElements ?? 0
    selected.value = []
  } finally {
    loading.value = false
  }
}

function resetFilters() {
  filters.type = ''
  filters.read = undefined
  filters.bizNo = ''
  createdRange.value = []
  page.value = 1
  reload()
}

function onSelectionChange(list) {
  selected.value = list
}

async function refreshUnread() {
  if (!auth.has(PERM.MESSAGE_QUERY)) return
  const count = await unreadCount().catch(() => null)
  if (count !== null && count !== undefined) auth.setUnreadCount(count)
}

async function markRead(messageNos) {
  if (!messageNos.length) return
  await readMessages(messageNos)
  ElMessage.success('已登记已读')
  await reload()
  await refreshUnread()
}

function markSelected() {
  markRead(selected.value.map((row) => row.messageNo))
}

function markPage() {
  markRead(unreadRows.value.map((row) => row.messageNo))
}

onMounted(() => {
  reload()
  refreshUnread()
})
</script>

<style scoped>
.list-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.header-left {
  display: flex;
  align-items: center;
  gap: 8px;
}

.header-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
</style>
