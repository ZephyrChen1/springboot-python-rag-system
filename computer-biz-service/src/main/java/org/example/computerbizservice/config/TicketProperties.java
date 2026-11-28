package org.example.computerbizservice.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * 工单业务参数。全部外置到 application.yaml，演示环境把 SLA 调成分钟级即可看到超时。
 *
 * <pre>
 * ticket:
 *   sla:
 *     p1: PT2H
 *     p2: PT8H
 *     p3: PT24H
 *   auto-close-after: P7D
 *   reopen-window: P7D
 *   reopen-limit: 1
 * </pre>
 */
@Data
@Component
@ConfigurationProperties(prefix = "ticket")
public class TicketProperties {

    private Sla sla = new Sla();

    /** RESOLVED 之后多久没有新消息就自动关闭 */
    private Duration autoCloseAfter = Duration.ofDays(7);

    /** 关闭后允许重开的窗口 */
    private Duration reopenWindow = Duration.ofDays(7);

    /** 重开次数上限 */
    private int reopenLimit = 1;

    @Data
    public static class Sla {
        private Duration p1 = Duration.ofHours(2);
        private Duration p2 = Duration.ofHours(8);
        private Duration p3 = Duration.ofHours(24);
    }
}
