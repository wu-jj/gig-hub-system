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

// 预签名限时链接：水印图未生成时后端返回原图链接。
export function attachmentDownloadUrl(attachmentNo) {
  return http.get(`/attachment/${attachmentNo}/url`)
}

// 鉴权后直连读取内容，返回 axios 响应（data 为 Blob）。
export function attachmentBlob(attachmentNo) {
  return http.get(`/attachment/${attachmentNo}/content`, { responseType: 'blob' })
}
