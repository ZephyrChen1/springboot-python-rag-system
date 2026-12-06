import { Button, Layout, Space, Tabs, Tag, Typography } from 'antd'
import { useCallback, useEffect, useState } from 'react'
import AgentChatPage from './pages/AgentChatPage.jsx'
import ChatPage from './pages/ChatPage.jsx'
import LoginPage from './pages/LoginPage.jsx'
import NewsPage from './pages/NewsPage.jsx'
import TicketPage from './pages/TicketPage.jsx'
import UploadPage from './pages/UploadPage.jsx'
import { clearSession, loadSession } from './auth/tokenStore'

const { Header, Content } = Layout

const ROLE_LABEL = { CUSTOMER: '客户', AGENT: '客服', SUPERVISOR: '主管', ADMIN: '管理员' }

/**
 * 按角色决定能看到哪些页签。
 *
 * 客户看到「文档入库 / 抓取动态」没有意义 —— 那是运营侧功能。
 * 前端隐藏只是体验，真正的拦截在服务端（401/403 + scope）。
 */
function tabsFor(session) {
  const role = session.role
  const all = [
    { key: 'ticket', label: '工单工作台', children: <TicketPage identity={session} /> },
    { key: 'ingest', label: '文档入库', children: <UploadPage /> },
    { key: 'chat', label: '知识库问答', children: <ChatPage /> },
    { key: 'agent', label: 'Agent 问答', children: <AgentChatPage /> },
    { key: 'news', label: '抓取动态', children: <NewsPage /> },
  ]
  if (role === 'ADMIN') return all
  if (role === 'CUSTOMER') return all.filter((t) => t.key === 'ticket' || t.key === 'chat')
  return all.filter((t) => t.key !== 'news')
}

export default function App() {
  const [session, setSession] = useState(loadSession)

  const refresh = useCallback(() => setSession(loadSession()), [])

  useEffect(() => {
    const onUnauthorized = () => setSession(null)
    window.addEventListener('dsh:unauthorized', onUnauthorized)
    return () => window.removeEventListener('dsh:unauthorized', onUnauthorized)
  }, [])

  if (!session) {
    return (
      <Layout style={{ minHeight: '100vh', background: '#f5f5f5' }}>
        <Content>
          <LoginPage onLogin={refresh} />
        </Content>
      </Layout>
    )
  }

  return (
    <Layout style={{ minHeight: '100vh', background: '#f5f5f5' }}>
      <Header
        style={{
          background: '#fff',
          borderBottom: '1px solid #f0f0f0',
          paddingInline: 24,
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'space-between',
        }}
      >
        <Typography.Title level={4} style={{ margin: 0 }}>
          知识库 · 工单
        </Typography.Title>
        <Space>
          <Typography.Text>{session.name ?? `用户 ${session.userId}`}</Typography.Text>
          <Tag>{ROLE_LABEL[session.role] ?? session.role}</Tag>
          <Button
            size="small"
            onClick={() => {
              clearSession()
              setSession(null)
            }}
          >
            退出
          </Button>
        </Space>
      </Header>

      <Content style={{ padding: 24 }}>
        <div style={{ maxWidth: 1120, margin: '0 auto' }}>
          <Tabs defaultActiveKey="ticket" items={tabsFor(session)} />
        </div>
      </Content>
    </Layout>
  )
}
