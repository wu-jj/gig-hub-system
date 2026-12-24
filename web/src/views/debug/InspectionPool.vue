<template>
  <div class="gig-page">
    <el-card shadow="never">
      <template #header>
        <div class="pool-header">
          <span class="gig-section-title">本车间待检池</span>
          <el-button v-if="canView" :loading="loading" @click="reload">刷新</el-button>
        </div>
      </template>

      <el-alert v-if="!canView" type="warning" :closable="false">
        仅本车间主任和检验员可查看待检池。
      </el-alert>

      <template v-else>
        <el-alert type="info" :closable="false">
          {{ isDirector ? '可查看本车间未领取和已领取的任务。' : '可查看未领取和本人已领取的任务。' }}
          此页只读，领取与判定由检验员在 App 办理。
        </el-alert>
        <div class="gig-toolbar">
          <el-input
            v-model="filters.orderNo"
            clearable
            placeholder="调试单号"
            style="width: 180px"
            @keyup.enter="query"
          />
          <el-select v-model="filters.claimState" clearable placeholder="领取状态" style="width: 150px" @change="query">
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
            @change="query"
          />
          <el-button type="primary" @click="query">查询</el-button>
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
            @size-change="query"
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

// 主任只读本车间全部领取进度，检验员只跟踪本人已领取和可领任务。
const isDirector = computed(() => auth.roles.includes('车间主任'))
const canView = computed(() => isDirector.value || auth.roles.includes('检验员'))
const claimStateOptions = computed(() => [
  { value: 'UNCLAIMED', label: '未领取' },
  isDirector.value ? { value: 'CLAIMED', label: '已领取' } : { value: 'MINE', label: '本人已领取' }
])

function claimStateLabel(state) {
  if (state === 'UNCLAIMED') return '未领取'
  if (isDirector.value && (state === 'MINE' || state === 'OTHER')) return '已领取'
  if (state === 'MINE') return '本人已领取'
  if (state === 'OTHER') return '他人已领取'
  return state ?? '-'
}

function claimTagType(state) {
  if (state === 'UNCLAIMED') return 'warning'
  if (state === 'MINE' || state === 'OTHER') return 'success'
  return 'info'
}

// 连续切换领取状态或日期时，只展示最后一次查询的结果。
let querySerial = 0
async function reload() {
  if (!canView.value) return
  const serial = ++querySerial
  loading.value = true
  try {
    const body = {
      orderNo: filters.orderNo.trim() || undefined,
      claimState: filters.claimState || undefined,
      submittedFrom: submittedRange.value?.[0] || undefined,
      submittedTo: submittedRange.value?.[1] || undefined
    }
    const result = await inspectionPool(body, page.value, size.value)
    if (serial !== querySerial) return
    const pageData = result ?? emptyPage()
    rows.value = pageData.content ?? []
    total.value = pageData.totalElements ?? 0
  } finally {
    if (serial === querySerial) loading.value = false
  }
}

function query() {
  page.value = 1
  reload()
}

function resetFilters() {
  filters.orderNo = ''
  filters.claimState = ''
  submittedRange.value = []
  query()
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

.el-alert {
  margin-bottom: 12px;
}

:deep(.el-table__row) {
  cursor: pointer;
}
</style>
