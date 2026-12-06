import { Button, Popconfirm, Table, Tag, Typography, message } from 'antd'
import { useCallback, useEffect, useState } from 'react'
import { listDocuments, offlineDocument } from '../api/kb'
import { formatTime } from '../ticket/constants'

const { Paragraph } = Typography

const STATUS = {
  PUBLISHED: { label: '已发布', color: 'green' },
  DRAFT: { label: '草稿/未完成', color: 'gold' },
  OFFLINE: { label: '已下架', color: 'default' },
}

/**
 * 文档管理：直传进知识库的文档列表。
 *
 * 下架只改 MySQL 的发布态，不删 LightRAG 里的向量 ——
 * 真正的删除需要上游接口，这里刻意没做（避免"以为删了其实还能被检索"）。
 */
export default function KbDocumentsPage() {
  const [rows, setRows] = useState([])
  const [loading, setLoading] = useState(false)

  const load = useCallback(async () => {
    setLoading(true)
    try {
      setRows(await listDocuments())
    } catch (err) {
      message.error(err.detail ?? '加载失败')
    } finally {
      setLoading(false)
    }
  }, [])

  useEffect(() => {
    load()
  }, [load])

  const offline = async (row) => {
    try {
      await offlineDocument(row.id)
      message.success('已下架（检索侧仍可能有残留，见页面说明）')
      load()
    } catch (err) {
      message.error(err.detail ?? '下架失败')
    }
  }

  const columns = [
    { title: '标题', dataIndex: 'title', ellipsis: true },
    { title: '文档 ID', dataIndex: 'docId', width: 260, ellipsis: true },
    {
      title: '来源',
      dataIndex: 'source',
      width: 110,
      render: (v) => <Tag>{v === 'TICKET' ? '工单沉淀' : v === 'UPLOAD' ? '上传' : v ?? '—'}</Tag>,
    },
    {
      title: '状态',
      dataIndex: 'status',
      width: 130,
      render: (v) => <Tag color={STATUS[v]?.color}>{STATUS[v]?.label ?? v}</Tag>,
    },
    { title: '归属人', dataIndex: 'ownerId', width: 90, render: (v) => v ?? '—' },
    { title: '发布时间', dataIndex: 'publishedAt', width: 160, render: formatTime },
    {
      title: '操作',
      width: 110,
      render: (_, row) =>
        row.status === 'PUBLISHED' ? (
          <Popconfirm title="确认下架？" onConfirm={() => offline(row)}>
            <Button size="small" danger>
              下架
            </Button>
          </Popconfirm>
        ) : (
          <span style={{ color: '#bbb' }}>—</span>
        ),
    },
  ]

  return (
    <div>
      <Paragraph type="secondary">
        只登记元数据（谁传的、什么时候、是否发布），正文在 LightRAG。下架只改这里的发布态，
        不会删上游向量 —— 需要彻底删除时得上游接口。
      </Paragraph>
      <Table
        rowKey="id"
        size="middle"
        loading={loading}
        columns={columns}
        dataSource={rows}
        pagination={{ pageSize: 10, showTotal: (t) => `共 ${t} 条` }}
      />
    </div>
  )
}
