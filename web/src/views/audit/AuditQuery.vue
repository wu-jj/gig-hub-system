<template>
  <div class="gig-page">
    <el-card shadow="never">
      <template #header>
        <div class="list-header">
          <span class="gig-section-title">审计流水</span>
          <el-button @click="reload">刷新</el-button>
        </div>
      </template>

      <el-alert type="info" :closable="false" style="margin-bottom: 12px">
        业务事件流水为 append-only，任何角色不可删改；仅超级管理员可检索。业务生效时间与服务器接收时间分别记录，弱网补传时两者可能不一致。
      </el-alert>

      <div class="gig-toolbar">
        <el-select v-model="filters.businessType" clearable placeholder="业务域" style="width: 130px" @change="reload">
          <el-option v-for="item in businessTypeOptions" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
        <el-input
          v-model="filters.businessNo"
          clearable
          placeholder="业务单号（精确）"
          style="width: 200px"
          @keyup.enter="reload"
        />
        <el-select v-model="filters.action" clearable placeholder="动作" style="width: 170px" @change="reload">
          <el-option v-for="item in actionOptions" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
        <el-input-number
          v-model="filters.operatorId"
          :min="1"
          :controls="false"
          placeholder="操作人标识"
          style="width: 140px"
          @change="reload"
        />
        <el-date-picker
          v-model="occurredRange"
          type="datetimerange"
          value-format="YYYY-MM-DDTHH:mm:ss"
          start-placeholder="生效起"
          end-placeholder="生效止"
          style="width: 340px"
          @change="reload"
        />
        <el-button type="primary" @click="reload">查询</el-button>
        <el-button @click="resetFilters">重置</el-button>
      </div>

      <el-table v-loading="loading" :data="rows" border size="small" empty-text="暂无审计流水">
        <el-table-column type="expand">
          <template #default="{ row }">
            <div class="audit-detail">
              <div class="gig-detail-label">操作流水：{{ row.operationNo }}</div>
              <div class="gig-detail-label">客户端请求标识：{{ row.requestId || '-' }}</div>
              <div class="gig-detail-label">关联原记录：{{ row.targetRecord || '-' }}</div>
              <div class="gig-detail-label">动作产生的新单号或新轮次：{{ row.newBizNo || '-' }}</div>
              <div class="gig-detail-label">服务器接收时间：{{ formatDateTime(row.receivedAt) }}</div>
              <div class="gig-detail-label">补充明细：</div>
              <pre class="audit-raw">{{ row.detail || '-' }}</pre>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="operationNo" label="操作流水" width="160" />
        <el-table-column label="业务生效时间" width="170">
          <template #default="{ row }">{{ formatDateTime(row.occurredAt) }}</template>
        </el-table-column>
        <el-table-column label="业务域" width="100">
          <template #default="{ row }">{{ labelOf(AUDIT_BUSINESS_TYPE, row.businessType) }}</template>
        </el-table-column>
        <el-table-column label="业务单号" width="190">
          <template #default="{ row }">
            <el-button v-if="canOpen(row)" link type="primary" size="small" @click="openBiz(row)">
              {{ row.businessNo }}
            </el-button>
            <span v-else class="gig-mono">{{ row.businessNo || '-' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="动作" width="150">
          <template #default="{ row }">{{ actionLabel(row.action) }}</template>
        </el-table-column>
        <el-table-column label="状态变化" min-width="200">
          <template #default="{ row }">
            <span v-if="row.previousState || row.nextState">
              {{ stateLabel(row.previousState) }} → {{ stateLabel(row.nextState) }}
            </span>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column prop="reason" label="原因说明" min-width="200">
          <template #default="{ row }">{{ row.reason || '-' }}</template>
        </el-table-column>
        <el-table-column label="操作人" min-width="160">
          <template #default="{ row }">
            {{ row.operatorSnapshot || `账号 #${row.operatorId ?? '-'}` }}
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
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { PERM } from '@/constants/permissions'
import {
  AUDIT_ACTION,
  AUDIT_BUSINESS_TYPE,
  DEBUG_STATUS,
  PURCHASE_STATUS,
  REPAIR_STATUS,
  labelOf,
  optionsOf
} from '@/constants/enums'
import { queryAudit } from '@/api/audit'
import { emptyPage } from '@/api/http'
import { formatDateTime } from '@/utils/format'

const auth = useAuthStore()
const router = useRouter()

const loading = ref(false)
const rows = ref([])
const total = ref(0)
const page = ref(1)
const size = ref(10)

const filters = reactive({ businessType: '', businessNo: '', action: '', operatorId: undefined })
const occurredRange = ref([])

const businessTypeOptions = optionsOf(AUDIT_BUSINESS_TYPE)
const actionOptions = Object.entries(AUDIT_ACTION).map(([value, label]) => ({ value, label }))

// 业务域到详情路由与所需权限的映射；附件、账号等域无详情页，只展示单号。
const BIZ_TARGETS = {
  DEBUG: { name: 'DebugOrderDetail', param: 'orderNo', perm: PERM.DEBUG_DETAIL },
  REPAIR: { name: 'RepairOrderDetail', param: 'repairNo', perm: PERM.REPAIR_DETAIL },
  PURCHASE: { name: 'PurchaseOrderDetail', param: 'purchaseNo', perm: PERM.PURCHASE_DETAIL }
}

function actionLabel(action) {
  return AUDIT_ACTION[action] ?? action ?? '-'
}

// 审计里的状态值可能是调试、维修或采购状态，依次尝试解析。
function stateLabel(state) {
  if (!state) return '-'
  return DEBUG_STATUS[state]?.label ?? REPAIR_STATUS[state]?.label ?? PURCHASE_STATUS[state]?.label ?? state
}

function canOpen(row) {
  const target = BIZ_TARGETS[row.businessType]
  return !!target && !!row.businessNo && auth.has(target.perm)
}

function openBiz(row) {
  const target = BIZ_TARGETS[row.businessType]
  if (!target || !row.businessNo) return
  router.push({ name: target.name, params: { [target.param]: row.businessNo } })
}

async function reload() {
  loading.value = true
  try {
    const body = {
      businessType: filters.businessType || undefined,
      businessNo: filters.businessNo.trim() || undefined,
      action: filters.action || undefined,
      operatorId: filters.operatorId ?? undefined,
      occurredFrom: occurredRange.value?.[0] || undefined,
      occurredTo: occurredRange.value?.[1] || undefined
    }
    const result = await queryAudit(body, page.value, size.value)
    const pageData = result ?? emptyPage()
    rows.value = pageData.content ?? []
    total.value = pageData.totalElements ?? 0
  } finally {
    loading.value = false
  }
}

function resetFilters() {
  filters.businessType = ''
  filters.businessNo = ''
  filters.action = ''
  filters.operatorId = undefined
  occurredRange.value = []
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

.audit-detail {
  padding: 8px 24px;
  line-height: 1.8;
}

.audit-raw {
  margin: 4px 0 0;
  padding: 8px;
  background: #f7f8fa;
  border-radius: 4px;
  font-size: 12px;
  white-space: pre-wrap;
  word-break: break-all;
}
</style>
