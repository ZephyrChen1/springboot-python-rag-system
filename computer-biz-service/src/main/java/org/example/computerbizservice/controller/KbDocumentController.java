package org.example.computerbizservice.controller;

import lombok.RequiredArgsConstructor;
import org.example.computerbizservice.auth.RoleGuard;
import org.example.computerbizservice.entity.KbDocument;
import org.example.computerbizservice.service.KbDocumentService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** 知识文档：列表 + 下架。上传在 /api/rag/documents。 */
@RestController
@RequestMapping("/api/kb/documents")
@RequiredArgsConstructor
public class KbDocumentController {

    private final KbDocumentService documentService;

    @GetMapping
    public List<KbDocument> list(@RequestParam(required = false) String status) {
        RoleGuard.requireUploader();
        return documentService.list(status);
    }

    @PostMapping("/{id}/offline")
    public void offline(@PathVariable Long id) {
        RoleGuard.requireUploader();
        documentService.offline(id);
    }
}
