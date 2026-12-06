import { Alert, Button, Card, Descriptions, Divider, Drawer, Empty, Input, List, Modal, Select, Space, Spin, Tag, Timeline, Typography, message } from 'antd'
import { useCallback, useEffect, useRef, useState } from 'react'
import {
  acceptTicket,
  closeTicket,
  getEvents,
  getMessages,
  getTicket,
  reopenTicket,
  replyTicket,
  resolveTicket,
  suggestStream,
  transferTicket,
} from '../api/tickets'
import { STATUS_COLOR, STATUS_LABEL, formatDate, formatTime } from '../ticket/constants'
import { listAgents } from '../api/agents'

const { TextArea } = Input

/**
 * 工单详情抽屉：基础信息 + 对话 + 时间线 + 操作。
 *
 * 所有"能做什么"都以后端返回的状态为准，前端只做按钮可见性；
 * 真正的合法性由 TicketStateMachine + 条件更新兜底（点错了会拿到 422/409）。
 */
export default function TicketDetailDrawer({ open, ticketNo, identity, onClose, onChanged }) {
  const [ticket, setTicket] = useState(null)
  const [events, setEvents] = useState([])
  const [messages, setMessages] = useState([])
  const [loading, setLoading] = useState(false)
  const [reply, setReply] = useState('')
  const [resolveOpen, setResolveOpen] = useState(false)
  const [resolution, setResolution] = useState('')
  const [transferOpen, setTransferOpen] = useState(false)
  const [transferTo, setTransferTo] = useState(null)
  const [agents, setAgents] = useState([])
  const [aiText, setAiText] = useState('')
  const [aiLoading, setAiLoading] = useState(false)
  const [aiAdopted, setAiAdopted] = useState(false)
  const [aiError, setAiError] = useState('')
  const [aiSources, setAiSources] = useState([])
  const aiAbortRef = useRef(null)

  const load = useCallback(async () => {
    if (!ticketNo) return
    setLoading(true)
    try {
      const [t, e, m] = await Promise.all([
        getTicket(identity, ticketNo),
        getEvents(identity, ticketNo),
        getMessages(identity, ticketNo),
      ])
      setTicket(t)
      setEvents(e ?? [])
      setMessages(m ?? [])
    } catch (err) {
      // 越权/不存在都走这里，后端统一 404
      message.error(err.detail ?? '加载失败')
      onClose()
    } finally {
      setLoading(false)
    }
  }, [ticketNo, identity, onClose])

  useEffect(() => {
    if (open) load()
  }, [open, load])

  const run = async (fn, okText) => {
    try {
      await fn()
      message.success(okText)
      await load()
      onChanged?.()
    } catch (err) {
      message.error(err.detail ?? '操作失败')
    }
  }

  const isAssignee = ticket && ticket.assigneeId === identity.userId
  const isOwner = ticket && identity.role === 'CUSTOMER'
  const canManage = identity.role === 'SUPERVISOR' || identity.role === 'ADMIN'

  useEffect(() => {
    if (!open) return
    listAgents().then(setAgents).catch(() => setAgents([]))
  }, [open])

  const startSuggest = async () => {
    if (!ticket) return
    setAiText('')
    setAiError('')
    setAiSources([])
    setAiAdopted(false)
    setAiLoading(true)
    const controller = new AbortController()
    aiAbortRef.current = controller
    try {
      await suggestStream(identity, ticket.ticketNo, {
        signal: controller.signal,
        onDelta: (text) => setAiText((prev) => prev + text),
        onSources: (items) => setAiSources(items),
        onError: (detail) => setAiError(detail),
      })
    } catch (err) {
      if (err.name !== 'AbortError') setAiError(err.message ?? 'AI 建议失败')
    } finally {
      setAiLoading(false)
    }
  }

  return (
    <Drawer
      title={ticket ? `${ticket.ticketNo}　${ticket.title}` : '工单详情'}
      width={720}
      open={open}
      onClose={onClose}
      destroyOnClose
    >
      {ticket && (
        <>
          <Descriptions size="small" column={2} bordered>
            <Descriptions.Item label="状态">
              <Tag color={STATUS_COLOR[ticket.status]}>{STATUS_LABEL[ticket.status] ?? ticket.status}</Tag>
            </Descriptions.Item>
            <Descriptions.Item label="优先级">{ticket.priority}</Descriptions.Item>
            <Descriptions.Item label="处理人">{ticket.assigneeId ?? '未分配'}</Descriptions.Item>
            <Descriptions.Item label="SLA 截止">
              {ticket.slaDeadline ? formatTime(ticket.slaDeadline, false) : '—'}
            </Descriptions.Item>
            <Descriptions.Item label="创建时间" span={2}>
              {formatDate(ticket.createdAt)}
            </Descriptions.Item>
            {ticket.resolution && (
              <Descriptions.Item label="解决方案" span={2}>
                {ticket.resolution}
              </Descriptions.Item>
            )}
          </Descriptions>

          <Divider orientation="left" plain>
            操作
          </Divider>
          <Space wrap>
            {ticket.status === 'ASSIGNED' && isAssignee && (
              <Button type="primary" onClick={() => run(() => acceptTicket(identity, ticket.ticketNo), '已接单')}>
                接单
              </Button>
            )}
            {ticket.status === 'PROCESSING' && isAssignee && (
              <Button type="primary" onClick={() => setResolveOpen(true)}>
                标记解决
              </Button>
            )}
            {ticket.status === 'RESOLVED' && (isOwner || canManage) && (
              <Button onClick={() => run(() => closeTicket(identity, ticket.ticketNo, '问题已解决'), '已关闭')}>
                关闭
              </Button>
            )}
            {ticket.status === 'CLOSED' && isOwner && (
              <Button onClick={() => run(() => reopenTicket(identity, ticket.ticketNo, '问题复现'), '已重开')}>
                重开
              </Button>
            )}
            {(ticket.status === 'ASSIGNED' || ticket.status === 'PROCESSING') && (isAssignee || canManage) && (
              <Button onClick={() => setTransferOpen(true)}>转交</Button>
            )}
            {ticket.status !== 'CLOSED' && (isAssignee || canManage) && (
              <Button onClick={startSuggest} loading={aiLoading}>
                AI 建议
              </Button>
            )}
          </Space>

          {(aiLoading || aiText || aiError) && (
            <Card
              size="small"
              style={{ marginTop: 12 }}
              title="AI 建议"
              extra={
                <Space>
                  <Button
                    type="link"
                    size="small"
                    disabled={!aiText}
                    onClick={() => {
                      setReply(aiText)
                      setAiAdopted(true)
                      message.success('已填入回复框，确认后可发送')
                    }}
                  >
                    采纳到回复
                  </Button>
                  <Button
                    type="link"
                    size="small"
                    onClick={() => {
                      aiAbortRef.current?.abort()
                      setAiText('')
                      setAiLoading(false)
                    }}
                  >
                    清除
                  </Button>
                </Space>
              }
            >
              {aiSources.length > 0 && (
                <Space wrap style={{ marginBottom: 8 }}>
                  <Typography.Text type="secondary">依据：</Typography.Text>
                  {aiSources.map((s) => (
                    <Tag key={s} color="blue">{s}</Tag>
                  ))}
                </Space>
              )}
              <Spin spinning={aiLoading}>
                {aiError ? (
                  <Alert type='error' showIcon message='AI 服务不可用' description={aiError} />
                ) : (
                  <Typography.Paragraph style={{ whiteSpace: 'pre-wrap', marginBottom: 0 }}>
                    {aiText || '正在生成…'}
                  </Typography.Paragraph>
                )}
              </Spin>
            </Card>
          )}

          <Divider orientation="left" plain>
            对话
          </Divider>
          {messages.length === 0 ? (
            <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="还没有消息" />
          ) : (
            <List
              size="small"
              dataSource={messages}
              renderItem={(m) => (
                <List.Item>
                  <List.Item.Meta
                    title={
                      <Space>
                        <Tag color={m.senderRole === 'AGENT' ? 'blue' : 'green'}>{m.senderRole}</Tag>
                        <Typography.Text type="secondary">
                          {formatTime(m.createdAt)}
                        </Typography.Text>
                        {m.source === 'AI_ACCEPTED' && <Tag color="purple">AI 建议</Tag>}
                      </Space>
                    }
                    description={m.content}
                  />
                </List.Item>
              )}
            />
          )}

          {ticket.status !== 'CLOSED' && (isOwner || isAssignee) && (
            <Space.Compact style={{ width: '100%', marginTop: 12 }}>
              <TextArea
                rows={2}
                value={reply}
                onChange={(e) => setReply(e.target.value)}
                placeholder="回复内容…"
              />
              <Button
                type="primary"
                onClick={() => {
                  if (!reply.trim()) return
                  // 采纳过 AI 建议就带上来源标记，统计里的"AI 采纳率"靠它
                  run(
                    () =>
                      replyTicket(identity, ticket.ticketNo, {
                        content: reply.trim(),
                        source: aiAdopted ? 'AI_ACCEPTED' : 'MANUAL',
                      }),
                    '已回复',
                  ).then(() => {
                    setReply('')
                    setAiAdopted(false)
                    setAiText('')
                  })
                }}
              >
                发送
              </Button>
            </Space.Compact>
          )}

          <Divider orientation="left" plain>
            时间线
          </Divider>
          <Timeline
            items={events.map((e) => ({
              color: e.action === 'REOPEN' ? 'red' : e.action === 'CLOSE' ? 'gray' : 'blue',
              children: (
                <Space direction="vertical" size={0}>
                  <Typography.Text strong>
                    {e.action}　{e.fromStatus ?? '—'} → {e.toStatus}
                  </Typography.Text>
                  <Typography.Text type="secondary">
                    {e.operatorRole}
                    {e.operatorId ? ` #${e.operatorId}` : ''} · {formatTime(e.createdAt)}
                  </Typography.Text>
                  {e.reason && <Typography.Text type="secondary">{e.reason}</Typography.Text>}
                </Space>
              ),
            }))}
          />
        </>
      )}

      <Modal
        title="标记解决"
        open={resolveOpen}
        onCancel={() => setResolveOpen(false)}
        onOk={() => {
          if (resolution.trim().length < 10) {
            message.warning('解决方案不少于 10 个字')
            return
          }
          run(() => resolveTicket(identity, ticket.ticketNo, resolution.trim()), '已解决').then(() => {
            setResolveOpen(false)
            setResolution('')
          })
        }}
      >
        <TextArea
          rows={3}
          value={resolution}
          onChange={(e) => setResolution(e.target.value)}
          placeholder="写清原因和处理方式（≥10 字）"
        />
      </Modal>

      <Modal
        title="转交工单"
        open={transferOpen}
        onCancel={() => setTransferOpen(false)}
        onOk={() => {
          if (!transferTo) return
          run(
            () => transferTicket(identity, ticket.ticketNo, { assigneeId: transferTo, reason: '人工转交' }),
            '已转交',
          ).then(() => setTransferOpen(false))
        }}
      >
        <Select
          style={{ width: '100%' }}
          placeholder="选择目标客服"
          value={transferTo}
          onChange={setTransferTo}
          options={agents
            .filter((a) => a.userId !== ticket?.assigneeId)
            .map((a) => ({
              value: a.userId,
              label: `${a.name}（${a.status === 'ONLINE' ? '在线' : a.status} · 在办 ${a.currentLoad}/${a.maxLoad}）`,
            }))}
        />
      </Modal>
    </Drawer>
  )
}
