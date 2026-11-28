package org.example.computerbizservice.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.example.computerbizservice.entity.Ticket;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 可见性规则的纯单元测试。
 *
 * <p>这组断言防的是最贵的一类 bug：<b>列表挡住了、统计却算进去了</b>。
 * apply 和 applyRaw 是同一套规则的两套写法，两边都要测。
 */
class TicketScopeTest {

    /**
     * LambdaQueryWrapper 依赖 MyBatis-Plus 的 TableInfo 缓存，正常由 Spring 启动时装好。
     * 纯单元测试没有 Spring 容器，这里手动初始化一次，否则会报
     * "can not find lambda cache for this entity"。
     */
    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, Ticket.class);
    }

    private Ticket ticket(Long customerId, Long assigneeId, Long deptId) {
        Ticket t = new Ticket();
        t.setCustomerId(customerId);
        t.setAssigneeId(assigneeId);
        t.setDeptId(deptId);
        return t;
    }

    @Test
    @DisplayName("客户只能看到自己提的单")
    void customerSeesOwnOnly() {
        TicketScope scope = new TicketScope(TicketScope.CUSTOMER, 2L, 1L);
        assertTrue(scope.canSee(ticket(2L, 4L, 1L)));
        assertFalse(scope.canSee(ticket(3L, 4L, 1L)));

        LambdaQueryWrapper<Ticket> w = Wrappers.lambdaQuery();
        scope.apply(w);
        assertTrue(w.getSqlSegment().contains("customer_id"));
    }

    @Test
    @DisplayName("客服只能看到分配给自己的单")
    void agentSeesAssignedOnly() {
        TicketScope scope = new TicketScope(TicketScope.AGENT, 4L, 1L);
        assertTrue(scope.canSee(ticket(2L, 4L, 1L)));
        assertFalse(scope.canSee(ticket(2L, 5L, 1L)));
        assertFalse(scope.canSee(ticket(2L, null, 1L)), "未分配的单不属于任何客服");

        LambdaQueryWrapper<Ticket> w = Wrappers.lambdaQuery();
        scope.apply(w);
        assertTrue(w.getSqlSegment().contains("assignee_id"));
    }

    @Test
    @DisplayName("主管看本部门，管理员看全部")
    void supervisorAndAdmin() {
        TicketScope supervisor = new TicketScope(TicketScope.SUPERVISOR, 9L, 1L);
        assertTrue(supervisor.canSee(ticket(2L, 4L, 1L)));
        assertFalse(supervisor.canSee(ticket(2L, 4L, 2L)), "别的部门看不到");

        TicketScope admin = new TicketScope(TicketScope.ADMIN, 1L, 1L);
        assertTrue(admin.canSee(ticket(2L, 4L, 2L)));

        LambdaQueryWrapper<Ticket> wa = Wrappers.lambdaQuery();
        admin.apply(wa);
        assertTrue(wa.getSqlSegment() == null || wa.getSqlSegment().isBlank(), "管理员不加过滤条件");
    }

    @Test
    @DisplayName("聚合查询的 applyRaw 和列表的 apply 规则一致")
    void rawScopeMatchesListScope() {
        TicketScope agent = new TicketScope(TicketScope.AGENT, 4L, 1L);
        QueryWrapper<Ticket> raw = new QueryWrapper<>();
        agent.applyRaw(raw);
        assertTrue(raw.getSqlSegment().contains("assignee_id"));

        TicketScope customer = new TicketScope(TicketScope.CUSTOMER, 2L, 1L);
        QueryWrapper<Ticket> raw2 = new QueryWrapper<>();
        customer.applyRaw(raw2);
        assertTrue(raw2.getSqlSegment().contains("customer_id"));

        TicketScope supervisor = new TicketScope(TicketScope.SUPERVISOR, 9L, 3L);
        QueryWrapper<Ticket> raw3 = new QueryWrapper<>();
        supervisor.applyRaw(raw3);
        assertTrue(raw3.getSqlSegment().contains("dept_id"));
    }
}
