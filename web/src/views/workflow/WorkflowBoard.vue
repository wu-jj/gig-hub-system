<template>
  <el-alert v-if="error" type="error" :title="error" show-icon :closable="false" />
  <el-skeleton v-else-if="!data" animated :rows="5" />
  <div v-else class="board">
    <div class="metrics">
      <button v-for="m in metrics" :key="m.label" type="button" :class="m.color" @click="focusMetric(m)">
        <span>{{ m.label }}</span><strong>{{ m.count }}</strong>
      </button>
    </div>
    <template v-if="tab === 'people'">
      <div class="gig-toolbar">
        <el-input v-model="peopleText" placeholder="姓名、岗位、单号或任务" clearable prefix-icon="Search" />
        <el-select v-model="state" placeholder="全部人员状态" clearable aria-label="人员状态">
          <el-option v-for="(item, key) in states" :key="key" :label="item.label" :value="key" />
        </el-select>
        <el-checkbox v-model="onShift">仅当班</el-checkbox>
        <el-button link type="primary" @click="reset">重置</el-button>
        <span class="gig-toolbar-spacer" />
        <span class="gig-muted">共 {{ people.length }} 人</span>
      </div>
      <p class="hint">状态根据排班和业务记录推算，不能用于判断实际到岗、位置或在线情况。</p>
      <div class="row head person"><span>人员 / 岗位</span><span>班次</span><span>当前状态</span><span>关联任务</span></div>
      <div v-for="p in people" :key="p.userId" class="row person">
        <div><strong>{{ p.name }}</strong><small>{{ p.roles.join('、') }}</small></div>
        <div>
          {{ p.shiftLabel }}<span v-if="p.onShift" class="green"> · 当班</span>
          <small v-if="p.shiftStart && p.shiftEnd">{{ shiftTime(p) }}</small>
        </div>
        <div><StatusTag :map="states" :value="p.state" /></div>
        <div class="tasks">
          <span v-if="!p.tasks.length" class="gig-muted">暂无关联任务</span>
          <div v-for="(t, index) in p.tasks" :key="index" class="task">
            <div class="inline">
              <el-tag size="small" type="info">{{ labelOf(AUDIT_BUSINESS_TYPE, t.bizType) }}</el-tag>
              <strong>{{ t.role }}</strong>
              <router-link v-if="canOpen(t, t.bizType)" :to="bizRoute(t.bizType, t.bizNo)">{{ t.bizNo }}</router-link>
              <span v-else>{{ t.bizNo || '受限任务' }}</span>
              <span>{{ t.status }}</span>
            </div>
            <small>{{ t.summary }}{{ t.since ? ' · 自 ' + time(t.since) : '' }}</small>
          </div>
        </div>
      </div>
      <el-empty v-if="!people.length" :description="data.people.length ? '没有符合条件的人员' : '车间暂无人员'" />
    </template>
    <template v-else>
      <div class="gig-toolbar">
        <el-input v-model="issueText" clearable prefix-icon="Search" placeholder="单号、机台、故障或人员" />
        <el-select v-model="type" placeholder="全部事项类型" clearable aria-label="事项类型">
          <el-option v-for="(label, key) in types" :key="key" :label="label" :value="key" />
        </el-select>
        <el-checkbox v-model="overdue">已逾期</el-checkbox>
        <el-checkbox v-model="reported">已上报</el-checkbox>
        <el-checkbox v-model="mine">我的待办</el-checkbox>
        <el-checkbox v-model="missing">无经办人</el-checkbox>
        <el-button link type="primary" @click="reset">重置</el-button>
        <span class="gig-toolbar-spacer" />
        <span class="gig-muted">共 {{ issues.length }} 项</span>
      </div>
      <p class="hint">同一工单的不同事项分行展示。逾期和上报分别统计，下一次触发时间为计划时间。</p>
      <div class="row head issue"><span>维修单 / 状态</span><span>关注事项</span><span>经办人 / 员工</span><span>等待时长 / 时间节点</span><span>操作</span></div>
      <div v-for="i in issues" :key="i.key" class="row issue">
        <div>
          <strong>{{ i.repairNo }}</strong>
          <small>{{ labelOf(REPAIR_STATUS, i.status) }} · {{ i.summary }}</small>
        </div>
        <div>
          <strong>{{ types[i.type] || i.type }}</strong>
          <div class="inline flags">
            <el-tag v-if="i.overdue" size="small" type="danger">已逾期</el-tag>
            <el-tag v-if="i.level > 0" size="small" type="warning">已上报 {{ i.level }} 级</el-tag>
            <small v-else>未升级</small>
          </div>
        </div>
        <div>
          <span v-if="i.handlerId != null">经办 {{ i.handlerName || '#' + i.handlerId }}</span>
          <strong v-else class="red">缺少经办人</strong>
          <small>员工 {{ i.employeeName || '—' }}</small>
        </div>
        <div>
          <strong :class="{ red: i.overdue }">{{ waiting(i.since) }}</strong>
          <small>开始 {{ time(i.since) }}</small>
          <small>下次触发 {{ time(i.deadline) }}</small>
        </div>
        <router-link v-if="canOpen(i, 'REPAIR')" :to="bizRoute('REPAIR', i.repairNo)">查看工单</router-link>
        <small v-else>详情受限</small>
      </div>
      <el-empty v-if="!issues.length" :description="data.issues.length ? '没有符合条件的事项' : '暂无需关注的事项'" />
    </template>
  </div>
</template>

<script setup>
import { computed, onMounted, onBeforeUnmount, ref, shallowRef } from 'vue'
import dayjs from 'dayjs'
import { workflowMonitor } from '@/api/workflow'
import { useAuthStore } from '@/stores/auth'
import { PERM } from '@/constants/permissions'
import { AUDIT_BUSINESS_TYPE, REPAIR_STATUS, labelOf } from '@/constants/enums'
import { bizRoute } from '@/utils/navigation'
import { formatMinutes } from '@/utils/format'
import StatusTag from '@/components/StatusTag.vue'

const props = defineProps({ shopId: Number, tab: String })
const emit = defineEmits(['denied'])
const auth = useAuthStore()
const states = {
  WORKING: { label: '在处理', type: 'success' },
  WAITING: { label: '待响应 / 待办', type: 'primary' },
  BLOCKED: { label: '需协调', type: 'danger' },
  IDLE: { label: '班内无在办', type: 'info' },
  OFF_SHIFT: { label: '非当班', type: 'info' },
  UNSCHEDULED: { label: '未排班', type: 'warning' }
}
const types = {
  DECLINE: '无法承接', ASSIST: '申请协助', HANDOVER: '待交接', TIMEOUT: '接单超时',
  HELPER_APPROVAL: '跨车间增援待审', HELPER_INVALID: '协作失效', WAIT_CONFIRM: '待验收',
  MISSING_SHIFT: '缺少排班', UNANSWERED: '待回应', WAIT_COORDINATION: '待协调'
}
const detailPerms = { REPAIR: PERM.REPAIR_DETAIL, DEBUG: PERM.DEBUG_DETAIL, PURCHASE: PERM.PURCHASE_DETAIL }

/** 单据可见性按服务端逐条判定，再核对现有详情路由的接口权限。 */
function canOpen(item, kind) {
  return item.canOpen === true && auth.has(detailPerms[kind]) && !!(item.bizNo || item.repairNo)
}

const data = shallowRef(null)
const error = ref('')
const loading = ref(false)
const time = value => value ? dayjs(value).format('YYYY-MM-DD HH:mm:ss') : '—'
const updated = computed(() => data.value ? '更新于 ' + time(data.value.asOf) : '暂无快照')
let timer
let generation = 0

/** 一个车间最多一个活动查询，切换页面后不再处理旧请求的成功或拒绝响应。 */
async function refresh() {
  if (loading.value || document.hidden) return
  const request = generation
  loading.value = true
  try {
    const snapshot = await workflowMonitor(props.shopId)
    if (request !== generation) return
    if (snapshot?.workshopId !== props.shopId) throw new Error()
    data.value = snapshot
    error.value = ''
  } catch (e) {
    if (request !== generation) return
    data.value = null
    if ([401, 403].includes(e.code)) emit('denied')
    else error.value = '未能获取车间最新状态，请刷新重试。'
  } finally {
    if (request === generation) loading.value = false
  }
}

// 离开前台时移除旧快照；恢复时先重查，防止后台期间授权变更后仍展示旧数据。
function visibilityChanged() {
  if (!document.hidden) return refresh()
  generation++
  data.value = null
  loading.value = false
}

onMounted(() => {
  refresh()
  timer = setInterval(refresh, 30000)
  document.addEventListener('visibilitychange', visibilityChanged)
})
onBeforeUnmount(() => {
  generation++
  clearInterval(timer)
  document.removeEventListener('visibilitychange', visibilityChanged)
})
defineExpose({ refresh, updated, loading })

function shiftTime(p) {
  const start = dayjs(p.shiftStart)
  const end = dayjs(p.shiftEnd)
  return start.format('MM-DD HH:mm') + ' 至 ' + end.format(start.isSame(end, 'day') ? 'HH:mm' : 'MM-DD HH:mm')
}
/** 按同一快照的服务端时点计算等待时长，不根据计划触发时间推算逾期。 */
function waiting(since) {
  if (!since) return '等待时长未知'
  const duration = dayjs(data.value.asOf).diff(dayjs(since))
  if (!Number.isFinite(duration)) return '等待时长未知'
  if (duration < 0) return '尚未开始'
  const minutes = Math.floor(duration / 60000)
  return minutes ? '已等待 ' + formatMinutes(minutes) : '等待不足 1 分钟'
}

const peopleText = ref('')
const state = ref('')
const onShift = ref(false)
const issueText = ref('')
const type = ref('')
const overdue = ref(false)
const reported = ref(false)
const mine = ref(false)
const missing = ref(false)
const matches = (query, fields) => fields.join(' ').toLowerCase().includes(query.trim().toLowerCase())
const people = computed(() => data.value.people.filter(p =>
  (!state.value || state.value === p.state) && (!onShift.value || p.onShift) &&
  (!peopleText.value || matches(peopleText.value, [p.name, ...p.roles, p.shiftLabel,
    ...p.tasks.flatMap(t => [labelOf(AUDIT_BUSINESS_TYPE, t.bizType), t.bizNo, t.summary, t.status, t.role])]))))
const priority = i => (i.overdue ? 2 : 0) + (i.level > 0 ? 1 : 0)
const isMine = i => auth.userId != null && i.handlerId === auth.userId
const issues = computed(() => data.value.issues.filter(i =>
  (!type.value || type.value === i.type) && (!overdue.value || i.overdue) &&
  (!reported.value || i.level > 0) && (!mine.value || isMine(i)) &&
  (!missing.value || i.handlerId == null) &&
  matches(issueText.value, [i.repairNo, i.summary, i.employeeName, i.handlerName, types[i.type]]))
  .sort((a, b) => priority(b) - priority(a)))

const metrics = computed(() => {
  const { people, issues } = data.value
  return props.tab === 'people' ? [
    { label: '车间人员', count: people.length },
    { label: '当前当班', count: people.filter(p => p.onShift).length, filter: onShift, color: 'green' },
    ...['WORKING', 'WAITING', 'BLOCKED'].map(key => ({
      label: states[key].label, count: people.filter(p => p.state === key).length,
      filter: state, value: key, color: key === 'BLOCKED' ? 'red' : ''
    }))
  ] : [
    { label: '关注事项', count: issues.length },
    { label: '已逾期', count: issues.filter(i => i.overdue).length, filter: overdue, color: 'red' },
    { label: '已上报', count: issues.filter(i => i.level > 0).length, filter: reported, color: 'amber' },
    { label: '我的待办', count: issues.filter(isMine).length, filter: mine },
    { label: '无经办人', count: issues.filter(i => i.handlerId == null).length, filter: missing, color: 'red' }
  ]
})
function reset() {
  if (props.tab === 'people') {
    peopleText.value = state.value = ''
    onShift.value = false
  } else {
    issueText.value = type.value = ''
    overdue.value = reported.value = mine.value = missing.value = false
  }
}
function focusMetric(metric) {
  reset()
  if (metric.filter) metric.filter.value = metric.value ?? true
}
</script>

<style scoped>
.board { container-type: inline-size; color: #243850; }
.metrics { display: grid; grid-template-columns: repeat(5, 1fr); gap: 10px; margin-bottom: 20px; }
.metrics button {
  display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 6px;
  border: 1px solid #e0e9f3; background: #f7faff; border-radius: 6px; padding: 12px 16px;
  font: inherit; color: #235ca4; cursor: pointer; text-align: left;
}
.metrics button:hover { border-color: #75a9ed; background: #eef6ff; }
.metrics strong { font-size: 24px; font-variant-numeric: tabular-nums; }
.metrics span, .hint, small { font-size: 13px; color: #586b80; }
.metrics .red, .red { color: #bc3838; }
.metrics .green, .green { color: #08795e; }
.metrics .amber { color: #a25b05; }
.gig-toolbar .el-checkbox { margin: 0 6px 0 0; }
.gig-toolbar .el-input { width: 235px; }
.gig-toolbar .el-select { width: 175px; }
.row {
  display: grid; align-items: center; gap: 14px; padding: 14px 12px;
  line-height: 1.65; border-bottom: 1px solid var(--gig-border); overflow-wrap: anywhere;
}
.person { grid-template-columns: 16% 21% 14% 1fr; }
.issue { grid-template-columns: 24% 17% 16% 1fr 68px; }
.head { padding-block: 9px; background: #f3f6fa; color: #54667b; font-size: 13px; }
.row:not(.head):hover { background: #fafcff; }
small { display: block; }
a { color: #1769bf; text-decoration: none; }
a:hover { text-decoration: underline; }
.inline { display: flex; align-items: center; gap: 4px 10px; flex-wrap: wrap; }
.flags { margin-top: 4px; }
.task + .task { border-top: 1px dashed var(--gig-border); margin-top: 8px; padding-top: 8px; }
@container (max-width: 860px) {
  .head { display: none; }
  .person, .issue { grid-template-columns: repeat(2, minmax(0, 1fr)); border-top: 1px solid var(--gig-border); border-bottom: none; }
  .tasks { grid-column: 1 / -1; }
  .metrics { grid-template-columns: repeat(auto-fit, minmax(115px, 1fr)); }
  .metrics button { padding: 10px; }
}
@container (max-width: 430px) {
  .person, .issue { grid-template-columns: 1fr; gap: 6px; }
  .gig-toolbar .el-input, .gig-toolbar .el-select { width: 100%; }
}
</style>
