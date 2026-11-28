package org.example.computerbizservice.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * 工单业务异常：带 HTTP 状态码，交给 {@link GlobalExceptionHandler} 统一转成 {"detail": "..."}。
 *
 * <p>约定（与 docs/ticket-platform/04-接口清单.md 一致）：
 * <ul>
 *   <li>找不到 / 不在可见范围 → 404，两者返回同一个文案，不泄露"存在但没权限"</li>
 *   <li>并发导致状态已变 → 409</li>
 *   <li>当前状态不允许该动作 → 422</li>
 * </ul>
 */
@Getter
public class TicketException extends RuntimeException {

    private final HttpStatus status;

    public TicketException(HttpStatus status, String detail) {
        super(detail);
        this.status = status;
    }

    public static TicketException notFound(String ticketNo) {
        return new TicketException(HttpStatus.NOT_FOUND, "工单不存在：" + ticketNo);
    }

    public static TicketException conflict(String ticketNo) {
        return new TicketException(HttpStatus.CONFLICT, "工单状态已变更，请刷新后重试：" + ticketNo);
    }

    public static TicketException invalid(String detail) {
        return new TicketException(HttpStatus.UNPROCESSABLE_ENTITY, detail);
    }

    public static TicketException forbidden(String detail) {
        return new TicketException(HttpStatus.FORBIDDEN, detail);
    }
}
