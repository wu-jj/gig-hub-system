<template>
  <div>
    <el-empty v-if="!groups.length" description="暂无附件" :image-size="60" />

    <div v-for="group in groups" :key="group.key" class="gallery-group">
      <div class="gallery-group-title">
        {{ group.title }}
        <span class="gig-muted">（{{ group.items.length }} 张）</span>
      </div>

      <div class="gallery-grid">
        <div v-for="item in group.items" :key="item.attachmentNo" class="gallery-item">
          <el-image
            v-if="isImage(item.contentType) && urls.has(item.attachmentNo)"
            :src="urls.get(item.attachmentNo)"
            :preview-src-list="group.previews"
            :initial-index="group.previews.indexOf(urls.get(item.attachmentNo))"
            fit="cover"
            class="gallery-thumb"
            preview-teleported
            hide-on-click-modal
          >
            <template #error>
              <div class="gallery-broken">
                <el-icon :size="24"><PictureFilled /></el-icon>
                <el-button link type="primary" @click.stop="retry(item)">重新加载</el-button>
              </div>
            </template>
          </el-image>
          <div v-else-if="isImage(item.contentType)" class="gallery-broken">
            <span v-if="loading.has(item.attachmentNo)">照片加载中…</span>
            <template v-else>
              <span>照片读取失败</span>
              <el-button link type="primary" @click="retry(item)">重新加载</el-button>
            </template>
          </div>
          <div v-else class="gallery-file">
            <el-icon :size="28"><Document /></el-icon>
            <span class="gig-mono">{{ item.attachmentNo }}</span>
          </div>

          <div class="gallery-meta">
            <div class="gig-detail-label">编号：{{ item.attachmentNo }}</div>
            <div class="gig-detail-label">上传人：{{ personName(item.uploaderSnapshot, '账号 #' + (item.uploaderId ?? '-')) }}</div>
            <div class="gig-detail-label">拍摄时间：{{ formatDateTime(item.shotAt) }}</div>
            <div class="gig-detail-label">服务器接收：{{ formatDateTime(item.uploadedAt) }}</div>
            <div v-if="item.machineCode" class="gig-detail-label">机台水印：{{ item.machineCode }}</div>
            <div v-if="item.supplementReason" class="gig-detail-label">
              补拍原因：{{ item.supplementReason }}
            </div>
            <div v-if="item.relatedOriginalNo" class="gig-detail-label">
              关联原照：{{ item.relatedOriginalNo }}
            </div>
            <div class="gallery-actions">
              <el-button link size="small" type="primary" :loading="downloading.has(item.attachmentNo)" @click="download(item)">下载</el-button>
              <el-button
                v-if="allowSupplement && (!supplementFilter || supplementFilter(item))"
                link
                size="small"
                @click="emit('supplement', item)"
              >
                补拍
              </el-button>
            </div>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, shallowReactive, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { attachmentBlob } from '@/api/attachment'
import { getSessionId } from '@/api/http'
import { ATTACHMENT_STAGE } from '@/constants/enums'
import { formatDateTime, isImage, personName } from '@/utils/format'

const props = defineProps({
  attachments: { type: Array, default: () => [] },
  // 采购按版本分组，其余按轮次分组。
  groupByVersion: { type: Boolean, default: false },
  allowSupplement: { type: Boolean, default: false },
  supplementFilter: { type: Function, default: null }
})

const emit = defineEmits(['supplement'])

// 只保留当前详情中的照片。切单、撤下附件或退出页面时中止请求并回收浏览器资源。
const urls = shallowReactive(new Map())
const loading = shallowReactive(new Map())
const downloading = shallowReactive(new Map())
const requests = new Map()

function release(no) {
  requests.get(no)?.controller.abort()
  requests.delete(no)
  loading.delete(no)
  downloading.delete(no)
  if (urls.has(no)) {
    URL.revokeObjectURL(urls.get(no))
    urls.delete(no)
  }
}

/** 同一附件的并发读取共用一次请求，忽略切换账号或工单之前的迟到响应。 */
function readAttachment(no) {
  if (requests.has(no)) return requests.get(no).promise
  const controller = new AbortController()
  const session = getSessionId()
  const promise = attachmentBlob(no, controller.signal)
    .catch(() => null)
    .then(blob => controller.signal.aborted || session !== getSessionId() ? null : blob)
    .finally(() => {
      if (requests.get(no)?.controller === controller) requests.delete(no)
    })
  requests.set(no, { controller, promise })
  return promise
}

async function preview(item) {
  const no = item.attachmentNo
  if (urls.has(no) || loading.has(no)) return
  const task = readAttachment(no)
  loading.set(no, task)
  const blob = await task
  if (loading.get(no) !== task) return
  loading.delete(no)
  if (!blob) return
  urls.set(no, URL.createObjectURL(blob))
}

function retry(item) {
  release(item.attachmentNo)
  preview(item)
}

watch(
  () => (props.attachments ?? []).map(({ attachmentNo, contentType }) => ({ attachmentNo, contentType })),
  (list, previous) => {
    const retained = new Map(list.map(item => [item.attachmentNo, item.contentType]))
    for (const item of previous ?? []) {
      if (!retained.has(item.attachmentNo) || retained.get(item.attachmentNo) !== item.contentType) {
        release(item.attachmentNo)
      }
    }
    for (const item of list) {
      if (isImage(item.contentType)) preview(item)
    }
  },
  { immediate: true }
)

onBeforeUnmount(() => {
  for (const item of props.attachments ?? []) release(item.attachmentNo)
})

const groups = computed(() => {
  const map = new Map()
  for (const item of props.attachments ?? []) {
    const stageLabel = ATTACHMENT_STAGE[item.stage]?.label ?? item.stage ?? '未分类'
    const part = props.groupByVersion
      ? item.purchaseVersion != null
        ? `第 ${item.purchaseVersion} 版`
        : '未标版本'
      : item.roundNo != null
        ? `第 ${item.roundNo} 轮`
        : '未标轮次'
    const key = `${item.stage}|${part}`
    if (!map.has(key)) {
      map.set(key, { key, title: `${stageLabel} · ${part}`, items: [], previews: [] })
    }
    map.get(key).items.push(item)
    if (urls.has(item.attachmentNo)) map.get(key).previews.push(urls.get(item.attachmentNo))
  }
  return [...map.values()]
})

/** 下载时重新校验权限，不复用已过期的签名链接或历史预览内容。 */
async function download(item) {
  const no = item.attachmentNo
  if (downloading.has(no)) return
  const task = readAttachment(no)
  downloading.set(no, task)
  const blob = await task
  if (downloading.get(no) !== task) return
  downloading.delete(no)
  if (!blob) {
    ElMessage.error('附件读取失败，请检查权限或网络后重试')
    return
  }
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = `${no}${guessExt(item.contentType)}`
  document.body.appendChild(link)
  link.click()
  link.remove()
  // 留出浏览器接管下载的时间，避免立即释放导致下载中断。
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}

function guessExt(contentType) {
  if (!isImage(contentType)) return ''
  const subtype = contentType.split('/')[1]?.split(';')[0]
  return subtype ? `.${subtype === 'jpeg' ? 'jpg' : subtype}` : ''
}
</script>

<style scoped>
.gallery-group + .gallery-group {
  margin-top: 16px;
}

.gallery-group-title {
  font-size: 13px;
  font-weight: 600;
  margin-bottom: 8px;
}

.gallery-grid {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
}

.gallery-item {
  width: 190px;
  border: 1px solid var(--gig-border);
  border-radius: 6px;
  overflow: hidden;
  background: #fff;
}

.gallery-thumb,
.gallery-file,
.gallery-broken {
  width: 100%;
  height: 140px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  background: #f7f8fa;
  color: var(--gig-text-secondary);
  gap: 6px;
  font-size: 12px;
}

.gallery-meta {
  padding: 8px;
  line-height: 1.6;
}

.gallery-actions {
  display: flex;
  gap: 8px;
  margin-top: 4px;
}
</style>
