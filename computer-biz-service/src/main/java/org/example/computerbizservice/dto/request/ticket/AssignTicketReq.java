package org.example.computerbizservice.dto.request.ticket;

import lombok.Data;

/** 分配 / 转交请求 */
@Data
public class AssignTicketReq {

    /** 目标客服的 user_id（不是 agent.id，避免前端拿到内部主键） */
    private Long assigneeId;

    private String reason;
}
