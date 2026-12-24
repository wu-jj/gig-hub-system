<template>
  <div class="gig-page">
    <el-card shadow="never" v-loading="loading">
      <div class="bar">
        <el-select v-model="shop" placeholder="选择车间" style="width: 230px" filterable @change="load">
          <el-option v-for="item in shops" :key="item.id" :label="item.name" :value="item.id" />
        </el-select>
        <el-button @click="refresh">刷新</el-button>
      </div>
      <el-empty v-if="failed" description="加载失败，请刷新重试" />
      <el-empty v-else-if="!shop && !loading" description="没有可管理的车间，请检查所属工厂及汇报关系" />
      <el-tabs v-else-if="shop" v-model="tab">
        <el-tab-pane label="人员排班" name="shifts">
          <div class="bar">
            <el-button-group>
              <el-button @click="move(-7)">上一周</el-button>
              <el-button @click="move(0)">本周</el-button>
              <el-button @click="move(7)">下一周</el-button>
            </el-button-group>
            <strong>{{ from }} 至 {{ to }}</strong>
            <span class="fill" />
            <el-button v-if="canShift" :loading="copying" @click="copy">复制上周排班</el-button>
            <el-button v-if="canShift" type="primary" @click="editShift()">新增排班</el-button>
          </div>
          <el-table :data="shifts" border empty-text="本周暂无排班" row-key="id">
            <el-table-column label="员工" min-width="140">
              <template #default="{ row }">{{ name(row.employeeId) }}</template>
            </el-table-column>
            <el-table-column label="班次" width="90">
              <template #default="{ row }">{{ shiftTypes[row.shiftType] }}</template>
            </el-table-column>
            <el-table-column label="上班时间" min-width="155">
              <template #default="{ row }">{{ time(row.startAt) }}</template>
            </el-table-column>
            <el-table-column label="下班时间" min-width="184">
              <template #default="{ row }">
                <span v-if="toIsoDate(row.endAt) !== row.shiftDate">次日 </span>{{ time(row.endAt) }}
              </template>
            </el-table-column>
            <el-table-column label="值班主任" min-width="125">
              <template #default="{ row }">{{ name(row.dutyLeaderId) }}</template>
            </el-table-column>
            <el-table-column label="出勤" width="90">
              <template #default="{ row }">
                <el-tag :type="row.attendanceStatus === 'NORMAL' ? 'success' : 'warning'">
                  {{ attendance[row.attendanceStatus] }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="代班人" min-width="115">
              <template #default="{ row }">{{ name(row.substituteId) }}</template>
            </el-table-column>
            <el-table-column v-if="canShift" width="78" label="操作" fixed="right">
              <template #default="{ row }"><el-button link type="primary" @click="editShift(row)">调整</el-button></template>
            </el-table-column>
          </el-table>
          <p class="gig-muted">按上班日期归属班次。预派单的班前提醒、开班后催办和未回应上报时间由车间流程规则决定。</p>
        </el-tab-pane>
        <el-tab-pane label="汇报关系" name="lines">
          <div class="bar">
            <span class="gig-muted">有效期内依次优先使用代理、临时、直属关系。直属上级应高于员工当前岗位。</span>
            <span class="fill" />
            <el-button v-if="canLine" type="primary" @click="editLine()">新增关系</el-button>
          </div>
          <el-table :data="lines" border empty-text="本车间暂无汇报关系" row-key="id">
            <el-table-column label="员工" min-width="120">
              <template #default="{ row }">{{ name(row.userId) }}</template>
            </el-table-column>
            <el-table-column label="上级" min-width="120">
              <template #default="{ row }">{{ name(row.leaderId) }}</template>
            </el-table-column>
            <el-table-column label="类型" width="85">
              <template #default="{ row }">{{ relations[row.relationType] }}</template>
            </el-table-column>
            <el-table-column label="生效时间" min-width="155">
              <template #default="{ row }">{{ time(row.effectiveFrom) }}</template>
            </el-table-column>
            <el-table-column label="失效时间" min-width="155">
              <template #default="{ row }">{{ row.effectiveTo ? time(row.effectiveTo) : '长期有效' }}</template>
            </el-table-column>
            <el-table-column label="状态" width="94">
              <template #default="{ row }">{{ lineStatus(row) }}</template>
            </el-table-column>
            <el-table-column v-if="canLine" label="操作" width="78" fixed="right">
              <template #default="{ row }"><el-button link type="primary" @click="editLine(row)">调整</el-button></template>
            </el-table-column>
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <el-dialog v-model="visible" :title="dialogTitle" width="540px" :close-on-click-modal="false" destroy-on-close
               :close-on-press-escape="!saving" :show-close="!saving" @close="refreshIfStale">
      <el-alert v-if="stale" title="该班次记录已更新，请刷新班表后再调整。" type="warning" :closable="false" />
      <el-form label-width="100px" :disabled="saving || stale">
        <template v-if="tab === 'shifts' && form.times">
          <el-form-item label="排班人员" required>
            <el-select v-model="form.ids" multiple filterable :disabled="!!form.id" placeholder="可同时选择多人">
              <el-option v-for="p in staff" :key="p.id" :label="label(p)" :value="p.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="上班日期" required>
            <el-date-picker v-model="form.dates" :type="form.id ? 'date' : 'dates'" value-format="YYYY-MM-DD"
                            :disabled-date="outsideWeek" placeholder="选择本周日期" />
          </el-form-item>
          <el-form-item label="班次" required>
            <el-radio-group v-model="form.shiftType" @change="preset">
              <el-radio-button v-for="(value, key) in shiftTypes" :key="key" :value="key">{{ value }}</el-radio-button>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="班次时间" required>
            <!-- 独立选取上下班时间，允许夜班选择小于上班时刻的下班时间。 -->
            <div class="shift-times">
              <el-time-picker v-model="form.times[0]" format="HH:mm" value-format="HH:mm"
                              aria-label="上班时间" placeholder="上班时间" :clearable="false" />
              <span>{{ crossesMidnight(form.times) ? '至次日' : '至' }}</span>
              <el-time-picker v-model="form.times[1]" format="HH:mm" value-format="HH:mm"
                              aria-label="下班时间" placeholder="下班时间" :clearable="false" />
            </div>
            <span v-if="form.id && form.dates && crossesMidnight(form.times)" class="gig-muted">
              下班日期 {{ endDate(form.dates, form.times) }}
            </span>
          </el-form-item>
          <el-form-item label="值班主任" required>
            <el-select v-model="form.dutyLeaderId" filterable>
              <el-option v-for="p in directors" :key="p.id" :label="label(p)" :value="p.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="出勤" required>
            <el-select v-model="form.attendanceStatus" @change="form.substituteId = null">
              <el-option v-for="(value, key) in attendance" :key="key" :label="value" :value="key" />
            </el-select>
          </el-form-item>
          <el-form-item v-if="['LEAVE', 'TRANSFERRED'].includes(form.attendanceStatus)" label="代班人">
            <el-select v-model="form.substituteId" clearable filterable>
              <el-option v-for="p in staff" :key="p.id" :label="label(p)" :value="p.id" :disabled="form.ids.includes(p.id)" />
            </el-select>
          </el-form-item>
        </template>
        <template v-else-if="tab === 'lines'">
          <el-form-item label="员工" required>
            <el-select v-model="form.userId" filterable @change="form.leaderId = null">
              <el-option v-for="p in people" :key="p.id" :label="label(p)" :value="p.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="上级" required>
            <el-select v-model="form.leaderId" filterable>
              <el-option v-for="p in superiors" :key="p.id" :label="label(p)" :value="p.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="关系类型" required>
            <el-radio-group v-model="form.relationType">
              <el-radio v-for="(value, key) in relations" :key="key" :value="key">{{ value }}</el-radio>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="生效时间" required>
            <el-date-picker v-model="form.effectiveFrom" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" />
          </el-form-item>
          <el-form-item label="失效时间">
            <el-date-picker v-model="form.effectiveTo" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" placeholder="留空表示长期有效" />
          </el-form-item>
          <el-form-item label="启用">
            <el-switch v-model="form.status" active-value="ENABLED" inactive-value="DISABLED" />
          </el-form-item>
        </template>
      </el-form>
      <template #footer>
        <el-button v-if="!stale" :disabled="saving" @click="visible = false">取消</el-button>
        <el-button v-if="stale" type="primary" @click="visible = false">刷新班表</el-button>
        <el-button v-else type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import dayjs from 'dayjs'
import { useAuthStore } from '@/stores/auth'
import { PERM } from '@/constants/permissions'
import { toIsoDateTime, toIsoDate } from '@/utils/format'
import { workflowWorkshops, workflowPeople, reportingLines, saveReportingLine, shiftSchedules, saveShifts, copyWeek } from '@/api/workflow'

const auth = useAuthStore()
const canShift = computed(() => auth.has(PERM.SHIFT_MANAGE))
const canLine = computed(() => auth.has(PERM.REPORTING_MANAGE))
const shiftTypes = { DAY: '白班', NIGHT: '夜班', TEMP: '临时班', OVERTIME: '加班' }
const attendance = { NORMAL: '正常', LEAVE: '请假', REST: '休息', TRANSFERRED: '调班' }
const relations = { DIRECT: '直属', PROXY: '代理', TEMP: '临时' }
const shops = ref([])
const shop = ref(null)
const shifts = ref([])
const lines = ref([])
const people = ref([])
const staff = computed(() => people.value.filter(p => p.workshopId === shop.value))
const directors = computed(() => staff.value.filter(p => p.roles.includes('车间主任')))
const tab = ref('shifts')
const loading = ref(false)
const failed = ref(false)
const saving = ref(false)
const stale = ref(false)
const copying = ref(false)
const visible = ref(false)
const form = ref({})
const dialogTitle = computed(() => (form.value.id ? '调整' : '新增') + (tab.value === 'shifts' ? '排班' : '汇报关系'))
const monday = () => dayjs().startOf('day').subtract((dayjs().day() + 6) % 7, 'day')
const week = ref(monday())
const from = computed(() => toIsoDate(week.value))
const to = computed(() => toIsoDate(week.value.add(6, 'day')))
const outsideWeek = date => toIsoDate(date) < from.value || toIsoDate(date) > to.value
const time = value => dayjs(value).format('YYYY-MM-DD HH:mm')
const label = p => [p.displayName, p.employeeNo, p.roles.join('、')].filter(Boolean).join(' · ')
const name = id => id ? people.value.find(p => p.id === id)?.displayName || '账号 #' + id : '—'
const rank = p => ['车间主任', '生产经理', '厂长'].reduce((v, r, i) => p?.roles.includes(r) ? i + 1 : v, 0)
const superiors = computed(() => {
  const user = people.value.find(p => p.id === form.value.userId)
  return people.value.filter(p => rank(p) > rank(user))
})

function lineStatus(row) {
  if (row.status !== 'ENABLED') return '已停用'
  if (dayjs(row.effectiveFrom).isAfter(dayjs())) return '未生效'
  return row.effectiveTo && !dayjs(row.effectiveTo).isAfter(dayjs()) ? '已失效' : '生效中'
}

// 切换周或车间时只接受最后一次查询结果，避免把别的车间的人员带入编辑框。
let serial = 0
async function load(reloadShops = false) {
  const id = ++serial
  loading.value = true
  failed.value = false
  try {
    if (reloadShops === true) {
      const result = await workflowWorkshops()
      if (id !== serial) return
      shops.value = result
      if (!result.some(item => item.id === shop.value)) shop.value = result[0]?.id ?? null
    }
    if (!shop.value) return
    const result = await Promise.all([workflowPeople(shop.value), reportingLines(shop.value), shiftSchedules(shop.value, from.value, to.value)])
    if (id === serial) [people.value, lines.value, shifts.value] = result
  } catch {
    if (id === serial) failed.value = true
  } finally {
    if (id === serial) loading.value = false
  }
}

function refresh() { return load(true) }
function move(days) {
  week.value = days ? week.value.add(days, 'day') : monday()
  load()
}

function preset(type) {
  if (type === 'DAY') form.value.times = ['08:00', '20:00']
  if (type === 'NIGHT') form.value.times = ['20:00', '08:00']
}

function editShift(row) {
  stale.value = false
  form.value = row ? {
    ...row, ids: [row.employeeId], dates: row.shiftDate,
    times: [dayjs(row.startAt).format('HH:mm'), dayjs(row.endAt).format('HH:mm')]
  } : {
    ids: [], dates: [], shiftType: 'DAY', times: ['08:00', '20:00'],
    dutyLeaderId: directors.value.length === 1 ? directors.value[0].id : null, attendanceStatus: 'NORMAL'
  }
  visible.value = true
}

function editLine(row) {
  stale.value = false
  form.value = row ? { ...row } : {
    workshopId: shop.value, relationType: 'DIRECT', effectiveFrom: toIsoDateTime(dayjs()), status: 'ENABLED'
  }
  visible.value = true
}

// 控件返回补齐前导零的 HH:mm，显示和保存使用同一个跨日判断。
const crossesMidnight = times => times[0] && times[1] && times[1] < times[0]
const endDate = (date, times) => crossesMidnight(times) ? toIsoDate(dayjs(date).add(1, 'day')) : date

// 一条班次占一个实际时间段。跨午夜时仅结束日期加一天，周日夜班仍属于本周。
function buildShifts(f) {
  const dates = f.id ? [f.dates] : f.dates
  if (!f.ids.length || !dates?.length || !dates[0] || !f.times[0] || !f.times[1] || !f.dutyLeaderId) return []
  return f.ids.flatMap(employeeId => dates.map(shiftDate => ({
    id: f.id, version: f.version, employeeId, workshopId: shop.value, shiftDate, shiftType: f.shiftType,
    startAt: shiftDate + 'T' + f.times[0] + ':00',
    endAt: endDate(shiftDate, f.times) + 'T' + f.times[1] + ':00',
    dutyLeaderId: f.dutyLeaderId, attendanceStatus: f.attendanceStatus, substituteId: f.substituteId || null
  })))
}

// 发生冲突时，关闭弹窗和点击刷新均重新读取班表，不继续显示旧窗口的时间。
function refreshIfStale() {
  if (stale.value) load()
}

async function save() {
  if (saving.value || stale.value) return
  saving.value = true
  try {
    const f = form.value
    if (tab.value === 'shifts') {
      if (f.times[0] && f.times[0] === f.times[1]) return ElMessage.warning('上下班时间不能相同')
      const items = buildShifts(f)
      if (!items.length) return ElMessage.warning('请选齐人员、日期、起止时间和值班主任')
      if (f.attendanceStatus === 'TRANSFERRED' && !f.substituteId) return ElMessage.warning('调班时请选择代班人')
      await saveShifts(items)
    } else {
      if (!f.userId || !f.leaderId || !f.effectiveFrom) return ElMessage.warning('请选择员工、上级和生效时间')
      if (f.effectiveTo && !dayjs(f.effectiveTo).isAfter(f.effectiveFrom)) return ElMessage.warning('失效时间应晚于生效时间')
      await saveReportingLine({ ...f, effectiveTo: f.effectiveTo || null })
    }
    visible.value = false
    ElMessage.success('已保存')
    await load()
  } catch (error) {
    // 版本冲突后必须重新打开新记录，不把新版本号套在旧表单上重试。
    if (tab.value === 'shifts' && error.code === 409) stale.value = true
  } finally {
    saving.value = false
  }
}

async function copy() {
  if (copying.value) return
  copying.value = true
  try {
    await ElMessageBox.confirm('将上周常规班次复制到 ' + from.value + ' 至 ' + to.value + '，请核对请假、调班与加班安排。', '复制排班')
    await copyWeek(shop.value, from.value)
    ElMessage.success('排班已复制')
    await load()
  } catch {
    // 用户取消或接口拒绝时，保留原有班表。
  } finally {
    copying.value = false
  }
}
onMounted(refresh)
</script>

<style scoped>
.bar { display: flex; align-items: center; flex-wrap: wrap; gap: 12px; margin-bottom: 16px; }
.bar .el-button + .el-button { margin-left: 0; }
.shift-times { display: flex; align-items: center; gap: 10px; width: 100%; }
.shift-times :deep(.el-date-editor.el-input) { flex: 1; min-width: 0; width: 0; }
.fill { flex: 1; }
</style>
