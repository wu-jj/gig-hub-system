<template>
  <div class="gig-page">
    <el-card shadow="never">
      <template #header>
        <div class="list-header">
          <span class="gig-section-title">我的待办</span>
          <el-button @click="reload">刷新</el-button>
        </div>
      </template>

      <el-alert type="info" :closable="false" style="margin-bottom: 12px">
        待办只返回本人任务，由对应业务动作自动关闭；失效待办同样保留，便于追溯任务交接与来源。
      </el-alert>

      <div class="gig-toolbar">
        <el-select v-model="filters.type" clearable placeholder="待办类型" style="width: 170px" @change="reload">
          <el-option v-for="item in typeOptions" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
        <el-select v-model="filters.status" clearable placeholder="状态" style="width: 130px" @change="reload">
          <el-option v-for="item in statusOptions" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
        <el-select v-model="filters.bizType" clearable placeholder="业务域" style="width: 130px" @change="reload">
          <el-option v-for="item in bizTypeOptions" :key="item.value" :label="item.label" :value="item.value" />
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

      <el-table v-loading="loading" :data="rows" border size="small" empty-text="暂无待办">
        <el-table-column prop="todoNo" label="待办编号" width="160" />
        <el-table-column label="类型" width="160">
          <template #default="{ row }">{{ labelOf(TODO_TYPE, row.type) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="110">
          <template #default="{ row }">
            <StatusTag :map="TODO_STATUS" :value="row.status" />
          </template>
        </el-table-column>
        <el-table-column label="业务域" width="110">
          <template #default="{ row }">{{ labelOf(AUDIT_BUSINESS_TYPE, row.bizType) }}</template>
        </el-table-column>
        <el-table-column label="业务单" width="190">
          <template #default="{ row }">
            <el-button v-if="canOpen(row)" link type="primary" size="small" @click="openBiz(row)">
              {{ row.bizNo }}
            </el-button>
            <span v-else class="gig-mono">{{ row.bizNo || '-' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="生成时间" width="170">
          <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="关闭时间" width="170">
          <template #default="{ row }">{{ formatDateTime(row.closedAt) }}</template>
        </el-table-column>
        <el-table-column label="负责人" min-width="140">
          <template #default="{ row }">账号 #{{ row.ownerId ?? '-' }}</template>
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
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { PERM } from '@/constants/permissions'
import { AUDIT_BUSINESS_TYPE, TODO_STATUS, TODO_TYPE, labelOf, optionsOf } from '@/constants/enums'
import { queryTodos } from '@/api/notification'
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

const filters = reactive({ type: '', status: '', bizType: '', bizNo: '' })
const createdRange = ref([])

const typeOptions = optionsOf(TODO_TYPE)
const statusOptions = optionsOf(TODO_STATUS)
const bizTypeOptions = optionsOf(AUDIT_BUSINESS_TYPE)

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
      status: filters.status || undefined,
      bizType: filters.bizType || undefined,
      bizNo: filters.bizNo.trim() || undefined,
      createdFrom: createdRange.value?.[0] || undefined,
      createdTo: createdRange.value?.[1] || undefined
    }
    const result = await queryTodos(body, page.value, size.value)
    const pageData = result ?? emptyPage()
    rows.value = pageData.content ?? []
    total.value = pageData.totalElements ?? 0
  } finally {
    loading.value = false
  }
}

function resetFilters() {
  filters.type = ''
  filters.status = ''
  filters.bizType = ''
  filters.bizNo = ''
  createdRange.value = []
  page.value = 1
  reload()
}

onMounted(reload)
</script>

<style scoped>
.list-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
</style>
