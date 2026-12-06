import { http } from './http'

/** 提交资料（任何登录用户）：只会变成待审候选，不会直接入库 */
export async function submitCandidate({ title, content }) {
  const { data } = await http.post('/kb/candidates', { title, content })
  return data
}

/** 待审队列（主管 / 管理员） */
export async function listCandidates(status = 'PENDING') {
  const { data } = await http.get('/kb/candidates', { params: { status } })
  return data
}

/** 审核：approve=true 会真的入库（后端轮询终态后才标 PUBLISHED） */
export async function reviewCandidate(id, approve, reason) {
  // 通过 = 同步等 Python 入库终态（后端上限 60s），axios 默认 15s 会误报超时
  const { data } = await http.post(`/kb/candidates/${id}/review`, { approve, reason }, { timeout: 90000 })
  return data
}

/** 我提交的资料及审核结果（含驳回原因） */
export async function listMyCandidates() {
  const { data } = await http.get('/kb/candidates/mine')
  return data
}

/** 文档登记列表（客服/主管/管理员） */
export async function listDocuments() {
  const { data } = await http.get('/kb/documents')
  return data
}

/** 下架：只改 MySQL 发布态，不删上游向量 */
export async function offlineDocument(id) {
  await http.post(`/kb/documents/${id}/offline`)
}
