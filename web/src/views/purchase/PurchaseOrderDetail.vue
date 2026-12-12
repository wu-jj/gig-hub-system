<template>
  <div class="gig-page">
    <el-page-header class="detail-header" @back="goBack" :content="`采购单 ${purchaseNo}`" />

    <div v-loading="loading">
      <el-card v-if="order" shadow="never">
        <template #header>
          <div class="card-header">
            <div class="header-left">
              <span class="gig-section-title">基本信息</span>
              <StatusTag :map="PURCHASE_STATUS" :value="order.status" />
              <el-tag size="small" type="info">第 {{ order.version }} 版</el-tag>
            </div>
            <div class="header-actions">
              <el-button v-if="canApprove" type="primary" @click="openApprove">审批</el-button>
              <el-button v-if="canProcure" type="primary" @click="openProcure">登记采购</el-button>
              <el-button v-if="canArrive" type="primary" @click="openArrive">登记到货</el-button>
              <el-button @click="reload">刷新</el-button>
            </div>
          </div>
        </template>

        <el-descriptions :column="3" size="small" border>
          <el-descriptions-item label="采购版本单号">{{ order.purchaseNo }}</el-descriptions-item>
          <el-descriptions-item label="采购组号">{{ order.groupNo }}</el-descriptions-item>
          <el-descriptions-item label="申请版本">第 {{ order.version }} 版</el-descriptions-item>
          <el-descriptions-item label="上一已驳回版本">{{ order.previousPurchaseNo || '-' }}</el-descriptions-item>
          <el-descriptions-item label="关联维修单">
            <el-button link type="primary" size="small" @click="openRepair(order.repairNo)">
              {{ order.repairNo }}
            </el-button>
          </el-descriptions-item>
          <el-descriptions-item label="申请维修员">{{ personName(order.requesterSnapshot) }}</el-descriptions-item>
          <el-descriptions-item label="申请时间">{{ formatDateTime(order.submittedAt) }}</el-descriptions-item>
          <el-descriptions-item label="物品行数">{{ order.itemCount ?? 0 }}</el-descriptions-item>
          <el-descriptions-item label="业务版本">{{ order.businessVersion ?? '-' }}</el-descriptions-item>
          <el-descriptions-item label="审批决定">
            <StatusTag :map="PURCHASE_APPROVAL_RESULT" :value="order.approvalResult" />
          </el-descriptions-item>
          <el-descriptions-item label="审批人">{{ personName(order.approvalSnapshot) }}</el-descriptions-item>
          <el-descriptions-item label="审批时间">{{ formatDateTime(order.approvalAt) }}</el-descriptions-item>
          <el-descriptions-item label="审批原因" :span="3">{{ order.approvalReason || '-' }}</el-descriptions-item>
          <el-descriptions-item label="采购经办">{{ personName(order.procuringSnapshot) }}</el-descriptions-item>
          <el-descriptions-item label="采购登记时间">{{ formatDateTime(order.procuringAt) }}</el-descriptions-item>
          <el-descriptions-item label="采购说明">{{ order.procuringDescription || '-' }}</el-descriptions-item>
          <el-descriptions-item label="到货登记人">{{ personName(order.arrivedSnapshot) }}</el-descriptions-item>
          <el-descriptions-item label="到货时间">{{ formatDateTime(order.arrivedAt) }}</el-descriptions-item>
          <el-descriptions-item label="到货凭证">{{ arrivedCount }} 张</el-descriptions-item>
          <el-descriptions-item label="领用人">{{ personName(order.receivedSnapshot) }}</el-descriptions-item>
          <el-descriptions-item label="领用时间">{{ formatDateTime(order.receivedAt) }}</el-descriptions-item>
          <el-descriptions-item label="领用说明">由原申请维修员在 App 端确认</el-descriptions-item>
        </el-descriptions>

        <div class="gig-readonly-tip" style="margin-top: 8px">
          同一版本只产生一次有效审批决定；写动作都需要携带当前业务版本，状态已被他人更新时服务端会返回冲突，请刷新后重试。
        </div>
      </el-card>

      <el-card v-if="order" shadow="never" style="margin-top: 12px">
        <template #header><span class="gig-section-title">本版本物品明细</span></template>
        <el-table :data="detail.items" size="small" border empty-text="暂无物品明细">
          <el-table-column prop="seq" label="行序" width="70" />
          <el-table-column prop="name" label="物品名称" min-width="160" />
          <el-table-column prop="specification" label="规格型号" min-width="200" />
          <el-table-column prop="quantity" label="数量" width="100" />
          <el-table-column label="单位" width="90">
            <template #default="{ row }">{{ row.unit || '-' }}</template>
          </el-table-column>
          <el-table-column prop="purpose" label="用途" min-width="220" />
        </el-table>
      </el-card>

      <el-card v-if="order" shadow="never" style="margin-top: 12px">
        <template #header>
          <div class="card-header">
            <span class="gig-section-title">同采购组版本历史</span>
            <span class="gig-muted">驳回后重提沿用原采购组并递增版本，旧版本不覆盖、不删除</span>
          </div>
        </template>
        <el-table :data="detail.versions" size="small" border empty-text="暂无版本历史">
          <el-table-column prop="version" label="版本" width="70" />
          <el-table-column label="采购单号" width="180">
            <template #default="{ row }">
              <el-button
                link
                type="primary"
                size="small"
                :disabled="row.purchaseNo === order.purchaseNo"
                @click="openVersion(row.purchaseNo)"
              >
                {{ row.purchaseNo }}
              </el-button>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="110">
            <template #default="{ row }">
              <StatusTag :map="PURCHASE_STATUS" :value="row.status" />
            </template>
          </el-table-column>
          <el-table-column prop="itemSummary" label="物品摘要" min-width="240">
            <template #default="{ row }">{{ row.itemSummary || '-' }}</template>
          </el-table-column>
          <el-table-column label="审批决定" width="110">
            <template #default="{ row }">
              <StatusTag :map="PURCHASE_APPROVAL_RESULT" :value="row.approvalResult" />
            </template>
          </el-table-column>
          <el-table-column prop="approvalReason" label="审批原因" min-width="200">
            <template #default="{ row }">{{ row.approvalReason || '-' }}</template>
          </el-table-column>
          <el-table-column prop="approvalSnapshot" label="审批人" min-width="140">
            <template #default="{ row }">{{ personName(row.approvalSnapshot) }}</template>
          </el-table-column>
          <el-table-column label="申请时间" width="170">
            <template #default="{ row }">{{ formatDateTime(row.submittedAt) }}</template>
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

        <div v-if="canUploadArrived && !supplementTarget" style="margin-bottom: 12px">
          <AttachmentUploader
            biz-type="PURCHASE"
            :biz-no="order.purchaseNo"
            stage="ARRIVED"
            :purchase-version="order.version"
            @uploaded="onUploaded"
          />
        </div>

        <div v-if="supplementTarget" style="margin-bottom: 12px">
          <AttachmentUploader
            biz-type="PURCHASE"
            :biz-no="order.purchaseNo"
            stage="SUPPLEMENT"
            :purchase-version="supplementTarget.purchaseVersion ?? order.version"
            :related-original-no="supplementTarget.attachmentNo"
            @uploaded="onUploaded"
          />
        </div>

        <div class="gig-readonly-tip" style="margin-bottom: 12px">
          申请佐证由申请维修员在待审批阶段上传；到货凭证由本车间维修主管在采购中阶段上传，上传后仍需登记到货才算已到货。
          已提交的照片只能追加补拍，不能替换或删除。
        </div>

        <AttachmentGallery
          :attachments="detail.attachments"
          group-by-version
          :allow-supplement="canSupplement"
          @supplement="onSupplement"
        />
      </el-card>

      <el-card v-if="order" shadow="never" style="margin-top: 12px">
        <template #header><span class="gig-section-title">操作审计</span></template>
        <AuditTimeline :events="detail.events" />
      </el-card>

      <el-empty v-if="!order && !loading" description="采购单不存在或无权查看" />
    </div>

    <el-dialog v-model="approveVisible" title="采购审批" width="520px">
      <el-alert type="info" :closable="false" style="margin-bottom: 12px">
        同车间主任或维修主管任一人首个有效决定即生效，另一人只可查看结果；驳回必须填写原因，且驳回本身不代表维修已恢复。
      </el-alert>
      <el-form ref="approveFormRef" :model="approveForm" :rules="approveRules" label-width="110px">
        <el-form-item label="审批决定" prop="result">
          <el-radio-group v-model="approveForm.result">
            <el-radio value="APPROVED">批准</el-radio>
            <el-radio value="REJECTED">驳回</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="审批原因" prop="reason">
          <el-input
            v-model="approveForm.reason"
            type="textarea"
            :rows="3"
            maxlength="1000"
            show-word-limit
            :placeholder="approveForm.result === 'REJECTED' ? '驳回必须填写原因' : '可不填'"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="approveVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitApprove">提交决定</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="procureVisible" title="登记采购" width="520px">
      <el-form ref="procureFormRef" :model="procureForm" label-width="110px">
        <el-form-item label="采购说明">
          <el-input
            v-model="procureForm.description"
            type="textarea"
            :rows="3"
            maxlength="1000"
            show-word-limit
            placeholder="记录采购渠道、经办说明等，可不填"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="procureVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitProcure">确认登记</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="arriveVisible" title="登记到货" width="520px">
      <el-alert type="info" :closable="false" style="margin-bottom: 12px">
        当前方案按整张采购申请整单到货；登记后将通知原申请维修员领用，并为其生成领用待办。
      </el-alert>
      <el-form ref="arriveFormRef" :model="arriveForm" label-width="110px">
        <el-form-item label="到货凭证">
          <el-tag type="success" size="small">已上传 {{ arrivedCount }} 张</el-tag>
        </el-form-item>
        <el-form-item label="到货说明">
          <el-input
            v-model="arriveForm.remark"
            type="textarea"
            :rows="3"
            maxlength="1000"
            show-word-limit
            placeholder="可不填"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="arriveVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitArrive">确认到货</el-button>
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
import { PURCHASE_APPROVAL_RESULT, PURCHASE_STATUS } from '@/constants/enums'
import { approvePurchase, arrivePurchase, procurePurchase, purchaseDetail } from '@/api/purchase'
import { newRequestId } from '@/utils/request-id'
import { formatDateTime, personName } from '@/utils/format'
import StatusTag from '@/components/StatusTag.vue'
import AttachmentGallery from '@/components/AttachmentGallery.vue'
import AttachmentUploader from '@/components/AttachmentUploader.vue'
import AuditTimeline from '@/components/AuditTimeline.vue'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()

const purchaseNo = computed(() => String(route.params.purchaseNo ?? ''))

const loading = ref(false)
const saving = ref(false)
const detail = ref(null)
const supplementTarget = ref(null)

const approveVisible = ref(false)
const approveFormRef = ref()
const approveForm = reactive({ result: 'APPROVED', reason: '' })

const procureVisible = ref(false)
const procureFormRef = ref()
const procureForm = reactive({ description: '' })

const arriveVisible = ref(false)
const arriveFormRef = ref()
const arriveForm = reactive({ remark: '' })

const approveRules = {
  result: [{ required: true, message: '请选择审批决定', trigger: 'change' }],
  reason: [
    {
      validator: (_rule, value, callback) => {
        if (approveForm.result === 'REJECTED' && !String(value ?? '').trim()) {
          callback(new Error('驳回必须填写原因'))
          return
        }
        callback()
      },
      trigger: 'blur'
    }
  ]
}

const order = computed(() => detail.value?.order ?? null)

const arrivedCount = computed(
  () => (detail.value?.attachments ?? []).filter((item) => item.stage === 'ARRIVED').length
)

const canApprove = computed(() => auth.has(PERM.PURCHASE_APPROVE) && order.value?.status === 'PENDING_APPROVAL')

const canProcure = computed(() => auth.has(PERM.PURCHASE_PROCURE) && order.value?.status === 'APPROVED')

// 后端要求登记到货前该版本至少已上传一张到货凭证，这里提前拦一层避免必然的失败请求。
const canArrive = computed(
  () => auth.has(PERM.PURCHASE_ARRIVE) && order.value?.status === 'PROCURING' && arrivedCount.value > 0
)

const canUploadArrived = computed(
  () =>
    auth.has(PERM.ATTACHMENT_UPLOAD) &&
    auth.has(PERM.PURCHASE_ARRIVE) &&
    order.value?.status === 'PROCURING'
)

const canSupplement = computed(() => auth.has(PERM.ATTACHMENT_UPLOAD) && !!order.value)

async function reload() {
  if (!purchaseNo.value) return
  loading.value = true
  try {
    detail.value = await purchaseDetail(purchaseNo.value)
  } catch {
    detail.value = null
  } finally {
    loading.value = false
  }
}

function goBack() {
  router.push({ name: 'PurchaseOrderList' })
}

function openRepair(repairNo) {
  if (!repairNo) return
  router.push({ name: 'RepairOrderDetail', params: { repairNo } })
}

function openVersion(targetNo) {
  if (!targetNo || targetNo === purchaseNo.value) return
  router.push({ name: 'PurchaseOrderDetail', params: { purchaseNo: targetNo } })
}

function businessVersion() {
  return order.value?.businessVersion ?? null
}

function openApprove() {
  approveForm.result = 'APPROVED'
  approveForm.reason = ''
  approveVisible.value = true
}

async function submitApprove() {
  if (!approveFormRef.value) return
  const valid = await approveFormRef.value.validate().catch(() => false)
  if (!valid) return

  saving.value = true
  try {
    await approvePurchase({
      requestId: newRequestId('PURAPV'),
      purchaseNo: purchaseNo.value,
      businessVersion: businessVersion(),
      result: approveForm.result,
      reason: approveForm.reason.trim() || undefined
    })
    ElMessage.success(approveForm.result === 'APPROVED' ? '已批准' : '已驳回')
    approveVisible.value = false
    await reload()
  } finally {
    saving.value = false
  }
}

function openProcure() {
  procureForm.description = ''
  procureVisible.value = true
}

async function submitProcure() {
  saving.value = true
  try {
    await procurePurchase({
      requestId: newRequestId('PURPRO'),
      purchaseNo: purchaseNo.value,
      businessVersion: businessVersion(),
      description: procureForm.description.trim() || undefined
    })
    ElMessage.success('已登记采购')
    procureVisible.value = false
    await reload()
  } finally {
    saving.value = false
  }
}

function openArrive() {
  arriveForm.remark = ''
  arriveVisible.value = true
}

async function submitArrive() {
  saving.value = true
  try {
    await arrivePurchase({
      requestId: newRequestId('PURARR'),
      purchaseNo: purchaseNo.value,
      businessVersion: businessVersion(),
      remark: arriveForm.remark.trim() || undefined
    })
    ElMessage.success('已登记到货，已通知原申请维修员领用')
    arriveVisible.value = false
    await reload()
  } finally {
    saving.value = false
  }
}

function onSupplement(attachment) {
  supplementTarget.value = attachment
}

async function onUploaded() {
  supplementTarget.value = null
  await reload()
}

// 版本历史里切换版本时路由参数变化，需要重新拉取该版本详情。
watch(purchaseNo, () => {
  supplementTarget.value = null
  reload()
})

reload()
</script>

<style scoped>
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
</style>
