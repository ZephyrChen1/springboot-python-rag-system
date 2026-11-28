package org.example.computerbizservice.dto.request.ticket;

import lombok.Data;

/** 工单回复 */
@Data
public class ReplyTicketReq {

    private String content;

    /** MANUAL / AI_ACCEPTED（客服采纳了 AI 建议时由前端带上） */
    private String source;

    /** 采纳 AI 建议时的置信度，0~1 */
    private Double aiConfidence;
}
