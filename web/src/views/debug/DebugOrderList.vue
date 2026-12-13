<template>
  <div class="gig-page">
    <el-card shadow="never">
      <template #header>
        <div class="list-header">
          <span class="gig-section-title">调试单</span>
          <el-button
            v-if="auth.has(PERM.DEBUG_CREATE)"
            type="primary"
            :disabled="!canCreate"
            @click="openCreate"
          >
            保存待准备
          </el-button>
        </div>
      </template>

      <el-alert v-if="auth.has(PERM.DEBUG_CREATE) && !canCreate" type="info" :closable="false" style="margin-bottom: 12px">
        保存待准备仅本车间主任可办理，当前账号未归属车间。
      </el-alert>

      <div class="gig-toolbar">
        <el-select v-model="filters.status" clearable placeholder="状态" style="width: 150px" @change="reload">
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
          @change="reload"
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
          @keyup.enter="reload"
        />
        <el-date-picker
          v-model="dispatchedRange"
          type="daterange"
          value-format="YYYY-MM-DD"
          start-placeholder="首次派单起"
          end-placeholder="首次派单止"
          style="width: 260px"
          @change="reload"
        />
        <el-date-picker
          v-model="createdRange"
          type="daterange"
          value-format="YYYY-MM-DD"
          start-placeholder="创建起"
          end-placeholder="创建止"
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

    <el-dialog v-model="createVisible" title="保存待准备" width="560px">
      <el-form ref="createFormRef" :model="createForm" :rules="createRules" label-width="110px">
        <el-form-item label="机台" prop="machineId">
          <el-select v-model="createForm.machineId" filterable placeholder="本车间启用机台" style="width: 100%">
            <el-option
              v-for="item in machineOptions"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="产品" prop="productId">
          <el-select
            v-model="createForm.productId"
            filterable
            placeholder="启用产品"
            style="width: 100%"
            @change="onProductChange"
          >
            <el-option
              v-for="item in productOptions"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="工序" prop="processId">
          <el-select v-model="createForm.processId" filterable placeholder="启用工序" style="width: 100%">
            <el-option
              v-for="item in availableProcessOptions"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="程序说明">
          <el-input
            v-model="createForm.programDescription"
            type="textarea"
            :rows="2"
            maxlength="500"
            show-word-limit
            placeholder="程序版本、调试要点等，可不填"
          />
        </el-form-item>
        <el-form-item label="准备缺项" prop="preparationItems">
          <el-select
            v-model="createForm.preparationItems"
            multiple
            filterable
            allow-create
            default-first-option
            placeholder="至少选择一项，可直接输入自定义缺项"
            style="width: 100%"
          >
            <el-option v-for="item in PREPARATION_ITEMS" :key="item" :label="item" :value="item" />
          </el-select>
        </el-form-item>
        <el-form-item label="准备说明" prop="preparationDescription">
          <el-input
            v-model="createForm.preparationDescription"
            type="textarea"
            :rows="3"
            maxlength="500"
            show-word-limit
            placeholder="说明当前准备不足的情况，提交后进入主任准备待办"
          />
        </el-form-item>
        <el-form-item label="期望完成时间">
          <el-date-picker
            v-model="createForm.expectedAt"
            type="datetime"
            value-format="YYYY-MM-DDTHH:mm:ss"
            placeholder="可不填"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="createForm.remark" maxlength="500" placeholder="可不填" />
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitCreate">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { PERM } from '@/constants/permissions'
import {
  DEBUG_STATUS,
  PREPARATION_ITEMS,
  PREPARATION_STATUS,
  optionsOf
} from '@/constants/enums'
import { createDebugOrder, queryDebugOrders } from '@/api/debug'
import { listMachines } from '@/api/organization'
import { listProcesses, listProducts } from '@/api/catalog'
import { emptyPage } from '@/api/http'
import { newRequestId } from '@/utils/request-id'
import { debugGroupDate, formatDate, formatDateTime, personName } from '@/utils/format'
import StatusTag from '@/components/StatusTag.vue'

const auth = useAuthStore()
const router = useRouter()

const loading = ref(false)
const saving = ref(false)
const rows = ref([])
const total = ref(0)
const page = ref(1)
const size = ref(10)

const filters = reactive({ status: '', preparationStatus: '', keyword: '' })
const dispatchedRange = ref([])
const createdRange = ref([])

const statusOptions = optionsOf(DEBUG_STATUS)
const preparationOptions = optionsOf(PREPARATION_STATUS)

const machines = ref([])
const products = ref([])
const processes = ref([])

const createVisible = ref(false)
const createFormRef = ref()
const createForm = reactive({
  machineId: null,
  productId: null,
  processId: null,
  programDescription: '',
  preparationItems: [],
  preparationDescription: '',
  expectedAt: '',
  remark: ''
})

const createRules = {
  machineId: [{ required: true, message: '请选择机台', trigger: 'change' }],
  productId: [{ required: true, message: '请选择产品', trigger: 'change' }],
  processId: [{ required: true, message: '请选择工序', trigger: 'change' }],
  preparationItems: [{ type: 'array', required: true, message: '请至少选择一项缺项', trigger: 'change' }],
  preparationDescription: [{ required: true, message: '请填写准备说明', trigger: 'blur' }]
}

const canCreate = computed(() => auth.workshopId !== null && auth.workshopId !== undefined)

const machineOptions = computed(() =>
  machines.value.map((item) => ({
    value: item.id,
    label: `${item.code}${item.name ? ` ${item.name}` : ''}`
  }))
)

const productOptions = computed(() =>
  products.value.map((item) => ({ value: item.id, label: `${item.code} ${item.model}` }))
)

// 产品配置了可用工序时只展示这些工序，未配置时展示全部启用工序。
const availableProcessOptions = computed(() => {
  const product = products.value.find((item) => item.id === createForm.productId)
  const allowed = product?.processIds ?? []
  const list = allowed.length ? processes.value.filter((item) => allowed.includes(item.id)) : processes.value
  return list.map((item) => ({ value: item.id, label: `${item.code} ${item.name}` }))
})

function onProductChange() {
  createForm.processId = null
}

async function reload() {
  loading.value = true
  try {
    const body = {
      status: filters.status || undefined,
      preparationStatus: filters.preparationStatus || undefined,
      keyword: filters.keyword.trim() || undefined,
      dispatchedFrom: dispatchedRange.value?.[0] || undefined,
      dispatchedTo: dispatchedRange.value?.[1] || undefined,
      createdFrom: createdRange.value?.[0] || undefined,
      createdTo: createdRange.value?.[1] || undefined
    }
    const result = await queryDebugOrders(body, page.value, size.value)
    const pageData = result ?? emptyPage()
    rows.value = pageData.content ?? []
    total.value = pageData.totalElements ?? 0
  } finally {
    loading.value = false
  }
}

function resetFilters() {
  filters.status = ''
  filters.preparationStatus = ''
  filters.keyword = ''
  dispatchedRange.value = []
  createdRange.value = []
  page.value = 1
  reload()
}

function openDetail(row) {
  router.push({ name: 'DebugOrderDetail', params: { orderNo: row.orderNo } })
}

async function loadOptions() {
  if (auth.has(PERM.MACHINE_QUERY) && canCreate.value) {
    machines.value = (await listMachines(auth.workshopId, undefined, 'ENABLED').catch(() => [])) ?? []
  }
  if (auth.has(PERM.PRODUCT_QUERY)) {
    products.value = (await listProducts('ENABLED').catch(() => [])) ?? []
  }
  if (auth.has(PERM.PROCESS_QUERY)) {
    processes.value = (await listProcesses('ENABLED').catch(() => [])) ?? []
  }
}

function openCreate() {
  createForm.machineId = null
  createForm.productId = null
  createForm.processId = null
  createForm.programDescription = ''
  createForm.preparationItems = []
  createForm.preparationDescription = ''
  createForm.expectedAt = ''
  createForm.remark = ''
  createVisible.value = true
}

async function submitCreate() {
  if (!createFormRef.value) return
  const valid = await createFormRef.value.validate().catch(() => false)
  if (!valid) return

  saving.value = true
  try {
    const result = await createDebugOrder({
      requestId: newRequestId('DBG'),
      machineId: createForm.machineId,
      productId: createForm.productId,
      processId: createForm.processId,
      programDescription: createForm.programDescription.trim() || undefined,
      preparationItems: createForm.preparationItems,
      preparationDescription: createForm.preparationDescription.trim(),
      expectedAt: createForm.expectedAt || undefined,
      remark: createForm.remark.trim() || undefined
    })
    ElMessage.success(`已保存待准备：${result?.orderNo ?? ''}`)
    createVisible.value = false
    await reload()
  } finally {
    saving.value = false
  }
}

onMounted(() => {
  loadOptions()
  reload()
})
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
