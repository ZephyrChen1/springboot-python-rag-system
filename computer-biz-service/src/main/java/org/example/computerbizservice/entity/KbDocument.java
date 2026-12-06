package org.example.computerbizservice.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 知识文档的业务登记：只存归属与发布态，正文在 LightRAG。 */
@Data
@TableName("kb_document")
public class KbDocument {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 上游文档标识；目前存的是入库 job_id，等能映射 doc_status 再换 */
    private String docId;

    private String title;

    private Long deptId;

    private Long ownerId;

    /** DRAFT / PUBLISHED / OFFLINE */
    private String status;

    private String source;

    private Long sourceTicketId;

    private String contentMd5;

    private Integer charCount;

    private LocalDateTime publishedAt;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
