import { message } from 'antd'

/** 状态中文名与颜色，页面和时间线共用一套，避免两处各写一份 */
export const STATUS_LABEL = {
  NEW: '待分配',
  ASSIGNED: '已分配',
  PROCESSING: '处理中',
  RESOLVED: '已解决',
  CLOSED: '已关闭',
}

export const STATUS_COLOR = {
  NEW: 'gold',
  ASSIGNED: 'blue',
  PROCESSING: 'geekblue',
  RESOLVED: 'green',
  CLOSED: 'default',
}

/** 演示用客服列表（对应 V3 种子数据）。真实系统应改成 GET /api/agents */
export const AGENTS = [
  { userId: 4, name: '客服-小林', load: 0 },
  { userId: 5, name: '客服-小周', load: 0 },
  { userId: 6, name: '客服-小陈', load: 2 },
]

/** 身份切换：登录没做之前，用它模拟四种角色看同一套数据的不同视角 */
export const IDENTITIES = [
  { key: 'c2', label: '客户 · 王女士（2）', userId: 2, role: 'CUSTOMER', deptId: 1 },
  { key: 'c3', label: '客户 · 李先生（3）', userId: 3, role: 'CUSTOMER', deptId: 1 },
  { key: 'a4', label: '客服 · 小林（4）', userId: 4, role: 'AGENT', deptId: 1 },
  { key: 'a5', label: '客服 · 小周（5）', userId: 5, role: 'AGENT', deptId: 1 },
  { key: 's9', label: '主管（9）', userId: 9, role: 'SUPERVISOR', deptId: 1 },
  { key: 'admin', label: '管理员（1）', userId: 1, role: 'ADMIN', deptId: 1 },
]

const KEY = 'ticket.identity.key'

export function loadIdentity() {
  try {
    const k = localStorage.getItem(KEY)
    return IDENTITIES.find((i) => i.key === k) ?? IDENTITIES[0]
  } catch {
    return IDENTITIES[0]
  }
}

export function saveIdentity(identity) {
  try {
    localStorage.setItem(KEY, identity.key)
  } catch {
    // 隐私模式下 localStorage 可能不可用，忽略即可
  }
}

const pad = (n) => String(n).padStart(2, '0')

/**
 * 自己格式化时间，不引 dayjs：
 * 它虽然是 antd 的传递依赖、能直接 import，但没写进 package.json，
 * 哪天 antd 换掉它，这里会莫名其妙地 build 失败。
 */
export function formatTime(v, withSeconds = true) {
  if (!v) return '—'
  const d = new Date(v)
  if (Number.isNaN(d.getTime())) return '—'
  const base = `${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`
  return withSeconds ? `${base}:${pad(d.getSeconds())}` : base
}

export function formatDate(v) {
  if (!v) return '—'
  const d = new Date(v)
  if (Number.isNaN(d.getTime())) return '—'
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(
    d.getMinutes(),
  )}:${pad(d.getSeconds())}`
}

export function toastError(err) {
  message.error(err?.detail ?? '操作失败')
}
