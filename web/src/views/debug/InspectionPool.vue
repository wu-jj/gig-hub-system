<template>
  <div class="gig-page">
    <el-card shadow="never">
      <template #header>
        <div class="pool-header">
          <span class="gig-section-title">本车间待检池</span>
          <el-button @click="reload">刷新</el-button>
        </div>
      </template>

      <el-alert v-if="!isInspector" type="warning" :closable="false">
        待检池仅检验员可查询；领取与判定在 App 端办理，这里只做查看。
      </el-alert>

      <template v-else>
        <div class="gig-toolbar">
          <el-input
            v-model="filters.orderNo"
            clearable
            placeholder="调试单号"
            style="width: 180px"
            @keyup.enter="reload"
          />
          <el-select v-model="filters.claimState" clearable placeholder="领取状态" style="width: 150px" @change="reload">
            <el-option
              v-for="item in claimStateOptions"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
          <el-date-picker
            v-model="submittedRange"
            type="daterange"
            value-format="YYYY-MM-DD"
            start-placeholder="送检起"
            end-placeholder="送检止"
            style="width: 260px"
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
          empty-text="暂无待检任务"
          @row-click="openDetail"
        >
          <el-table-column prop="orderNo" label="调试单号" width="170" fixed="left" />
          <el-table-column prop="roundNo" label="轮次" width="70" />
          <el-table-column prop="dispatchNo" label="批次" width="70" />
          <el-table-column prop="machineCode" label="机台号" width="120" />
          <el-table-column prop="machineName" label="机台名称" min-width="140" />
          <el-table-column prop="productModel" label="产品型号" min-width="150" />
          <el-table-column prop="processName" label="工序" min-width="120" />
          <el-table-column prop="assigneeSnapshot" label="调试员" min-width="140">
            <template #default="{ row }">{{ personName(row.assigneeSnapshot) }}</template>
          </el-table-column>
          <el-table-column label="单据状态" width="110">
            <template #default="{ row }">
              <StatusTag :map="DEBUG_STATUS" :value="row.orderStatus" />
            </template>
          </el-table-column>
          <el-table-column label="领取状态" width="110">
            <template #default="{ row }">
              <el-tag :type="claimTagType(row.claimState)" size="small">
                {{ claimStateLabel(row.claimState) }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="claimedSnapshot" label="领取检验员" min-width="140">
            <template #default="{ row }">{{ personName(row.claimedSnapshot) }}</template>
          </el-table-column>
          <el-table-column label="送检时间" width="170">
            <template #default="{ row }">{{ formatDateTime(row.submittedAt) }}</template>
          </el-table-column>
          <el-table-column label="领取时间" width="170">
            <template #default="{ row }">{{ formatDateTime(row.claimedAt) }}</template>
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
      </template>
    </el-card>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { DEBUG_STATUS } from '@/constants/enums'
import { inspectionPool } from '@/api/debug'
import { emptyPage } from '@/api/http'
import { formatDateTime, personName } from '@/utils/format'
import StatusTag from '@/components/StatusTag.vue'

const auth = useAuthStore()
const router = useRouter()

const loading = ref(false)
const rows = ref([])
const total = ref(0)
const page = ref(1)
const size = ref(10)

const filters = reactive({ orderNo: '', claimState: '' })
const submittedRange = ref([])

const claimStateOptions = [
  { value: 'UNCLAIMED', label: '未领取' },
  { value: 'MINE', label: '本人已领取' }
]

// 服务端按检验员角色校验待检池，主任有入口权限但查询会被拒绝。
const isInspector = computed(() => (auth.roles ?? []).includes('检验员'))

function claimStateLabel(state) {
  if (state === 'UNCLAIMED') return '未领取'
  if (state === 'MINE') return '本人已领取'
  if (state === 'OTHER') return '他人已领取'
  return state ?? '-'
}

function claimTagType(state) {
  if (state === 'UNCLAIMED') return 'warning'
  if (state === 'MINE') return 'success'
  return 'info'
}

async function reload() {
  if (!isInspector.value) return
  loading.value = true
  try {
    const body = {
      orderNo: filters.orderNo.trim() || undefined,
      claimState: filters.claimState || undefined,
      submittedFrom: submittedRange.value?.[0] || undefined,
      submittedTo: submittedRange.value?.[1] || undefined
    }
    const result = await inspectionPool(body, page.value, size.value)
    const pageData = result ?? emptyPage()
    rows.value = pageData.content ?? []
    total.value = pageData.totalElements ?? 0
  } finally {
    loading.value = false
  }
}

function resetFilters() {
  filters.orderNo = ''
  filters.claimState = ''
  submittedRange.value = []
  page.value = 1
  reload()
}

function openDetail(row) {
  router.push({
    name: 'DebugOrderDetail',
    params: { orderNo: row.orderNo },
    query: { roundNo: String(row.roundNo ?? '') }
  })
}

onMounted(reload)
</script>

<style scoped>
.pool-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

:deep(.el-table__row) {
  cursor: pointer;
}
</style>
