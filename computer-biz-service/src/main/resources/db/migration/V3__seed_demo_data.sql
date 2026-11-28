-- ============================================================================
-- V3 · 演示数据（开发/演示环境用，生产环境应删除此文件或改为 profile 控制）
--
-- 说明：
--   · id=1 是 Java 启动时自动补写的 demo 用户（PersistenceStartupCheck），这里从 2 开始。
--   · password_hash 现在留 NULL：登录接口还没落地。做登录时二选一：
--       a) 加一个 DemoDataInitializer，在 dev profile 下用 BCrypt 写死 "123456"；
--       b) 手工 UPDATE user SET password_hash='<bcrypt>' WHERE username='...';
--     ★ 不要把明文的 BCrypt 哈希硬编码进 SQL —— 换算法或换盐时就对不上了。
--   · 3 个客服：2 个在线、1 个忙碌，方便演示「自动分配」和「客服满了」两个分支。
-- ============================================================================

INSERT INTO `user` (`id`, `username`, `display_name`, `password_hash`, `status`) VALUES
  (2, 'customer_a', '客户-王女士', NULL, 1),
  (3, 'customer_b', '客户-李先生', NULL, 1),
  (4, 'agent_lin',  '客服-小林',   NULL, 1),
  (5, 'agent_zhou', '客服-小周',   NULL, 1),
  (6, 'agent_chen', '客服-小陈',   NULL, 1);

INSERT INTO `agent` (`user_id`, `display_name`, `dept_id`, `status`, `max_load`, `current_load`) VALUES
  (4, '客服-小林', 1, 'ONLINE', 3, 0),
  (5, '客服-小周', 1, 'ONLINE', 3, 0),
  (6, '客服-小陈', 1, 'BUSY',   3, 2);
