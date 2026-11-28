package org.example.computerbizservice.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 打开定时任务（SLA 超时扫描、自动关闭）。
 *
 * <p>单实例假设：现在部署只有一个进程，{@code @Scheduled} 够用。
 * 多实例时同一张单会被扫两次，必须加分布式锁（ShedLock）——
 * 这条写在 docs/ticket-platform/05-状态机与并发.md 的「已知边界」里。
 */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
