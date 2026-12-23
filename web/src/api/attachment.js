import http from './http'

// 附件与照片。上传需权限 100401，读取需 100402；已确认附件不可覆盖或删除，只能追加补拍。

// formData 需包含：bizType、bizNo、stage、shotAt（必填），
// 以及可选的 roundNo、dispatchNo、purchaseVersion、machineCode、relatedOriginalNo、supplementReason、clientRecordId，
// 文件字段名固定为 file。
export function uploadAttachment(formData) {
  return http.post('/attachment/upload', formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 120000
  })
}

export function listAttachments(bizType, bizNo, stage, roundNo) {
  return http.get('/attachment/list', { params: { bizType, bizNo, stage, roundNo } })
}

/**
 * 同源读取工单凭证。沿用当前登录会话和车间权限，浏览器无需访问对象存储。
 * 预览和下载都检查文件响应，避免把业务错误或网关返回的网页保存成照片。
 */
export async function attachmentBlob(attachmentNo, signal, { preview = false, large = false, onDownloadProgress } = {}) {
  const { data } = await http.get(`/attachment/${encodeURIComponent(attachmentNo)}/content`, {
    // 旧服务可能忽略预览参数并返回原图。仅主动查看或下载原图时省略预览参数。
    params: preview ? { preview: true, large: large || undefined } : undefined,
    onDownloadProgress,
    responseType: 'blob',
    signal,
    // 原图保留弱网下载时间，预览明显超时则尽快展示重试入口。
    timeout: preview ? (large ? 45000 : 15000) : 120000,
    silent: true
  })
  if (!data.size || /^(application\/(?:[\w.+-]+\+)?json|text\/html)\b/i.test(data.type)) {
    throw new Error('附件内容不可用')
  }
  return data
}
