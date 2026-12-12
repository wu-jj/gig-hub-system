<template>
  <div class="gig-page">
    <el-card shadow="never">
      <template #header>
        <div class="list-header">
          <span class="gig-section-title">维修单</span>
          <el-button
            v-if="auth.has(PERM.REPAIR_CREATE)"
            type="primary"
            :disabled="!canCreate"
            @click="openCreate"
          >
            报修派工
          </el-button>
        </div>
      </template>

      <el-alert v-if="auth.has(PERM.REPAIR_CREATE) && !canCreate" type="info" :closable="false" style="margin-bottom: 12px">
        报修派工仅本车间主任可办理，当前账号未归属车间。
      </el-alert>

      <div class="gig-toolbar">
        <el-select v-model="filters.status" clearable placeholder="状态" style="width: 150px" @change="reload">
          <el-option v-for="item in statusOptions" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
        <el-select v-model="filters.objectType" clearable placeholder="报修对象" style="width: 130px" @change="reload">
          <el-option
            v-for="item in objectTypeOptions"
            :key="item.value"
            :label="item.label"
            :value="item.value"
          />
        </el-select>
        <el-select v-model="filters.urgency" clearable placeholder="紧急程度" style="width: 130px" @change="reload">
          <el-option v-for="item in urgencyOptions" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
        <el-select v-model="filters.faultType" clearable placeholder="故障分类" style="width: 160px" @change="reload">
          <el-option v-for="item in faultTypes" :key="item.code" :label="item.name" :value="item.code" />
        </el-select>
        <el-input
          v-model="filters.keyword"
          clearable
          placeholder="单号/对象/故障说明"
          style="width: 220px"
          @keyup.enter="reload"
        />
        <el-date-picker
          v-model="dispatchedRange"
          type="daterange"
          value-format="YYYY-MM-DD"
          start-placeholder="派工起"
          end-placeholder="派工止"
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
        empty-text="暂无维修单"
        @row-click="openDetail"
      >
        <el-table-column prop="repairNo" label="维修单号" width="170" fixed="left" />
        <el-table-column label="状态" width="110">
          <template #default="{ row }">
            <StatusTag :map="REPAIR_STATUS" :value="row.status" />
          </template>
        </el-table-column>
        <el-table-column label="督办" width="105">
          <template #default="{ row }">
            <el-tag v-if="row.escalationLevel" type="warning">已升级 {{ row.escalationLevel }} 级</el-tag>
            <span v-else>—</span>
          </template>
        </el-table-column>
        <el-table-column label="对象" width="90">
          <template #default="{ row }">{{ labelOf(REPAIR_OBJECT_TYPE, row.objectType) }}</template>
        </el-table-column>
        <el-table-column prop="objectCode" label="对象编号" width="130" />
        <el-table-column prop="objectName" label="对象名称" min-width="150" />
        <el-table-column prop="station" label="工位" width="120">
          <template #default="{ row }">{{ row.station || '-' }}</template>
        </el-table-column>
        <el-table-column prop="faultType" label="故障分类" width="130">
          <template #default="{ row }">{{ row.faultType || '-' }}</template>
        </el-table-column>
        <el-table-column prop="faultDescription" label="故障说明" min-width="200" />
        <el-table-column label="紧急" width="80">
          <template #default="{ row }">
            <StatusTag :map="REPAIR_URGENCY" :value="row.urgency" />
          </template>
        </el-table-column>
        <el-table-column label="派工方式" width="90">
          <template #default="{ row }">{{ labelOf(ASSIGN_TYPE, row.assignType) }}</template>
        </el-table-column>
        <el-table-column prop="assigneeSnapshot" label="被派维修员" min-width="150">
          <template #default="{ row }">{{ personName(row.assigneeSnapshot) }}</template>
        </el-table-column>
        <el-table-column prop="currentRoundNo" label="轮次" width="70" />
        <el-table-column prop="reworkCount" label="返工" width="70" />
        <el-table-column label="派工时间" width="170">
          <template #default="{ row }">{{ formatDateTime(row.dispatchedAt) }}</template>
        </el-table-column>
        <el-table-column label="期望修复时间" width="170">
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

    <el-dialog v-model="createVisible" title="报修派工" width="580px">
      <el-form ref="createFormRef" :model="createForm" :rules="createRules" label-width="110px">
        <el-form-item label="报修对象" prop="objectType">
          <el-radio-group v-model="createForm.objectType" @change="onObjectTypeChange">
            <el-radio value="EQUIPMENT">设备</el-radio>
            <el-radio value="FIXTURE">检具</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="createForm.objectType === 'EQUIPMENT'" label="机台" prop="machineId">
          <el-select v-model="createForm.machineId" filterable placeholder="本车间启用机台" style="width: 100%">
            <el-option
              v-for="item in machineOptions"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item v-else label="检具" prop="fixtureAssetId">
          <el-select
            v-model="createForm.fixtureAssetId"
            filterable
            placeholder="本车间启用检具"
            style="width: 100%"
            @change="onFixtureChange"
          >
            <el-option
              v-for="item in fixtureOptions"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item v-if="createForm.objectType === 'FIXTURE'" label="所在工位" prop="station">
          <el-input v-model="createForm.station" maxlength="100" placeholder="照片水印使用，必填" />
        </el-form-item>
        <el-form-item label="故障说明" prop="faultDescription">
          <el-input
            v-model="createForm.faultDescription"
            type="textarea"
            :rows="3"
            maxlength="500"
            show-word-limit
            placeholder="描述故障现象"
          />
        </el-form-item>
        <el-form-item label="故障分类">
          <el-select v-model="createForm.faultType" clearable placeholder="可不选" style="width: 100%">
            <el-option v-for="item in faultTypes" :key="item.code" :label="item.name" :value="item.code" />
          </el-select>
        </el-form-item>
        <el-form-item label="紧急程度" prop="urgency">
          <el-radio-group v-model="createForm.urgency">
            <el-radio value="NORMAL">一般</el-radio>
            <el-radio value="URGENT">紧急</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="期望修复时间">
          <el-date-picker
            v-model="createForm.expectedAt"
            type="datetime"
            value-format="YYYY-MM-DDTHH:mm:ss"
            placeholder="可不填"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="派工方式" prop="assignType">
          <el-radio-group v-model="createForm.assignType">
            <el-radio value="DESIGNATED">指定</el-radio>
            <el-radio value="RANDOM">随机</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="createForm.assignType === 'DESIGNATED'" label="被派维修员" prop="assigneeId">
          <el-select v-model="createForm.assigneeId" filterable placeholder="本车间启用维修员" style="width: 100%">
            <el-option
              v-for="item in candidates"
              :key="item.id"
              :label="candidateLabel(item)"
              :value="item.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item v-if="createForm.assignType === 'DESIGNATED' && createForm.assigneeId && auth.has(PERM.SHIFT_QUERY)" label="目标班次">
          <RepairShiftSelect v-model="createForm.scheduleId" :employee-id="createForm.assigneeId" :workshop-id="auth.workshopId" />
        </el-form-item>
        <el-form-item label="关联原单">
          <el-input v-model.trim="createForm.relatedRepairNo" maxlength="32" placeholder="同一设备故障复发时填写原结单号" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="createForm.remark" maxlength="500" placeholder="可不填" />
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitCreate">确认派工</el-button>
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
  ASSIGN_TYPE,
  REPAIR_OBJECT_TYPE,
  REPAIR_STATUS,
  REPAIR_URGENCY,
  labelOf,
  optionsOf
} from '@/constants/enums'
import { createRepairOrder, queryRepairOrders, repairCandidates } from '@/api/repair'
import { listFixtures, listMachines } from '@/api/organization'
import { listFaultTypes } from '@/api/catalog'
import { emptyPage } from '@/api/http'
import { requestForForm } from '@/utils/request-id'
import RepairShiftSelect from './RepairShiftSelect.vue'
import { formatDateTime, personName } from '@/utils/format'
import StatusTag from '@/components/StatusTag.vue'

const auth = useAuthStore()
const router = useRouter()

const loading = ref(false)
const saving = ref(false)
const rows = ref([])
const total = ref(0)
const page = ref(1)
const size = ref(10)

const filters = reactive({ status: '', objectType: '', urgency: '', faultType: '', keyword: '' })
const dispatchedRange = ref([])

const statusOptions = optionsOf(REPAIR_STATUS)
const objectTypeOptions = optionsOf(REPAIR_OBJECT_TYPE)
const urgencyOptions = optionsOf(REPAIR_URGENCY)

const machines = ref([])
const fixtures = ref([])
const faultTypes = ref([])
const candidates = ref([])

let createRequest
const createVisible = ref(false)
const createFormRef = ref()
const createForm = reactive({
  objectType: 'EQUIPMENT',
  machineId: null,
  fixtureAssetId: null,
  station: '',
  faultDescription: '',
  faultType: '',
  urgency: 'NORMAL',
  expectedAt: '',
  assignType: 'DESIGNATED',
  assigneeId: null,
  scheduleId: null,
  relatedRepairNo: '',
  remark: ''
})

const canCreate = computed(() => auth.workshopId !== null && auth.workshopId !== undefined)

const machineOptions = computed(() =>
  machines.value.map((item) => ({
    value: item.id,
    label: `${item.code}${item.name ? ` ${item.name}` : ''}`
  }))
)

const fixtureOptions = computed(() =>
  fixtures.value.map((item) => ({
    value: item.id,
    label: `${item.code} ${item.name}${item.station ? `（${item.station}）` : ''}`
  }))
)

const createRules = computed(() => {
  const rules = {
    objectType: [{ required: true, message: '请选择报修对象', trigger: 'change' }],
    faultDescription: [{ required: true, message: '请填写故障说明', trigger: 'blur' }],
    urgency: [{ required: true, message: '请选择紧急程度', trigger: 'change' }],
    assignType: [{ required: true, message: '请选择派工方式', trigger: 'change' }],
    assigneeId: [{ required: true, message: '请选择被派维修员', trigger: 'change' }]
  }
  if (createForm.objectType === 'EQUIPMENT') {
    rules.machineId = [{ required: true, message: '请选择机台', trigger: 'change' }]
  } else {
    rules.fixtureAssetId = [{ required: true, message: '请选择检具', trigger: 'change' }]
    rules.station = [{ required: true, message: '请填写所在工位', trigger: 'blur' }]
  }
  return rules
})

function candidateLabel(item) {
  const parts = [item.employeeNo, item.displayName].filter(Boolean)
  return parts.length ? parts.join(' · ') : item.username
}

function onObjectTypeChange() {
  createForm.machineId = null
  createForm.fixtureAssetId = null
  createForm.station = ''
}

function onFixtureChange(fixtureId) {
  const fixture = fixtures.value.find((item) => item.id === fixtureId)
  createForm.station = fixture?.station ?? ''
}

async function reload() {
  loading.value = true
  try {
    const body = {
      status: filters.status || undefined,
      objectType: filters.objectType || undefined,
      urgency: filters.urgency || undefined,
      faultType: filters.faultType || undefined,
      keyword: filters.keyword.trim() || undefined,
      dispatchedFrom: dispatchedRange.value?.[0] || undefined,
      dispatchedTo: dispatchedRange.value?.[1] || undefined
    }
    const result = await queryRepairOrders(body, page.value, size.value)
    const pageData = result ?? emptyPage()
    rows.value = pageData.content ?? []
    total.value = pageData.totalElements ?? 0
  } finally {
    loading.value = false
  }
}

function resetFilters() {
  filters.status = ''
  filters.objectType = ''
  filters.urgency = ''
  filters.faultType = ''
  filters.keyword = ''
  dispatchedRange.value = []
  page.value = 1
  reload()
}

function openDetail(row) {
  router.push({ name: 'RepairOrderDetail', params: { repairNo: row.repairNo } })
}

async function loadOptions() {
  if (canCreate.value && auth.has(PERM.MACHINE_QUERY)) {
    machines.value = (await listMachines(auth.workshopId, undefined, 'ENABLED').catch(() => [])) ?? []
  }
  if (canCreate.value && auth.has(PERM.FIXTURE_QUERY)) {
    fixtures.value = (await listFixtures(auth.workshopId, 'ENABLED').catch(() => [])) ?? []
  }
  if (auth.has(PERM.FAULT_TYPE_QUERY)) {
    faultTypes.value = (await listFaultTypes('ENABLED').catch(() => [])) ?? []
  }
}

async function openCreate() {
  createForm.objectType = 'EQUIPMENT'
  createForm.machineId = null
  createForm.fixtureAssetId = null
  createForm.station = ''
  createForm.faultDescription = ''
  createForm.faultType = ''
  createForm.urgency = 'NORMAL'
  createForm.expectedAt = ''
  createForm.assignType = 'DESIGNATED'
  createRequest = requestForForm('REPCREATE')
  createForm.assigneeId = null
  createForm.scheduleId = null
  createForm.relatedRepairNo = ''
  createForm.remark = ''
  if (auth.has(PERM.REPAIR_CANDIDATES)) {
    candidates.value = (await repairCandidates().catch(() => [])) ?? []
  }
  createVisible.value = true
}

async function submitCreate() {
  if (!createFormRef.value) return
  const valid = await createFormRef.value.validate().catch(() => false)
  if (!valid) return

  const isEquipment = createForm.objectType === 'EQUIPMENT'
  saving.value = true
  try {
    const result = await createRepairOrder(createRequest({
      objectType: createForm.objectType,
      machineId: isEquipment ? createForm.machineId : undefined,
      fixtureAssetId: isEquipment ? undefined : createForm.fixtureAssetId,
      station: createForm.station.trim() || undefined,
      faultDescription: createForm.faultDescription.trim(),
      faultType: createForm.faultType || undefined,
      urgency: createForm.urgency,
      expectedAt: createForm.expectedAt || undefined,
      assignType: createForm.assignType,
      assigneeId: createForm.assignType === 'DESIGNATED' ? createForm.assigneeId : undefined,
      scheduleId: createForm.assignType === 'DESIGNATED' ? createForm.scheduleId || undefined : undefined,
      relatedRepairNo: createForm.relatedRepairNo || undefined,
      remark: createForm.remark.trim() || undefined
    }))
    ElMessage.success(`已报修派工：${result?.repairNo ?? ''}`)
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
