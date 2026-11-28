package org.example.computerbizservice.common.enums;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 优先级解析：脏数据不应该阻塞建单，一律降级成 P3 */
class TicketPriorityTest {

    @Test
    @DisplayName("大小写和空格都能认")
    void parseCaseInsensitive() {
        assertEquals(TicketPriority.P1, TicketPriority.parse("p1"));
        assertEquals(TicketPriority.P2, TicketPriority.parse(" P2 "));
        assertEquals(TicketPriority.P3, TicketPriority.parse("P3"));
    }

    @Test
    @DisplayName("null / 空 / 未知值降级为 P3，不抛异常")
    void fallbackToP3() {
        assertEquals(TicketPriority.P3, TicketPriority.parse(null));
        assertEquals(TicketPriority.P3, TicketPriority.parse(""));
        assertEquals(TicketPriority.P3, TicketPriority.parse("特急"));
    }
}
