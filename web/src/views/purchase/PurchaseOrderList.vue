<template>
  <div class="gig-page">
    <el-card shadow="never">
      <template #header>
        <div class="list-header">
          <span class="gig-section-title">采购审批与跟进</span>
          <el-button @click="refresh">刷新</el-button>
        </div>
      </template>

      <el-alert type="info" :closable="false" style="margin-bottom: 12px">
        采购申请与驳回后重提由被派维修员在 App 端发起，确认领用也由原申请维修员本人在 App 端完成；
        本页负责任一审批、登记采购、登记到货与全流程跟进。驳回后重提会生成同采购组的新版本，旧版本明细与驳回原因全部保留。
      </el-alert>
      <el-alert v-if="peopleFailed" type="warning" :closable="false" style="margin-bottom: 12px"
                title="人员选项加载失败，点击刷新重试。仍可使用其他条件查询。" />

      <div class="gig-toolbar">
        <el-select v-model="filters.status" clearable placeholder="状态" style="width: 150px" @change="search">
          <el-option v-for="item in statusOptions" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
        <el-select v-model="filters.requesterId" filterable clearable placeholder="申请人" aria-label="申请人"
                   style="width: 180px" :loading="loadingPeople" @change="search">
          <el-option v-for="person in people.requesters" :key="person.id" :label="personLabel(person)" :value="person.id" />
        </el-select>
        <el-select v-model="filters.approverId" filterable clearable placeholder="审批人" aria-label="审批人"
                   style="width: 180px" :loading="loadingPeople" @change="search">
          <el-option v-for="person in people.approvers" :key="person.id" :label="personLabel(person)" :value="person.id" />
        </el-select>
        <el-input
          v-model="filters.keyword"
          clearable
          placeholder="采购号/组号/维修单号"
          style="width: 220px"
          @keyup.enter="search"
        />
        <el-input
          v-model="filters.itemKeyword"
          clearable
          placeholder="物品名称或规格"
          style="width: 180px"
          @keyup.enter="search"
        />
        <el-date-picker
          v-model="submittedRange"
          type="daterange"
          value-format="YYYY-MM-DD"
          start-placeholder="申请起"
          end-placeholder="申请止"
          style="width: 260px"
          @change="search"
        />
        <el-checkbox v-model="filters.latestOnly" @change="search">只看各组最新版本</el-checkbox>
        <el-button type="primary" @click="search">查询</el-button>
        <el-button @click="resetFilters">重置</el-button>
      </div>

      <el-table
        v-loading="loading"
        :data="rows"
        border
        size="small"
        :empty-text="queryFailed ? '采购单加载失败，请刷新重试' : '暂无采购单'"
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
          @size-change="search"
        />
      </div>
    </el-card>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { PURCHASE_APPROVAL_RESULT, PURCHASE_STATUS, optionsOf } from '@/constants/enums'
import { queryPurchasePeople, queryPurchases } from '@/api/purchase'
import { emptyPage } from '@/api/http'
import { formatDateTime, personName } from '@/utils/format'
import StatusTag from '@/components/StatusTag.vue'

const router = useRouter()

const loading = ref(false)
const queryFailed = ref(false)
const rows = ref([])
const total = ref(0)
const page = ref(1)
const size = ref(10)

const defaultFilters = () => ({ status: '', requesterId: null, approverId: null, keyword: '', itemKeyword: '', latestOnly: false })
const filters = reactive(defaultFilters())
const submittedRange = ref([])
const people = ref({ requesters: [], approvers: [] })
const loadingPeople = ref(false)
const peopleFailed = ref(false)
const personLabel = person => personName(person.snapshot, '账号') + ' #' + person.id

const statusOptions = optionsOf(PURCHASE_STATUS)

// 切换多个筛选条件时，避免慢请求把最新结果覆盖成上一次的列表。
let serial = 0
async function reload() {
  const id = ++serial
  loading.value = true
  try {
    const body = {
      status: filters.status || undefined,
      requesterId: filters.requesterId || undefined,
      approverId: filters.approverId || undefined,
      keyword: filters.keyword.trim() || undefined,
      itemKeyword: filters.itemKeyword.trim() || undefined,
      submittedFrom: submittedRange.value?.[0] || undefined,
      submittedTo: submittedRange.value?.[1] || undefined,
      latestOnly: filters.latestOnly ? true : undefined
    }
    const result = await queryPurchases(body, page.value, size.value)
    if (id !== serial) return
    const pageData = result ?? emptyPage()
    queryFailed.value = false
    rows.value = pageData.content ?? []
    total.value = pageData.totalElements ?? 0
  } catch {
    if (id !== serial) return
    queryFailed.value = true
    rows.value = []
    total.value = 0
  } finally {
    if (id === serial) loading.value = false
  }
}

async function refresh() {
  reload()
  if (loadingPeople.value) return
  loadingPeople.value = true
  try {
    people.value = await queryPurchasePeople()
    peopleFailed.value = false
    // 历史经办人即使停用仍可筛选。仅当权限或领用归属变化导致无可查记录时才清除失效条件。
    const removed = []
    if (filters.requesterId != null && !people.value.requesters.some(p => p.id === filters.requesterId)) {
      filters.requesterId = null
      removed.push('申请人')
    }
    if (filters.approverId != null && !people.value.approvers.some(p => p.id === filters.approverId)) {
      filters.approverId = null
      removed.push('审批人')
    }
    if (removed.length) {
      ElMessage.warning('所选' + removed.join('、') + '已不在可查范围，已清除对应筛选条件')
      search()
    }
  } catch {
    // 人员加载失败时仍允许按单号等条件查询，点击刷新可重新获取候选。
    peopleFailed.value = true
    people.value = { requesters: [], approvers: [] }
  } finally {
    loadingPeople.value = false
  }
}

function search() {
  page.value = 1
  reload()
}

function resetFilters() {
  Object.assign(filters, defaultFilters())
  submittedRange.value = []
  search()
}

function openDetail(row) {
  router.push({ name: 'PurchaseOrderDetail', params: { purchaseNo: row.purchaseNo } })
}

function openRepair(repairNo) {
  if (!repairNo) return
  router.push({ name: 'RepairOrderDetail', params: { repairNo } })
}

onMounted(refresh)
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
