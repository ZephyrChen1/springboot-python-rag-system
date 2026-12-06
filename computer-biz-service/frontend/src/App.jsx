import { Button, Layout, Space, Tabs, Tag, Typography } from 'antd'
import { useCallback, useEffect, useState } from 'react'
import AgentChatPage from './pages/AgentChatPage.jsx'
import ChatPage from './pages/ChatPage.jsx'
import LoginPage from './pages/LoginPage.jsx'
import KbDocumentsPage from './pages/KbDocumentsPage.jsx'
import KbReviewPage from './pages/KbReviewPage.jsx'
import NewsPage from './pages/NewsPage.jsx'
import SubmitDocPage from './pages/SubmitDocPage.jsx'
import TicketPage from './pages/TicketPage.jsx'
import UploadPage from './pages/UploadPage.jsx'
import { clearSession, loadSession } from './auth/tokenStore'

const { Header, Content } = Layout

const ROLE_LABEL = { CUSTOMER: '客户', AGENT: '客服', SUPERVISOR: '主管', ADMIN: '管理员' }

/**
 * 按角色决定页签。顺序即“默认视角”：
 *
 * - 客户：先问答，再看「我的工单」——工作台那套（待办/统计/全量）对客户没有意义
 * - 客服：工单工作台优先
 * - 管理员：全量
 *
 * 前端隐藏只是体验，真正的拦截在服务端（401/403 + scope）。
 */
function tabsFor(session, onGoTickets) {
  const role = session.role
  const ticketTab = {
    key: 'ticket',
    label: role === 'CUSTOMER' ? '我的工单' : '工单工作台',
    children: <TicketPage identity={session} />,
  }
  const chat = {
    key: 'chat',
    label: '知识库问答',
    children: <ChatPage identity={session} onGoTickets={onGoTickets} />,
  }
  const agent = {
    key: 'agent',
    label: 'Agent 问答',
    children: <AgentChatPage identity={session} />,
  }
  const ingest = { key: 'ingest', label: '文档入库', children: <UploadPage /> }
  const submitDoc = { key: 'submit', label: '提交资料', children: <SubmitDocPage /> }
  const kbReview = { key: 'kbReview', label: '知识审核', children: <KbReviewPage /> }
  const kbDocs = { key: 'kbDocs', label: '文档管理', children: <KbDocumentsPage /> }
  const news = { key: 'news', label: '抓取动态', children: <NewsPage /> }

  if (role === 'ADMIN') return [ticketTab, kbReview, kbDocs, ingest, chat, agent, news]
  if (role === 'SUPERVISOR') return [ticketTab, kbReview, kbDocs, chat, agent]
  if (role === 'CUSTOMER') return [chat, agent, submitDoc, ticketTab]
  return [ticketTab, ingest, kbDocs, submitDoc, chat, agent]
}

function defaultTab(role) {
  return role === 'CUSTOMER' ? 'chat' : 'ticket'
}

export default function App() {
  const [session, setSession] = useState(loadSession)
  // Tabs 改成受控：问答页里“转人工”成功后要能跳到「我的工单」
  const [activeKey, setActiveKey] = useState(null)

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
          <Tabs
            activeKey={activeKey ?? defaultTab(session.role)}
            onChange={setActiveKey}
            items={tabsFor(session, () => setActiveKey('ticket'))}
          />
        </div>
      </Content>
    </Layout>
  )
}
