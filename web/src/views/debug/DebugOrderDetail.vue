<template>
  <div class="gig-page">
    <el-page-header class="detail-header" @back="goBack" :content="`调试单 ${orderNo}`" />

    <div v-loading="loading">
      <el-card v-if="order" shadow="never">
        <template #header>
          <div class="card-header">
            <div class="header-left">
              <span class="gig-section-title">基本信息</span>
              <StatusTag :map="DEBUG_STATUS" :value="order.status" />
              <StatusTag :map="PREPARATION_STATUS" :value="order.preparationStatus" />
            </div>
            <div class="header-actions">
              <el-button v-if="canPublish" type="primary" @click="openPublish">确认准备并派发</el-button>
              <el-button v-if="canReissue" type="primary" @click="openReissue">处理反馈并重派</el-button>
              <el-button v-if="canCorrection" type="warning" plain @click="openCorrection">追加纠错轮</el-button>
              <el-button v-if="canVoid" type="danger" plain @click="openVoid">作废</el-button>
              <el-button v-if="canRebuild" type="primary" :disabled="loading" @click="rebuildVisible = true">
                关联重建
              </el-button>
              <el-button @click="reload">刷新</el-button>
            </div>
          </div>
        </template>

        <el-descriptions :column="3" size="small" border>
          <el-descriptions-item label="调试单号">{{ order.orderNo }}</el-descriptions-item>
          <el-descriptions-item label="机台">{{ order.machineCode }} {{ order.machineName || '' }}</el-descriptions-item>
          <el-descriptions-item label="产品型号">{{ order.productModel }}</el-descriptions-item>
          <el-descriptions-item label="工序">{{ order.processName }}</el-descriptions-item>
          <el-descriptions-item label="当前批次">{{ order.currentDispatchNo ?? 0 }}</el-descriptions-item>
          <el-descriptions-item label="当前轮次">{{ order.currentRoundNo ?? 0 }}</el-descriptions-item>
          <el-descriptions-item label="被派调试员">{{ personName(order.assigneeSnapshot) }}</el-descriptions-item>
          <el-descriptions-item label="返工次数">{{ order.reworkCount ?? 0 }}</el-descriptions-item>
          <el-descriptions-item label="纠错次数">{{ order.correctionCount ?? 0 }}</el-descriptions-item>
          <el-descriptions-item label="首次派单时间">{{ formatDateTime(order.firstDispatchedAt) }}</el-descriptions-item>
          <el-descriptions-item label="最近派单时间">{{ formatDateTime(order.latestDispatchedAt) }}</el-descriptions-item>
          <el-descriptions-item label="期望完成时间">{{ formatDateTime(order.expectedAt) }}</el-descriptions-item>
          <el-descriptions-item label="完成时间">{{ formatDateTime(order.completedAt) }}</el-descriptions-item>
          <el-descriptions-item label="作废时间">{{ formatDateTime(order.voidAt) }}</el-descriptions-item>
          <el-descriptions-item label="业务版本">{{ order.businessVersion ?? '-' }}</el-descriptions-item>
          <el-descriptions-item label="程序说明" :span="3">{{ order.programDescription || '-' }}</el-descriptions-item>
          <el-descriptions-item label="备注" :span="3">{{ order.remark || '-' }}</el-descriptions-item>
          <el-descriptions-item v-if="order.voidReason" label="作废原因" :span="3">
            {{ order.voidReason }}
          </el-descriptions-item>
        </el-descriptions>

        <el-descriptions
          v-for="event in rebuildEvents"
          :key="event.operationNo"
          :column="3"
          size="small"
          border
          style="margin-top: 12px"
        >
          <el-descriptions-item :label="event.action === 'REBUILD' ? '重建新单' : '作废原单'">
            <el-link v-if="event.relatedNo" type="primary" @click="openRelated(event.relatedNo)">
              {{ event.relatedNo }}
            </el-link>
            <span v-else>—</span>
          </el-descriptions-item>
          <el-descriptions-item label="重建人">
            {{ personName(event.operatorSnapshot, '账号 #' + (event.operatorId ?? '-')) }}
          </el-descriptions-item>
          <el-descriptions-item label="重建时间">{{ formatDateTime(event.occurredAt) }}</el-descriptions-item>
          <el-descriptions-item label="重建原因（原单作废原因）" :span="3">{{ event.reason }}</el-descriptions-item>
        </el-descriptions>

        <div class="gig-readonly-tip" style="margin-top: 8px">
          写动作都需要携带当前业务版本；状态已被他人更新时服务端会返回冲突，请刷新后重试。
        </div>
      </el-card>

      <el-card v-if="order" shadow="never" style="margin-top: 12px">
        <template #header><span class="gig-section-title">准备记录</span></template>
        <el-table :data="detail.prepRecords" size="small" border empty-text="暂无准备记录">
          <el-table-column label="结果" width="100">
            <template #default="{ row }">
              <StatusTag :map="PREPARATION_STATUS" :value="row.result" />
            </template>
          </el-table-column>
          <el-table-column label="项目" min-width="220">
            <template #default="{ row }">
              <span v-if="row.preparedItems">已准备项目：{{ row.preparedItems.join('、') || '暂无' }}</span>
              <span v-else>{{ row.result === 'COMPLETED' ? '已确认项目' : '当时缺项' }}：{{ row.items || '无' }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="description" label="说明" min-width="220" />
          <el-table-column prop="relatedFeedbackNo" label="关联反馈" width="160">
            <template #default="{ row }">{{ row.relatedFeedbackNo || '-' }}</template>
          </el-table-column>
          <el-table-column prop="confirmedSnapshot" label="确认人" min-width="140" :formatter="(_row, _column, value) => personName(value)" />
          <el-table-column label="确认时间" width="170">
            <template #default="{ row }">{{ formatDateTime(row.confirmedAt) }}</template>
          </el-table-column>
        </el-table>
      </el-card>

      <el-card v-if="order" shadow="never" style="margin-top: 12px">
        <template #header><span class="gig-section-title">派发批次</span></template>
        <el-table :data="detail.dispatches" size="small" border empty-text="暂无派发批次">
          <el-table-column prop="dispatchNo" label="批次" width="80" />
          <el-table-column label="方式" width="100">
            <template #default="{ row }">{{ labelOf(ASSIGN_TYPE, row.assignType) }}</template>
          </el-table-column>
          <el-table-column prop="assigneeSnapshot" label="被派调试员" min-width="160" :formatter="(_row, _column, value) => personName(value)" />
          <el-table-column prop="dispatchedSnapshot" label="派发人" min-width="140" :formatter="(_row, _column, value) => personName(value)" />
          <el-table-column label="派发时间" width="170">
            <template #default="{ row }">{{ formatDateTime(row.dispatchedAt) }}</template>
          </el-table-column>
          <el-table-column label="接单时间" width="170">
            <template #default="{ row }">{{ formatDateTime(row.acceptedAt) }}</template>
          </el-table-column>
          <el-table-column prop="candidateSnapshot" label="候选集快照" min-width="220">
            <template #default="{ row }">
              <span class="gig-mono gig-muted">{{ shortText(row.candidateSnapshot, 80) }}</span>
            </template>
          </el-table-column>
        </el-table>
      </el-card>

      <el-card v-if="order" shadow="never" style="margin-top: 12px">
        <template #header>
          <div class="card-header">
            <span class="gig-section-title">现场准备反馈</span>
            <el-tag v-if="unhandledFeedbacks.length" type="danger" size="small">
              {{ unhandledFeedbacks.length }} 条待处理
            </el-tag>
          </div>
        </template>
        <el-table :data="detail.feedbacks" size="small" border empty-text="暂无现场反馈">
          <el-table-column prop="feedbackNo" label="反馈编号" width="170" />
          <el-table-column prop="dispatchNo" label="批次" width="80" />
          <el-table-column prop="roundNo" label="轮次" width="80" />
          <el-table-column prop="items" label="缺项" min-width="200" />
          <el-table-column label="反馈照编号" min-width="150">
            <template #default="{ row }">{{ row.attachmentNos?.join('、') || '无' }}</template>
          </el-table-column>
          <el-table-column prop="description" label="说明" min-width="200" />
          <el-table-column prop="feedbackSnapshot" label="反馈人" min-width="140" :formatter="(_row, _column, value) => personName(value)" />
          <el-table-column label="反馈时间" width="170">
            <template #default="{ row }">{{ formatDateTime(row.feedbackAt) }}</template>
          </el-table-column>
          <el-table-column label="处理" width="110">
            <template #default="{ row }">
              <el-tag :type="row.handled ? 'success' : 'danger'" size="small">
                {{ row.handled ? '已处理' : '待处理' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="resolutionDescription" label="处理说明" min-width="200">
            <template #default="{ row }">{{ row.resolutionDescription || '-' }}</template>
          </el-table-column>
          <el-table-column label="处理时间" width="170">
            <template #default="{ row }">{{ formatDateTime(row.handledAt) }}</template>
          </el-table-column>
        </el-table>
      </el-card>

      <el-card v-if="order" shadow="never" style="margin-top: 12px">
        <template #header><span class="gig-section-title">历轮结论与尺寸明细</span></template>
        <el-table :data="detail.rounds" size="small" border empty-text="暂无轮次">
          <el-table-column type="expand">
            <template #default="{ row }">
              <el-table
                v-if="row.defects?.length"
                :data="row.defects"
                size="small"
                border
                style="margin: 8px 0 8px 24px; width: auto"
              >
                <el-table-column prop="seq" label="序号" width="70" />
                <el-table-column prop="dimensionName" label="尺寸名称" min-width="160" />
                <el-table-column prop="standard" label="标准要求" min-width="160" />
                <el-table-column prop="measured" label="实测值" min-width="140" />
              </el-table>
              <div v-else class="gig-muted" style="margin: 8px 0 8px 24px">该轮无尺寸明细</div>
            </template>
          </el-table-column>
          <el-table-column prop="roundNo" label="轮次" width="70" />
          <el-table-column prop="dispatchNo" label="批次" width="70" />
          <el-table-column label="轮次原因" width="110">
            <template #default="{ row }">{{ labelOf(ROUND_REASON, row.reasonType) }}</template>
          </el-table-column>
          <el-table-column prop="description" label="调试说明" min-width="180">
            <template #default="{ row }">{{ row.description || '-' }}</template>
          </el-table-column>
          <el-table-column label="送检时间" width="170">
            <template #default="{ row }">{{ formatDateTime(row.submittedAt) }}</template>
          </el-table-column>
          <el-table-column prop="claimedSnapshot" label="领取检验员" min-width="140">
            <template #default="{ row }">{{ personName(row.claimedSnapshot) }}</template>
          </el-table-column>
          <el-table-column label="判定" width="100">
            <template #default="{ row }">
              <StatusTag :map="INSPECTION_RESULT" :value="row.inspectionResult" />
            </template>
          </el-table-column>
          <el-table-column prop="inspectionRemark" label="判定备注" min-width="180">
            <template #default="{ row }">{{ row.inspectionRemark || '-' }}</template>
          </el-table-column>
          <el-table-column prop="correctionReason" label="纠错原因" min-width="160">
            <template #default="{ row }">{{ row.correctionReason || '-' }}</template>
          </el-table-column>
          <el-table-column prop="relatedRoundNo" label="被纠错轮" width="100">
            <template #default="{ row }">{{ row.relatedRoundNo ?? '-' }}</template>
          </el-table-column>
        </el-table>
      </el-card>

      <el-card v-if="order" shadow="never" style="margin-top: 12px">
        <template #header>
          <div class="card-header">
            <span class="gig-section-title">凭证附件</span>
          </div>
        </template>

        <!-- 管理端只读展示调试凭证，通用附件上传权限不能替代本轮调试员的作业权限。 -->
        <div class="gig-readonly-tip" style="margin-bottom: 12px">
          调试凭证仅供查看和下载，作业照由当前调试员在 App 补拍。
        </div>
        <AttachmentGallery :attachments="detail.attachments" />
      </el-card>

      <el-card v-if="order" shadow="never" style="margin-top: 12px">
        <template #header><span class="gig-section-title">操作审计</span></template>
        <AuditTimeline :events="detail.events" />
      </el-card>

      <el-empty v-if="!order && !loading" description="调试单不存在或无权查看" />
    </div>

    <DebugOrderCreateDialog
      v-if="rebuildVisible && canRebuild"
      v-model="rebuildVisible"
      :source="order"
      @saved="reload"
      @conflict="reload"
    />

    <el-dialog v-model="publishVisible" title="确认准备完成并派发" width="520px">
      <el-form ref="publishFormRef" :model="publishForm" :rules="dispatchRules" label-width="110px">
        <el-form-item label="准备项目" prop="preparationItems">
          <el-checkbox-group v-model="publishForm.preparationItems">
            <el-checkbox v-for="item in PREPARATION_ITEMS" :key="item" :value="item">{{ item }}</el-checkbox>
          </el-checkbox-group>
          <el-text type="info">前四项必选，其他物品选填。</el-text>
        </el-form-item>
        <el-form-item label="准备说明">
          <el-input v-model="publishForm.preparationDescription" type="textarea" :rows="2" maxlength="500" />
        </el-form-item>
        <el-form-item label="派发方式" prop="assignType">
          <el-radio-group v-model="publishForm.assignType">
            <el-radio value="DESIGNATED">指定</el-radio>
            <el-radio value="RANDOM">随机</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="publishForm.assignType === 'DESIGNATED'" label="被派调试员" prop="assigneeId">
          <el-select v-model="publishForm.assigneeId" filterable placeholder="本车间启用调试员" style="width: 100%">
            <el-option
              v-for="item in candidates"
              :key="item.id"
              :label="candidateLabel(item)"
              :value="item.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="publishForm.remark" maxlength="500" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="publishVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" :disabled="!publishReady" @click="submitPublish">确认派发</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="reissueVisible" title="处理现场反馈并原单重派" width="520px">
      <el-form ref="reissueFormRef" :model="reissueForm" :rules="reissueRules" label-width="110px">
        <el-form-item label="现场反馈" prop="feedbackNo">
          <el-select v-model="reissueForm.feedbackNo" placeholder="选择待处理反馈" style="width: 100%">
            <el-option
              v-for="item in unhandledFeedbacks"
              :key="item.feedbackNo"
              :label="`${item.feedbackNo}（${item.items}）`"
              :value="item.feedbackNo"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="准备项目" prop="preparationItems">
          <el-checkbox-group v-model="reissueForm.preparationItems">
            <el-checkbox v-for="item in PREPARATION_ITEMS" :key="item" :value="item">{{ item }}</el-checkbox>
          </el-checkbox-group>
          <el-text type="info">前四项必选，其他物品选填。重派需填写处理说明。</el-text>
        </el-form-item>
        <el-form-item label="处理说明" prop="resolutionDescription">
          <el-input
            v-model="reissueForm.resolutionDescription"
            type="textarea"
            :rows="3"
            maxlength="500"
            show-word-limit
            placeholder="说明本次如何补齐准备缺项"
          />
        </el-form-item>
        <el-form-item label="派发方式" prop="assignType">
          <el-radio-group v-model="reissueForm.assignType">
            <el-radio value="DESIGNATED">指定</el-radio>
            <el-radio value="RANDOM">随机</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="reissueForm.assignType === 'DESIGNATED'" label="被派调试员" prop="assigneeId">
          <el-select v-model="reissueForm.assigneeId" filterable placeholder="本车间启用调试员" style="width: 100%">
            <el-option
              v-for="item in candidates"
              :key="item.id"
              :label="candidateLabel(item)"
              :value="item.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="reissueForm.remark" maxlength="500" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="reissueVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" :disabled="!reissueReady" @click="submitReissue">确认重派</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="voidVisible" title="作废调试单" width="460px">
      <el-alert type="warning" :closable="false" style="margin-bottom: 12px">
        作废后单据进入终态，原内容与历轮记录全部保留，关联待办同时失效。
      </el-alert>
      <el-form ref="voidFormRef" :model="voidForm" :rules="voidRules" label-width="90px">
        <el-form-item label="作废原因" prop="reason">
          <el-input
            v-model="voidForm.reason"
            type="textarea"
            :rows="3"
            maxlength="500"
            show-word-limit
            placeholder="必填"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="voidVisible = false">取消</el-button>
        <el-button type="danger" :loading="saving" @click="submitVoid">确认作废</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="correctionVisible" title="追加判错纠错轮" width="520px">
      <el-alert type="info" :closable="false" style="margin-bottom: 12px">
        旧结论保留不覆盖；仅车间主任或原判定检验员可追加纠错轮。
      </el-alert>
      <el-form ref="correctionFormRef" :model="correctionForm" :rules="correctionRules" label-width="110px">
        <el-form-item label="被纠错轮次" prop="relatedRoundNo">
          <el-select v-model="correctionForm.relatedRoundNo" placeholder="选择已有结论的轮次" style="width: 100%">
            <el-option
              v-for="item in judgedRounds"
              :key="item.roundNo"
              :label="`第 ${item.roundNo} 轮（${labelOf(INSPECTION_RESULT, item.inspectionResult)}）`"
              :value="item.roundNo"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="纠错类型" prop="correctionType">
          <el-radio-group v-model="correctionForm.correctionType">
            <el-radio value="EXECUTE">追加执行轮</el-radio>
            <el-radio value="INSPECT">追加检验轮</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="纠错原因" prop="reason">
          <el-input
            v-model="correctionForm.reason"
            type="textarea"
            :rows="3"
            maxlength="500"
            show-word-limit
            placeholder="必填"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="correctionVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitCorrection">确认追加</el-button>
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
  DEBUG_STATUS,
  INSPECTION_RESULT,
  PREPARATION_ITEMS,
  REQUIRED_PREPARATION_ITEMS,
  PREPARATION_STATUS,
  ROUND_REASON,
  labelOf
} from '@/constants/enums'
import {
  correctDebugOrder,
  debugCandidates,
  debugOrderDetail,
  publishDebugOrder,
  reissueDebugOrder,
  voidDebugOrder
} from '@/api/debug'
import { requestForForm } from '@/utils/request-id'
import { formatDateTime, personName, shortText } from '@/utils/format'
import StatusTag from '@/components/StatusTag.vue'
import AttachmentGallery from '@/components/AttachmentGallery.vue'
import AuditTimeline from '@/components/AuditTimeline.vue'
import DebugOrderCreateDialog from './DebugOrderCreateDialog.vue'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()

const orderNo = computed(() => String(route.params.orderNo ?? ''))

const loading = ref(false)
const saving = ref(false)
const detail = ref(null)
const candidates = ref([])
const rebuildVisible = ref(false)

const publishVisible = ref(false)
const publishFormRef = ref()
const publishForm = reactive({
  preparationItems: [],
  preparationDescription: '',
  assignType: 'DESIGNATED',
  assigneeId: null,
  remark: ''
})

const reissueVisible = ref(false)
const reissueFormRef = ref()
const reissueForm = reactive({
  feedbackNo: '',
  preparationItems: [],
  resolutionDescription: '',
  assignType: 'DESIGNATED',
  assigneeId: null,
  remark: ''
})

const voidVisible = ref(false)
const voidFormRef = ref()
const voidForm = reactive({ reason: '' })

const correctionVisible = ref(false)
const correctionFormRef = ref()
const correctionForm = reactive({ relatedRoundNo: null, correctionType: 'EXECUTE', reason: '' })

function preparationComplete(items) {
  return REQUIRED_PREPARATION_ITEMS.every(item => items.includes(item))
}

const dispatchRules = {
  preparationItems: [{ required: true, validator: (_rule, items) => preparationComplete(items),
    message: '请确认机台清扫、机台可作业、刀具和夹具', trigger: 'change' }],
  assignType: [{ required: true, message: '请选择派发方式', trigger: 'change' }],
  assigneeId: [{ required: true, message: '请选择被派调试员', trigger: 'change' }]
}

const reissueRules = {
  ...dispatchRules,
  feedbackNo: [{ required: true, message: '请选择待处理反馈', trigger: 'change' }],
  resolutionDescription: [{ required: true, whitespace: true, message: '请填写处理说明', trigger: 'blur' }]
}

const voidRules = {
  reason: [{ required: true, whitespace: true, message: '请填写作废原因', trigger: 'blur' }]
}

const correctionRules = {
  relatedRoundNo: [{ required: true, message: '请选择被纠错轮次', trigger: 'change' }],
  correctionType: [{ required: true, message: '请选择纠错类型', trigger: 'change' }],
  reason: [{ required: true, whitespace: true, message: '请填写纠错原因', trigger: 'blur' }]
}

const order = computed(() => detail.value?.order ?? null)
const sameWorkshop = computed(() => auth.factoryId != null && auth.factoryId === order.value?.factoryId &&
  auth.workshopId != null && auth.workshopId === order.value?.workshopId)
const isOrderDirector = computed(() => sameWorkshop.value && auth.roles.includes('车间主任') && !auth.roles.includes('超级管理员'))

// 重建后的新单也可能再次作废，分别展示它的来源和后续单据。
const rebuildEvents = computed(() => (detail.value?.events ?? [])
  .filter(event => event.action === 'REBUILD' || event.action === 'CREATE_FROM_VOID')
  .map(event => ({ ...event, relatedNo: event.action === 'REBUILD' ? event.newBizNo : event.targetRecord })))

const canRebuild = computed(() =>
  auth.has(PERM.DEBUG_CREATE) && isOrderDirector.value &&
  order.value.status === 'VOIDED' && order.value.businessVersion != null && !!order.value.voidReason?.trim() &&
  !rebuildEvents.value.some(event => event.action === 'REBUILD')
)

const unhandledFeedbacks = computed(() =>
  (detail.value?.feedbacks ?? []).filter((item) => !item.handled)
)

const judgedRounds = computed(() =>
  (detail.value?.rounds ?? []).filter(item => item.inspectionResult && (isOrderDirector.value ||
    (sameWorkshop.value && !auth.roles.includes('超级管理员') && auth.roles.includes('检验员') &&
      auth.userId != null && item.inspectedBy === auth.userId)))
)

const isTerminal = computed(() => ['QUALIFIED', 'VOIDED'].includes(order.value?.status))

const canPublish = computed(
  () =>
    isOrderDirector.value && auth.has(PERM.DEBUG_PUBLISH) && !order.value.firstDispatchedAt &&
    order.value?.status === 'PENDING_PREP' &&
    (order.value?.currentDispatchNo ?? 0) === 0 &&
    unhandledFeedbacks.value.length === 0
)

const canReissue = computed(
  () =>
    isOrderDirector.value && auth.has(PERM.DEBUG_REISSUE) &&
    order.value?.status === 'PENDING_PREP' &&
    unhandledFeedbacks.value.length > 0
)

const canVoid = computed(() => isOrderDirector.value && auth.has(PERM.DEBUG_VOID) && !isTerminal.value)

const canCorrection = computed(
  () =>
    auth.has(PERM.DEBUG_CORRECTION) &&
    !!order.value &&
    order.value.status !== 'VOIDED' &&
    (order.value.status === 'QUALIFIED' || detail.value.rounds?.some(item =>
      item.roundNo === order.value.currentRoundNo && item.inspectionResult)) &&
    judgedRounds.value.length > 0
)

// 既要有本车间启用候选，也要在指定模式下核对实际选中人。随机派发不沿用上次的指定人。
function dispatchReady(form) {
  if (!preparationComplete(form.preparationItems) || !candidates.value.length) return false
  return form.assignType === 'RANDOM' ||
    (form.assignType === 'DESIGNATED' && candidates.value.some(item => item.id === form.assigneeId))
}

const publishReady = computed(() => canPublish.value && dispatchReady(publishForm))
const reissueReady = computed(() => canReissue.value && dispatchReady(reissueForm) &&
  unhandledFeedbacks.value.some(item => item.feedbackNo === reissueForm.feedbackNo) &&
  reissueForm.resolutionDescription.trim().length > 0)

function candidateLabel(item) {
  const parts = [item.employeeNo, item.displayName].filter(Boolean)
  return parts.length ? parts.join(' · ') : item.username
}

let detailRequest = 0
async function reload() {
  if (!orderNo.value) return
  const id = ++detailRequest
  loading.value = true
  try {
    const result = await debugOrderDetail(orderNo.value)
    if (id === detailRequest) detail.value = result
  } catch {
    if (id === detailRequest) detail.value = null
  } finally {
    if (id === detailRequest) loading.value = false
  }
}

function openRelated(relatedNo) {
  // 新旧单互查共用一条详情历史，反复切换后仍能直接返回原筛选列表。
  router.replace({
    name: 'DebugOrderDetail',
    params: { orderNo: relatedNo },
    state: { fromOrderList: window.history.state?.fromOrderList }
  })
}

async function loadCandidates() {
  candidates.value = []
  if (!auth.has(PERM.DEBUG_CANDIDATES)) {
    ElMessage.warning('当前账号没有调试员候选查询权限')
    return false
  }
  const source = order.value
  const result = await debugCandidates().catch(() => null)
  if (source !== order.value || !result) return false
  candidates.value = result.filter(item => item.id != null && item.enabled && item.roles?.includes('调试员') &&
    item.factoryId === auth.factoryId && item.workshopId === auth.workshopId)
  if (!candidates.value.length) ElMessage.warning('本车间没有可派的启用调试员')
  return candidates.value.length > 0
}

function goBack() {
  // 只沿本次站内消息或调试列表的浏览历史返回，直接打开详情仍回调试单列表。
  const source = window.history.state?.fromOrderList
  if (['MessageList', 'DebugOrderList'].includes(source) && window.history.state?.back) {
    router.back()
    return
  }
  router.push({ name: 'DebugOrderList' })
}

// 同一单号、版本与表单内容重试时沿用请求号。刷新后不能把上次的选择提交到新单或新一轮。
let activeForm
function openAction(visible, prefix) {
  activeForm = { source: order.value, visible, request: requestForForm(prefix) }
  visible.value = true
}

async function submitAction(formRef, allowed, send, body, message) {
  const form = activeForm
  if (!form || !formRef.value || !form.visible.value || loading.value || saving.value || !allowed.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid || loading.value || saving.value || form !== activeForm || !form.visible.value || !allowed.value) return
  if (form.source !== order.value || form.source.orderNo !== orderNo.value || form.source.businessVersion == null) {
    form.visible.value = false
    ElMessage.warning('工单已更新，请重新核对后办理')
    return
  }
  saving.value = true
  try {
    await send(form.request({
      orderNo: form.source.orderNo,
      businessVersion: form.source.businessVersion,
      ...body()
    }))
    if (form !== activeForm) return
    ElMessage.success(message)
    form.visible.value = false
    await reload()
  } catch (error) {
    if (form === activeForm && [403, 409].includes(error.code)) {
      form.visible.value = false
      await reload()
    }
  } finally {
    saving.value = false
  }
}

async function openPublish() {
  if (saving.value || !canPublish.value || !(await loadCandidates())) return
  // 只回填明确记录的已准备项目，不从旧缺项反推。自定义项保留在原准备记录，不替代必备项。
  const prepared = detail.value.prepRecords?.at(-1)?.preparedItems ?? []
  publishForm.preparationItems = PREPARATION_ITEMS.filter(item => prepared.includes(item))
  publishForm.preparationDescription = ''
  publishForm.assignType = 'DESIGNATED'
  publishForm.assigneeId = null
  publishForm.remark = ''
  openAction(publishVisible, 'DBGPUB')
}

function dispatchBody(form) {
  return {
    preparationItems: [...form.preparationItems],
    assignType: form.assignType,
    assigneeId: form.assignType === 'DESIGNATED' ? form.assigneeId : undefined,
    remark: form.remark.trim() || undefined
  }
}

function submitPublish() {
  return submitAction(publishFormRef, publishReady, publishDebugOrder, () => ({
    ...dispatchBody(publishForm),
    preparationDescription: publishForm.preparationDescription.trim() || undefined
  }), '已确认准备并派发')
}

async function openReissue() {
  if (saving.value || !canReissue.value || !(await loadCandidates())) return
  reissueForm.feedbackNo = unhandledFeedbacks.value[0]?.feedbackNo ?? ''
  reissueForm.preparationItems = []
  reissueForm.resolutionDescription = ''
  reissueForm.assignType = 'DESIGNATED'
  reissueForm.assigneeId = candidates.value.find(item => item.id === order.value.currentAssigneeId)?.id ?? null
  reissueForm.remark = ''
  openAction(reissueVisible, 'DBGREI')
}

function submitReissue() {
  return submitAction(reissueFormRef, reissueReady, reissueDebugOrder, () => ({
    ...dispatchBody(reissueForm),
    feedbackNo: reissueForm.feedbackNo,
    resolutionDescription: reissueForm.resolutionDescription.trim()
  }), '已处理反馈并原单重派')
}

function openVoid() {
  if (saving.value || !canVoid.value) return
  voidForm.reason = ''
  openAction(voidVisible, 'DBGVOID')
}

function submitVoid() {
  return submitAction(voidFormRef, canVoid, voidDebugOrder, () => ({
    reason: voidForm.reason.trim()
  }), '调试单已作废')
}

function openCorrection() {
  if (saving.value || !canCorrection.value) return
  correctionForm.relatedRoundNo = judgedRounds.value[judgedRounds.value.length - 1]?.roundNo ?? null
  correctionForm.correctionType = 'EXECUTE'
  correctionForm.reason = ''
  openAction(correctionVisible, 'DBGCOR')
}

function submitCorrection() {
  if (!judgedRounds.value.some(item => item.roundNo === correctionForm.relatedRoundNo)) return
  return submitAction(correctionFormRef, canCorrection, correctDebugOrder, () => ({
    relatedRoundNo: correctionForm.relatedRoundNo,
    correctionType: correctionForm.correctionType,
    reason: correctionForm.reason.trim()
  }), '已追加纠错轮')
}

watch(orderNo, () => {
  activeForm = null
  // 同路由切换单号时 Vue 复用组件，先清除上一张单的资料和操作弹窗。
  detail.value = null
  rebuildVisible.value = false
  publishVisible.value = false
  reissueVisible.value = false
  voidVisible.value = false
  correctionVisible.value = false
  reload()
}, { immediate: true })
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
