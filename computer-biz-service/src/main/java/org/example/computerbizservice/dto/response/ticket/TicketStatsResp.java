package org.example.computerbizservice.dto.response.ticket;

import lombok.Data;

/** 运营概览：主管看板用。所有平均值单位是分钟，方便前端直接展示。 */
@Data
public class TicketStatsResp {

    /** 当前可见范围内的工单总数 */
    private long total;

    /** 已解决（RESOLVED + CLOSED） */
    private long resolved;

    /** 已关闭 */
    private long closed;

    /** 解决率 = resolved / total */
    private double resolveRate;

    /** 超时（overdue_flag = 1） */
    private long overdue;

    /** 平均首次响应时长（分钟），无数据时为 null */
    private Double avgFirstResponseMinutes;

    /** 平均解决时长（分钟），无数据时为 null */
    private Double avgResolveMinutes;

    /** AI 建议请求次数（采纳率的分母） */
    private long aiSuggested;

    /** 采纳次数（客服点「采纳到回复」并发送） */
    private long aiAccepted;

    /** 采纳率 = aiAccepted / aiSuggested */
    private double aiAcceptRate;
}
