package org.example.computerbizservice.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 知识候选：工单解决后生成，审核通过才变成 kb_document。 */
@Data
@TableName("kb_candidate")
public class KbCandidate {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 来源工单；人工提交时为 null */
    private Long ticketId;

    /** TICKET=工单沉淀 / USER_SUBMIT=用户提交 */
    private String source;

    /** 提交人（人工提交时） */
    private Long submitterId;

    private String title;

    private String content;

    /** PENDING / APPROVED / REJECTED */
    private String status;

    private Long reviewerId;

    private String rejectReason;

    /** 通过后关联的 kb_document.doc_id */
    private String docId;

    private LocalDateTime createdAt;

    private LocalDateTime reviewedAt;
}
