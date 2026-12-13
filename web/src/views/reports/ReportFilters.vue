<template>
  <div class="gig-toolbar filters">
    <el-select v-model="shopId" clearable filterable placeholder="全部授权车间" aria-label="统计车间" @change="submit">
      <el-option v-for="shop in shops" :key="shop.id" :value="shop.id" :label="shopName(shop)" />
    </el-select>
    <span>{{ domain.date }}</span>
    <el-date-picker v-model="range" type="daterange" value-format="YYYY-MM-DD" :clearable="false"
                    start-placeholder="开始日期" end-placeholder="结束日期" range-separator="至"
                    :shortcuts="shortcuts" @change="submit" />
    <el-radio-group v-model="period" aria-label="趋势粒度" @change="submit">
      <el-radio-button v-for="(label, key) in PERIOD_LABEL" :key="key" :value="key">{{ label }}</el-radio-button>
    </el-radio-group>
  </div>
  <div class="gig-toolbar filters">
    <el-select v-if="domain.key === 'REPAIR'" v-model="text.objectType" clearable
               placeholder="全部报修对象" aria-label="报修对象" @change="submit">
      <el-option v-for="item in optionsOf(REPAIR_OBJECT_TYPE)" :key="item.value" :value="item.value" :label="item.label" />
    </el-select>
    <el-input v-for="(hint, key) in domain.fields" :key="key" v-model="text[key]" clearable
              :maxlength="100" :placeholder="hint" :aria-label="hint" @keyup.enter="submit" @clear="submit" />
    <el-button type="primary" icon="Search" @click="submit">查询</el-button>
    <el-button @click="reset">重置</el-button>
  </div>
  <el-alert v-if="invalid" :title="invalid" type="warning" :closable="false" />
  <p v-else-if="dirty" class="gig-muted">筛选条件已变更，请点击查询或按回车键更新统计。</p>
</template>

<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import dayjs from 'dayjs'
import { optionsOf, REPAIR_OBJECT_TYPE } from '@/constants/enums'
import { PERIOD_LABEL } from '@/constants/reports'

const props = defineProps({ domain: Object, shops: Array })
const emit = defineEmits(['submit', 'invalidate'])

// 日历不用浏览器所在时区决定“今天”。日期参数含首尾两天，后端按东八区自然日取数。
function today() {
  return dayjs(new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Hong_Kong' }).format(new Date()))
}
const dates = (start, end) => [start.toDate(), end.toDate()]
const shortcuts = [
  { text: '今日', value: () => dates(today(), today()) },
  { text: '本周至今', value: () => dates(today().subtract((today().day() + 6) % 7, 'day'), today()) },
  { text: '本月至今', value: () => dates(today().startOf('month'), today()) },
  { text: '上月', value: () => dates(today().subtract(1, 'month').startOf('month'), today().startOf('month').subtract(1, 'day')) }
]
const currentMonth = () => [today().startOf('month').format('YYYY-MM-DD'), today().format('YYYY-MM-DD')]
const range = ref(currentMonth())
const period = ref('DAY')
const shopId = ref(null)
const text = ref({})
const dirty = ref(false)
const invalid = computed(() => {
  if (range.value?.length !== 2) return '请选择起止日期'
  const days = dayjs(range.value[1]).diff(range.value[0], 'day')
  if (!Number.isFinite(days) || days < 0) return '日期范围无效'
  return days >= 366 ? '统计范围最多 366 个自然日，含首尾两天' : ''
})

function shopName(shop) {
  return props.shops.some(other => other.id !== shop.id && other.name === shop.name)
    ? `${shop.name}（工厂 #${shop.factoryId} · 车间 #${shop.id}）` : shop.name
}

// 草稿变动立即撤下旧结果和下载入口；只有已提交的条件才能用于下钻或生成报表。
watch([range, period, shopId, text], () => {
  if (!dirty.value) emit('invalidate')
  dirty.value = true
}, { deep: true, flush: 'sync' })

function submit() {
  if (invalid.value) return
  const [startDate, endDate] = range.value
  const query = { domain: props.domain.key, startDate, endDate, period: period.value, workshopId: shopId.value || null }
  const shop = props.shops.find(item => item.id === shopId.value)
  const scope = [props.domain.label, shop ? shopName(shop) : '全部授权车间', startDate + ' 至 ' + endDate,
    '按' + PERIOD_LABEL[period.value] + '统计']
  for (const [key, hint] of Object.entries(props.domain.fields)) {
    const value = text.value[key]?.trim()
    if (value) {
      query[key] = value
      scope.push(hint + '「' + value + '」')
    }
  }
  if (props.domain.key === 'REPAIR' && text.value.objectType) {
    query.objectType = text.value.objectType
    scope.push(REPAIR_OBJECT_TYPE[query.objectType].label)
  }
  dirty.value = false
  emit('submit', query, scope.join(' · '))
}

function reset() {
  range.value = currentMonth()
  period.value = 'DAY'
  shopId.value = null
  text.value = {}
  submit()
}

// 切换统计对象沿用日期与车间，人员、单号等条件的含义因业务而异，不能跨页签沿用。
watch(() => props.domain.key, () => {
  text.value = {}
  submit()
})
onMounted(submit)
</script>

<style scoped>
.filters .el-date-editor { width: 270px; flex: 0 1 270px; }
.filters .el-select { width: 180px; }
.filters .el-input { width: 178px; }
.filters .el-input:last-of-type { width: 235px; }
.filters .el-button + .el-button { margin-left: 0; }
</style>
