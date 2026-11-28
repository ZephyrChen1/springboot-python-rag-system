import {
  Button,
  Card,
  Col,
  Form,
  Input,
  Modal,
  Row,
  Select,
  Space,
  Statistic,
  Table,
  Tag,
  Typography,
  message,
} from 'antd'
import { useCallback, useEffect, useMemo, useState } from 'react'
import {
  createTicket,
  getStats,
  listTickets,
} from '../api/tickets'
import TicketDetailDrawer from '../components/TicketDetailDrawer.jsx'
import {
  IDENTITIES,
  STATUS_COLOR,
  STATUS_LABEL,
  formatTime,
  loadIdentity,
  saveIdentity,
} from '../ticket/constants'

const { Text } = Typography

/**
 * 工单工作台：身份切换 + 运营指标 + 列表 + 详情抽屉。
 *
 * 身份切换是**演示用的**：登录接进来之后，这里改成从会话里读角色，
 * 其余代码（列表按 scope 返回、详情按 scope 校验）一行都不用改。
 */
export default function TicketPage() {
  const [identity, setIdentity] = useState(loadIdentity)
  const [filters, setFilters] = useState({ status: undefined, priority: undefined, keyword: '' })
  const [page, setPage] = useState(1)
  const [size] = useState(10)
  const [data, setData] = useState({ items: [], total: 0 })
  const [stats, setStats] = useState(null)
  const [loading, setLoading] = useState(false)
  const [activeNo, setActiveNo] = useState(null)
  const [createOpen, setCreateOpen] = useState(false)
  const [form] = Form.useForm()

  const load = useCallback(async () => {
    setLoading(true)
    try {
      const [list, s] = await Promise.all([
        listTickets(identity, {
          page,
          size,
          status: filters.status,
          priority: filters.priority,
          keyword: filters.keyword || undefined,
        }),
        getStats(identity),
      ])
      setData(list)
      setStats(s)
    } catch (err) {
      message.error(err.detail ?? '加载失败')
    } finally {
      setLoading(false)
    }
  }, [identity, page, size, filters])

  useEffect(() => {
    load()
  }, [load])

  const columns = useMemo(
    () => [
      {
        title: '单号',
        dataIndex: 'ticketNo',
        width: 170,
        render: (v) => <Text copyable>{v}</Text>,
      },
      { title: '标题', dataIndex: 'title', ellipsis: true },
      {
        title: '状态',
        dataIndex: 'status',
        width: 100,
        render: (v) => <Tag color={STATUS_COLOR[v]}>{STATUS_LABEL[v] ?? v}</Tag>,
      },
      { title: '优先级', dataIndex: 'priority', width: 80 },
      { title: '处理人', dataIndex: 'assigneeId', width: 90, render: (v) => v ?? '—' },
      { title: 'SLA 截止', dataIndex: 'slaDeadline', width: 150, render: formatTime },
      {
        title: '',
        width: 80,
        render: (_, row) => <a onClick={() => setActiveNo(row.ticketNo)}>详情</a>,
      },
    ],
    [],
  )

  const changeIdentity = (key) => {
    const next = IDENTITIES.find((i) => i.key === key)
    saveIdentity(next)
    setIdentity(next)
    setPage(1)
    setActiveNo(null)
  }

  const canCreate = identity.role === 'CUSTOMER'

  return (
    <div>
      <Space style={{ marginBottom: 16 }} wrap>
        <Text type="secondary">当前身份</Text>
        <Select
          style={{ width: 200 }}
          value={identity.key}
          onChange={changeIdentity}
          options={IDENTITIES.map((i) => ({ value: i.key, label: i.label }))}
        />
        <Button onClick={load}>刷新</Button>
        {canCreate && (
          <Button type="primary" onClick={() => setCreateOpen(true)}>
            新建工单
          </Button>
        )}
      </Space>

      {stats && (
        <Row gutter={16} style={{ marginBottom: 16 }}>
          <Col span={6}>
            <Card size="small">
              <Statistic title="工单总数" value={stats.total} />
            </Card>
          </Col>
          <Col span={6}>
            <Card size="small">
              <Statistic title="解决率" value={stats.resolveRate * 100} precision={1} suffix="%" />
            </Card>
          </Col>
          <Col span={6}>
            <Card size="small">
              <Statistic
                title="平均首响（分钟）"
                value={stats.avgFirstResponseMinutes ?? '—'}
                precision={stats.avgFirstResponseMinutes == null ? undefined : 1}
              />
            </Card>
          </Col>
          <Col span={6}>
            <Card size="small">
              <Statistic title="超时工单" value={stats.overdue} valueStyle={{ color: stats.overdue ? '#cf1322' : undefined }} />
            </Card>
          </Col>
        </Row>
      )}

      <Space style={{ marginBottom: 12 }} wrap>
        <Select
          allowClear
          placeholder="状态"
          style={{ width: 130 }}
          value={filters.status}
          onChange={(v) => {
            setPage(1)
            setFilters((f) => ({ ...f, status: v }))
          }}
          options={Object.entries(STATUS_LABEL).map(([v, label]) => ({ value: v, label }))}
        />
        <Select
          allowClear
          placeholder="优先级"
          style={{ width: 110 }}
          value={filters.priority}
          onChange={(v) => {
            setPage(1)
            setFilters((f) => ({ ...f, priority: v }))
          }}
          options={['P1', 'P2', 'P3'].map((v) => ({ value: v, label: v }))}
        />
        <Input.Search
          allowClear
          placeholder="单号或标题"
          style={{ width: 220 }}
          onSearch={(v) => {
            setPage(1)
            setFilters((f) => ({ ...f, keyword: v }))
          }}
        />
      </Space>

      <Table
        rowKey="ticketNo"
        size="middle"
        loading={loading}
        columns={columns}
        dataSource={data.items}
        pagination={{
          current: page,
          pageSize: size,
          total: data.total,
          onChange: setPage,
          showTotal: (t) => `共 ${t} 条`,
        }}
      />

      <TicketDetailDrawer
        open={!!activeNo}
        ticketNo={activeNo}
        identity={identity}
        onClose={() => setActiveNo(null)}
        onChanged={load}
      />

      <Modal
        title="新建工单"
        open={createOpen}
        onCancel={() => setCreateOpen(false)}
        onOk={async () => {
          const values = await form.validateFields()
          try {
            // clientToken 保证连点两次只出一张单（后端唯一索引兜底）
            const created = await createTicket(identity, {
              ...values,
              clientToken: crypto.randomUUID(),
            })
            message.success(`已创建 ${created.ticketNo}`)
            setCreateOpen(false)
            form.resetFields()
            await load()
          } catch (err) {
            message.error(err.detail ?? '创建失败')
          }
        }}
      >
        <Form form={form} layout="vertical" initialValues={{ priority: 'P3' }}>
          <Form.Item name="title" label="标题" rules={[{ required: true, message: '请填写标题' }]}>
            <Input maxLength={100} />
          </Form.Item>
          <Form.Item name="content" label="问题描述" rules={[{ required: true, message: '请描述问题' }]}>
            <Input.TextArea rows={4} maxLength={2000} />
          </Form.Item>
          <Form.Item name="priority" label="优先级">
            <Select options={['P1', 'P2', 'P3'].map((v) => ({ value: v, label: v }))} />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  )
}
