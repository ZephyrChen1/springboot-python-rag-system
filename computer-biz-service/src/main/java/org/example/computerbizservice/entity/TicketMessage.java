package org.example.computerbizservice.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * ticket_message 表：客户 / 客服 / 系统三方轮流说话。
 *
 * <p>和 chat_message 的区别：那是一问一答两行、跟着一次流式回答走；
 * 这是长期多轮的工单对话，还带"这条是 AI 建议被采纳"的来源标记。刻意不复用。
 */
@Data
@TableName("ticket_message")
public class TicketMessage {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long ticketId;

    /** CUSTOMER / AGENT / SYSTEM */
    private String senderRole;

    /** SYSTEM 时为 NULL */
    private Long senderId;

    private String content;

    /** MANUAL / AI_SUGGESTED / AI_ACCEPTED，用于统计 AI 采纳率 */
    private String source;

    /** AI 建议时的置信度，采纳后保留供评测 */
    private BigDecimal aiConfidence;

    private LocalDateTime createdAt;
}
