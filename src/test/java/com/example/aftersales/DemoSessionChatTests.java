package com.example.aftersales;

import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;

class DemoSessionChatTests {

    @Test
    void guestConversationSurvivesLoginSessionRotation() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        HttpSession old = request.getSession(true);
        Object chat = new Object();
        old.setAttribute(DemoSessionService.SESSION_CHAT_STATE, chat);

        new DemoSessionService(null).signIn(request,
                new DemoAccountService.AuthenticatedAccount("CUST-001", "CUSTOMER", "顾客一"));

        assertNotSame(old, request.getSession(false));
        assertEquals(chat, request.getSession(false).getAttribute(
                DemoSessionService.SESSION_CHAT_STATE));
    }

    @Test
    void switchingAccountsDoesNotCarryThePreviousUsersConversation() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        HttpSession old = request.getSession(true);
        old.setAttribute(DemoSessionService.SESSION_CHAT_STATE, new Object());
        old.setAttribute("authenticatedAccountId", "CUST-001");

        new DemoSessionService(null).signIn(request,
                new DemoAccountService.AuthenticatedAccount("CUST-002", "CUSTOMER", "顾客二"));

        assertEquals(null, request.getSession(false).getAttribute(
                DemoSessionService.SESSION_CHAT_STATE));
    }
}
