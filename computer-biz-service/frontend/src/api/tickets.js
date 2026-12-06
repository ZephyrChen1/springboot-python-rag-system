import { http } from './http'
import { authHeader } from '../auth/tokenStore'

/**
 * 工单接口封装。
 *
 * 身份：登录还没做，后端用 X-User-Id / X-Role / X-Dept-Id 三个头模拟。
 * 全部集中在这里，接 JWT 时只改这一个文件（把 headers 换成 Authorization）。
 */
export function identityHeaders(identity) {
  return {
    'X-User-Id': String(identity.userId),
    'X-Role': identity.role,
    'X-Dept-Id': String(identity.deptId ?? 1),
  }
}

export async function listTickets(identity, params) {
  const { data } = await http.get('/tickets', {
    params,
    headers: identityHeaders(identity),
  })
  return data
}

export async function getTicket(identity, ticketNo) {
  const { data } = await http.get(`/tickets/${ticketNo}`, {
    headers: identityHeaders(identity),
  })
  return data
}

export async function getEvents(identity, ticketNo) {
  const { data } = await http.get(`/tickets/${ticketNo}/events`, {
    headers: identityHeaders(identity),
  })
  return data
}

export async function getMessages(identity, ticketNo) {
  const { data } = await http.get(`/tickets/${ticketNo}/messages`, {
    headers: identityHeaders(identity),
  })
  return data
}

export async function getStats(identity, days) {
  const { data } = await http.get('/stats/overview', {
    params: days && days !== 'all' ? { days } : undefined,
    headers: identityHeaders(identity),
  })
  return data
}

export async function createTicket(identity, body) {
  const { data } = await http.post('/tickets', body, {
    headers: identityHeaders(identity),
  })
  return data
}

export async function replyTicket(identity, ticketNo, body) {
  const { data } = await http.post(`/tickets/${ticketNo}/messages`, body, {
    headers: identityHeaders(identity),
  })
  return data
}

export async function acceptTicket(identity, ticketNo) {
  const { data } = await http.post(`/tickets/${ticketNo}/accept`, {}, {
    headers: identityHeaders(identity),
  })
  return data
}

export async function resolveTicket(identity, ticketNo, resolution) {
  const { data } = await http.post(`/tickets/${ticketNo}/resolve`, { resolution }, {
    headers: identityHeaders(identity),
  })
  return data
}

export async function closeTicket(identity, ticketNo, reason) {
  const { data } = await http.post(`/tickets/${ticketNo}/close`, { reason }, {
    headers: identityHeaders(identity),
  })
  return data
}

export async function reopenTicket(identity, ticketNo, reason) {
  const { data } = await http.post(`/tickets/${ticketNo}/reopen`, { reason }, {
    headers: identityHeaders(identity),
  })
  return data
}

export async function transferTicket(identity, ticketNo, body) {
  const { data } = await http.post(`/tickets/${ticketNo}/transfer`, body, {
    headers: identityHeaders(identity),
  })
  return data
}

/**
 * AI 建议：POST + SSE 流式读取。
 *
 * 走 fetch 而不是 axios —— 浏览器里 axios 没有流式读取的入口。
 * data 一律是 JSON（后端把换行转义了），避免裸文本破坏 SSE 的 frame 结构。
 */
export async function suggestStream(identity, ticketNo, { onDelta, onMeta, onError, onDone, onSources, signal } = {}) {
  const resp = await fetch(`/api/tickets/${ticketNo}/suggest`, {
    method: 'POST',
    headers: {
      ...identityHeaders(identity),
      ...authHeader(),
      Accept: 'text/event-stream',
    },
    signal,
  })

  if (!resp.ok || !resp.body) {
    const text = await resp.text().catch(() => '')
    throw new Error(text || `请求失败（HTTP ${resp.status}）`)
  }

  const reader = resp.body.getReader()
  const decoder = new TextDecoder('utf-8')
  let buffer = ''

  for (;;) {
    const { value, done } = await reader.read()
    if (done) break
    buffer += decoder.decode(value, { stream: true })

    let idx
    while ((idx = buffer.indexOf('\n\n')) >= 0) {
      const frame = buffer.slice(0, idx)
      buffer = buffer.slice(idx + 2)

      let event = 'message'
      let data = ''
      for (const line of frame.split('\n')) {
        if (line.startsWith('event:')) event = line.slice(6).trim()
        else if (line.startsWith('data:')) data += line.slice(5).trim()
      }
      if (!data) continue

      let payload
      try {
        payload = JSON.parse(data)
      } catch {
        continue
      }
      if (event === 'meta') onMeta?.(payload)
      else if (event === 'delta') onDelta?.(payload.text ?? '')
      else if (event === 'error') onError?.(payload.detail ?? 'AI 服务不可用')
      else if (event === 'sources') onSources?.(payload.items ?? [])
      else if (event === 'done') onDone?.(payload)
    }
  }
}
