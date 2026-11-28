package org.example.computerbizservice.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import org.example.computerbizservice.common.enums.TicketPriority;
import org.example.computerbizservice.common.enums.TicketStatus;

import java.time.LocalDateTime;

/**
 * ticket 表：一行一单，状态随流程就地更新。
 *
 * <p>历史不在这张表里：每次状态变更都会往 {@link TicketEvent} 追加一行，
 * 这张表只保留"当前是什么状态"。想回答"谁在什么时候改的"，查事件表。
 */
@Data
@TableName("ticket")
public class Ticket {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 对外单号 TK+日期+序号，唯一 */
    private String ticketNo;

    private String title;

    /** 客户原始描述：不可信输入，渲染前转义，拼提示词时按数据包裹 */
    private String content;

    private Long customerId;

    /** 当前处理人；NULL = 未分配 */
    private Long assigneeId;

    private Long deptId;

    private TicketStatus status;

    private TicketPriority priority;

    /** MANUAL / AI_CHAT / EMAIL */
    private String source;

    /** 建单幂等键（前端 UUID）。唯一索引保证连点两次只出一单 */
    private String clientToken;

    private LocalDateTime slaDeadline;

    /** 0=未超时 1=已超时 */
    private Integer overdueFlag;

    private LocalDateTime firstResponseAt;

    private LocalDateTime resolvedAt;

    private LocalDateTime closedAt;

    /** 解决方案，标记解决时必填 */
    private String resolution;

    private Integer reopenCount;

    private Integer version;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
