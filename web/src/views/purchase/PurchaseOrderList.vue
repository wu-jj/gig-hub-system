<template>
  <div class="gig-page">
    <el-card shadow="never">
      <template #header>
        <div class="list-header">
          <span class="gig-section-title">采购审批与跟进</span>
          <el-button @click="reload">刷新</el-button>
        </div>
      </template>

      <el-alert type="info" :closable="false" style="margin-bottom: 12px">
        采购申请与驳回后重提由被派维修员在 App 端发起，确认领用也由原申请维修员本人在 App 端完成；
        本页负责任一审批、登记采购、登记到货与全流程跟进。驳回后重提会生成同采购组的新版本，旧版本明细与驳回原因全部保留。
      </el-alert>

      <div class="gig-toolbar">
        <el-select v-model="filters.status" clearable placeholder="状态" style="width: 150px" @change="reload">
          <el-option v-for="item in statusOptions" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
        <el-input
          v-model="filters.keyword"
          clearable
          placeholder="采购号/组号/维修单号"
          style="width: 220px"
          @keyup.enter="reload"
        />
        <el-input
          v-model="filters.itemKeyword"
          clearable
          placeholder="物品名称或规格"
          style="width: 180px"
          @keyup.enter="reload"
        />
        <el-date-picker
          v-model="submittedRange"
          type="daterange"
          value-format="YYYY-MM-DD"
          start-placeholder="申请起"
          end-placeholder="申请止"
          style="width: 260px"
          @change="reload"
        />
        <el-checkbox v-model="filters.latestOnly" @change="reload">只看各组最新版本</el-checkbox>
        <el-button type="primary" @click="reload">查询</el-button>
        <el-button @click="resetFilters">重置</el-button>
      </div>

      <el-table
        v-loading="loading"
        :data="rows"
        border
        size="small"
        empty-text="暂无采购单"
        @row-click="openDetail"
      >
        <el-table-column prop="purchaseNo" label="采购版本单号" width="180" fixed="left" />
        <el-table-column label="状态" width="110">
          <template #default="{ row }">
            <StatusTag :map="PURCHASE_STATUS" :value="row.status" />
          </template>
        </el-table-column>
        <el-table-column prop="groupNo" label="采购组号" width="170" />
        <el-table-column prop="version" label="版本" width="70" />
        <el-table-column label="关联维修单" width="180">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click.stop="openRepair(row.repairNo)">
              {{ row.repairNo }}
            </el-button>
          </template>
        </el-table-column>
        <el-table-column prop="requesterSnapshot" label="申请维修员" min-width="150">
          <template #default="{ row }">{{ personName(row.requesterSnapshot) }}</template>
        </el-table-column>
        <el-table-column label="申请时间" width="170">
          <template #default="{ row }">{{ formatDateTime(row.submittedAt) }}</template>
        </el-table-column>
        <el-table-column prop="itemCount" label="行数" width="70" />
        <el-table-column prop="itemSummary" label="物品摘要" min-width="240">
          <template #default="{ row }">{{ row.itemSummary || '-' }}</template>
        </el-table-column>
        <el-table-column label="审批决定" width="110">
          <template #default="{ row }">
            <StatusTag :map="PURCHASE_APPROVAL_RESULT" :value="row.approvalResult" />
          </template>
        </el-table-column>
        <el-table-column prop="approvalSnapshot" label="审批人" min-width="140">
          <template #default="{ row }">{{ personName(row.approvalSnapshot) }}</template>
        </el-table-column>
        <el-table-column label="审批时间" width="170">
          <template #default="{ row }">{{ formatDateTime(row.approvalAt) }}</template>
        </el-table-column>
        <el-table-column prop="procuringSnapshot" label="采购经办" min-width="140">
          <template #default="{ row }">{{ personName(row.procuringSnapshot) }}</template>
        </el-table-column>
        <el-table-column label="采购登记时间" width="170">
          <template #default="{ row }">{{ formatDateTime(row.procuringAt) }}</template>
        </el-table-column>
        <el-table-column label="到货时间" width="170">
          <template #default="{ row }">{{ formatDateTime(row.arrivedAt) }}</template>
        </el-table-column>
        <el-table-column label="领用时间" width="170">
          <template #default="{ row }">{{ formatDateTime(row.receivedAt) }}</template>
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
import { PURCHASE_APPROVAL_RESULT, PURCHASE_STATUS, optionsOf } from '@/constants/enums'
import { queryPurchases } from '@/api/purchase'
import { emptyPage } from '@/api/http'
import { formatDateTime, personName } from '@/utils/format'
import StatusTag from '@/components/StatusTag.vue'

const router = useRouter()

const loading = ref(false)
const rows = ref([])
const total = ref(0)
const page = ref(1)
const size = ref(10)

const filters = reactive({ status: '', keyword: '', itemKeyword: '', latestOnly: false })
const submittedRange = ref([])

const statusOptions = optionsOf(PURCHASE_STATUS)

async function reload() {
  loading.value = true
  try {
    const body = {
      status: filters.status || undefined,
      keyword: filters.keyword.trim() || undefined,
      itemKeyword: filters.itemKeyword.trim() || undefined,
      submittedFrom: submittedRange.value?.[0] || undefined,
      submittedTo: submittedRange.value?.[1] || undefined,
      latestOnly: filters.latestOnly ? true : undefined
    }
    const result = await queryPurchases(body, page.value, size.value)
    const pageData = result ?? emptyPage()
    rows.value = pageData.content ?? []
    total.value = pageData.totalElements ?? 0
  } finally {
    loading.value = false
  }
}

function resetFilters() {
  filters.status = ''
  filters.keyword = ''
  filters.itemKeyword = ''
  filters.latestOnly = false
  submittedRange.value = []
  page.value = 1
  reload()
}

function openDetail(row) {
  router.push({ name: 'PurchaseOrderDetail', params: { purchaseNo: row.purchaseNo } })
}

function openRepair(repairNo) {
  if (!repairNo) return
  router.push({ name: 'RepairOrderDetail', params: { repairNo } })
}

onMounted(reload)
</script>

<style scoped>
.list-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

:deep(.el-table__row) {
  cursor: pointer;
}
</style>
