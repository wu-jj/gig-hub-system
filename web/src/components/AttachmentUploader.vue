<template>
  <div class="uploader">
    <el-upload
      :show-file-list="false"
      :http-request="customUpload"
      :accept="accept"
      :multiple="multiple"
      :disabled="uploading"
    >
      <el-button type="primary" plain :loading="uploading">{{ buttonText }}</el-button>
    </el-upload>

    <el-button v-if="requireSupplementReason" link type="primary" @click="showReason = true">
      填写补拍原因
    </el-button>

    <span class="gig-readonly-tip">{{ tip }}</span>

    <el-dialog v-model="showReason" title="补拍原因" width="420px">
      <el-form label-position="top">
        <el-form-item label="补拍原因（必填）">
          <el-input
            v-model="supplementReason"
            type="textarea"
            :rows="3"
            maxlength="500"
            show-word-limit
            placeholder="说明为何需要补拍，例如原照片模糊、拍错对象"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showReason = false">取消</el-button>
        <el-button type="primary" @click="showReason = false">确定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, ref } from 'vue'
import dayjs from 'dayjs'
import { ElMessage } from 'element-plus'
import { uploadAttachment } from '@/api/attachment'
import { ATTACHMENT_STAGE } from '@/constants/enums'
import { newRequestId } from '@/utils/request-id'

const props = defineProps({
  bizType: { type: String, required: true },
  bizNo: { type: String, required: true },
  stage: { type: String, required: true },
  roundNo: { type: Number, default: null },
  dispatchNo: { type: Number, default: null },
  purchaseVersion: { type: Number, default: null },
  machineCode: { type: String, default: '' },
  // 补拍时传入原照编号；此时必须填写补拍原因。
  relatedOriginalNo: { type: String, default: '' },
  accept: { type: String, default: 'image/*' },
  multiple: { type: Boolean, default: true }
})

const emit = defineEmits(['uploaded'])

const uploading = ref(false)
const showReason = ref(false)
const supplementReason = ref('')

const requireSupplementReason = computed(() => !!props.relatedOriginalNo)
const stageLabel = computed(() => ATTACHMENT_STAGE[props.stage]?.label ?? props.stage)
const buttonText = computed(() => (requireSupplementReason.value ? `补拍${stageLabel.value}` : `上传${stageLabel.value}`))
const tip = computed(() =>
  requireSupplementReason.value
    ? `补拍将关联原照 ${props.relatedOriginalNo}，原图保留不可覆盖`
    : '已提交的照片只能追加，不能替换或删除'
)

async function customUpload(options) {
  if (requireSupplementReason.value && !supplementReason.value.trim()) {
    ElMessage.warning('请先填写补拍原因')
    showReason.value = true
    options.onError?.(new Error('缺少补拍原因'))
    return
  }

  const formData = new FormData()
  formData.append('bizType', props.bizType)
  formData.append('bizNo', props.bizNo)
  formData.append('stage', props.stage)
  // 拍摄时间取设备当前时间；后端另行记录服务器接收时间，两者不混用。
  // 后端按 ISO-8601 解析（LocalDateTime.parse），必须是 T 分隔，空格分隔会被直接拒绝。
  formData.append('shotAt', dayjs().format('YYYY-MM-DDTHH:mm:ss'))
  // 弱网或失败重传时保持同一 clientRecordId，避免生成重复凭证。
  formData.append('clientRecordId', newRequestId('WEBFILE'))
  if (props.roundNo !== null && props.roundNo !== undefined) formData.append('roundNo', String(props.roundNo))
  if (props.dispatchNo !== null && props.dispatchNo !== undefined) formData.append('dispatchNo', String(props.dispatchNo))
  if (props.purchaseVersion !== null && props.purchaseVersion !== undefined) {
    formData.append('purchaseVersion', String(props.purchaseVersion))
  }
  if (props.machineCode) formData.append('machineCode', props.machineCode)
  if (props.relatedOriginalNo) formData.append('relatedOriginalNo', props.relatedOriginalNo)
  if (requireSupplementReason.value) formData.append('supplementReason', supplementReason.value.trim())
  formData.append('file', options.file)

  uploading.value = true
  try {
    await uploadAttachment(formData)
    ElMessage.success('上传成功')
    if (requireSupplementReason.value) supplementReason.value = ''
    emit('uploaded')
    options.onSuccess?.()
  } catch (error) {
    options.onError?.(error)
  } finally {
    uploading.value = false
  }
}
</script>

<style scoped>
.uploader {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
</style>
