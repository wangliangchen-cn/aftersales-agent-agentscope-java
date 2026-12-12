package com.example.aftersales;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Service;

/** 统一从服务端会话恢复身份，供登录和受保护的查询接口使用。 */
@Service
public final class DemoSessionService {

    private static final String SESSION_ACCOUNT_ID = "authenticatedAccountId";
    static final String SESSION_CHAT_STATE = "aftersalesChatState";
    private final DemoAccountService accounts;

    public DemoSessionService(DemoAccountService accounts) {
        this.accounts = accounts;
    }

    public void signIn(HttpServletRequest request,
                       DemoAccountService.AuthenticatedAccount account) {
        HttpSession previous = request.getSession(false);
        Object guestChat = previous != null && previous.getAttribute(SESSION_ACCOUNT_ID) == null
                ? previous.getAttribute(SESSION_CHAT_STATE) : null;
        clear(request);
        HttpSession fresh = request.getSession(true);
        fresh.setAttribute(SESSION_ACCOUNT_ID, account.accountId());
        if (guestChat != null) {
            fresh.setAttribute(SESSION_CHAT_STATE, guestChat);
        }
    }

    public DemoAccountService.AuthenticatedAccount current(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null || !(session.getAttribute(SESSION_ACCOUNT_ID) instanceof String accountId)) {
            return null;
        }
        DemoAccountService.AuthenticatedAccount account = accounts.findActiveAccount(accountId);
        if (account == null) {
            session.invalidate();
        }
        return account;
    }

    public void clear(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
    }
}
