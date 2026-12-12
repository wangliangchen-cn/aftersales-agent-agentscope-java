package com.example.aftersales;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.stereotype.Component;
import org.springframework.context.annotation.Profile;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/** 首次建库写入虚构样本；后续启动保留本地数据库中的改动。 */
@Component
@Profile("!cloud")
public final class DemoDatabaseInitializer implements InitializingBean {

    private static final String SEED_ID = "demo-v1";
    private static final String BUYER_SCHEMA_ID = "shop-buyer-v2";
    private static final String ADMIN_SCHEMA_ID = "shop-admin-v3";
    private final DataSource dataSource;

    public DemoDatabaseInitializer(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public void afterPropertiesSet() throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            execute(connection, "demo-db/schema.sql");
            if (!alreadySeeded(connection, SEED_ID)) {
                connection.setAutoCommit(false);
                try {
                    execute(connection, "demo-db/catalog-seed.sql");
                    execute(connection, "demo-db/customer-transaction-seed.sql");
                    markSeeded(connection, SEED_ID);
                    markSeeded(connection, BUYER_SCHEMA_ID);
                    connection.commit();
                } catch (Exception e) {
                    connection.rollback();
                    throw new IllegalStateException("首次写入模拟数据失败", e);
                }
            } else if (!alreadySeeded(connection, BUYER_SCHEMA_ID)) {
                connection.setAutoCommit(false);
                try {
                    execute(connection, "demo-db/shop-customer-v2.sql");
                    markSeeded(connection, BUYER_SCHEMA_ID);
                    connection.commit();
                } catch (Exception e) {
                    connection.rollback();
                    throw new IllegalStateException("迁移商城顾客数据失败", e);
                }
            }
            if (!alreadySeeded(connection, ADMIN_SCHEMA_ID)) {
                connection.setAutoCommit(false);
                try {
                    execute(connection, "demo-db/shop-admin-v3.sql");
                    markSeeded(connection, ADMIN_SCHEMA_ID);
                    connection.commit();
                } catch (Exception e) {
                    connection.rollback();
                    throw new IllegalStateException("添加商城管理员失败", e);
                }
            }
        }
    }

    private static boolean alreadySeeded(Connection connection, String seedId) throws SQLException {
        try (PreparedStatement query = connection.prepareStatement(
                "SELECT 1 FROM demo_seed_metadata WHERE seed_id = ?")) {
            query.setString(1, seedId);
            try (ResultSet result = query.executeQuery()) {
                return result.next();
            }
        }
    }

    private static void markSeeded(Connection connection, String seedId) throws SQLException {
        try (PreparedStatement marker = connection.prepareStatement(
                "INSERT INTO demo_seed_metadata (seed_id) VALUES (?)")) {
            marker.setString(1, seedId);
            marker.executeUpdate();
        }
    }

    private static void execute(Connection connection, String path) {
        ScriptUtils.executeSqlScript(connection,
                new EncodedResource(new ClassPathResource(path), StandardCharsets.UTF_8));
    }
}
