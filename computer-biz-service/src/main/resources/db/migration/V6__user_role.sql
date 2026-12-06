-- ============================================================================
-- V6 · 给 user 加 role
--
-- 背景：登录接口原来让客户端传 role，等于谁能伪造管理员。
-- 角色必须由服务端从库里读，这张表就得有地方存它。
--
-- 取值：CUSTOMER / AGENT / SUPERVISOR / ADMIN（与 TicketScope 一致）。
-- 注意：V6 在应用启动、演示用户 id=1 写入之前执行，所以 id=1 的 UPDATE 可能命中 0 行，
-- 这不影响；演示用户默认 CUSTOMER，要管理员请手工改或走 seed。
-- ============================================================================

ALTER TABLE `user`
    ADD COLUMN `role` VARCHAR(16) NOT NULL DEFAULT 'CUSTOMER'
        COMMENT 'CUSTOMER/AGENT/SUPERVISOR/ADMIN。★ 只由服务端读取，不接受客户端传入' AFTER `status`;

-- 种子里的三个客服账号
UPDATE `user` SET `role` = 'AGENT' WHERE `id` IN (4, 5, 6);

-- 已存在的演示用户 1 提升为管理员（不存在就跳过）
UPDATE `user` SET `role` = 'ADMIN' WHERE `id` = 1;
