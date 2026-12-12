<template>
  <div v-loading="loading">
    <div class="gig-toolbar">
      <strong>{{ shop.name }}</strong>
      <template v-if="saved && verified">
        <el-tag :type="editable ? 'primary' : 'info'">{{ editable ? '可维护' : '只读' }}</el-tag>
        <span class="gig-muted">版本 {{ saved.version }}</span>
        <span v-if="saved.updatedAt" class="gig-muted">
          {{ saved.updatedByName || (saved.updatedBy ? '用户 #' + saved.updatedBy : '') }}
          更新于 {{ dayjs(saved.updatedAt).format('YYYY-MM-DD HH:mm:ss') }}
        </span>
        <span v-else class="gig-muted">系统默认规则</span>
      </template>
      <span class="gig-toolbar-spacer" />
      <el-button icon="Refresh" :disabled="loading || saving" @click="reload">重新加载</el-button>
    </div>
    <el-alert v-if="error" :title="error" type="error" show-icon :closable="false" />
    <template v-if="saved && verified">
      <p class="gig-muted">所有时间均按分钟设置。保存后仅影响新安排的计时，已安排的提醒和上报时间保持不变。</p>
      <div class="rules">
        <div v-for="field in fields" :key="field.key" class="field">
          <div>
            <label :for="field.key">{{ field.label }}</label>
            <div class="hint">{{ field.help }}</div>
          </div>
          <div v-if="editable">
            <el-input v-model="draft[field.key]" :id="field.key" inputmode="numeric" :disabled="saving || conflict"
                      :aria-invalid="!!errors[field.key]">
              <template #append>分钟</template>
            </el-input>
            <div v-if="errors[field.key]" class="invalid" role="alert">{{ errors[field.key] }}</div>
            <div v-else class="hint">范围 1–{{ field.max }}，默认 {{ field.initial }} 分钟</div>
          </div>
          <strong v-else>{{ saved[field.key] }} 分钟</strong>
        </div>
      </div>
      <div v-if="editable" class="actions">
        <el-button :disabled="saving || conflict" @click="fillDraft()">恢复默认</el-button>
        <el-button :disabled="saving || !changes.length || conflict" @click="fillDraft(saved)">撤销修改</el-button>
        <span class="gig-toolbar-spacer" />
        <span class="gig-muted">已修改 {{ changes.length }} 项</span>
        <el-button type="primary" :disabled="!canSave" @click="confirming = true">核对并保存</el-button>
      </div>
    </template>
    <el-dialog v-model="confirming" title="确认修改流程规则" width="min(520px, 95vw)"
               :close-on-click-modal="false" :close-on-press-escape="!saving" :show-close="!saving">
      <strong>{{ shop.name }} · 车间 #{{ shop.id }}</strong>
      <el-table :data="changes" style="margin: 16px 0">
        <el-table-column label="规则" prop="label" min-width="120" />
        <el-table-column label="当前（分钟）" prop="before" min-width="110" />
        <el-table-column label="修改后（分钟）" prop="after" min-width="110" />
      </el-table>
      新规则仅用于后续新计时。确认保存以上 {{ changes.length }} 项修改？
      <template #footer>
        <el-button :disabled="saving" @click="confirming = false">返回修改</el-button>
        <el-button type="primary" :loading="saving" :disabled="!canSave" @click="save">确认保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import dayjs from 'dayjs'
import { ElMessage, ElMessageBox } from 'element-plus'
import { workflowRules, saveWorkflowRules } from '@/api/workflow'
import { useAuthStore } from '@/stores/auth'
import { PERM } from '@/constants/permissions'

const props = defineProps({ shop: Object })
const emit = defineEmits(['denied'])
const auth = useAuthStore()

/** 初始值仅供手动恢复默认使用，读取或保存响应必须完整返回六项整数分钟。 */
const fields = [
  { key: 'beforeShiftMinutes', label: '班前提醒', help: '预派单在上班前提前多久提醒员工。', initial: 10, max: 180 },
  { key: 'receiptReminderMinutes', label: '接单催办', help: '开始计时后，多久未回应就提醒员工接单。', initial: 15, max: 1440 },
  { key: 'receiptTimeoutMinutes', label: '未回应上报', help: '开始计时后，多久未回应就上报核实。', initial: 30, max: 1440 },
  { key: 'confirmationTimeoutMinutes', label: '验收超时', help: '进入待验收后，等待多久首次上报。', initial: 30, max: 1440 },
  { key: 'escalationMinutes', label: '逐级上报间隔', help: '协调、增援审批及后续每级上报的等待时间。', initial: 30, max: 1440 },
  { key: 'handoverMinutes', label: '班末交接提醒', help: '下班前提前多久提醒办理交接。', initial: 15, max: 180 }
]
const saved = ref(null)
const draft = reactive({})
const loading = ref(false)
const saving = ref(false)
const confirming = ref(false)
const conflict = ref(false)
const error = ref('')
const verified = ref(false)
let disposed = false
let recheckPending = false
const editable = computed(() => saved.value?.editable === true && auth.has(PERM.WORKFLOW_RULE_MANAGE) &&
  auth.roles.some(role => ['超级管理员', '厂长', '生产经理'].includes(role)))
const changes = computed(() => saved.value ? fields.filter(f => draft[f.key] !== String(saved.value[f.key]))
  .map(f => ({ label: f.label, before: saved.value[f.key], after: draft[f.key] })) : [])
const errors = computed(() => {
  const result = {}
  for (const { key, max } of fields) {
    if (!/^[1-9]\d*$/.test(draft[key]) || Number(draft[key]) > max) result[key] = '请输入 1 到 ' + max + ' 的整数'
  }
  if (!result.receiptReminderMinutes && !result.receiptTimeoutMinutes &&
      Number(draft.receiptReminderMinutes) >= Number(draft.receiptTimeoutMinutes)) {
    result.receiptReminderMinutes = '接单催办时间必须小于未回应上报时间'
  }
  return result
})
const canSave = computed(() => verified.value && editable.value && !loading.value && !saving.value && !conflict.value &&
  changes.value.length > 0 && !Object.keys(errors.value).length)

function fillDraft(source) {
  for (const f of fields) draft[f.key] = String(source ? source[f.key] : f.initial)
}

async function allowLeave() {
  if (saving.value) return false
  if (!changes.value.length) return true
  try {
    await ElMessageBox.confirm('当前车间的规则修改尚未保存，继续将放弃这些修改。', '放弃修改？',
      { type: 'warning', confirmButtonText: '放弃修改', cancelButtonText: '保留草稿' })
    return true
  } catch {
    return false
  }
}
defineExpose({ allowLeave, saving })

/** 保留未提交的草稿及其原始版本，禁止把旧草稿自动套用在他人刚保存的新版本上。 */
function apply(result, preserveDraft = false) {
  if (result?.workshopId !== props.shop.id) throw new Error('车间信息有变，请重新加载')
  if (!Number.isSafeInteger(result.version) || result.version < 0 ||
      fields.some(f => !Number.isInteger(result[f.key]) || result[f.key] < 1 || result[f.key] > f.max) ||
      result.receiptReminderMinutes >= result.receiptTimeoutMinutes) {
    throw new Error('流程规则数据不完整或无效，请重新加载')
  }
  verified.value = !recheckPending
  if (preserveDraft && changes.value.length && editable.value && result.editable === true) {
    if (result.version !== saved.value.version || conflict.value) showConflict()
    else error.value = ''
    return
  }
  saved.value = result
  fillDraft(result)
  conflict.value = false
  error.value = ''
}

function showConflict() {
  conflict.value = true
  error.value = '规则已被其他人修改，当前版本无法保存。请重新加载最新规则后再编辑。'
}

function handleError(e) {
  if ([401, 403].includes(e.code)) {
    saved.value = null
    emit('denied')
  } else if (e.code === 409) {
    showConflict()
  } else {
    error.value = e.message || '请求失败，请重新加载规则'
  }
}

async function reload() {
  if (loading.value || saving.value) return
  // 前台复核因网络中断而失败时，重试不应要求先放弃尚未显示的草稿。
  const retry = !verified.value && changes.value.length > 0
  if (!retry && !(await allowLeave())) return
  if (disposed || loading.value || saving.value) return
  await readRules(retry)
}

async function readRules(preserveDraft) {
  loading.value = true
  verified.value = false
  if (!preserveDraft) saved.value = null
  error.value = ''
  try {
    const result = await workflowRules(props.shop.id)
    if (!disposed) apply(result, preserveDraft)
  } catch (e) {
    if (!disposed) handleError(e)
  } finally {
    loading.value = false
    recheckWhenReady()
  }
}

/** 离开前台时隐藏旧值，回来后复核范围、版本及可编辑性，避免与在途保存并发。 */
function visibilityChanged() {
  if (document.hidden) {
    verified.value = false
    confirming.value = false
    recheckPending = true
  } else {
    recheckWhenReady()
  }
}

function recheckWhenReady() {
  if (disposed || !recheckPending || document.hidden || loading.value || saving.value) return
  recheckPending = false
  readRules(true)
}

async function save() {
  if (!canSave.value) return
  saving.value = true
  const command = { workshopId: props.shop.id, version: saved.value.version }
  for (const f of fields) command[f.key] = Number(draft[f.key])
  try {
    const result = await saveWorkflowRules(command)
    if (disposed) return
    apply(result)
    ElMessage.success('车间流程规则已保存')
  } catch (e) {
    if (!disposed) handleError(e)
  } finally {
    saving.value = false
    confirming.value = false
    recheckWhenReady()
  }
}

onMounted(() => {
  document.addEventListener('visibilitychange', visibilityChanged)
  if (document.hidden) recheckPending = true
  else readRules(false)
})
onBeforeUnmount(() => {
  disposed = true
  document.removeEventListener('visibilitychange', visibilityChanged)
})
</script>

<style scoped>
.rules { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 445px), 1fr)); gap: 12px; }
.field {
  display: grid; grid-template-columns: 1fr 175px; gap: 16px; align-items: center;
  border: 1px solid var(--gig-border); border-radius: 6px; padding: 18px; line-height: 1.6;
}
label { font-weight: 600; color: #243850; }
.hint, .invalid { font-size: 13px; margin-top: 5px; color: #586b80; }
.invalid { color: #bc3838; }
.actions { display: flex; flex-wrap: wrap; gap: 12px; align-items: center; margin-top: 20px; }
.actions .el-button { margin: 0; }
@media (max-width: 775px) {
  .field { grid-template-columns: 1fr; gap: 8px; }
}
</style>
