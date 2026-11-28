package org.example.computerbizservice.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * agent 表：客服档案 + 实时负载。
 *
 * <p>★ currentLoad 是冗余字段，只允许 SQL 原子加减（{@code current_load = current_load + 1}），
 * 不要在 Java 里读出来 +1 再写回 —— 并发下会丢更新，和 ingest_task.poll_count 是同一个坑。
 */
@Data
@TableName("agent")
public class Agent {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 关联 user.id，一个账号一个客服档案 */
    private Long userId;

    private String displayName;

    private Long deptId;

    /** ONLINE / BUSY / OFFLINE；只有 ONLINE 参与自动分配 */
    private String status;

    /** 同时可处理的未结工单上限 */
    private Integer maxLoad;

    /** 未结工单数（冗余） */
    private Integer currentLoad;

    private LocalDateTime lastAssignedAt;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
