<template>
  <div class="gig-page">
    <el-card shadow="never">
      <template #header>
        <div class="catalog-header">
          <span class="gig-section-title">产品、工序与故障分类</span>
          <el-button :loading="loadingProcess" @click="refreshProcesses">刷新工序</el-button>
        </div>
      </template>

      <el-alert
        v-if="!visiblePanels.length"
        type="info"
        :closable="false"
        title="当前账号没有产品与字典查询权限"
      />

      <el-tabs v-else v-model="activeTab">
        <el-tab-pane
          v-for="panel in visiblePanels"
          :key="panel.name"
          :label="panel.label"
          :name="panel.name"
        >
          <AssetTablePanel
            ref="panelRefs"
            :columns="panel.columns"
            :filters="panel.filters"
            :form-fields="panel.formFields"
            :search-props="panel.searchProps"
            :load="panel.load"
            :save="panel.save"
            :can-manage="panel.canManage"
          />
        </el-tab-pane>
      </el-tabs>
    </el-card>
  </div>
</template>

<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { useAuthStore } from '@/stores/auth'
import { PERM } from '@/constants/permissions'
import { ASSET_STATUS, optionsOf } from '@/constants/enums'
import {
  createFaultType,
  createProcess,
  createProduct,
  listFaultTypes,
  listProcesses,
  listProducts,
  updateFaultType,
  updateProcess,
  updateProduct
} from '@/api/catalog'
import AssetTablePanel from '@/components/AssetTablePanel.vue'

const auth = useAuthStore()

const activeTab = ref('product')
const loadingProcess = ref(false)
const processes = ref([])
const panelRefs = ref([])

const statusOptions = optionsOf(ASSET_STATUS)

const processMap = computed(() => new Map(processes.value.map((item) => [item.id, item])))

const processOptions = computed(() =>
  processes.value.map((item) => ({ value: item.id, label: `${item.code} ${item.name}` }))
)

function processLabel(processIds) {
  if (!Array.isArray(processIds) || !processIds.length) return '-'
  return processIds
    .map((id) => {
      const item = processMap.value.get(id)
      return item ? item.name : `工序 #${id}`
    })
    .join('、')
}

async function loadProcesses() {
  if (!auth.has(PERM.PROCESS_QUERY)) return
  loadingProcess.value = true
  try {
    processes.value = (await listProcesses()) ?? []
  } finally {
    loadingProcess.value = false
  }
}

// 产品列表需要工序名称做展示，首次加载前先保证工序已就绪，避免出现「工序 #id」。
let processReady = null
function ensureProcesses() {
  if (!processReady) {
    processReady = loadProcesses().catch(() => {})
  }
  return processReady
}

function refreshAllPanels() {
  for (const panel of panelRefs.value ?? []) {
    panel?.reload?.()
  }
}

async function refreshProcesses() {
  await loadProcesses()
  refreshAllPanels()
}

async function saveProduct(payload) {
  // 编辑时表单已带出原关联工序，整体替换即可；新建允许不选工序。
  const data = { ...payload, processIds: payload.processIds ?? [] }
  return payload.id == null ? createProduct(data) : updateProduct(data)
}

async function saveProcess(payload) {
  return payload.id == null ? createProcess(payload) : updateProcess(payload)
}

async function saveFaultType(payload) {
  return payload.id == null ? createFaultType(payload) : updateFaultType(payload)
}

const panelConfigs = computed(() => [
  {
    name: 'product',
    label: '调试产品',
    queryPerm: PERM.PRODUCT_QUERY,
    canManage: auth.has(PERM.PRODUCT_MANAGE),
    searchProps: ['code', 'model'],
    columns: [
      { prop: 'code', label: '产品编号', width: 140 },
      { prop: 'model', label: '产品型号', width: 200 },
      { prop: 'processLabel', label: '可用工序', width: 260 },
      { prop: 'status', label: '状态', type: 'status', width: 100 }
    ],
    filters: [{ prop: 'status', label: '状态', type: 'select', options: statusOptions }],
    formFields: [
      { prop: 'code', label: '产品编号', required: true, maxlength: 32 },
      { prop: 'model', label: '产品型号', required: true, maxlength: 100 },
      {
        prop: 'processIds',
        label: '可用工序',
        type: 'multiselect',
        options: processOptions.value,
        placeholder: '可不选'
      },
      { prop: 'status', label: '状态', type: 'select', options: statusOptions, defaultValue: 'ENABLED' }
    ],
    load: async (filters) => {
      await ensureProcesses()
      const rows = (await listProducts(filters.status)) ?? []
      return rows.map((row) => ({ ...row, processLabel: processLabel(row.processIds) }))
    },
    save: saveProduct
  },
  {
    name: 'process',
    label: '工序',
    queryPerm: PERM.PROCESS_QUERY,
    canManage: auth.has(PERM.PROCESS_MANAGE),
    searchProps: ['code', 'name'],
    columns: [
      { prop: 'code', label: '工序编号', width: 140 },
      { prop: 'name', label: '工序名称', width: 220 },
      { prop: 'status', label: '状态', type: 'status', width: 100 }
    ],
    filters: [{ prop: 'status', label: '状态', type: 'select', options: statusOptions }],
    formFields: [
      { prop: 'code', label: '工序编号', required: true, maxlength: 32 },
      { prop: 'name', label: '工序名称', required: true, maxlength: 100 },
      { prop: 'status', label: '状态', type: 'select', options: statusOptions, defaultValue: 'ENABLED' }
    ],
    load: (filters) => listProcesses(filters.status),
    save: saveProcess
  },
  {
    name: 'faultType',
    label: '故障分类',
    queryPerm: PERM.FAULT_TYPE_QUERY,
    canManage: auth.has(PERM.FAULT_TYPE_MANAGE),
    searchProps: ['code', 'name'],
    columns: [
      { prop: 'code', label: '分类编号', width: 140 },
      { prop: 'name', label: '分类名称', width: 220 },
      { prop: 'status', label: '状态', type: 'status', width: 100 }
    ],
    filters: [{ prop: 'status', label: '状态', type: 'select', options: statusOptions }],
    formFields: [
      { prop: 'code', label: '分类编号', required: true, maxlength: 32 },
      { prop: 'name', label: '分类名称', required: true, maxlength: 100 },
      { prop: 'status', label: '状态', type: 'select', options: statusOptions, defaultValue: 'ENABLED' }
    ],
    load: (filters) => listFaultTypes(filters.status),
    save: saveFaultType
  }
])

const visiblePanels = computed(() => panelConfigs.value.filter((panel) => auth.has(panel.queryPerm)))

watch(
  visiblePanels,
  (list) => {
    if (list.length && !list.some((panel) => panel.name === activeTab.value)) {
      activeTab.value = list[0].name
    }
  },
  { immediate: true }
)

onMounted(ensureProcesses)
</script>

<style scoped>
.catalog-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
</style>
