<template>
  <div class="gig-page">
    <el-page-header class="detail-header" @back="goBack" :content="`维修单 ${repairNo}`" />

    <div v-loading="loading">
      <el-card v-if="order" shadow="never">
        <template #header>
          <div class="card-header">
            <div class="header-left">
              <span class="gig-section-title">基本信息</span>
              <StatusTag :map="REPAIR_STATUS" :value="order.status" />
              <StatusTag :map="REPAIR_URGENCY" :value="order.urgency" />
              <el-tag v-if="isTerminal" size="small" type="info">终态</el-tag>
            </div>
            <div class="header-actions">
              <el-button v-if="canVoid || voidBlocked" type="danger" plain :disabled="saving || voidBlocked" @click="openVoid">作废</el-button>
              <el-button :disabled="saving" @click="reload">刷新</el-button>
            </div>
          </div>
        </template>

        <div v-if="canConfirm" class="confirm-repair">
          <span>第 {{ order.currentRoundNo }} 轮 · 请先核实设备已正常运行，确认成功后结单。现场确认照选填。</span>
          <el-input v-model="successNote" placeholder="验收成功说明（选填）" maxlength="500" :disabled="saving" />
          <div>
            <el-button type="primary" :disabled="saving" @click="submitConfirm('SUCCESS')">确认维修成功</el-button>
            <el-button type="danger" plain :disabled="saving" @click="openRework">退回返工</el-button>
          </div>
        </div>
        <el-alert v-if="voidBlocked" type="warning" :closable="false" style="margin-bottom: 12px">
          存在未处置的采购单，请先完成采购处置再作废维修单。
        </el-alert>
        <el-descriptions :column="3" size="small" border>
          <el-descriptions-item label="维修单号">{{ order.repairNo }}</el-descriptions-item>
          <el-descriptions-item label="报修对象">
            {{ labelOf(REPAIR_OBJECT_TYPE, order.objectType) }}
          </el-descriptions-item>
          <el-descriptions-item label="对象编号">{{ order.objectCode || '-' }}</el-descriptions-item>
          <el-descriptions-item label="对象名称">{{ order.objectName || '-' }}</el-descriptions-item>
          <el-descriptions-item label="机台">{{ order.machineName || order.machineCode || '-' }}</el-descriptions-item>
          <el-descriptions-item label="所在工位">{{ order.station || '-' }}</el-descriptions-item>
          <el-descriptions-item label="故障分类">{{ order.faultType || '-' }}</el-descriptions-item>
          <el-descriptions-item label="派工方式">{{ labelOf(ASSIGN_TYPE, order.assignType) }}</el-descriptions-item>
          <el-descriptions-item label="被派维修员">{{ personName(order.assigneeSnapshot) }}</el-descriptions-item>
          <el-descriptions-item label="派工人">{{ personName(order.dispatchedSnapshot) }}</el-descriptions-item>
          <el-descriptions-item label="派工时间">{{ formatDateTime(order.dispatchedAt) }}</el-descriptions-item>
          <el-descriptions-item label="接单时间">{{ formatDateTime(order.acceptedAt) }}</el-descriptions-item>
          <el-descriptions-item label="期望修复时间">{{ formatDateTime(order.expectedAt) }}</el-descriptions-item>
          <el-descriptions-item label="结单时间">{{ formatDateTime(order.doneAt) }}</el-descriptions-item>
          <el-descriptions-item label="当前轮次">{{ order.currentRoundNo ?? 0 }}</el-descriptions-item>
          <el-descriptions-item label="返工次数">{{ order.reworkCount ?? 0 }}</el-descriptions-item>
          <el-descriptions-item label="纠错次数">{{ order.correctionCount ?? 0 }}</el-descriptions-item>
          <el-descriptions-item label="停机开始">{{ formatDateTime(order.downtimeStart) }}</el-descriptions-item>
          <el-descriptions-item label="停机结束">{{ formatDateTime(order.downtimeEnd) }}</el-descriptions-item>
          <el-descriptions-item label="业务版本">{{ order.businessVersion ?? '-' }}</el-descriptions-item>
          <el-descriptions-item v-if="order.relatedRepairNo" label="关联原单">{{ order.relatedRepairNo }}</el-descriptions-item>
          <el-descriptions-item label="故障说明" :span="3">{{ order.faultDescription || '-' }}</el-descriptions-item>
          <el-descriptions-item label="备注" :span="3">{{ order.remark || '-' }}</el-descriptions-item>
          <el-descriptions-item v-if="order.voidReason" label="作废原因" :span="3">
            {{ order.voidReason }}
          </el-descriptions-item>
          <el-descriptions-item v-if="order.voidAt" label="作废时间" :span="3">
            {{ formatDateTime(order.voidAt) }}
          </el-descriptions-item>
        </el-descriptions>


      </el-card>

      <RepairWorkflowPanel v-if="order" :detail="detail" @changed="reload" />

      <el-card v-if="order" shadow="never" style="margin-top: 12px">
        <template #header>
          <div class="card-header">
            <span class="gig-section-title">单据计时</span>
            <el-tag v-if="timing?.hasOpenWait" type="warning" size="small">存在未结束的待料区间</el-tag>
          </div>
        </template>
        <el-alert
          v-if="timing?.abnormal"
          title="计时异常，请核对原始记录"
          :description="timing.anomalies?.join('；')"
          type="warning"
          show-icon
          :closable="false"
          style="margin-bottom: 12px"
        />
        <el-descriptions :column="4" size="small" border>
          <el-descriptions-item label="响应时长">{{ formatMinutes(timing?.responseMinutes) }}</el-descriptions-item>
          <el-descriptions-item label="维修工时">{{ formatMinutes(timing?.repairMinutes) }}</el-descriptions-item>
          <el-descriptions-item label="本轮已历时">
            {{ formatMinutes(timing?.currentRoundElapsedMinutes) }}
          </el-descriptions-item>
          <el-descriptions-item label="修复周期">{{ formatMinutes(timing?.cycleMinutes) }}</el-descriptions-item>
          <el-descriptions-item label="已结束待料">{{ formatMinutes(timing?.waitMinutes) }}</el-descriptions-item>
          <el-descriptions-item label="未结束待料">{{ formatMinutes(timing?.openWaitMinutes) }}</el-descriptions-item>
          <el-descriptions-item label="停机时长">
            {{ formatMinutes(timing?.downtimeMinutes, order.downtimeStart && order.downtimeEnd ? '时间异常' : '未采集') }}
          </el-descriptions-item>
          <el-descriptions-item label="口径">待料不扣减维修工时</el-descriptions-item>
        </el-descriptions>
        <div class="gig-readonly-tip" style="margin-top: 8px">
          响应时长＝首轮到岗－首轮接单；维修工时＝已完工轮到岗至完工之和；待料区间重叠只算一次，未结束部分单列暂估；停机时长只取独立停机字段。时间倒置的区间不计入时长。
        </div>
      </el-card>

      <el-card v-if="order" shadow="never" style="margin-top: 12px">
        <template #header><span class="gig-section-title">维修轮次与验收结论</span></template>
        <el-table :data="detail.rounds" size="small" border empty-text="暂无维修轮次">
          <el-table-column prop="roundNo" label="轮次" width="70" />
          <el-table-column label="轮次原因" width="110">
            <template #default="{ row }">{{ labelOf(ROUND_REASON, row.reasonType) }}</template>
          </el-table-column>
          <el-table-column label="到岗时间" width="170">
            <template #default="{ row }">{{ formatDateTime(row.startedAt) }}</template>
          </el-table-column>
          <el-table-column label="完工时间" width="170">
            <template #default="{ row }">{{ formatDateTime(row.finishedAt) }}</template>
          </el-table-column>
          <el-table-column label="请求到场" width="170">
            <template #default="{ row }">{{ formatDateTime(row.confirmRequestedAt) }}</template>
          </el-table-column>
          <el-table-column label="有效工时" width="120">
            <template #default="{ row }">
              <el-text v-if="row.startedAt && row.finishedAt && row.repairMinutes == null" type="warning">时间异常</el-text>
              <template v-else>
                {{ row.inProgress ? `进行中 ${formatMinutes(row.elapsedMinutes)}` : formatMinutes(row.repairMinutes) }}
              </template>
            </template>
          </el-table-column>
          <el-table-column label="验收结论" width="110">
            <template #default="{ row }">
              <StatusTag :map="REPAIR_CONFIRM_RESULT" :value="row.confirmResult" />
            </template>
          </el-table-column>
          <el-table-column prop="confirmReason" label="结论说明" min-width="180">
            <template #default="{ row }">{{ row.confirmReason || '-' }}</template>
          </el-table-column>
          <el-table-column label="确认时间" width="170">
            <template #default="{ row }">{{ formatDateTime(row.confirmAt) }}</template>
          </el-table-column>
          <el-table-column prop="correctionReason" label="纠错原因" min-width="160">
            <template #default="{ row }">{{ row.correctionReason || '-' }}</template>
          </el-table-column>
          <el-table-column label="被纠错轮" width="100">
            <template #default="{ row }">{{ row.relatedRoundNo ?? '-' }}</template>
          </el-table-column>
        </el-table>
      </el-card>

      <el-card v-if="order" shadow="never" style="margin-top: 12px">
        <template #header>
          <div class="card-header">
            <span class="gig-section-title">待料区间</span>
            <el-tag v-if="openWaitCount" type="warning" size="small">{{ openWaitCount }} 段未结束</el-tag>
          </div>
        </template>
        <el-table :data="detail.waitRecords" size="small" border empty-text="暂无待料区间">
          <el-table-column prop="roundNo" label="轮次" width="70" />
          <el-table-column label="关联采购" width="180">
            <template #default="{ row }">
              <el-button
                v-if="row.purchaseNo"
                link
                type="primary"
                size="small"
                @click="openPurchase(row.purchaseNo)"
              >
                {{ row.purchaseNo }}
              </el-button>
              <span v-else>-</span>
            </template>
          </el-table-column>
          <el-table-column label="开始时间" width="170">
            <template #default="{ row }">{{ formatDateTime(row.startedAt) }}</template>
          </el-table-column>
          <el-table-column label="结束时间" width="170">
            <template #default="{ row }">{{ formatDateTime(row.endedAt) }}</template>
          </el-table-column>
          <el-table-column label="时长" width="120">
            <template #default="{ row }">
              {{ formatMinutes(row.minutes, '时间异常') }}{{ row.open && row.minutes != null ? '（暂估）' : '' }}
            </template>
          </el-table-column>
          <el-table-column prop="resumeReason" label="恢复原因" min-width="180">
            <template #default="{ row }">{{ row.resumeReason || '-' }}</template>
          </el-table-column>
          <el-table-column label="状态" width="100">
            <template #default="{ row }">
              <el-tag :type="row.open ? 'warning' : 'success'" size="small">
                {{ row.open ? '待料中' : '已结束' }}
              </el-tag>
            </template>
          </el-table-column>
        </el-table>
      </el-card>

      <el-card v-if="order" shadow="never" style="margin-top: 12px">
        <template #header>
          <div class="card-header">
            <span class="gig-section-title">凭证附件</span>
            <el-button v-if="supplementTarget" link type="info" @click="supplementTarget = null">
              取消补拍
            </el-button>
          </div>
        </template>

        <div v-if="(canFault || canConfirmPhoto) && !supplementTarget" class="upload-row">
          <AttachmentUploader
            biz-type="REPAIR"
            :biz-no="order.repairNo"
            v-if="canFault"
            stage="FAULT"
            :round-no="order.currentRoundNo ?? null"
            :machine-code="order.machineCode || ''"
            @uploaded="onUploaded"
          />
          <AttachmentUploader
            biz-type="REPAIR"
            :biz-no="order.repairNo"
            v-if="canConfirmPhoto"
            stage="CONFIRM"
            :round-no="order.currentRoundNo ?? null"
            :machine-code="order.machineCode || ''"
            @uploaded="onUploaded"
          />
        </div>

        <div v-if="supplementTarget && canSupplement(supplementTarget)" style="margin-bottom: 12px">
          <AttachmentUploader
            biz-type="REPAIR"
            :biz-no="order.repairNo"
            stage="SUPPLEMENT"
            :round-no="supplementTarget.roundNo ?? order.currentRoundNo ?? null"
            :machine-code="order.machineCode || ''"
            :dispatch-no="supplementTarget.dispatchNo ?? null"
            :related-original-no="supplementTarget.attachmentNo"
            @uploaded="onUploaded"
          />
        </div>

        <div class="gig-readonly-tip" style="margin-bottom: 12px">
          到岗照与完工照由被派维修员在 App 端上传，Web 端只读；已提交的照片只能追加补拍，不能替换或删除。
        </div>

        <AttachmentGallery
          :attachments="detail.attachments"
          :allow-supplement="canFault || canConfirmPhoto"
          :supplement-filter="canSupplement"
          @supplement="onSupplement"
        />
      </el-card>

      <el-card v-if="order" shadow="never" style="margin-top: 12px">
        <template #header><span class="gig-section-title">操作审计</span></template>
        <AuditTimeline :events="detail.events" :assignments="detail.assignments" />
      </el-card>

      <el-empty v-if="!order && !loading" description="维修单不存在或无权查看" />
    </div>

    <el-dialog v-model="confirmVisible" title="退回返工" width="520px">
      <el-alert type="info" :closable="false" style="margin-bottom: 12px">
        第 {{ order?.currentRoundNo }} 轮退回后，原单保留本轮记录并追加返工轮次。原维修员不能继续时转为待交接。
      </el-alert>
      <el-input v-model="reworkReason" type="textarea" :rows="3" maxlength="500" show-word-limit
                :disabled="saving" placeholder="请填写返工原因（必填）" />
      <template #footer>
        <el-button @click="confirmVisible = false">取消</el-button>
        <el-button type="danger" :loading="saving" :disabled="!canConfirm || !reworkReason.trim()"
                   @click="submitConfirm('REWORK')">确认退回返工</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="voidVisible" title="作废维修单" width="520px">
      <el-alert type="warning" :closable="false" style="margin-bottom: 12px">
        作废后原记录、轮次、附件与采购全部保留。
      </el-alert>
      <el-form ref="voidFormRef" :model="voidForm" :rules="voidRules" label-width="110px">
        <el-form-item v-if="order?.relatedRepairNo" label="已关联工单">
          {{ order.relatedRepairNo }}（不能覆盖）
        </el-form-item>
        <el-form-item v-else label="重复报修保留单">
          <el-input v-model.trim="voidForm.relatedRepairNo" maxlength="32" placeholder="重复报修时填写本车间同一对象的其他未作废工单号" />
        </el-form-item>
        <el-form-item label="作废原因" prop="reason">
          <el-input
            v-model="voidForm.reason"
            type="textarea"
            :rows="3"
            maxlength="500"
            show-word-limit
            placeholder="说明作废原因"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="voidVisible = false">取消</el-button>
        <el-button type="danger" :loading="saving" @click="submitVoid">确认作废</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { PERM } from '@/constants/permissions'
import {
  ASSIGN_TYPE,
  REPAIR_CONFIRM_RESULT,
  REPAIR_OBJECT_TYPE,
  REPAIR_STATUS,
  REPAIR_URGENCY,
  ROUND_REASON,
  labelOf
} from '@/constants/enums'
import { confirmRepairOrder, repairOrderDetail, voidRepairOrder } from '@/api/repair'
import RepairWorkflowPanel from './RepairWorkflowPanel.vue'
import { requestForForm } from '@/utils/request-id'
import { formatDateTime, formatMinutes, personName } from '@/utils/format'
import StatusTag from '@/components/StatusTag.vue'
import AttachmentGallery from '@/components/AttachmentGallery.vue'
import AttachmentUploader from '@/components/AttachmentUploader.vue'
import AuditTimeline from '@/components/AuditTimeline.vue'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()

const repairNo = computed(() => String(route.params.repairNo ?? ''))

const loading = ref(false)
const saving = ref(false)
const detail = ref(null)
const supplementTarget = ref(null)

const confirmVisible = ref(false)
const successNote = ref('')
const reworkReason = ref('')
const confirmRequest = requestForForm('REPCFM')

const voidVisible = ref(false)
const voidFormRef = ref()
const voidForm = reactive({ reason: '', relatedRepairNo: '' })
let formRequest

const voidRules = {
  reason: [{ required: true, whitespace: true, message: '请填写作废原因', trigger: 'blur' }]
}

const order = computed(() => detail.value?.order ?? null)
const timing = computed(() => detail.value?.timing ?? null)

const openWaitCount = computed(() => (detail.value?.waitRecords ?? []).filter((item) => item.open).length)

// 后端要求确认轮次必须等于当前轮，且本轮尚未产生有效结论。
const currentRound = computed(() =>
  (detail.value?.rounds ?? []).find((item) => item.roundNo === order.value?.currentRoundNo) ?? null
)

const isTerminal = computed(() => ['SUCCESS', 'VOIDED'].includes(order.value?.status))

const canConfirm = computed(
  () =>
    !loading.value && order.value?.repairNo === repairNo.value && order.value?.businessVersion != null &&
    auth.has(PERM.REPAIR_CONFIRM) && detail.value?.availableActions?.includes('CONFIRM') &&
    order.value?.status === 'WAIT_CONFIRM' &&
    !!currentRound.value &&
    !currentRound.value.confirmResult
)

const voidBlocked = computed(() => auth.has(PERM.REPAIR_VOID) && !isTerminal.value
  && detail.value?.voidBlockedByPurchase === true)
const canVoid = computed(() => auth.has(PERM.REPAIR_VOID) && !voidBlocked.value
  && detail.value?.availableActions?.includes('VOID') && !isTerminal.value)

// 升级经办人可以验收，但上传确认照仍需属于本车间。
const canUpload = computed(() => auth.has(PERM.ATTACHMENT_UPLOAD) && !auth.roles.includes('超级管理员')
  && auth.workshopId != null && auth.workshopId === order.value?.workshopId
  && !!currentRound.value && !isTerminal.value)
const canFault = computed(() => canUpload.value && auth.has(PERM.REPAIR_CREATE) && auth.roles.includes('车间主任'))
const canConfirmPhoto = computed(() => canUpload.value && canConfirm.value)

function canSupplement(item) {
  return item.bizType === 'REPAIR' && item.bizNo === order.value?.repairNo
    && item.uploaderId === auth.userId && item.roundNo === order.value?.currentRoundNo
    && ((item.stage === 'FAULT' && canFault.value) || (item.stage === 'CONFIRM' && canConfirmPhoto.value))
}

let detailRequest = 0
async function reload() {
  if (!repairNo.value) return
  const id = ++detailRequest
  loading.value = true
  try {
    const result = await repairOrderDetail(repairNo.value)
    if (id !== detailRequest) return
    if (result?.order?.businessVersion !== order.value?.businessVersion) {
      confirmVisible.value = voidVisible.value = false
      successNote.value = reworkReason.value = ''
    }
    detail.value = result
    if (supplementTarget.value && !canSupplement(supplementTarget.value)) supplementTarget.value = null
  } catch {
    if (id === detailRequest) detail.value = null
  } finally {
    if (id === detailRequest) loading.value = false
  }
}

function goBack() {
  // 采购列表和采购详情都能打开关联维修单，返回时保留各自的来源。
  const source = window.history.state
  if (source?.back && (['RepairOrderList', 'PurchaseOrderList', 'MessageList'].includes(source.fromOrderList) ||
    source.fromOrderDetail === 'PurchaseOrderDetail')) {
    router.back()
    return
  }
  router.push({ name: 'RepairOrderList' })
}

function openPurchase(purchaseNo) {
  router.push({ name: 'PurchaseOrderDetail', params: { purchaseNo }, state: { fromOrderDetail: 'RepairOrderDetail' } })
}

function businessVersion() {
  return order.value?.businessVersion ?? null
}

function openRework() {
  if (!canConfirm.value || saving.value) return
  reworkReason.value = ''
  confirmVisible.value = true
}

async function submitConfirm(result) {
  if (saving.value || !canConfirm.value || !['SUCCESS', 'REWORK'].includes(result)) return
  const source = order.value
  const reason = result === 'REWORK' ? reworkReason.value.trim() : successNote.value.trim()
  if (result === 'REWORK' && (!confirmVisible.value || !reason)) return

  saving.value = true
  try {
    await confirmRepairOrder(confirmRequest({
      repairNo: source.repairNo,
      roundNo: source.currentRoundNo,
      businessVersion: source.businessVersion,
      result,
      reason: reason || undefined
    }))
    if (source !== order.value) return
    ElMessage.success(result === 'SUCCESS' ? '已确认维修成功' : '已退回返工')
    confirmVisible.value = false
    await reload()
  } catch (error) {
    if (source === order.value && [403, 409].includes(error.code)) {
      confirmVisible.value = false
      voidVisible.value = false
      await reload()
    }
  } finally {
    saving.value = false
  }
}

function openVoid() {
  if (!canVoid.value) return
  formRequest = requestForForm('REPVOID')
  voidForm.relatedRepairNo = ''
  voidForm.reason = ''
  voidVisible.value = true
}

async function submitVoid() {
  if (saving.value || !canVoid.value || !voidFormRef.value) return
  const source = order.value
  const valid = await voidFormRef.value.validate().catch(() => false)
  if (!valid || saving.value || !canVoid.value || !voidVisible.value || source !== order.value) return

  saving.value = true
  try {
    await voidRepairOrder(formRequest({
      relatedRepairNo: voidForm.relatedRepairNo || undefined,
      repairNo: repairNo.value,
      businessVersion: businessVersion(),
      reason: voidForm.reason.trim()
    }))
    ElMessage.success('维修单已作废')
    voidVisible.value = false
    await reload()
  } catch (error) {
    if ([403, 409].includes(error.code)) {
      confirmVisible.value = false
      voidVisible.value = false
      await reload()
    }
  } finally {
    saving.value = false
  }
}

function onSupplement(attachment) {
  if (!canSupplement(attachment)) return
  supplementTarget.value = attachment
}

async function onUploaded() {
  supplementTarget.value = null
  await reload()
}

watch(repairNo, () => {
  detail.value = supplementTarget.value = null
  confirmVisible.value = voidVisible.value = false
  successNote.value = reworkReason.value = ''
  reload()
}, { immediate: true })
</script>

<style scoped>
.confirm-repair {
  display: grid;
  gap: 10px;
  margin-bottom: 16px;
}

.detail-header {
  margin-bottom: 12px;
}

.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.header-left {
  display: flex;
  align-items: center;
  gap: 8px;
}

.header-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.upload-row {
  display: flex;
  flex-wrap: wrap;
  gap: 16px;
  margin-bottom: 12px;
}
</style>
