<template>
  <el-select v-model="schedule" clearable :loading="loading" placeholder="自动匹配当前班或下一班">
    <el-option v-for="row in choices" :key="row.id" :value="row.id"
               :label="time(row.startAt) + ' 至 ' + time(row.endAt) + (row.substituteId ? ' · 代班' : '')" />
  </el-select>
  <div class="gig-muted">{{ hint }}</div>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import dayjs from 'dayjs'
import { shiftSchedules } from '@/api/workflow'
import { toIsoDate } from '@/utils/format'

const schedule = defineModel()
const props = defineProps({ workshopId: Number, employeeId: Number })
const choices = ref([])
const loading = ref(false)
const failed = ref(false)
const time = at => dayjs(at).format('MM-DD HH:mm')
const hint = computed(() => {
  if (loading.value) return '正在查询排班…'
  if (failed.value) return '排班加载失败，提交时由服务器重新匹配。'
  return choices.value.length ? '不指定时优先匹配当前班，再选下一班。' : '近两周没有可选班次。未排班时按派出时间开始计时。'
})

// 夜班可能始于昨天。换人后清空原班次，过期的接口响应不能覆盖新选择。
watch(() => [props.workshopId, props.employeeId], async ([shop, user], _, onCleanup) => {
  let current = true
  onCleanup(() => { current = false })
  schedule.value = null
  choices.value = []
  failed.value = false
  loading.value = !!shop && !!user
  if (!loading.value) return
  try {
    const rows = await shiftSchedules(shop, toIsoDate(dayjs().subtract(1, 'day')), toIsoDate(dayjs().add(14, 'day')))
    if (current) choices.value = rows.filter(row =>
      (row.attendanceStatus === 'NORMAL' ? row.employeeId : row.substituteId) === user && dayjs(row.endAt).isAfter(dayjs()))
  } catch {
    if (current) failed.value = true
  } finally {
    if (current) loading.value = false
  }
}, { immediate: true })
</script>
