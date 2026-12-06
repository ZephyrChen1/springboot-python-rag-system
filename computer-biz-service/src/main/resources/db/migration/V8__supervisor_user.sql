-- ============================================================================
-- V8 · 主管种子账号
--
-- 之前只有 CUSTOMER/AGENT/ADMIN，SUPERVISOR 代码支持但无人可登录，
-- 导致「主管只看本部门」这条规则无法演示、也无法自测。
-- ============================================================================

INSERT INTO `user` (`id`, `username`, `display_name`, `role`, `status`)
VALUES (7, 'supervisor', '主管 · 张', 'SUPERVISOR', 1)
ON DUPLICATE KEY UPDATE `role` = 'SUPERVISOR';
