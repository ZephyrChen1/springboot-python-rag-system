package org.example.computerbizservice.dto.request.ticket;

import lombok.Data;

/** 解决 / 关闭 / 取消共用一个请求体：都要一句说明 */
@Data
public class TicketActionReq {

    /** 解决方案（resolve 必填，≥10 字）；关闭或取消时作为原因 */
    private String resolution;

    private String reason;
}
