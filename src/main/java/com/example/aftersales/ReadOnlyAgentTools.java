package com.example.aftersales;

import io.agentscope.core.tool.Tool;
import io.agentscope.core.tool.ToolParam;
import io.agentscope.core.tool.Toolkit;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.sql.SQLRecoverableException;
import java.sql.SQLTransientException;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/** Per-turn, read-only tools. Identity and tenant context are injected by the server. */
final class ReadOnlyAgentTools {
    static final Set<String> NAMES = Set.of(
            "search_policy", "list_my_orders", "get_my_order", "search_product");
    static final int MAX_CALLS = 5;
    private static final int MAX_RETRIES = 3;

    private final PolicyRetriever policies;
    private final DemoOrderService orders;
    private final JdbcTemplate jdbc;
    private final DemoAccountService.AuthenticatedAccount account;
    private final String category;
    private final String tenantId;
    private final String productId;
    private final LocalDate date;
    private final long deadlineNanos;
    private final AtomicInteger calls = new AtomicInteger();
    private final AtomicInteger retries = new AtomicInteger();
    private final Map<String, PolicyRetriever.PolicyHit> foundPolicies = new LinkedHashMap<>();
    private final Map<String, DemoOrderService.OrderRecord> foundOrders = new LinkedHashMap<>();
    private final Map<String, ProductRecord> foundProducts = new LinkedHashMap<>();
    private boolean orderLookupFailed;
    private boolean policyLookupFailed;

    ReadOnlyAgentTools(PolicyRetriever policies, DemoOrderService orders, JdbcTemplate jdbc,
                       DemoAccountService.AuthenticatedAccount account, String category,
                       String tenantId, String productId, LocalDate date, long deadlineNanos) {
        this.policies = policies;
        this.orders = orders;
        this.jdbc = jdbc;
        this.account = account;
        this.category = category;
        this.tenantId = tenantId;
        this.productId = productId;
        this.date = date;
        this.deadlineNanos = deadlineNanos;
    }

    Toolkit toolkit() {
        Toolkit toolkit = new Toolkit();
        toolkit.registerTool(this);
        if (!toolkit.getToolNames().equals(NAMES)) {
            throw new IllegalStateException("只读工具注册表与允许列表不一致");
        }
        return toolkit;
    }

    List<PolicyRetriever.PolicyHit> policyEvidence() {
        return List.copyOf(foundPolicies.values());
    }

    List<DemoOrderService.OrderRecord> orderEvidence() {
        return List.copyOf(foundOrders.values());
    }

    record ProductRecord(String sku, String name, long priceCents, String currency, int stock) {}

    List<ProductRecord> productEvidence() { return List.copyOf(foundProducts.values()); }

    boolean orderLookupFailed() { return orderLookupFailed; }
    boolean policyLookupFailed() { return policyLookupFailed; }
    int callCount() { return calls.get(); }
    int retryCount() { return retries.get(); }

    boolean reserveRetry() {
        while (true) {
            int current = retries.get();
            if (current >= MAX_RETRIES || System.nanoTime() >= deadlineNanos) return false;
            if (retries.compareAndSet(current, current + 1)) return true;
        }
    }

    private void beforeCall(String name) {
        if (!NAMES.contains(name)) throw new SecurityException("未注册的工具");
        if (System.nanoTime() >= deadlineNanos) throw new IllegalStateException("本轮咨询已超时");
        if (calls.incrementAndGet() > MAX_CALLS) throw new IllegalStateException("工具调用次数已达上限");
    }

    @Tool(name = "search_policy", description = "检索当前售后类别适用的政策段落；回答政策前必须调用。只读。",
            readOnly = true, concurrencySafe = false)
    public String searchPolicy(@ToolParam(name = "query", description = "要查找的具体政策问题，1 到 200 字") String query) {
        beforeCall("search_policy");
        requireText(query, 200, "query");
        try {
            List<PolicyRetriever.PolicyHit> hits = retryTransient(
                    () -> policies.search(query, category, tenantId, productId, date, 4));
            StringBuilder result = new StringBuilder();
            for (PolicyRetriever.PolicyHit hit : hits) {
                foundPolicies.put(hit.citationId(), hit);
                result.append("证据ID: ").append(hit.citationId()).append("\n文档: ")
                        .append(hit.documentTitle()).append("\n段落: ")
                        .append(hit.paragraphTitle()).append("\n内容: ")
                        .append(hit.text()).append("\n\n");
            }
            return hits.isEmpty() ? "未找到适用政策段落。" : result.toString();
        } catch (RuntimeException failure) {
            policyLookupFailed = true;
            return "政策检索暂不可用；不得编造规则或引用。";
        }
    }

    @Tool(name = "list_my_orders", description = "列出当前登录账号有权查看的最近 20 笔订单摘要。只读。",
            readOnly = true, concurrencySafe = false)
    public String listMyOrders() {
        beforeCall("list_my_orders");
        if (account == null) return "未登录；请先登录再查询订单。";
        try {
            List<DemoOrderService.OrderRecord> items = retryTransient(() -> orders.list(account, 20, 0).items());
            if (items.isEmpty()) return "当前账号没有可查询的订单。";
            StringBuilder result = new StringBuilder();
            for (DemoOrderService.OrderRecord order : items) {
                result.append(order.transactionId()).append(" | ").append(order.productName())
                        .append(" | ").append(order.purchasedAt().toLocalDate()).append('\n');
            }
            result.append("如需核验具体订单，继续调用 get_my_order。摘要不能作为交易引用。");
            return result.toString();
        } catch (RuntimeException failure) {
            orderLookupFailed = true;
            return "订单查询暂不可用；不得声称已核验订单。";
        }
    }

    @Tool(name = "get_my_order", description = "按订单号核验当前登录账号有权查看的一笔订单。只读。",
            readOnly = true, concurrencySafe = false)
    public String getMyOrder(@ToolParam(name = "transaction_id", description = "订单号，例如 TXN-0013") String transactionId) {
        beforeCall("get_my_order");
        if (account == null) return "未登录；请先登录再核验订单。";
        if (transactionId == null || !transactionId.matches("TXN-[A-Z0-9-]{1,26}")) {
            throw new IllegalArgumentException("transaction_id 格式无效");
        }
        try {
            DemoOrderService.OrderRecord order = retryTransient(() -> orders.find(account, transactionId));
            if (order == null) return "当前账号无权查询该订单，或订单不存在。";
            foundOrders.put(order.transactionId(), order);
            return "交易ID: " + order.transactionId() + "\n商品SKU: " + order.sku()
                    + "\n商品: " + order.productName() + "\n数量: " + order.quantity()
                    + "\n购买总额(分): " + order.totalCents() + "\n币种: " + order.currency()
                    + "\n交易状态: " + order.status() + "\n购买时间: " + order.purchasedAt()
                    + "\n没有签收、退货审核、退款流水或到账信息。";
        } catch (RuntimeException failure) {
            orderLookupFailed = true;
            return "订单查询暂不可用；不得声称已核验订单。";
        }
    }

    @Tool(name = "search_product", description = "搜索当前上架商品的名称、SKU、价格和库存，只读。",
            readOnly = true, concurrencySafe = false)
    public String searchProduct(@ToolParam(name = "keyword", description = "商品名或 SKU 关键词，1 到 80 字") String keyword) {
        beforeCall("search_product");
        requireText(keyword, 80, "keyword");
        String term = "%" + keyword.trim().toLowerCase().replace("\\", "\\\\")
                .replace("%", "\\%").replace("_", "\\_") + "%";
        try {
            List<ProductRecord> products = retryTransient(() -> jdbc.query(
                    "SELECT sku, display_name, current_price_cents, currency, stock_quantity "
                            + "FROM demo_product WHERE active = TRUE "
                            + "AND (LOWER(display_name) LIKE ? ESCAPE '\\' OR LOWER(sku) LIKE ? ESCAPE '\\') "
                            + "ORDER BY sku LIMIT 5",
                    (rs, row) -> new ProductRecord(rs.getString("sku"),
                            rs.getString("display_name"), rs.getLong("current_price_cents"),
                            rs.getString("currency"), rs.getInt("stock_quantity")),
                    term, term));
            StringBuilder result = new StringBuilder();
            for (ProductRecord product : products) {
                foundProducts.put(product.sku(), product);
                result.append(product.sku()).append(" | ").append(product.name())
                        .append(" | 现价(分): ").append(product.priceCents())
                        .append(' ').append(product.currency())
                        .append(" | 库存: ").append(product.stock()).append('\n');
            }
            return products.isEmpty() ? "未找到匹配的上架商品。" : result.toString();
        } catch (RuntimeException failure) {
            return "商品查询暂不可用；不得声称已核验价格或库存。";
        }
    }

    private static void requireText(String value, int max, String field) {
        if (value == null || value.isBlank() || value.length() > max
                || value.chars().anyMatch(c -> Character.isISOControl(c))) {
            throw new IllegalArgumentException(field + " 必须为 1 到 " + max + " 个可见字符");
        }
    }

    private <T> T retryTransient(Supplier<T> action) {
        int attempt = 0;
        while (true) {
            if (System.nanoTime() >= deadlineNanos) throw new IllegalStateException("本轮咨询已超时");
            try {
                return action.get();
            } catch (RuntimeException failure) {
                if (!isTransient(failure) || attempt >= 2 || !reserveRetry()) {
                    throw failure;
                }
                attempt++;
                long backoff = Math.min(800, 150L << (attempt - 1));
                long jitter = ThreadLocalRandom.current().nextLong(75);
                if (System.nanoTime() + (backoff + jitter) * 1_000_000L >= deadlineNanos) throw failure;
                try {
                    Thread.sleep(backoff + jitter);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("查询已中断", interrupted);
                }
            }
        }
    }

    static boolean isTransient(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLTransientException || cause instanceof SQLRecoverableException
                    || cause instanceof SocketTimeoutException || cause instanceof ConnectException
                    || cause instanceof IOException
                    || cause instanceof org.springframework.dao.DataAccessResourceFailureException
                    || cause instanceof org.springframework.dao.TransientDataAccessException) return true;
        }
        return false;
    }
}
