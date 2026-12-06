package org.example.computerbizservice.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.computerbizservice.common.TicketStateMachine;
import org.example.computerbizservice.common.TicketStateMachine.Action;
import org.example.computerbizservice.common.enums.TicketPriority;
import org.example.computerbizservice.common.enums.TicketStatus;
import org.example.computerbizservice.config.TicketProperties;
import org.example.computerbizservice.dto.request.ticket.AssignTicketReq;
import org.example.computerbizservice.dto.request.ticket.CreateTicketReq;
import org.example.computerbizservice.dto.request.ticket.ReplyTicketReq;
import org.example.computerbizservice.dto.request.ticket.TicketActionReq;
import org.example.computerbizservice.dto.response.ticket.TicketMessageResp;
import org.example.computerbizservice.dto.response.ticket.TicketResp;
import org.example.computerbizservice.entity.Agent;
import org.example.computerbizservice.entity.Ticket;
import org.example.computerbizservice.entity.TicketEvent;
import org.example.computerbizservice.entity.TicketMessage;
import org.example.computerbizservice.entity.TicketSuggestLog;
import org.example.computerbizservice.exception.TicketException;
import org.example.computerbizservice.mapper.AgentMapper;
import org.example.computerbizservice.mapper.TicketEventMapper;
import org.example.computerbizservice.mapper.TicketMapper;
import org.example.computerbizservice.mapper.TicketMessageMapper;
import org.example.computerbizservice.mapper.TicketSuggestLogMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 工单状态流转。
 *
 * <p>★ 所有状态变更都用「带状态条件的更新 + 影响行数判定」，不用「先查再改」：
 * 两个人同时点「解决」时，只有一个人能拿到 1 行，另一个拿到 0 行 → 409。
 * 这和 {@code IngestRecordService} 里「终态只写一次」是同一个思路。
 *
 * <p>★ 每次变更都和事件流水写在同一个事务里，否则会出现「状态变了但没留痕」。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TicketService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final TicketMapper ticketMapper;
    private final AgentMapper agentMapper;
    private final TicketEventMapper eventMapper;
    private final TicketMessageMapper ticketMessageMapper;
    private final TicketSuggestLogMapper suggestLogMapper;
    private final KbCandidateService kbCandidateService;
    private final TicketProperties properties;

    // ------------------------------------------------------------------ 建单

    @Transactional
    public TicketResp create(CreateTicketReq req, TicketScope scope) {
        if (isBlank(req.getTitle()) || isBlank(req.getContent())) {
            throw TicketException.invalid("标题和描述不能为空");
        }
        // 幂等：同一个 clientToken 直接返回原单（连点两次不该出两张单）
        if (!isBlank(req.getClientToken())) {
            Ticket exist = ticketMapper.selectOne(Wrappers.<Ticket>lambdaQuery()
                    .eq(Ticket::getClientToken, req.getClientToken()));
            if (exist != null) {
                return TicketResp.from(exist);
            }
        }

        TicketPriority priority = TicketPriority.parse(req.getPriority());
        Ticket t = new Ticket();
        t.setTicketNo(nextTicketNo());
        t.setTitle(req.getTitle().trim());
        t.setContent(req.getContent());
        t.setCustomerId(scope.userId());
        t.setDeptId(scope.deptId() == null ? 1L : scope.deptId());
        t.setStatus(TicketStatus.NEW);
        t.setPriority(priority);
        t.setSource(isBlank(req.getSource()) ? "MANUAL" : req.getSource());
        t.setClientToken(req.getClientToken());
        t.setSlaDeadline(LocalDateTime.now().plus(dueOf(priority)));
        t.setOverdueFlag(0);
        t.setReopenCount(0);
        // 单号由 synchronized + MAX 生成，单实例内不冲突；多实例或极端并发下会撞唯一键。
        // 撞了就重新取号重试（最多 3 次）；如果是 clientToken 撞了，说明同一次提交已在别处成功，返回原单。
        for (int attempt = 0; ; attempt++) {
            try {
                ticketMapper.insert(t);
                break;
            } catch (DuplicateKeyException e) {
                if (!isBlank(req.getClientToken())) {
                    Ticket exist = ticketMapper.selectOne(Wrappers.<Ticket>lambdaQuery()
                            .eq(Ticket::getClientToken, req.getClientToken()));
                    if (exist != null) {
                        return TicketResp.from(exist);
                    }
                }
                if (attempt >= 2) {
                    throw new TicketException(HttpStatus.CONFLICT, "工单号冲突，请重试");
                }
                t.setTicketNo(nextTicketNo());
            }
        }

        recordEvent(t.getId(), null, TicketStatus.NEW, "CREATE", scope.userId(), scope.role(), null);
        tryAutoAssign(t);

        return TicketResp.from(ticketMapper.selectById(t.getId()));
    }

    // ------------------------------------------------------------------ 分配

    @Transactional
    public TicketResp assign(String ticketNo, AssignTicketReq req, TicketScope scope) {
        if (!scope.isSupervisorOrAdmin()) {
            throw TicketException.forbidden("只有主管或管理员可以改派");
        }
        if (req.getAssigneeId() == null) {
            throw TicketException.invalid("assigneeId 不能为空");
        }
        Ticket t = requireTicket(ticketNo);
        TicketStateMachine.check(t.getStatus(), Action.ASSIGN);

        Agent target = findByUserId(req.getAssigneeId());
        if (target == null || !"ONLINE".equals(target.getStatus())) {
            throw new TicketException(HttpStatus.CONFLICT, "目标客服不在线");
        }
        if (target.getCurrentLoad() >= target.getMaxLoad()) {
            throw new TicketException(HttpStatus.CONFLICT, "目标客服已满负载");
        }

        Long previous = t.getAssigneeId();
        int rows = ticketMapper.update(null, Wrappers.<Ticket>lambdaUpdate()
                .eq(Ticket::getId, t.getId())
                .ne(Ticket::getStatus, TicketStatus.CLOSED)
                .set(Ticket::getAssigneeId, req.getAssigneeId())
                .set(Ticket::getStatus, TicketStatus.ASSIGNED));
        if (rows == 0) {
            throw TicketException.conflict(ticketNo);
        }

        // 负载：原处理人 -1、新处理人 +1，各自 SQL 原子加减
        if (previous != null && !previous.equals(req.getAssigneeId())) {
            Agent old = findByUserId(previous);
            if (old != null) {
                agentMapper.addLoad(old.getId(), -1);
            }
        }
        agentMapper.addLoad(target.getId(), 1);

        recordEvent(t.getId(), t.getStatus(), TicketStatus.ASSIGNED, previous == null ? "ASSIGN" : "TRANSFER",
                scope.userId(), scope.role(), req.getReason());
        return TicketResp.from(ticketMapper.selectById(t.getId()));
    }

    // ------------------------------------------------------------------ 接单

    @Transactional
    public TicketResp accept(String ticketNo, TicketScope scope) {
        Ticket t = requireTicket(ticketNo);
        if (!scope.userId().equals(t.getAssigneeId())) {
            throw TicketException.forbidden("只能接自己名下的工单");
        }
        TicketStateMachine.check(t.getStatus(), Action.ACCEPT);
        int rows = ticketMapper.update(null, Wrappers.<Ticket>lambdaUpdate()
                .eq(Ticket::getId, t.getId())
                .eq(Ticket::getStatus, TicketStatus.ASSIGNED)
                .eq(Ticket::getAssigneeId, scope.userId())
                .set(Ticket::getStatus, TicketStatus.PROCESSING));
        if (rows == 0) {
            throw TicketException.conflict(ticketNo);
        }
        recordEvent(t.getId(), TicketStatus.ASSIGNED, TicketStatus.PROCESSING, "ACCEPT",
                scope.userId(), scope.role(), null);
        return TicketResp.from(ticketMapper.selectById(t.getId()));
    }

    // ------------------------------------------------------------------ 解决

    @Transactional
    public TicketResp resolve(String ticketNo, TicketActionReq req, TicketScope scope) {
        Ticket t = requireTicket(ticketNo);
        if (!scope.userId().equals(t.getAssigneeId())) {
            throw TicketException.forbidden("只能解决自己名下的工单");
        }
        TicketStateMachine.check(t.getStatus(), Action.RESOLVE);
        if (isBlank(req.getResolution()) || req.getResolution().trim().length() < 10) {
            throw TicketException.invalid("解决方案不少于 10 个字");
        }
        int rows = ticketMapper.update(null, Wrappers.<Ticket>lambdaUpdate()
                .eq(Ticket::getId, t.getId())
                .eq(Ticket::getStatus, TicketStatus.PROCESSING)
                .set(Ticket::getStatus, TicketStatus.RESOLVED)
                .set(Ticket::getResolution, req.getResolution().trim())
                .set(Ticket::getResolvedAt, LocalDateTime.now()));
        if (rows == 0) {
            throw TicketException.conflict(ticketNo);
        }
        Agent agent = findByUserId(scope.userId());
        if (agent != null) {
            agentMapper.addLoad(agent.getId(), -1);
        }
        recordEvent(t.getId(), TicketStatus.PROCESSING, TicketStatus.RESOLVED, "RESOLVE",
                scope.userId(), scope.role(), null);
        // 解决即沉淀：生成待审知识候选（同一事务；候选生成失败会让解决一起回滚，属于刻意选择）
        kbCandidateService.createFromTicket(ticketMapper.selectById(t.getId()));
        return TicketResp.from(ticketMapper.selectById(t.getId()));
    }

    // ------------------------------------------------------------------ 关闭

    @Transactional
    public TicketResp close(String ticketNo, TicketActionReq req, TicketScope scope) {
        Ticket t = requireTicket(ticketNo);
        TicketStateMachine.check(t.getStatus(), Action.CLOSE);
        boolean owner = scope.userId().equals(t.getCustomerId());
        boolean assignee = scope.userId().equals(t.getAssigneeId());
        if (!owner && !assignee && !scope.isSupervisorOrAdmin()) {
            throw TicketException.forbidden("无权关闭该工单");
        }
        int rows = ticketMapper.update(null, Wrappers.<Ticket>lambdaUpdate()
                .eq(Ticket::getId, t.getId())
                .eq(Ticket::getStatus, TicketStatus.RESOLVED)
                .set(Ticket::getStatus, TicketStatus.CLOSED)
                .set(Ticket::getClosedAt, LocalDateTime.now()));
        if (rows == 0) {
            throw TicketException.conflict(ticketNo);
        }
        recordEvent(t.getId(), TicketStatus.RESOLVED, TicketStatus.CLOSED, "CLOSE",
                scope.userId(), scope.role(), req == null ? null : req.getReason());
        return TicketResp.from(ticketMapper.selectById(t.getId()));
    }

    // ------------------------------------------------------------------ 回复

    /**
     * 回复工单。客服第一次回复时顺手把 {@code first_response_at} 补上，
     * 并把 ASSIGNED 推进到 PROCESSING —— 统计里的"平均首次响应"就靠这一列。
     */
    @Transactional
    public TicketMessageResp reply(String ticketNo, ReplyTicketReq req, TicketScope scope) {
        if (isBlank(req.getContent())) {
            throw TicketException.invalid("回复内容不能为空");
        }
        Ticket t = requireTicket(ticketNo);
        boolean owner = scope.userId().equals(t.getCustomerId());
        boolean assignee = scope.userId().equals(t.getAssigneeId());
        if (!owner && !assignee && !scope.isSupervisorOrAdmin()) {
            throw TicketException.forbidden("无权回复该工单");
        }
        TicketStateMachine.check(t.getStatus(), Action.REPLY);

        TicketMessage m = new TicketMessage();
        m.setTicketId(t.getId());
        m.setSenderRole(owner ? "CUSTOMER" : "AGENT");
        m.setSenderId(scope.userId());
        m.setContent(req.getContent().trim());
        m.setSource(isBlank(req.getSource()) ? "MANUAL" : req.getSource());
        if (req.getAiConfidence() != null) {
            m.setAiConfidence(BigDecimal.valueOf(req.getAiConfidence()));
        }
        ticketMessageMapper.insert(m);

        // 回读一次：createdAt 是数据库 DEFAULT 填的，不重查响应里会是 null
        TicketMessage saved = ticketMessageMapper.selectById(m.getId());

        // 客服采纳了 AI 建议：把最近一次未被采纳的建议标记上，采纳率才算得出来
        if ("AI_ACCEPTED".equals(m.getSource())) {
            markLatestSuggestAdopted(t.getId(), saved.getId());
        }

        // 客服首次回复：只写一次（WHERE first_response_at IS NULL），并发下不会互相覆盖
        if (assignee) {
            ticketMapper.update(null, Wrappers.<Ticket>lambdaUpdate()
                    .eq(Ticket::getId, t.getId())
                    .isNull(Ticket::getFirstResponseAt)
                    .set(Ticket::getFirstResponseAt, LocalDateTime.now()));

            // 已分配但没点"接单"就直接回复，也算开始处理
            if (t.getStatus() == TicketStatus.ASSIGNED) {
                ticketMapper.update(null, Wrappers.<Ticket>lambdaUpdate()
                        .eq(Ticket::getId, t.getId())
                        .eq(Ticket::getStatus, TicketStatus.ASSIGNED)
                        .set(Ticket::getStatus, TicketStatus.PROCESSING));
            }
        }

        TicketStatus now = ticketMapper.selectById(t.getId()).getStatus();
        recordEvent(t.getId(), t.getStatus(), now, "REPLY", scope.userId(), scope.role(), null);
        return TicketMessageResp.from(saved);
    }

    // ------------------------------------------------------------------ 转交

    /** 转交：把工单从一个人换到另一个人，状态不变（PROCESSING 仍是 PROCESSING） */
    @Transactional
    public TicketResp transfer(String ticketNo, AssignTicketReq req, TicketScope scope) {
        Ticket t = requireTicket(ticketNo);
        boolean assignee = scope.userId().equals(t.getAssigneeId());
        if (!assignee && !scope.isSupervisorOrAdmin()) {
            throw TicketException.forbidden("只有处理人或主管可以转交");
        }
        if (req.getAssigneeId() == null) {
            throw TicketException.invalid("assigneeId 不能为空");
        }
        TicketStateMachine.check(t.getStatus(), Action.TRANSFER);
        if (req.getAssigneeId().equals(t.getAssigneeId())) {
            throw TicketException.invalid("不能转交给自己");
        }

        Agent target = findByUserId(req.getAssigneeId());
        if (target == null || !"ONLINE".equals(target.getStatus())) {
            throw new TicketException(HttpStatus.CONFLICT, "目标客服不在线");
        }
        if (target.getCurrentLoad() >= target.getMaxLoad()) {
            throw new TicketException(HttpStatus.CONFLICT, "目标客服已满负载");
        }

        int rows = ticketMapper.update(null, Wrappers.<Ticket>lambdaUpdate()
                .eq(Ticket::getId, t.getId())
                .eq(Ticket::getAssigneeId, t.getAssigneeId())
                .in(Ticket::getStatus, TicketStatus.ASSIGNED, TicketStatus.PROCESSING)
                .set(Ticket::getAssigneeId, req.getAssigneeId()));
        if (rows == 0) {
            throw TicketException.conflict(ticketNo);
        }

        Agent old = findByUserId(t.getAssigneeId());
        if (old != null) {
            agentMapper.addLoad(old.getId(), -1);
        }
        agentMapper.addLoad(target.getId(), 1);

        recordEvent(t.getId(), t.getStatus(), t.getStatus(), "TRANSFER",
                scope.userId(), scope.role(), req.getReason());
        return TicketResp.from(ticketMapper.selectById(t.getId()));
    }

    // ------------------------------------------------------------------ 重开

    /** 重开：客户在关闭后 7 天内、且没超过重开次数上限，回到 PROCESSING，原处理人不变 */
    @Transactional
    public TicketResp reopen(String ticketNo, TicketActionReq req, TicketScope scope) {
        Ticket t = requireTicket(ticketNo);
        if (!scope.userId().equals(t.getCustomerId())) {
            throw TicketException.forbidden("只有提问人可以重开");
        }
        TicketStateMachine.check(t.getStatus(), Action.REOPEN);
        if (t.getClosedAt() != null
                && t.getClosedAt().plus(properties.getReopenWindow()).isBefore(LocalDateTime.now())) {
            throw TicketException.invalid("已超过重开期限");
        }
        if (t.getReopenCount() != null && t.getReopenCount() >= properties.getReopenLimit()) {
            throw TicketException.invalid("重开次数已达上限");
        }

        int rows = ticketMapper.update(null, Wrappers.<Ticket>lambdaUpdate()
                .eq(Ticket::getId, t.getId())
                .eq(Ticket::getStatus, TicketStatus.CLOSED)
                .set(Ticket::getStatus, TicketStatus.PROCESSING)
                .set(Ticket::getClosedAt, null)
                .setSql("reopen_count = reopen_count + 1"));
        if (rows == 0) {
            throw TicketException.conflict(ticketNo);
        }
        Agent agent = findByUserId(t.getAssigneeId());
        if (agent != null) {
            agentMapper.addLoad(agent.getId(), 1);
        }
        recordEvent(t.getId(), TicketStatus.CLOSED, TicketStatus.PROCESSING, "REOPEN",
                scope.userId(), scope.role(), req == null ? null : req.getReason());
        return TicketResp.from(ticketMapper.selectById(t.getId()));
    }

    // ------------------------------------------------------------------ 取消

    /** 取消：建单后、接单前可以撤，记原因，取消也走 CLOSED 终态 */
    @Transactional
    public TicketResp cancel(String ticketNo, TicketActionReq req, TicketScope scope) {
        Ticket t = requireTicket(ticketNo);
        boolean owner = scope.userId().equals(t.getCustomerId());
        if (!owner && !scope.isSupervisorOrAdmin()) {
            throw TicketException.forbidden("无权取消该工单");
        }
        TicketStateMachine.check(t.getStatus(), Action.CANCEL);
        if (req == null || isBlank(req.getReason())) {
            throw TicketException.invalid("取消必须写原因");
        }

        int rows = ticketMapper.update(null, Wrappers.<Ticket>lambdaUpdate()
                .eq(Ticket::getId, t.getId())
                .in(Ticket::getStatus, TicketStatus.NEW, TicketStatus.ASSIGNED)
                .set(Ticket::getStatus, TicketStatus.CLOSED)
                .set(Ticket::getClosedAt, LocalDateTime.now())
                .set(Ticket::getResolution, req.getReason().trim()));
        if (rows == 0) {
            throw TicketException.conflict(ticketNo);
        }
        if (t.getAssigneeId() != null) {
            Agent agent = findByUserId(t.getAssigneeId());
            if (agent != null) {
                agentMapper.addLoad(agent.getId(), -1);
            }
        }
        recordEvent(t.getId(), t.getStatus(), TicketStatus.CLOSED, "CANCEL",
                scope.userId(), scope.role(), req.getReason());
        return TicketResp.from(ticketMapper.selectById(t.getId()));
    }

    // ------------------------------------------------------------------ 系统动作

    /**
     * 标记超时。给定时任务用，不做用户权限判断（它没有"操作人"）。
     *
     * <p>抽到这里是为了守住"所有状态/标记变更都经过 TicketService"这条线 ——
     * 之前 SlaScanJob 直接调 Mapper，破了这个例。
     *
     * @return 是否本次真的标记了（false = 已经被别的实例标过）
     */
    @Transactional
    public boolean markOverdue(Long ticketId) {
        int rows = ticketMapper.update(null, Wrappers.<Ticket>lambdaUpdate()
                .eq(Ticket::getId, ticketId)
                .eq(Ticket::getOverdueFlag, 0)
                .set(Ticket::getOverdueFlag, 1));
        if (rows == 0) {
            return false;
        }
        Ticket t = ticketMapper.selectById(ticketId);
        recordEvent(ticketId, t.getStatus(), t.getStatus(), "OVERDUE", null, "SYSTEM",
                "超过 SLA：" + t.getSlaDeadline());
        return true;
    }

    // ------------------------------------------------------------------ 查询

    public TicketResp detail(String ticketNo, TicketScope scope) {
        Ticket t = requireTicket(ticketNo);
        if (!scope.canSee(t)) {
            // 不可见一律 404：不泄露"这条存在但你没权限"
            throw TicketException.notFound(ticketNo);
        }
        return TicketResp.from(t);
    }

    // ------------------------------------------------------------------ 内部

    private Ticket requireTicket(String ticketNo) {
        Ticket t = ticketMapper.selectOne(Wrappers.<Ticket>lambdaQuery()
                .eq(Ticket::getTicketNo, ticketNo));
        if (t == null) {
            throw TicketException.notFound(ticketNo);
        }
        return t;
    }

    /** 自动分配：本部门、在线、未满负载，优先负载低的，其次最久没被分到的 */
    private void tryAutoAssign(Ticket t) {
        Agent agent = agentMapper.selectOne(Wrappers.<Agent>lambdaQuery()
                .eq(Agent::getDeptId, t.getDeptId())
                .eq(Agent::getStatus, "ONLINE")
                .apply("current_load < max_load")
                .orderByAsc(Agent::getCurrentLoad)
                .orderByAsc(Agent::getLastAssignedAt)
                .last("LIMIT 1"));
        if (agent == null) {
            log.info("建单 {} 没有可用客服，留在 NEW", t.getTicketNo());
            return;
        }
        int rows = ticketMapper.update(null, Wrappers.<Ticket>lambdaUpdate()
                .eq(Ticket::getId, t.getId())
                .eq(Ticket::getStatus, TicketStatus.NEW)
                .set(Ticket::getAssigneeId, agent.getUserId())
                .set(Ticket::getStatus, TicketStatus.ASSIGNED));
        if (rows == 0) {
            return;
        }
        agentMapper.addLoad(agent.getId(), 1);
        recordEvent(t.getId(), TicketStatus.NEW, TicketStatus.ASSIGNED, "ASSIGN", null, "SYSTEM", "自动分配");
    }

    private void markLatestSuggestAdopted(Long ticketId, Long messageId) {
        try {
            TicketSuggestLog latest = suggestLogMapper.selectOne(Wrappers.<TicketSuggestLog>lambdaQuery()
                    .eq(TicketSuggestLog::getTicketId, ticketId)
                    .isNull(TicketSuggestLog::getAdoptedMessageId)
                    .orderByDesc(TicketSuggestLog::getId)
                    .last("LIMIT 1"));
            if (latest == null) {
                return;
            }
            suggestLogMapper.update(null, Wrappers.<TicketSuggestLog>lambdaUpdate()
                    .eq(TicketSuggestLog::getId, latest.getId())
                    .isNull(TicketSuggestLog::getAdoptedMessageId)
                    .set(TicketSuggestLog::getAdoptedMessageId, messageId)
                    .set(TicketSuggestLog::getAdoptedAt, LocalDateTime.now()));
        } catch (Exception e) {
            log.warn("AI 建议采纳回填失败（不影响回复） ticketId={}", ticketId, e);
        }
    }

    private void recordEvent(Long ticketId, TicketStatus from, TicketStatus to, String action,
                             Long operatorId, String operatorRole, String reason) {
        TicketEvent e = new TicketEvent();
        e.setTicketId(ticketId);
        e.setFromStatus(from == null ? null : from.getCode());
        e.setToStatus(to.getCode());
        e.setAction(action);
        e.setOperatorId(operatorId);
        e.setOperatorRole(operatorRole);
        e.setReason(truncate(reason, 255));
        eventMapper.insert(e);
    }

    private java.time.Duration dueOf(TicketPriority priority) {
        TicketProperties.Sla sla = properties.getSla();
        return switch (priority) {
            case P1 -> sla.getP1();
            case P2 -> sla.getP2();
            case P3 -> sla.getP3();
        };
    }

    /**
     * 单号：TK + yyyyMMdd + 4 位序号。
     *
     * <p>synchronized 只在单实例内有效；多实例请改成号段表或 Redis 自增。
     * 这里选择"先简单、并写清边界"，而不是假装它能水平扩展。
     */
    private synchronized String nextTicketNo() {
        String prefix = "TK" + LocalDate.now().format(DAY);
        String max = ticketMapper.maxTicketNo(prefix);
        int seq = 1;
        if (max != null && max.length() == prefix.length() + 4) {
            seq = Integer.parseInt(max.substring(prefix.length())) + 1;
        }
        return prefix + String.format("%04d", seq);
    }

    private Agent findByUserId(Long userId) {
        return agentMapper.selectOne(Wrappers.<Agent>lambdaQuery().eq(Agent::getUserId, userId));
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() <= max ? s : s.substring(0, max);
    }
}
