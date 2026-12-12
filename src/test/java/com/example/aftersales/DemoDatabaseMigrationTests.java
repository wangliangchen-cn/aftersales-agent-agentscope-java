package com.example.aftersales;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DemoDatabaseMigrationTests {

    @TempDir
    Path tempDirectory;

    @Test
    void upgradesExistingShopCustomersWithoutLosingTransactionsOrCustomNames() throws Exception {
        String path = tempDirectory.resolve("shop").toAbsolutePath()
                .toString().replace('\\', '/');
        DriverManagerDataSource source = new DriverManagerDataSource(
                "jdbc:h2:file:" + path, "sa", "");
        JdbcTemplate jdbc = new JdbcTemplate(source);
        jdbc.execute("CREATE TABLE demo_seed_metadata (seed_id VARCHAR(40) PRIMARY KEY, "
                + "applied_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL)");
        jdbc.execute("CREATE TABLE demo_product_category (category_code VARCHAR(40) PRIMARY KEY, "
                + "display_name VARCHAR(80) NOT NULL)");
        jdbc.execute("CREATE TABLE demo_product (sku VARCHAR(20) PRIMARY KEY, "
                + "category_code VARCHAR(40) NOT NULL)");
        jdbc.execute("CREATE TABLE demo_customer (customer_id VARCHAR(20) PRIMARY KEY, "
                + "tenant_id VARCHAR(40) NOT NULL, display_name VARCHAR(80) NOT NULL, "
                + "customer_role VARCHAR(30) NOT NULL, active BOOLEAN NOT NULL, "
                + "CONSTRAINT uq_demo_tenant_customer UNIQUE (tenant_id, customer_id))");
        jdbc.execute("CREATE TABLE demo_transaction (transaction_id VARCHAR(30) PRIMARY KEY, "
                + "tenant_id VARCHAR(40) NOT NULL, customer_id VARCHAR(20) NOT NULL, "
                + "sku VARCHAR(20) NOT NULL REFERENCES demo_product(sku), "
                + "quantity INTEGER NOT NULL, unit_price_cents BIGINT NOT NULL, "
                + "total_cents BIGINT NOT NULL, currency CHAR(3) NOT NULL, "
                + "status VARCHAR(20) NOT NULL, purchased_at TIMESTAMP NOT NULL, "
                + "CONSTRAINT fk_demo_tenant_customer FOREIGN KEY (tenant_id, customer_id) "
                + "REFERENCES demo_customer(tenant_id, customer_id))");
        jdbc.execute("CREATE INDEX idx_demo_customer_tenant ON demo_customer(tenant_id)");
        jdbc.execute("CREATE INDEX idx_demo_transaction_customer "
                + "ON demo_transaction(tenant_id, customer_id, purchased_at)");
        jdbc.execute("INSERT INTO demo_seed_metadata(seed_id) VALUES ('demo-v1')");
        jdbc.execute("INSERT INTO demo_product_category VALUES ('CLOTHING', '服装')");
        jdbc.execute("INSERT INTO demo_product VALUES ('SHOP-0001', 'CLOTHING')");
        jdbc.execute("INSERT INTO demo_customer VALUES "
                + "('CUST-001', 'tenant-demo', '客户一（账单管理员）', 'BILLING_ADMIN', TRUE)");
        jdbc.execute("INSERT INTO demo_customer VALUES "
                + "('CUST-002', 'tenant-demo', '我改过的昵称', 'MEMBER', TRUE)");
        jdbc.execute("INSERT INTO demo_transaction VALUES "
                + "('TXN-ONE', 'tenant-demo', 'CUST-001', 'SHOP-0001', 1, 9900, 9900, "
                + "'CNY', 'PAID', TIMESTAMP '2026-11-03 10:12:00')");

        new DemoDatabaseInitializer(source).afterPropertiesSet();
        new DemoDatabaseInitializer(source).afterPropertiesSet();

        assertEquals(3, jdbc.queryForObject(
                "SELECT COUNT(*) FROM demo_seed_metadata", Integer.class));
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM demo_admin", Integer.class));
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM demo_transaction WHERE customer_id = 'CUST-001'",
                Integer.class));
        assertEquals("顾客一", jdbc.queryForObject(
                "SELECT display_name FROM demo_customer WHERE customer_id = 'CUST-001'",
                String.class));
        assertEquals("我改过的昵称", jdbc.queryForObject(
                "SELECT display_name FROM demo_customer WHERE customer_id = 'CUST-002'",
                String.class));
        assertEquals(0, jdbc.queryForObject(
                "SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS "
                        + "WHERE TABLE_NAME = 'DEMO_CUSTOMER' "
                        + "AND COLUMN_NAME IN ('TENANT_ID', 'CUSTOMER_ROLE')",
                Integer.class));
    }
}
