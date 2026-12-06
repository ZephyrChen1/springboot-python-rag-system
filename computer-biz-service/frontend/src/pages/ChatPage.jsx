import { useEffect, useRef, useState } from 'react'
import { Button, Card, Empty, Form, Input, Modal, Space, Typography, message } from 'antd'
import { ClearOutlined, SendOutlined, StopOutlined } from '@ant-design/icons'
import ChatMessage from '../components/ChatMessage.jsx'
import { useChat } from '../hooks/useChat.js'
import { createTicket } from '../api/tickets'

const { Text } = Typography

/** 贴底滚动的容忍距离：离底部 40px 以内才算「还在看最新内容」 */
const STICK_THRESHOLD_PX = 40

export default function ChatPage({ identity, onGoTickets }) {
  const { messages, sessionId, streaming, sendMessage, stopStreaming, resetConversation } = useChat()
  const [draft, setDraft] = useState('')
  const [ticketOpen, setTicketOpen] = useState(false)
  const [ticketForm] = Form.useForm()
  const listRef = useRef(null)
  // 用户往上翻看历史时，不能被新到的增量硬拽回底部 ——
  // 生成中的回答会一直涨，这个问题尤其烦人
  const stickRef = useRef(true)

  // 依赖里放最后一条消息的文本长度，才能做到「每来一段增量就滚一次」
  const lastLen = messages.length ? messages[messages.length - 1].text.length : 0

  useEffect(() => {
    const el = listRef.current
    if (el && stickRef.current) el.scrollTop = el.scrollHeight
  }, [messages.length, lastLen])

  // 最后一条问答：用户问了什么、AI 答成什么样
  const lastAnswer = [...messages].reverse().find((m) => m.role === 'assistant')
  const lastQuestion = [...messages].reverse().find((m) => m.role === 'user')
  // 知识库答不上来时，回答里会有“未找到”这类措辞；此时给一个转人工出口
  const notFound =
    !!lastAnswer && !streaming && /未找到|没有找到|无法回答|没有相关/.test(lastAnswer.text ?? '')

  const openTicket = () => {
    const question = lastQuestion?.text ?? ''
    ticketForm.setFieldsValue({
      title: question.slice(0, 50) || '知识库未能回答的问题',
      content: question,
      priority: 'P3',
    })
    setTicketOpen(true)
  }

  const submitTicket = async () => {
    const values = await ticketForm.validateFields()
    try {
      const created = await createTicket(identity, { ...values, clientToken: crypto.randomUUID() })
      setTicketOpen(false)
      message.success(`已建单 ${created.ticketNo}，可在「我的工单」查看进度`)
      onGoTickets?.()
    } catch (err) {
      message.error(err.detail ?? '建单失败')
    }
  }

  const handleScroll = () => {
    const el = listRef.current
    if (!el) return
    stickRef.current = el.scrollHeight - el.scrollTop - el.clientHeight <= STICK_THRESHOLD_PX
  }

  const submit = () => {
    const text = draft.trim()
    if (!text || streaming) return
    setDraft('')
    stickRef.current = true // 自己发出去的东西一定要看见
    sendMessage(text)
  }

  const handlePressEnter = (e) => {
    if (e.shiftKey) return // Shift+Enter 换行
    e.preventDefault()
    submit()
  }

  return (
    <Card
      variant="outlined"
      title={<Text strong>知识库问答</Text>}
      extra={
        <Space size={8}>
          <Text type="secondary" style={{ fontSize: 12 }} title={sessionId}>
            会话 {sessionId.slice(0, 8)}
          </Text>
          <Button
            size="small"
            icon={<ClearOutlined />}
            onClick={resetConversation}
            disabled={messages.length === 0}
          >
            重新开始
          </Button>
        </Space>
      }
    >
      <div className="chat-list" ref={listRef} onScroll={handleScroll}>
        {messages.length === 0 ? (
          <Empty
            image={Empty.PRESENTED_IMAGE_SIMPLE}
            description="还没有对话。先到「文档入库」上传资料，再回来提问。"
          />
        ) : (
          messages.map((m) => <ChatMessage key={m.id} message={m} />)
        )}
      </div>

      {notFound && (
        <div style={{ padding: '8px 4px', display: 'flex', gap: 12, alignItems: 'center' }}>
          <Text type="secondary">这个问题知识库没答上来？</Text>
          <Button size="small" type="primary" onClick={openTicket}>
            转人工建单
          </Button>
        </div>
      )}

      <div className="chat-composer">
        {/* 生成中不禁用输入框：用户可以先把下一个问题打好，
            禁掉只会让人等。真正的闸门在 store 里（streaming 时 sendMessage 直接返回） */}
        <Input.TextArea
          value={draft}
          onChange={(e) => setDraft(e.target.value)}
          onPressEnter={handlePressEnter}
          placeholder="问点什么…（Enter 发送，Shift+Enter 换行）"
          autoSize={{ minRows: 2, maxRows: 6 }}
        />

        <div className="chat-composer__actions">
          {streaming ? (
            <Button danger icon={<StopOutlined />} onClick={stopStreaming}>
              停止生成
            </Button>
          ) : (
            <Button type="primary" icon={<SendOutlined />} onClick={submit} disabled={!draft.trim()}>
              发送
            </Button>
          )}
          <Text type="secondary" style={{ fontSize: 12 }}>
            {streaming
              ? '可以随时停止，已经生成的部分会保留'
              : '同一个会话内会带上上下文；刷新页面等于开一个新会话'}
          </Text>
        </div>
      </div>
      <Modal
        title="转人工：把问题建成工单"
        open={ticketOpen}
        onCancel={() => setTicketOpen(false)}
        onOk={submitTicket}
        okText="提交工单"
      >
        <Form form={ticketForm} layout="vertical">
          <Form.Item name="title" label="标题" rules={[{ required: true, message: '请填写标题' }]}>
            <Input maxLength={100} />
          </Form.Item>
          <Form.Item name="content" label="问题描述" rules={[{ required: true, message: '请描述问题' }]}>
            <Input.TextArea rows={5} maxLength={2000} />
          </Form.Item>
          <Form.Item name="priority" label="优先级">
            <Input />
          </Form.Item>
        </Form>
      </Modal>
    </Card>
  )
}
