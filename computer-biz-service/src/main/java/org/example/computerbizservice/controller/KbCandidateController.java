package org.example.computerbizservice.controller;

import lombok.RequiredArgsConstructor;
import org.example.computerbizservice.auth.RoleGuard;
import org.example.computerbizservice.entity.KbCandidate;
import org.example.computerbizservice.exception.TicketException;
import org.example.computerbizservice.service.KbCandidateService;
import org.example.computerbizservice.service.TicketScope;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 知识候选：主管/管理员审核。审核通过会真的入库，不是只改状态。 */
@RestController
@RequestMapping("/api/kb/candidates")
@RequiredArgsConstructor
public class KbCandidateController {

    private final KbCandidateService candidateService;

    @GetMapping
    public List<KbCandidate> list(@RequestParam(required = false) String status) {
        requireReviewer(RoleGuard.currentRole());
        return candidateService.list(status);
    }

    /** 我提交的资料及审核结果（含驳回原因） */
    @GetMapping("/mine")
    public List<KbCandidate> mine() {
        return candidateService.mySubmissions(requireUserId());
    }

    /** 提交资料：任何登录用户都能提，但只能变成待审候选 */
    @PostMapping
    public KbCandidate submit(@RequestBody Map<String, Object> body) {
        String title = body.get("title") == null ? null : String.valueOf(body.get("title"));
        String content = body.get("content") == null ? null : String.valueOf(body.get("content"));
        return candidateService.submit(title, content, requireUserId());
    }

    @PostMapping("/{id}/review")
    public KbCandidate review(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        requireReviewer(RoleGuard.currentRole());
        boolean approve = Boolean.TRUE.equals(body.get("approve"));
        String reason = body.get("reason") == null ? null : String.valueOf(body.get("reason"));
        return candidateService.review(id, approve, reason, requireUserId());
    }

    /** 身份来自 token；拿不到直接 401，绝不回退成某个默认用户 */
    private Long requireUserId() {
        Long uid = RoleGuard.currentUserId();
        if (uid == null) {
            throw new TicketException(HttpStatus.UNAUTHORIZED, "未登录");
        }
        return uid;
    }

    private void requireReviewer(String role) {
        String normalized = role == null ? "" : role.trim().toUpperCase();
        if (!new TicketScope(normalized, 0L, 1L).isSupervisorOrAdmin()) {
            throw TicketException.forbidden("只有主管或管理员可以审核知识候选");
        }
    }
}
