package org.example.computerbizservice.controller;

import lombok.RequiredArgsConstructor;
import org.example.computerbizservice.dto.response.ticket.TicketStatsResp;
import org.example.computerbizservice.service.TicketQueryService;
import org.example.computerbizservice.service.TicketScope;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 运营统计：主管/管理员看板。数据范围同样走 TicketScope（主管只看本部门）。 */
@RestController
@RequestMapping("/api/stats")
@RequiredArgsConstructor
public class TicketStatsController {

    private final TicketQueryService ticketQueryService;

    @GetMapping("/overview")
    public TicketStatsResp overview(@RequestParam(required = false) Integer days,@RequestHeader(value = "X-User-Id", defaultValue = "2") Long userId,
                                    @RequestHeader(value = "X-Role", defaultValue = "CUSTOMER") String role,
                                    @RequestHeader(value = "X-Dept-Id", defaultValue = "1") Long deptId) {
        return ticketQueryService.stats(new TicketScope(
                role == null ? TicketScope.CUSTOMER : role.trim().toUpperCase(),
                userId,
                deptId == null ? 1L : deptId));
    }
}
