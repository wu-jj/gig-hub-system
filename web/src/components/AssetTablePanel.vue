<template>
  <div>
    <div class="gig-toolbar">
      <template v-for="filter in filters" :key="filter.prop">
        <el-select
          v-if="filter.type === 'select'"
          v-model="filterValues[filter.prop]"
          :placeholder="filter.label"
          clearable
          style="width: 180px"
          @change="reload"
        >
          <el-option
            v-for="opt in filter.options"
            :key="opt.value"
            :label="opt.label"
            :value="opt.value"
          />
        </el-select>
      </template>

      <el-input
        v-model="keyword"
        placeholder="按编号或名称搜索"
        clearable
        style="width: 220px"
      />

      <span class="gig-toolbar-spacer" />

      <el-button v-if="canManage" type="primary" :disabled="!canCreate" @click="openCreate">
        新增
      </el-button>
      <el-button @click="reload">刷新</el-button>
    </div>

    <el-alert v-if="!canCreate && canManage" type="info" :closable="false" style="margin-bottom: 12px">
      请先在上方选择{{ requiredFilterLabel }}，再新增。
    </el-alert>

    <el-table v-loading="loading" :data="filtered" border size="small" empty-text="暂无数据">
      <el-table-column
        v-for="col in columns"
        :key="col.prop"
        :prop="col.prop"
        :label="col.label"
        :min-width="col.width ?? 120"
      >
        <template #default="{ row }">
          <StatusTag v-if="col.type === 'status'" :map="ASSET_STATUS" :value="row[col.prop]" />
          <span v-else>{{ row[col.prop] ?? '-' }}</span>
        </template>
      </el-table-column>

      <el-table-column v-if="canManage" label="操作" width="90" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog v-model="dialogVisible" :title="editing ? '编辑' : '新增'" width="460px">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="110px">
        <el-form-item
          v-for="field in formFields"
          :key="field.prop"
          :label="field.label"
          :prop="field.prop"
        >
          <el-select
            v-if="field.type === 'select' || field.type === 'multiselect'"
            v-model="form[field.prop]"
            :multiple="field.type === 'multiselect'"
            :placeholder="field.placeholder ?? '请选择'"
            style="width: 100%"
            :disabled="field.disabled?.(form, editing)"
            @change="field.onChange?.(form)"
          >
            <el-option
              v-for="opt in fieldOptions(field)"
              :key="opt.value"
              :label="opt.label"
              :value="opt.value"
            />
          </el-select>
          <el-input
            v-else
            v-model="form[field.prop]"
            :placeholder="field.placeholder ?? '请输入'"
            :disabled="field.disabled?.(form, editing)"
            :maxlength="field.maxlength ?? 64"
          />
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { ASSET_STATUS } from '@/constants/enums'
import StatusTag from '@/components/StatusTag.vue'

const props = defineProps({
  // [{ prop, label, type?: 'status' | 'text', width? }]
  columns: { type: Array, required: true },
  // [{ prop, label, type: 'select', options: [{ value, label }], required? }]
  filters: { type: Array, default: () => [] },
  // [{ prop, label, type?: 'select' | 'multiselect' | 'text', options?: Array | (form) => Array,
  //    required?, defaultValue?, placeholder?, maxlength?, disabled?(form, editing), onChange?(form) }]
  formFields: { type: Array, required: true },
  // 本地关键字过滤覆盖的字段，例如产品按编号与型号搜索。
  searchProps: { type: Array, default: () => ['code', 'name'] },
  // (filterValues) => Promise<Array>
  load: { type: Function, required: true },
  // (payload) => Promise<any>
  save: { type: Function, required: true },
  canManage: { type: Boolean, default: false },
  // 新增前必须具备的筛选值，例如车间台账必须先选工厂。
  requiredFilter: { type: String, default: '' },
  requiredFilterLabel: { type: String, default: '上级组织' }
})

const loading = ref(false)
const saving = ref(false)
const rows = ref([])
const keyword = ref('')
const filterValues = reactive({})
const dialogVisible = ref(false)
const editing = ref(false)
const currentId = ref(null)
const formRef = ref()
const form = reactive({})

for (const filter of props.filters) {
  filterValues[filter.prop] = undefined
}

const canCreate = computed(() => {
  if (!props.requiredFilter) return true
  return filterValues[props.requiredFilter] !== undefined && filterValues[props.requiredFilter] !== null
})

const filtered = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  if (!kw) return rows.value
  return rows.value.filter((row) =>
    props.searchProps.some((prop) => String(row[prop] ?? '').toLowerCase().includes(kw))
  )
})

// 选项允许按当前表单取值动态计算，用于产线随车间联动这类场景。
function fieldOptions(field) {
  const options = typeof field.options === 'function' ? field.options(form) : field.options
  return options ?? []
}

const rules = computed(() => {
  const result = {}
  for (const field of props.formFields) {
    if (field.required) {
      result[field.prop] = [{ required: true, message: `请填写${field.label}`, trigger: 'change' }]
    }
  }
  return result
})

async function reload() {
  if (props.requiredFilter && !canCreate.value) {
    rows.value = []
    return
  }
  loading.value = true
  try {
    rows.value = (await props.load(filterValues)) ?? []
  } catch {
    rows.value = []
  } finally {
    loading.value = false
  }
}

function openCreate() {
  editing.value = false
  currentId.value = null
  for (const key of Object.keys(form)) delete form[key]
  for (const field of props.formFields) {
    form[field.prop] = field.defaultValue ?? undefined
  }
  // 上级筛选值直接带入新增表单。
  for (const filter of props.filters) {
    if (filterValues[filter.prop] !== undefined) {
      form[filter.prop] = filterValues[filter.prop]
    }
  }
  dialogVisible.value = true
}

function openEdit(row) {
  editing.value = true
  currentId.value = row.id ?? null
  for (const key of Object.keys(form)) delete form[key]
  for (const field of props.formFields) {
    form[field.prop] = row[field.prop] ?? undefined
  }
  dialogVisible.value = true
}

async function submit() {
  if (!formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return

  saving.value = true
  try {
    // 编辑必须带上当前记录 ID，后端据此定位要更新的资料版本。
    const payload = { ...form }
    if (editing.value && currentId.value !== null) {
      payload.id = currentId.value
    }
    await props.save(payload)
    ElMessage.success('保存成功')
    dialogVisible.value = false
    await reload()
  } finally {
    saving.value = false
  }
}

onMounted(reload)

defineExpose({ reload })
</script>
