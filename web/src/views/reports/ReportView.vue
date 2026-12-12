<template>
  <div ref="top" class="gig-page">
    <section class="gig-card">
      <el-tabs v-if="domains.length" v-model="selected">
        <el-tab-pane v-for="item in domains" :key="item.key" :name="item.key" :label="item.label + '统计'" />
      </el-tabs>
      <el-empty v-if="!domain" description="当前账号无统计查询权限" />
      <el-skeleton v-else-if="loadingShops" :rows="2" animated />
      <el-empty v-else-if="!shops.length" :description="error || '暂无可统计的授权车间'">
        <el-button icon="Refresh" @click="loadShops">刷新车间</el-button>
      </el-empty>
      <template v-else>
        <ReportFilters :domain="domain" :shops="shops" @invalidate="invalidate" @submit="search" />
        <div class="basis">{{ domain.basis }}</div>
        <div v-if="report" class="line">
          <span>查询于 {{ time(report.asOf) }}（东八区）· 展示查询时的当前状态</span>
          <el-button link type="primary" @click="scrollTo(details)">查看明细{{ canExport ? '与导出' : '' }} ↓</el-button>
        </div>
      </template>
    </section>

    <section v-if="shops.length && error" class="gig-card">
      <el-alert :title="error" type="error" show-icon :closable="false" />
      <el-button class="retry" icon="Refresh" @click="retry">重新查询</el-button>
    </section>
    <section v-else-if="loading && !report" class="gig-card"><el-skeleton :rows="6" animated /></section>
    <div v-if="report && domain && report.domain === domain.key" class="result" v-loading="loading">
      <ReportAnalysis :report="report" :query="query" :domain="domain" @drill="drill" />
      <section ref="details" class="gig-card detail">
        <div class="line">
          <h2 class="gig-section-title">{{ domain.label }}明细 · {{ report.total }} 条</h2>
          <el-tag v-if="drillLabel" class="selection" closable @close="drill()">选中 {{ drillLabel }}</el-tag>
          <span v-else class="gig-muted">当前筛选下全部明细</span>
          <span class="gig-toolbar-spacer" />
          <el-button v-if="drillLabel" link type="primary" @click="drill()">清除下钻</el-button>
          <el-button link type="primary" @click="scrollTo(top)">返回统计 ↑</el-button>
        </div>
        <ReportExport v-if="canExport && !switching" :key="exportKey" :query="query" :domain="domain"
                      :scope="scope + ' · ' + (drillLabel || '全部明细')" @denied="deny" />
        <el-table :data="report.rows" border size="small" empty-text="当前条件下没有匹配明细">
          <el-table-column label="单号 / 状态" min-width="168">
            <template #default="{ row }">
              <router-link v-if="auth.has(domain.detail) && row.no" :to="bizRoute(domain.key, row.no)">
                {{ row.no }}
              </router-link>
              <strong v-else>{{ row.no }}</strong>
              <div>{{ row.status }}</div>
            </template>
          </el-table-column>
          <el-table-column label="车间 / 归属时间" min-width="150">
            <template #default="{ row }">
              <div>{{ row.workshop || '未采集' }}</div>
              <span class="gig-muted">{{ time(row.date) }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="subject" label="业务摘要" min-width="145" />
          <el-table-column :label="domain.person" min-width="98">
            <template #default="{ row }">{{ row.employee || '未采集' }}</template>
          </el-table-column>
          <el-table-column label="明细与时间节点" min-width="295">
            <template #default="{ row }">
              <div v-if="row.anomaly" class="anomaly">数据异常 · {{ row.anomaly }}</div>
              <div class="description">{{ row.detail || '未采集' }}</div>
            </template>
          </el-table-column>
        </el-table>
        <div v-if="report.total > 30" class="gig-pager">
          <el-pagination background layout="total, prev, pager, next" :pager-count="5" :disabled="loading"
                         :current-page="report.page" :page-size="30" :total="report.total" @current-change="page" />
        </div>
      </section>
    </div>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, shallowRef } from 'vue'
import dayjs from 'dayjs'
import { useAuthStore } from '@/stores/auth'
import { PERM } from '@/constants/permissions'
import { reportDomains } from '@/constants/reports'
import { reportWorkshops, queryReport } from '@/api/reports'
import { bizRoute } from '@/utils/navigation'
import ReportFilters from './ReportFilters.vue'
import ReportAnalysis from './ReportAnalysis.vue'
import ReportExport from './ReportExport.vue'

const auth = useAuthStore()
const domains = computed(() => reportDomains(auth))
const selected = ref(domains.value[0]?.key)
const domain = computed(() => domains.value.find(item => item.key === selected.value))
const canExport = computed(() => !!domain.value && auth.has(PERM.REPORT_EXPORT))
const top = ref()
const details = ref()
const shops = ref([])
const loadingShops = ref(false)
const loading = ref(false)
const switching = ref(false)
const error = ref('')
const report = shallowRef(null)
const query = shallowRef(null)
const scope = ref('')
const drillLabel = ref('')
const time = value => value ? dayjs(value).format('YYYY-MM-DD HH:mm:ss') : '未采集'
let generation = 0
let filters
let lastRequest

// 导出使用全部匹配数据，翻页时沿用任务；切换下钻条件时停止旧任务的页面轮询。
const exportKey = computed(() => JSON.stringify({ ...query.value, page: 1 }))

function scrollTo(element) {
  element?.scrollIntoView({ block: 'start' })
}

function invalidate() {
  generation++
  report.value = null
  query.value = null
  drillLabel.value = ''
  loading.value = false
  switching.value = false
  error.value = ''
  lastRequest = null
}

function deny() {
  invalidate()
  shops.value = []
  error.value = '统计范围或操作权限已变更，请刷新车间后重试'
}

async function loadShops() {
  if (!domain.value || loadingShops.value) return
  const request = ++generation
  loadingShops.value = true
  error.value = ''
  try {
    const options = await reportWorkshops()
    if (request === generation) shops.value = options
  } catch (e) {
    if (request !== generation) return
    if ([401, 403].includes(e.code)) deny()
    else error.value = e.message || '车间加载失败'
  } finally {
    loadingShops.value = false
  }
}

function search(criteria, description) {
  invalidate()
  filters = criteria
  scope.value = description
  run({ ...filters, page: 1 })
}

function drill(selection = {}, label = '') {
  // 每次下钻都从基础条件开始，避免上一次选中的指标与分组同时发送。
  switching.value = true
  run({ ...filters, ...selection, page: 1 }, label, true)
}

function page(value) {
  if (value !== report.value?.page && !loading.value && query.value) {
    run({ ...query.value, page: value }, drillLabel.value, true)
  }
}

function retry() {
  if (lastRequest) run(...lastRequest)
}

/** 汇总、图表和明细一次替换；后发请求优先，旧响应和旧权限错误都不影响新页面。 */
async function run(criteria, label = '', focusDetails = false) {
  const request = ++generation
  lastRequest = [criteria, label, focusDetails]
  loading.value = true
  error.value = ''
  try {
    const result = await queryReport(criteria)
    if (request !== generation || criteria.domain !== domain.value?.key) return
    if (result?.domain !== criteria.domain || !Array.isArray(result.metrics) ||
        !Array.isArray(result.groups) || !Array.isArray(result.rows)) {
      throw new Error('统计结果与查询不一致，请重新查询')
    }
    report.value = result
    query.value = criteria
    drillLabel.value = label
    if (focusDetails) {
      await nextTick()
      if (request === generation) scrollTo(details.value)
    }
  } catch (e) {
    if (request !== generation) return
    report.value = null
    if ([401, 403].includes(e.code)) deny()
    else error.value = e.message || '统计查询失败，请重试'
  } finally {
    if (request === generation) {
      loading.value = false
      switching.value = false
    }
  }
}

onMounted(loadShops)
onBeforeUnmount(() => { generation++ })
</script>

<style scoped>
.line { display: flex; align-items: center; flex-wrap: wrap; gap: 8px 14px; margin: 12px 0; }
.line h2 { margin: 0; }
.line:last-child { margin-bottom: 0; }
.basis, .line > span { color: #586b80; font-size: 13px; line-height: 1.65; }
.basis { padding: 8px 12px; background: #f5f8fc; border-left: 3px solid #85aeeb; }
.result, .detail, .retry { margin-top: 12px; }
.detail .line { margin-top: 0; }
.description { white-space: pre-line; }
.anomaly { color: #bc3838; font-weight: 600; }
a { color: #1769bf; text-decoration: none; }
a:hover { text-decoration: underline; }
.line .selection { max-width: 100%; height: auto; padding-block: 4px; color: #175da9; white-space: normal; overflow-wrap: anywhere; }
</style>
