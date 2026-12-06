import { Alert, Button, Form, Input, Table, Tag, Typography, message } from 'antd'
import { useCallback, useEffect, useState } from 'react'
import { listMyCandidates, submitCandidate } from '../api/kb'
import { formatTime } from '../ticket/constants'

const { Paragraph, Text } = Typography

const STATUS = {
  PENDING: { label: '待审核', color: 'gold' },
  APPROVED: { label: '已通过，已入库', color: 'green' },
  REJECTED: { label: '已驳回', color: 'red' },
}

/**
 * 资料提交：客户（或客服）补充知识，但不直接入库。
 *
 * 提交后进入待审队列，主管/管理员通过才会真正写入知识库 ——
 * 这样“客户能补资料”和“知识库不被污染”两个诉求同时满足。
 * 下面「我的提交」能看到审核结果和驳回原因，不用去问主管。
 */
export default function SubmitDocPage() {
  const [form] = Form.useForm()
  const [loading, setLoading] = useState(false)
  const [mine, setMine] = useState([])
  const [mineLoading, setMineLoading] = useState(false)

  const loadMine = useCallback(async () => {
    setMineLoading(true)
    try {
      setMine(await listMyCandidates())
    } catch (err) {
      message.error(err.detail ?? '加载我的提交失败')
    } finally {
      setMineLoading(false)
    }
  }, [])

  useEffect(() => {
    loadMine()
  }, [loadMine])

  const submit = async () => {
    const values = await form.validateFields()
    setLoading(true)
    try {
      await submitCandidate(values)
      message.success('已提交，等待主管审核')
      form.resetFields()
      loadMine()
    } catch (err) {
      message.error(err.detail ?? '提交失败')
    } finally {
      setLoading(false)
    }
  }

  const columns = [
    { title: '标题', dataIndex: 'title', ellipsis: true },
    {
      title: '状态',
      dataIndex: 'status',
      width: 150,
      render: (v) => <Tag color={STATUS[v]?.color}>{STATUS[v]?.label ?? v}</Tag>,
    },
    {
      title: '驳回原因',
      dataIndex: 'rejectReason',
      ellipsis: true,
      render: (v) => (v ? <Text type="danger">{v}</Text> : <Text type="secondary">—</Text>),
    },
    { title: '提交时间', dataIndex: 'createdAt', width: 160, render: formatTime },
    { title: '审核时间', dataIndex: 'reviewedAt', width: 160, render: formatTime },
  ]

  return (
    <div style={{ maxWidth: 920 }}>
      <Alert
        type="info"
        showIcon
        style={{ marginBottom: 16 }}
        message="提交的资料不会立刻生效"
        description="会先进入待审队列，由主管审核通过后才写入知识库 —— 避免错误内容直接影响对外回答。审核结果在下方「我的提交」里看。"
      />

      <Form form={form} layout="vertical">
        <Form.Item
          name="title"
          label="标题"
          rules={[{ required: true, message: '请填写标题' }]}
          tooltip="一句话说明这份资料讲什么，例如「退货流程补充说明」"
        >
          <Input maxLength={100} />
        </Form.Item>

        <Form.Item
          name="content"
          label="正文"
          rules={[{ required: true, message: '请填写正文' }]}
          tooltip="纯文本；请写清楚适用场景、步骤和注意事项"
        >
          <Input.TextArea rows={8} maxLength={20000} showCount />
        </Form.Item>

        <Button type="primary" loading={loading} onClick={submit}>
          提交审核
        </Button>
      </Form>

      <Paragraph type="secondary" style={{ marginTop: 16 }}>
        提示：如果是某个具体问题没被回答，更快的办法是在「知识库问答」里点「转人工建单」。
      </Paragraph>

      <Typography.Title level={5} style={{ marginTop: 24 }}>
        我的提交
      </Typography.Title>
      <Table
        rowKey="id"
        size="small"
        loading={mineLoading}
        columns={columns}
        dataSource={mine}
        pagination={false}
        locale={{ emptyText: '还没提交过资料' }}
      />
    </div>
  )
}
