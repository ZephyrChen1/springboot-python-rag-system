import { Button, Descriptions, Drawer, Input, Modal, Segmented, Space, Table, Tag, Typography, message } from 'antd'
import { useCallback, useEffect, useState } from 'react'
import { listCandidates, reviewCandidate } from '../api/kb'

const { Text, Paragraph } = Typography

const SOURCE_LABEL = { TICKET: '工单沉淀', USER_SUBMIT: '用户提交' }

/**
 * 知识审核：待审队列。
 *
 * 审核是要基于正文做判断的，所以列表只给预览，点标题进抽屉看全文 ——
 * 不能让人靠前 80 个字决定要不要入库。
 *
 * 通过 = 真的调 Python 入库并等终态（可能几秒）；驳回必须写原因。
 */
export default function KbReviewPage() {
  const [rows, setRows] = useState([])
  const [scope, setScope] = useState('PENDING')
  const [loading, setLoading] = useState(false)
  const [detail, setDetail] = useState(null)
  const [rejecting, setRejecting] = useState(null)
  const [reason, setReason] = useState('')
  const [busyId, setBusyId] = useState(null)

  const load = useCallback(async () => {
    setLoading(true)
    try {
      setRows(await listCandidates(scope === 'ALL' ? undefined : scope))
    } catch (err) {
      message.error(err.detail ?? '加载失败')
    } finally {
      setLoading(false)
    }
  }, [scope])

  useEffect(() => {
    load()
  }, [load])

  const approve = async (row) => {
    setBusyId(row.id)
    try {
      await reviewCandidate(row.id, true)
      message.success('已通过并入库')
      setDetail(null)
      load()
    } catch (err) {
      message.error(err.detail ?? '审核失败')
    } finally {
      setBusyId(null)
    }
  }

  const reject = async () => {
    if (!reason.trim()) {
      message.warning('驳回要写原因')
      return
    }
    setBusyId(rejecting.id)
    try {
      await reviewCandidate(rejecting.id, false, reason.trim())
      message.success('已驳回')
      setRejecting(null)
      setDetail(null)
      setReason('')
      load()
    } catch (err) {
      message.error(err.detail ?? '驳回失败')
    } finally {
      setBusyId(null)
    }
  }

  const columns = [
    { title: 'ID', dataIndex: 'id', width: 60 },
    {
      title: '来源',
      dataIndex: 'source',
      width: 110,
      render: (v) => <Tag>{SOURCE_LABEL[v] ?? v ?? '—'}</Tag>,
    },
    {
      title: '标题',
      dataIndex: 'title',
      ellipsis: true,
      render: (v, row) => <a onClick={() => setDetail(row)}>{v}</a>,
    },
    {
      title: '内容预览',
      dataIndex: 'content',
      ellipsis: true,
      render: (v) => <Text type="secondary">{v?.slice(0, 60)}…</Text>,
    },
    {
      title: '操作',
      width: 210,
      render: (_, row) => (
        <Space>
          <Button size="small" onClick={() => setDetail(row)}>
            查看全文
          </Button>
          <Button size="small" type="primary" loading={busyId === row.id} onClick={() => approve(row)}>
            通过入库
          </Button>
          <Button size="small" danger onClick={() => setRejecting(row)}>
            驳回
          </Button>
        </Space>
      ),
    },
  ]

  return (
    <div>
      <Space style={{ marginBottom: 12 }}>
        <Segmented
          value={scope}
          onChange={setScope}
          options={[
            { label: '待审核', value: 'PENDING' },
            { label: '已通过', value: 'APPROVED' },
            { label: '已驳回', value: 'REJECTED' },
            { label: '全部', value: 'ALL' },
          ]}
        />
      </Space>

      <Paragraph type="secondary">
        待审的知识候选。审核前请点开看全文——通过会真正调用 Python 入库并等待终态，失败会标为 DRAFT，不会假装成功。
      </Paragraph>

      <Table
        rowKey="id"
        size="middle"
        loading={loading}
        columns={columns}
        dataSource={rows}
        pagination={{ pageSize: 10, showTotal: (t) => `共 ${t} 条` }}
        locale={{ emptyText: '没有待审的资料' }}
      />

      <Drawer
        title="审核资料"
        width={720}
        open={!!detail}
        onClose={() => setDetail(null)}
        extra={
          detail && (
            <Space>
              <Button danger onClick={() => setRejecting(detail)}>
                驳回
              </Button>
              <Button type="primary" loading={busyId === detail.id} onClick={() => approve(detail)}>
                通过入库
              </Button>
            </Space>
          )
        }
      >
        {detail && (
          <>
            <Descriptions column={2} size="small" style={{ marginBottom: 16 }}>
              <Descriptions.Item label="标题" span={2}>
                {detail.title}
              </Descriptions.Item>
              <Descriptions.Item label="来源">
                <Tag>{SOURCE_LABEL[detail.source] ?? detail.source ?? '—'}</Tag>
              </Descriptions.Item>
              <Descriptions.Item label="提交人">{detail.submitterId ?? '—'}</Descriptions.Item>
              <Descriptions.Item label="来源工单">{detail.ticketId ?? '—'}</Descriptions.Item>
              <Descriptions.Item label="字数">{detail.content?.length ?? 0}</Descriptions.Item>
            </Descriptions>
            <Paragraph
              style={{
                whiteSpace: 'pre-wrap',
                background: '#fafafa',
                border: '1px solid #f0f0f0',
                borderRadius: 6,
                padding: 12,
                maxHeight: 480,
                overflow: 'auto',
              }}
            >
              {detail.content}
            </Paragraph>
          </>
        )}
      </Drawer>

      <Modal
        title="驳回原因"
        open={!!rejecting}
        onCancel={() => {
          setRejecting(null)
          setReason('')
        }}
        onOk={reject}
        okText="确认驳回"
        okButtonProps={{ danger: true }}
      >
        <Input.TextArea
          rows={4}
          value={reason}
          onChange={(e) => setReason(e.target.value)}
          placeholder="例如：内容与现有政策冲突 / 缺少适用条件 / 格式不适合入库"
        />
      </Modal>
    </div>
  )
}
