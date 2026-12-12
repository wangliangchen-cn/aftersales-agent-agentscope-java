package com.example.aftersales;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 交易只读接口；会话身份由服务端确定，不接受客户端自报的买家 ID。 */
@RestController
@RequestMapping("/api/orders")
public final class DemoOrderController {

    private final DemoSessionService sessions;
    private final DemoOrderService orders;

    public DemoOrderController(DemoSessionService sessions, DemoOrderService orders) {
        this.sessions = sessions;
        this.orders = orders;
    }

    public record ErrorResponse(String message) {
    }

    @GetMapping(produces = "application/json;charset=UTF-8")
    public ResponseEntity<?> list(@RequestParam(defaultValue = "20") int limit,
                                  @RequestParam(defaultValue = "0") int offset,
                                  HttpServletRequest request) {
        DemoAccountService.AuthenticatedAccount account = sessions.current(request);
        if (account == null) {
            return unauthorized();
        }
        try {
            return ResponseEntity.ok(orders.list(account, limit, offset));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(new ErrorResponse(e.getMessage()));
        }
    }

    @GetMapping(value = "/{transactionId}", produces = "application/json;charset=UTF-8")
    public ResponseEntity<?> find(@PathVariable String transactionId,
                                  HttpServletRequest request) {
        DemoAccountService.AuthenticatedAccount account = sessions.current(request);
        if (account == null) {
            return unauthorized();
        }
        DemoOrderService.OrderRecord record = orders.find(account, transactionId);
        return record == null
                ? ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(new ErrorResponse("交易记录不存在"))
                : ResponseEntity.ok(record);
    }

    private static ResponseEntity<ErrorResponse> unauthorized() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(new ErrorResponse("请先登录"));
    }
}
