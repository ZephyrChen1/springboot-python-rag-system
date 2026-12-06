package org.example.computerbizservice;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * 启动上下文冒烟测试。
 *
 * <p>★ 已 {@link Disabled}：它启动完整 ApplicationContext，需要
 * MySQL（含 DB_PASSWORD）、Flyway 迁移同时在跑。在 CI 或别人的机器上必然失败，
 * 而它验证的东西（"能不能启动"）每次本地运行应用就是最好的覆盖。
 *
 * <p>想跑它：先按 README 起好 MySQL，然后
 * {@code mvn test -Dtest=ComputerBizServiceApplicationTests}（需要设置 DB_PASSWORD）。
 * 真正的逻辑覆盖在 TicketStateMachineTest / TicketScopeTest / TicketPriorityTest /
 * TicketSuggestServiceTest 里。
 */
@Disabled("依赖本地 MySQL，见类注释")
@SpringBootTest
class ComputerBizServiceApplicationTests {

    @Test
    void contextLoads() {
    }

}
