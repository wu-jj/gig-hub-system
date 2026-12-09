// 写动作的请求唯一标识。同一业务意图的重试必须沿用同一个 requestId，
// 服务端据此做幂等（biz_request 表 request_id + action 唯一）。
// 不能用于提交不同内容，因此每次打开表单时生成一次，提交失败重试时复用。

let counter = 0

export function newRequestId(prefix = 'WEB') {
  counter = (counter + 1) % 100000
  const rand = Math.random().toString(36).slice(2, 10)
  return `${prefix}-${Date.now().toString(36)}-${counter.toString(36)}-${rand}`
}
