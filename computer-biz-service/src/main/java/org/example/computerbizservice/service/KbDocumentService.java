package org.example.computerbizservice.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.computerbizservice.auth.RoleGuard;
import org.example.computerbizservice.entity.KbDocument;
import org.example.computerbizservice.mapper.KbDocumentMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 知识文档的登记与下架。
 *
 * <p>为什么需要：直传的文档以前只进了 LightRAG，MySQL 里没有任何记录 ——
 * 谁传的、什么时候传的、现在还在不在，都查不到。这里补登记（元数据），正文仍在 LightRAG。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KbDocumentService {

    private final KbDocumentMapper documentMapper;

    /** 上传成功后登记一行；失败不影响上传本身（旁路） */
    public void registerUpload(String jobId, String filename) {
        try {
            KbDocument d = new KbDocument();
            d.setDocId(jobId);
            d.setTitle(filename);
            d.setDeptId(1L);
            d.setOwnerId(RoleGuard.currentUserId());
            d.setStatus("PUBLISHED");
            d.setSource("UPLOAD");
            d.setPublishedAt(LocalDateTime.now());
            documentMapper.insert(d);
        } catch (Exception e) {
            log.warn("登记上传文档失败 job={}（不影响入库）", jobId, e);
        }
    }

    public List<KbDocument> list(String status) {
        return documentMapper.selectList(Wrappers.<KbDocument>lambdaQuery()
                .eq(status != null && !status.isBlank(), KbDocument::getStatus, status)
                .orderByDesc(KbDocument::getId)
                .last("LIMIT 200"));
    }

    @Transactional
    public void offline(Long id) {
        int rows = documentMapper.update(null, Wrappers.<KbDocument>lambdaUpdate()
                .eq(KbDocument::getId, id)
                .eq(KbDocument::getStatus, "PUBLISHED")
                .set(KbDocument::getStatus, "OFFLINE")
                .set(KbDocument::getUpdatedAt, LocalDateTime.now()));
        if (rows == 0) {
            throw org.example.computerbizservice.exception.TicketException.invalid("文档不存在或已下架");
        }
    }
}
