package com.example.aftersales;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** 聊天入口：已登录账号持久化，访客保留短会话，订单先授权再交给 Agent。 */
@RestController
@RequestMapping("/api/chat")
public final class ChatController {

    private static final Logger LOG = LoggerFactory.getLogger(ChatController.class);
    private static final String SESSION_KEY = DemoSessionService.SESSION_CHAT_STATE;
    private static final Pattern TRANSACTION_ID = Pattern.compile(
            "(?<![A-Z0-9-])TXN-[A-Z0-9-]+(?![A-Z0-9-])",
            Pattern.CASE_INSENSITIVE);
    private static final Set<String> ORDER_RELATED = Set.of(
            "订单与支付", "售后与退款", "通用咨询");
    private static final int MAX_MESSAGES = 20;
    private static final int HISTORY_PAGE_SIZE = 100;
    private final PolicyRetriever retriever = new PolicyRetriever(new PolicyRepository());
    private final DemoSessionService sessions;
    private final DemoOrderService orders;
    private final TicketMetrics metrics;
    private final ChatHistoryRepository history;
    private final ObjectProvider<CloudAccountLease> cloudLocks;
    private final Semaphore modelSlots;
    private final Object[] accountLocks = new Object[64];
    private final String tenantId;
    private final String productId;
    private final boolean loginRequired;

    public ChatController(DemoSessionService sessions, DemoOrderService orders,
                          TicketMetrics metrics, ChatHistoryRepository history,
                          ObjectProvider<CloudAccountLease> cloudLocks,
                          @Value("${aftersales.demo.tenant-id}") String tenantId,
                          @Value("${aftersales.demo.product-id}") String productId,
                          @Value("${aftersales.chat.max-concurrent-model-calls:8}") int maxConcurrent,
                          @Value("${aftersales.chat.login-required:false}") boolean loginRequired) {
        this.sessions = sessions;
        this.orders = orders;
        this.metrics = metrics;
        this.history = history;
        this.cloudLocks = cloudLocks;
        this.modelSlots = new Semaphore(Math.max(1, maxConcurrent), true);
        this.tenantId = tenantId;
        this.productId = productId;
        this.loginRequired = loginRequired;
        for (int i = 0; i < accountLocks.length; i++) accountLocks[i] = new Object();
    }

    public record SendRequest(@NotBlank @Size(max = 2000) String message) {
    }

    public record ChatMessage(String role, String text, String status, String category,
                              List<AftersalesWorkflow.Citation> citations,
                              List<AftersalesWorkflow.TransactionCitation> transactionCitations,
                              String requestId) implements java.io.Serializable {
    }

    public record SendResponse(String requestId, ChatMessage reply) {
    }

    public record HistoryResponse(List<ChatMessage> messages, Long nextBefore) {
    }

    public record ErrorResponse(String requestId, String message) {
    }

    static final class ChatState implements java.io.Serializable {
        private static final long serialVersionUID = 1L;
        private final List<ChatMessage> messages = new ArrayList<>();
        private String pendingQuestion;
    }

    @GetMapping(value = "/history", produces = "application/json;charset=UTF-8")
    public HistoryResponse history(HttpServletRequest request,
                                   @RequestParam(required = false) Long before) {
        DemoAccountService.AuthenticatedAccount account = sessions.current(request);
        if (account != null) {
            ChatHistoryRepository.Page page = history.page(account.accountId(), before, HISTORY_PAGE_SIZE);
            return new HistoryResponse(page.messages(), page.nextBefore());
        }
        HttpSession session = request.getSession(false);
        if (session == null || !(session.getAttribute(SESSION_KEY) instanceof ChatState state)) {
            return new HistoryResponse(List.of(), null);
        }
        synchronized (state) {
            return new HistoryResponse(List.copyOf(state.messages), null);
        }
    }

    void adoptGuestMessages(HttpServletRequest request, String accountId) {
        HttpSession session = request.getSession(false);
        if (session == null || !(session.getAttribute(SESSION_KEY) instanceof ChatState guest)) return;
        synchronized (accountLocks[Math.floorMod(accountId.hashCode(), accountLocks.length)]) {
            synchronized (guest) {
                for (int i = 0; i + 1 < guest.messages.size(); i += 2) {
                    ChatMessage user = guest.messages.get(i);
                    ChatMessage reply = guest.messages.get(i + 1);
                    if ("user".equals(user.role()) && "assistant".equals(reply.role())) {
                        history.append(accountId, user.text(), reply,
                                i + 2 == guest.messages.size() ? guest.pendingQuestion : null);
                    }
                }
                session.removeAttribute(SESSION_KEY);
            }
        }
    }

    @PostMapping(value = "/send", produces = "application/json;charset=UTF-8")
    public ResponseEntity<?> send(@Valid @RequestBody SendRequest input,
                                  HttpServletRequest request) {
        String requestId = UUID.randomUUID().toString();
        long started = System.nanoTime();
        if (System.getenv("DEEPSEEK_API_KEY") == null
                || System.getenv("DEEPSEEK_API_KEY").isBlank()) {
            metrics.record("chat", "处理失败", null, started);
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(new ErrorResponse(requestId, "服务端未配置 DeepSeek API Key"));
        }
        try {
            DemoAccountService.AuthenticatedAccount account = sessions.current(request);
            if (account == null && loginRequired) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(new ErrorResponse(requestId, "请先登录，再开始售后咨询"));
            }
            if (account != null) {
                synchronized (accountLocks[Math.floorMod(account.accountId().hashCode(), accountLocks.length)]) {
                    CloudAccountLease cloudLock = cloudLocks.getIfAvailable();
                    String token = cloudLock == null ? null : cloudLock.acquire(account.accountId());
                    if (cloudLock != null && token == null) return busy(requestId, started);
                    try {
                        if (!modelSlots.tryAcquire()) return busy(requestId, started);
                        try {
                            ChatState state = new ChatState();
                            state.messages.addAll(history.page(account.accountId(), null, MAX_MESSAGES).messages());
                            state.pendingQuestion = history.pendingQuestion(account.accountId());
                            ChatMessage reply = respond(input.message().trim(), requestId, account, state);
                            history.append(account.accountId(), input.message().trim(), reply, state.pendingQuestion);
                            metrics.record("chat", reply.status(), reply.category(), started);
                            return ResponseEntity.ok(new SendResponse(requestId, reply));
                        } finally {
                            modelSlots.release();
                        }
                    } finally {
                        if (cloudLock != null) {
                            try {
                                cloudLock.release(account.accountId(), token);
                            } catch (RuntimeException releaseError) {
                                LOG.warn("释放账号会话锁失败，requestId={}", requestId, releaseError);
                            }
                        }
                    }
                }
            }
            ChatState state = state(request.getSession(true));
            synchronized (state) {
                if (!modelSlots.tryAcquire()) return busy(requestId, started);
                try {
                    ChatMessage reply = respond(input.message().trim(), requestId, account, state);
                    metrics.record("chat", reply.status(), reply.category(), started);
                    return ResponseEntity.ok(new SendResponse(requestId, reply));
                } finally {
                    modelSlots.release();
                }
            }
        } catch (RuntimeException e) {
            LOG.error("售后对话处理失败，requestId={}", requestId, e);
            metrics.record("chat", "处理失败", null, started);
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(new ErrorResponse(requestId, "对话服务暂时不可用，请稍后重试"));
        }
    }

    private ResponseEntity<ErrorResponse> busy(String requestId, long started) {
        metrics.record("chat", "服务繁忙", null, started);
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .body(new ErrorResponse(requestId, "当前咨询较多，请稍后重试"));
    }

    ChatMessage respond(String message, String requestId,
                        DemoAccountService.AuthenticatedAccount account,
                        ChatState state) {
        List<String> explicitIds = transactionIds(message);
        if (explicitIds.size() > 1) {
            return clarify(state, message, message, requestId,
                    "你想咨询哪一笔订单？请一次只告诉我一个订单号。", true);
        }
        if (!explicitIds.isEmpty() && account == null) {
            return clarify(state, message, message, requestId,
                    "要核对这笔订单，请先登录测试账号；登录后再描述你的问题即可。", false);
        }
        List<DemoOrderService.OrderRecord> available = account == null
                ? List.of() : orders.list(account, 100, 0).items();
        Map<String, DemoOrderService.OrderRecord> byId = available.stream()
                .collect(Collectors.toMap(DemoOrderService.OrderRecord::transactionId,
                        Function.identity()));
        if (!explicitIds.isEmpty() && !byId.containsKey(explicitIds.get(0))) {
            return clarify(state, message, message, requestId,
                    "当前账号无法查询这笔订单。请核对订单号，或换用购买时的账号登录。", false);
        }

        List<ConversationPlanner.Turn> turns = state.messages.stream()
                .map(item -> new ConversationPlanner.Turn(item.role(), item.text()))
                .toList();
        List<ConversationPlanner.OrderHint> hints = available.stream()
                .map(item -> new ConversationPlanner.OrderHint(item.transactionId(),
                        item.productName(), item.purchasedAt().toLocalDate().toString()))
                .toList();
        ConversationPlanner.Plan plan;
        try (ConversationPlanner planner = new ConversationPlanner()) {
            plan = planner.plan(message, turns, hints, account != null);
        }
        String effectiveQuestion = plan.continuePrevious() && state.pendingQuestion != null
                ? state.pendingQuestion + "；补充：" + message : message;
        if (effectiveQuestion.length() > 2000) {
            state.pendingQuestion = null;
            return clarify(state, message, message, requestId,
                    "信息有点多，能用一句话重新描述你最想解决的问题吗？", false);
        }
        if ("需澄清".equals(plan.classification().status())) {
            return clarify(state, message, effectiveQuestion, requestId, plan.followUp(), true);
        }
        if ("范围外".equals(plan.classification().status())) {
            state.pendingQuestion = null;
            ChatMessage reply = new ChatMessage("assistant", AftersalesWorkflow.OUT_OF_SCOPE_REPLY,
                    "范围外", null, List.of(), List.of(), requestId);
            append(state, message, reply);
            return reply;
        }

        String transactionId = explicitIds.isEmpty() ? plan.transactionId() : explicitIds.get(0);
        if (transactionId != null) {
            transactionId = transactionId.toUpperCase(java.util.Locale.ROOT);
            if (!byId.containsKey(transactionId)) {
                return clarify(state, message, effectiveQuestion, requestId,
                        "我无法核验这笔订单。请告诉我当前账号下的订单号或商品名称。", true);
            }
        } else if (!transactionIds(effectiveQuestion).isEmpty()) {
            return clarify(state, message, effectiveQuestion, requestId,
                    "请确认你想咨询的订单号，我会先核对当前账号是否有权查看。", true);
        }

        String category = plan.classification().category();
        List<DemoOrderService.OrderRecord> evidence = transactionId != null
                && ORDER_RELATED.contains(category)
                ? List.of(byId.get(transactionId)) : List.of();
        AftersalesWorkflow.Result result;
        try (PolicyAnswerAgent answerAgent = new PolicyAnswerAgent()) {
            AftersalesWorkflow workflow = new AftersalesWorkflow(
                    ignored -> plan.classification(), retriever, answerAgent::answer, evidence);
            result = workflow.handle(effectiveQuestion, tenantId, productId, LocalDate.now());
        }
        state.pendingQuestion = null;
        String responseText = "已回答".equals(result.status())
                ? result.answer()
                : result.reason() == null || result.reason().isBlank()
                        ? "这个问题需要进一步核查，请联系人工客服。" : result.reason();
        ChatMessage reply = new ChatMessage("assistant", responseText, result.status(),
                result.category(), result.citations(), result.transactionCitations(), requestId);
        append(state, message, reply);
        return reply;
    }

    private static ChatMessage clarify(ChatState state, String userText, String pending,
                                       String requestId, String followUp,
                                       boolean keepPending) {
        state.pendingQuestion = keepPending ? pending : null;
        ChatMessage reply = new ChatMessage("assistant", followUp, "需澄清", null,
                List.of(), List.of(), requestId);
        append(state, userText, reply);
        return reply;
    }

    private static void append(ChatState state, String userText, ChatMessage reply) {
        state.messages.add(new ChatMessage("user", userText, null, null,
                List.of(), List.of(), null));
        state.messages.add(reply);
        while (state.messages.size() > MAX_MESSAGES) {
            state.messages.remove(0);
        }
    }

    private static List<String> transactionIds(String text) {
        Matcher matcher = TRANSACTION_ID.matcher(text);
        Set<String> found = new LinkedHashSet<>();
        while (matcher.find()) {
            found.add(matcher.group().toUpperCase(java.util.Locale.ROOT));
        }
        return List.copyOf(found);
    }

    private static ChatState state(HttpSession session) {
        synchronized (session) {
            if (session.getAttribute(SESSION_KEY) instanceof ChatState state) {
                return state;
            }
            ChatState created = new ChatState();
            session.setAttribute(SESSION_KEY, created);
            return created;
        }
    }
}
