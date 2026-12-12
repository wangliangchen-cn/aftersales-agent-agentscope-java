package com.example.aftersales;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
class DemoDatabaseTests {

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void loadsExactlyFiveHundredProductsAcrossTenCategories() {
        assertEquals(500, count("SELECT COUNT(*) FROM demo_product"));
        assertEquals(10, count("SELECT COUNT(*) FROM demo_product_category"));
        assertEquals(10, count("SELECT COUNT(DISTINCT category_code) FROM demo_product"));
        assertEquals(50, count("SELECT MIN(n) FROM "
                + "(SELECT COUNT(*) AS n FROM demo_product GROUP BY category_code)"));
        assertEquals(50, count("SELECT MAX(n) FROM "
                + "(SELECT COUNT(*) AS n FROM demo_product GROUP BY category_code)"));
        assertEquals(500, count("SELECT COUNT(*) FROM demo_product WHERE current_price_cents > 0"));
        assertEquals(500, count("SELECT COUNT(*) FROM demo_product WHERE "
                + "product_family = 'marketplace' AND inventory_mode = 'LIMITED' "
                + "AND billing_unit = 'ITEM'"));
        assertEquals(500, count("SELECT COUNT(DISTINCT display_name) FROM demo_product"));
        assertEquals(0, count("SELECT COUNT(*) FROM demo_product WHERE "
                + "(inventory_mode = 'UNLIMITED' AND stock_quantity IS NOT NULL) OR "
                + "(inventory_mode = 'LIMITED' AND stock_quantity IS NULL)"));
        assertTrue(count("SELECT COUNT(*) FROM demo_product WHERE stock_quantity = 0") > 0);
        assertEquals("纯棉圆领短袖T恤 黑色 M", jdbc.queryForObject(
                "SELECT display_name FROM demo_product WHERE sku = ?", String.class, "SHOP-0001"));
        assertEquals("《零基础学习Python》 平装版", jdbc.queryForObject(
                "SELECT display_name FROM demo_product WHERE sku = ?", String.class, "SHOP-0251"));
    }

    @Test
    void loadsTenCustomersAndTransactionsWithEmptyAndMultipleHistories() {
        assertEquals(10, count("SELECT COUNT(*) FROM demo_customer"));
        assertEquals(18, count("SELECT COUNT(*) FROM demo_transaction"));
        assertEquals(2, count("SELECT COUNT(*) FROM demo_customer c WHERE NOT EXISTS "
                + "(SELECT 1 FROM demo_transaction t WHERE t.customer_id = c.customer_id)"));
        assertTrue(count("SELECT MAX(n) FROM "
                + "(SELECT COUNT(*) AS n FROM demo_transaction GROUP BY customer_id)") > 1);
        assertEquals(0, count("SELECT COUNT(*) FROM demo_transaction t "
                + "LEFT JOIN demo_customer c ON c.customer_id = t.customer_id "
                + "WHERE c.customer_id IS NULL"));
        assertEquals(0, count("SELECT COUNT(*) FROM demo_transaction "
                + "WHERE total_cents <> quantity * unit_price_cents"));
    }

    @Test
    void customersAreOrdinaryBuyersWithoutSaasRolesOrTenants() {
        assertEquals(0, count("SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS "
                + "WHERE TABLE_NAME = 'DEMO_CUSTOMER' "
                + "AND COLUMN_NAME IN ('TENANT_ID', 'CUSTOMER_ROLE')"));
        assertEquals(0, count("SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS "
                + "WHERE TABLE_NAME = 'DEMO_TRANSACTION' AND COLUMN_NAME = 'TENANT_ID'"));
        assertEquals("顾客一", jdbc.queryForObject(
                "SELECT display_name FROM demo_customer WHERE customer_id = ?",
                String.class, "CUST-001"));
        assertEquals(3, jdbc.queryForObject(
                "SELECT COUNT(*) FROM demo_transaction WHERE customer_id = ?",
                Integer.class, "CUST-001"));
    }

    private int count(String sql) {
        return jdbc.queryForObject(sql, Integer.class);
    }
}
