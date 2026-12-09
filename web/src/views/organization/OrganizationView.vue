<template>
  <div class="gig-page">
    <el-card shadow="never">
      <template #header>
        <div class="org-header">
          <span class="gig-section-title">组织与设备台账</span>
          <el-button :loading="loadingOrg" @click="loadOrganization">刷新上级资料</el-button>
        </div>
      </template>

      <el-alert
        v-if="!visiblePanels.length"
        type="info"
        :closable="false"
        title="当前账号没有基础资料查询权限"
      />

      <el-tabs v-else v-model="activeTab">
        <el-tab-pane
          v-for="panel in visiblePanels"
          :key="panel.name"
          :label="panel.label"
          :name="panel.name"
        >
          <AssetTablePanel
            :columns="panel.columns"
            :filters="panel.filters"
            :form-fields="panel.formFields"
            :load="panel.load"
            :save="panel.save"
            :can-manage="panel.canManage"
            :required-filter="panel.requiredFilter"
            :required-filter-label="panel.requiredFilterLabel"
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
  createFactory,
  createFixture,
  createLine,
  createMachine,
  createWorkshop,
  listFactories,
  listFixtures,
  listLines,
  listMachines,
  listWorkshops,
  updateFactory,
  updateFixture,
  updateLine,
  updateMachine,
  updateWorkshop
} from '@/api/organization'
import AssetTablePanel from '@/components/AssetTablePanel.vue'

const auth = useAuthStore()

const activeTab = ref('factory')
const loadingOrg = ref(false)
const factories = ref([])
const workshops = ref([])
const lines = ref([])

const statusOptions = optionsOf(ASSET_STATUS)

const factoryMap = computed(() => new Map(factories.value.map((item) => [item.id, item])))
const workshopMap = computed(() => new Map(workshops.value.map((item) => [item.id, item])))
const lineMap = computed(() => new Map(lines.value.map((item) => [item.id, item])))

function assetLabel(map, id, fallbackPrefix) {
  if (id === null || id === undefined) return '-'
  const item = map.get(id)
  return item ? `${item.code} ${item.name}` : `${fallbackPrefix} #${id}`
}

function factoryName(id) {
  return assetLabel(factoryMap.value, id, '工厂')
}

function workshopName(id) {
  return assetLabel(workshopMap.value, id, '车间')
}

function lineName(id) {
  return assetLabel(lineMap.value, id, '产线')
}

const factoryOptions = computed(() =>
  factories.value.map((item) => ({ value: item.id, label: `${item.code} ${item.name}` }))
)

// 车间较多时带上工厂前缀，避免同名车间混淆。
const workshopOptions = computed(() =>
  workshops.value.map((item) => ({
    value: item.id,
    label:
      factories.value.length > 1
        ? `${factoryName(item.factoryId)} / ${item.code} ${item.name}`
        : `${item.code} ${item.name}`
  }))
)

function linesOfWorkshop(workshopId) {
  if (workshopId === null || workshopId === undefined) return []
  return lines.value
    .filter((item) => item.workshopId === workshopId)
    .map((item) => ({ value: item.id, label: `${item.code} ${item.name}` }))
}

async function loadOrganization() {
  loadingOrg.value = true
  try {
    if (auth.has(PERM.FACTORY_QUERY)) {
      factories.value = (await listFactories()) ?? []
    }
    if (auth.has(PERM.WORKSHOP_QUERY)) {
      const lists = await Promise.all(
        factories.value.map((factory) => listWorkshops(factory.id).catch(() => []))
      )
      workshops.value = lists.flat()
    }
    if (auth.has(PERM.LINE_QUERY)) {
      const lists = await Promise.all(
        workshops.value.map((workshop) => listLines(workshop.id).catch(() => []))
      )
      lines.value = lists.flat()
    }
  } finally {
    loadingOrg.value = false
  }
}

// 产线、机台、检具的所属工厂由车间推导，避免手工填错导致后端归属校验失败。
function withFactory(payload) {
  const workshop = workshopMap.value.get(payload.workshopId)
  return { ...payload, factoryId: workshop?.factoryId ?? payload.factoryId ?? null }
}

async function saveFactory(payload) {
  const result = payload.id == null ? await createFactory(payload) : await updateFactory(payload)
  await loadOrganization()
  return result
}

async function saveWorkshop(payload) {
  const result = payload.id == null ? await createWorkshop(payload) : await updateWorkshop(payload)
  await loadOrganization()
  return result
}

async function saveLine(payload) {
  const data = withFactory(payload)
  const result = payload.id == null ? await createLine(data) : await updateLine(data)
  await loadOrganization()
  return result
}

async function saveMachine(payload) {
  const data = withFactory(payload)
  const result = payload.id == null ? await createMachine(data) : await updateMachine(data)
  await loadOrganization()
  return result
}

async function saveFixture(payload) {
  const data = withFactory(payload)
  const result = payload.id == null ? await createFixture(data) : await updateFixture(data)
  await loadOrganization()
  return result
}

const panelConfigs = computed(() => [
  {
    name: 'factory',
    label: '工厂',
    queryPerm: PERM.FACTORY_QUERY,
    canManage: auth.has(PERM.FACTORY_MANAGE),
    columns: [
      { prop: 'code', label: '工厂编号', width: 140 },
      { prop: 'name', label: '工厂名称', width: 220 },
      { prop: 'status', label: '状态', type: 'status', width: 100 }
    ],
    filters: [{ prop: 'status', label: '状态', type: 'select', options: statusOptions }],
    formFields: [
      { prop: 'code', label: '工厂编号', required: true, maxlength: 32 },
      { prop: 'name', label: '工厂名称', required: true, maxlength: 100 },
      { prop: 'status', label: '状态', type: 'select', options: statusOptions, defaultValue: 'ENABLED' }
    ],
    requiredFilter: '',
    requiredFilterLabel: '',
    load: (filters) => listFactories(filters.status),
    save: saveFactory
  },
  {
    name: 'workshop',
    label: '车间',
    queryPerm: PERM.WORKSHOP_QUERY,
    canManage: auth.has(PERM.WORKSHOP_MANAGE),
    columns: [
      { prop: 'code', label: '车间编号', width: 140 },
      { prop: 'name', label: '车间名称', width: 200 },
      { prop: 'factoryName', label: '所属工厂', width: 200 },
      { prop: 'status', label: '状态', type: 'status', width: 100 }
    ],
    filters: [
      { prop: 'factoryId', label: '所属工厂', type: 'select', options: factoryOptions.value, required: true },
      { prop: 'status', label: '状态', type: 'select', options: statusOptions }
    ],
    formFields: [
      {
        prop: 'factoryId',
        label: '所属工厂',
        type: 'select',
        options: factoryOptions.value,
        required: true,
        // 后端不允许变更车间所属工厂，需要调整时停用后重新建档。
        disabled: (form, editing) => editing
      },
      { prop: 'code', label: '车间编号', required: true, maxlength: 32 },
      { prop: 'name', label: '车间名称', required: true, maxlength: 100 },
      { prop: 'status', label: '状态', type: 'select', options: statusOptions, defaultValue: 'ENABLED' }
    ],
    requiredFilter: 'factoryId',
    requiredFilterLabel: '所属工厂',
    load: async (filters) => {
      const rows = (await listWorkshops(filters.factoryId, filters.status)) ?? []
      return rows.map((row) => ({ ...row, factoryName: factoryName(row.factoryId) }))
    },
    save: saveWorkshop
  },
  {
    name: 'line',
    label: '产线',
    queryPerm: PERM.LINE_QUERY,
    canManage: auth.has(PERM.LINE_MANAGE),
    columns: [
      { prop: 'code', label: '产线编号', width: 140 },
      { prop: 'name', label: '产线名称', width: 200 },
      { prop: 'workshopName', label: '所属车间', width: 200 },
      { prop: 'status', label: '状态', type: 'status', width: 100 }
    ],
    filters: [
      { prop: 'workshopId', label: '所属车间', type: 'select', options: workshopOptions.value, required: true },
      { prop: 'status', label: '状态', type: 'select', options: statusOptions }
    ],
    formFields: [
      {
        prop: 'workshopId',
        label: '所属车间',
        type: 'select',
        options: workshopOptions.value,
        required: true,
        disabled: (form, editing) => editing
      },
      { prop: 'code', label: '产线编号', required: true, maxlength: 32 },
      { prop: 'name', label: '产线名称', required: true, maxlength: 100 },
      { prop: 'status', label: '状态', type: 'select', options: statusOptions, defaultValue: 'ENABLED' }
    ],
    requiredFilter: 'workshopId',
    requiredFilterLabel: '所属车间',
    load: async (filters) => {
      const rows = (await listLines(filters.workshopId, filters.status)) ?? []
      return rows.map((row) => ({
        ...row,
        factoryName: factoryName(row.factoryId),
        workshopName: workshopName(row.workshopId)
      }))
    },
    save: saveLine
  },
  {
    name: 'machine',
    label: '机台',
    queryPerm: PERM.MACHINE_QUERY,
    canManage: auth.has(PERM.MACHINE_MANAGE),
    columns: [
      { prop: 'code', label: '机台号', width: 140 },
      { prop: 'name', label: '机台名称', width: 180 },
      { prop: 'lineName', label: '所属产线', width: 180 },
      { prop: 'workshopName', label: '所属车间', width: 180 },
      { prop: 'status', label: '状态', type: 'status', width: 100 }
    ],
    filters: [
      { prop: 'workshopId', label: '所属车间', type: 'select', options: workshopOptions.value, required: true },
      { prop: 'status', label: '状态', type: 'select', options: statusOptions }
    ],
    formFields: [
      {
        prop: 'workshopId',
        label: '所属车间',
        type: 'select',
        options: workshopOptions.value,
        required: true,
        disabled: (form, editing) => editing,
        // 换车间后原产线不再属于该车间，必须重新选择。
        onChange: (form) => {
          form.lineId = undefined
        }
      },
      {
        prop: 'lineId',
        label: '所属产线',
        type: 'select',
        placeholder: '可不填',
        options: (form) => linesOfWorkshop(form.workshopId)
      },
      {
        prop: 'code',
        label: '机台号',
        required: true,
        maxlength: 32,
        placeholder: '照片水印使用'
      },
      { prop: 'name', label: '机台名称', maxlength: 100 },
      { prop: 'status', label: '状态', type: 'select', options: statusOptions, defaultValue: 'ENABLED' }
    ],
    requiredFilter: 'workshopId',
    requiredFilterLabel: '所属车间',
    load: async (filters) => {
      const rows = (await listMachines(filters.workshopId, undefined, filters.status)) ?? []
      return rows.map((row) => ({
        ...row,
        factoryName: factoryName(row.factoryId),
        workshopName: workshopName(row.workshopId),
        lineName: lineName(row.lineId)
      }))
    },
    save: saveMachine
  },
  {
    name: 'fixture',
    label: '检具',
    queryPerm: PERM.FIXTURE_QUERY,
    canManage: auth.has(PERM.FIXTURE_MANAGE),
    columns: [
      { prop: 'code', label: '检具编号', width: 140 },
      { prop: 'name', label: '检具名称', width: 200 },
      { prop: 'station', label: '所在工位', width: 160 },
      { prop: 'workshopName', label: '所属车间', width: 200 },
      { prop: 'status', label: '状态', type: 'status', width: 100 }
    ],
    filters: [
      { prop: 'workshopId', label: '所属车间', type: 'select', options: workshopOptions.value, required: true },
      { prop: 'status', label: '状态', type: 'select', options: statusOptions }
    ],
    formFields: [
      {
        prop: 'workshopId',
        label: '所属车间',
        type: 'select',
        options: workshopOptions.value,
        required: true,
        disabled: (form, editing) => editing
      },
      { prop: 'code', label: '检具编号', required: true, maxlength: 32 },
      { prop: 'name', label: '检具名称', required: true, maxlength: 100 },
      { prop: 'station', label: '所在工位', maxlength: 100 },
      { prop: 'status', label: '状态', type: 'select', options: statusOptions, defaultValue: 'ENABLED' }
    ],
    requiredFilter: 'workshopId',
    requiredFilterLabel: '所属车间',
    load: async (filters) => {
      const rows = (await listFixtures(filters.workshopId, filters.status)) ?? []
      return rows.map((row) => ({
        ...row,
        factoryName: factoryName(row.factoryId),
        workshopName: workshopName(row.workshopId)
      }))
    },
    save: saveFixture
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

onMounted(loadOrganization)
</script>

<style scoped>
.org-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
</style>
