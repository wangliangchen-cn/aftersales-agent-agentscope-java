package com.example.aftersales;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/** 管理员全量只读服务；HTTP 层必须从认证会话取得管理员身份。 */
@Service
public final class AdminReadService {

    private final JdbcTemplate jdbc;

    public AdminReadService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Category(String categoryCode, String displayName) {
    }

    public record Product(String sku, String productFamily, String categoryCode,
                          String displayName, String billingUnit, long currentPriceCents,
                          String currency, String inventoryMode, Integer stockQuantity,
                          boolean active) {
    }

    public record Customer(String customerId, String displayName, boolean active) {
    }

    public record Transaction(String transactionId, String customerId, String sku,
                              int quantity, long unitPriceCents, long totalCents,
                              String currency, String status, LocalDateTime purchasedAt) {
    }

    public record Snapshot(List<Category> categories, List<Product> products,
                           List<Customer> customers,
                           List<Transaction> transactions) {
    }

    /** trustedAdminId 只能来自服务端已验证的身份，不能取自用户问题或请求正文。 */
    public Snapshot snapshot(String trustedAdminId) {
        if (trustedAdminId == null || trustedAdminId.isBlank()) {
            throw new SecurityException("缺少管理员身份");
        }
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM demo_admin WHERE admin_id = ? "
                        + "AND access_scope = 'ALL_READ' AND active = TRUE",
                Integer.class, trustedAdminId);
        if (count == null || count != 1) {
            throw new SecurityException("当前身份没有查看全部数据的权限");
        }

        List<Category> categories = jdbc.query(
                "SELECT category_code, display_name FROM demo_product_category "
                        + "ORDER BY category_code",
                (rs, row) -> new Category(rs.getString("category_code"),
                        rs.getString("display_name")));
        List<Product> products = jdbc.query("SELECT sku, product_family, category_code, "
                        + "display_name, billing_unit, current_price_cents, currency, "
                        + "inventory_mode, stock_quantity, active FROM demo_product ORDER BY sku",
                (rs, row) -> new Product(rs.getString("sku"), rs.getString("product_family"),
                        rs.getString("category_code"), rs.getString("display_name"),
                        rs.getString("billing_unit"), rs.getLong("current_price_cents"),
                        rs.getString("currency"), rs.getString("inventory_mode"),
                        (Integer) rs.getObject("stock_quantity"), rs.getBoolean("active")));
        List<Customer> customers = jdbc.query(
                "SELECT customer_id, display_name, active FROM demo_customer ORDER BY customer_id",
                (rs, row) -> new Customer(rs.getString("customer_id"),
                        rs.getString("display_name"), rs.getBoolean("active")));
        List<Transaction> transactions = jdbc.query(
                "SELECT transaction_id, customer_id, sku, quantity, unit_price_cents, "
                        + "total_cents, currency, status, purchased_at "
                        + "FROM demo_transaction ORDER BY transaction_id",
                (rs, row) -> new Transaction(rs.getString("transaction_id"),
                        rs.getString("customer_id"), rs.getString("sku"),
                        rs.getInt("quantity"), rs.getLong("unit_price_cents"),
                        rs.getLong("total_cents"), rs.getString("currency"),
                        rs.getString("status"), rs.getTimestamp("purchased_at").toLocalDateTime()));
        return new Snapshot(List.copyOf(categories), List.copyOf(products), List.copyOf(customers),
                List.copyOf(transactions));
    }
}
