<template>
  <el-dialog
    v-model="createVisible"
    :title="source ? '从作废单重建调试单' : '保存待准备'"
    width="560px"
    :close-on-click-modal="!saving"
    :close-on-press-escape="!saving"
    :show-close="!saving"
  >
    <el-alert v-if="source" type="info" :closable="false" style="margin-bottom: 16px">
      <template #title>原单 {{ source.orderNo }} · 仅可重建一次</template>
      <div class="void-reason">作废原因：{{ source.voidReason }}</div>
      请核对机台、产品和工序，重新填写准备信息。保存后会生成新的待准备单，原单保持作废。
    </el-alert>
    <el-skeleton v-if="loading" :rows="5" animated />
    <el-form v-else ref="createFormRef" :model="createForm" :rules="createRules" label-width="110px" :disabled="saving">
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
        <el-select
          v-model="createForm.processId"
          filterable
          :disabled="!!source && createForm.productId == null"
          :placeholder="source && createForm.productId == null ? '请先选择产品' : '启用工序'"
          no-data-text="当前没有可用工序"
          style="width: 100%"
        >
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
      <el-form-item label="已准备项目">
        <el-checkbox-group v-model="createForm.preparedItems">
          <el-checkbox v-for="item in PREPARATION_ITEMS" :key="item" :value="item">{{ item }}</el-checkbox>
        </el-checkbox-group>
        <el-select
          v-model="createForm.customItems"
          multiple
          filterable
          allow-create
          default-first-option
          placeholder="输入已准备的自定义项目，按回车添加"
          style="width: 100%"
        />
        <el-text type="info">勾选表示已准备完成。保存后仍需确认准备并派发。</el-text>
      </el-form-item>
      <el-form-item label="准备说明" prop="preparationDescription">
        <el-input
          v-model="createForm.preparationDescription"
          type="textarea"
          :rows="3"
          maxlength="500"
          show-word-limit
          placeholder="填写当前准备进度或待处理事项"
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
      <el-button :disabled="saving" @click="createVisible = false">取消</el-button>
      <el-button type="primary" :loading="saving" :disabled="loading" @click="submitCreate">
        {{ source ? '重建并保存待准备' : '保存' }}
      </el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { PERM } from '@/constants/permissions'
import { PREPARATION_ITEMS } from '@/constants/enums'
import { createDebugOrder } from '@/api/debug'
import { listMachines } from '@/api/organization'
import { listProcesses, listProducts } from '@/api/catalog'
import { requestForForm } from '@/utils/request-id'

const createVisible = defineModel({ type: Boolean, required: true })
const { source } = defineProps({ source: Object })
const emit = defineEmits(['saved', 'conflict'])
const auth = useAuthStore()
const loading = ref(true)
const saving = ref(false)
// 每次打开独立挂载，普通建单没有来源信息。同一份内容超时重试复用请求编号。
const createRequest = requestForForm('DBG')

const machines = ref([])
const products = ref([])
const processes = ref([])

const createFormRef = ref()
const createForm = reactive({
  machineId: null,
  productId: null,
  processId: null,
  programDescription: '',
  preparedItems: [],
  customItems: [],
  preparationDescription: '',
  expectedAt: '',
  remark: ''
})

const createRules = {
  machineId: [{ required: true, message: '请选择机台', trigger: 'change' }],
  productId: [{ required: true, message: '请选择产品', trigger: 'change' }],
  processId: [{ required: true, message: '请选择工序', trigger: 'change' }],
  preparationDescription: [{ required: true, whitespace: true, message: '请填写准备说明', trigger: 'blur' }]
}

const machineOptions = computed(() =>
  machines.value.map((item) => ({
    value: item.id,
    label: `${item.code}${item.name ? ` ${item.name}` : ''}`
  }))
)

const productOptions = computed(() =>
  products.value.map((item) => ({ value: item.id, label: `${item.code} ${item.model}` }))
)

// 关联重建必须使用产品已关联的启用工序，普通建单沿用未配置时可选全部工序的规则。
const availableProcessOptions = computed(() => {
  const product = products.value.find((item) => item.id === createForm.productId)
  const allowed = product?.processIds ?? []
  const list = source || allowed.length
    ? processes.value.filter((item) => allowed.includes(item.id))
    : processes.value
  return list.map((item) => ({ value: item.id, label: `${item.code} ${item.name}` }))
})

function onProductChange() {
  createForm.processId = null
}

onMounted(async () => {
  const [machineList, productList, processList] = await Promise.all([
    auth.has(PERM.MACHINE_QUERY) ? listMachines(auth.workshopId, undefined, 'ENABLED').catch(() => []) : [],
    auth.has(PERM.PRODUCT_QUERY) ? listProducts('ENABLED').catch(() => []) : [],
    auth.has(PERM.PROCESS_QUERY) ? listProcesses('ENABLED').catch(() => []) : []
  ])
  machines.value = machineList ?? []
  products.value = productList ?? []
  processes.value = processList ?? []
  if (source) {
    // 仅带入当前仍可选的基础资料，已停用或产品不再适用的工序需要重新选择。
    createForm.machineId = machineOptions.value.find(item => item.value === source.machineId)?.value ?? null
    createForm.productId = productOptions.value.find(item => item.value === source.productId)?.value ?? null
    if (createForm.productId != null) {
      createForm.processId = availableProcessOptions.value.find(item => item.value === source.processId)?.value ?? null
    }
  }
  loading.value = false
})

async function submitCreate() {
  if (saving.value || !createFormRef.value) return
  saving.value = true
  try {
    const valid = await createFormRef.value.validate().catch(() => false)
    if (!valid) return
    const result = await createDebugOrder(createRequest({
      sourceOrderNo: source?.orderNo,
      sourceBusinessVersion: source?.businessVersion,
      machineId: createForm.machineId,
      productId: createForm.productId,
      processId: createForm.processId,
      programDescription: createForm.programDescription.trim() || undefined,
      preparedItems: [...new Set([...createForm.preparedItems, ...createForm.customItems.map(item => item.trim()).filter(Boolean)])],
      preparationDescription: createForm.preparationDescription.trim(),
      expectedAt: createForm.expectedAt || undefined,
      remark: createForm.remark.trim() || undefined
    }))
    ElMessage.success(`已保存待准备：${result?.orderNo ?? ''}`)
    createVisible.value = false
    emit('saved')
  } catch (error) {
    // 请求错误由拦截器提示。原单已被其他人重建时，刷新原单以展示已生成的单号。
    if (source && error.code === 409) {
      createVisible.value = false
      emit('conflict')
    }
  } finally {
    saving.value = false
  }
}
</script>

<style scoped>
.void-reason {
  overflow-wrap: anywhere;
  margin-bottom: 4px;
}
</style>
