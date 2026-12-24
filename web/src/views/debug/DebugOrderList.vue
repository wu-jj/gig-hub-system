<template>
  <div class="gig-page">
    <el-card shadow="never">
      <template #header>
        <div class="list-header">
          <span class="gig-section-title">调试单</span>
          <el-button
            v-if="canCreate"
            type="primary"
            @click="createVisible = true"
          >
            保存待准备
          </el-button>
        </div>
      </template>

      <el-alert v-if="isDirector && !canCreate" type="info" :closable="false" style="margin-bottom: 12px">
        保存待准备仅本车间主任可办理，当前账号未归属车间。
      </el-alert>

      <div class="gig-toolbar">
        <el-select v-model="filters.status" clearable placeholder="状态" style="width: 150px" @change="search">
          <el-option
            v-for="item in statusOptions"
            :key="item.value"
            :label="item.label"
            :value="item.value"
          />
        </el-select>
        <el-select
          v-model="filters.preparationStatus"
          clearable
          placeholder="准备状态"
          style="width: 150px"
          @change="search"
        >
          <el-option
            v-for="item in preparationOptions"
            :key="item.value"
            :label="item.label"
            :value="item.value"
          />
        </el-select>
        <el-input
          v-model="filters.keyword"
          clearable
          placeholder="单号/机台/产品/工序"
          style="width: 220px"
          @keyup.enter="search"
        />
        <el-date-picker
          v-model="dispatchedRange"
          type="daterange"
          value-format="YYYY-MM-DD"
          start-placeholder="首次派单起"
          end-placeholder="首次派单止"
          style="width: 260px"
          @change="search"
        />
        <el-date-picker
          v-model="createdRange"
          type="daterange"
          value-format="YYYY-MM-DD"
          start-placeholder="创建起"
          end-placeholder="创建止"
          style="width: 260px"
          @change="search"
        />
        <el-button type="primary" @click="search">查询</el-button>
        <el-button @click="resetFilters">重置</el-button>
      </div>

      <el-table
        v-loading="loading"
        :data="rows"
        border
        size="small"
        empty-text="暂无调试单"
        @row-click="openDetail"
      >
        <el-table-column prop="orderNo" label="调试单号" width="170" fixed="left" />
        <el-table-column label="状态" width="110">
          <template #default="{ row }">
            <StatusTag :map="DEBUG_STATUS" :value="row.status" />
          </template>
        </el-table-column>
        <el-table-column label="准备" width="90">
          <template #default="{ row }">
            <StatusTag :map="PREPARATION_STATUS" :value="row.preparationStatus" />
          </template>
        </el-table-column>
        <el-table-column label="日期" width="110">
          <template #default="{ row }">{{ formatDate(debugGroupDate(row)) }}</template>
        </el-table-column>
        <el-table-column prop="machineCode" label="机台号" width="120" />
        <el-table-column prop="machineName" label="机台名称" min-width="140" />
        <el-table-column prop="productModel" label="产品型号" min-width="150" />
        <el-table-column prop="processName" label="工序" min-width="120" />
        <el-table-column label="批次/轮次" width="110">
          <template #default="{ row }">
            {{ row.currentDispatchNo ?? 0 }} / {{ row.currentRoundNo ?? 0 }}
          </template>
        </el-table-column>
        <el-table-column label="返工/纠错" width="110">
          <template #default="{ row }">{{ row.reworkCount ?? 0 }} / {{ row.correctionCount ?? 0 }}</template>
        </el-table-column>
        <el-table-column prop="assigneeSnapshot" label="被派调试员" min-width="160">
          <template #default="{ row }">{{ personName(row.assigneeSnapshot) }}</template>
        </el-table-column>
        <el-table-column label="首次派单时间" width="170">
          <template #default="{ row }">{{ formatDateTime(row.firstDispatchedAt) }}</template>
        </el-table-column>
        <el-table-column label="期望完成时间" width="170">
          <template #default="{ row }">{{ formatDateTime(row.expectedAt) }}</template>
        </el-table-column>
      </el-table>

      <!-- 等查询返回后再挂载分页器，避免从详情返回时把原页码重置到第一页。 -->
      <div v-if="total > 0" class="gig-pager">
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

    <DebugOrderCreateDialog v-if="createVisible" v-model="createVisible" @saved="reload" />
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useAuthStore } from '@/stores/auth'
import { PERM } from '@/constants/permissions'
import {
  DEBUG_STATUS,
  PREPARATION_STATUS,
  optionsOf
} from '@/constants/enums'
import { queryDebugOrders } from '@/api/debug'
import { useOrderList } from '@/composables/useOrderList'
import { debugGroupDate, formatDate, formatDateTime, personName } from '@/utils/format'
import StatusTag from '@/components/StatusTag.vue'
import DebugOrderCreateDialog from './DebugOrderCreateDialog.vue'

const auth = useAuthStore()

const createVisible = ref(false)
const {
  filters, dispatchedRange, createdRange, page, size, loading, rows, total,
  reload, search, resetFilters, openOrder
} = useOrderList(queryDebugOrders, { status: '', preparationStatus: '', keyword: '' })

const statusOptions = optionsOf(DEBUG_STATUS)
const preparationOptions = optionsOf(PREPARATION_STATUS)

const isDirector = computed(() => auth.has(PERM.DEBUG_CREATE) && auth.roles.includes('车间主任') && !auth.roles.includes('超级管理员'))
const canCreate = computed(() => isDirector.value && auth.factoryId != null && auth.workshopId != null)

function openDetail(row) {
  openOrder({ name: 'DebugOrderDetail', params: { orderNo: row.orderNo } })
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
