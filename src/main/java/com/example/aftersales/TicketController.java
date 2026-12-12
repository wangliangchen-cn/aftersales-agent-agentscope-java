package com.example.aftersales;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 本机 MVP 接口。租户身份由服务端配置，不能从请求正文指定。 */
@RestController
@RequestMapping("/api/tickets")
@Profile("!cloud")
public class TicketController {

    private static final Set<String> ORDER_RELATED_CATEGORIES = Set.of(
            "订单与支付", "售后与退款", "通用咨询");
    private static final Pattern TRANSACTION_IN_QUESTION =
            Pattern.compile("(?<![A-Za-z0-9-])TXN-[A-Za-z0-9-]+(?![A-Za-z0-9-])",
                    Pattern.CASE_INSENSITIVE);
    private final PolicyRetriever retriever = new PolicyRetriever(new PolicyRepository());
    private final String tenantId;
    private final String productId;
    private final DemoSessionService sessions;
    private final DemoOrderService orders;
    private final TicketMetrics metrics;

    public TicketController(@Value("${aftersales.demo.tenant-id}") String tenantId,
                            @Value("${aftersales.demo.product-id}") String productId,
                            DemoSessionService sessions, DemoOrderService orders,
                            TicketMetrics metrics) {
        this.tenantId = tenantId;
        this.productId = productId;
        this.sessions = sessions;
        this.orders = orders;
        this.metrics = metrics;
    }

    public record TicketRequest(@NotBlank @Size(max = 2000) String question,
                                @Size(max = 30) String transactionId) {
        public TicketRequest(String question) {
            this(question, null);
        }
    }

    public record TicketResponse(String requestId, AftersalesWorkflow.Result result) {
    }

    public record ClassificationResponse(String requestId,
                                         TicketClassifier.Classification result) {
    }

    public record ErrorResponse(String requestId, String status, String message) {
    }

    @PostMapping(value = "/classify", produces = "application/json;charset=UTF-8")
    public ResponseEntity<?> classify(@Valid @RequestBody TicketRequest request) {
        String requestId = UUID.randomUUID().toString();
        long startedNanos = System.nanoTime();
        if (System.getenv("DEEPSEEK_API_KEY") == null
                || System.getenv("DEEPSEEK_API_KEY").isBlank()) {
            metrics.record("classify", "处理失败", null, startedNanos);
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(new ErrorResponse(requestId, "处理失败", "服务端未配置 DeepSeek API Key"));
        }
        try (TicketClassifier classifier = new TicketClassifier()) {
            TicketClassifier.Classification result = classifier.classify(request.question());
            metrics.record("classify", result.status(), result.category(), startedNanos);
            return ResponseEntity.ok(new ClassificationResponse(
                    requestId, result));
        } catch (RuntimeException e) {
            metrics.record("classify", "处理失败", null, startedNanos);
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(new ErrorResponse(requestId, "处理失败", "分类服务暂时不可用"));
        }
    }

    @PostMapping(value = "/answer", produces = "application/json;charset=UTF-8")
    public ResponseEntity<?> answer(@Valid @RequestBody TicketRequest request,
                                    HttpServletRequest servletRequest) {
        String requestId = UUID.randomUUID().toString();
        long startedNanos = System.nanoTime();
        Matcher mentionedTransactions = TRANSACTION_IN_QUESTION.matcher(request.question());
        if (request.transactionId() == null && mentionedTransactions.find()) {
            return ResponseEntity.badRequest().body(new ErrorResponse(
                    requestId, "请求无效", "请登录并将交易号填写到 transactionId 字段"));
        }
        if (request.transactionId() != null) {
            while (mentionedTransactions.find()) {
                if (!mentionedTransactions.group().equalsIgnoreCase(request.transactionId().trim())) {
                    return ResponseEntity.badRequest().body(new ErrorResponse(
                            requestId, "请求无效", "问题中的交易号与 transactionId 不一致"));
                }
            }
        }
        if (System.getenv("DEEPSEEK_API_KEY") == null
                || System.getenv("DEEPSEEK_API_KEY").isBlank()) {
            metrics.record("answer", "处理失败", null, startedNanos);
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(new ErrorResponse(requestId, "处理失败", "服务端未配置 DeepSeek API Key"));
        }

        try (TicketClassifier classifier = new TicketClassifier();
             PolicyAnswerAgent answerAgent = new PolicyAnswerAgent()) {
            Function<String, TicketClassifier.Classification> classify = classifier::classify;
            List<DemoOrderService.OrderRecord> transactionEvidence = List.of();
            if (request.transactionId() != null) {
                String transactionId = request.transactionId().trim();
                if (transactionId.isEmpty()) {
                    return ResponseEntity.badRequest().body(new ErrorResponse(
                            requestId, "请求无效", "交易号不能为空白"));
                }
                DemoAccountService.AuthenticatedAccount account = sessions.current(servletRequest);
                if (account == null) {
                    return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new ErrorResponse(
                            requestId, "未登录", "查询具体交易前请先登录"));
                }
                DemoOrderService.OrderRecord transaction = orders.find(account, transactionId);
                if (transaction == null) {
                    return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ErrorResponse(
                            requestId, "未找到", "交易记录不存在或无权查看"));
                }
                TicketClassifier.Classification classification = classifier.classify(request.question());
                classify = ignored -> classification;
                if ("已分类".equals(classification.status())
                        && ORDER_RELATED_CATEGORIES.contains(classification.category())) {
                    transactionEvidence = List.of(transaction);
                }
            }
            AftersalesWorkflow workflow = new AftersalesWorkflow(
                    classify, retriever, answerAgent::answer, transactionEvidence);
            AftersalesWorkflow.Result result = workflow.handle(
                    request.question(), tenantId, productId, LocalDate.now());
            metrics.record("answer", result.status(), result.category(), startedNanos);
            return ResponseEntity.ok(new TicketResponse(requestId, result));
        } catch (RuntimeException e) {
            metrics.record("answer", "处理失败", null, startedNanos);
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(new ErrorResponse(
                    requestId, "处理失败", "售后回答暂时不可用"));
        }
    }
}
