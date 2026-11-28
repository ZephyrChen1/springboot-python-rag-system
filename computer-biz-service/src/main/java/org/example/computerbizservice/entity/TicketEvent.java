package org.example.computerbizservice.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * ticket_event 表：状态流水，只追加，永不更新/删除。
 *
 * <p>这是"业务可审计"的证据：谁、什么时候、把状态从什么改成什么、为什么。
 * 没有它，工单就只是"一个会变的 status 字段"。
 */
@Data
@TableName("ticket_event")
public class TicketEvent {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long ticketId;

    /** 建单事件为 NULL */
    private String fromStatus;

    private String toStatus;

    /** CREATE/ASSIGN/ACCEPT/REPLY/RESOLVE/CLOSE/REOPEN/TRANSFER/OVERDUE/AUTO_CLOSE */
    private String action;

    /** 定时任务为 NULL */
    private Long operatorId;

    /** CUSTOMER/AGENT/SUPERVISOR/ADMIN/SYSTEM */
    private String operatorRole;

    private String reason;

    private LocalDateTime createdAt;
}
