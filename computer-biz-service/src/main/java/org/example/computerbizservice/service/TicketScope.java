package org.example.computerbizservice.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import org.example.computerbizservice.entity.Ticket;
import org.example.computerbizservice.exception.TicketException;
import org.springframework.http.HttpStatus;

/**
 * 数据可见性：把「谁在看」翻译成 SQL 条件。
 *
 * <p>★ 这是唯一允许决定"能看哪些工单"的地方。列表、详情、统计都必须经过它，
 * 任何一个入口自己在 Controller 里写 if，早晚会漏一条 —— 漏一条就是数据泄露。
 *
 * <p>身份来源：一期先用请求头模拟（见 TicketController），接登录后换成 JWT 解析，
 * 这个类本身不用改。
 */
public record TicketScope(String role, Long userId, Long deptId) {

    public static final String CUSTOMER = "CUSTOMER";
    public static final String AGENT = "AGENT";
    public static final String SUPERVISOR = "SUPERVISOR";
    public static final String ADMIN = "ADMIN";

    /** 拼进查询条件：客户看自己的、客服看分配给自己的、主管看本部门、管理员全量 */
    public void apply(LambdaQueryWrapper<Ticket> wrapper) {
        switch (role) {
            case CUSTOMER -> wrapper.eq(Ticket::getCustomerId, userId);
            case AGENT -> wrapper.eq(Ticket::getAssigneeId, userId);
            case SUPERVISOR -> wrapper.eq(Ticket::getDeptId, deptId);
            case ADMIN -> {
                // 不加条件
            }
            default -> throw new TicketException(HttpStatus.FORBIDDEN, "未知角色：" + role);
        }
    }

    /**
     * 同 {@link #apply(LambdaQueryWrapper)}，但给聚合查询用（列名是字符串）。
     *
     * <p>★ 两处必须同时改：这里用列名、上面用方法引用，是 MyBatis-Plus 的两种写法，
     * 但可见性规则只有一套。改规则时搜 TicketScope 的两个 apply 一起改，
     * 否则会出现"列表看不到、统计却算进去"的数据泄露。
     */
    public void applyRaw(QueryWrapper<Ticket> wrapper) {
        switch (role) {
            case CUSTOMER -> wrapper.eq("customer_id", userId);
            case AGENT -> wrapper.eq("assignee_id", userId);
            case SUPERVISOR -> wrapper.eq("dept_id", deptId);
            case ADMIN -> {
                // 不加条件
            }
            default -> throw new TicketException(HttpStatus.FORBIDDEN, "未知角色：" + role);
        }
    }

    /** 单条记录是否可见。不可见时调用方一律回 404（不泄露"这条存在但你没权限"） */
    public boolean canSee(Ticket ticket) {
        return switch (role) {
            case CUSTOMER -> ticket.getCustomerId() != null && ticket.getCustomerId().equals(userId);
            case AGENT -> ticket.getAssigneeId() != null && ticket.getAssigneeId().equals(userId);
            case SUPERVISOR -> ticket.getDeptId() != null && ticket.getDeptId().equals(deptId);
            case ADMIN -> true;
            default -> false;
        };
    }

    public boolean isCustomer() {
        return CUSTOMER.equals(role);
    }

    public boolean isSupervisorOrAdmin() {
        return SUPERVISOR.equals(role) || ADMIN.equals(role);
    }
}
