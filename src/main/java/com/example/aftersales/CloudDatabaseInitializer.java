package com.example.aftersales;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Map;

/** 云端首次建库；密码仅从部署平台的密钥环境变量读取。 */
@Component
@Profile("cloud")
public final class CloudDatabaseInitializer implements InitializingBean {
    private static final String SEED = "cloud-demo-v1";
    private static final SecureRandom RANDOM = new SecureRandom();
    private final DataSource dataSource;
    private final ObjectMapper json;

    public CloudDatabaseInitializer(DataSource dataSource, ObjectMapper json) {
        this.dataSource = dataSource;
        this.json = json;
    }

    @Override
    public void afterPropertiesSet() throws Exception {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement lock = connection.prepareStatement(
                        "SELECT pg_advisory_xact_lock(hashtext('aftersales-cloud-bootstrap'))")) {
                    lock.execute();
                }
                execute(connection, "demo-db/schema-postgres.sql");
                if (!seeded(connection)) {
                    Map<?, ?> passwords = passwords();
                    execute(connection, "demo-db/catalog-seed.sql");
                    execute(connection, "demo-db/customer-transaction-seed.sql");
                    execute(connection, "demo-db/shop-admin-v3.sql");
                    for (int i = 1; i <= 10; i++) {
                        String id = "CUST-%03d".formatted(i);
                        insertAccount(connection, id, "CUSTOMER", passwords.get(id));
                    }
                    insertAccount(connection, "ADMIN-001", "ADMIN", passwords.get("ADMIN-001"));
                    try (PreparedStatement marker = connection.prepareStatement(
                            "INSERT INTO demo_seed_metadata(seed_id) VALUES (?)")) {
                        marker.setString(1, SEED);
                        marker.executeUpdate();
                    }
                }
                connection.commit();
            } catch (Exception error) {
                connection.rollback();
                throw error;
            }
        }
    }

    private Map<?, ?> passwords() {
        String value = System.getenv("AFTERSALES_BOOTSTRAP_CREDENTIALS_JSON");
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("首次云端启动需要 AFTERSALES_BOOTSTRAP_CREDENTIALS_JSON");
        }
        return json.readValue(value, Map.class);
    }

    private static void insertAccount(Connection connection, String id, String type,
                                      Object passwordValue) throws Exception {
        if (!(passwordValue instanceof String password) || password.length() < 12) {
            throw new IllegalStateException("缺少账号的独立初始密码或密码少于 12 位: " + id);
        }
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        try (PreparedStatement insert = connection.prepareStatement("""
                INSERT INTO demo_account(account_id, account_type, password_salt,
                                         password_hash, password_iterations)
                VALUES (?, ?, ?, ?, ?)
                """)) {
            insert.setString(1, id);
            insert.setString(2, type);
            insert.setBytes(3, salt);
            insert.setBytes(4, DemoAccountInitializer.hash(password, salt, 120_000));
            insert.setInt(5, 120_000);
            insert.executeUpdate();
        }
    }

    private static boolean seeded(Connection connection) throws Exception {
        try (PreparedStatement query = connection.prepareStatement(
                "SELECT 1 FROM demo_seed_metadata WHERE seed_id = ?")) {
            query.setString(1, SEED);
            try (ResultSet results = query.executeQuery()) {
                return results.next();
            }
        }
    }

    private static void execute(Connection connection, String path) {
        ScriptUtils.executeSqlScript(connection, new EncodedResource(
                new ClassPathResource(path), StandardCharsets.UTF_8));
    }
}
