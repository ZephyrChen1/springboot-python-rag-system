package org.example.computerbizservice.common;

import org.example.computerbizservice.common.enums.TicketStatus;
import org.example.computerbizservice.exception.TicketException;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * 工单状态机：**哪个状态下允许哪个动作**。
 *
 * <p>为什么单独抽一个类，而不是把判断散在 Service 里：
 * <ol>
 *   <li>它不依赖数据库，可以纯单元测试（见 TicketStateMachineTest）；</li>
 *   <li>421/422 和 409 的语义要分开：<b>状态机说"这个动作在这个状态本来就不合法"→ 422；
 *       条件更新影响 0 行 = "本来合法但被别人抢先了" → 409</b>。</li>
 * </ol>
 *
 * <p>规则来源：docs/ticket-platform/05-状态机与并发.md 的流转表。
 */
public final class TicketStateMachine {

    /** 工单上可执行的动作 */
    public enum Action {
        CREATE, ASSIGN, ACCEPT, TRANSFER, REPLY, RESOLVE, CLOSE, REOPEN, CANCEL
    }

    private static final Map<TicketStatus, Set<Action>> ALLOWED = new EnumMap<>(TicketStatus.class);

    static {
        ALLOWED.put(TicketStatus.NEW, EnumSet.of(Action.ASSIGN, Action.REPLY, Action.CANCEL));
        ALLOWED.put(TicketStatus.ASSIGNED,
                EnumSet.of(Action.ACCEPT, Action.ASSIGN, Action.TRANSFER, Action.REPLY, Action.CANCEL));
        ALLOWED.put(TicketStatus.PROCESSING,
                EnumSet.of(Action.REPLY, Action.RESOLVE, Action.TRANSFER, Action.ASSIGN));
        ALLOWED.put(TicketStatus.RESOLVED, EnumSet.of(Action.CLOSE, Action.REPLY));
        ALLOWED.put(TicketStatus.CLOSED, EnumSet.of(Action.REOPEN));
    }

    private TicketStateMachine() {
    }

    public static boolean allows(TicketStatus from, Action action) {
        if (from == null || action == null) {
            return false;
        }
        Set<Action> allowed = ALLOWED.get(from);
        return allowed != null && allowed.contains(action);
    }

    /**
     * 不合法就抛 422。
     *
     * <p>注意：这里只做"状态层面"的判断；"这个动作是不是这个人能做的"由 Service 里的
     * 归属判断负责（403），"有没有被别人抢先"由条件更新的影响行数负责（409）。
     */
    public static void check(TicketStatus from, Action action) {
        if (!allows(from, action)) {
            throw TicketException.invalid("当前状态 " + (from == null ? "未知" : from.getCode())
                    + " 不允许执行 " + action);
        }
    }
}
