package org.example.computerbizservice.job;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.computerbizservice.common.enums.TicketStatus;
import org.example.computerbizservice.entity.Ticket;
import org.example.computerbizservice.entity.TicketEvent;
import org.example.computerbizservice.mapper.TicketEventMapper;
import org.example.computerbizservice.mapper.TicketMapper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * SLA 超时扫描：每分钟找出「还在处理、已过截止时间、还没标记过」的工单。
 *
 * <p>★ 幂等靠条件更新：{@code WHERE overdue_flag = 0}，抢到 1 行才写事件。
 * 扫描任务多跑几次、或将来多实例同时扫，都不会重复记事件。
 *
 * <p>批量上限 200：一次扫太多会长时间占着连接；剩下的下一分钟继续。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SlaScanJob {

    private static final int BATCH = 200;

    private final TicketMapper ticketMapper;
    private final TicketEventMapper eventMapper;

    @Scheduled(fixedDelayString = "${ticket.sla-scan-interval:60000}")
    @Transactional
    public void scan() {
        List<Ticket> overdue = ticketMapper.selectList(Wrappers.<Ticket>lambdaQuery()
                .in(Ticket::getStatus, TicketStatus.NEW, TicketStatus.ASSIGNED, TicketStatus.PROCESSING)
                .eq(Ticket::getOverdueFlag, 0)
                .lt(Ticket::getSlaDeadline, LocalDateTime.now())
                .orderByAsc(Ticket::getSlaDeadline)
                .last("LIMIT " + BATCH));

        if (overdue.isEmpty()) {
            return;
        }

        int marked = 0;
        for (Ticket t : overdue) {
            int rows = ticketMapper.update(null, Wrappers.<Ticket>lambdaUpdate()
                    .eq(Ticket::getId, t.getId())
                    .eq(Ticket::getOverdueFlag, 0)
                    .set(Ticket::getOverdueFlag, 1));
            if (rows == 0) {
                continue; // 别人先标了，不重复记事件
            }
            TicketEvent e = new TicketEvent();
            e.setTicketId(t.getId());
            e.setFromStatus(t.getStatus().getCode());
            e.setToStatus(t.getStatus().getCode());
            e.setAction("OVERDUE");
            e.setOperatorRole("SYSTEM");
            e.setReason("超过 SLA：" + t.getSlaDeadline());
            eventMapper.insert(e);
            marked++;
        }
        log.info("SLA 扫描：待处理 {} 条，本次标记超时 {} 条", overdue.size(), marked);
    }
}
