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
export async function attachmentBlob(attachmentNo, signal) {
  const { data } = await http.get(`/attachment/${encodeURIComponent(attachmentNo)}/content`, {
    responseType: 'blob',
    signal,
    timeout: 120000,
    silent: true
  })
  if (!data.size || /^(application\/(?:[\w.+-]+\+)?json|text\/html)\b/i.test(data.type)) {
    throw new Error('附件内容不可用')
  }
  return data
}
