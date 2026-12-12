<template>
  <section class="gig-card analysis">
    <div class="headline">
      <h2 class="gig-section-title">{{ domain.label }}概览</h2>
      <span class="gig-muted">点击指标或图表查看对应明细，平均值与比率可核对样本</span>
    </div>
    <div class="metrics">
      <button v-for="metric in report.metrics" :key="metric.key" type="button"
              :class="{ active: query.metric === metric.key }" @click="chooseMetric(metric)">
        <span>{{ metric.label }}</span>
        <strong v-if="metric.value != null">{{ number(metric.value) }}<small>{{ metric.unit }}</small></strong>
        <strong v-else class="empty">{{ metric.unit === '分钟' ? '未采集' : '无数据' }}</strong>
        <small v-if="metric.samples != null">样本 {{ number(metric.samples) }}</small>
        <small v-if="metric.description">{{ metric.description }}</small>
      </button>
    </div>
  </section>

  <div class="panels">
    <section class="gig-card">
      <div class="headline">
        <h2 class="gig-section-title">按{{ PERIOD_LABEL[query.period] }}趋势</h2>
        <span class="legend">{{ domain.counts[0] }}</span>
        <span class="legend done">{{ domain.counts[1] }}</span>
      </div>
      <p>{{ domain.date }}归属{{ query.period === 'WEEK' ? '，每周一开始' : '' }} · 仅显示有记录的时段</p>
      <div v-if="periods.length" class="trend" :class="{ compact: periods.length > 7 }">
        <button v-for="item in periods" :key="item.key" type="button"
                :class="{ active: selected(trend, item) }" :title="pointLabel(item)"
                :aria-label="pointLabel(item)" @click="choose(trend, item)">
          <span class="bars">
            <span class="column" :style="{ height: ratio(item.count, trendMax) }"><b>{{ item.count }}</b></span>
            <span v-if="item.completed != null" class="column done" :style="{ height: ratio(item.completed, trendMax) }">
              <b>{{ item.completed }}</b>
            </span>
          </span>
          <small>{{ periods.length > 7 && query.period !== 'MONTH' ? item.label.slice(5) : item.label }}</small>
        </button>
      </div>
      <el-empty v-else :image-size="70" description="所选日期内暂无趋势数据" />
    </section>

    <section class="gig-card">
      <div class="headline">
        <h2 class="gig-section-title">分组分析</h2>
        <el-select v-if="groups.length" v-model="dimension" aria-label="分组维度">
          <el-option v-for="group in groups" :key="group.dimension" :value="group.dimension" :label="group.title" />
        </el-select>
      </div>
      <p v-if="group">{{ group.title }} · {{ hasCompleted ? domain.counts.join(' / ') : '点击分组查看原单' }}</p>
      <div v-if="entries.length" :key="group.dimension" class="distribution">
        <button v-for="item in entries" :key="item.key" type="button" :class="{ active: selected(group, item) }"
                @click="choose(group, item)">
          <span class="row">
            <span>{{ item.label }}</span>
            <b>{{ number(item.count) }}<template v-if="item.completed != null"> / {{ number(item.completed) }}</template></b>
          </span>
          <span class="track"><span :style="{ width: ratio(item.count, groupMax) }" /></span>
          <small v-if="item.detail">{{ item.detail }}</small>
        </button>
      </div>
      <el-empty v-else :image-size="70" description="当前分组暂无数据" />
    </section>
  </div>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { PERIOD_LABEL } from '@/constants/reports'

const props = defineProps({ report: Object, query: Object, domain: Object })
const emit = defineEmits(['drill'])
const dimension = ref('EMPLOYEE')
const trend = computed(() => props.report.groups.find(g => g.dimension === 'PERIOD'))
const periods = computed(() => trend.value?.entries ?? [])
const groups = computed(() => props.report.groups.filter(g => g.dimension !== 'PERIOD'))
const group = computed(() => groups.value.find(g => g.dimension === dimension.value))
const entries = computed(() => group.value?.entries ?? [])
const hasCompleted = computed(() => entries.value.some(item => item.completed != null))
watch(groups, options => {
  if (!options.some(g => g.dimension === dimension.value)) dimension.value = options[0]?.dimension
}, { immediate: true })

// 图表直接使用服务端的全量分组，表格换页不会重算总量。趋势双柱共用同一刻度。
const maximum = list => list.reduce((max, item) => Math.max(max, item.count, item.completed ?? 0), 1)
const trendMax = computed(() => maximum(periods.value))
const groupMax = computed(() => maximum(entries.value))
const ratio = (value, max) => `${100 * value / max}%`
const number = value => value.toLocaleString('zh-CN', { maximumFractionDigits: 4 })
const selected = (g, item) => props.query.dimension === g.dimension && props.query.groupKey === item.key

function pointLabel(item) {
  const [total, completed] = props.domain.counts
  return [item.label, total + ' ' + item.count, completed + ' ' + item.completed, item.detail].filter(Boolean).join(' · ')
}

/** 指标和分组互斥；仅回传服务端的原始键，不由展示文本推断查询条件。 */
function chooseMetric(metric) {
  emit('drill', { metric: metric.key }, metric.label)
}

function choose(g, item) {
  emit('drill', { dimension: g.dimension, groupKey: item.key }, `${g.title} · ${item.label}`)
}
</script>

<style scoped>
.analysis, .panels { color: #243850; }
.headline, .row { display: flex; align-items: center; flex-wrap: wrap; gap: 8px 16px; }
.headline { min-height: 32px; }
.headline h2 { margin: 0 auto 0 0; }
.headline .el-select { width: 190px; max-width: 100%; }
p, small, .legend, .gig-muted { font-size: 13px; line-height: 1.55; color: #586b80; }
p { margin: 4px 0 12px; }
button {
  color: inherit; font: inherit; text-align: left; cursor: pointer; background: #fff;
  border: 1px solid transparent; border-radius: 6px; overflow-wrap: anywhere; font-variant-numeric: tabular-nums;
}
.metrics { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(180px, 100%), 1fr)); gap: 10px; margin-top: 12px; }
.metrics button { display: flex; flex-direction: column; padding: 12px; gap: 4px; border-color: #e0e9f3; }
.metrics button:nth-child(-n+3) { background: #f6faff; }
.metrics strong { font-size: 24px; line-height: 32px; color: #175da9; }
.metrics strong small { margin-left: 4px; font-weight: normal; }
.metrics .empty { font-size: 17px; color: #748499; }
.panels { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 12px; margin-top: 12px; }
.panels .gig-card { margin: 0; min-width: 0; }
.legend::before { display: inline-block; content: ''; width: 10px; height: 10px; border-radius: 2px; margin-right: 6px; }
.trend { display: flex; overflow-x: auto; }
.trend button { flex: 1 0 98px; padding: 24px 0 6px; text-align: center; }
.trend.compact button { flex-basis: 70px; }
.bars {
  display: flex; justify-content: center; align-items: flex-end; gap: 14px; height: 162px;
  border-bottom: 1px solid #ccd9e9; margin-bottom: 6px;
  background: repeating-linear-gradient(0deg, transparent 0, transparent 39px, #e7edf5 39px, #e7edf5 40px);
}
.column { position: relative; width: 20px; border-radius: 3px 3px 0 0; }
.column, .legend::before, .track span { background: #387fd3; }
.column.done, .legend.done::before { background: #10a584; }
.column b { position: absolute; bottom: 100%; left: 50%; transform: translateX(-50%); font-size: 12px; }
.distribution { max-height: 245px; overflow-y: auto; }
.distribution button { width: 100%; padding: 8px; }
.row { justify-content: space-between; }
.row b { color: #175da9; }
.track, .track span { display: block; border-radius: 6px; height: 6px; }
.track { margin: 6px 0; background: #ecf2f9; }
button:hover, .metrics button:hover, button.active, .metrics button.active { border-color: #75a9ed; background: #eef6ff; }
@media (max-width: 1180px) { .panels { grid-template-columns: minmax(0, 1fr); } }
</style>
