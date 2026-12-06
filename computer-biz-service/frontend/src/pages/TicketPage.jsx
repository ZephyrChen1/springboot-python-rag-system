import {
  Button,
  Card,
  Col,
  Form,
  Input,
  Modal,
  Row,
  Segmented,
  Select,
  Space,
  Statistic,
  Table,
  Tag,
  Typography,
  message,
} from 'antd'
import { useCallback, useEffect, useMemo, useState } from 'react'
import { createTicket, getStats, listTickets } from '../api/tickets'
import TicketDetailDrawer from '../components/TicketDetailDrawer.jsx'
import { STATUS_COLOR, STATUS_LABEL, formatTime } from '../ticket/constants'

const { Text } = Typography

/** 从 URL 读初值：刷新后筛选、页码、打开的详情都还在 */
function readQuery() {
  return new URLSearchParams(window.location.search)
}

/**
 * 工单工作台。
 *
 * 两个和「像个正常网站」有关的设计：
 * 1. 客服默认进「待办」（ASSIGNED + PROCESSING），不是全部单；
 * 2. 筛选 / 页码 / 打开的详情都同步到 URL，刷新和分享链接都能还原。
 */
export default function TicketPage({ identity }) {
  const q = readQuery()
  const isAgent = identity.role === 'AGENT'
  // 客户看到的是「我的工单」，不是工作台：运营指标（解决率/首响/超时）是内部视角
  const isCustomer = identity.role === 'CUSTOMER'

  const [mode, setMode] = useState(isAgent ? q.get('mode') ?? 'todo' : 'all')
  const [range, setRange] = useState('all')
  const [filters, setFilters] = useState({
    status: q.get('status') ?? undefined,
    priority: q.get('priority') ?? undefined,
    keyword: q.get('keyword') ?? '',
  })
  const [page, setPage] = useState(Number(q.get('page') ?? 1))
  const [size] = useState(10)
  const [data, setData] = useState({ items: [], total: 0 })
  const [stats, setStats] = useState(null)
  const [loading, setLoading] = useState(false)
  const [activeNo, setActiveNo] = useState(q.get('ticket') ?? null)
  const [createOpen, setCreateOpen] = useState(false)
  const [form] = Form.useForm()

  const load = useCallback(async (silent = false) => {
    if (!silent) setLoading(true)
    try {
      const [list, s] = await Promise.all([
        listTickets(identity, {
          page,
          size,
          // 待办 = 两种状态，用逗号传给后端（Spring 会拆成 List）
          statuses: mode === 'todo' ? 'ASSIGNED,PROCESSING' : undefined,
          status: mode === 'todo' ? undefined : filters.status,
          priority: filters.priority,
          keyword: filters.keyword || undefined,
        }),
        getStats(identity, range),
      ])
      setData(list)
      setStats(s)
    } catch (err) {
      message.error(err.detail ?? '加载失败')
    } finally {
      if (!silent) setLoading(false)
    }
  }, [identity, page, size, filters, mode, range])

  useEffect(() => {
    load()
  }, [load])

  // 30 秒轮询：SLA 超时是后端定时任务标的，不轮询界面不会自己变。
  // 静默刷新（不显示 loading），否则每半分钟整张表闪一下。
  // 页面切到后台就暂停——本地演示不需要后台还在打接口。
  useEffect(() => {
    const tick = () => {
      if (!document.hidden) load(true)
    }
    const timer = setInterval(tick, 30_000)
    document.addEventListener('visibilitychange', tick)
    return () => {
      clearInterval(timer)
      document.removeEventListener('visibilitychange', tick)
    }
  }, [load])

  // 状态回写 URL —— 用 replaceState，避免每点一次筛选就多一条历史记录
  useEffect(() => {
    const p = new URLSearchParams()
    if (mode !== 'all') p.set('mode', mode)
    if (filters.status) p.set('status', filters.status)
    if (filters.priority) p.set('priority', filters.priority)
    if (filters.keyword) p.set('keyword', filters.keyword)
    if (page > 1) p.set('page', String(page))
    if (activeNo) p.set('ticket', activeNo)
    const qs = p.toString()
    window.history.replaceState(null, '', qs ? `?${qs}` : window.location.pathname)
  }, [mode, filters, page, activeNo])

  const columns = useMemo(
    () => [
      { title: '单号', dataIndex: 'ticketNo', width: 170, render: (v) => <Text copyable>{v}</Text> },
      { title: '标题', dataIndex: 'title', ellipsis: true },
      {
        title: '状态',
        dataIndex: 'status',
        width: 100,
        render: (v) => <Tag color={STATUS_COLOR[v]}>{STATUS_LABEL[v] ?? v}</Tag>,
      },
      { title: '优先级', dataIndex: 'priority', width: 80 },
      { title: '处理人', dataIndex: 'assigneeId', width: 110,
        render: (v, row) => row.assigneeName ?? (v ? `用户 ${v}` : '—') },
      {
        title: 'SLA 截止',
        dataIndex: 'slaDeadline',
        width: 190,
        render: (v, row) => (
          <Space size={4}>
            <Text type={row.overdue ? 'danger' : undefined}>{formatTime(v)}</Text>
            {row.overdue && <Tag color="red">超时</Tag>}
          </Space>
        ),
      },
      { title: '', width: 80, render: (_, row) => <a onClick={() => setActiveNo(row.ticketNo)}>详情</a> },
    ],
    [],
  )

  const canCreate = isCustomer

  return (
    <div>
      <Space style={{ marginBottom: 16 }} wrap>
        <Button onClick={() => load()}>刷新</Button>
        <Select
          style={{ width: 120 }}
          value={range}
          onChange={setRange}
          options={[
            { value: 'all', label: '全部时间' },
            { value: 7, label: '最近 7 天' },
            { value: 30, label: '最近 30 天' },
          ]}
        />
        {canCreate && (
          <Button type="primary" onClick={() => setCreateOpen(true)}>
            新建工单
          </Button>
        )}
        {isAgent && (
          <Segmented
            value={mode}
            onChange={(v) => {
              setMode(v)
              setPage(1)
            }}
            options={[
              { label: '我的待办', value: 'todo' },
              { label: '全部', value: 'all' },
            ]}
          />
        )}
      </Space>

      {stats && !isCustomer && (
        <Row gutter={16} style={{ marginBottom: 16 }}>
          <Col span={4}>
            <Card size="small">
              <Statistic title={isCustomer ? '我的工单' : isAgent ? '我的工单数' : '工单总数'} value={stats.total} />
            </Card>
          </Col>
          <Col span={4}>
            <Card size="small">
              <Statistic title="解决率" value={stats.resolveRate * 100} precision={1} suffix="%" />
            </Card>
          </Col>
          <Col span={4}>
            <Card size="small">
              <Statistic
                title="平均首响（分钟）"
                value={stats.avgFirstResponseMinutes ?? '—'}
                precision={stats.avgFirstResponseMinutes == null ? undefined : 1}
              />
            </Card>
          </Col>
          <Col span={4}>
            <Card size="small">
              <Statistic
                title="超时工单"
                value={stats.overdue}
                valueStyle={{ color: stats.overdue ? '#cf1322' : undefined }}
              />
            </Card>
          </Col>
          <Col span={4}>
            <Card size="small">
              <Statistic title="AI 建议" value={stats.aiSuggested ?? 0} suffix="次" />
            </Card>
          </Col>
          <Col span={4}>
            <Card size="small">
              <Statistic title="AI 采纳率" value={(stats.aiAcceptRate ?? 0) * 100} precision={1} suffix="%" />
            </Card>
          </Col>
        </Row>
      )}

      <Space style={{ marginBottom: 12 }} wrap>
        <Select
          allowClear
          placeholder="状态"
          style={{ width: 130 }}
          disabled={isAgent && mode === 'todo'}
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
          defaultValue={filters.keyword}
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
        onChanged={() => load()}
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
            setActiveNo(created.ticketNo) // 建完直接打开详情，不用自己找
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
