<template>
  <div class="export">
    <div class="line">
      <strong>XLSX 报表</strong>
      <span class="gig-muted">{{ domain.sheets }}，包含统计汇总与筛选口径</span>
      <span class="gig-toolbar-spacer" />
      <el-button v-if="pollError" :loading="busy" @click="poll">重查进度</el-button>
      <el-button v-else-if="job?.status === 'READY' && !expired" type="primary" icon="Download"
                 :loading="busy" @click="download">下载 XLSX</el-button>
      <el-button v-else type="primary" icon="Download" :loading="busy || pending"
                 :disabled="pending" @click="create">
        {{ pending ? '报表生成中' : job ? '重新生成' : error ? '重试导出' : '导出全部匹配明细' }}
      </el-button>
    </div>
    <p class="gig-muted">{{ scope }} · 导出包含生成时所有匹配页面的明细</p>
    <div v-if="job" class="line">
      <el-tag :type="tagType">{{ status }}</el-tag>
      <span v-if="job.count != null">主表 {{ job.count }} 条记录</span>
      <span>提交于 {{ time(job.createdAt) }}</span>
      <span v-if="job.generatedAt">生成于 {{ time(job.generatedAt) }}</span>
      <span v-if="job.expiresAt">失效时间 {{ time(job.expiresAt) }}</span>
    </div>
    <el-alert v-if="error || job?.error" :title="error || job.error" type="error" :closable="false" show-icon />
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, ref } from 'vue'
import dayjs from 'dayjs'
import { createReportExport, reportExportStatus, reportWorkbook } from '@/api/reports'

// 父组件按筛选和下钻键重建此组件。切换条件后，原任务不再轮询或触发下载。
const props = defineProps({ domain: Object, query: Object, scope: String })
const emit = defineEmits(['denied'])
const job = ref(null)
const busy = ref(false)
const error = ref('')
const pollError = ref(false)
const expired = ref(false)
let disposed = false
let timer
const pending = computed(() => !expired.value && job.value?.status === 'PENDING')
const status = computed(() => expired.value ? '已失效' : {
  PENDING: '生成中', READY: '可下载', FAILED: '生成失败'
}[job.value?.status])
const tagType = computed(() => expired.value ? 'info' : {
  PENDING: 'warning', READY: 'success', FAILED: 'danger'
}[job.value?.status])
const time = value => dayjs(value).format('YYYY-MM-DD HH:mm:ss')

function fail(e) {
  if (disposed) return
  if ([401, 403].includes(e.code)) return emit('denied')
  if (job.value && ([404, 410].includes(e.code) || remainingTime(job.value) <= 0)) expired.value = true
  error.value = e.message || '报表请求失败，请重试'
}

/** 服务端 LocalDateTime 采用东八区，下载时仍由服务端复核授权和期限。 */
function remainingTime(task) {
  if (!task.expiresAt) return NaN
  return Date.parse(task.expiresAt.replace(' ', 'T') + '+08:00') - Date.now()
}

/** 等上一轮状态查询完成后再计时，网络中断只重查原任务，不重复提交。 */
function accept(result) {
  if (disposed) return
  if (!result?.id || (job.value && result.id !== job.value.id) ||
      !['PENDING', 'READY', 'FAILED'].includes(result.status)) {
    throw new Error('未能确认导出任务，请重试')
  }
  job.value = result
  clearTimeout(timer)
  const remaining = remainingTime(result)
  if (remaining <= 0) {
    expired.value = true
  } else if (pending.value) {
    timer = setTimeout(poll, 2000)
  } else if (result.status === 'READY' && Number.isFinite(remaining)) {
    timer = setTimeout(() => { expired.value = true }, remaining)
  }
}

async function create() {
  if (busy.value || pending.value) return
  clearTimeout(timer)
  busy.value = true
  job.value = null
  expired.value = false
  error.value = ''
  try {
    accept(await createReportExport({ ...props.query, page: 1 }))
  } catch (e) {
    fail(e)
  } finally {
    busy.value = false
  }
}

async function poll() {
  if (disposed || busy.value || !pending.value) return
  busy.value = true
  error.value = ''
  pollError.value = false
  try {
    accept(await reportExportStatus(job.value.id))
  } catch (e) {
    fail(e)
    pollError.value = !expired.value
  } finally {
    busy.value = false
  }
}

async function download() {
  if (busy.value || expired.value || job.value?.status !== 'READY') return
  busy.value = true
  error.value = ''
  try {
    const blob = await reportWorkbook(job.value.id)
    if (disposed) return
    const link = document.createElement('a')
    link.href = URL.createObjectURL(blob)
    link.download = `${props.domain.label}报表_${props.query.startDate}_${props.query.endDate}_${job.value.id.slice(-8)}.xlsx`
    link.hidden = true
    document.body.appendChild(link)
    try {
      link.click()
    } finally {
      link.remove()
      setTimeout(() => URL.revokeObjectURL(link.href), 1000)
    }
  } catch (e) {
    fail(e)
  } finally {
    busy.value = false
  }
}

onBeforeUnmount(() => {
  disposed = true
  clearTimeout(timer)
})
</script>

<style scoped>
.export { background: #f5f8fc; border: 1px solid #e3eaf4; padding: 12px 16px; margin: 12px 0; border-radius: 6px; }
.line { display: flex; align-items: center; gap: 8px 14px; flex-wrap: wrap; }
p { margin: 6px 0; overflow-wrap: anywhere; }
.el-alert { margin-top: 8px; }
</style>
