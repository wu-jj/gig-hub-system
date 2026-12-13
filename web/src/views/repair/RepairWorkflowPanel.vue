<template>
  <el-card shadow="never" class="workflow">
    <template #header>
      <div class="toolbar">
        <span class="gig-section-title">派工与协调</span>
        <el-tag v-if="order.escalationLevel" type="warning">已升级 {{ order.escalationLevel }} 级</el-tag>
        <span class="gig-muted" v-if="order.currentHandlerId">经办人 · {{ person(order.currentHandlerId) }}</span>
        <span class="gig-muted" v-if="order.statusChangedAt">状态更新于 {{ formatDateTime(order.statusChangedAt) }}</span>
      </div>
      <div class="toolbar actions" v-if="actions.length">
        <el-button v-for="action in actions" :key="action" type="primary" plain @click="open(action)">
          {{ titles[action] }}
        </el-button>
      </div>
    </template>

    <div v-for="item in problems" :key="item.exceptionNo" class="issue" :class="{ pending: item.status === 'OPEN' }">
      <div class="toolbar">
        <strong>{{ problemTypes[item.exceptionType] || item.exceptionType }}</strong>
        <el-tag size="small" :type="item.status === 'OPEN' ? 'warning' : 'info'">{{ problemStatus[item.status] }}</el-tag>
        <span>{{ involved(item) }}</span>
        <span class="gig-muted">{{ formatDateTime(item.reportedAt) }}</span>
        <span v-if="item.status === 'OPEN'">经办人 · {{ item.handlerId ? person(item.handlerId) : '待匹配值班领导' }}</span>
        <el-button v-if="item.canResolve && allowed('RESOLVE_HELPER')" size="small" type="primary"
                   @click="open('RESOLVE_HELPER', item)">处理协作异常</el-button>
        <template v-if="item.canApprove">
          <el-button v-if="allowed('APPROVE_HELPER')" type="primary" size="small" @click="open('APPROVE_HELPER', item)">批准增援</el-button>
          <el-button v-if="allowed('REJECT_HELPER')" size="small" @click="open('REJECT_HELPER', item)">驳回</el-button>
        </template>
      </div>
      <div v-if="item.resolvedAt" class="gig-muted">
        {{ formatDateTime(item.resolvedAt) }} · {{ person(item.resolvedBy) }} · {{ actionText(item.resolutionType) }}
        {{ [item.verifiedReason, item.resolutionNote].filter((v, i, arr) => v && arr.indexOf(v) === i).join(' · ') }}
      </div>
    </div>

    <el-table :data="detail.assignments" size="small" border empty-text="历史单据没有单独的派工批次，请查看轮次与操作审计">
      <el-table-column label="轮次 / 批次" width="92">
        <template #default="{ row }">{{ row.roundNo }} / {{ row.assignmentNo }}</template>
      </el-table-column>
      <el-table-column label="参与人" min-width="155">
        <template #default="{ row }">{{ row.participantRole === 'MAIN' ? '主修' : '协作' }} · {{ row.employeeName }}</template>
      </el-table-column>
      <el-table-column label="派出时间" width="156">
        <template #default="{ row }">{{ formatDateTime(row.assignedAt) }}</template>
      </el-table-column>
      <el-table-column label="本人首次回执" width="164">
        <template #default="{ row }">
          {{ row.status === 'WAIT_APPROVAL' ? '尚未派出' : receipts[row.receiptStatus] }}
          <div v-if="row.respondedAt" class="gig-muted">{{ formatDateTime(row.respondedAt) }}</div>
        </template>
      </el-table-column>
      <el-table-column label="开工时间" width="156">
        <template #default="{ row }">{{ formatDateTime(row.startedAt) }}</template>
      </el-table-column>
      <el-table-column label="结束时间" width="156">
        <template #default="{ row }">{{ formatDateTime(row.endedAt) }}</template>
      </el-table-column>
      <el-table-column label="参与状态" min-width="115">
        <template #default="{ row }">
          {{ states[row.status] }}<div v-if="row.endReason" class="gig-muted">{{ actionText(row.endReason) }}</div>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog v-model="visible" :title="titles[form.action]" width="500px" destroy-on-close :close-on-click-modal="false">
      <el-alert :title="notice" type="info" :closable="false" style="margin-bottom: 16px" />
      <el-form :disabled="saving" label-width="95px">
        <el-form-item v-if="selectPerson" label="维修员" required>
          <el-select v-model="form.targetUserId" filterable :loading="fetching" placeholder="请选择维修员">
            <el-option v-for="p in candidates" :key="p.id" :label="personLabel(p)" :value="p.id" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="selectShift" label="目标班次">
          <RepairShiftSelect v-model="form.scheduleId" :employee-id="form.targetUserId" :workshop-id="order.workshopId" />
        </el-form-item>
        <el-form-item label="核实说明" required>
          <el-input v-model="form.reason" type="textarea" :rows="3" maxlength="1000" show-word-limit placeholder="记录现场核实结果及处理原因" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="visible = false" :disabled="saving">取消</el-button>
        <el-button type="primary" @click="submit" :loading="saving">确认{{ titles[form.action] }}</el-button>
      </template>
    </el-dialog>
  </el-card>
</template>

<script setup>
import { computed, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { repairAction, repairCollaborators } from '@/api/repair'
import { AUDIT_ACTION } from '@/constants/enums'
import { formatDateTime, personName } from '@/utils/format'
import { requestForForm } from '@/utils/request-id'
import { useAppStore } from '@/stores/app'
import { useAuthStore } from '@/stores/auth'
import { PERM } from '@/constants/permissions'
import RepairShiftSelect from './RepairShiftSelect.vue'

const props = defineProps({ detail: { type: Object, required: true } })
const emit = defineEmits(['changed'])
const app = useAppStore()
const auth = useAuthStore()
const order = computed(() => props.detail.order)
const titles = {
  TAKE_OVER: '接管办理', REASSIGN: '改派或调整班次', ADD_HELPER: '安排协作', END_HELPER: '结束协作',
  PROXY_START: '代记开工', RESUME: '恢复处理', CORRECT: '发起纠错',
  RESOLVE_HELPER: '处理协作异常', APPROVE_HELPER: '批准增援', REJECT_HELPER: '驳回增援'
}
const receipts = { PENDING: '无本人回执', ACCEPTED: '已收到并承接', DECLINED: '已收到，无法承接' }
const states = { PENDING: '待回应', ACTIVE: '参与中', WAIT_APPROVAL: '待批准', ENDED: '已结束' }
const problemTypes = { DECLINE: '无法承接', ASSIST: '申请协助', HANDOVER: '交接', HELPER_APPROVAL: '跨车间增援', HELPER_INVALID: '协作人员异动，请重新安排', TIMEOUT: '超时未回应' }
const problemStatus = { OPEN: '待处理', RESOLVED: '已处理', CANCELLED: '已取消' }
const allowed = action => props.detail.availableActions?.includes(action)
const actions = computed(() => Object.keys(titles).filter(key => allowed(key) && !['APPROVE_HELPER', 'REJECT_HELPER', 'RESOLVE_HELPER'].includes(key)))
const problems = computed(() => [...(props.detail.exceptions || [])].reverse())
const actionText = value => AUDIT_ACTION[value] || problemTypes[value] || value || ''
const visible = ref(false)
const fetching = ref(false)
const saving = ref(false)
const form = ref({})
const candidates = ref([])
const selectPerson = computed(() => ['REASSIGN', 'ADD_HELPER', 'END_HELPER', 'CORRECT'].includes(form.value.action))
const selected = computed(() => candidates.value.find(p => p.id === form.value.targetUserId))
const selectShift = computed(() => auth.has(PERM.SHIFT_QUERY) && form.value.action !== 'END_HELPER'
  && selected.value?.workshopId === order.value.workshopId)
const notice = computed(() => {
  switch (form.value.action) {
    case 'PROXY_START': case 'RESUME': return '请先核实现场情况。代记会保留你的姓名和时间，不会替员工生成本人回执。'
    case 'REASSIGN': return '新派工生效后，原主修将无法继续办理。调整上班时间时可选择同一人及新班次。'
    case 'ADD_HELPER': return '跨车间增援须先由对方车间有权领导审批。审批前不会给协作人员派单。'
    case 'CORRECT': return '误验收将追加纠错轮，保留原验收记录。设备再次发生故障请另建关联单。'
    default: return '本次操作将写入工单时间线，请核实后提交。'
  }
})

function person(id) {
  if (!id) return '系统'
  if (id === order.value.currentHandlerId && props.detail.currentHandlerName) return props.detail.currentHandlerName
  const worker = props.detail.assignments?.find(item => item.employeeId === id)
  const event = props.detail.events?.find(item => item.operatorId === id)
  return worker?.employeeName || personName(event?.operatorSnapshot, '账号 #' + id)
}

function involved(item) {
  const a = props.detail.assignments?.find(row => row.id === item.assignmentId)
  return a?.employeeName || person(item.reportedBy)
}

function personLabel(p) {
  return [p.displayName || p.username, p.employeeNo, p.workshopId ? app.workshopName(p.workshopId) : ''].filter(Boolean).join(' · ')
}

// 一次办理绑定打开时的版本及具体异常，刷新或并发改派后不得对新批次套用旧操作。
let buildRequest
async function open(action, issue) {
  const draft = { action, repairNo: order.value.repairNo, businessVersion: order.value.businessVersion,
    exceptionNo: issue?.exceptionNo, reason: '' }
  form.value = draft
  buildRequest = requestForForm('REPFLOW')
  candidates.value = []
  visible.value = true
  fetching.value = false
  if (!selectPerson.value) return
  const active = (props.detail.assignments || []).filter(a => !a.endedAt)
  if (action === 'END_HELPER') {
    candidates.value = active.filter(a => a.participantRole === 'HELPER').map(a => ({ id: a.employeeId, displayName: a.employeeName }))
    return
  }
  const current = form.value
  fetching.value = true
  try {
    const users = await repairCollaborators(draft.repairNo, action === 'ADD_HELPER')
    if (current !== form.value) return
    candidates.value = users.filter(user => !active.some(a => a.employeeId === user.id && (action === 'ADD_HELPER' || a.participantRole === 'HELPER')))
  } catch {
    if (current === form.value) visible.value = false
  } finally {
    if (current === form.value) fetching.value = false
  }
}

async function submit() {
  if (saving.value) return
  if (selectPerson.value && !selected.value) return ElMessage.warning('请选择维修员')
  const reason = form.value.reason.trim()
  if (!reason) return ElMessage.warning('请填写核实说明')
  saving.value = true
  try {
    await repairAction(buildRequest({ ...form.value, reason, scheduleId: selectShift.value ? form.value.scheduleId : undefined }))
    ElMessage.success('已记录处理结果')
    visible.value = false
    emit('changed')
  } catch (error) {
    if ([403, 409].includes(error.code)) {
      visible.value = false
      emit('changed')
    }
  } finally {
    saving.value = false
  }
}
</script>

<style scoped>
.workflow { margin-top: 12px; }
.toolbar { display: flex; gap: 10px; flex-wrap: wrap; align-items: center; }
.actions { margin-top: 14px; }
.toolbar .el-button { margin-left: 0; }
.issue { padding: 12px; margin-bottom: 12px; line-height: 1.8; background: var(--el-fill-color-light); border-radius: 6px; }
.pending { background: var(--el-color-warning-light-9); }
</style>
