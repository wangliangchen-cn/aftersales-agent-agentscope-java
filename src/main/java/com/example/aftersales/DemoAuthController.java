package com.example.aftersales;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 本机演示登录：会话只保存已验证账号 ID，不接受客户端自报的角色。 */
@RestController
@RequestMapping("/api/auth")
public final class DemoAuthController {

    private final DemoAccountService accounts;
    private final DemoSessionService sessions;
    private final ChatController chat;
    private final ObjectProvider<CloudLoginThrottle> loginThrottle;

    @Autowired
    public DemoAuthController(DemoAccountService accounts, DemoSessionService sessions,
                              ChatController chat,
                              ObjectProvider<CloudLoginThrottle> loginThrottle) {
        this.accounts = accounts;
        this.sessions = sessions;
        this.chat = chat;
        this.loginThrottle = loginThrottle;
    }

    DemoAuthController(DemoAccountService accounts, DemoSessionService sessions) {
        this(accounts, sessions, null, null);
    }

    public record LoginRequest(@NotBlank @Size(max = 20) String accountId,
                               @NotBlank @Size(max = 256) String password) {
    }

    public record ErrorResponse(String message) {
    }

    @PostMapping(value = "/login", produces = "application/json;charset=UTF-8")
    public ResponseEntity<?> login(@Valid @RequestBody LoginRequest request,
                                   HttpServletRequest servletRequest) {
        CloudLoginThrottle throttle = loginThrottle == null ? null : loginThrottle.getIfAvailable();
        if (throttle != null && !throttle.allow(request.accountId(), servletRequest.getRemoteAddr())) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(new ErrorResponse("登录尝试过多，请 15 分钟后重试"));
        }
        DemoAccountService.AuthenticatedAccount account =
                accounts.authenticate(request.accountId(), request.password());
        if (account == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(new ErrorResponse("账号或密码错误，或账号已停用"));
        }
        if (chat != null) chat.adoptGuestMessages(servletRequest, account.accountId());
        sessions.signIn(servletRequest, account);
        return ResponseEntity.ok(account);
    }

    @GetMapping(value = "/me", produces = "application/json;charset=UTF-8")
    public ResponseEntity<?> me(HttpServletRequest servletRequest) {
        DemoAccountService.AuthenticatedAccount account = sessions.current(servletRequest);
        return account == null ? unauthorized() : ResponseEntity.ok(account);
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest servletRequest) {
        sessions.clear(servletRequest);
        return ResponseEntity.noContent().build();
    }

    private static ResponseEntity<ErrorResponse> unauthorized() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(new ErrorResponse("请先登录"));
    }
}
