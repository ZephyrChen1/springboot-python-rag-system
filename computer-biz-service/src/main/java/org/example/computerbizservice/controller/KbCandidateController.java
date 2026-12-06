package org.example.computerbizservice.controller;

import lombok.RequiredArgsConstructor;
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
    public List<KbCandidate> list(@RequestParam(required = false) String status,
                                  @RequestHeader(value = "X-User-Id", defaultValue = "1") Long userId,
                                  @RequestHeader(value = "X-Role", defaultValue = "ADMIN") String role,
                                  @RequestHeader(value = "X-Dept-Id", defaultValue = "1") Long deptId) {
        requireReviewer(role);
        return candidateService.list(status);
    }

    @PostMapping("/{id}/review")
    public KbCandidate review(@PathVariable Long id,
                              @RequestBody Map<String, Object> body,
                              @RequestHeader(value = "X-User-Id", defaultValue = "1") Long userId,
                              @RequestHeader(value = "X-Role", defaultValue = "ADMIN") String role,
                              @RequestHeader(value = "X-Dept-Id", defaultValue = "1") Long deptId) {
        requireReviewer(role);
        boolean approve = Boolean.TRUE.equals(body.get("approve"));
        String reason = body.get("reason") == null ? null : String.valueOf(body.get("reason"));
        return candidateService.review(id, approve, reason, userId);
    }

    private void requireReviewer(String role) {
        String normalized = role == null ? "" : role.trim().toUpperCase();
        if (!new TicketScope(normalized, 0L, 1L).isSupervisorOrAdmin()) {
            throw TicketException.forbidden("只有主管或管理员可以审核知识候选");
        }
    }
}
