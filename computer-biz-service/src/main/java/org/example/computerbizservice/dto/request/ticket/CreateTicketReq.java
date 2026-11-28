package org.example.computerbizservice.dto.request.ticket;

import lombok.Data;

/** 建单请求。clientToken 由前端生成（UUID），用于幂等：连点两次只出一单。 */
@Data
public class CreateTicketReq {

    private String title;

    /** 客户原始描述：不可信输入 */
    private String content;

    /** P1/P2/P3，不认识按 P3 */
    private String priority;

    /** MANUAL / AI_CHAT，默认 MANUAL */
    private String source;

    /** 幂等键，可空；为空时不做幂等保护 */
    private String clientToken;
}
