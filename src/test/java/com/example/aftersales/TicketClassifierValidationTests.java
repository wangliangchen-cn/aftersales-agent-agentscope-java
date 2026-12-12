package com.example.aftersales;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TicketClassifierValidationTests {

    @Test
    void acceptsOnlyTheFiveMarketplaceTicketCategories() {
        for (String category : List.of(
                "订单与支付", "售后与退款", "账号", "系统故障", "通用咨询")) {
            var result = TicketClassifier.validate(
                    new TicketClassifier.ModelResult(category, false, List.of(), "测试"));
            assertEquals("已分类", result.status());
            assertEquals(category, result.category());
        }

        assertThrows(IllegalStateException.class, () -> TicketClassifier.validate(
                new TicketClassifier.ModelResult("其他", false, List.of(), "测试")));
        assertThrows(IllegalStateException.class, () -> TicketClassifier.validate(
                new TicketClassifier.ModelResult("计费", false, List.of(), "旧分类")));
        assertThrows(IllegalStateException.class, () -> TicketClassifier.validate(
                new TicketClassifier.ModelResult(null, false, List.of(), "测试")));
    }

    @Test
    void ambiguousQuestionHasNoPrimaryCategory() {
        var result = TicketClassifier.validate(new TicketClassifier.ModelResult(
                "通用咨询", true, List.of("售后与退款", "账号"), "无法确定主要诉求"));

        assertEquals("需澄清", result.status());
        assertNull(result.category());
        assertEquals(List.of("售后与退款", "账号"), result.candidateCategories());
    }

    @Test
    void offTopicQuestionHasNoTicketCategory() {
        var result = TicketClassifier.validate(new TicketClassifier.ModelResult(
                null, false, List.of(), "询问天气，与商城售后无关", true));

        assertEquals("范围外", result.status());
        assertNull(result.category());
        assertEquals(List.of(), result.candidateCategories());
        assertEquals("范围外", TicketClassifier.validate(new TicketClassifier.ModelResult(
                "", false, List.of(), "天气与售后无关", true)).status());
        assertThrows(IllegalStateException.class, () -> TicketClassifier.validate(
                new TicketClassifier.ModelResult("通用咨询", false, List.of(), "冲突", true)));
    }
}
