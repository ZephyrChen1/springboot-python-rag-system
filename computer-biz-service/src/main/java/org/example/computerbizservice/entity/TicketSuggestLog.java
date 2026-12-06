package org.example.computerbizservice.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 一次 AI 建议请求。采纳后回填 adoptedMessageId，用于算采纳率。 */
@Data
@TableName("ticket_suggest_log")
public class TicketSuggestLog {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long ticketId;

    private Long requesterId;

    /** 采纳后回填；NULL = 没采纳 */
    private Long adoptedMessageId;

    private LocalDateTime adoptedAt;

    private LocalDateTime createdAt;
}
