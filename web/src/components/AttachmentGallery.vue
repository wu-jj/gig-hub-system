<template>
  <div v-if="expired" class="gig-muted">登录信息已变化，请刷新页面后查看附件。</div>
  <div v-else>
    <el-empty v-if="!groups.length" description="暂无附件" :image-size="60" />

    <div v-for="group in groups" :key="group.key" class="gallery-group">
      <div class="gallery-group-title">
        {{ group.title }}
        <span class="gig-muted">（{{ group.items.length }} 张）</span>
      </div>

      <div class="gallery-grid">
        <div v-for="item in group.items" :key="item.attachmentNo" class="gallery-item">
          <div v-if="isImage(item.contentType)" :key="item.contentType" v-visible="item.attachmentNo" class="gallery-thumb">
            <button
              v-if="thumbs.get(item.attachmentNo)"
              type="button"
              class="gallery-open"
              :aria-label="'放大查看 ' + item.attachmentNo"
              @click="openViewer(group, item.attachmentNo)"
            >
              <img :src="thumbs.get(item.attachmentNo)" alt="附件缩略图" @error="failThumb(item.attachmentNo)" />
            </button>
            <template v-else-if="thumbs.has(item.attachmentNo)">
              <span>缩略图加载失败</span>
              <el-button link type="primary" @click="preview(item.attachmentNo)">重新加载</el-button>
              <el-button link type="primary" @click="openViewer(group, item.attachmentNo, true)">查看原图</el-button>
            </template>
            <span v-else role="status">缩略图加载中… {{ thumbProgress.get(item.attachmentNo) }}</span>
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
              <el-button link size="small" type="primary" :loading="downloading.has(item.attachmentNo)" @click="download(item)">
                {{ isImage(item.contentType) ? '下载原图' : '下载' }}
              </el-button>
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
    <el-image-viewer
      v-if="activeNo"
      :url-list="viewerUrls"
      :initial-index="viewerIndex"
      teleported
      hide-on-click-modal
      @switch="showPhoto"
      @close="closeViewer"
    >
      <template #progress>
        <span class="gallery-progress">
          {{ viewerIndex + 1 }} / {{ viewerNos.length }}
          <template v-if="viewerFailed">
            · {{ viewerLabel }}加载失败
            <el-button link @click.stop="showPhoto(viewerIndex, original)">重试</el-button>
          </template>
          <template v-else-if="!viewerUrl"> · 正在加载{{ viewerLabel }} {{ progress }}</template>
          <template v-else-if="original"> · 原图</template>
          <el-button v-if="!original" link @click.stop="showPhoto(viewerIndex, true)">查看原图</el-button>
        </span>
      </template>
    </el-image-viewer>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, ref, shallowReactive, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { attachmentBlob } from '@/api/attachment'
import { getSessionId } from '@/api/http'
import { useAuthStore } from '@/stores/auth'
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

const auth = useAuthStore()
const session = auth.sessionId
const expired = ref(false)
// 缩略图三态：无条目为等待或加载中，null 为失败，成功后存本页专用的临时地址。
const thumbs = shallowReactive(new Map())
const thumbProgress = shallowReactive(new Map())
const waiting = new Set()
const pending = new Map()
const maxConcurrentThumbs = 3
const downloading = shallowReactive(new Map())
const requestsBySize = { thumb: new Map(), large: new Map(), original: new Map() }

// 缩略图与原图不能复用同一个响应。放大与下载同时取原图时共用在途请求。
function readAttachment(no, size) {
  const requests = requestsBySize[size]
  if (requests.has(no)) return requests.get(no).promise
  if (expired.value || !session || session !== getSessionId()) return Promise.resolve(null)
  const controller = new AbortController()
  const promise = attachmentBlob(no, controller.signal, {
    preview: size !== 'original',
    large: size === 'large',
    onDownloadProgress: ({ loaded, total }) => {
      if (controller.signal.aborted) return
      const value = total ? Math.floor(loaded * 100 / total) + '%' : Math.ceil(loaded / 1024) + ' KB'
      if (size === 'thumb') thumbProgress.set(no, value)
      else if (activeNo.value === no && original.value === (size === 'original')) progress.value = value
    }
  })
    .catch(() => null)
    .then(blob => controller.signal.aborted || session !== getSessionId() ? null : blob)
    .finally(() => {
      if (requests.get(no)?.controller === controller) requests.delete(no)
    })
  requests.set(no, { controller, promise })
  return promise
}

function abort(requests, no) {
  requests.get(no)?.controller.abort()
  requests.delete(no)
}

function release(no) {
  if (viewerNos.value.includes(no)) closeViewer()
  waiting.delete(no)
  pending.delete(no)
  thumbProgress.delete(no)
  for (const requests of Object.values(requestsBySize)) abort(requests, no)
  downloading.delete(no)
  if (thumbs.get(no)) URL.revokeObjectURL(thumbs.get(no))
  thumbs.delete(no)
}

function failThumb(no) {
  if (thumbs.get(no)) URL.revokeObjectURL(thumbs.get(no))
  thumbs.set(no, null)
}

// 大量照片同时进入视口时给详情和用户主动打开的大图留出带宽。
function preview(no) {
  if (expired.value || !current.has(no) || thumbs.get(no) || pending.has(no)) return
  thumbs.delete(no)
  waiting.add(no)
  loadVisible()
}

function loadVisible() {
  while (waiting.size && pending.size < maxConcurrentThumbs) {
    const no = waiting.values().next().value
    waiting.delete(no)
    const task = readAttachment(no, 'thumb')
    pending.set(no, task)
    task.then(blob => {
      if (pending.get(no) !== task) return
      pending.delete(no)
      thumbProgress.delete(no)
      thumbs.set(no, blob ? URL.createObjectURL(blob) : null)
      loadVisible()
    })
  }
}

// 每张照片第一次进入可视区域才取缩略图，折叠面板或长列表不会提前拉取所有照片。
const observer = typeof IntersectionObserver === 'undefined' ? null : new IntersectionObserver(entries => {
  for (const { target, isIntersecting } of entries) {
    const no = target.dataset.no
    if (!isIntersecting || !target.isConnected) {
      waiting.delete(no)
    } else if (thumbs.has(no) || pending.has(no)) {
      observer.unobserve(target)
    } else {
      preview(no)
    }
  }
})
const vVisible = {
  mounted(el, { value }) {
    el.dataset.no = value
    if (observer) observer.observe(el)
    else preview(value)
  },
  unmounted(el) { observer?.unobserve(el) }
}

// 放大时先显示已有缩略图。切换同组照片时只保留当前大图，原图由用户主动选择。
const viewerNos = ref([])
const viewerIndex = ref(0)
const activeNo = computed(() => viewerNos.value[viewerIndex.value])
const original = ref(false)
const viewerLabel = computed(() => original.value ? '原图' : '大图')
const viewerUrl = ref('')
const viewerFailed = ref(false)
const progress = ref('')
const blank = 'data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7'
const viewerUrls = computed(() => viewerNos.value.map(no =>
  (no === activeNo.value && viewerUrl.value) || thumbs.get(no) || blank
))
let viewId = 0
let decodingUrl = ''

function clearPhoto() {
  viewId++
  abort(requestsBySize.large, activeNo.value)
  if (!downloading.has(activeNo.value)) abort(requestsBySize.original, activeNo.value)
  if (decodingUrl) URL.revokeObjectURL(decodingUrl)
  decodingUrl = ''
  if (viewerUrl.value) URL.revokeObjectURL(viewerUrl.value)
  viewerUrl.value = ''
  viewerFailed.value = false
  progress.value = ''
}

function closeViewer() {
  clearPhoto()
  viewerNos.value = []
  viewerIndex.value = 0
}

function openViewer(group, no, full = false) {
  viewerNos.value = group.items.filter(item => isImage(item.contentType)).map(item => item.attachmentNo)
  showPhoto(viewerNos.value.indexOf(no), full)
}

async function showPhoto(index, full = false) {
  clearPhoto()
  original.value = full
  viewerIndex.value = index
  const id = viewId
  const blob = await readAttachment(activeNo.value, full ? 'original' : 'large')
  if (id !== viewId) return
  if (!blob) {
    viewerFailed.value = true
    return
  }
  // 解码失败时保留缩略图和重试入口，避免把损坏的图片交给放大器。
  const url = URL.createObjectURL(blob)
  decodingUrl = url
  try {
    const image = new Image()
    image.src = url
    await image.decode()
    if (id === viewId && session === getSessionId()) viewerUrl.value = url
  } catch {
    if (id === viewId) viewerFailed.value = true
  } finally {
    if (decodingUrl === url) {
      decodingUrl = ''
      if (viewerUrl.value !== url) URL.revokeObjectURL(url)
    }
  }
}

let current = new Map()
watch(
  () => new Map((props.attachments ?? []).map(item => [item.attachmentNo, item.contentType])),
  list => {
    for (const [no, type] of current) {
      if (!list.has(no) || list.get(no) !== type) release(no)
    }
    current = list
    loadVisible()
  },
  { immediate: true }
)

function dispose() {
  observer?.disconnect()
  for (const no of current.keys()) release(no)
  current.clear()
}

// 同页退出和其他标签页换号均使本次详情失效，不在旧页面自动换用新会话。
function checkSession() {
  if (session === getSessionId() && session === auth.sessionId) return
  expired.value = true
  dispose()
}
watch(() => auth.sessionId, checkSession, { immediate: true })
window.addEventListener('storage', checkSession)
onBeforeUnmount(() => {
  window.removeEventListener('storage', checkSession)
  dispose()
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
      map.set(key, { key, title: `${stageLabel} · ${part}`, items: [] })
    }
    map.get(key).items.push(item)
  }
  return [...map.values()]
})

/** 下载时重新校验权限，不复用已过期的签名链接或历史预览内容。 */
async function download(item) {
  const no = item.attachmentNo
  if (downloading.has(no)) return
  const task = readAttachment(no, 'original')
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
.gallery-file {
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

.gallery-open {
  width: 100%;
  height: 100%;
  padding: 0;
  border: 0;
  cursor: zoom-in;
}

.gallery-open img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.gallery-progress {
  white-space: nowrap;
  padding: 6px 14px;
  background: rgba(0, 0, 0, .7);
  border-radius: 16px;
  font-size: 14px;
}

.gallery-progress .el-button {
  color: #a8daff;
  margin-left: 8px;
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
