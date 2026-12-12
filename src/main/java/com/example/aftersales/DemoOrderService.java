package com.example.aftersales;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/** 只读交易查询；买家条件写进 SQL，管理员可查全部演示交易。 */
@Service
public final class DemoOrderService {

    private static final String SELECT = "SELECT t.transaction_id, t.customer_id, t.sku, "
            + "p.display_name AS product_name, t.quantity, t.unit_price_cents, "
            + "t.total_cents, t.currency, t.status, t.purchased_at "
            + "FROM demo_transaction t JOIN demo_product p ON p.sku = t.sku ";
    private static final RowMapper<OrderRecord> ORDER_MAPPER = (rs, index) ->
            new OrderRecord(rs.getString("transaction_id"), rs.getString("customer_id"),
                    rs.getString("sku"), rs.getString("product_name"),
                    rs.getInt("quantity"), rs.getLong("unit_price_cents"),
                    rs.getLong("total_cents"), rs.getString("currency"),
                    rs.getString("status"), rs.getTimestamp("purchased_at").toLocalDateTime());

    private final JdbcTemplate jdbc;

    public DemoOrderService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record OrderRecord(String transactionId, String customerId, String sku,
                              String productName, int quantity, long unitPriceCents,
                              long totalCents, String currency, String status,
                              LocalDateTime purchasedAt) {
    }

    public record OrderPage(List<OrderRecord> items, int limit, int offset, long total) {
    }

    public OrderPage list(DemoAccountService.AuthenticatedAccount account,
                          int limit, int offset) {
        if (limit < 1 || limit > 100 || offset < 0) {
            throw new IllegalArgumentException("limit 必须为 1 到 100，offset 不能为负数");
        }
        boolean admin = isAdmin(account);
        Long total = admin
                ? jdbc.queryForObject("SELECT COUNT(*) FROM demo_transaction", Long.class)
                : jdbc.queryForObject("SELECT COUNT(*) FROM demo_transaction WHERE customer_id = ?",
                        Long.class, account.accountId());
        List<OrderRecord> items = admin
                ? jdbc.query(SELECT + "ORDER BY t.purchased_at DESC, t.transaction_id DESC "
                                + "LIMIT ? OFFSET ?", ORDER_MAPPER, limit, offset)
                : jdbc.query(SELECT + "WHERE t.customer_id = ? "
                                + "ORDER BY t.purchased_at DESC, t.transaction_id DESC "
                                + "LIMIT ? OFFSET ?", ORDER_MAPPER,
                        account.accountId(), limit, offset);
        return new OrderPage(List.copyOf(items), limit, offset, total == null ? 0 : total);
    }

    public OrderRecord find(DemoAccountService.AuthenticatedAccount account,
                            String transactionId) {
        boolean admin = isAdmin(account);
        if (transactionId == null || transactionId.isBlank() || transactionId.length() > 30) {
            return null;
        }
        List<OrderRecord> records = admin
                ? jdbc.query(SELECT + "WHERE t.transaction_id = ?", ORDER_MAPPER, transactionId)
                : jdbc.query(SELECT + "WHERE t.transaction_id = ? AND t.customer_id = ?",
                        ORDER_MAPPER, transactionId, account.accountId());
        return records.isEmpty() ? null : records.get(0);
    }

    private static boolean isAdmin(DemoAccountService.AuthenticatedAccount account) {
        if (account == null) {
            throw new SecurityException("请先登录");
        }
        if ("ADMIN".equals(account.accountType())) {
            return true;
        }
        if ("CUSTOMER".equals(account.accountType())) {
            return false;
        }
        throw new SecurityException("未知的账号类型");
    }
}
