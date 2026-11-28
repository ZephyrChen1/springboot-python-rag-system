-- ============================================================================
-- V2 · 工单业务域（客服工单平台）
--
-- 6 张表：agent / ticket / ticket_message / ticket_event / kb_document / kb_candidate
-- 设计说明见 docs/ticket-platform/02-数据模型.md
--
-- 【依赖】必须在 V1 之后执行（ticket.customer_id 引用 user.id，agent.user_id 引用 user.id）。
-- 【幂等】否。Flyway 只执行一次。
-- ============================================================================


-- ---------------------------------------------------------------- ① 客服档案
-- 一个账号一个档案。current_load 是「未结工单数」的冗余值，分配/接单/结单时原子维护。
CREATE TABLE `agent` (
  `id`            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `user_id`       BIGINT UNSIGNED NOT NULL            COMMENT '关联 user.id，一个账号只能有一个客服档案',
  `display_name`  VARCHAR(64)     NOT NULL            COMMENT '对外展示名（工单里显示给客户看）',
  `dept_id`       BIGINT UNSIGNED NOT NULL DEFAULT 1  COMMENT '所属部门。一期只有 1 个部门，字段先留好',
  `status`        VARCHAR(16)     NOT NULL DEFAULT 'OFFLINE' COMMENT 'ONLINE/BUSY/OFFLINE。OFFLINE 不参与自动分配',
  `max_load`      INT             NOT NULL DEFAULT 3  COMMENT '同时可处理的未结工单上限。默认 3：演示时三张单就能触发「客服满了」分支',
  `current_load`  INT             NOT NULL DEFAULT 0  COMMENT '★ 冗余：未结工单数。只允许 SQL 原子加减',
  `last_assigned_at` DATETIME(3)  DEFAULT NULL        COMMENT '最后一次被分配的时间，用于「最久没分到」排序',
  `created_at`    DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at`    DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_agent_user` (`user_id`),
  KEY `idx_agent_dept_status` (`dept_id`, `status`),
  CONSTRAINT `fk_agent_user` FOREIGN KEY (`user_id`) REFERENCES `user` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='客服档案：谁在接单、还能接几单';


-- ---------------------------------------------------------------- ② 工单
-- 一次提问一行。状态随流程就地更新（不是流水）；历史用 ticket_event 记。
CREATE TABLE `ticket` (
  `id`              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `ticket_no`       VARCHAR(32)     NOT NULL            COMMENT '对外单号 TK + yyyyMMdd + 4 位序号，如 TK202611280001',
  `title`           VARCHAR(200)    NOT NULL            COMMENT '标题。AI 建单时由模型生成，人工建单时取正文前 40 字',
  `content`         TEXT            NOT NULL            COMMENT '客户原始描述（不可信输入：渲染前必须转义，拼提示词时按数据包裹）',
  `customer_id`     BIGINT UNSIGNED NOT NULL            COMMENT '提问人 user.id',
  `assignee_id`     BIGINT UNSIGNED DEFAULT NULL        COMMENT '当前处理人 user.id。NULL = 未分配',
  `dept_id`         BIGINT UNSIGNED NOT NULL DEFAULT 1  COMMENT '归属部门，分配与可见性都按它过滤',
  `status`          VARCHAR(16)     NOT NULL            COMMENT 'NEW/ASSIGNED/PROCESSING/RESOLVED/CLOSED。★ 大写枚举名',
  `priority`        VARCHAR(8)      NOT NULL DEFAULT 'P3' COMMENT 'P1/P2/P3，决定 SLA 时长（配置项 ticket.sla.*）',
  `source`          VARCHAR(16)     NOT NULL DEFAULT 'MANUAL' COMMENT 'MANUAL/AI_CHAT/EMAIL。AI_CHAT = 问答没解决后转建单',
  `client_token`    VARCHAR(64)     DEFAULT NULL        COMMENT '★ 建单幂等键，前端生成 UUID。唯一索引保证连点两次只出一单',
  `sla_deadline`    DATETIME(3)     DEFAULT NULL        COMMENT '★ 建单时按优先级算好写入，不动态计算（SLA 改配置不影响存量单）',
  `overdue_flag`    TINYINT         NOT NULL DEFAULT 0  COMMENT '0=未超时 1=已超时。超时扫描幂等标记，只记一次事件',
  `first_response_at` DATETIME(3)   DEFAULT NULL        COMMENT '首次客服回复时间，用于统计首次响应时长',
  `resolved_at`     DATETIME(3)     DEFAULT NULL        COMMENT 'RESOLVED 时刻',
  `closed_at`       DATETIME(3)     DEFAULT NULL        COMMENT 'CLOSED 时刻（终态）',
  `resolution`      VARCHAR(1024)   DEFAULT NULL        COMMENT '解决方案。标记解决时必填，≥10 字',
  `reopen_count`    INT             NOT NULL DEFAULT 0  COMMENT '重开次数，上限 1（业务规则见 docs/ticket-platform/01-业务规则.md）',
  `version`         INT             NOT NULL DEFAULT 0  COMMENT '乐观锁版本号，可选第二道保险；主用条件更新',
  `created_at`      DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at`      DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_ticket_no` (`ticket_no`),
  UNIQUE KEY `uk_ticket_client_token` (`client_token`),
  KEY `idx_ticket_status_created` (`status`, `created_at`),
  KEY `idx_ticket_assignee_status` (`assignee_id`, `status`),
  KEY `idx_ticket_customer` (`customer_id`, `created_at`),
  KEY `idx_ticket_sla` (`status`, `sla_deadline`),
  CONSTRAINT `fk_ticket_customer` FOREIGN KEY (`customer_id`) REFERENCES `user` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='工单主表：一行一单，随流程就地更新状态';


-- ---------------------------------------------------------------- ③ 工单消息
-- 客户、客服、系统三方轮流说话。与 chat_message 的区别：那是一问一答两行，
-- 这是长期多轮；语义不同，刻意不复用。
CREATE TABLE `ticket_message` (
  `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `ticket_id`   BIGINT UNSIGNED NOT NULL            COMMENT '所属工单',
  `sender_role` VARCHAR(16)     NOT NULL            COMMENT 'CUSTOMER/AGENT/SYSTEM。SYSTEM = 状态变更提示',
  `sender_id`   BIGINT UNSIGNED DEFAULT NULL        COMMENT '发送人 user.id；SYSTEM 时为 NULL',
  `content`     TEXT            NOT NULL            COMMENT '正文。客户输入按不可信数据处理',
  `source`      VARCHAR(16)     NOT NULL DEFAULT 'MANUAL' COMMENT 'MANUAL/AI_SUGGESTED/AI_ACCEPTED。★ 用于统计 AI 采纳率',
  `ai_confidence` DECIMAL(4,3)  DEFAULT NULL        COMMENT 'AI 建议时的置信度 0~1，采纳后保留，供后续评测',
  `created_at`  DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_msg_ticket` (`ticket_id`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='工单对话：长期多轮，含 AI 建议来源标记';


-- ---------------------------------------------------------------- ④ 工单事件流水
-- 只追加，永不更新/删除。谁、什么时候、把状态从什么改成什么、为什么。
-- 这张表是「业务可审计」的证据，也是简历里「事件驱动」说法的实物。
CREATE TABLE `ticket_event` (
  `id`            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `ticket_id`     BIGINT UNSIGNED NOT NULL            COMMENT '所属工单',
  `from_status`   VARCHAR(16)     DEFAULT NULL        COMMENT '变更前状态。建单事件为 NULL',
  `to_status`     VARCHAR(16)     NOT NULL            COMMENT '变更后状态',
  `action`        VARCHAR(32)     NOT NULL            COMMENT 'CREATE/ASSIGN/ACCEPT/REPLY/RESOLVE/CLOSE/REOPEN/TRANSFER/OVERDUE/AUTO_CLOSE',
  `operator_id`   BIGINT UNSIGNED DEFAULT NULL        COMMENT '操作人；定时任务为 NULL',
  `operator_role` VARCHAR(16)     DEFAULT NULL        COMMENT 'CUSTOMER/AGENT/SUPERVISOR/ADMIN/SYSTEM',
  `reason`        VARCHAR(255)    DEFAULT NULL        COMMENT '改派原因、关闭说明、超时说明',
  `created_at`    DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_event_ticket` (`ticket_id`, `id`),
  KEY `idx_event_created` (`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='工单事件流水：只追加，审计与时间线用';


-- ---------------------------------------------------------------- ⑤ 知识文档登记
-- ★ 补历史债：MySQL 里原本没有「知识库有哪些文档」的登记，真相只在 Python 侧。
--   这张表只做业务元数据（归属/发布态/来源），正文仍在 LightRAG + Qdrant。
CREATE TABLE `kb_document` (
  `id`              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `doc_id`          VARCHAR(64)     NOT NULL            COMMENT 'Python 侧的文档标识（doc_status 的 key），用于回查',
  `title`           VARCHAR(255)    NOT NULL,
  `dept_id`         BIGINT UNSIGNED NOT NULL DEFAULT 1  COMMENT '归属部门，决定谁能检索到',
  `owner_id`        BIGINT UNSIGNED DEFAULT NULL        COMMENT '负责人 user.id',
  `status`          VARCHAR(16)     NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/PUBLISHED/OFFLINE。只有 PUBLISHED 参与检索',
  `source`          VARCHAR(16)     NOT NULL DEFAULT 'MANUAL' COMMENT 'MANUAL/TICKET。TICKET = 由工单沉淀而来',
  `source_ticket_id` BIGINT UNSIGNED DEFAULT NULL       COMMENT '来源工单，便于回答「这条知识是哪单来的」',
  `content_md5`     CHAR(32)        DEFAULT NULL        COMMENT '内容指纹，重复上传判重用（与 Python 侧指纹对齐）',
  `char_count`      INT             DEFAULT NULL        COMMENT '正文字符数，用于估规模',
  `published_at`    DATETIME(3)     DEFAULT NULL,
  `created_at`      DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at`      DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_kb_doc_id` (`doc_id`),
  KEY `idx_kb_dept_status` (`dept_id`, `status`),
  KEY `idx_kb_source_ticket` (`source_ticket_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='知识文档的业务登记：归属、发布态、来源；正文不在这里';


-- ---------------------------------------------------------------- ⑥ 知识候选
-- 工单解决后抽出来的「可沉淀知识」，必须过审核才能变成 kb_document。
-- 这是防 AI 幻觉污染知识库的闸门，也是「人工在环」的落点。
CREATE TABLE `kb_candidate` (
  `id`             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `ticket_id`      BIGINT UNSIGNED NOT NULL            COMMENT '来源工单，一单最多一条候选',
  `title`          VARCHAR(255)    NOT NULL,
  `content`        MEDIUMTEXT      NOT NULL            COMMENT '候选正文（问题 + 解决过程整理）',
  `status`         VARCHAR(16)     NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/APPROVED/REJECTED',
  `reviewer_id`    BIGINT UNSIGNED DEFAULT NULL        COMMENT '审核人 user.id',
  `reject_reason`  VARCHAR(255)    DEFAULT NULL        COMMENT '驳回必填',
  `doc_id`         VARCHAR(64)     DEFAULT NULL        COMMENT '通过后关联的 kb_document.doc_id',
  `created_at`     DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `reviewed_at`    DATETIME(3)     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_kb_candidate_ticket` (`ticket_id`),
  KEY `idx_kb_candidate_status` (`status`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='知识候选：工单沉淀，审核后转正';
