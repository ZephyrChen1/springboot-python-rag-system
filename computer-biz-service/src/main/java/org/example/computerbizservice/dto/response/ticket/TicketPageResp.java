package org.example.computerbizservice.dto.response.ticket;

import lombok.Data;

import java.util.List;

/** 分页响应：total 由分页插件统计（见 MybatisPlusConfig） */
@Data
public class TicketPageResp {

    private List<TicketResp> items;
    private long total;
    private long page;
    private long size;
}
