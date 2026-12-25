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
              <template v-if="canApprove">
                <el-button type="primary" @click="approve">批准</el-button>
                <el-button type="danger" plain @click="openReject">驳回</el-button>
              </template>
              <el-button v-if="canProcure" type="primary" @click="openProcure">登记采购</el-button>
              <el-button v-if="canArrive" type="primary" @click="openArrive">登记到货</el-button>
              <el-button :disabled="saving" @click="reload">刷新</el-button>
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
          <el-descriptions-item label="领用说明">由当前领用责任人在 App 端确认</el-descriptions-item>
        </el-descriptions>

        <div class="gig-readonly-tip" style="margin-top: 8px">
          同一版本仅首次审批生效。若他人已处理，页面会自动刷新。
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
            @uploaded="reload"
          />
        </div>

        <div v-if="supplementTarget && canSupplement(supplementTarget)" style="margin-bottom: 12px">
          <AttachmentUploader
            biz-type="PURCHASE"
            :biz-no="order.purchaseNo"
            stage="SUPPLEMENT"
            :purchase-version="supplementTarget.purchaseVersion ?? order.version"
            :related-original-no="supplementTarget.attachmentNo"
            @uploaded="reload"
          />
        </div>

        <div class="gig-readonly-tip" style="margin-bottom: 12px">
          申请佐证由当前领用责任人在待审批阶段上传；到货凭证由本车间维修主管在采购中阶段上传，上传后仍需登记到货才算已到货。
          已提交的照片只能追加补拍，不能替换或删除。
        </div>

        <AttachmentGallery
          :attachments="detail.attachments"
          group-by-version
          :allow-supplement="canUploadArrived"
          :supplement-filter="canSupplement"
          @supplement="onSupplement"
        />
      </el-card>

      <el-card v-if="order" shadow="never" style="margin-top: 12px">
        <template #header><span class="gig-section-title">操作审计</span></template>
        <AuditTimeline :events="detail.events" />
      </el-card>

      <el-empty v-if="!order && !loading" description="采购单不存在或无权查看" />
    </div>

    <el-dialog v-model="rejectVisible" title="驳回采购申请" width="520px">
      <el-alert type="info" :closable="false" style="margin-bottom: 12px">
        驳回不会结束待料，当前领用责任人可修改后重提新版本。
      </el-alert>
      <el-form label-width="110px">
        <el-form-item label="驳回原因" required>
          <el-input
            v-model="rejectReason"
            type="textarea"
            :rows="3"
            maxlength="1000"
            show-word-limit
            placeholder="请输入驳回原因"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="rejectVisible = false">取消</el-button>
        <el-button type="danger" :loading="saving" :disabled="!rejectReason.trim() || !canApprove"
                   @click="submitReject">确认驳回</el-button>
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
        整单登记到货。{{ order?.currentReceiverId != null ? '登记后将通知当前领用责任人，并生成领用待办。' : '尚未指定领用责任人，本次登记不会发送领用通知。' }}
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
import { requestForForm } from '@/utils/request-id'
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

const rejectVisible = ref(false)
const rejectReason = ref('')
const approvalRequest = requestForForm('PURAPV')

const procureVisible = ref(false)
const procureFormRef = ref()
const procureForm = reactive({ description: '' })

const arriveVisible = ref(false)
const arriveFormRef = ref()
const arriveForm = reactive({ remark: '' })

const order = computed(() => detail.value?.order ?? null)

function isArrivalPhoto(item) {
  return item.stage === 'ARRIVED' && item.syncStatus === 'CONFIRMED' && item.bizNo === order.value?.purchaseNo &&
    item.purchaseVersion === order.value?.version
}

const arrivedCount = computed(() => (detail.value?.attachments ?? []).filter(isArrivalPhoto).length)

// 后端按当前业务角色、车间、最新版本和原维修单状态给出可办理动作。
function allowed(action, permission) {
  return !loading.value && !saving.value && order.value?.purchaseNo === purchaseNo.value &&
    order.value?.businessVersion != null && auth.has(permission) &&
    detail.value?.managementActions?.includes(action)
}

const canApprove = computed(() => allowed('APPROVE', PERM.PURCHASE_APPROVE))
const canProcure = computed(() => allowed('PROCURE', PERM.PURCHASE_PROCURE))
const canArrive = computed(() => allowed('ARRIVE', PERM.PURCHASE_ARRIVE) && arrivedCount.value > 0)
const canUploadArrived = computed(() =>
  allowed('UPLOAD_ARRIVED', PERM.ATTACHMENT_UPLOAD) && auth.has(PERM.PURCHASE_ARRIVE))

function canSupplement(item) {
  return canUploadArrived.value && isArrivalPhoto(item) && !!item.attachmentNo
}

// 切换采购版本时丢弃旧响应，避免迟到的请求覆盖新版本。
let generation = 0
async function reload() {
  const target = purchaseNo.value
  const token = ++generation
  closeForms()
  detail.value = null
  loading.value = !!target
  if (!target) return
  try {
    const result = await purchaseDetail(target)
    if (token === generation && result?.order?.purchaseNo === target) detail.value = result
  } catch {
    // 请求层统一提示，读取失败时不恢复旧操作。
  } finally {
    if (token === generation) loading.value = false
  }
}

function goBack() {
  // 从列表或关联维修单进入时回到原页面，直接打开详情时回到新的采购列表。
  const source = window.history.state
  if (source?.back && (['PurchaseOrderList', 'MessageList'].includes(source.fromOrderList) ||
    source.fromOrderDetail === 'RepairOrderDetail')) {
    router.back()
    return
  }
  router.push({ name: 'PurchaseOrderList' })
}

function openRepair(repairNo) {
  if (!repairNo) return
  router.push({ name: 'RepairOrderDetail', params: { repairNo }, state: { fromOrderDetail: 'PurchaseOrderDetail' } })
}

function openVersion(targetNo) {
  if (!targetNo || targetNo === purchaseNo.value) return
  // 同组版本共用一条详情历史，反复切换版本后一次返回即可回到原查询。
  const { fromOrderList, fromOrderDetail } = window.history.state ?? {}
  router.replace({
    name: 'PurchaseOrderDetail',
    params: { purchaseNo: targetNo },
    state: { fromOrderList, fromOrderDetail }
  })
}

let pendingForm

function closeForms() {
  pendingForm = null
  rejectVisible.value = procureVisible.value = arriveVisible.value = false
  supplementTarget.value = null
}

// 固定点击操作时的单号、业务版本和请求意图，不能把旧表单提交到新单。
function beginForm(allowedAction, request, visible) {
  if (!allowedAction.value) return
  pendingForm = {
    purchaseNo: order.value.purchaseNo,
    businessVersion: order.value.businessVersion,
    request,
    allowedAction,
    visible
  }
  if (visible) visible.value = true
  return pendingForm
}

async function submitForm(form, send, body, message) {
  if (!form || form !== pendingForm || form.visible?.value === false || saving.value) return
  if (!form.allowedAction.value || form.purchaseNo !== purchaseNo.value ||
    form.businessVersion !== order.value?.businessVersion) {
    await reload()
    return
  }
  saving.value = true
  try {
    await send(form.request({ purchaseNo: form.purchaseNo, businessVersion: form.businessVersion, ...body }))
    if (form !== pendingForm) return
    ElMessage.success(message)
    await reload()
  } catch (error) {
    if (form === pendingForm && [403, 409].includes(error.code)) await reload()
  } finally {
    saving.value = false
  }
}

function approve() {
  const form = beginForm(canApprove, approvalRequest)
  return submitForm(form, approvePurchase, { result: 'APPROVED' }, '已批准')
}

function openReject() {
  rejectReason.value = ''
  beginForm(canApprove, approvalRequest, rejectVisible)
}

function submitReject() {
  const reason = rejectReason.value.trim()
  if (!reason || !rejectVisible.value || pendingForm?.visible !== rejectVisible) return
  return submitForm(pendingForm, approvePurchase, { result: 'REJECTED', reason }, '已驳回')
}

function openProcure() {
  procureForm.description = ''
  beginForm(canProcure, requestForForm('PURPRO'), procureVisible)
}

function submitProcure() {
  return submitForm(pendingForm, procurePurchase, {
    description: procureForm.description.trim() || undefined
  }, '已登记采购')
}

function openArrive() {
  arriveForm.remark = ''
  beginForm(canArrive, requestForForm('PURARR'), arriveVisible)
}

function submitArrive() {
  return submitForm(pendingForm, arrivePurchase, {
    remark: arriveForm.remark.trim() || undefined
  }, order.value?.currentReceiverId != null ? '已登记到货，已通知当前领用责任人' : '已登记到货，待指定领用责任人')
}

function onSupplement(attachment) {
  if (canSupplement(attachment)) supplementTarget.value = attachment
}

watch(purchaseNo, reload, { immediate: true })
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
