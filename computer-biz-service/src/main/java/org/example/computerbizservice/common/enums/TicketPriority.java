package org.example.computerbizservice.common.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;

/**
 * 工单优先级。决定 SLA 时长（具体时长是配置项 ticket.sla.*，不写死在这里）。
 */
public enum TicketPriority {

    /** 核心功能不可用 / 付费问题 */
    P1("P1"),

    /** 部分功能异常 */
    P2("P2"),

    /** 一般咨询 */
    P3("P3");

    @EnumValue
    private final String code;

    TicketPriority(String code) {
        this.code = code;
    }

    public String getCode() {
        return code;
    }

    /** 解析前端传来的字符串；不认识的一律按 P3（宁可 SLA 宽松，也不要因为脏数据拒绝建单） */
    public static TicketPriority parse(String raw) {
        if (raw == null) {
            return P3;
        }
        for (TicketPriority p : values()) {
            if (p.code.equalsIgnoreCase(raw.trim())) {
                return p;
            }
        }
        return P3;
    }
}
