package com.example.aftersales;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ChatHistoryRepositoryTests {

    @Autowired ChatHistoryRepository history;
    @Autowired ChatController chat;
    @Autowired DemoSessionService sessions;
    @Autowired DemoAccountService accounts;

    @Test
    void loginOnAnotherSessionRestoresOwnMessagesAndNotOtherBuyersMessages() {
        String marker = "test-" + UUID.randomUUID();
        var reply = new ChatController.ChatMessage("assistant", "请查看订单。", "已回答",
                "订单与支付", List.of(new AftersalesWorkflow.Citation(
                "POL-MARKET-ORDER", "订单政策", "1.0.0", "ORD-001")),
                List.of(), UUID.randomUUID().toString());
        history.append("CUST-001", marker, reply, "待补充订单号");

        MockHttpServletRequest laterLogin = new MockHttpServletRequest();
        sessions.signIn(laterLogin, accounts.findActiveAccount("CUST-001"));
        var own = chat.history(laterLogin, null);
        assertEquals(marker, own.messages().get(own.messages().size() - 2).text());
        assertEquals("ORD-001", own.messages().get(own.messages().size() - 1)
                .citations().get(0).paragraphId());
        assertEquals("待补充订单号", history.pendingQuestion("CUST-001"));

        MockHttpServletRequest otherLogin = new MockHttpServletRequest();
        sessions.signIn(otherLogin, accounts.findActiveAccount("CUST-002"));
        assertTrue(chat.history(otherLogin, null).messages().stream()
                .noneMatch(message -> marker.equals(message.text())));
    }

    @Test
    void olderPagesRemainAvailableWithoutDeletingHistory() {
        String marker = "page-" + UUID.randomUUID();
        for (int i = 0; i < 3; i++) {
            history.append("CUST-003", marker + i,
                    new ChatController.ChatMessage("assistant", "答复" + i, "范围外",
                            null, List.of(), List.of(), null), null);
        }
        var newest = history.page("CUST-003", null, 2);
        assertEquals(2, newest.messages().size());
        var older = history.page("CUST-003", newest.nextBefore(), 10);
        assertEquals(4, older.messages().size());
        assertNull(older.nextBefore());
    }

    @Test
    void guestMessagesAreAdoptedAfterLogin() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        ChatController.ChatState guest = new ChatController.ChatState();
        chat.respond("TXN-0001 我想查看订单", UUID.randomUUID().toString(), null, guest);
        request.getSession(true).setAttribute(DemoSessionService.SESSION_CHAT_STATE, guest);

        chat.adoptGuestMessages(request, "CUST-001");
        sessions.signIn(request, accounts.findActiveAccount("CUST-001"));

        assertEquals("TXN-0001 我想查看订单", chat.history(request, null).messages()
                .get(chat.history(request, null).messages().size() - 2).text());
        assertNull(request.getSession(false).getAttribute(DemoSessionService.SESSION_CHAT_STATE));
    }
}
