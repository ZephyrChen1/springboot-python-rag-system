package org.example.computerbizservice.common;

import org.example.computerbizservice.common.TicketStateMachine.Action;
import org.example.computerbizservice.common.enums.TicketStatus;
import org.example.computerbizservice.exception.TicketException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 状态机的纯单元测试：不连数据库、不起 Spring，毫秒级。
 *
 * <p>这张表就是 docs/ticket-platform/05-状态机与并发.md 流转表的代码版；
 * 改规则时两边一起改，跑一遍这里就能知道有没有破坏别的状态。
 */
class TicketStateMachineTest {

    @Test
    @DisplayName("每个状态下允许的动作")
    void allowedActions() {
        assertTrue(TicketStateMachine.allows(TicketStatus.NEW, Action.ASSIGN));
        assertTrue(TicketStateMachine.allows(TicketStatus.NEW, Action.REPLY));

        assertTrue(TicketStateMachine.allows(TicketStatus.ASSIGNED, Action.ACCEPT));
        assertTrue(TicketStateMachine.allows(TicketStatus.ASSIGNED, Action.TRANSFER));

        assertTrue(TicketStateMachine.allows(TicketStatus.PROCESSING, Action.RESOLVE));
        assertTrue(TicketStateMachine.allows(TicketStatus.PROCESSING, Action.REPLY));

        assertTrue(TicketStateMachine.allows(TicketStatus.RESOLVED, Action.CLOSE));

        assertTrue(TicketStateMachine.allows(TicketStatus.CLOSED, Action.REOPEN));
    }

    @Test
    @DisplayName("非法流转被拒绝：422，而不是静默失败")
    void illegalTransitions() {
        assertFalse(TicketStateMachine.allows(TicketStatus.NEW, Action.RESOLVE), "还没人接单就解决");
        assertFalse(TicketStateMachine.allows(TicketStatus.NEW, Action.ACCEPT), "未分配就接单");
        assertFalse(TicketStateMachine.allows(TicketStatus.RESOLVED, Action.ACCEPT), "已解决还能接单");
        assertFalse(TicketStateMachine.allows(TicketStatus.CLOSED, Action.REPLY), "已关闭还能回复");
        assertFalse(TicketStateMachine.allows(TicketStatus.CLOSED, Action.RESOLVE), "已关闭还能解决");
        assertFalse(TicketStateMachine.allows(TicketStatus.PROCESSING, Action.REOPEN), "处理中不能重开");

        TicketException e = assertThrows(TicketException.class,
                () -> TicketStateMachine.check(TicketStatus.NEW, Action.RESOLVE));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, e.getStatus());
    }

    @Test
    @DisplayName("CLOSED 是终态：只能重开")
    void closedIsTerminal() {
        for (Action action : Action.values()) {
            boolean allowed = TicketStateMachine.allows(TicketStatus.CLOSED, action);
            assertEquals(action == Action.REOPEN, allowed, "CLOSED 下 " + action + " 的期望值不对");
        }
    }

    @Test
    @DisplayName("null 状态一律拒绝，不抛 NPE")
    void nullSafety() {
        assertFalse(TicketStateMachine.allows(null, Action.REPLY));
        assertFalse(TicketStateMachine.allows(TicketStatus.NEW, null));
        assertThrows(TicketException.class, () -> TicketStateMachine.check(null, Action.REPLY));
    }
}
