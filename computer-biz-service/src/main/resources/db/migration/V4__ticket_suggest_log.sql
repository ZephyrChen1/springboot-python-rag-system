-- ============================================================================
-- V4 · AI 建议日志
--
-- 一行 = 一次「客服请求 AI 建议」。用来算采纳率：
--   建议次数   = COUNT(*)
--   采纳次数   = COUNT(adopted_message_id)（客服点了"采纳到回复"并发送）
--   采纳率     = 采纳 / 建议
--
-- 为什么单独建表而不是在 ticket_message 上加一列：
--   建议可能被请求多次、也可能一条都没采纳；只有独立记录才能算出"建议→采纳"的转化，
--   而不是"最后有没有用 AI"这种二值结果。
-- ============================================================================

CREATE TABLE `ticket_suggest_log` (
  `id`                 BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `ticket_id`          BIGINT UNSIGNED NOT NULL            COMMENT '哪张工单',
  `requester_id`       BIGINT UNSIGNED NOT NULL            COMMENT '谁点的 AI 建议（客服或主管）',
  `adopted_message_id` BIGINT UNSIGNED DEFAULT NULL        COMMENT '被采纳后回填的 ticket_message.id；NULL = 没采纳',
  `adopted_at`         DATETIME(3)     DEFAULT NULL        COMMENT '采纳时间',
  `created_at`         DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_suggest_ticket` (`ticket_id`, `id`),
  KEY `idx_suggest_adopted` (`ticket_id`, `adopted_message_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='AI 建议日志：一次请求一行，采纳后回填 message_id';
