/**
 * 登录态：token + 身份，存在 localStorage。
 *
 * 一个文件管三件事：存、取、给请求加头。这样以后换存储（sessionStorage /
 * httpOnly cookie）只改这里，别处不用动。
 */
const KEY = 'dsh.auth.session'

export function saveSession(session) {
  localStorage.setItem(KEY, JSON.stringify(session))
}

export function loadSession() {
  try {
    const raw = localStorage.getItem(KEY)
    if (!raw) return null
    const s = JSON.parse(raw)
    if (!s.token || !s.expiresAt || s.expiresAt <= Date.now()) {
      localStorage.removeItem(KEY)
      return null
    }
    return s
  } catch {
    return null
  }
}

export function clearSession() {
  localStorage.removeItem(KEY)
}

/** 供 axios 拦截器和 fetch 的 SSE 请求共用 */
export function authHeader() {
  const s = loadSession()
  return s ? { Authorization: `Bearer ${s.token}` } : {}
}
