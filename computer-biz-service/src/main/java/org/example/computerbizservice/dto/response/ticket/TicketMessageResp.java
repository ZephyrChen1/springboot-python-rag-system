package org.example.computerbizservice.dto.response.ticket;

import lombok.Data;
import org.example.computerbizservice.entity.TicketMessage;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 工单对话的一条消息 */
@Data
public class TicketMessageResp {

    private String senderRole;
    private Long senderId;
    private String content;
    private String source;
    private BigDecimal aiConfidence;
    private LocalDateTime createdAt;

    public static TicketMessageResp from(TicketMessage m) {
        TicketMessageResp r = new TicketMessageResp();
        r.senderRole = m.getSenderRole();
        r.senderId = m.getSenderId();
        r.content = m.getContent();
        r.source = m.getSource();
        r.aiConfidence = m.getAiConfidence();
        r.createdAt = m.getCreatedAt();
        return r;
    }
}
