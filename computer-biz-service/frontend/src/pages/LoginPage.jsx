import { Button, Card, Space, Tag, Typography, message } from 'antd'
import { useEffect, useState } from 'react'
import { http } from '../api/http'
import { saveSession } from '../auth/tokenStore'

/**
 * 登录页：本地演示用「选择账号」代替输密码。
 *
 * 为什么保留几个固定账号而不是注册：这是演示系统，账号来自种子数据；
 * 真做注册就得有邮箱验证、密码强度、找回密码，收益为零。
 * 角色由后端从库里读（见 AuthController），前端只提交 userId。
 */
const ACCOUNTS = [
  { userId: 2, name: '客户 · 王女士', desc: '只能看自己的单、建单' },
  { userId: 3, name: '客户 · 李先生', desc: '另一名客户，数据隔离对照用' },
  { userId: 4, name: '客服 · 小林', desc: '只看分配给自己的单' },
  { userId: 5, name: '客服 · 小周', desc: '同上，用于观察分配与转交' },
  { userId: 1, name: '管理员', desc: '全量可见、可审核知识' },
]

const ROLE_LABEL = {
  CUSTOMER: '客户',
  AGENT: '客服',
  SUPERVISOR: '主管',
  ADMIN: '管理员',
}

export default function LoginPage({ onLogin }) {
  const [loadingId, setLoadingId] = useState(null)
  // 账号从服务端拉，避免前端写死和库里的角色不同步
  const [accounts, setAccounts] = useState(ACCOUNTS)
  useEffect(() => {
    http.get('/auth/accounts').then(({ data }) => {
      if (Array.isArray(data) && data.length) setAccounts(data)
    }).catch(() => {})
  }, [])

  const login = async (account) => {
    setLoadingId(account.userId)
    try {
      const { data } = await http.post('/auth/login', { userId: account.userId })
      saveSession({
        token: data.token,
        userId: data.userId,
        role: data.role,
        deptId: data.deptId,
        name: account.name,
        expiresAt: Date.now() + data.expiresInSeconds * 1000,
      })
      onLogin()
    } catch (err) {
      message.error(err.detail ?? '登录失败')
    } finally {
      setLoadingId(null)
    }
  }

  return (
    <div style={{ maxWidth: 720, margin: '80px auto', padding: '0 16px' }}>
      <Typography.Title level={3}>登录</Typography.Title>
      <Typography.Paragraph type="secondary">
        演示系统：选择身份即登录。角色由服务端从数据库读取，前端无法伪造。
      </Typography.Paragraph>

      <Space direction="vertical" style={{ width: '100%' }} size={12}>
        {accounts.map((a) => (
          <Card key={a.userId} size="small">
            <Space style={{ width: '100%', justifyContent: 'space-between' }}>
              <Space direction="vertical" size={0}>
                <Space>
                  <Typography.Text strong>{a.name}</Typography.Text>
                  <Tag>{ROLE_LABEL[a.role] ?? a.role} · ID {a.userId}</Tag>
                </Space>
                <Typography.Text type="secondary">{a.desc}</Typography.Text>
              </Space>
              <Button type="primary" loading={loadingId === a.userId} onClick={() => login(a)}>
                以该身份登录
              </Button>
            </Space>
          </Card>
        ))}
      </Space>

      <Typography.Paragraph type="secondary" style={{ marginTop: 24 }}>
        角色说明：{Object.entries(ROLE_LABEL).map(([k, v]) => `${v}(${k})`).join('、')}
      </Typography.Paragraph>
    </div>
  )
}
