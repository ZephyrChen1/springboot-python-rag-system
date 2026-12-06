# 业务化改造后的 ER 图

> ER = Entity-Relationship（实体关系）。这张图回答三个问题：**有哪些对象、它们怎么关联、关系靠什么约束**。
> 图里只画"业务上有意义"的表；`flyway_schema_history` 这类工具表不画。

## 一、全局关系（12 张表）

```mermaid
erDiagram
    USER ||--o{ INGEST_TASK : "上传文档"
    USER ||--o{ CHAT_SESSION : "发起会话"
    CHAT_SESSION ||--o{ CHAT_MESSAGE : "一问一答两行"
    CHAT_MESSAGE ||--o{ CHAT_STEP : "Agent 轨迹"

    USER ||--o| AGENT : "客服档案"
    USER ||--o{ TICKET : "客户提出"
    USER ||--o{ TICKET : "客服处理"
    TICKET ||--o{ TICKET_MESSAGE : "对话"
    TICKET ||--o{ TICKET_EVENT : "状态流水"
    TICKET ||--o{ TICKET_SUGGEST_LOG : "AI 建议请求"
    TICKET ||--o| KB_CANDIDATE : "解决后沉淀"
    TICKET ||--o{ KB_DOCUMENT : "来源单据"
    KB_CANDIDATE ||--o| KB_DOCUMENT : "审核通过转正"
```

上半部分是改造前就有的（RAG 过程表），下半部分是这次加的业务域。

## 二、工单域（带关键字段）

```mermaid
erDiagram
    TICKET {
        bigint id PK
        varchar ticket_no UK "对外单号"
        varchar status "NEW/ASSIGNED/PROCESSING/RESOLVED/CLOSED"
        varchar priority "P1/P2/P3"
        bigint customer_id FK
        bigint assignee_id FK "可空=未分配"
        bigint dept_id
        varchar client_token UK "建单幂等键"
        datetime sla_deadline
        tinyint overdue_flag
        datetime first_response_at
        datetime resolved_at
        datetime closed_at
        varchar resolution
        int reopen_count
    }

    TICKET_MESSAGE {
        bigint id PK
        bigint ticket_id
        varchar sender_role "CUSTOMER/AGENT/SYSTEM"
        bigint sender_id
        text content
        varchar source "MANUAL/AI_SUGGESTED/AI_ACCEPTED"
        decimal ai_confidence "当前留空"
    }

    TICKET_EVENT {
        bigint id PK
        bigint ticket_id
        varchar from_status "建单时为 NULL"
        varchar to_status
        varchar action "CREATE/ASSIGN/ACCEPT/RESOLVE/CLOSE/REOPEN/OVERDUE"
        bigint operator_id
        varchar operator_role
        varchar reason
    }

    TICKET_SUGGEST_LOG {
        bigint id PK
        bigint ticket_id
        bigint requester_id
        bigint adopted_message_id "非空=被采纳"
        datetime adopted_at
    }

    AGENT {
        bigint id PK
        bigint user_id UK
        bigint dept_id
        varchar status "ONLINE/BUSY/OFFLINE"
        int max_load
        int current_load "SQL 原子加减"
    }

    KB_CANDIDATE {
        bigint id PK
        bigint ticket_id UK "一单一条"
        varchar title
        mediumtext content
        varchar status "PENDING/APPROVED/REJECTED"
        bigint reviewer_id
        varchar reject_reason
        varchar doc_id
    }

    KB_DOCUMENT {
        bigint id PK
        varchar doc_id UK "当前存入库 job_id"
        varchar title
        bigint dept_id
        varchar status "DRAFT/PUBLISHED/OFFLINE"
        varchar source "MANUAL/TICKET"
        bigint source_ticket_id
        datetime published_at
    }

    TICKET ||--o{ TICKET_MESSAGE : "1:N"
    TICKET ||--o{ TICKET_EVENT : "1:N"
    TICKET ||--o{ TICKET_SUGGEST_LOG : "1:N"
    TICKET ||--o| KB_CANDIDATE : "1:0..1"
    KB_CANDIDATE ||--o| KB_DOCUMENT : "1:0..1"
    USER ||--o| AGENT : "1:1"
```

## 三、关系与约束：哪些是数据库强制的

| 关系 | 基数 | 数据库里怎么约束 | 为什么 |
|---|---|---|---|
| `ticket.customer_id → user.id` | N:1 | **外键** | 能抓到"初始化没跑"这类外部状态错误 |
| `agent.user_id → user.id` | 1:1 | **外键 + 唯一键** | 一个账号只能有一个客服档案 |
| `ticket_message.ticket_id` | N:1 | **逻辑关联，无外键** | 父子行同事务创建，外键只能抓自己的 bug |
| `ticket_event.ticket_id` | N:1 | 逻辑关联，无外键 | 同上；事件是旁路写入，不能被外键挡住 |
| `kb_candidate.ticket_id` | 1:1 | **唯一键** | 一单只允许沉淀一条候选 |
| `kb_document.source_ticket_id` | N:1 | 逻辑关联 | 保留"这条知识从哪来"，但不强制 |

**一句话**：外键只加在"能抓到外部状态错误"的地方，其余用逻辑关联。这是有意取舍，不是漏了。

## 四、三个值得在面试里讲的点

### 1. 为什么 `ticket` 和 `ticket_event` 要分开

- `ticket` 存**当前状态**（一行、就地更新）；
- `ticket_event` 存**怎么变成这样的**（只追加、永不改）。

只留状态的话，出了纠纷只能猜"谁改的"。这是审计（audit，事后追查）的最低要求。

### 2. 为什么 `agent.current_load` 是冗余字段

它等于"该客服名下未结工单数"，本来可以每次 `COUNT(*)` 算出来。冗余的理由是**分配时要用它做排序和上限判断**，每次聚合太慢；代价是必须用 SQL 原子加减维护（`current_load = current_load + 1`），不能读出来再写回。

### 3. 为什么 `kb_document` 要单独存在

改之前，MySQL 里根本没有"知识库有哪些文档"的登记——真相只在 Python 侧的 LightRAG 里。Java 只知道自己传过什么，不知道现在有哪些、归谁、发布没有。

这张表补的就是这个缺口：**只存业务元数据（归属/发布态/来源），正文仍在 LightRAG。**

## 五、看图时的两条提醒

1. **虚线关系（逻辑关联）不要当成外键**。图里画出来是为了表达业务含义，数据库里没有约束。
2. **`user` 表是共用主键**。客户和客服都是 `user`，靠 `agent` 表区分"这个人是不是客服"——这是"单表多角色"的简化，真实系统通常会拆 `customer` / `agent` 两张表。
