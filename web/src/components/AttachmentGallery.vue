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
            v-if="isImage(item.contentType)"
            :src="urlOf(item.attachmentNo)"
            :preview-src-list="previewListOf(group)"
            fit="cover"
            class="gallery-thumb"
            preview-teleported
            hide-on-click-modal
          >
            <template #error>
              <div class="gallery-broken">
                <el-icon :size="24"><PictureFilled /></el-icon>
                <span>无法预览</span>
              </div>
            </template>
          </el-image>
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
              <el-button link size="small" type="primary" @click="download(item)">下载</el-button>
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
import { computed, onUnmounted, reactive, watch } from 'vue'
import { attachmentBlob, attachmentDownloadUrl } from '@/api/attachment'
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

// attachmentNo -> 可直接给 <img> 的地址（预签名链接或 blob 对象地址）。
const urlMap = reactive({})
const objectUrls = []

async function resolveUrl(attachmentNo) {
  if (urlMap[attachmentNo] !== undefined) return
  urlMap[attachmentNo] = ''
  try {
    urlMap[attachmentNo] = await attachmentDownloadUrl(attachmentNo)
    return
  } catch {
    // 预签名不可用时回退到带鉴权头的直连读取。
  }
  try {
    const response = await attachmentBlob(attachmentNo)
    const objectUrl = URL.createObjectURL(response.data)
    objectUrls.push(objectUrl)
    urlMap[attachmentNo] = objectUrl
  } catch {
    urlMap[attachmentNo] = ''
  }
}

watch(
  () => props.attachments,
  (list) => {
    for (const item of list ?? []) {
      if (isImage(item.contentType)) {
        resolveUrl(item.attachmentNo)
      }
    }
  },
  { immediate: true, deep: true }
)

onUnmounted(() => {
  for (const url of objectUrls) {
    URL.revokeObjectURL(url)
  }
  objectUrls.length = 0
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

function urlOf(attachmentNo) {
  return urlMap[attachmentNo] || ''
}

function previewListOf(group) {
  return group.items
    .filter((item) => isImage(item.contentType))
    .map((item) => urlMap[item.attachmentNo] || '')
    .filter(Boolean)
}

async function download(item) {
  const url = urlMap[item.attachmentNo] || (await resolveUrl(item.attachmentNo))
  if (!url) return
  const link = document.createElement('a')
  link.href = url
  link.download = `${item.attachmentNo}${guessExt(item.contentType)}`
  link.target = '_blank'
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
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
