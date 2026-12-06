package org.example.computerbizservice.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.example.computerbizservice.common.enums.TicketPriority;
import org.example.computerbizservice.common.enums.TicketStatus;
import org.example.computerbizservice.dto.response.ticket.TicketEventResp;
import org.example.computerbizservice.dto.response.ticket.TicketMessageResp;
import org.example.computerbizservice.dto.response.ticket.TicketPageResp;
import org.example.computerbizservice.dto.response.ticket.TicketResp;
import org.example.computerbizservice.dto.response.ticket.TicketStatsResp;
import org.example.computerbizservice.entity.Ticket;
import org.example.computerbizservice.entity.TicketEvent;
import org.example.computerbizservice.entity.TicketMessage;
import org.example.computerbizservice.entity.TicketSuggestLog;
import org.example.computerbizservice.exception.TicketException;
import org.example.computerbizservice.mapper.TicketEventMapper;
import org.example.computerbizservice.mapper.TicketMapper;
import org.example.computerbizservice.mapper.TicketMessageMapper;
import org.example.computerbizservice.mapper.TicketSuggestLogMapper;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 工单的读侧：列表、时间线、统计。
 *
 * <p>★ 所有查询都必须先过 {@link TicketScope}：这是"客服只看自己的、主管看本部门"的唯一实现点。
 * 统计用的是聚合 SQL，走 {@code applyRaw}，规则和列表是同一套。
 */
@Service
@RequiredArgsConstructor
public class TicketQueryService {

    private final TicketMapper ticketMapper;
    private final TicketEventMapper eventMapper;
    private final TicketMessageMapper ticketMessageMapper;
    private final TicketSuggestLogMapper suggestLogMapper;
    private final org.example.computerbizservice.mapper.UserMapper userMapper;

    public TicketPageResp list(String status, String priority, String keyword,
                               int page, int size, TicketScope scope) {
        return list(status, null, priority, keyword, page, size, scope);
    }

    /**
     * 带多状态的列表。
     *
     * <p>为什么需要：客服的“待办”是 ASSIGNED + PROCESSING 两种状态，
     * 单值 status 表达不了；前端传 statuses=ASSIGNED&statuses=PROCESSING。
     */
    public TicketPageResp list(String status, List<String> statuses, String priority, String keyword,
                               int page, int size, TicketScope scope) {
        int safeSize = Math.min(Math.max(size, 1), 100);
        int safePage = Math.max(page, 1);

        LambdaQueryWrapper<Ticket> wrapper = Wrappers.lambdaQuery();
        scope.apply(wrapper);
        if (statuses != null && !statuses.isEmpty()) {
            wrapper.in(Ticket::getStatus, statuses.stream().map(st -> parseStatus(st)).toList());
        } else if (hasText(status)) {
            wrapper.eq(Ticket::getStatus, parseStatus(status));
        }
        if (hasText(priority)) {
            wrapper.eq(Ticket::getPriority, TicketPriority.parse(priority));
        }
        if (hasText(keyword)) {
            String kw = keyword.trim();
            wrapper.and(q -> q.like(Ticket::getTitle, kw).or().like(Ticket::getTicketNo, kw));
        }
        // 分页用「COUNT + LIMIT」两步，不引 mybatis-plus-jsqlparser：
        // 官方分页插件从 3.5.9 起被拆到独立 artifact（依赖 JSqlParser），
        // 这里只有一句 LIMIT，不值得为它多引一个 SQL 解析器。
        long total = ticketMapper.selectCount(wrapper);
        wrapper.orderByDesc(Ticket::getCreatedAt)
                .last("LIMIT " + safeSize + " OFFSET " + ((long) (safePage - 1) * safeSize));
        List<Ticket> records = ticketMapper.selectList(wrapper);

        // 处理人姓名：一页最多 100 条，一次批量查 user，避免 N+1
        java.util.Map<Long, String> names = new java.util.HashMap<>();
        List<Long> assigneeIds = records.stream().map(Ticket::getAssigneeId)
                .filter(java.util.Objects::nonNull).distinct().toList();
        if (!assigneeIds.isEmpty()) {
            userMapper.selectBatchIds(assigneeIds).forEach(u ->
                    names.put(u.getId(), u.getDisplayName() == null ? u.getUsername() : u.getDisplayName()));
        }

        TicketPageResp resp = new TicketPageResp();
        resp.setItems(records.stream().map(TicketResp::from).peek(r ->
                r.setAssigneeName(names.get(r.getAssigneeId()))).toList());
        resp.setTotal(total);
        resp.setPage(safePage);
        resp.setSize(safeSize);
        return resp;
    }

    /** 事件时间线。不可见一律 404，和详情保持一致 */
    public List<TicketEventResp> events(String ticketNo, TicketScope scope) {
        Ticket t = ticketMapper.selectOne(Wrappers.<Ticket>lambdaQuery()
                .eq(Ticket::getTicketNo, ticketNo));
        if (t == null || !scope.canSee(t)) {
            throw TicketException.notFound(ticketNo);
        }
        List<TicketEvent> events = eventMapper.selectList(Wrappers.<TicketEvent>lambdaQuery()
                .eq(TicketEvent::getTicketId, t.getId())
                .orderByAsc(TicketEvent::getId));
        return events.stream().map(TicketEventResp::from).toList();
    }

    /** 工单对话：按 id 升序（同一轮内两条消息时间可能相同，只有 id 可靠） */
    public List<TicketMessageResp> messages(String ticketNo, TicketScope scope) {
        Ticket t = ticketMapper.selectOne(Wrappers.<Ticket>lambdaQuery()
                .eq(Ticket::getTicketNo, ticketNo));
        if (t == null || !scope.canSee(t)) {
            throw TicketException.notFound(ticketNo);
        }
        List<TicketMessage> list = ticketMessageMapper.selectList(Wrappers.<TicketMessage>lambdaQuery()
                .eq(TicketMessage::getTicketId, t.getId())
                .orderByAsc(TicketMessage::getId));
        return list.stream().map(TicketMessageResp::from).toList();
    }

    /**
     * 运营概览。
     * <p>聚合在 SQL 里算（{@code TIMESTAMPDIFF} + {@code AVG}），不把全量工单拉到内存再统计 ——
     * 数据量一大就是 OOM。
     */
    public TicketStatsResp stats(TicketScope scope) {
        return stats(scope, null);
    }

    /** days 为 null 表示全部时间 */
    public TicketStatsResp stats(TicketScope scope, Integer days) {
        QueryWrapper<Ticket> qw = new QueryWrapper<>();
        if (days != null && days > 0) {
            qw.ge("created_at", java.time.LocalDateTime.now().minusDays(days));
        }
        qw.select(
                "COUNT(*) AS total",
                "SUM(status IN ('RESOLVED','CLOSED')) AS resolved",
                "SUM(status = 'CLOSED') AS closed",
                "SUM(overdue_flag = 1) AS overdue",
                "AVG(TIMESTAMPDIFF(MINUTE, created_at, first_response_at)) AS avg_first",
                "AVG(TIMESTAMPDIFF(MINUTE, created_at, resolved_at)) AS avg_resolve");
        scope.applyRaw(qw);

        Map<String, Object> row = ticketMapper.selectMaps(qw).stream().findFirst().orElse(Map.of());

        TicketStatsResp resp = new TicketStatsResp();
        resp.setTotal(longOf(row.get("total")));
        resp.setResolved(longOf(row.get("resolved")));
        resp.setClosed(longOf(row.get("closed")));
        resp.setOverdue(longOf(row.get("overdue")));
        resp.setAvgFirstResponseMinutes(doubleOf(row.get("avg_first")));
        resp.setAvgResolveMinutes(doubleOf(row.get("avg_resolve")));
        resp.setResolveRate(resp.getTotal() == 0 ? 0.0
                : Math.round(resp.getResolved() * 10000.0 / resp.getTotal()) / 10000.0);

        // AI 建议：先取可见工单 id，再统计（演示规模够用；
        // 数据量大时应改成 join + 权限视图，而不是 IN 一长串 id）
        LambdaQueryWrapper<Ticket> idWrapper = Wrappers.lambdaQuery();
        scope.apply(idWrapper);
        idWrapper.select(Ticket::getId).last("LIMIT 5000");
        List<Long> visibleIds = ticketMapper.selectObjs(idWrapper).stream()
                .map(o -> ((Number) o).longValue())
                .toList();

        long suggested = 0;
        long accepted = 0;
        if (!visibleIds.isEmpty()) {
            suggested = suggestLogMapper.selectCount(Wrappers.<TicketSuggestLog>lambdaQuery()
                    .in(TicketSuggestLog::getTicketId, visibleIds));
            accepted = suggestLogMapper.selectCount(Wrappers.<TicketSuggestLog>lambdaQuery()
                    .in(TicketSuggestLog::getTicketId, visibleIds)
                    .isNotNull(TicketSuggestLog::getAdoptedMessageId));
        }
        resp.setAiSuggested(suggested);
        resp.setAiAccepted(accepted);
        resp.setAiAcceptRate(suggested == 0 ? 0.0
                : Math.round(accepted * 10000.0 / suggested) / 10000.0);
        return resp;
    }

    // ------------------------------------------------------------------ 内部

    private static TicketStatus parseStatus(String raw) {
        try {
            return TicketStatus.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw TicketException.invalid("未知状态：" + raw);
        }
    }

    private static long longOf(Object v) {
        return v == null ? 0L : ((Number) v).longValue();
    }

    private static Double doubleOf(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof BigDecimal bd) {
            return bd.doubleValue();
        }
        return ((Number) v).doubleValue();
    }

    private static boolean hasText(String s) {
        return s != null && !s.isBlank();
    }
}
