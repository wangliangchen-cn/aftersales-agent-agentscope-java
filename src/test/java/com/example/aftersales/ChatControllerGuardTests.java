package com.example.aftersales;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
class ChatControllerGuardTests {

    @Autowired
    ChatController chat;

    @Autowired
    DemoAccountService accounts;

    @Test
    void anotherBuyersOrderIsRejectedBeforeCallingTheModel() {
        var buyer = accounts.findActiveAccount("CUST-001");
        var result = chat.respond("帮我看TXN-0013的订单状态", "test-request",
                buyer, new ChatController.ChatState());
        assertEquals("需澄清", result.status());
        assertTrue(result.text().contains("无法查询"));
        assertTrue(result.transactionCitations().isEmpty());
    }

    @Test
    void aGuestMustLogInBeforeCheckingAnOrder() {
        var result = chat.respond("TXN-0001 现在是什么状态？", "test-request",
                null, new ChatController.ChatState());
        assertEquals("需澄清", result.status());
        assertTrue(result.text().contains("先登录"));
    }
}
