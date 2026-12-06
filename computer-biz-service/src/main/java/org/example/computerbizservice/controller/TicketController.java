package org.example.computerbizservice.controller;

import lombok.RequiredArgsConstructor;
import org.example.computerbizservice.auth.AuthFilter;
import org.example.computerbizservice.dto.request.ticket.AssignTicketReq;
import org.example.computerbizservice.dto.request.ticket.CreateTicketReq;
import org.example.computerbizservice.dto.request.ticket.ReplyTicketReq;
import org.example.computerbizservice.dto.request.ticket.TicketActionReq;
import org.example.computerbizservice.dto.response.ticket.TicketEventResp;
import org.example.computerbizservice.dto.response.ticket.TicketMessageResp;
import org.example.computerbizservice.dto.response.ticket.TicketPageResp;
import org.example.computerbizservice.dto.response.ticket.TicketResp;
import org.example.computerbizservice.service.TicketQueryService;
import org.example.computerbizservice.service.TicketScope;
import org.example.computerbizservice.service.TicketService;
import org.example.computerbizservice.service.TicketSuggestService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

import java.util.List;

/**
 * 工单接口。
 *
 * <p>★ 身份一期先用请求头模拟：{@code X-User-Id} / {@code X-Role} / {@code X-Dept-Id}。
 * 接登录后换成 JWT 解析，只改这个类里的 {@link #scope} 方法，Service 一行不用动。
 * <b>不要把角色判断写进 Service 之外的地方</b>——否则越权检查会散落各处。
 */
@RestController
@RequestMapping("/api/tickets")
@RequiredArgsConstructor
public class TicketController {

    private final TicketService ticketService;
    private final TicketQueryService ticketQueryService;
    private final TicketSuggestService ticketSuggestService;

    /**
     * AI 建议答案（SSE）。
     *
     * <pre>
     * event: meta   data: {"ticketNo":"...","note":"..."}
     * event: delta  data: {"text":"..."}
     * event: done   data: {"finished":true}
     * event: error  data: {"detail":"..."}
     * </pre>
     */
    @PostMapping(value = "/{ticketNo}/suggest", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> suggest(@PathVariable String ticketNo,
                                                 @RequestHeader(value = "X-User-Id", defaultValue = "2") Long userId,
                                                 @RequestHeader(value = "X-Role", defaultValue = "CUSTOMER") String role,
                                                 @RequestHeader(value = "X-Dept-Id", defaultValue = "1") Long deptId) {
        return ticketSuggestService.suggest(ticketNo, scope(userId, role, deptId));
    }

    /**
     * 列表：可见范围由后端 scope 决定（客户看自己的、客服看分配给自己的、主管看本部门），
     * 前端<b>不传</b> assigneeId —— 传了也不生效，这是防越权的关键。
     */
    @GetMapping
    public TicketPageResp list(@RequestParam(required = false) String status,
                               @RequestParam(required = false) List<String> statuses,
                               @RequestParam(required = false) String priority,
                               @RequestParam(required = false) String keyword,
                               @RequestParam(defaultValue = "1") int page,
                               @RequestParam(defaultValue = "20") int size,
                               @RequestHeader(value = "X-User-Id", defaultValue = "2") Long userId,
                               @RequestHeader(value = "X-Role", defaultValue = "CUSTOMER") String role,
                               @RequestHeader(value = "X-Dept-Id", defaultValue = "1") Long deptId) {
        return ticketQueryService.list(status, statuses, priority, keyword, page, size,
                scope(userId, role, deptId));
    }

    /** 回复：客户本人或处理人。客服首答会回填 first_response_at */
    @PostMapping("/{ticketNo}/messages")
    @ResponseStatus(HttpStatus.CREATED)
    public TicketMessageResp reply(@PathVariable String ticketNo,
                                   @RequestBody ReplyTicketReq req,
                                   @RequestHeader(value = "X-User-Id", defaultValue = "2") Long userId,
                                   @RequestHeader(value = "X-Role", defaultValue = "CUSTOMER") String role,
                                   @RequestHeader(value = "X-Dept-Id", defaultValue = "1") Long deptId) {
        return ticketService.reply(ticketNo, req, scope(userId, role, deptId));
    }

    /** 对话列表 */
    @GetMapping("/{ticketNo}/messages")
    public List<TicketMessageResp> messages(@PathVariable String ticketNo,
                                            @RequestHeader(value = "X-User-Id", defaultValue = "2") Long userId,
                                            @RequestHeader(value = "X-Role", defaultValue = "CUSTOMER") String role,
                                            @RequestHeader(value = "X-Dept-Id", defaultValue = "1") Long deptId) {
        return ticketQueryService.messages(ticketNo, scope(userId, role, deptId));
    }

    /** 转交：处理人或主管，状态不变，负载一减一加 */
    @PostMapping("/{ticketNo}/transfer")
    public TicketResp transfer(@PathVariable String ticketNo,
                               @RequestBody AssignTicketReq req,
                               @RequestHeader(value = "X-User-Id", defaultValue = "2") Long userId,
                               @RequestHeader(value = "X-Role", defaultValue = "CUSTOMER") String role,
                               @RequestHeader(value = "X-Dept-Id", defaultValue = "1") Long deptId) {
        return ticketService.transfer(ticketNo, req, scope(userId, role, deptId));
    }

    /** 取消：提问人或主管，只在新建/已分配阶段可用 */
    @PostMapping("/{ticketNo}/cancel")
    public TicketResp cancel(@PathVariable String ticketNo,
                             @RequestBody TicketActionReq req,
                             @RequestHeader(value = "X-User-Id", defaultValue = "2") Long userId,
                             @RequestHeader(value = "X-Role", defaultValue = "CUSTOMER") String role,
                             @RequestHeader(value = "X-Dept-Id", defaultValue = "1") Long deptId) {
        return ticketService.cancel(ticketNo, req, scope(userId, role, deptId));
    }

    /** 重开：仅提问人，关闭后 7 天内、限 1 次 */
    @PostMapping("/{ticketNo}/reopen")
    public TicketResp reopen(@PathVariable String ticketNo,
                             @RequestBody(required = false) TicketActionReq req,
                             @RequestHeader(value = "X-User-Id", defaultValue = "2") Long userId,
                             @RequestHeader(value = "X-Role", defaultValue = "CUSTOMER") String role,
                             @RequestHeader(value = "X-Dept-Id", defaultValue = "1") Long deptId) {
        return ticketService.reopen(ticketNo, req, scope(userId, role, deptId));
    }

    /** 事件时间线：配合详情页画流转轨迹 */
    @GetMapping("/{ticketNo}/events")
    public List<TicketEventResp> events(@PathVariable String ticketNo,
                                        @RequestHeader(value = "X-User-Id", defaultValue = "2") Long userId,
                                        @RequestHeader(value = "X-Role", defaultValue = "CUSTOMER") String role,
                                        @RequestHeader(value = "X-Dept-Id", defaultValue = "1") Long deptId) {
        return ticketQueryService.events(ticketNo, scope(userId, role, deptId));
    }

    /** 建单：clientToken 相同则返回原单（幂等） */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TicketResp create(@RequestBody CreateTicketReq req,
                             @RequestHeader(value = "X-User-Id", defaultValue = "2") Long userId,
                             @RequestHeader(value = "X-Role", defaultValue = "CUSTOMER") String role,
                             @RequestHeader(value = "X-Dept-Id", defaultValue = "1") Long deptId) {
        return ticketService.create(req, scope(userId, role, deptId));
    }

    /** 详情：不在可见范围内返回 404（不是 403，不泄露存在性） */
    @GetMapping("/{ticketNo}")
    public TicketResp detail(@PathVariable String ticketNo,
                             @RequestHeader(value = "X-User-Id", defaultValue = "2") Long userId,
                             @RequestHeader(value = "X-Role", defaultValue = "CUSTOMER") String role,
                             @RequestHeader(value = "X-Dept-Id", defaultValue = "1") Long deptId) {
        return ticketService.detail(ticketNo, scope(userId, role, deptId));
    }

    /** 改派：主管或管理员 */
    @PostMapping("/{ticketNo}/assign")
    public TicketResp assign(@PathVariable String ticketNo,
                             @RequestBody AssignTicketReq req,
                             @RequestHeader(value = "X-User-Id", defaultValue = "2") Long userId,
                             @RequestHeader(value = "X-Role", defaultValue = "CUSTOMER") String role,
                             @RequestHeader(value = "X-Dept-Id", defaultValue = "1") Long deptId) {
        return ticketService.assign(ticketNo, req, scope(userId, role, deptId));
    }

    /** 接单：只能接自己名下的（ASSIGNED → PROCESSING） */
    @PostMapping("/{ticketNo}/accept")
    public TicketResp accept(@PathVariable String ticketNo,
                             @RequestHeader(value = "X-User-Id", defaultValue = "2") Long userId,
                             @RequestHeader(value = "X-Role", defaultValue = "CUSTOMER") String role,
                             @RequestHeader(value = "X-Dept-Id", defaultValue = "1") Long deptId) {
        return ticketService.accept(ticketNo, scope(userId, role, deptId));
    }

    /** 解决：处理人本人，必须填解决方案（≥10 字） */
    @PostMapping("/{ticketNo}/resolve")
    public TicketResp resolve(@PathVariable String ticketNo,
                              @RequestBody TicketActionReq req,
                              @RequestHeader(value = "X-User-Id", defaultValue = "2") Long userId,
                              @RequestHeader(value = "X-Role", defaultValue = "CUSTOMER") String role,
                              @RequestHeader(value = "X-Dept-Id", defaultValue = "1") Long deptId) {
        return ticketService.resolve(ticketNo, req, scope(userId, role, deptId));
    }

    /** 关闭：客户本人、处理人、或主管/管理员 */
    @PostMapping("/{ticketNo}/close")
    public TicketResp close(@PathVariable String ticketNo,
                            @RequestBody(required = false) TicketActionReq req,
                            @RequestHeader(value = "X-User-Id", defaultValue = "2") Long userId,
                            @RequestHeader(value = "X-Role", defaultValue = "CUSTOMER") String role,
                            @RequestHeader(value = "X-Dept-Id", defaultValue = "1") Long deptId) {
        return ticketService.close(ticketNo, req, scope(userId, role, deptId));
    }

    private TicketScope scope(Long userId, String role, Long deptId) {
        // ① 优先用 token 里的身份（AuthFilter 已校验签名）；
        // ② 没有 token 时退回请求头 —— 登录未全面接入前，两条路并存
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            Object tokenUser = attrs.getRequest().getAttribute(AuthFilter.ATTR_USER_ID);
            Object tokenRole = attrs.getRequest().getAttribute(AuthFilter.ATTR_ROLE);
            Object tokenDept = attrs.getRequest().getAttribute(AuthFilter.ATTR_DEPT_ID);
            if (tokenUser instanceof Long u && tokenRole instanceof String r) {
                long d = tokenDept instanceof Long dd ? dd : 1L;
                return new TicketScope(r.toUpperCase(), u, d);
            }
        }
        String normalized = role == null ? TicketScope.CUSTOMER : role.trim().toUpperCase();
        return new TicketScope(normalized, userId, deptId == null ? 1L : deptId);
    }
}
