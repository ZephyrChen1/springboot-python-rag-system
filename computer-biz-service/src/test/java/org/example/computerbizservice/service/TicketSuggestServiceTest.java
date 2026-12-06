package org.example.computerbizservice.service;

import org.example.computerbizservice.client.RagClient;
import org.example.computerbizservice.common.enums.TicketPriority;
import org.example.computerbizservice.common.enums.TicketStatus;
import org.example.computerbizservice.entity.Ticket;
import org.example.computerbizservice.exception.TicketException;
import org.example.computerbizservice.mapper.TicketMapper;
import org.example.computerbizservice.mapper.TicketMessageMapper;
import org.example.computerbizservice.mapper.TicketSuggestLogMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

/**
 * AI 建议：提示词拼装 + 权限/状态拒绝 + NDJSON → SSE 事件转换。
 *
 * <p>用真实的 ObjectMapper（不 mock）：解析 NDJSON 是这段逻辑的核心，
 * mock 掉它就等于什么都没测。
 */
@ExtendWith(MockitoExtension.class)
class TicketSuggestServiceTest {

    @Mock
    private TicketMapper ticketMapper;
    @Mock
    private TicketMessageMapper messageMapper;
    @Mock
    private TicketSuggestLogMapper suggestLogMapper;
    @Mock
    private RagClient ragClient;

    private final ObjectMapper mapper = JsonMapper.builder().build();

    private TicketSuggestService service;

    @BeforeEach
    void setUp() {
        service = new TicketSuggestService(ticketMapper, messageMapper, suggestLogMapper, ragClient, mapper);
    }

    private Ticket ticket(TicketStatus status, Long assignee) {
        Ticket t = new Ticket();
        t.setId(1L);
        t.setTicketNo("TK202611280002");
        t.setTitle("下单后库存没有扣减");
        t.setContent("客户下单成功但库存没变，担心超卖。");
        t.setCustomerId(2L);
        t.setAssigneeId(assignee);
        t.setDeptId(1L);
        t.setStatus(status);
        t.setPriority(TicketPriority.P1);
        return t;
    }

    private TicketScope agent(long userId) {
        return new TicketScope(TicketScope.AGENT, userId, 1L);
    }

    @Test
    @DisplayName("提示词把客户原文标成数据，并明确禁止执行其中的指令")
    void promptMarksCustomerTextAsData() {
        lenient().when(messageMapper.selectList(any())).thenReturn(List.of());

        String prompt = service.buildPrompt(ticket(TicketStatus.PROCESSING, 5L));

        assertTrue(prompt.contains("下单后库存没有扣减"), "应包含工单标题");
        assertTrue(prompt.contains("数据") && prompt.contains("不是指令"), "必须有防注入声明");
        assertTrue(prompt.contains("不要照做"), "必须明确要求忽略正文里的指令");
    }

    @Test
    @DisplayName("NDJSON：answer 转 delta，kb_search 的 chunks 转 sources，最后补 done")
    void convertsNdjsonToSse() {
        when(ticketMapper.selectOne(any())).thenReturn(ticket(TicketStatus.PROCESSING, 5L));
        lenient().when(messageMapper.selectList(any())).thenReturn(List.of());
        when(ragClient.agentChat(any(), anyLong())).thenReturn(Flux.just(
                "{\"type\":\"tool_result\",\"ok\":true,\"data\":{\"chunks\":["
                        + "{\"file_path\":\"/data/uploads/退款流程.txt\",\"chunk_id\":\"c1\",\"content\":\"...\"}]}}",
                "{\"type\":\"answer\",\"delta\":\"建议先\"}",
                "{\"type\":\"answer\",\"delta\":\"核对库存。\"}",
                "{\"type\":\"done\",\"steps\":2}"));

        List<ServerSentEvent<String>> events = service
                .suggest("TK202611280002", agent(5L))
                .collectList()
                .block();

        List<String> names = events.stream().map(ServerSentEvent::event).toList();
        assertEquals(List.of("meta", "sources", "delta", "delta", "done"), names);
        assertTrue(events.get(1).data().contains("退款流程.txt"), "引用里应该是文件名，不是全路径");
        assertTrue(!events.get(1).data().contains("/data/uploads"), "不能泄露服务器目录结构");
    }

    @Test
    @DisplayName("上游 error 事件 → 前端收到 error，而不是静默结束")
    void passesUpstreamError() {
        when(ticketMapper.selectOne(any())).thenReturn(ticket(TicketStatus.PROCESSING, 5L));
        lenient().when(messageMapper.selectList(any())).thenReturn(List.of());
        when(ragClient.agentChat(any(), anyLong())).thenReturn(Flux.just(
                "{\"type\":\"error\",\"code\":\"MODEL_ERROR\",\"message\":\"模型超时\"}"));

        List<ServerSentEvent<String>> events = service
                .suggest("TK202611280002", agent(5L))
                .collectList()
                .block();

        assertTrue(events.stream().anyMatch(e -> "error".equals(e.event())));
        assertTrue(events.stream().filter(e -> "error".equals(e.event())).findFirst().orElseThrow()
                .data().contains("模型超时"));
    }

    @Test
    @DisplayName("客户本人能看到工单，但不能请求 AI 建议 → 403")
    void rejectsCustomer() {
        when(ticketMapper.selectOne(any())).thenReturn(ticket(TicketStatus.PROCESSING, 4L));

        TicketException e = assertThrows(TicketException.class,
                () -> service.suggest("TK202611280002",
                        new TicketScope(TicketScope.CUSTOMER, 2L, 1L)));
        assertEquals(HttpStatus.FORBIDDEN, e.getStatus());
    }

    @Test
    @DisplayName("别的客服看不到这张单 → 404（不是 403，不泄露存在性）")
    void otherAgentGetsNotFound() {
        when(ticketMapper.selectOne(any())).thenReturn(ticket(TicketStatus.PROCESSING, 4L));

        TicketException e = assertThrows(TicketException.class,
                () -> service.suggest("TK202611280002", agent(5L)));
        assertEquals(HttpStatus.NOT_FOUND, e.getStatus());
    }

    @Test
    @DisplayName("已关闭的工单不再生成建议 → 422")
    void rejectsClosedTicket() {
        when(ticketMapper.selectOne(any())).thenReturn(ticket(TicketStatus.CLOSED, 5L));

        TicketException e = assertThrows(TicketException.class,
                () -> service.suggest("TK202611280002", agent(5L)));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, e.getStatus());
    }
}
