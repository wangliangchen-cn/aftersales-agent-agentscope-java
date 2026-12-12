package com.example.aftersales;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DemoDatabasePersistenceTests {

    @TempDir
    Path tempDirectory;

    @Test
    void secondStartupKeepsEditedDataAndDoesNotSeedAgain() throws Exception {
        String path = tempDirectory.resolve("data").resolve("local-demo").toAbsolutePath()
                .toString().replace('\\', '/');
        String url = "jdbc:h2:file:" + path;
        DriverManagerDataSource dataSource = new DriverManagerDataSource(url, "sa", "");

        new DemoDatabaseInitializer(dataSource).afterPropertiesSet();
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        assertEquals(500, jdbc.queryForObject("SELECT COUNT(*) FROM demo_product", Integer.class));
        jdbc.update("UPDATE demo_product SET stock_quantity = ? WHERE sku = ?", 42, "SHOP-0401");
        assertTrue(Files.exists(Path.of(path + ".mv.db")));

        // 模拟关闭后再次启动：重新打开同一路径并执行初始化器。
        DriverManagerDataSource reopened = new DriverManagerDataSource(url, "sa", "");
        new DemoDatabaseInitializer(reopened).afterPropertiesSet();
        JdbcTemplate afterRestart = new JdbcTemplate(reopened);
        assertEquals(500, afterRestart.queryForObject(
                "SELECT COUNT(*) FROM demo_product", Integer.class));
        assertEquals(42, afterRestart.queryForObject(
                "SELECT stock_quantity FROM demo_product WHERE sku = ?", Integer.class,
                "SHOP-0401"));
        assertEquals(3, afterRestart.queryForObject(
                "SELECT COUNT(*) FROM demo_seed_metadata", Integer.class));
        assertEquals(1, afterRestart.queryForObject(
                "SELECT COUNT(*) FROM demo_admin", Integer.class));

        // 旧的持久化商城库新增账号时，原商品库存与交易保持不变。
        Path credentials = tempDirectory.resolve("data").resolve("demo-accounts.md");
        new DemoAccountInitializer(afterRestart, credentials.toString()).afterPropertiesSet();
        assertEquals(11, afterRestart.queryForObject(
                "SELECT COUNT(*) FROM demo_account", Integer.class));
        assertEquals(42, afterRestart.queryForObject(
                "SELECT stock_quantity FROM demo_product WHERE sku = ?", Integer.class,
                "SHOP-0401"));
        assertEquals(18, afterRestart.queryForObject(
                "SELECT COUNT(*) FROM demo_transaction", Integer.class));
        assertTrue(Files.exists(credentials));
    }
}
