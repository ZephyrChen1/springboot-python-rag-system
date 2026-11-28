package org.example.computerbizservice.common.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;

/**
 * 工单状态。库里存大写枚举名（'NEW'），与 ingest_task.status 的风格一致。
 *
 * <p>流转规则不在这里实现：这里只是"有哪些状态"，合法性判断在 TicketService，
 * 规则文档见 docs/ticket-platform/05-状态机与并发.md。
 */
public enum TicketStatus {

    /** 已建单，未分配（可能因为没有可用客服） */
    NEW("NEW"),

    /** 已分配，客服尚未接单 */
    ASSIGNED("ASSIGNED"),

    /** 客服处理中 */
    PROCESSING("PROCESSING"),

    /** 客服标记已解决，等待关闭 */
    RESOLVED("RESOLVED"),

    /** 终态：用户确认、或自动关闭 */
    CLOSED("CLOSED");

    @EnumValue
    private final String code;

    TicketStatus(String code) {
        this.code = code;
    }

    public String getCode() {
        return code;
    }

    /** 是否是终态（终态不再允许任何流转，只能重开） */
    public boolean isTerminal() {
        return this == CLOSED;
    }
}
