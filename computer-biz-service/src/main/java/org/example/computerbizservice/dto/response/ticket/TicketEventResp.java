package org.example.computerbizservice.dto.response.ticket;

import lombok.Data;
import org.example.computerbizservice.entity.TicketEvent;

import java.time.LocalDateTime;

/** 事件时间线的一行：把审计流水按前端能直接渲染的形状暴露出去 */
@Data
public class TicketEventResp {

    private String action;
    private String fromStatus;
    private String toStatus;
    private Long operatorId;
    private String operatorRole;
    private String reason;
    private LocalDateTime createdAt;

    public static TicketEventResp from(TicketEvent e) {
        TicketEventResp r = new TicketEventResp();
        r.action = e.getAction();
        r.fromStatus = e.getFromStatus();
        r.toStatus = e.getToStatus();
        r.operatorId = e.getOperatorId();
        r.operatorRole = e.getOperatorRole();
        r.reason = e.getReason();
        r.createdAt = e.getCreatedAt();
        return r;
    }
}
