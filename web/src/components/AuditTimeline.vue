<template>
  <el-timeline v-if="events.length">
    <el-timeline-item
      v-for="item in events"
      :key="item.operationNo"
      :timestamp="formatDateTime(item.occurredAt)"
      placement="top"
    >
      <div class="audit-item">
        <div class="audit-title">
          <el-tag size="small" type="info">{{ labelOf(AUDIT_BUSINESS_TYPE, item.businessType) }}</el-tag>
          <el-tag v-if="item.actionSource === 'APP' || item.actionSource === 'WEB'" size="small" type="info">
            {{ item.actionSource === 'APP' ? '安卓端' : '管理后台' }}
          </el-tag>
          <span class="audit-action">{{ actionLabel(item) }}</span>
          <span class="gig-muted">{{ item.actionSource === 'SYSTEM' ? '系统' : personName(item.operatorSnapshot, '账号 #' + (item.operatorId ?? '-')) }}</span>
          <el-tag v-if="item.onBehalfOfId" type="warning" size="small">代记 · {{ employee(item.onBehalfOfId) }}</el-tag>
        </div>

        <div v-if="item.previousState || item.nextState" class="gig-detail-label">
          状态：{{ stateLabel(item.previousState) }} → {{ stateLabel(item.nextState) }}
        </div>
        <div v-if="item.reason" class="gig-detail-label">原因：{{ item.reason }}</div>
        <div v-if="item.targetRecord" class="gig-detail-label">关联记录：{{ item.targetRecord }}</div>
        <div v-if="item.newBizNo" class="gig-detail-label">关联新单：{{ item.newBizNo }}</div>
        <details v-if="item.detail && item.businessType === 'REPAIR'" class="gig-detail-label">
          <summary>查看原始记录</summary>
          <code>{{ item.detail }}</code>
        </details>
        <div v-else-if="item.detail" class="gig-detail-label">明细：{{ item.detail }}</div>
        <div class="gig-mono gig-muted">
          流水 {{ item.operationNo }}
          <span v-if="item.requestId"> · 请求 {{ item.requestId }}</span>
        </div>
      </div>
    </el-timeline-item>
  </el-timeline>
  <el-empty v-else description="暂无操作记录" :image-size="60" />
</template>

<script setup>
import { formatDateTime, personName } from '@/utils/format'
import { AUDIT_ACTION, AUDIT_BUSINESS_TYPE, DEBUG_STATUS, REPAIR_STATUS, PURCHASE_STATUS, labelOf } from '@/constants/enums'

const props = defineProps({
  assignments: { type: Array, default: () => [] },
  events: { type: Array, default: () => [] }
})

function employee(id) {
  return props.assignments.find(row => row.employeeId === id)?.employeeName || '账号 #' + id
}

function actionLabel({ businessType, action }) {
  if (businessType === 'REPAIR' && action === 'CREATE') return '报修派工'
  return AUDIT_ACTION[action] ?? action ?? '-'
}

// 审计里的状态值可能是调试、维修或采购状态，依次尝试解析。
function stateLabel(state) {
  if (!state) return '-'
  return (
    DEBUG_STATUS[state]?.label ??
    REPAIR_STATUS[state]?.label ??
    PURCHASE_STATUS[state]?.label ??
    state
  )
}
</script>

<style scoped>
.audit-item {
  line-height: 1.7;
  overflow-wrap: anywhere;
}

summary { cursor: pointer; }

.audit-title {
  flex-wrap: wrap;
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 4px;
}

.audit-action {
  font-weight: 600;
}
</style>
