-- ============================================================================
-- V7 · 知识候选支持“人工提交”
--
-- 背景：原来候选只能由“工单解决”生成，ticket_id NOT NULL 且唯一。
-- 现在客户也能提交资料，但没有对应工单 —— 所以：
--   1) ticket_id 放开为可空（MySQL 唯一索引允许多个 NULL，不会互相冲突）
--   2) 加 source 区分来源，加 submitter_id 记提交人（审计用）
--
-- 提交后仍是 PENDING，必须主管/管理员审核通过才入库 —— 客户不能直接污染知识库。
-- ============================================================================

ALTER TABLE `kb_candidate`
    MODIFY COLUMN `ticket_id` BIGINT UNSIGNED DEFAULT NULL COMMENT '来源工单；人工提交时为 NULL',
    ADD COLUMN `source` VARCHAR(16) NOT NULL DEFAULT 'TICKET'
        COMMENT 'TICKET=工单沉淀 / USER_SUBMIT=用户提交' AFTER `ticket_id`,
    ADD COLUMN `submitter_id` BIGINT UNSIGNED DEFAULT NULL
        COMMENT '提交人 user.id（人工提交时）' AFTER `source`;
