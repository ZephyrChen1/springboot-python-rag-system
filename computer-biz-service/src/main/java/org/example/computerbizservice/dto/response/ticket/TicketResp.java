package org.example.computerbizservice.dto.response.ticket;

import lombok.Data;
import org.example.computerbizservice.entity.Ticket;

import java.time.LocalDateTime;

/** 工单响应：只暴露对外有意义的字段，不返回内部主键和 clientToken */
@Data
public class TicketResp {

    private String ticketNo;
    private String title;
    private String status;
    private String priority;
    private Long assigneeId;
    private LocalDateTime slaDeadline;
    private LocalDateTime createdAt;
    private LocalDateTime resolvedAt;
    private String resolution;

    public static TicketResp from(Ticket t) {
        TicketResp r = new TicketResp();
        r.ticketNo = t.getTicketNo();
        r.title = t.getTitle();
        r.status = t.getStatus() == null ? null : t.getStatus().getCode();
        r.priority = t.getPriority() == null ? null : t.getPriority().getCode();
        r.assigneeId = t.getAssigneeId();
        r.slaDeadline = t.getSlaDeadline();
        r.createdAt = t.getCreatedAt();
        r.resolvedAt = t.getResolvedAt();
        r.resolution = t.getResolution();
        return r;
    }
}
