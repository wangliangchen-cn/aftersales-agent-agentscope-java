package com.example.aftersales;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 只有登录的管理员才能查看完整演示数据；不返回密码摘要。 */
@RestController
@RequestMapping("/api/admin")
public final class DemoAdminController {

    private final DemoSessionService sessions;
    private final AdminReadService adminRead;

    public DemoAdminController(DemoSessionService sessions, AdminReadService adminRead) {
        this.sessions = sessions;
        this.adminRead = adminRead;
    }

    public record ErrorResponse(String message) {
    }

    @GetMapping(value = "/snapshot", produces = "application/json;charset=UTF-8")
    public ResponseEntity<?> snapshot(HttpServletRequest request) {
        DemoAccountService.AuthenticatedAccount account = sessions.current(request);
        if (account == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(new ErrorResponse("请先登录"));
        }
        if (!"ADMIN".equals(account.accountType())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(new ErrorResponse("只有管理员可以查看全部模拟数据"));
        }
        return ResponseEntity.ok(adminRead.snapshot(account.accountId()));
    }
}
