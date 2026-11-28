-- ============================================================================
-- 演示数据：清空工单域并重灌。开发/演示环境用，不要在生产库执行。
--
-- 用法：
--   mysql -u computer_biz -p computer_biz < scripts/seed-demo-tickets.sql
--
-- 设计：
--   4 张单覆盖 4 个状态（CLOSED / RESOLVED / PROCESSING / NEW），
--   时间戳故意错开，让"平均首响""解决率"有真实数值可看。
-- ============================================================================

SET NAMES utf8mb4;

TRUNCATE TABLE `ticket_message`;
TRUNCATE TABLE `ticket_event`;
TRUNCATE TABLE `ticket`;

-- 负载清零（客服 6 保持 BUSY、带 2 个在办，用来演示"客服满了"）
UPDATE `agent` SET `current_load` = IF(`user_id` = 6, 2, 0), `last_assigned_at` = NULL;

-- ---------------------------------------------------------------- 工单
INSERT INTO `ticket`
(`ticket_no`, `title`, `content`, `customer_id`, `assignee_id`, `dept_id`,
 `status`, `priority`, `source`, `sla_deadline`, `overdue_flag`,
 `first_response_at`, `resolved_at`, `closed_at`, `resolution`,
 `reopen_count`, `version`, `created_at`, `updated_at`)
VALUES
('TK202611280001', '报表导出一直转圈',
 '点击导出后页面一直转圈，等了五分钟没有反应，急着给客户发月报。',
 2, 4, 1, 'CLOSED', 'P2', 'MANUAL',
 '2026-11-28 11:00:00', 0,
 '2026-11-28 09:35:00', '2026-11-28 10:10:00', '2026-11-28 10:20:00',
 '导出服务超时是权限缓存未刷新导致的，已清理缓存并补充操作说明。',
 0, 0, '2026-11-28 09:00:00', '2026-11-28 10:20:00'),

('TK202611280002', '下单后库存没有扣减',
 '客户下单成功了，但商品库存还是原数，担心超卖。',
 3, 5, 1, 'PROCESSING', 'P1', 'AI_CHAT',
 '2026-11-28 18:30:00', 0,
 '2026-11-28 16:40:00', NULL, NULL, NULL,
 0, 0, '2026-11-28 16:30:00', '2026-11-28 16:40:00'),

('TK202611280003', '希望支持批量导入商品',
 '现在只能一条一条加，能不能支持 Excel 批量导入？',
 3, NULL, 1, 'NEW', 'P3', 'MANUAL',
 '2026-11-29 17:10:00', 0,
 NULL, NULL, NULL, NULL,
 0, 0, '2026-11-28 17:10:00', '2026-11-28 17:10:00'),

('TK202611280004', '登录后页面白屏',
 '输入账号密码后跳转过去是白屏，刷新也一样。',
 2, 4, 1, 'RESOLVED', 'P2', 'MANUAL',
 '2026-11-28 23:00:00', 0,
 '2026-11-28 15:10:00', '2026-11-28 15:50:00', NULL,
 '前端静态资源版本不一致，清理浏览器缓存后可正常登录。',
 0, 0, '2026-11-28 15:00:00', '2026-11-28 15:50:00');

-- ---------------------------------------------------------------- 事件流水
-- 只追加，和真实流转一一对应
INSERT INTO `ticket_event` (`ticket_id`, `from_status`, `to_status`, `action`, `operator_id`, `operator_role`, `reason`, `created_at`)
SELECT id, NULL, 'NEW', 'CREATE', customer_id, 'CUSTOMER', NULL, created_at FROM `ticket`;

INSERT INTO `ticket_event` (`ticket_id`, `from_status`, `to_status`, `action`, `operator_id`, `operator_role`, `reason`, `created_at`)
SELECT id, 'NEW', 'ASSIGNED', 'ASSIGN', NULL, 'SYSTEM', '自动分配', DATE_ADD(created_at, INTERVAL 5 SECOND)
FROM `ticket` WHERE `assignee_id` IS NOT NULL;

INSERT INTO `ticket_event` (`ticket_id`, `from_status`, `to_status`, `action`, `operator_id`, `operator_role`, `reason`, `created_at`)
SELECT id, 'ASSIGNED', 'PROCESSING', 'ACCEPT', assignee_id, 'AGENT', NULL,
       IFNULL(first_response_at, DATE_ADD(created_at, INTERVAL 10 MINUTE))
FROM `ticket` WHERE `status` IN ('PROCESSING', 'RESOLVED', 'CLOSED');

INSERT INTO `ticket_event` (`ticket_id`, `from_status`, `to_status`, `action`, `operator_id`, `operator_role`, `reason`, `created_at`)
SELECT id, 'PROCESSING', 'RESOLVED', 'RESOLVE', assignee_id, 'AGENT', NULL, resolved_at
FROM `ticket` WHERE `resolved_at` IS NOT NULL;

INSERT INTO `ticket_event` (`ticket_id`, `from_status`, `to_status`, `action`, `operator_id`, `operator_role`, `reason`, `created_at`)
SELECT id, 'RESOLVED', 'CLOSED', 'CLOSE', customer_id, 'CUSTOMER', '问题已解决', closed_at
FROM `ticket` WHERE `closed_at` IS NOT NULL;

-- ---------------------------------------------------------------- 对话
INSERT INTO `ticket_message` (`ticket_id`, `sender_role`, `sender_id`, `content`, `source`, `created_at`)
SELECT id, 'CUSTOMER', customer_id,
       CONCAT('问题描述：', `content`), 'MANUAL', `created_at`
FROM `ticket`;

INSERT INTO `ticket_message` (`ticket_id`, `sender_role`, `sender_id`, `content`, `source`, `created_at`)
SELECT id, 'AGENT', assignee_id,
       '已收到，正在排查，处理进展会在这里同步。', 'MANUAL', first_response_at
FROM `ticket` WHERE `first_response_at` IS NOT NULL;
